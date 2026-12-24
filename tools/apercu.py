"""Drives the debug app on an emulator through its real screens and saves pictures of them.

The SSH server is the CI machine itself (10.0.2.2 from the emulator).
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


def type_into(label, text):
    if tap(label):
        sh(f"input text '{text}'")
        time.sleep(1)
        sh("input keyevent 111")  # Escape: closes the keyboard
        time.sleep(1)


# the emulator's own launcher may be too slow and ask to be closed
sh("settings put global hide_error_dialogs 1")
sh("settings put secure immersive_mode_confirmations confirmed")
time.sleep(20)
sh("input keyevent HOME")
time.sleep(5)
sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
sh(f"cmd locale set-app-locales {PKG} --locales fr")
# sessions are kept out of pictures by default: allow them here
prefs = '<map><boolean name="hide_content" value="false" /></map>'
subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs && cat > shared_prefs/session_ui.xml'"], input=prefs.encode())
adb("logcat", "-c")
start = f"am start -n {PKG}/com.mremotedroid.app.MainActivity"
sh(start)
find("Remotalis", 60)
shot("01-vide")
tap("Ajouter une connexion")
find("Ajouter", 60)
time.sleep(12)
shot("02-ajouter")
tap("Ajouter")
sh("input keyevent BACK")
time.sleep(1)
shot("03-accueil")
tap("10.0.2.2", part=True)
shot("04-fiche")
tap("Ouvrir la session")
type_into("Nom d'utilisateur", "demo")
type_into("Mot de passe", "demo-essai")
shot("05-modifier")
tap("Enregistrer")
tap("10.0.2.2", part=True)
tap("État")
tap("Faire confiance", timeout=25, part=True) or tap("Se connecter", timeout=2, part=True)
find("Processeur", 40)
time.sleep(12)
shot("06-etat")
sh("input keyevent BACK")
time.sleep(1)
tap("10.0.2.2", part=True)
tap("Ouvrir la session")
time.sleep(8)
shot("07-terminal")
sh(start)
time.sleep(2)
shot("08-accueil-session")
sh("cmd uimode night yes")
time.sleep(3)
shot("09-accueil-sombre")
sh("cmd uimode night no")
sh(f"am start -a android.intent.action.VIEW -d freerdp://demo.local -n {PKG}/com.freerdp.freerdpcore.presentation.SessionActivity")
time.sleep(6)
shot("10-bureau")
tap("Menu de la session", timeout=6) or tap("Menu de session", timeout=4) or tap("Menu", timeout=4, part=True)
shot("11-bureau-menu")
sh("input keyevent BACK")
sh("settings put system accelerometer_rotation 0")
sh("settings put system user_rotation 1")
time.sleep(4)
tap("Menu de la session", timeout=6)
shot("12-bureau-paysage")
log = adb("logcat", "-d", "-s", "AndroidRuntime:E")
crashed = "FATAL EXCEPTION" in log
print(log if crashed else "no crash")
sys.exit(1 if crashed else 0)
