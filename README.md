# MetroBook

An Android app that automates ticket booking and metro card top-ups in the
[Aamar Kolkata Metro](https://play.google.com/store/apps/details?id=org.cris.kmmts) app.
You press one button, MetroBook does the repetitive taps, and it stops when your UPI app opens.
You complete the payment yourself.

> **Unofficial project.** MetroBook is not affiliated with or endorsed by Metro Railway Kolkata
> or the Centre for Railway Information Systems (CRIS), which publishes Aamar Kolkata Metro.
> Automating an app may be against its terms of use. Use MetroBook with your own account and at
> your own risk.

## Contents

- [Why](#why)
- [Features](#features)
- [Requirements](#requirements)
- [Getting started](#getting-started)
- [Automatic accessibility switching](#automatic-accessibility-switching)
- [Publishing a release](#publishing-a-release)
- [Using the app](#using-the-app)
- [How it works](#how-it-works)
- [Privacy and security](#privacy-and-security)
- [Project structure](#project-structure)
- [Forking and modifying](#forking-and-modifying)
- [Known limitations](#known-limitations)
- [Contributing](#contributing)
- [License](#license)

## Why

The metro app expires its session after a couple of days without use. Booking a ticket then means
signing in again and choosing the same stations again. MetroBook saves those details once and
repeats the steps for you.

## Features

- **Dashboard.** Your account, followed by drop-down lists of saved routes and saved metro
  cards. The password stays hidden until you tap the eye icon.
- **Collapsible tiles.** Each saved route and card shows its main actions. Open it with the
  arrow for the rest.
- **Rearranging.** Tap **Rearrange** to move tags, and the routes or cards under them.
- **Side menu and + button.** The menu holds Train Time and other options. The + button adds a
  route or a metro card.
- **Tagged routes.** Save routes under tags such as Home, Office or Favourite, and book either
  direction.
- **UPI apps.** Lists the UPI apps on your phone. Set a default and change it for any route or
  card. Google Pay is used until you choose.
- **Any UPI app.** If your app has no tile on the payment page, MetroBook opens Android's list
  of UPI apps and picks it once, never "Always".
- **Automatic accessibility switching** (optional). The service can switch itself on and off.
- **Finished alert.** When a run ends, the phone vibrates and sounds your alarm tone for 2
  seconds, so you can start a run, pocket the phone and walk. MetroBook briefly sets the alarm
  volume to maximum for this, then restores it. Vibration uses the accessibility category, so
  raise that vibration setting if your phone has it low or off.
- **Passengers.** Choose 1 to 4 passengers for each route.
- **Sign in.** Every feature fills in your password when the metro app asks for it, including
  from a pop-up.
- **Session recovery.** Handles a "session expired" prompt and the Retry button.
- **Tagged metro cards.** Save several cards under tags and top up any of them with 100, 200,
  300, 500 or 1000 rupees. You can also top up a card that is already saved in the metro app.
- **Card balance.** Enters a saved card's number and taps Check balance.
- **Train Time.** Shows upcoming trains for a saved route or any two stations.
- **Station list.** Ships with 55 stations and can refresh the list from the metro app.
- **Play Store redirect.** Opens the store page if the metro app is not installed.

## Requirements

To use the app:

- Android 8.0 (API 26) or newer
- Aamar Kolkata Metro, with an account
- A UPI app, such as Google Pay or BHIM

To build it:

- Python 3.9 or newer
- JDK 17 or newer, with `JAVA_HOME` set
- Android SDK with the `android-36` platform, build-tools 34 or newer, and platform-tools

No third-party libraries are used, and Gradle is not needed.

MetroBook was developed against Aamar Kolkata Metro 1.0.44 and tried on a Motorola Edge 60
Fusion running Android 17. The build script has been run on Windows. It includes paths for macOS
and Linux that have not been tested.

## Getting started

MetroBook needs an accessibility service. Because of that, **Google Play Protect may block the
APK** when it is downloaded through a browser, messaging app or file manager. The phone may show
"App blocked to protect your device" or only "App not installed". Google explains this in its
[Play Protect guidance](https://developers.google.com/android/play-protect/warning-dev-guidance#app-blocked).

There are two ways to install it:

| Option | Play Protect | You need |
|---|---|---|
| [1. Download from Releases](#option-1-download-from-releases) | Has to be paused | Only the phone |
| [2. Build and install over USB](#option-2-build-and-install-over-usb) (recommended) | Stays on | A computer and a USB cable |

### Option 1: Download from Releases

> **Warning:** Play Protect guards your phone against harmful apps and financial fraud. While it
> is off, your phone is less protected. Only do this if you trust this project, install nothing
> else in the meantime, and turn it on again straight away. Never turn it off because someone
> calls or messages you asking you to. If you are unsure, use Option 2.

1. On your phone, open the **Play Store**, tap your profile picture, then **Play Protect**.
2. Open its settings (the gear icon) and turn off **Scan apps with Play Protect**.
3. Download `MetroBook-<version>.apk` from this repository's
   [Releases page](https://github.com/Mr-op1234/MetroBook/releases).
4. Open the downloaded file. If asked, allow your browser to install unknown apps, then tap
   **Install**.
5. **Turn Scan apps with Play Protect back on.**
6. Turn off the permission to install unknown apps that you gave your browser.

Menu names differ between phones. Some phones, including those with Advanced Protection or a work
policy, will still refuse the app. Use Option 2 for those.

Each release lists the file's SHA-256 checksum. To check a copy on a computer, compare it with
the output of `Get-FileHash <file>` in PowerShell, `shasum -a 256 <file>` on macOS or
`sha256sum <file>` on Linux.

### Option 2: Build and install over USB

This builds the app from the source code on your computer and installs it on your phone.

**1. Set up the computer**

- Install [Python](https://www.python.org/downloads/) 3.9 or newer.
- Install a [JDK](https://adoptium.net/) 17 or newer and set the `JAVA_HOME` environment variable
  to its folder.
- Install [Android Studio](https://developer.android.com/studio), or only its command-line tools.
  In the SDK Manager, install **Android SDK Platform 36**, **Android SDK Build-Tools** 34 or
  newer and **Android SDK Platform-Tools**.

**2. Get the code**

```sh
git clone https://github.com/Mr-op1234/MetroBook.git
cd MetroBook
```

**3. Prepare the phone**

1. Open **Settings**, then **About phone**, and tap **Build number** seven times.
2. Open **Developer options** and turn on **USB debugging**.
3. Connect the phone with a USB cable that can carry data.
4. Unlock the phone and tap **Allow** when it asks about USB debugging.

On Windows, some phones also need the manufacturer's USB driver.

**4. Build and install**

```sh
python build.py install
```

Use `python3` instead of `python` if your system calls it that. The script finds your operating
system and the Android SDK, runs the tests, builds the app and installs it on the connected
phone. The SDK is found through `ANDROID_HOME` or `ANDROID_SDK_ROOT`, or in its default location.
It does not download or install any tools.

**5. Finish**

Turn **USB debugging** off.

| Message | What to do |
|---|---|
| No phone found | Check the cable and USB debugging, then run the command again |
| Tap Allow on the USB debugging prompt | Unlock the phone and allow this computer |
| More than one device is connected | Disconnect the others or set `ANDROID_SERIAL` |
| Signed with a different key | Uninstall the old copy first. This erases its saved data |
| Install the platform or build-tools | Add the missing package in the SDK Manager |

An app built this way is signed with your computer's Android debug key. Android will not update it
with a release download or a build from another computer, because their keys differ.

### Turn on the accessibility service

After either option, open MetroBook, tap **Open Accessibility settings**, choose **MetroBook** and
turn it on.

On Android 13 and newer, an app installed from an APK file may be blocked at this step. If so,
open the app's info page in Android settings, open the menu and choose **Allow restricted
settings**. Phones with Advanced Protection turned on may not allow the service at all.

## Automatic accessibility switching

Some payment apps, including Google Pay and BHIM on the phone used for testing, refuse to pay
while MetroBook's accessibility service is on. After a one-time setup from a computer, MetroBook switches
its own service:

- **on** when you open MetroBook
- **off** when you leave MetroBook, when a run ends, and right after it taps your UPI app

The setup is optional. Without it you switch the service on and off by hand.

> **Warning:** the setup grants Android's `WRITE_SECURE_SETTINGS` permission to MetroBook. It
> allows an app to change protected system settings, not only accessibility. MetroBook's code
> changes only its own accessibility entry, but Android does not enforce that limit. Grant it only
> to a copy you built yourself or trust.

The permission is part of Android. The grant applies only to the app named, here
`local.metrobook`.

### What you need

- A phone with MetroBook 1.2 or newer already installed
- A computer with [Python](https://www.python.org/downloads/) 3.9 or newer
- Android's [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools),
  which include `adb`. Install them with Android Studio, or unzip them and add the folder to
  your `PATH`. A JDK is not needed.
- A USB cable that can carry data

### Steps

1. Download this repository (**Code**, then **Download ZIP**) and unzip it, or clone it.
2. On the phone, open **Settings**, then **About phone**, and tap **Build number** seven times.
3. Open **Developer options** and turn on **USB debugging**.
4. Connect the phone, unlock it and tap **Allow** on the USB debugging prompt.
5. In a terminal, go to the repository folder and run:

   ```sh
   python enable_auto_accessibility.py
   ```

   Use `python3` if your system calls it that.
6. When it says **Permission granted**, turn USB debugging off and unplug the phone.
7. Open MetroBook. The dashboard says that accessibility switches on and off automatically.

The permission stays after unplugging, restarting the phone and installing updates signed with the
same key. Uninstalling MetroBook removes it. To remove it yourself, connect the phone again and
run `python enable_auto_accessibility.py --revoke`.

| Problem | What to do |
|---|---|
| No phone found | Check the cable and USB debugging |
| The phone refused | Turn on "Disable permission monitoring" or "USB debugging (Security settings)" in Developer options, if your phone has it, run the script again, then turn it off |
| MetroBook is not installed | Install the app first |
| The payment app still objects | Check for other apps with an accessibility service switched on |

Android's Advanced Protection or a work policy may stop this from working.

## Publishing a release

Android only installs an update that is signed with the same key as the installed app, so sign
every public APK with one private key of your own:

```sh
python build.py release
```

The first run creates `MetroBook-release.jks` in your home folder and asks you to choose a
password. Later runs ask for that password. Set `METROBOOK_KEYSTORE` to keep the key elsewhere.
The signed file is `build/MetroBook-<version>.apk`, and the script prints its SHA-256 checksum.

Back up the key file and remember the password. If either is lost, you cannot update installed
copies. Never commit the key or share it.

Raise `versionCode` and `versionName` in `AndroidManifest.xml` before each new release, then
upload the APK under **Releases** on GitHub.

## Using the app

The dashboard shows your account first, then **Saved routes** and **Saved metro cards**. Tap
either heading to open or close its list. The menu button at the top left opens the other
features, and the **+** button at the top right adds a route or a card.

| Task | What to do |
|---|---|
| Save your account | Tap **Add account** or **Edit account** and enter your phone number and password |
| See your password | Tap the eye icon under Account |
| Save a route | Tap **+**, then **Add route** |
| Book a ticket | Set the passengers on a route, then tap **Start** or **Return** |
| See train times | Open a route and tap **Train Time**, or choose **Train Time** in the menu |
| Reorder tags, routes or cards | Tap **Rearrange**, use the arrows, then tap **Done** |
| Save a metro card | Tap **+**, then **Add metro card**, then **Save only** |
| Add a card and top it up | Tap **+**, then **Add metro card**, choose an amount and tap **Add balance** |
| Top up a saved card | Tap **Add Balance** on the card |
| Check a balance | Tap the card, or its **Check Balance** button |
| Choose a default UPI app | Tap **+**, then **Add UPI option** |
| Use another UPI app for one route or card | Tap **Change UPI** on it |
| Refresh stations | Choose **Update station list** in the menu |

### Input rules

| Field | Rule |
|---|---|
| Phone number | Exactly 10 digits |
| Password | At most 10 characters |
| Metro card number | Exactly 9 digits |
| Source and destination | A listed station, and different from each other |

MetroBook shows a message and does not save or start a run when a rule is broken. The limits are
set in `Rules.java`.

While a run is in progress, do not touch the screen. A **Stop MetroBook** button stays at the top
to cancel it. When your UPI app opens, check the route or card and the amount before you pay.

## How it works

MetroBook uses an Android
[accessibility service](https://developer.android.com/guide/topics/ui/accessibility/service).
It finds elements in the metro app by their view IDs and text, not by fixed screen positions.

```text
 MetroService                         FlowEngine
 ------------                         ----------
 Copy the visible screen  ----------> Look at what is showing
                                      Pick one action
 Perform the action       <---------- TAP, SET_TEXT, FILL_PASSWORD,
 Wait 350 ms and repeat               SCROLL, WAIT, DONE or FAIL
```

The engine does not follow a fixed script. On every tick it checks which screen is showing, so a
sign-in prompt or an error can appear at any point. The service also looks through every window
of the metro app, so that a sign-in pop-up is not missed. The checks run in this order: payment page,
sign-in form, session prompt, Retry button, the screen for the current task, and the home screen.

If a normal click has no effect, the service tries again with a touch gesture.

### Safety checks

MetroBook stops instead of guessing:

- It acts only in the metro app, and in Android's UPI app list when it opened that list.
- It tries your password once in each run.
- It stops if the metro app shows a different phone number.
- Before **Pay to Book**, the stations, passenger count and amount to pay must match.
- Before choosing your UPI app, the amount on the payment page must match, when the page shows one.
- It ignores a payment page that was open before the run started.
- It taps only the UPI app you chose, never "Always", and stops if it cannot find that app.
- It stops when there is no train between the chosen stations.
- Retries and payment attempts are limited, and a run has an overall time limit.

MetroBook never enters a UPI PIN and does nothing inside your UPI app.

## Privacy and security

- The app does not request the internet permission.
- Your phone number, password and metro card numbers are encrypted with an AES-256-GCM key held
  in Android Keystore.
- The dashboard shows your phone number and card numbers. Anyone who can open the app can also
  reveal the password with the eye icon, so keep your phone locked.
- The saved result of a balance check holds only the last four digits of the card.
- Routes, passenger counts, the station list and run results are kept unencrypted in the app's
  private storage.
- Android backup is turned off for the app.
- **Last run details** keeps a text copy of notable screens. Password fields, your name, your
  address and long numbers are masked. Read it before sharing, because masking may miss details.
- An accessibility service is a powerful permission. Build the app yourself or install it only
  from someone you trust, and turn the service off when you do not need it.

Some banking and payment apps object to enabled accessibility services.

## Project structure

```text
MetroBook/
|-- AndroidManifest.xml
|-- build.py                    Tests, builds and installs the app
|-- enable_auto_accessibility.py  Optional one-time permission setup
|-- res/                        Icon, strings and accessibility service settings
|-- src/local/metrobook/
|   |-- MainActivity.java       Dashboard, side menu and dialogs
|   |-- MetroService.java       Reads the screen and performs actions
|   |-- Store.java              Saved data and encryption
|   |-- Alert.java              Vibration and sound when a run ends
|   |-- AutoToggle.java         Switches the accessibility service on and off
|   `-- core/                   Plain Java, with no Android imports
|       |-- FlowEngine.java     Decides the next action
|       |-- Rules.java          Limits on what can be entered
|       |-- UpiApp.java         Matches a UPI app to its payment tile
|       |-- ServiceList.java    Edits Android's list of accessibility services
|       |-- Order.java          Order of tags and tiles on the dashboard
|       |-- Action.java
|       |-- UiNode.java         A copy of one screen element
|       `-- Stations.java       Built-in station names
`-- test/
    `-- FlowEngineTest.java     Runs the engine against sample screens
```

## Forking and modifying

### Workflow

1. Fork the repository and clone your fork.
2. Make your change.
3. Run the tests. They need only a JDK:

   ```sh
   python build.py test
   ```

4. Build, install and try the change on a connected phone:

   ```sh
   python build.py install
   ```

### Where to make common changes

| Change | Where |
|---|---|
| Look and layout | `MainActivity.java` |
| Steps, checks, timeouts and retry limits | `FlowEngine.java` |
| Saved fields | `Store.java` |
| Station names | `Stations.java` |
| Top-up amounts | `TOP_UP_AMOUNTS` in `FlowEngine.java` |
| Password and card number limits | `Rules.java` |
| App name and icon | `AndroidManifest.xml` and `res/` |
| Version number | `versionCode` and `versionName` in `AndroidManifest.xml` |

### When the metro app changes

An update to the metro app can rename elements and stop a run. To see the current names, open the
screen on your phone and run:

```sh
adb shell uiautomator dump /sdcard/ui.xml
adb pull /sdcard/ui.xml
```

This works even where the app blocks screenshots. It can fail on screens that animate
continuously. The file can contain your name, phone number, address and card numbers, so delete
it afterwards and never commit it.

These are some of the view IDs MetroBook relies on, all in the package `org.cris.kmmts`:

| Screen | View IDs |
|---|---|
| Home | `book_ticket_card`, `topup_card_card`, `cardBalanceCardView`, `feature_label` |
| Card balance | `card_number`, `check_balance`, `card_label`, `card_balance` |
| Sign in | `user_id`, `password`, `btnLogin` |
| Station list | `search_src_text`, `stationListView`, `text` |
| Booking | `sourceStationView`, `destinationStationView`, `quantityView`, `fareCostText` |
| Pay button | `bottom_left_view`, `bottom_right_view` |
| Card top-up | `cardno`, `confcardno`, `mobileno`, `card_number`, `chip_100` |
| Train Time | `timetable_root_layout`, `trnTimeRecyclerView` |
| Payment page | content descriptions starting `pi_upi_` |

### Adding a feature

1. Add a mode and a factory method in `FlowEngine.java`.
2. Add a rule that recognises the screen and returns one action at a time.
3. Add a start method in `MetroService.java` and a button in `MainActivity.java`.
4. Add sample screens and checks in `FlowEngineTest.java`.

Keep the rule that nothing is tapped or typed outside the target app, and leave payment
confirmation to the user.

### Publishing your version

If you distribute a modified app, change the package name in `AndroidManifest.xml`, the source
folders, the test imports and the core path in `build.py`. Sign releases with your own key and do
not commit it. Google Play places strict limits on apps that use accessibility services, so read
the current policy before submitting.

## Known limitations

- Recovery from an expired session was written from a description of the screens and has not been
  confirmed against the real ones.
- Choosing from Android's app list has been read on one Motorola phone. Lists made by other
  phone makers are left for you to tap.
- A UPI app with a tile on the payment page is tapped there. Google Pay and BHIM tiles
  were read from a phone; other apps are matched by name and have not been confirmed.
- The bank gateway already selected in the metro app is used.
- The phone must stay unlocked with the metro app in front during a run.
- A metro app update can break a step until the code is updated.
- Android only. iOS does not allow one app to control another in this way.

## Contributing

Issues and pull requests are welcome. Please include your phone model, Android version, metro app
version and the message MetroBook showed. Remove personal details from anything you attach, and
add or update tests for changes to `FlowEngine.java`.

## License

Released under the [MIT License](LICENSE).
