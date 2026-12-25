"""Steers the caterpillar by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
While the caterpillar moves the screen changes several times a second, and a screen-reader dump (uiautomator) waits for a quiet second that never comes.
So a moving caterpillar is read from what the debug build writes to the log (tag "kkomul": "start", "turn 1 1", "at 82 0 5 4" (head, way, length, score),
"ate 0 5", "leaf 17", "fruit 30 1", "gone", "stone 44", "over 12 9 13", "again", "held", "goes", and where things are: "grid x0 y0 side", "key 2 x0 y0 x1 y1"),
and the screen itself only where it stands still. The save is read too, in the debug build.
A touch takes the emulator about half a second and a move a third of one, so to steer, the debug build is started four times slower (`--ei slow 4`);
one round is played at the real speed, straight into the fence, to time it.
"""
import queue, re, subprocess, sys, threading, time
from collections import deque
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.kkomul.debug"
OUT.mkdir(parents=True, exist_ok=True)
COLS, ROWS, UP, RIGHT, DOWN, LEFT = 11, 15, 0, 1, 2, 3
DX, DY = (0, 1, 0, -1), (-1, 0, 1, 0)
HAPPENED = ("start", "turn", "at", "ate", "leaf", "fruit", "gone", "stone", "over", "again", "held", "goes")
HINT, ON = "밀거나 화살표를 눌러 출발해요", "밀거나 화살표를 누르면 계속 가요"

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""

class Log:
    """What the debug build says as it happens, each word with the moment it arrived here."""
    def __init__(self):
        subprocess.run(["adb", "logcat", "-c"], check=False, timeout=60)
        self.p = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "kkomul:D"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.q = queue.Queue(); self.all = []; self.grid = None; self.keys = {}
        threading.Thread(target=self.read, daemon=True).start()
    def read(self):
        for line in self.p.stdout: self.q.put((time.time(), line.decode("utf-8", "replace").split()))
    def take(self, wait=0.0):
        """Takes in what was said since the last call; waits up to `wait` seconds for the first of it."""
        got = []
        try:
            got.append(self.q.get(timeout=wait) if wait > 0 else self.q.get_nowait())
            while True: got.append(self.q.get_nowait())
        except queue.Empty: pass
        for t, w in got:
            if not w: continue
            if w[0] == "grid" and len(w) == 4: self.grid = tuple(int(v) for v in w[1:])
            elif w[0] == "key" and len(w) == 6: self.keys[int(w[1])] = tuple(int(v) for v in w[2:])
            elif w[0] in HAPPENED: self.all.append((t, w))
    def said(self, word, since=0.0, until=None): self.take(); return [w for t, w in self.all if w[0] == word and t >= since and (until is None or t < until)]
    def wait(self, word, seconds, since):
        """The first time `word` is said after the moment `since`, waited for up to some seconds from now; None if it is not said."""
        end = time.time() + seconds
        while True:
            x = self.said(word, since)
            if x or time.time() >= end: return x[0] if x else None
            self.take(.3)

def screen(tries=4):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the garden: it is told to wait. A screen that could not be read is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m and tries: x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1); return screen(tries - 1)
    if "<node" not in xml and tries: time.sleep(.3); return screen(tries - 1)
    return xml
def tap(p, rest=.15): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(rest)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.4); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", says(xml)[:30], "| saved:", saved(), "| the log's last words:", [" ".join(w) for t, w in log.all[-25:]], flush=True)
        raise SystemExit(what)
def nodes(xml):
    out = []
    for n in re.findall(r"<node [^>]*>", xml):
        words = re.search(r'content-desc="([^"]+)"', n) or re.search(r'text="([^"]+)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if words and b: out.append((words[1], tuple(int(v) for v in b.groups())))
    return out
def says(xml=None): return [w for w, b in nodes(xml or screen())]
def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
def find(words, xml=None, starts=False):
    b = next((b for w, b in nodes(xml or screen()) if (w.startswith(words) if starts else w == words)), None)
    return middle(b) if b else None
def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
def garden(xml=None):
    """The garden as a still screen tells it: the score, the head's square and its way, the length, the leaf. None while it cannot be read."""
    xml = xml or screen(); g = {"xml": xml, "score": None, "head": None, "panel": None}
    for w in says(xml):
        if x := re.fullmatch(r"점수 (\d+)", w): g["score"] = int(x[1])
        elif x := re.match(r"텃밭\. 애벌레 머리 (\d+)칸 (\d+)줄, (위쪽|오른쪽|아래쪽|왼쪽), 길이 (\d+)마디(?:\. 잎 (\d+)칸 (\d+)줄)?", w):
            g["head"] = (int(x[2]) - 1) * COLS + int(x[1]) - 1; g["way"] = ("위쪽", "오른쪽", "아래쪽", "왼쪽").index(x[3]); g["long"] = int(x[4]); g["leaf"] = (int(x[6]) - 1) * COLS + int(x[5]) - 1 if x[5] else -1
        elif x := re.fullmatch(r"(\d+)점", w): g["panel"] = "over"; g["total"] = int(x[1])
    return g if g["score"] is not None and (g["head"] is not None or g["panel"]) else None
def saved():
    """What is written down (the debug build only): the round's parts as its log has them, and the best."""
    s = save(); a = re.search(r'name="garden">([^<]*)<', s); b = re.search(r'name="best">1;(\d+);(\d+);(\d+)<', s)
    p = a[1].split(";") if a else None
    return ({"over": p[4] == "1", "began": p[3] == "1", "score": int(p[5]), "eaten": int(p[6]), "leaf": int(p[8]), "body": [int(v) for v in p[15].split(".")], "stones": [int(v) for v in p[16].split(".")] if p[16] else []} if p and len(p) == 17 else None,
            tuple(int(v) for v in b.groups()) if b else None)
def start(fresh=False, slow=1):
    """Opens the garden, `fresh` with nothing written down at all (the debug build only). Gives the garden as it came up."""
    sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.kkomul.ui.MainActivity" + (f" --ei slow {slow}" if slow > 1 else "")); began = time.time(); g = garden()
    while not g:
        if time.time() - began > 40: check(False, "the garden came up")
        time.sleep(1); g = garden()
    return g
def key(way): k = log.keys[way]; sh(f"input tap {(k[0] + k[2]) // 2} {(k[1] + k[3]) // 2}")
def beside(s, w): x, y = s % COLS + DX[w], s // COLS + DY[w]; return y * COLS + x if 0 <= x < COLS and 0 <= y < ROWS else -1
def toward(body, stones, goal, way):
    """The first step of the shortest free way from the head to `goal`, never back on itself; None if there is none."""
    blocked = set(body[:-1]) | set(stones); first = {}; todo = deque()
    for w in range(4):
        n = beside(body[0], w)
        if w != (way + 2) % 4 and n >= 0 and n not in blocked: first[n] = w; todo.append(n)
    while todo:
        s = todo.popleft()
        if s == goal: return first[s]
        for w in range(4):
            n = beside(s, w)
            if n >= 0 and n not in blocked and n not in first: first[n] = first[s]; todo.append(n)
    return None
class Worm:
    """The caterpillar as the log's moves make it: its squares, head first, and the way it goes."""
    def __init__(self, body): self.body = list(body); self.way = UP; self.read = len(log.all)
    def follow(self):
        """Takes in the moves the log has told of since the last call. Gives how many there were, or -1 once the round is over."""
        log.take(); new = log.all[self.read:]; self.read = len(log.all); n = 0
        for t, w in new:
            if w[0] == "at": self.body.insert(0, int(w[1])); self.way = int(w[2]); del self.body[int(w[3]):]; n += 1
            elif w[0] == "over": return -1
        return n
def stones(): return [int(w[1]) for w in log.said("stone")]
def steer(worm, goal, moves, until):
    """Steers towards `goal()` (the square wanted now) with the arrows, asked after every move the log tells of, for at most `moves` moves, until `until()` holds or the round is over."""
    for _ in range(moves):
        end = time.time() + 12; n = 0
        while n == 0 and time.time() < end: log.take(.3); n = worm.follow()
        if n < 0: return
        if n == 0: check(False, "the caterpillar moves on (the log tells of every move)")
        time.sleep(.05)
        if until(): return
        w = toward(worm.body, stones(), goal(), worm.way)
        if w is not None and w != worm.way: key(w)
def hold():
    """Stops a moving caterpillar at once by opening the rules, so that the script can look around without it running on into something."""
    t = time.time(); tap(RULES); check(log.wait("held", 6, t) is not None, "opening the rules holds the caterpillar"); worm.follow()
def go():
    """Sends a waiting caterpillar on, the way that has the longest free run ahead. Gives the moment before."""
    worm.follow(); blocked = set(worm.body[:-1]) | set(stones()); runs = {}
    for w in range(4):
        if w == (worm.way + 2) % 4: continue
        n = 0; at = beside(worm.body[0], w)
        while at >= 0 and at not in blocked: n += 1; at = beside(at, w)
        runs[w] = n
    t = time.time(); key(max(runs, key=runs.get)); check(log.wait("goes", 6, t) is not None, "an arrow sends a waiting caterpillar on"); return t

adb("install", "-r", DEBUG); log = Log()
g = start(fresh=True, slow=4); shot("1-start"); log.take(); s, b = saved()
check(g["score"] == 0 and g["head"] == 8 * COLS + 5 and g["way"] == UP and g["long"] == 3 and named(HINT, g["xml"]), "a new garden: the caterpillar waits in the middle, three long, looking up")
check(s is not None and not s["began"] and not s["over"] and s["body"] == [93, 104, 115] and s["leaf"] == g["leaf"] and b == (0, 0, 0), f"and it is written down before anything happens: {s}")
check(log.grid is not None and len(log.keys) == 4 and not log.said("at"), f"the bed and four arrows are laid out ({log.grid}, {sorted(log.keys)}), and nothing moves before a push")
RULES = find("놀이 방법", g["xml"])
tap(RULES); check(lambda: named("애벌레는 한번 출발하면", starts=True), "the rules open"); shot("2-rules"); sh("input keyevent 4"); check(lambda: named(HINT), "back closes them")
tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off")
g = start(slow=4); check(named("소리 켜기", g["xml"]), "and stays off"); tap(find("소리 켜기")); check(lambda: named("소리 끄기"), "and on again")

# A push of the finger sets it off; back on itself is not a way to set off.
x0, y0, side = log.grid; mid = (x0 + side * COLS // 2, y0 + side * ROWS // 2); worm = Worm(s["body"]); t0 = time.time()
sh(f"input swipe {mid[0]} {mid[1]} {mid[0]} {mid[1] + 300} 200"); time.sleep(1.5)
check(log.said("turn", t0) and log.said("turn", t0)[0][1:] == ["2", "0"] and not log.said("start", t0), "a push down, back on itself, does not set it off")
t1 = time.time(); sh(f"input swipe {mid[0]} {mid[1]} {mid[0] + 300} {mid[1]} 200")
check(log.wait("start", 5, t1) is not None, "a push to the right sets it off"); first = log.wait("at", 8, t1)
check(first is not None and first[1:3] == [str(8 * COLS + 6), "1"], f"its first move is one square to the right: {first}")

# It is steered to five leaves with the arrows: each makes it a point richer and a segment longer, and the fifth brings a fruit.
def leaf(): x = log.said("leaf", t0); return int(x[-1][1]) if x else s["leaf"]
def fruit(): x = [w for t, w in log.all if w[0] in ("fruit", "gone") or (w[0] == "ate" and w[1] != "0")]; return int(x[-1][1]) if x and x[-1][0] == "fruit" else -1
steer(worm, leaf, 160, lambda: len(log.said("ate", t0)) >= 5); hold()
ate = log.said("ate", t0); check(len(ate) >= 5 and [w[1:] for w in ate[:5]] == [["0", str(n)] for n in range(1, 6)] and not log.said("over", t0), f"five leaves, a point each: {[' '.join(w) for w in ate[:5]]}")
check(len(worm.body) == 3 + len(ate) and log.said("fruit", t0) and log.said("fruit", t0)[0][2] == "1", f"it is {len(worm.body)} long, and an apple lies in the bed: {log.said('fruit', t0)}")
sh("input keyevent 4"); check(lambda: named(ON), "with the rules closed it waits to be sent on"); g = garden(); shot("3-fruit")
check(g["head"] == worm.body[0] and g["long"] == len(worm.body) and g["score"] == int(log.said("at", t0)[-1][4]), f"the screen says what the log said: square {g['head']}, {g['long']} long, {g['score']} points")
# Towards the apple: it is three points if it is reached before it goes.
go(); steer(worm, lambda: fruit() if fruit() >= 0 else leaf(), 40, lambda: fruit() < 0); hold(); sh("input keyevent 4")
apple = [w for w in log.said("ate", t0) if w[1] == "1"]; check(bool(apple) != bool(log.said("gone", t0)), f"the apple was eaten or went: {apple}, {log.said('gone', t0)}")
if apple: ate = log.said("ate", t0); check(int(apple[0][2]) == 3 + sum(1 for w in ate[:ate.index(apple[0])] if w[1] == "0"), f"an apple is three points: {apple[0]}")

# Out of sight it stands still, and it waits to be sent on when the garden is back.
t = go(); check(log.wait("at", 8, t) is not None, "it goes on"); home = time.time(); sh("input keyevent 3"); away = time.time(); time.sleep(5); sh(f"am start -W -n {PKG}/com.jeiel85.kkomul.ui.MainActivity"); time.sleep(3)
log.take(); during = [w for t, w in log.all if w[0] == "at" and t > away + 2]; check(not during and log.said("held", home), f"nothing moves while the garden is out of sight, nor when it is back ({during[:3]})")
worm.follow(); last = log.said("at", t0)[-1]; g = garden(); shot("4-waiting")
check(g is not None and named(ON, g["xml"]) and g["head"] == worm.body[0] and g["long"] == len(worm.body), f"it waits where it was: the screen says square {g and g['head']}, the log said {last}")
s2, b = saved(); check(s2 is not None and s2["began"] and not s2["over"] and s2["body"] == worm.body and s2["score"] == g["score"], f"and that is what is written down: {s2 and s2['body'][:4]}, {s2 and s2['score']} points")
# Opened anew in the middle of a round, it is the same round, waiting.
g = start(slow=4); check(named(ON, g["xml"]) and g["head"] == worm.body[0] and g["long"] == len(worm.body) and g["score"] == s2["score"] and not log.said("at", away + 2), "closed and opened again, the round is as it was and waits")

# Straight on into the fence: the round is over, counted and written down.
t2 = time.time(); key(worm.way); check(log.wait("goes", 6, t2) is not None, "the arrow of the way it is going sends it on too")
over = log.wait("over", 90, t2); check(over is not None, "left alone it runs into something and the round is over")
score, eaten, long = (int(v) for v in over[1:4]); fruits = [w for w in log.said("ate", t0) if w[1] != "0"]
check(long == 3 + eaten + len(fruits) and score == eaten + sum(3 if w[1] == "1" else 5 for w in fruits) and eaten == len([w for w in log.said("ate", t0) if w[1] == "0"]), f"the end as the log has it: {score} points, {eaten} leaves, {long} long")
check(lambda: (garden() or {}).get("panel") == "over", "the end panel comes up"); g = garden(); shot("5-over")
check(g["total"] == score and g["score"] == score and named(f"잎 {eaten}장", g["xml"]) and named(f"길이 {long}마디", g["xml"]) and named("새 기록", g["xml"]) and named(f"최고 {score}점", g["xml"]), "the panel says what happened, and it is the best so far")
s3, b = saved(); check(s3 is not None and s3["over"] and b == (score, 1, long), f"written down: the round is over, the best {b}")
t3 = time.time(); tap(find("다시 하기", g["xml"])); check(log.wait("again", 5, t3) is not None, "again"); g = garden()
check(g is not None and g["score"] == 0 and g["long"] == 3 and named(HINT, g["xml"]) and named(f"최고 {score}", g["xml"]), "a new round waits, the best stays in the corner")

# At its real speed: straight up into the fence, eight squares at eighteen ticks each.
g = start(); t4 = time.time(); key(UP); over = log.wait("over", 12, t4); moves = [t for t, w in log.all if w[0] == "at" and t >= t4]
check(over is not None and len(moves) == 8, f"at its real speed it reaches the fence after eight moves ({len(moves)} told)")
took = moves[-1] - moves[0]; check(1.6 <= took <= 3.0, f"the seven moves after the first take about 2.1 s: {took:.2f} s")
check(lambda: (garden() or {}).get("panel") == "over", "and the round is over"); best = saved()[1]; check(best is not None and best[0] == score and best[1] == 2, f"a second round is counted, the best stays: {best}")

# Other shapes of screen: opened anew in each, the bed and the four arrows are whole on the screen and large enough.
def whole(what, dp, wide, high):
    log.take(); log.grid = None; log.keys.clear(); start(); log.take(); x0, y0, side = log.grid or (0, 0, 0); boxes = list(log.keys.values()) + [(x0, y0, x0 + side * COLS, y0 + side * ROWS)]
    small = [k for k in log.keys.values() if k[2] - k[0] < 48 * dp or k[3] - k[1] < 44 * dp]; out = [k for k in boxes if k[0] < 0 or k[1] < 0 or k[2] > wide or k[3] > high]
    shot(what.replace(" ", "-")); check(len(log.keys) == 4 and side >= 16 * dp and not small and not out, f"{what}: the bed (squares of {side} px) and four arrows, none too small {small[:2]} or off the screen {out[:2]}")
sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 2.0, 720, 1280)
sh("wm size reset; wm density reset; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); whole("on its side", 2.625, 2400, 1080)
sh("settings put system user_rotation 0"); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", 2.625, 1080, 2400)
sh("settings put system font_scale 1.0"); time.sleep(1); start(); log.take(); UPKEY = middle(log.keys[UP])

# The release build says nothing to the log: it is sent up into the fence, and the end panel is read.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.kkomul"
g = start(); check(g["score"] == 0 and g["long"] == 3 and named(HINT, g["xml"]), "the release build opens on a new garden")
tap(UPKEY); check(lambda: (garden() or {}).get("panel") == "over", "the release build's caterpillar sets off and reaches the fence", seconds=20); shot("9-release")
# (Only this app's crashes: another app of the emulator may well have crashed meanwhile.)
crashes = adb("logcat", "-b", "crash", "-d"); bad = [l for l in crashes.splitlines() if "com.jeiel85.kkomul" in l]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)
