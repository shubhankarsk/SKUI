# Samsung Quick Panel controls for SKUI

State: 30 December 2026. Sources are the owner's three recordings of that morning (one of SKUI 0.19 on his Galaxy S24+, two of iPhones with iOS 27) and the pages linked below. Nothing here was run on a phone.

## In short

1. **Android keeps the most important switches from every app.** Wi-Fi, Bluetooth, mobile data, hotspot and airplane mode cannot be switched by a launcher. There are three ways round it: open the right page, press Samsung's own button for the user, or have the owner grant a protected permission once.
2. **No web page lists all Quick Panel buttons of One UI 9.** The phone itself is the only complete list, so SKUI 0.20 can read the names of the buttons from Samsung's panel and offer each of them.
3. **Apps go into the island only while they have something running.** On the iPhone the window shrinks towards the island, narrows like a funnel and is gone in 0.2 to 0.3 seconds. The activity grows out 0.1 to 0.2 seconds later.
4. **The iPhone's Control Center looks cleaner because its glass keeps colour.** Inside a button the colour behind it is about 1.3 times as strong as beside it. In SKUI 0.19 it was about three quarters, which reads as grey.

## What an app may switch

| Control | Way that is open to SKUI | Basis |
|---|---|---|
| Wi-Fi | None directly. The call has no effect for apps built for Android 10 or later | [Android documentation, as quoted here](https://kiwix.lema.org/stackoverflow.com_en_all_2023-11/questions/58006340/enable-disable-wifi-on-android-29) |
| Bluetooth | None directly. The call always fails for apps built for Android 13 or later | [Android 13 changes](https://developer.android.com/about/versions/13/behavior-changes-13) |
| Mobile data, hotspot, airplane mode, NFC | None found | No public call known; not confirmed by a page |
| Screenshot, lock screen, power menu, Samsung's panel, recent apps | Through an accessibility service | [API 28 additions](https://developer.android.com/sdk/api_diff/28/changes/android.accessibilityservice.AccessibilityService) |
| Screen recording | Direct, but Android asks before every recording, and it ends when the phone locks | [Media projection](https://developer.android.com/media/grow/media-projection) |
| Dark mode | The documentation names no permission, so SKUI tries it and checks the result | [UiModeManager](https://developer.android.com/reference/android/app/UiModeManager) |
| Extra dim, power saving, location, colour inversion, colour correction | Only with the protected-settings permission | [Granting it without a computer](https://droidwin.com/?p=21471) |
| Any button in Samsung's panel | An accessibility service may find it by name and press it | [Service guide](https://developer.android.com/guide/topics/ui/accessibility/service) |

**The last way has a price.** A service that can press buttons can also read windows, and malware uses exactly this to [switch networks unseen](https://chocapikk.com/posts/2026/android-a11y-god-mode/). In SKUI it is therefore a second service, off until the owner turns it on, separate from the one that draws the panels. It looks only at Samsung's own interface and only when such a control is tapped. The code can be read in `PanelHands.kt`.

## Samsung's buttons

Samsung and others name 23 buttons on pages about older or unnamed versions: [Samsung US](https://www.samsung.com/us/support/answer/ANS00062651/), [MakeUseOf](https://www.makeuseof.com/samsung-galaxy-quick-settings/), [42Gears](https://techblogs.42gears.com/which-quick-settings-tiles-can-you-control-using-setquickpanelitems-in-a-samsung-android-device/). For One UI 8.5 Samsung describes [adding, moving and resizing controls](https://www.samsung.com/in/support/mobile-devices/how-to-customise-the-quick-panel-on-the-samsung-galaxy-s26-series/) but names no buttons. For One UI 9 nothing was found.

SKUI 0.19 offered 23 controls. Version 0.20 has 62, and any button found in Samsung's panel on top. Two faults explain why the owner's searches found nothing:

- The search matched only the exact name, so "screen recording??" could not find anything.
- Controls already in the panel were left out of the list.

## Apps and the island

Measured in the recordings, at 30 pictures a second:

| Moment | iPhone, iOS 27 | SKUI 0.19 |
|---|---|---|
| Music, Spotify or Maps closed while running | Window funnels into the island in 0.2 to 0.3 s, activity follows after 0.1 to 0.2 s | Window faded at the top, island did not react |
| Unlocking with a timer running | Timer grows out of the island about 0.35 s after Home is there | Same idea, not timed |
| Timer started from the dial | Numbers blur away in 0.1 s, island is small again after 0.24 s | Folded in 0.27 s |
| Dial opened from Control Center | Stays open while Control Center is put away | Folded at the first touch |
| Flashlight from Control Center | Its panel opens by itself | Did not open, a fault in SKUI |

SKUI answers the phone's question for the place of a closing app with the place of the island. Whether One UI 9 shrinks the window all the way into so flat a target is not known until it runs. If it does not, SKUI's own short animation still plays when the app was opened from its Home Screen.

## Glass

The figures come from pairs of points just inside and just outside the rims of seven round buttons, in one frame of a hand-held video. They are good to about a tenth.

| | iPhone | SKUI 0.19 | SKUI 0.20 |
|---|---|---|---|
| Strength of colour inside a button | 1.29 | 0.74 | 1.36 |
| Added light | 26% | 26% | 19% |
| A control that is on | Whole button white, symbol in colour | Only its small circle | Whole button white |

A second, overexposed frame gave no usable figures and was left out.

## Home Screen in iOS 27

- Holding a widget offers [its sizes in place, and turns icons into widgets and back](https://www.macobserver.com/tips/round-ups/how-to-resize-widget-iphone-home-screen/).
- Since iOS 18 icons can lie [with gaps between them](https://www.macrumors.com/guide/ios-18-home-screen).
- Undo and redo in the Edit menu were [reported before release](https://www.macrumors.com/2026/04/20/ios-27-customize-your-iphone-home-screen/). A later list names them [for iPadOS](https://geekschalk.com/?p=10707). Whether iPhones have them was not settled.
- Extra-large widgets fill [four by six places](https://9to5mac.com/2026/10/14/ios-27-adds-brand-new-widgets-for-your-iphones-home-screen/). SKUI does not have them.

## Since version 0.21

From the owner's recording of SKUI 0.20 on his phone, looked at 60 pictures a second:

- **Two animations.** One UI 9 shrinks a closing music app itself, up and to the left, to where its own live activity stands beside the clock. That takes about 0.13 s from the moment Home shows. SKUI let a black card and a funnel fly to the island a moment later, and showed the song only after 0.6 s. Now SKUI draws nothing of its own. The island opens at once, and the cover comes up where the window ends.
- **Samsung's chip** can only be switched off by Samsung's own QuickStar, [under Visibility of indicator icons, Ongoing Chip](https://www.sammobile.com/news/quickstar-update-lets-galaxy-users-hide-now-bar-from-status-bar/), on One UI 9. SKUI Settings leads there.
- **Samsung's panel** was seen for two seconds at each press, and SKUI did not find "Mobile data" although it was there. A likely reason is that Samsung breaks the name over two lines, which SKUI read as "Mobile". The panel now opens behind a still picture of the screen, and names over two lines are read as one.
- **Controls open up** when held: Connectivity into eight connections with names, from there into the lists of networks and devices, Brightness, Volume into four volumes, and Text Size.

Whether the still picture hides Samsung's panel completely, and whether joining a network from the list works, is only known once it runs on the phone.

## Open

- Exact names of the buttons on this phone. "Find Samsung's Buttons" in the control gallery answers this.
- How One UI 9 marks its buttons for accessibility services. SKUI goes by names and common patterns, and that may need correcting.
- Siri was in none of the new recordings. Its changes in 0.20 rest on the earlier ones and on the owner's remark that iOS reacts faster.

## Why Wi-Fi was not found (0.23.1)

SKUI looked for a switch called "Wi-Fi" with an ordinary hyphen. The switch in Android's Internet window is called "Wi‑Fi" with a hyphen that does not break (U+2011), in every kind of English: `turn_on_wifi` in Android's own SystemUI. The two look the same and are different characters, so that way could never work for Wi-Fi.

Now all kinds of hyphens and spaces count as the same, and there are three ways, tried in this order until one works. That one comes first the next time.

1. The button in Samsung's panel, by its English name and by what the phone itself calls it.
2. The switch in Android's Internet window, also by its id, for Wi-Fi and mobile data.
3. The main switch on the settings page, for Wi-Fi, Bluetooth and location.

If none works, "Copy Details" in the message copies which buttons SKUI saw. All three were tested on made-up panels, not on a Galaxy.
