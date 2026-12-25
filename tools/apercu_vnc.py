"""Pictures of a VNC session: the side column (keyboard, touchpad, shortcuts), and landscape.

The VNC server is the CI machine itself (10.0.2.2 from the emulator), see apercu.yml.
Machines and passwords are throwaway. Pictures go to the same folder as apercu.py.
"""
import re, subprocess, sys, time

PKG = "fr.amnconseil.remotalis.debug"
OUT = "apercu"


def adb(*args, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=90)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(cmd):
    return adb("shell", cmd)


def nodes():
    sh("uiautomator dump /sdcard/u.xml")
    xml = sh("cat /sdcard/u.xml")
    out = []
    for m in re.finditer(r"<node [^>]*>", xml):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(0)))
        b = [int(v) for v in re.findall(r"\d+", a.get("bounds", ""))]
        if len(b) == 4:
            out.append((a.get("text", ""), a.get("content-desc", ""), a.get("class", ""), b))
    return out


def find(label, timeout=20, part=False):
    end = time.time() + timeout
    while time.time() < end:
        ns = nodes()
        for t, d, c, b in ns:
            if label in (t, d) or (part and (label.lower() in t.lower() or label.lower() in d.lower())):
                return b
        if any(t == "Wait" for t, *_ in ns):
            b = next(b for t, _, _, b in ns if t == "Wait")
            sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}")
        time.sleep(1)
    print("NOT FOUND:", label, "| on screen:", [t or d for t, d, _, _ in nodes() if t or d][:40], flush=True)
    return None


def tap(label, **kw):
    b = find(label, **kw)
    if b:
        sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}")
        time.sleep(1.5)
    return bool(b)


def shot(name):
    time.sleep(1.5)
    data = adb("exec-out", "screencap", "-p", binary=True)
    open(f"{OUT}/{name}.png", "wb").write(data)
    print("picture", name, flush=True)


def tap_nth(label, n, timeout=20):
    """Taps the n-th node (0 = first) whose text or description is exactly this label."""
    end = time.time() + timeout
    while time.time() < end:
        matches = [b for t, d, c, b in nodes() if label in (t, d)]
        if len(matches) > n:
            sh(f"input tap {(matches[n][0]+matches[n][2])//2} {(matches[n][1]+matches[n][3])//2}")
            time.sleep(1.5)
            return True
        time.sleep(1)
    print("NOT FOUND (nth):", label, n, flush=True)
    return False


def type_into(label, text):
    if tap(label):
        sh(f"input text '{text}'")
        time.sleep(1)
        sh("input keyevent 111")  # Escape: closes the keyboard
        time.sleep(1)


start = f"am start -n {PKG}/com.mremotedroid.app.MainActivity"
sh(start)
find("Remotalis", 60)
tap("Ajouter une connexion")
find("Partage d’écran", 20, part=True)
shot("20-ajouter-vnc")
# the server is found on the network: its card offers the VNC kind with its own button
tap("Ajouter")
time.sleep(3)
# the add screen stays open after adding: go back to the list
sh("input keyevent BACK")
time.sleep(2)
shot("21-liste")
# the VNC machine is named after its address, ip-10-0-2-2 (the SSH one is 10.0.2.2)
tap("ip-10-0-2-2")
shot("21b-fiche-vnc")
tap("Ouvrir la session")
if find("Mot de passe", 8):
    type_into("Mot de passe", "essai")
    tap("Se connecter", timeout=5) or tap("OK", timeout=5)
find("Pavé tactile", 60)
time.sleep(10)
shot("22-session-vnc")
tap("Clavier")
time.sleep(3)
shot("23-clavier-ouvert")
tap("Clavier")
time.sleep(2)
tap("Raccourcis")
time.sleep(2)
shot("24-menu-raccourcis")
sh("input keyevent BACK")
time.sleep(1)
sh("settings put system accelerometer_rotation 0")
sh("settings put system user_rotation 1")
time.sleep(6)
shot("25-paysage")
log = adb("logcat", "-d", "-s", "AndroidRuntime:E")
crashed = "FATAL EXCEPTION" in log
print(log if crashed else "no crash")
sys.exit(1 if crashed else 0)
