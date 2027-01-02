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

## Inside other apps (0.23.2)

From the owner's third and fourth recordings of 30 December 2026. Everything here ran on a test bench with the real source, not on a phone.

| What he saw | Why | Now |
|---|---|---|
| Pulling down in an app showed a sliver of the panel, which went back | The panel opened only after nearly a third of the screen or a very fast flick. Notification Center travels the whole screen, so a normal flick was never enough. Beside an island at work the pull was lost altogether, because its window is wider than the island | A flick opens it however short it is, a slow pull after 60 dp, also beside the island. The same rule on Home |
| Samsung's status bar in apps | Android draws it and gives no app a way to remove it | SKUI can lay its own bar over it, see below |
| The island gone in some apps | It was hidden in full-screen apps, and an empty one was not drawn over apps at all, so it left with the activity of the app in front | It stays in every upright app, empty or not |
| Words of the app between the controls | Android does not soften the screen behind a window on this phone, at least not in Low Power Mode | SKUI softens a picture of the app itself, taken as the finger goes down |
| Two things moving on the way Home | The panel faded while the window shrank under it | The panel is gone in a tenth of a second |

**The bar over other apps** is off until its owner says yes, since matching means looking at the screen. After a touch (at 0.24, 0.7 and 1.5 s) and every nine seconds SKUI has Android make a picture, reads five dp right under the bar, and drops it. The picture comes from the service that presses Samsung's buttons, which had the right to it already. `AppBar.kt` holds all of it. On black it needs no picture. SKUI marks the camera and the microphone with a dot, because Android's own mark is covered. Apps that forbid pictures of their screen come out black, and so does the bar over them.

**Switches out of sight.** The button shows at once what was asked of it, and the phone itself is asked afterwards whether it happened; if not, the next way is tried. Wi-Fi and mobile data begin with Android's Internet window, which needs no leafing through pages. If Android asks whether mobile data should really go off, SKUI says yes, and it shuts the window with its own button. The way that worked is remembered.

**A blurred Home that stayed.** It happened when the screen had gone dark while an app was open, as in a phone call at the ear, and the window was then swiped away. SKUI took that for an unlock and never brought Home back into focus. Reproduced on the bench, and gone in each of eighteen ways to come Home.

Still Samsung's: the pop-up of a new notification, and the volume slider in other apps.

## Leaving an app (0.25)

The way of an app into its icon is SKUI's own since 0.25, see `IPAD_MOTION.md`. An app with a live activity still goes into the island, as below.

## An app going into the island (0.24)

From the owner's fifth recording. An app with a live activity is swiped away, and its window ends left of the island.

SKUI asks Android for the middle of the island. Samsung does not go there: once the app has a sign of its own in Samsung's status bar, the window is led to that sign, 270 of 1080 pixels from the left in the recording. An app cannot change that. The window is still in the middle for the first 60 to 90 ms.

So the island takes over. As the window begins to shrink, a drop in the shape of the window comes down over it from the island, with the last look of the app where SKUI has one, and is drawn up into the middle within 232 ms. The island swells by a little as it swallows it, and settles. On the iPhone in the same recording it takes about 270 ms. `Gulp.kt` has the shapes, `IslandGate.kt` the timing.

Played over the eleven closings in the recording, there is an island in every picture, and nothing of Samsung's window shows beside the drop. In one closing of twelve Android's signal came late, and the drop began for about 50 ms a little larger than the window. It needs SKUI Panels, and looks best with "SKUI's status bar in apps" on, since only then does SKUI know the app's last look.

## One glass for everything (0.26)

The sliders in Settings, Liquid Glass reached only the Dock and a few buttons. Now every surface asks the same place, `GlassMix.kt`, what they mean: Dock, search button, folders, App Library, Control Center, Notification Center, banners, menus, sheets, Siri and Search. At the first settings each looks as before.

| Slider | What it does |
|---|---|
| Clear to Tinted | How much of its own colour glass has, and how much of what is behind it comes through |
| Frost | How soft that is, also on the lock screen, where the pictures are made anew 0.35 s after the slider rests |
| Refraction | How far the rim bends light, and how bright it is where nothing can be bent |
| Dark Glass | Black or white as the tint |

The settings page shows a card, a button and a menu made of that glass above the sliders.

## Control Center (0.26)

- **On its side.** With the phone in landscape the controls stand in four rows beside each other, in the order they have upright. The panel can be pulled down in every app there too. Editing is only possible upright.
- **What was just switched** is said in place of the status line for 1.5 s, "Portrait Orientation Lock: On", once the phone says that it is so. From the owner's recording of an iPhone.
- A touch on Home's status bar opens nothing, as on an iPhone. Until 0.27 it opened Notification Center or Control Center, which are pulled down.
- Notification Center in landscape has the clock on the left and the list on the right, and banners are 560 dp wide.

## Top edge, App Library, edit mode (0.26)

- The App Library's cards fade under its search field instead of covering it.
- A long network name is shortened beside the island ("Jio True5G" becomes "Jio"), and left out if even that does not fit.
- Over SKUI Settings the bar has exactly the colour of the page. In the gallery and the editor of lock screens the island stands above, and Cancel and Done begin below it.
- The two buttons of edit mode are as high as the island and in line with it.

## The island in 0.28

- **An app going into it.** In the recording 1000207999 the app had shrunk to almost nothing when a larger black card came up in its place. SKUI is told of a closing app at a different moment each time, between two thirds of the screen's width and one third. So no card begins at the size of the window any more: the island itself reaches down, closes around whatever is left of the app and draws it up, in 244 ms. Played over both closings of that recording, nothing larger comes up behind something smaller.
- **Opened, it is solid black,** everywhere. A real iPhone with iOS 27 shows it so over a bright wallpaper, and only Siri's surfaces clear into glass. The clear edge is still there as a setting, off to begin with, and now also works over apps.
- **A thin line on black.** Over something nearly black, a line in a trace of the song's colour keeps its shape apart while something is in it.
- **The app in front.** Its own song or timer is left out however it was opened, if SKUI Quick Panel Buttons is on. That service then asks Android every 1.6 seconds for the name of the package in front, only while something is playing or running and the screen is on, and nothing else about it.
- **The clock beside it** stands in the middle between the edge and the island, and moves over when that gets wider.

## Samsung's bar

- On the way Home, SKUI's bar stays for 0.4 s with the top of Home on it, over Samsung's, which would flash up there.
- **Lock Screen.** A swipe at the top makes the phone slide its own bar over the screen, dark and with a clock of its own. SKUI now covers the place as the finger comes down and sends that bar away, as it did on Home already.
- Under the tools for a screenshot Home and the Lock Screen are only paused. SKUI took that for an app in front and laid the bar of an app over them. Now it looks whether they can still be seen.

## The bar that stayed over Home (0.28)

Three pictures of the owner's show the bar of an app frozen over Home, in the last of them 4% faded. So SKUI had begun to take it away, and the phone had stopped drawing its window. It lay in the window that catches the
pulls from the top. That one stays, and changes its height just as Home comes back, which Android then holds on to. The bar now has a window of its own that keeps its size and is taken away as a whole, like the one of the island,
which had gone every time. Home also looks once more after 0.7 seconds. That this was the cause is a conclusion from the pictures and not proven.

## Deliveries and rides (0.28)

Swiggy, Toing, Zomato, Uber, Ola and others tell of an order in words only. `Deliveries.kt` reads them: how far it is (placed, being prepared, on the way, almost there) and when it comes, from "12 mins" or "by 10:57 PM".
The island shows the app's icon and the minutes, and opened the four steps, the app's own sentence and its buttons.

- Nothing is made up. Without a step or a time there is no activity, and the minutes only count down from what the app said last.
- Advertisements and orders that have arrived or were cancelled are left out. An unknown app has to say both how far and when, in a notification that stays.
- As on an iPhone it is not in the island while its app is in front. An app that sends no notification cannot be shown.
- It is read on the phone and kept nowhere. Settings, Dynamic Island, Deliveries and Rides switches it off.

## Siri (0.28)

The upper half of the drop is jet black at the top and stays dark down to the band of light. The lower half is clear glass as before.

## The top of the screen in 0.28.1

- The island and everything beside it stand lower, nearer to where an iPhone has them. How low is decided by the hole of the camera, which Android describes: the island covers all of it with a rim of 1.5 dp, and hangs at most 4.5 dp below the status bar of an app (`Level.kt`). It is 36 dp high instead of 34.
- **Clear Lower Edge** is on again: an open island ends in clear glass. Switched off it is solid black, as on an iPhone with iOS 27.
- A car for rides and a scooter with a box for deliveries drive along the bar in the island (`Rides.kt`). Both are drawn for SKUI in shapes, so they are sharp at every size. An app for rides that says "bike" gets the scooter.
- The volume over other apps grows out of the island. On a phone that lies on its side it comes down from the edge.
- Banners begin 45 dp below the edge, or as high as Samsung's own if that turns out to begin higher.

## Switches that hung, and a keyboard over Home (0.29)

From the owner's recording of 1 January 2027: Bluetooth stood at "Turning Off…" for half a minute, the screen stood still for 4 to 6 seconds at a time, and the keyboard was open over Home.

- **The second way never began.** While the first way was still tidying up, the next one was turned away as if somebody had tapped twice. Now each way says that it is over only when it is, also if its time has run out, and no way may take longer than 4.6 seconds (joining a network 6.5).
- **Bluetooth has a shorter way.** Any app that may see nearby devices can ask Android to switch it. Android puts a question to the owner, and SKUI answers it, as its owner has just touched the button. Samsung's panel and the settings page are the second and third way.
- **A second switch touched meanwhile** waits for its turn instead of being ignored.
- **The keyboard.** Android remembers that a window has had its keyboard out and brings it back with the window. Search now puts it away while it still has the field, and a keyboard that nothing is written with is sent away whenever Home comes to the front (`Keyboard.kt`).

## Control Center and switches (0.29.1)

- **Symbols.** Those of Control Center are drawn anew for SKUI after Apple's picture of it (`PanelSigns` in `Signs.kt`), at the size they have there, measured by the round they stand in: the lock in its arrow, bell, flashlight, timer, calculator, camera, sun, loudspeaker, windows, code, plane, Wi-Fi, sharing and sound output. Focus shows three white rounds while none is on. Quick Share stands where AirDrop does, and Bluetooth is in the small group.
- **With nothing playing** the cover stays empty and the arrows beside the play button are fainter.
- **Switches stay where they are put.** Samsung's own report often comes late or still tells the old state, which made them jump back and forth. SKUI now keeps to what was touched until the phone confirms it, and goes back once if it did not work. A change that Android announces is shown at once rather than at the next look.
- **Play and pause answer at once**, in the island, in Control Center, in widgets and on the lock screen. If the player does not follow within 2.5 seconds, what it says is shown again.
- **Airplane Mode and NFC** have a second way, through their page in Settings, when Samsung's panel does not offer them.
- **The card under Search** is jet black and ends in clear glass, like the field above it.

## Symbols that move (0.29.3)

`SignMotion.kt`. On an iPhone a symbol is never simply exchanged for another.

| Symbol | How it moves |
|---|---|
| Silent Mode | The bell swings six times in 1.15 s, less each time, and its bar is drawn across it or taken off. The tongue is a little behind. In the island it does the same, and the island sways along |
| Rotation Lock | The arrow runs once around the lock in 0.62 s, the other way when it is switched off |
| Wi-Fi, Quick Share | Light up from the inside out until the phone answers |
| Sync | Half a turn |
| The others | Give way by a tenth and come back a little too far, 0.5 s |
| An alarm, a timer that has run out, an incoming call | Shake for 0.8 s, rest for 0.5 s, and so on |

Nothing is drawn while they stand still. With Android's animations switched off each is at its end at once. The shapes of the movements are judged by eye from iPhones in videos, not measured.

**An alarm that rings** is in the island with its time, and opened with the clock app's own buttons, if the app tells Android of them. Samsung's seems to draw its buttons itself, and then there are none there. SKUI does not touch the clock app's own screen or pop-up, so an alarm can always be stopped there. It knows an alarm by a screen that wants to cover everything, by a button to snooze, or by the name of its channel, and leaves out those that are only announced, were put off or missed.

**The ringer's words were the wrong way round:** "Ringer: On" meant that it did not ring. It is called Silent Mode now, as on iOS, and says On when the phone only shakes or is silent. The island says "Ring" or "Silent". "Silent" stands for Android's vibrate as well, since an iPhone in Silent Mode also shakes.

**The volume's slider** shows earbuds or headphones while they are connected.

**The player can be put away** (as since iOS 27): pulled to the left it has a Clear button. It leaves the lock screen, Notification Center and the island, and the music goes on. It comes back once it is paused and started again, or when another app plays.

## Since 0.30

- **The volume in Control Center follows the buttons.** It listened only while it was opened, and now for as long as it is in sight.
- **Samsung's buttons that ask something**, like the one for the Secure Folder: the question appeared under SKUI's panel. The panel now makes way when a button opens a window, and the button shows the state Samsung gives it.
- **Deliveries:** more words are understood, also in Hindi and Marathi. Some apps, toing among them, show no notification while an order is on its way. For those there is Also Read the Order's Page, which is off at first. Last Heard shows what SKUI understood of the last notifications.
- **One slider for all glass**, with More Clear, Default and More Tinted under it. In its middle the glass is as it was at first.
- **The settings of the app in front** are one tap away in Control Center, beside the button for editing. Needs SKUI Quick Panel Buttons.
- **Notification Center:** a lighter title, smaller buttons, and Display As with Count, Stack and List. With Count the lock screen only says how many there are, until they are tapped or pulled up.
- **The cover of what plays** fills the lock screen after a tap on it, and goes again with another.

## Groblin (0.30)

SKUI Settings, Appearance, Groblin. The screen becomes a chip: wires fan out of the Dynamic Island, run down between the icons in bundles, each round a rail of brushed metal, and turn into the Dock. Between them lie memory, logic and coils. Every icon is a chip with legs, soldered to the wires beside it. Five colors, the first is #3BFF00.

What moves or changes on it is real:

| What you see | What it tells | Where it comes from |
|---|---|---|
| The rails are lit from the Dock up to a line | The level of the battery. 100% reaches the island | The battery message that Android sends to every app |
| Light climbs in the rails | It charges | The same |
| Light runs down the bright wires | The phone loads something. More and faster light is more traffic | `TrafficStats`, the counter of the whole phone. It needs no permission and says nothing about which app or what |
| Light runs up the faint wires | The phone sends something | The same |
| RAM, with lit cells | The part of the memory that is in use | `ActivityManager.getMemoryInfo` |
| NET, with bars | Traffic right now and in the last 24 seconds | `TrafficStats` |
| Light runs from the island to an icon, and the icon stays lit | That app has sent a notification, and it is still there | The same list that the red badges count |
| The lines near a finger light up | Where you touch | The touch itself |

With no traffic a slow beat still runs down a third of the bright wires, as decoration. It rests after half a minute.

The chip is painted once by `CircuitFlow` in `Die.kt`, which takes a second or so, and then read from a file. It lies in the wallpaper itself, so Home, the lock screen, Notification Center and all glass show the same. Only the light and the readings are drawn as they change. RAM and NET are on Home only, and not on a screen too short for them. Switched off, photo and icons are as they were.
