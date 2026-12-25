package com.jeiel85.kkomul.core

import kotlin.random.Random

/*
 * A garden bed of COLS x ROWS squares with a fence around it, and a caterpillar that never stops once it has set off.
 * It eats the leaf and is a segment longer; then another leaf lies somewhere else. Now and then a fruit lies in the bed for a while,
 * worth more, and now and then a stone appears that stays. Running into the fence, a stone or itself ends the round.
 *
 * A square is a number, y * COLS + x, with y counted from the top. Time is counted in ticks, TICKS to a second.
 */
const val COLS = 11
const val ROWS = 15
const val TICKS = 60
const val UP = 0
const val RIGHT = 1
const val DOWN = 2
const val LEFT = 3
val WAYS = listOf("위", "오른쪽", "아래", "왼쪽")
private val DX = intArrayOf(0, 1, 0, -1)
private val DY = intArrayOf(-1, 0, 1, 0)
/** What can lie in the bed to eat, and what each is worth. */
const val LEAF = 0
const val APPLE = 1
const val BERRY = 2
val FOODS = listOf("잎", "사과", "딸기")
val POINTS = listOf(1, 3, 5)
/** A fruit comes with every FRUIT_EVERYth leaf eaten (a strawberry instead of an apple every third time) and lies for FRUIT_STAYS ticks. */
const val FRUIT_EVERY = 5
const val FRUIT_STAYS = 8 * TICKS
/** A stone comes with every STONE_EVERYth leaf eaten, up to STONES of them, and never closer to the head than NEAR squares (counted along the rows and columns). */
const val STONE_EVERY = 8
const val STONES = 8
const val NEAR = 4
/** Ticks from one square to the next: SLOW at first, one tick less for every QUICKER leaves eaten, down to FAST. */
const val SLOW = 18
const val FAST = 10
const val QUICKER = 5

/** What a tick brought, as flags that may come together. */
const val MOVED = 1
const val ATE = 2
const val FRUIT_CAME = 4
const val FRUIT_WENT = 8
const val STONE_CAME = 16
const val BUMPED = 32

fun x(square: Int) = square % COLS
fun y(square: Int) = square / COLS
fun square(x: Int, y: Int) = y * COLS + x
fun pace(eaten: Int) = (SLOW - eaten / QUICKER).coerceAtLeast(FAST)

class Garden(saved: String = "", seed: Int = Random.nextInt(1, 1_000_000)) {
    var seed = seed; private set
    /** The caterpillar's squares, head first. */
    val body = ArrayList<Int>()
    /** The square its tail left with the last move, or -1 if it grew instead: where the last segment is drawn coming from. */
    var tailWas = -1; private set
    var way = UP; private set
    /** Turns asked for and not yet taken: at most two, one for each of the next moves. */
    private val turns = ArrayList<Int>()
    /** Whether it has set off (it waits for the first turn), and whether it has run into something. */
    var began = false; private set
    var over = false; private set
    /** Whether it has moved since this round was begun or read: only then does `tailWas` say where it came from. (Not written down.) */
    var moved = false; private set
    var score = 0; private set
    var eaten = 0; private set
    /** Ticks since the last move. */
    var since = 0; private set
    var leaf = -1; private set
    /** The fruit that lies in the bed: its square (-1 for none), which fruit, and the ticks it still lies. */
    var fruit = -1; private set
    var fruitKind = APPLE; private set
    var fruitLeft = 0; private set
    val stones = ArrayList<Int>()
    /** How many times the dice were thrown: the next throw depends only on the seed and on this. */
    private var thrown = 0
    val head get() = body[0]
    val pace get() = pace(eaten)

    init { if (!read(saved)) fresh() }

    private fun fresh() {
        body.clear(); stones.clear(); turns.clear()
        for (i in 0 until 3) body.add(square(COLS / 2, ROWS / 2 + 1 + i))
        way = UP; tailWas = -1; began = false; over = false; moved = false; score = 0; eaten = 0; since = 0; fruit = -1; fruitLeft = 0; thrown = 0
        // (The leaf of the round before is forgotten first: it would otherwise be left out of the squares the new leaf is picked from, and the same seed would not give the same bed.)
        leaf = -1; leaf = free(far = false)
    }
    /** Another round in another bed. */
    fun again() { seed = seed % 1_000_000 + 1; fresh() }

    /** A number below `of`, from the seed and the count of throws alone (so a round written down goes on as it would have). */
    private fun roll(of: Int): Int {
        var z = seed * -0x61c8864680b583ebL + (thrown++) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L; z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L; z = z xor (z ushr 31)
        return ((z ushr 1) % of).toInt()
    }
    /** An empty square picked by the dice, or -1 if there is none; `far` leaves out the squares near the head. */
    private fun free(far: Boolean): Int {
        val hx = x(head); val hy = y(head)
        val open = (0 until COLS * ROWS).filter { it !in body && it !in stones && it != leaf && it != fruit && !(far && kotlin.math.abs(x(it) - hx) + kotlin.math.abs(y(it) - hy) <= NEAR) }
        return if (open.isEmpty()) -1 else open[roll(open.size)]
    }

    /**
     * A turn is asked for. It is taken with the next move (or the one after, if one is waiting already).
     * Turning back on itself is not a turn, nor is the way it is going anyway. The first turn sets it off. Gives whether it was taken up.
     */
    fun turn(to: Int): Boolean {
        if (over || to !in UP..LEFT) return false
        val from = turns.lastOrNull() ?: way
        if (!began) { if (to == (way + 2) % 4) return false; began = true; if (to != way) turns.add(to); return true }
        if (to == from || to == (from + 2) % 4 || turns.size >= 2) return false
        turns.add(to); return true
    }

    /** One tick. Gives what happened in it. */
    fun tick(): Int {
        if (!began || over) return 0
        var what = 0
        if (fruit >= 0 && --fruitLeft <= 0) { fruit = -1; what = what or FRUIT_WENT }
        if (++since < pace) return what
        since = 0; if (turns.isNotEmpty()) way = turns.removeAt(0)
        val nx = x(head) + DX[way]; val ny = y(head) + DY[way]; val next = square(nx, ny)
        // (The square the tail is on is free to move into unless the caterpillar grows with this move: the tail will have left it.)
        val grows = nx in 0 until COLS && ny in 0 until ROWS && (next == leaf || next == fruit)
        if (nx !in 0 until COLS || ny !in 0 until ROWS || next in stones || body.indexOf(next).let { it >= 0 && (grows || it != body.lastIndex) }) { over = true; return what or BUMPED }
        body.add(0, next); moved = true; what = what or MOVED
        if (!grows) { tailWas = body.removeAt(body.lastIndex); return what }
        tailWas = -1; what = what or ATE
        if (next == fruit) { score += POINTS[fruitKind]; fruit = -1; fruitLeft = 0; return what }
        score += POINTS[LEAF]; eaten++; leaf = -1; leaf = free(far = false)
        // (A bed with no empty square left has been eaten bare: the round is over, and well.)
        if (leaf < 0) { over = true; fruit = -1; fruitLeft = 0; return what }
        if (eaten % FRUIT_EVERY == 0 && fruit < 0) { val at = free(far = false); if (at >= 0) { fruit = at; fruitKind = if (eaten % (FRUIT_EVERY * 3) == 0) BERRY else APPLE; fruitLeft = FRUIT_STAYS; what = what or FRUIT_CAME } }
        if (eaten % STONE_EVERY == 0 && stones.size < STONES) { val at = free(far = true); if (at >= 0) { stones.add(at); what = what or STONE_CAME } }
        return what
    }

    /** `1;seed;way;began;over;score;eaten;since;leaf;fruit;fruitKind;fruitLeft;tailWas;thrown;turns;body;stones`: taken only if it is a whole round that could have come about. */
    private fun read(saved: String): Boolean {
        val p = saved.split(";"); if (p.size != 17 || p[0] != "1") return false
        val n = p.subList(1, 14).map { it.toIntOrNull() ?: return false }
        fun list(s: String): List<Int>? = if (s.isEmpty()) emptyList() else s.split(".").map { it.toIntOrNull() ?: return null }
        val t = list(p[14]) ?: return false; val b = list(p[15]) ?: return false; val st = list(p[16]) ?: return false
        val all = COLS * ROWS; val (seed, way, began, over, score) = n; val eaten = n[5]; val since = n[6]; val leaf = n[7]; val fruit = n[8]; val kind = n[9]; val left = n[10]; val tailWas = n[11]; val thrown = n[12]
        if (seed < 1 || way !in UP..LEFT || began !in 0..1 || over !in 0..1 || score < 0 || eaten < 0 || score < eaten || since !in 0 until SLOW || thrown < 1 || thrown > 100_000) return false
        if (b.size < 3 || b.any { it !in 0 until all } || b.toSet().size != b.size || st.size > STONES || st.any { it !in 0 until all || it in b } || st.toSet().size != st.size) return false
        // It is three long and one longer for everything eaten: for each leaf (a point) and for each fruit (three points or five).
        // (So what the fruits brought beyond three points each is two points for every strawberry among them: an even number, and no more strawberries than fruits.)
        val fruits = b.size - 3 - eaten; val beyond = score - eaten - fruits * POINTS[APPLE]; val more = POINTS[BERRY] - POINTS[APPLE]
        if (fruits < 0 || beyond < 0 || beyond % more != 0 || beyond / more > fruits || st.size > eaten / STONE_EVERY) return false
        // Each segment lies beside the one before it.
        for (i in 1 until b.size) if (kotlin.math.abs(x(b[i]) - x(b[i - 1])) + kotlin.math.abs(y(b[i]) - y(b[i - 1])) != 1) return false
        val full = b.size + st.size >= all
        if ((leaf < 0 && !(full && over == 1)) || leaf >= all || (leaf >= 0 && (leaf in b || leaf in st))) return false
        if (fruit < -1 || fruit >= all || (fruit >= 0 && (fruit in b || fruit in st || fruit == leaf || kind !in APPLE..BERRY || left !in 1..FRUIT_STAYS))) return false
        if (tailWas < -1 || tailWas >= all || t.size > 2 || t.any { it !in UP..LEFT } || (began == 0 && (eaten > 0 || t.isNotEmpty()))) return false
        this.seed = seed; this.way = way; this.began = began == 1; this.over = over == 1; this.score = score; this.eaten = eaten; this.since = since; this.leaf = leaf
        this.fruit = fruit; fruitKind = if (fruit >= 0) kind else APPLE; fruitLeft = if (fruit >= 0) left else 0; this.tailWas = tailWas; this.thrown = thrown
        turns.addAll(t); body.addAll(b); stones.addAll(st); return true
    }
    val log get() = "1;$seed;$way;${if (began) 1 else 0};${if (over) 1 else 0};$score;$eaten;$since;$leaf;$fruit;$fruitKind;$fruitLeft;$tailWas;$thrown;" + listOf(turns, body, stones).joinToString(";") { it.joinToString(".") }
}

/** The best score, how many rounds came to an end, and the longest the caterpillar has been. */
class Best(saved: String = "") {
    var most = 0; private set
    var rounds = 0; private set
    var longest = 0; private set

    init {
        // `1;most;rounds;longest`
        val p = saved.split(";"); val n = p.drop(1).map { it.toIntOrNull() }
        if (p.size == 4 && p[0] == "1" && n.all { it != null && it in 0..99_999_999 } && (n[1]!! > 0 || (n[0] == 0 && n[2] == 0)) && (n[2] == 0 || n[2]!! in 3..COLS * ROWS)) { most = n[0]!!; rounds = n[1]!!; longest = n[2]!! }
    }
    /** A round that came to its end is counted. Gives whether it was the best so far. */
    fun note(score: Int, length: Int): Boolean {
        rounds = (rounds + 1).coerceAtMost(99_999_999); if (length > longest) longest = length
        return (score > most).also { if (it) most = score }
    }
    val log get() = "1;$most;$rounds;$longest"
}
