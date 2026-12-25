package com.jeiel85.kkomul

import com.jeiel85.kkomul.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val dx = intArrayOf(0, 1, 0, -1); private val dy = intArrayOf(-1, 0, 1, 0)
    /** Ticks until the caterpillar has moved once (or run into something); gives everything those ticks brought. */
    private fun Garden.move(): Int { var what = 0; repeat(SLOW + 1) { what = what or tick(); if (what and (MOVED or BUMPED) != 0) return what }; return what }
    /** A bed set by hand, in the words of Garden.log: the caterpillar (head first, as "x,y x,y …"), the leaf, and whatever else. It has set off. */
    private fun bed(body: String, leaf: String, way: Int = UP, stones: String = "", fruit: String = "", kind: Int = APPLE, eaten: Int = 0, score: Int = eaten, left: Int = FRUIT_STAYS): Garden {
        fun sq(s: String) = s.split(",").let { square(it[0].trim().toInt(), it[1].trim().toInt()) }
        fun sqs(s: String) = if (s.isBlank()) "" else s.trim().split(" ").joinToString(".") { sq(it).toString() }
        val g = Garden("1;9;$way;1;0;$score;$eaten;0;${sq(leaf)};${if (fruit == "") -1 else sq(fruit)};$kind;${if (fruit == "") 0 else left};-1;5;;${sqs(body)};${sqs(stones)}", 1)
        assertEquals("the bed was set as asked", sq(leaf), g.leaf); assertTrue(g.began); return g
    }
    /** The way to the nearest of `goals` over squares that are free now, as the first step to take; -1 if there is none. */
    private fun toward(g: Garden, goals: Set<Int>): Int {
        val blocked = HashSet(g.body.dropLast(1)); blocked.addAll(g.stones); val first = IntArray(COLS * ROWS) { -1 }; val queue = ArrayDeque<Int>()
        for (w in 0..3) { val nx = x(g.head) + dx[w]; val ny = y(g.head) + dy[w]; if (nx in 0 until COLS && ny in 0 until ROWS) { val s = square(nx, ny); if (s !in blocked && first[s] < 0) { first[s] = w; queue.add(s) } } }
        while (queue.isNotEmpty()) { val s = queue.removeFirst(); if (s in goals) return first[s]
            for (w in 0..3) { val nx = x(s) + dx[w]; val ny = y(s) + dy[w]; if (nx in 0 until COLS && ny in 0 until ROWS) { val n = square(nx, ny); if (n !in blocked && first[n] < 0) { first[n] = first[s]; queue.add(n) } } } }
        return -1
    }
    private fun beside(s: Int, w: Int): Int { val nx = x(s) + dx[w]; val ny = y(s) + dy[w]; return if (nx in 0 until COLS && ny in 0 until ROWS) square(nx, ny) else -1 }
    /** How many squares can be reached from one over free squares. */
    private fun room(from: Int, blocked: Set<Int>): Int {
        val seen = hashSetOf(from); val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) { val s = queue.removeFirst(); for (w in 0..3) { val n = beside(s, w); if (n >= 0 && n !in blocked && seen.add(n)) queue.add(n) } }
        return seen.size
    }
    /**
     * A careful player, asked just before each move: the shortest free way to the leaf or the fruit, unless that step leads into a pocket smaller than the caterpillar
     * while another step leaves more room; with no way to the food, the step with the most room. Never into the fence, a stone or itself if anything else can be done.
     */
    private fun steer(g: Garden) {
        val blocked = HashSet(g.body.dropLast(1)); blocked.addAll(g.stones); val back = (g.way + 2) % 4
        val ways = (0..3).filter { it != back && beside(g.head, it).let { n -> n >= 0 && n !in blocked } }; if (ways.isEmpty()) return
        val room = ways.associateWith { room(beside(g.head, it), blocked) }; val wanted = toward(g, setOfNotNull(g.leaf.takeIf { it >= 0 }, g.fruit.takeIf { it >= 0 }))
        val w = if (wanted in ways && room.getValue(wanted) >= minOf(g.body.size, room.values.max())) wanted else ways.maxByOrNull { room.getValue(it) }!!
        if (w != g.way) g.turn(w)
    }
    private fun Garden.sound() {
        assertTrue(body.all { it in 0 until COLS * ROWS }); assertEquals("no square twice", body.size, body.toSet().size); assertTrue(stones.none { it in body } && leaf !in body && leaf !in stones && fruit !in body && fruit !in stones)
        for (i in 1 until body.size) assertEquals(1, kotlin.math.abs(x(body[i]) - x(body[i - 1])) + kotlin.math.abs(y(body[i]) - y(body[i - 1])))
    }

    @Test fun `the bed and its squares`() {
        assertEquals(165, COLS * ROWS); assertEquals(square(3, 2), 2 * COLS + 3); assertEquals(3, x(square(3, 2))); assertEquals(2, y(square(3, 2))); assertEquals(4, WAYS.size); assertEquals(FOODS.size, POINTS.size)
        // It gets quicker with every few leaves, down to twice the first speed, and never slower again.
        assertEquals(SLOW, pace(0)); assertEquals(SLOW, pace(QUICKER - 1)); assertEquals(SLOW - 1, pace(QUICKER)); assertEquals(FAST, pace(1000)); for (n in 1..200) assertTrue(pace(n) <= pace(n - 1))
        assertEquals(FAST, pace((SLOW - FAST) * QUICKER))
    }

    @Test fun `a new round waits in the middle of the bed for the first turn`() {
        val g = Garden(seed = 7); assertEquals(listOf(square(5, 8), square(5, 9), square(5, 10)), g.body); assertEquals(UP, g.way); assertFalse(g.began); assertFalse(g.over); assertEquals(0, g.score); assertTrue(g.stones.isEmpty()); assertEquals(-1, g.fruit); g.sound()
        repeat(200) { assertEquals(0, g.tick()) }; assertEquals(square(5, 8), g.head)
        // It cannot set off backwards into itself; any other way sets it off.
        assertFalse(g.turn(DOWN)); assertFalse(g.began); assertFalse(g.turn(7)); assertFalse(g.turn(-1))
        assertTrue(g.turn(UP)); assertTrue(g.began); repeat(SLOW - 1) { assertEquals(0, g.tick() and MOVED) }; assertTrue(g.tick() and MOVED != 0); assertEquals(square(5, 7), g.head); assertEquals(3, g.body.size); assertEquals(square(5, 10), g.tailWas)
        val h = Garden(seed = 7); assertTrue(h.turn(LEFT)); h.move(); assertEquals(square(4, 8), h.head); assertEquals(LEFT, h.way)
        // Another seed puts the first leaf elsewhere (and the same seed in the same place).
        assertEquals(Garden(seed = 7).leaf, Garden(seed = 7).leaf); assertTrue((1..30).map { Garden(seed = it).leaf }.toSet().size > 15)
    }

    @Test fun `turns are taken one with each move, and never back on itself`() {
        val g = bed("5,8 5,9 5,10", "0,0")
        assertFalse("the way it is going", g.turn(UP)); assertFalse("back on itself", g.turn(DOWN)); assertTrue(g.turn(RIGHT)); assertFalse("the same turn again", g.turn(RIGHT)); assertFalse("back on the turn that waits", g.turn(LEFT))
        assertTrue("a second turn waits behind the first", g.turn(DOWN)); assertFalse("a third does not", g.turn(LEFT))
        g.move(); assertEquals(square(6, 8), g.head); assertEquals(RIGHT, g.way); g.move(); assertEquals(square(6, 9), g.head); assertEquals(DOWN, g.way); g.move(); assertEquals(square(6, 10), g.head)
        // Two quick turns make a U: right and down just now. Without a turn it goes straight on.
        assertTrue(g.turn(LEFT)); g.move(); g.move(); assertEquals(square(4, 10), g.head); g.sound()
    }

    @Test fun `a leaf makes it longer and another lies elsewhere`() {
        val g = bed("5,8 5,9 5,10", "5,7"); val what = g.move()
        assertTrue(what and ATE != 0 && what and MOVED != 0); assertEquals(1, g.score); assertEquals(1, g.eaten); assertEquals(listOf(square(5, 7), square(5, 8), square(5, 9), square(5, 10)), g.body); assertEquals("it grew: the tail stayed", -1, g.tailWas)
        assertNotEquals(square(5, 7), g.leaf); g.sound()
        // The move after, the tail follows again.
        g.move(); assertEquals(4, g.body.size); assertEquals(square(5, 10), g.tailWas)
    }

    @Test fun `a fruit comes with every fifth leaf, is worth more, and does not lie for ever`() {
        val g = bed("5,8 5,9 5,10 5,11 5,12 5,13 5,14", "5,7", eaten = 4); assertEquals(-1, g.fruit)
        val what = g.move(); assertTrue(what and FRUIT_CAME != 0); assertEquals(5, g.eaten); assertTrue(g.fruit >= 0); assertEquals(APPLE, g.fruitKind); assertEquals(FRUIT_STAYS, g.fruitLeft); g.sound(); assertNotEquals(g.leaf, g.fruit)
        // Left alone, it is gone after its time. (A short caterpillar goes round and round four squares meanwhile, away from the fruit and the leaf.)
        val idle = bed("5,8 5,9 5,10", "0,0", fruit = "10,14"); var went = 0; var ticks = 0; val turns = listOf(RIGHT, DOWN, LEFT, UP); var k = 0
        while (idle.fruit >= 0 && ticks < FRUIT_STAYS + 5) { if (idle.since == 0) assertTrue(idle.turn(turns[k++ % 4])); if (idle.tick() and FRUIT_WENT != 0) went++; ticks++; assertEquals(FRUIT_STAYS - ticks, idle.fruitLeft.coerceAtLeast(0)) }
        assertFalse(idle.over); assertEquals(1, went); assertEquals(FRUIT_STAYS, ticks); assertEquals(-1, idle.fruit); assertEquals(0, idle.score); assertTrue(k > 20); assertEquals(0, idle.tick() and FRUIT_WENT)
        // Eaten, an apple is three points and a strawberry five, and each makes it a segment longer; the leaf stays where it is.
        val a = bed("5,8 5,9 5,10", "0,0", fruit = "5,7", kind = APPLE); a.move(); assertEquals(3, a.score); assertEquals(0, a.eaten); assertEquals(4, a.body.size); assertEquals(-1, a.fruit); assertEquals(square(0, 0), a.leaf)
        val b = bed("5,8 5,9 5,10", "0,0", fruit = "5,7", kind = BERRY); b.move(); assertEquals(5, b.score); assertEquals(4, b.body.size)
        // Every third fruit is a strawberry: with the 15th leaf, not the 5th or 10th.
        val kinds = HashMap<Int, Int>(); val r = Garden(seed = 3); r.turn(UP)
        var guard = 0; while (!r.over && r.eaten < 31 && guard++ < 400_000) { if (r.since == r.pace - 1) steer(r); val before = r.eaten; if (r.tick() and FRUIT_CAME != 0) kinds[r.eaten] = r.fruitKind; if (r.eaten != before && r.eaten % FRUIT_EVERY != 0) assertFalse(r.eaten in kinds) }
        assertTrue("the careful player got far enough to see: ${r.eaten}", r.eaten >= 30)
        for ((at, kind) in kinds) assertEquals("with leaf $at", if (at % 15 == 0) BERRY else APPLE, kind); assertTrue(kinds.keys.all { it % FRUIT_EVERY == 0 }); assertTrue(kinds.size >= 3)
    }

    @Test fun `stones come with every eighth leaf, away from the head, and stay`() {
        val eaten = ArrayList<Int>()
        for (seed in 1..25) {
            val g = Garden(seed = seed); g.turn(UP); var guard = 0; var seen = 0
            while (!g.over && g.eaten < 80 && guard++ < 600_000) {
                if (g.since == g.pace - 1) steer(g); val stones = g.stones.toList(); val what = g.tick()
                if (what and STONE_CAME != 0) { seen++; assertEquals(0, g.eaten % STONE_EVERY); assertEquals(stones, g.stones.dropLast(1)); val s = g.stones.last()
                    assertTrue("seed $seed: a stone ${kotlin.math.abs(x(s) - x(g.head)) + kotlin.math.abs(y(s) - y(g.head))} squares from the head", kotlin.math.abs(x(s) - x(g.head)) + kotlin.math.abs(y(s) - y(g.head)) > NEAR) }
                else assertEquals("stones stay where they are", stones, g.stones)
                assertTrue(g.stones.size <= STONES); assertEquals(minOf(g.eaten / STONE_EVERY, STONES), g.stones.size); g.sound()
            }
            eaten.add(g.eaten); if (g.eaten >= STONE_EVERY * 3) assertTrue(seen >= 3)
        }
        println("stones: eaten " + eaten.sorted())
    }

    @Test fun `the fence, a stone and its own body end the round`() {
        val wall = bed("5,1 5,2 5,3", "0,5"); wall.move(); assertFalse(wall.over); assertEquals(square(5, 0), wall.head)
        val what = wall.move(); assertTrue(what and BUMPED != 0 && what and MOVED == 0); assertTrue(wall.over); assertEquals("it stays where it was", square(5, 0), wall.head)
        assertEquals(0, wall.tick()); assertFalse(wall.turn(LEFT)); assertEquals(0, wall.score)
        for ((body, way) in listOf("0,5 1,5 2,5" to LEFT, "10,5 9,5 8,5" to RIGHT, "5,14 5,13 5,12" to DOWN)) { val g = bed(body, "3,3", way); g.move(); assertTrue("$body", g.over) }
        val stone = bed("5,8 5,9 5,10 5,11 5,12 5,13 5,14 4,14 3,14 2,14 1,14", "0,0", stones = "5,7", eaten = 8); assertEquals(listOf(square(5, 7)), stone.stones); stone.move(); assertTrue(stone.over); assertEquals(square(5, 8), stone.head)
        // Into its own side.
        val self = bed("5,8 5,9 6,9 6,8 6,7 5,7 4,7", "0,0", way = UP, eaten = 4); self.move(); assertTrue(self.over)
        // Where its tail is now it may go: the tail will have moved on. But not if it grows with that move (it cannot here: nothing lies under its tail).
        val chase = bed("5,8 5,9 6,9 6,8", "0,0", way = UP, eaten = 1); chase.turn(RIGHT); chase.move(); assertFalse("into the square its tail just left", chase.over); assertEquals(square(6, 8), chase.head); chase.sound()
    }

    @Test fun `a careful player gets a long way, and every round can be played`() {
        val scores = ArrayList<Int>(); var fruits = 0
        for (seed in 1..40) {
            val g = Garden(seed = seed); g.turn(UP); var guard = 0; var eaten = 0; var points = 0
            while (!g.over && guard++ < 900_000) {
                if (g.since == g.pace - 1) steer(g); val leaves = g.eaten; val had = g.score; val kind = g.fruitKind; val long = g.body.size; val what = g.tick(); if (g.since == 0) g.sound()
                // Whatever is eaten makes it one longer; a leaf is a point, a fruit what that fruit is worth. Nothing else changes the score or the length.
                if (what and ATE != 0) { assertEquals(long + 1, g.body.size); if (g.eaten == leaves) { eaten++; points += POINTS[kind]; assertEquals(had + POINTS[kind], g.score) } else { assertEquals(leaves + 1, g.eaten); assertEquals(had + 1, g.score) } }
                else { assertEquals(long, g.body.size); assertEquals(had, g.score); assertEquals(leaves, g.eaten) }
            }
            assertTrue("seed $seed came to an end", g.over); scores.add(g.score); assertEquals(3 + g.eaten + eaten, g.body.size); assertEquals(g.eaten + points, g.score); fruits += eaten
        }
        assertTrue("fruits were eaten on the way: $fruits", fruits > 40)
        println("careful: scores " + scores.sorted())
        assertTrue("the careful player's rounds: ${scores.sorted()}", scores.sorted()[scores.size / 2] >= 45 && scores.min() >= 15)
    }

    @Test fun `a round is written down and goes on as it would have`() {
        val g = Garden(seed = 11); g.turn(UP); var guard = 0
        while (!g.over && g.eaten < 23 && guard++ < 200_000) { if (g.since == g.pace - 1) steer(g); g.tick() }
        assertTrue(g.eaten >= 20 && g.stones.size >= 2)
        val back = Garden(g.log, 1); assertEquals(g.log, back.log); assertEquals(g.body, back.body); assertEquals(g.leaf, back.leaf); assertEquals(g.score, back.score)
        repeat(4000) { for (x in listOf(g, back)) { if (x.since == x.pace - 1) steer(x); x.tick() } }; assertEquals(g.log, back.log); assertTrue(g.eaten > 23 || g.over)
        // Before the first turn, and after the end.
        assertEquals(Garden(seed = 5).log, Garden(Garden(seed = 5).log, 1).log); val end = bed("5,0 5,1 5,2", "0,5"); end.move(); assertTrue(end.over); assertTrue(Garden(end.log, 1).over)
        val fresh = Garden("", 5).log; val good = g.log.split(";"); fun bad(at: Int, part: String) = good.toMutableList().also { it[at] = part }.joinToString(";")
        for (wrong in listOf("", "x", "2;" + good.drop(1).joinToString(";"), good.dropLast(1).joinToString(";"), g.log + ";1", bad(1, "0"), bad(2, "4"), bad(3, "2"), bad(5, "-1"), bad(5, "1"), bad(6, "999"), bad(7, "99"), bad(8, "165"), bad(8, good[15].substringBefore(".")),
            bad(9, "165"), bad(13, "0"), bad(14, "0.1.2"), bad(15, good[15].substringAfter(".")), bad(15, good[15] + "." + good[15].substringBefore(".")), bad(15, "0.5.6"), bad(16, good[15].substringBefore(".")), bad(16, "x")))
            assertEquals(wrong.take(60), fresh, Garden(wrong, 5).log)
    }

    @Test fun `a fruit and waiting turns are written down too`() {
        val f = bed("5,8 5,9 5,10 5,11 5,12 5,13 5,14 4,14", "0,0", fruit = "9,2", kind = BERRY, eaten = 5, left = 200); val plain = f.log
        assertTrue(f.turn(RIGHT)); assertTrue(f.turn(DOWN)); assertEquals("1.2", f.log.split(";")[14])
        val back = Garden(f.log, 1); assertEquals(f.log, back.log); assertEquals(square(9, 2), back.fruit); assertEquals(BERRY, back.fruitKind); assertEquals(200, back.fruitLeft)
        // Both go on alike: the two turns are taken with the next two moves, and the fruit's time runs on.
        repeat(3 * pace(5)) { f.tick(); back.tick(); assertEquals(f.log, back.log) }
        assertEquals(square(6, 10), back.head); assertEquals(DOWN, back.way); assertEquals(200 - 3 * pace(5), back.fruitLeft); assertEquals("", back.log.split(";")[14])
        // What could not have come about is not taken: a fruit that is no fruit or has no time or too much, one lying where something else is, points no fruits could have brought, a stone too early.
        val fresh = Garden("", 5).log; val good = plain.split(";"); fun bad(at: Int, part: String) = good.toMutableList().also { it[at] = part }.joinToString(";")
        assertEquals(plain, Garden(plain, 5).log)
        for (wrong in listOf(bad(10, "0"), bad(10, "3"), bad(11, "0"), bad(11, "${FRUIT_STAYS + 1}"), bad(9, good[8]), bad(9, good[15].substringBefore(".")), bad(5, "6"), bad(5, "7"), bad(5, "8"), bad(16, "0"), bad(14, "1.2.3"), bad(14, "4")))
            assertEquals(wrong.take(70), fresh, Garden(wrong, 5).log)
    }

    @Test fun `another round and the best so far`() {
        val g = bed("5,1 5,2 5,3", "0,5", eaten = 0); g.move(); g.move(); assertTrue(g.over); val first = g.leaf
        g.again(); assertFalse(g.over); assertFalse(g.began); assertEquals(3, g.body.size); assertEquals(0, g.score); assertEquals(square(5, 8), g.head); g.sound(); assertEquals(Garden(seed = 10).leaf, g.leaf); assertTrue(first >= 0)
        val b = Best(); assertEquals("1;0;0;0", b.log); assertTrue(b.note(12, 15)); assertFalse(b.note(12, 9)); assertFalse(b.note(0, 3)); assertTrue(b.note(40, 30))
        assertEquals("1;40;4;30", b.log); assertEquals(b.log, Best(b.log).log)
        for (bad in listOf("", "x", "2;40;4;30", "1;40;4", "1;40;4;30;1", "1;-1;4;30", "1;40;0;30", "1;40;4;2", "1;40;4;166", "1;x;4;30")) assertEquals(bad, "1;0;0;0", Best(bad).log)
        assertEquals("1;0;2;3", Best("1;0;2;3").log)
    }
}
