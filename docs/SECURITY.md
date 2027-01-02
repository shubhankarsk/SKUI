# Security (0.24)

What SKUI checks, what it keeps to itself, and what no launcher can prevent. Everything here ran on a test bench with the real source, not on a phone.

## When it asks for the fingerprint

| What | From the start | How |
|---|---|---|
| Installing apps: Google Play, the Galaxy Store, Android's installer | on | From Home, Siri, the App Library and shortcuts SKUI asks before the store opens. Reached any other way, for example through a link, a page of SKUI's covers it until the owner is recognised. Needs SKUI Panels |
| An app that arrived without the finger: from a computer, a website, another store | on | It stands on Home with a padlock and opens only once the owner has agreed. Works without SKUI Panels |
| The Hidden folder, hiding an app and showing it again | on | As iOS does with Face ID. Hidden apps are also left out of search, Siri, suggestions and SKUI's notifications |
| Whatever weakens the protection, and making or restoring a backup | on | Making it stronger needs no finger |
| Deleting apps | off | iOS asks for no Face ID there. A choice |
| Android's settings | off | See "Limits" |

One look counts for a visit: five minutes without use end it in a store, and 45 seconds after it was left. Everything shuts when the screen goes off.

"Fingerprint Only" refuses the PIN, for the case that somebody has seen it being typed, like Stolen Device Protection on an iPhone. Without a screen lock on the phone there is nobody to ask, and nothing is held back.

Android asks the question and SKUI hears yes or no. No fingerprint and no PIN ever reaches SKUI.

## Holes that were found and closed

| Hole | Now |
|---|---|
| Hidden apps were in an open list, and their notifications still came | A folder that opens for the finger, and silence |
| Backups were plain text, with names, places and notes for Siri in them | AES-256-GCM. The key comes from a password through PBKDF2 with 600,000 rounds, and the file cannot be changed unnoticed |
| A backup from somebody else could change any setting, also what protects the phone, or stop SKUI from starting | Only known settings of the right kind are taken over, and none that protect |
| Android could copy SKUI's data to the cloud or to another phone | Switched off |
| Another app could open Siri and have it call somebody | A call then needs a tap on the screen |
| Recording the screen could be started from the locked corner | Only when unlocked |
| Windows of other apps could lie over the settings, the question and the password | Android takes them away there (Android 12 and later) |
| Siri could be led to any address on the internet | A fixed list of sources, only encrypted, no redirects, and a limit on size |
| The page of notifications could be photographed with a password on it | Pictures are refused while a password is on the screen |

## Security Check

SKUI Settings, Fingerprint & Security shows the screen lock, the fingerprint, the age of Android's last security update, USB debugging, which apps can read the screen or the notifications, and which are device admins. Below it stands what SKUI itself has used in the last seven days: the microphone, pictures of the screen, contacts, the calendar, the internet. The log stays on the phone.

## What the two accessibility services may do since 0.24

SKUI Panels is also told that a window of the system interface has opened. It still cannot read any screen. SKUI Quick Panel Buttons looks where Samsung's panel and pop-ups are and what their parts are called, and may make gestures. It makes a single one: it flicks a pop-up away. Both can be avoided by switching off "Keep Samsung's Panel Closed" and "SKUI Banners".

## The key that signs SKUI

Android installs an update over SKUI only if it is signed with the same key.

**What was wrong until 2 January 2027.** The build was meant to keep its key in GitHub's cache, as `~/.android/debug.keystore`. These notes said that it lay open there. Both were wrong. GitHub's machines set `XDG_CONFIG_HOME`, and the Android build tools then keep the key in `~/.config/.android` instead. So nothing was ever kept, and every build was signed with a new key that was thrown away with the machine. Nobody could have read it, and no update could install over the one before.

**Now.** The build file makes one key of SKUI's own (RSA, 4096 bits), once. It is locked with the repository secret `SIGNING_PASSWORD` (AES-256, a million rounds) and kept as `signing/skui.key`. `ANDROID_USER_HOME` tells the build where it lies. After every build the certificate in the finished APK is compared with that key, and an APK signed with any other is not handed out.

- The first APK with this key needs SKUI removed from the phone once. Save a backup before.
- If the secret is lost or changed, the key cannot be opened any more, and SKUI would have to be installed anew once more.
- The job that runs Gradle can change nothing in the repository, and every action is pinned to one exact version.

The steps for the key ran on the bench against a copy of the repository: without a password, with one that is too short, with the right one, a second time, with a wrong one, and with an APK that carries another key. The Gradle build itself cannot run there.

## Limits

- **SKUI can be switched off** on an unlocked phone, in Android's settings. No launcher can prevent that. Guarding Android's settings makes it harder, and Samsung's own Identity Check is stronger.
- **Without SKUI Panels** stores open unasked. New apps still get their padlock.
- **Split screen and small windows.** Nothing can cover an app there. SKUI goes Home instead.
- **Android's app switcher** shows a picture of a store that was open.
- **The padlock holds on SKUI's Home.** The new app can still be opened from Android's settings or a store.
- SKUI is not a virus scanner. Google Play Protect is, and should stay on.

## Since 0.26

No permission was added. Three things are new to know:

- For 6.5 seconds after earbuds connect, SKUI Quick Panel Buttons looks at where small windows of Samsung's are and whose they are, to send away its sign for earbuds. It does not read what is in them. The name and size of the last one are kept on the phone and shown in Settings, Dynamic Island.
- SKUI keeps a picture of its own Home Screen in memory, so that closing an app shows no gap. It is never saved.
- Siri remembers the last request for two minutes, for follow-up questions. On the locked phone the same rule holds as before: anything personal needs it unlocked, also as one of several requests in a sentence.

## Since 0.27

No permission was added. SKUI has a wallpaper of its own, which its owner may choose in Android's dialog. It is declared as a service that only the system itself can bind to (`BIND_WALLPAPER`). It takes no touches. What it shows is the photo with the icons of Home, from the picture that is kept in memory anyway, and on a locked phone only the photo.

## Bank apps (0.28)

Many bank and payment apps refuse to open while any accessibility service is on. SKUI Panels and SKUI Quick Panel Buttons are such services. Settings, Fingerprint & Security, Bank Apps says what happens when one is opened from SKUI: nothing, SKUI's windows are hidden, or both services are switched off, which is how it begins.

- They are really switched off, as their owner could do in Android's settings. SKUI hides nothing from a bank.
- **Android lets no app switch its own services on again.** Home shows a button that leads there. Only with the protected-settings right, which its owner may give by hand (Settings, Permissions), does SKUI put back what it took away, once Home is back.
- **While they are off, stores open without asking for the fingerprint**, and the island and the panels stay out of other apps.
- Which apps count is guessed from their names and can be changed there. An app opened from Samsung's own list of open apps is not noticed.

No permission was added in 0.28.

## Volume buttons (0.28.1)

With "Volume Buttons in Every App" SKUI Panels sees the volume buttons before the app does, so that SKUI's volume comes instead of Samsung's. The owner was asked for this and agreed.

- The right to notice buttons is written into the service (`canRequestFilterKeyEvents`), but it is only used while the switch is on, and that is off at first. Until then Android reports no button.
- Two buttons are taken: volume up and volume down. Every other one is passed on, and nothing is kept.
- Calls, ringing, alarms, the camera, music that plays on another device and the locked phone keep them.
- If Android does not let SKUI change the volume over other apps, it gives the buttons back to Samsung and says so in Settings.

No other permission was added in 0.28.1. For the status bar SKUI keeps the names of the eighty apps used last, each with one colour, on the phone only.

## Jarvis (0.29)

No permission was added. Jarvis is off at first. Switched on, he thinks in an isolated process that Android keeps without SKUI's permissions, files and internet, and everything he says passes a fence he has no part in. One breach stops him until the owner's fingerprint. What he is told, what he keeps and what counts as a breach stands in `JARVIS.md`.

- SKUI notes for him when the phone is opened and laid down, the battery level at these moments and the time of the next alarm. It stays in SKUI's private folder and is left out of backups.
- The one thing he can bring about is an alarm in the phone's clock app, after a touch on a button that says its time. SKUI had the right to set alarms before, for Siri.
- **Use My Location** (off at first) lets the weather follow the phone. No permission was added: SKUI had asked for the location before, to name Wi-Fi networks. It asks for the approximate one only, takes what Android knows already, looks at most every 20 minutes and only while SKUI is on the screen, rounds it to a tenth of a degree (about ten kilometres) before it goes to Open-Meteo, and keeps just the last one. The name of the town comes from Android's own service. Each look is in the log of Security Check.
- For "Hey Jarvis" SKUI Panels may press Android's Back once Bixby is in front, and on Home also the Home button. SKUI Quick Panel Buttons may say yes to Android's question whether Bluetooth is to be switched, right after its owner has touched that button and at no other time.

## Checked again (0.29.2)

The whole source, the manifest, the build and the repository were gone through on 1 January 2027.

| What | Found |
|---|---|
| Is the repository what was delivered? | Yes, file for file the same as 0.29.1. Nobody else has committed anything, and there has never been a pull request |
| Keys, passwords or private photos in it, also in older versions | None |
| Permissions added since 0.24 | None |
| Where SKUI connects | Open-Meteo, Wikipedia and Wikimedia, ExchangeRate-API. Only encrypted, no redirects, no certificates that somebody has added to the phone. No ads, no statistics, no crash reports |
| Libraries | Google’s Jetpack and JetBrains’ Kotlin, from their official stores. Nothing else |
| What other apps can open | Home, Settings (its first page), Siri (a call then needs a touch), and the wallpaper, which only the system can bind to |
| Code loaded from elsewhere, web pages inside the app, words in the log | None |
| The key of the build | Was a new one for every build, and never kept. Found and put right the day after, see "The key that signs SKUI" |

New and closed before it was delivered: for an app that a Focus allows, SKUI plays the sound of its notification. The address of that sound comes from the other app, which could have named one on the internet and so have had SKUI fetch it. Only sounds on the phone are played.

Focus needed no new permission. Do Not Disturb Access was in the list before, for the old switch.

What this cannot say: the finished APK was not looked at, only what it is built from. And no check finds everything.

## Since 0.30

- **No new permission.**
- **Jarvis's language model** comes from huggingface.co, one address with one version of the file, and only after a tap on Download. Its SHA-256 is checked before it is used. It runs in an isolated process without internet, files or permissions.
- **Also Read the Order's Page** (Settings, Dynamic Island, Deliveries) is off at first. With it on, SKUI Quick Panel Buttons looks through the words on the page of a known delivery app while that is open, for the time and the state of the order. Nothing of it is stored or sent. Bank apps and every other app are never read.
- **Settings of the app in front**, in Control Center: SKUI opens the page an app itself offers to others, or Android's page about it. It cannot see or change what is there.
- **Groblin's readings** are two counters that Android gives to every app without a permission: how many bytes the whole phone has loaded and sent, and how much memory is in use. They tell nothing about which app, which site or what. They are read once a second while Home is in sight, and not stored or sent.
