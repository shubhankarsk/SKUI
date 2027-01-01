# Focus

Since 0.29.2. Before that the button in Control Center showed three signs and was only a switch for Do Not Disturb. Now every Focus is real.

## What it does

| On the iPhone | In SKUI |
|---|---|
| Touch Focus in Control Center: all of them, one below the other | The same: Do Not Disturb, Personal, Work, Sleep, and what you add |
| A touch switches one on, and the one before it off | The same |
| Three dots: For 1 Hour, Until This Evening or Tomorrow Morning, Settings | The same |
| Until I Leave This Location | Not there. It would need your location at all times, and SKUI does not ask for that |
| The button shows the one that is on. Its sign ends it | The same |
| Settings › Focus: people, apps, lock screen, schedule | The same place. People are Everyone, Contacts Only, Favorites or No One |
| Add: Driving, Fitness, Gaming, Mindfulness, Reading, Custom | The same. A custom one has a name, a sign and a color |
| Its sign beside the time, and its name at the foot of the lock screen | The same |
| Hide Notification Badges | The same. The row is there while SKUI shows badges |
| A lock screen of its own | The same: the moon below a lock screen |
| By Siri | "Turn on Work Focus", "Do Not Disturb for an hour", "Turn off Sleep" |
| Share Across Devices, Focus Status, Intelligent Breakthrough | Not there. They need Apple's servers or a model that reads your messages |

## How it works

- Each Focus is a rule of Android's own (`AutomaticZenRule`), with its own people. So it is the phone itself that keeps quiet, also if SKUI should be closed. SKUI makes a rule when its Focus is first switched on, and keeps using that one.
- This needs **Do Not Disturb Access**, which Android asks for once. Without it every Focus is plain Do Not Disturb, and Settings says so instead of showing choices that do nothing.
- The new one goes on before the old one goes off, so the phone is not loud in between.
- If Samsung's own Do Not Disturb is on, SKUI shows it as Do Not Disturb. Android lets no app end what another has begun. SKUI then presses Samsung's button through SKUI Quick Panel Buttons, or tells you where it is.
- If a Focus is ended in Samsung's settings, SKUI notices at once.

## Allowed apps

Android lets no app lift the silence for another. For an app you allow, SKUI therefore plays the sound of its notification and shows SKUI's banner. Limits:

- It needs Notification Access, and for the banner SKUI Banners.
- There is no vibration. That would take one more permission.
- Calls inside such apps (WhatsApp calls, for example) are not notifications with a sound of their own, so they stay silent, unless Android counts the caller among the people you allow.

## By the clock

A Focus can have several times, each with its days. Ended early, it stays off until its next time. SKUI does not hold the permission for exact alarms, so with the screen dark Android may wake it some minutes late. While the screen is on it is right to the minute.

## Checked on the test bench

Switching, taking over, ending, Samsung's own switch, a phone that ignores rules, no permission, one hour, schedules over midnight, ending early, lock screens, backup, Siri, allowed apps and badges. The bench imitates Android's rules. It cannot show what One UI 9 itself does with them, so that part has to be seen on the phone.

Files: `Focus.kt` (rules and clock), `FocusViews.kt` (Control Center, lock screen), `FocusPage.kt` (Settings), `ChoiceMenu.kt` (the menu of rows with the double arrow).
