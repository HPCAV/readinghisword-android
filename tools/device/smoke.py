#!/usr/bin/env python3
"""Drives the installed debug app on a connected emulator through its main screens, saves a screenshot of
each, and fails if the app crashes. Used by CI (.github/workflows/device.yml). No dependencies beyond adb."""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = os.environ.get("RHW_PKG", "com.readinghisword.app.debug")
OUT = sys.argv[1] if len(sys.argv) > 1 else "device-shots"
os.makedirs(OUT, exist_ok=True)
log = []


def adb(*args, check=True, capture=True):
    r = subprocess.run(["adb", *args], capture_output=capture, text=True)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)}: {r.stderr}")
    return r.stdout


def shot(name):
    path = os.path.join(OUT, name + ".png")
    with open(path, "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    log.append(f"shot {name}")


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
    try:
        return list(ET.fromstring(xml[xml.index("<?xml"):] if "<?xml" in xml else xml).iter("node"))
    except Exception:
        return []


def bounds(n):
    return tuple(map(int, re.findall(r"\d+", n.get("bounds"))))


def find(pattern, timeout=15, lowest=False):
    """First node whose text or description matches; with lowest, the one nearest the bottom (the nav bar)."""
    rx = re.compile(pattern)
    end = time.time() + timeout
    while time.time() < end:
        hits = [n for n in nodes() if any(rx.search(n.get(a, "")) for a in ("text", "content-desc"))]
        if hits:
            return max(hits, key=lambda n: bounds(n)[3]) if lowest else hits[0]
        time.sleep(1)
    return None


def scroll_to(pattern, swipes=12):
    """Swipes up until pattern is on screen."""
    for _ in range(swipes):
        if find(pattern, timeout=2):
            return True
        adb("shell", "input", "swipe", "500", "1600", "500", "700", "400")
        time.sleep(0.8)
    return find(pattern, timeout=2) is not None


def tap(pattern, timeout=15, required=True, lowest=False):
    n = find(pattern, timeout, lowest)
    if n is None:
        if required:
            raise RuntimeError("not found: " + pattern)
        log.append(f"skip (not found) {pattern}")
        return False
    x1, y1, x2, y2 = bounds(n)
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    log.append(f"tap {pattern}")
    time.sleep(1.5)
    return True


def crashed():
    out = adb("logcat", "-d", "-b", "crash", check=False)
    return PKG in out and "FATAL EXCEPTION" in out, out


def main():
    adb("wait-for-device", check=False)
    adb("logcat", "-c", check=False)
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/com.readinghisword.app.MainActivity")
    time.sleep(3)
    shot("01-first-run")
    # A cold emulator can take a while to draw the first frame, and may show a system dialog
    # ("isn't responding", "Wait") over the app: dismiss it and start the app again, up to three times.
    for attempt in range(5):
        if tap(r"^Continue$", timeout=40, required=False):
            break
        texts = [n.get("text") for n in nodes() if n.get("text")]
        log.append(f"first run not found (attempt {attempt + 1}); on screen: {texts[:20]}")
        print(log[-1])
        # Another app's "isn't responding" dialog (often the launcher on a cold emulator): close that app.
        for b in (r"^Close app$", r"^OK$", r"^Wait$"):
            if tap(b, timeout=1, required=False):
                break
        adb("shell", "am", "broadcast", "-a", "android.intent.action.CLOSE_SYSTEM_DIALOGS", check=False)
        adb("shell", "am", "start", "-W", "-n", f"{PKG}/com.readinghisword.app.MainActivity", check=False)
        time.sleep(5)
    else:
        raise RuntimeError("not found: ^Continue$")
    time.sleep(2)
    shot("02-today")
    tap(r"^Lessons$", lowest=True)
    shot("03-lessons")
    tap(r"In the Beginning")
    shot("04-series")
    tap(r"^Genesis 1$", required=False) or tap(r"^Genesis")
    time.sleep(4)
    shot("05-lesson")
    if find(r"Webpage not available|ERR_", timeout=2):
        raise RuntimeError("the lesson outline did not load in the WebView")
    adb("shell", "input", "swipe", "500", "1500", "500", "500", "300")
    time.sleep(1)
    shot("06-lesson-scrolled")
    tap(r"^Study$", lowest=True)
    time.sleep(1)
    shot("07-bible-home")
    scroll_to(r"^John$")
    tap(r"^John$")
    shot("08-chapters")
    tap(r"^3$")
    time.sleep(2)
    shot("09-john-3")
    tap(r"^BSB$", required=False)
    time.sleep(2)
    shot("10-john-3-kjv-bsb")
    tap(r"^16 |^16\. ", required=False)
    time.sleep(2)
    shot("11-verse-sheet")
    if tap(r"^Study helps$", required=False):
        time.sleep(2)
        shot("11b-study-helps")
        adb("shell", "input", "keyevent", "4")
    else:
        adb("shell", "input", "keyevent", "4")
    tap(r"^Notes$", lowest=True)
    shot("12-notes")
    tap(r"^More$", lowest=True)
    shot("13-more")
    if tap(r"^Your data$", required=False):
        shot("13b-your-data")
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
    if tap(r"^Sermons$", required=False):
        time.sleep(2)
        shot("13c-sermons")
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
    tap(r"^Plan$", lowest=True, required=False)
    if tap(r"Start a reading plan", required=False):
        time.sleep(1)
        shot("13d-plan-setup")
        adb("shell", "input", "keyevent", "4")
    # A readinghisword.com link opens the app at that verse (App Links).
    adb("shell", "am", "start", "-W", "-a", "android.intent.action.VIEW", "-d",
        "'https://readinghisword.com/study/#/john/3/16'", PKG, check=False)
    time.sleep(3)
    shot("13e-site-link-john-3-16")
    # The link must open this app (not a browser); the screenshot shows the verse. The text check is a log line only:
    # uiautomator sometimes can't dump this screen while the list settles.
    focus = adb("shell", "dumpsys", "window", "displays", check=False)
    if PKG + "/" not in "".join(l for l in focus.splitlines() if "mCurrentFocus" in l or "mFocusedApp" in l):
        raise RuntimeError("a readinghisword.com link did not open the app")
    log.append("site link shows John 3: " + str(find(r"John 3|For God so loved", timeout=5) is not None))
    links = adb("shell", "pm", "get-app-links", PKG, check=False)
    log.append("app links: " + " ".join(links.split()))
    print(log[-1])
    # Arabic, right to left
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "ar", check=False)
    time.sleep(3)
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/com.readinghisword.app.MainActivity")
    time.sleep(3)
    shot("14-arabic")
    bad, out = crashed()
    with open(os.path.join(OUT, "log.txt"), "w") as f:
        f.write("\n".join(log) + "\n\n" + out)
    if bad:
        print(out)
        sys.exit("The app crashed")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        shot("99-failure")
        bad, out = crashed()
        with open(os.path.join(OUT, "log.txt"), "w") as f:
            f.write("\n".join(log) + f"\n\nERROR: {e}\n\n" + out)
        print("\n".join(log))
        print(out)
        sys.exit(str(e))
