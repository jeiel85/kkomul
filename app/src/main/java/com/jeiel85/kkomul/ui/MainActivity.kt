package com.jeiel85.kkomul.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jeiel85.kkomul.R
import com.jeiel85.kkomul.core.*
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var garden: Garden
    private lateinit var best: Best
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    /** Whether the garden is in front: the caterpillar stands still while it is not. */
    private var awake by mutableStateOf(false)
    private val debuggable by lazy { applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    /**
     * In a build that can be debugged, what happens in the bed is also written to the log (tag "kkomul"), for tools/play.py: while the caterpillar
     * moves, the screen changes too often for a screen-reader dump to be taken, so the script reads this instead. Such a build can also be started
     * with `--ei slow 4`, which makes time run that many times slower, so that the script (whose touches take half a second) can steer.
     */
    private val tell: ((String) -> Unit)? by lazy { if (debuggable) { words: String -> Log.d("kkomul", words); Unit } else null }

    private fun save() = kept.edit { putString("garden", garden.log); putString("best", best.log) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        garden = Garden(kept.getString("garden", "").orEmpty()); best = Best(kept.getString("best", "").orEmpty())
        // (A round that was just made up is written down at once, not only when something happens in it.)
        save()
        val slow = if (debuggable) intent.getIntExtra("slow", 1).coerceIn(1, 8) else 1
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(lightColorScheme(primary = GREEN, onPrimary = PANEL, surface = PANEL, onSurface = INK)) {
                Plot(garden, best, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = ::save, awake = awake, tell = tell, slow = slow)
            }
        }
    }
    override fun onResume() { super.onResume(); awake = true }
    override fun onPause() { awake = false; save(); super.onPause() }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private const val RULES = "애벌레는 한번 출발하면 멈추지 않아요. 화면을 밀거나 화살표를 눌러 가는 쪽을 바꿔요.\n\n" +
    "잎을 먹으면 1점이고 한 마디 길어져요. 먹을수록 조금씩 빨라져요.\n\n" +
    "잎을 다섯 장 먹을 때마다 과일이 잠깐 나와요. 사과는 3점, 딸기는 5점이에요.\n\n" +
    "잎을 여덟 장 먹을 때마다 돌이 하나 생겨요.\n\n" +
    "울타리나 돌, 자기 몸에 부딪히면 끝나요.\n\n" +
    "화면에서 나갔다 오거나 이 창을 닫은 뒤에는 멈춰 있다가, 밀거나 화살표를 누르면 다시 가요."
private val TO = listOf("위로", "오른쪽으로", "아래로", "왼쪽으로")
private val FACING = listOf("위쪽", "오른쪽", "아래쪽", "왼쪽")

/**
 * The whole screen: the score, the bed, the four arrows.
 * `awake` is whether the garden is in front. `open`, `part` and `frozen` are for drawing it as a picture: a panel that is open ("rules", or "record"
 * for an end that was the best so far), how far into its move the caterpillar is, and time standing still.
 * `tell`, if given, is told what happens as it happens (see MainActivity.tell): "start", "turn 1 1" (the way asked for and whether it was taken up),
 * "at 82 0 5 4" (the head's square, the way, the length, the score, after every move), "ate 0 5" (what and the score), "leaf 17", "fruit 30 1", "gone",
 * "stone 44", "over 12 9 13" (score, leaves, length), "again", "held" and "goes" (it waits to be sent on, and is), and where things are on the screen: "grid x0 y0 side" and "key 2 x0 y0 x1 y1".
 * `slow` makes time run that many times slower.
 */
@Composable
fun Plot(garden: Garden, best: Best, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, awake: Boolean = true, open: String = "", part: Float = 0f, frozen: Boolean = false, tell: ((String) -> Unit)? = null, slow: Int = 1) {
    var beat by remember { mutableIntStateOf(0) }
    /** How far into its move the caterpillar is, and the time in ticks since the screen came up (for swaying): both read only where things are drawn. */
    var along by remember { mutableFloatStateOf(part) }
    var time by remember { mutableFloatStateOf(0f) }
    /** The part of a tick that has passed and is not yet counted (kept across pauses). */
    val owed = remember { FloatArray(1) }
    var sheet by rememberSaveable { mutableStateOf(if (open == "record") "" else open) }
    /** Whether the round that just ended was the best so far. */
    var record by remember { mutableStateOf(open == "record") }
    var gulp by remember { mutableStateOf<Gulp?>(null) }
    /**
     * Whether a caterpillar that had set off is waiting to be sent on: after the garden was out of sight, after the rules were open, and when a round
     * that was under way is opened again. It goes on with the next push or arrow, so that nobody comes back to a caterpillar already running.
     */
    var held by remember { mutableStateOf(garden.began && !garden.over) }
    fun hold() { if (garden.began && !garden.over && !held) { held = true; tell?.invoke("held") } }
    // (It is held the moment the garden leaves the front, not a frame later: the screen may not be drawn again before it is gone, and then nothing here would notice.)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hold() }
    val art = Art(
        ImageBitmap.imageResource(R.drawable.head), ImageBitmap.imageResource(R.drawable.body),
        listOf(ImageBitmap.imageResource(R.drawable.leaf), ImageBitmap.imageResource(R.drawable.apple), ImageBitmap.imageResource(R.drawable.berry)), ImageBitmap.imageResource(R.drawable.stone),
    )

    // (The bed is not something Compose watches: whatever changes what is shown counts `beat` up, and it is read here, after it.)
    val g = beat.let { garden }
    val over = g.over; val began = g.began; val score = g.score
    val paused = sheet != "" || !awake || over || frozen

    LaunchedEffect(paused) {
        if (paused) { hold(); return@LaunchedEffect }
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }; val passed = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.1f); last = now
            // (While it waits, only the swaying goes on.)
            time += passed * TICKS; if (held) continue
            owed[0] += passed * TICKS / slow; var changed = false
            while (owed[0] >= 1f && !garden.over) {
                owed[0] -= 1f; val leaves = garden.eaten; val kind = garden.fruitKind; val what = garden.tick()
                if (what and MOVED != 0) { if (what and ATE == 0) gulp = null; tell?.invoke("at ${garden.head} ${garden.way} ${garden.body.size} ${garden.score}"); changed = true }
                if (what and ATE != 0) {
                    val ate = if (garden.eaten > leaves) LEAF else kind
                    gulp = Gulp(garden.head, ate); if (ate == LEAF) sound.eat() else sound.treat()
                    tell?.invoke("ate $ate ${garden.score}"); if (ate == LEAF) tell?.invoke("leaf ${garden.leaf}")
                }
                if (what and FRUIT_CAME != 0) { sound.comes(); tell?.invoke("fruit ${garden.fruit} ${garden.fruitKind}") }
                if (what and FRUIT_WENT != 0) tell?.invoke("gone")
                if (what and STONE_CAME != 0) { sound.stone(); tell?.invoke("stone ${garden.stones.last()}") }
                if (garden.over) {
                    record = best.note(garden.score, garden.body.size); save(); if (what and BUMPED != 0) sound.bump()
                    tell?.invoke("over ${garden.score} ${garden.eaten} ${garden.body.size}"); changed = true
                }
            }
            along = (garden.since + owed[0]) / garden.pace
            if (changed) beat++
        }
    }

    val turn by rememberUpdatedState { to: Int ->
        // (Nothing is steered while a panel is open or after the end, however the touch got here.)
        if (sheet == "" && !garden.over) {
            val waiting = !garden.began; val taken = garden.turn(to); tell?.invoke("turn $to ${if (taken) 1 else 0}")
            if (taken && waiting) { owed[0] = 0f; tell?.invoke("start"); beat++ }
            // (Any push sends a waiting caterpillar on, also one that asks for the way it is going anyway.)
            if (held) { held = false; tell?.invoke("goes") }
        }
    }
    fun again() { garden.again(); record = false; gulp = null; held = false; along = 0f; owed[0] = 0f; save(); tell?.invoke("again"); tell?.invoke("leaf ${garden.leaf}"); beat++ }
    /** (For `tell` only: where a thing is in the window, which is the whole screen.) */
    fun Modifier.told(what: String) = if (tell == null) this else onGloballyPositioned { c -> c.boundsInWindow().let { tell("$what ${it.left.toInt()} ${it.top.toInt()} ${it.right.toInt()} ${it.bottom.toInt()}") } }

    BackHandler(sheet == "rules") { sheet = "" }

    Box(
        Modifier.fillMaxSize().drawBehind { grass() }
            // A push of a finger anywhere turns it that way; one long push can turn it more than once.
            .pointerInput(Unit) {
                // (The first turn of a push takes little; a second one in the same push takes more, so that a finger drifting sideways does not turn it twice.)
                val near = 18.dp.toPx(); var far = near; var pushed = Offset.Zero
                detectDragGestures(onDragStart = { pushed = Offset.Zero; far = near }) { change, by ->
                    change.consume(); pushed += by
                    if (abs(pushed.x) >= far || abs(pushed.y) >= far) { turn(if (abs(pushed.x) > abs(pushed.y)) (if (pushed.x > 0) RIGHT else LEFT) else (if (pushed.y > 0) DOWN else UP)); pushed = Offset.Zero; far = near * 1.8f }
                }
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val wide = maxWidth >= 600.dp && maxWidth > maxHeight
            val low = maxHeight < 600.dp

            @Composable fun Count(modifier: Modifier) = Row(modifier.height(if (low) 48.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "점수 $score" }, verticalAlignment = Alignment.Bottom) {
                    Text("$score", Modifier.clearAndSetSemantics { }, fontSize = if (low) 28.sp else 34.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1)
                    Text("점", Modifier.padding(start = 3.dp, bottom = 5.dp).clearAndSetSemantics { }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .8f), maxLines = 1)
                }
                Spacer(Modifier.width(12.dp))
                if (best.rounds > 0) Text("최고 ${best.most}", Modifier.weight(1f).padding(bottom = 1.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .7f), maxLines = 1) else Spacer(Modifier.weight(1f))
                Round(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
                Round(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
            }
            @Composable fun Bed(modifier: Modifier) = BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
                // (The side of a square, as the bed is drawn: the words before the start lie on the bed's lowest rows, which the caterpillar has not reached yet.)
                val side = minOf(maxWidth / (COLS + 2 * EDGE), maxHeight / (ROWS + 2 * EDGE))
                val says = "텃밭. 애벌레 머리 ${x(g.head) + 1}칸 ${y(g.head) + 1}줄, ${FACING[g.way]}, 길이 ${g.body.size}마디" +
                    (if (g.leaf >= 0) ". 잎 ${x(g.leaf) + 1}칸 ${y(g.leaf) + 1}줄" else "") + (if (g.fruit >= 0) ". ${FOODS[g.fruitKind]} ${x(g.fruit) + 1}칸 ${y(g.fruit) + 1}줄" else "") + (if (g.stones.isNotEmpty()) ". 돌 ${g.stones.size}개" else "")
                Canvas(
                    Modifier.fillMaxSize().semantics { contentDescription = says }
                        .then(if (tell == null) Modifier else Modifier.onGloballyPositioned { c -> c.boundsInWindow().let { b -> val side = cellFor(b.size); val corner = cornerFor(b.size); tell("grid ${(b.left + corner.x).toInt()} ${(b.top + corner.y).toInt()} ${side.toInt()}") } }),
                ) { garden(art, garden, along, time, gulp) }
                if (!over && (!began || (held && !frozen))) Text(
                    if (began) "밀거나 화살표를 누르면 계속 가요" else "밀거나 화살표를 눌러 출발해요", Modifier.offset(y = side * (ROWS / 2f - 1.5f)).clip(RoundedCornerShape(14.dp)).background(PANEL.copy(alpha = .92f)).padding(horizontal = 14.dp, vertical = 7.dp),
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK, maxLines = 1,
                )
            }
            /** An arrow to turn with. It takes the touch as soon as the finger is down. */
            @Composable fun Key(way: Int, modifier: Modifier) = Canvas(
                modifier.told("key $way").clip(RoundedCornerShape(16.dp)).background(PANEL.copy(alpha = .88f))
                    // (The rest of the touch is taken too: a finger that slides off the arrow is not a push on the garden as well.)
                    .pointerInput(way) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume(); turn(way); do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }) } }
                    .semantics { contentDescription = TO[way]; role = Role.Button; onClick { turn(way); true } },
            ) {
                val r = minOf(size.width, size.height) * .2f; val c = Offset(size.width / 2, size.height / 2)
                rotate(way * 90f, c) { drawPath(Path().apply { moveTo(c.x - r, c.y + r * .55f); lineTo(c.x, c.y - r * .55f); lineTo(c.x + r, c.y + r * .55f) }, INK, style = Stroke(r * .42f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }

            if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Bed(Modifier.weight(1.25f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Count(Modifier.fillMaxWidth())
                    // The arrows as a cross, as large as the space lets them be.
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                        val key = minOf(maxWidth / 3, maxHeight / 3, 84.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Key(UP, Modifier.size(key).padding(3.dp))
                            Row { Key(LEFT, Modifier.size(key).padding(3.dp)); Spacer(Modifier.size(key)); Key(RIGHT, Modifier.size(key).padding(3.dp)) }
                            Key(DOWN, Modifier.size(key).padding(3.dp))
                        }
                    }
                }
            } else Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                Count(Modifier.fillMaxWidth()); Bed(Modifier.weight(1f).fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = if (low) 8.dp else 14.dp).height(if (low) 52.dp else 60.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (way in listOf(LEFT, UP, DOWN, RIGHT)) Key(way, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        if (over && sheet == "") Panel("${g.score}점", null) {
            if (g.leaf < 0) Text("텃밭을 다 먹었어요", Modifier.padding(bottom = 4.dp), fontSize = 15.sp, color = INK)
            Text("잎 ${g.eaten}장", fontSize = 15.sp, color = INK)
            Text("길이 ${g.body.size}마디", Modifier.padding(top = 4.dp), fontSize = 15.sp, color = INK)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("최고 ${best.most}점", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK)
                if (record) Text("새 기록", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(WARM).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Button({ again() }, Modifier.padding(top = 16.dp).heightIn(min = 52.dp).widthIn(min = 180.dp)) { Text("다시 하기", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
        if (sheet == "rules") Panel("놀이 방법", { sheet = "" }) {
            Text(RULES, fontSize = 15.sp, lineHeight = 22.sp, color = INK)
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, says, tint = INK) }

/** A panel over the garden. A touch beside it closes it, if it can be closed; one that cannot be closed leaves what shows beside it to be touched. */
@Composable
private fun Panel(title: String, close: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0x99000000)).then(if (close != null) Modifier.pointerInput(close) { detectTapGestures { close() } } else Modifier).safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center,
) {
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(PANEL).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.padding(bottom = 12.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, textAlign = TextAlign.Center)
        content()
    }
}
