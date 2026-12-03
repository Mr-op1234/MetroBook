"""Let MetroBook switch its own accessibility service on and off (optional).

    python enable_auto_accessibility.py           grant the permission
    python enable_auto_accessibility.py --revoke  take it away again

Install MetroBook on the phone first, turn on USB debugging and connect the phone. Only
Android's adb tool and Python are needed.
"""
import subprocess
import sys

from build import PACKAGE, connected_phone, find_adb

PERMISSION = "android.permission.WRITE_SECURE_SETTINGS"


def shell(adb, serial, *command):
    result = subprocess.run([str(adb), "-s", serial, "shell", *command],
                            capture_output=True, text=True)
    return result.returncode, result.stdout + result.stderr


def granted(adb, serial):
    output = shell(adb, serial, "dumpsys", "package", PACKAGE)[1]
    return f"{PERMISSION}: granted=true" in output


def main(arguments):
    if arguments not in ([], ["--revoke"]):
        sys.exit(__doc__)
    revoke = bool(arguments)
    adb = find_adb()
    serial = connected_phone(adb)
    if "package:" not in shell(adb, serial, "pm", "path", PACKAGE)[1]:
        sys.exit("MetroBook is not installed on this phone. Install it first.")

    code, output = shell(adb, serial, "pm", "revoke" if revoke else "grant", PACKAGE,
                         PERMISSION)
    if "has not requested permission" in output:
        sys.exit("This copy of MetroBook is too old. Install version 1.2 or newer.")
    if "SecurityException" in output:
        sys.exit("The phone refused. Some phones need an extra switch in Developer options,\n"
                 "such as 'Disable permission monitoring' or 'USB debugging (Security\n"
                 "settings)'. Turn it on, run this again, then turn it off.")
    if code != 0 or granted(adb, serial) == revoke:
        sys.exit("The permission was not changed:\n" + output.strip())

    if revoke:
        print("Permission removed. Switch the accessibility service on and off by hand.")
    else:
        print("Permission granted. Open MetroBook: it now switches its accessibility service")
        print("on while you use it, and off when you leave or when payment starts.")
    print("You can turn USB debugging off and unplug the phone.")


if __name__ == "__main__":
    main(sys.argv[1:])
