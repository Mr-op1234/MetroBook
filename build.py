"""Test the booking logic, then build a signed APK. No Gradle and no downloads.

    python build.py          run the tests and build build/MetroBook.apk (debug key)
    python build.py install  do the same, then install it on the phone connected by USB
    python build.py release  run the tests and build build/MetroBook-<version>.apk (your key)
    python build.py test     run the tests only (needs a JDK, not the Android SDK)

A release is signed with ~/MetroBook-release.jks, or the file named in METROBOOK_KEYSTORE. It is
created on the first release. You are asked for its password, which is never stored.
"""
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

PLATFORM = "android-36"
MIN_BUILD_TOOLS = 34
MIN_SDK = "26"
RELEASE_ALIAS = "metrobook"
PACKAGE = "local.metrobook"
# What to tell the user when Android refuses the app.
INSTALL_PROBLEMS = {
    "INSTALL_FAILED_UPDATE_INCOMPATIBLE":
        "A copy signed with a different key is already installed. Removing it erases its\n"
        f"saved account, routes and cards. To remove it: adb uninstall {PACKAGE}",
    "INSTALL_FAILED_VERSION_DOWNGRADE":
        "A newer version is already installed. Update your copy of the code, or remove the\n"
        f"installed app (this erases its saved data): adb uninstall {PACKAGE}",
    "INSTALL_FAILED_USER_RESTRICTED":
        "The phone did not allow the install. Unlock it, accept any prompt, and check for an\n"
        "'Install via USB' setting in Developer options.",
    "INSTALL_FAILED_VERIFICATION_FAILURE":
        "The phone's app verification, such as Play Protect, refused the app.",
}

here = Path(__file__).resolve().parent
out = here / "build"
windows = os.name == "nt"


def run(*args):
    subprocess.run([str(a) for a in args], check=True)


def jdk_tool(name):
    """A JDK program, taken from JAVA_HOME or else from PATH."""
    home = os.environ.get("JAVA_HOME")
    if home:
        return Path(home) / "bin" / (name + (".exe" if windows else ""))
    found = shutil.which(name)
    if found:
        return found
    sys.exit("Install JDK 17 or newer, then set JAVA_HOME.")


def android_sdk():
    for variable in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(variable):
            return Path(os.environ[variable])
    if windows:
        return Path(os.environ["LOCALAPPDATA"]) / "Android" / "Sdk"
    if sys.platform == "darwin":
        return Path.home() / "Library" / "Android" / "sdk"
    return Path.home() / "Android" / "Sdk"


def newest_build_tools(sdk):
    versions = []
    for folder in (sdk / "build-tools").glob("*"):
        parts = folder.name.split(".")
        if all(p.isdigit() for p in parts) and int(parts[0]) >= MIN_BUILD_TOOLS:
            versions.append(([int(p) for p in parts], folder))
    if not versions:
        sys.exit(f"Install Android build-tools {MIN_BUILD_TOOLS} or newer in {sdk}.")
    return max(versions)[1]


def debug_keystore():
    """The standard Android debug key, created if this computer does not have one yet."""
    keystore = Path.home() / ".android" / "debug.keystore"
    if not keystore.exists():
        keystore.parent.mkdir(parents=True, exist_ok=True)
        run(jdk_tool("keytool"), "-genkeypair", "-keystore", keystore,
            "-storepass", "android", "-keypass", "android", "-alias", "androiddebugkey",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
            "-dname", "CN=Android Debug,O=Android,C=US")
    return keystore


def release_keystore():
    """Your private signing key. keytool asks for a new password when it creates the file."""
    chosen = os.environ.get("METROBOOK_KEYSTORE")
    keystore = Path(chosen) if chosen else Path.home() / "MetroBook-release.jks"
    if keystore.resolve().is_relative_to(here):
        sys.exit("Keep the release key outside the project folder.")
    if not keystore.exists():
        print(f"Creating your release key: {keystore}")
        print("Choose a password of 6 or more characters. Nothing shows while you type.")
        run(jdk_tool("keytool"), "-genkeypair", "-keystore", keystore, "-alias", RELEASE_ALIAS,
            "-keyalg", "RSA", "-keysize", "4096", "-validity", "10000",
            "-dname", "CN=MetroBook")
    return keystore


def version_name():
    manifest = (here / "AndroidManifest.xml").read_text(encoding="utf-8")
    return re.search(r'android:versionName="([^"]+)"', manifest)[1]


def find_adb():
    adb = android_sdk() / "platform-tools" / ("adb.exe" if windows else "adb")
    if adb.exists():
        return adb
    found = shutil.which("adb")
    if found:
        return found
    sys.exit("Install the Android SDK platform-tools, which include adb.")


def connected_phone(adb):
    """The serial number of the one phone to install on, or exit explaining what is wrong."""
    listing = subprocess.run([str(adb), "devices"], check=True, capture_output=True,
                             text=True).stdout
    states = {}
    for line in listing.splitlines():
        parts = line.split("\t")
        if len(parts) == 2:
            states[parts[0]] = parts[1].strip()
    ready = [serial for serial, state in states.items() if state == "device"]
    chosen = os.environ.get("ANDROID_SERIAL")
    if chosen:
        if chosen in ready:
            return chosen
        sys.exit(f"The phone named in ANDROID_SERIAL ({chosen}) is not ready.")
    if len(ready) == 1:
        return ready[0]
    if ready:
        sys.exit("More than one device is connected. Disconnect the others, or set\n"
                 "ANDROID_SERIAL to one of: " + ", ".join(ready))
    if "unauthorized" in states.values():
        sys.exit("Unlock the phone and tap Allow on the USB debugging prompt, then try again.")
    sys.exit("No phone found. Turn on USB debugging, connect the phone with a data cable\n"
             "and tap Allow on the phone, then try again.")


def install(adb, serial, apk):
    print("Installing on", serial)
    result = subprocess.run([str(adb), "-s", serial, "install", "-r", str(apk)],
                            capture_output=True, text=True)
    output = result.stdout + result.stderr
    if result.returncode != 0 or "Success" not in output:
        for code, advice in INSTALL_PROBLEMS.items():
            if code in output:
                sys.exit(f"{advice}\n({code})")
        sys.exit("The install failed:\n" + output.strip())
    print("Installed. Now open MetroBook, tap 'Open Accessibility settings' and turn on its")
    print("service. Turn USB debugging off when you have finished.")


def remove(*names):
    """Clears working files from an earlier run. Finished APKs are kept."""
    for name in names:
        path = out / name
        if path.is_dir():
            shutil.rmtree(path)
        elif path.exists():
            path.unlink()


def test():
    remove("test")
    (out / "test").mkdir(parents=True)
    run(jdk_tool("javac"), "-encoding", "utf-8", "--release", "11", "-d", out / "test",
        *(here / "src" / "local" / "metrobook" / "core").glob("*.java"),
        here / "test" / "FlowEngineTest.java")
    run(jdk_tool("java"), "-cp", out / "test", "FlowEngineTest")


def build(release):
    sdk = android_sdk()
    android_jar = sdk / "platforms" / PLATFORM / "android.jar"
    if not android_jar.exists():
        sys.exit(f"Install the {PLATFORM} platform. Looked for {android_jar}")
    tools = newest_build_tools(sdk)
    exe = ".exe" if windows else ""
    script = ".bat" if windows else ""
    apksigner = tools / ("apksigner" + script)

    remove("classes", "dex", "gen", "res.zip", "unsigned.apk", "aligned.apk")
    for name in ("classes", "dex"):
        (out / name).mkdir(parents=True)
    run(tools / ("aapt2" + exe), "compile", "--dir", here / "res", "-o", out / "res.zip")
    run(tools / ("aapt2" + exe), "link", "-o", out / "unsigned.apk", "-I", android_jar,
        "--manifest", here / "AndroidManifest.xml", "--java", out / "gen", out / "res.zip")
    run(jdk_tool("javac"), "-encoding", "utf-8", "--release", "11", "-classpath", android_jar,
        "-d", out / "classes", *(here / "src").rglob("*.java"), *(out / "gen").rglob("*.java"))
    run(tools / ("d8" + script), "--lib", android_jar, "--min-api", MIN_SDK,
        "--output", out / "dex", *(out / "classes").rglob("*.class"))
    with zipfile.ZipFile(out / "unsigned.apk", "a", zipfile.ZIP_DEFLATED) as apk:
        apk.write(out / "dex" / "classes.dex", "classes.dex")
    run(tools / ("zipalign" + exe), "-f", "4", out / "unsigned.apk", out / "aligned.apk")
    if release:
        apk = out / f"MetroBook-{version_name()}.apk"
        keystore = release_keystore()
        print("Enter the release key password to sign the APK.")
        # With no password option, apksigner asks for it itself. A script may instead put the
        # password in this environment variable, which keeps it off the command line.
        password = (["--ks-pass", "env:METROBOOK_KEY_PASSWORD"]
                    if os.environ.get("METROBOOK_KEY_PASSWORD") else [])
        run(apksigner, "sign", "--ks", keystore, "--ks-key-alias", RELEASE_ALIAS, *password,
            "--out", apk, out / "aligned.apk")
    else:
        apk = out / "MetroBook.apk"
        # "android" is the published default password of the debug key.
        run(apksigner, "sign", "--ks", debug_keystore(), "--ks-pass", "pass:android",
            "--out", apk, out / "aligned.apk")
    run(apksigner, "verify", apk)
    # These are unfinished steps that cannot be installed or should not be shared.
    for name in ("unsigned.apk", "aligned.apk"):
        (out / name).unlink()
    print("Built", apk)
    if release:
        print("SHA-256", hashlib.sha256(apk.read_bytes()).hexdigest())
    return apk


def main(command):
    if command not in ("build", "install", "release", "test"):
        sys.exit(__doc__)
    if command == "install":
        # Look for the phone first, so that a missing one is reported at once.
        adb = find_adb()
        serial = connected_phone(adb)
    test()
    if command == "test":
        return
    apk = build(release=command == "release")
    if command == "install":
        install(adb, serial, apk)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "build")
