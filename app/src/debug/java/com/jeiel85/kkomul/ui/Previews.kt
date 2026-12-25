package com.jeiel85.kkomul.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.kkomul.core.*

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds and time stands still in all of them. */
@Composable
private fun Screen(at: () -> Garden, best: String = "", open: String = "", part: Float = 0f) {
    val sound = remember { object : Sounds { override fun eat() {}; override fun treat() {}; override fun comes() {}; override fun stone() {}; override fun bump() {} } }
    MaterialTheme(lightColorScheme(primary = GREEN, onPrimary = PANEL, surface = PANEL, onSurface = INK)) {
        Plot(remember { at() }, remember { Best(best) }, sound, true, {}, {}, open = open, part = part, frozen = true)
    }
}

/**
 * A round played by a simple hand until `until` says it is worth looking at (or it is over): towards the leaf or the fruit by the shortest free way,
 * else whichever step is free. Asked just before every move.
 */
private fun round(seed: Int, until: (Garden) -> Boolean): Garden {
    val g = Garden(seed = seed); g.turn(UP); val dx = intArrayOf(0, 1, 0, -1); val dy = intArrayOf(-1, 0, 1, 0)
    fun beside(s: Int, w: Int): Int { val nx = x(s) + dx[w]; val ny = y(s) + dy[w]; return if (nx in 0 until COLS && ny in 0 until ROWS) square(nx, ny) else -1 }
    var guard = 0
    while (!g.over && guard++ < 400_000) {
        if (g.since == g.pace - 1) {
            val blocked = HashSet(g.body.dropLast(1)); blocked.addAll(g.stones); val goals = setOfNotNull(g.leaf.takeIf { it >= 0 }, g.fruit.takeIf { it >= 0 })
            val first = IntArray(COLS * ROWS) { -1 }; val queue = ArrayDeque<Int>(); var found = -1
            for (w in 0..3) { val n = beside(g.head, w); if (n >= 0 && n !in blocked && first[n] < 0) { first[n] = w; queue.add(n) } }
            while (queue.isNotEmpty() && found < 0) { val s = queue.removeFirst(); if (s in goals) found = first[s] else for (w in 0..3) { val n = beside(s, w); if (n >= 0 && n !in blocked && first[n] < 0) { first[n] = first[s]; queue.add(n) } } }
            val w = if (found >= 0) found else (0..3).firstOrNull { beside(g.head, it).let { n -> n >= 0 && n !in blocked } } ?: g.way
            if (w != g.way) g.turn(w)
        }
        g.tick(); if (g.since == 0 && until(g)) break
    }
    return g
}

@Preview(widthDp = 411, heightDp = 914) @Composable fun First() = Screen({ Garden(seed = 7) })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Early() = Screen({ round(3) { it.eaten == 4 && it.way != UP } }, best = "1;23;3;19", part = .5f)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Fruit() = Screen({ round(5) { it.fruit >= 0 && it.eaten >= 10 } }, best = "1;23;3;19", part = .3f)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Long() = Screen({ round(11) { it.eaten >= 26 } }, best = "1;23;3;19", part = .7f)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Over() = Screen({ round(4) { false } }, best = "1;23;3;19")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Record() = Screen({ round(4) { false } }, best = "1;61;4;44", open = "record")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Rules() = Screen({ round(3) { it.eaten == 4 } }, open = "rules")
@Preview(widthDp = 914, heightDp = 411) @Composable fun Wide() = Screen({ round(5) { it.fruit >= 0 && it.eaten >= 10 } }, best = "1;23;3;19", part = .4f)
@Preview(widthDp = 320, heightDp = 480) @Composable fun Small() = Screen({ round(3) { it.eaten == 9 } }, part = .5f)
