# What SKUI costs other apps (0.28.1)

The owner saw the frame rate fall as more and more apps were opened, which it never did with One UI alone. SKUI itself does not grow: over ten openings on the test bench its memory, its coroutines and its windows stayed the same. What it asked of the phone while another app was in front did cost frames.

| What | Until 0.28 | Since 0.28.1 |
|---|---|---|
| Pictures of the screen while scrolling for forty seconds (counted on the bench) | 84 | 1 |
| Asking the app in front for its name while music plays | every 1.6 seconds | once for each window |
| How a picture is read | copied whole out of the graphics memory, ten million bytes | made small by the graphics chip first |
| A last picture as an app is left | always | only if the last look is older than 45 seconds |
| Work of Home as it comes back (calendar, wallpaper of the hour, downloads, "Hey Siri") | in the first frame | 0.7 seconds later |
| Steps of the light that follows the tilt of the phone | 0.7 degrees | 1.7 degrees |

**Why asking for a name matters.** Android passes that question on to the app. Many apps then begin to keep a list of all their words and buttons ready, as they would for a screen reader, and are slower until they are closed. The more apps had been open, the more of them did so. SKUI now asks for the outermost part of the window only, which wakes nothing.

**Pictures and touches.** To match the status bar SKUI looked at the screen three times after each touch. While somebody scrolls, that is all the time. Now a look waits until the finger has rested.

**From the first start.** `app/src/main/baseline-prof.txt` tells Android which of SKUI's code to translate ahead. A store has that done as it installs an app. SKUI is installed from a file, so Android does it on its own later, as a rule while the phone is idle and charging. Until then, usually for the first night after each update, everything is slower than it will be.

**Pace.** Since Android 15 a window that does not ask is often drawn at 60 pictures a second. SKUI's screens and panels ask for the full rate while something moves in them.

None of this has been measured on a phone. The counts are from the test bench, and that they explain the falling frame rate is a conclusion.

## The status bar in other apps without delay

"Matched" lays the app's colour over Samsung's signs, so it has to know that colour. Three things made it late or wrong, as seen in the owner's recording of 1 January:

- The way Home begins with a touch. The look after it saw Home at the top of the shrinking app and remembered that colour for the app. A colour now counts only if the app is still there a second later.
- Nobody told SKUI that another app was opening, unless it came from SKUI's own Home. It now watches the numbers of the windows for a second after a touch.
- What was known was forgotten with each restart. It is now kept for the eighty apps used last.

**"SKUI, Clear"** needs no colour at all. Samsung's QuickStar can hide every sign in Samsung's bar, and then SKUI's stand right on the app. SKUI only finds out whether they have to be black or white.

## Storage (0.29)

What SKUI keeps are photos for the lock screens and Home (made smaller to ten million points, a few megabytes each), a clip of a few seconds for the earbuds, and small things: settings, icons' colours, 4,800 numbers of the owner's voice and 35 KB for Jarvis. Photos that no lock screen shows any more are deleted at the next start. At 300 MB SKUI takes in no further photo or film until something has been removed (`Stored.kt`). Settings, Permissions says how much it is now. Screen recordings go to the phone's gallery and do not count.

## What made SKUI itself lag (0.29.1)

The owner called 0.29 a bit laggy. His recordings were measured picture by picture, and the real code was counted on the test bench with his own glass settings and widgets. "Mask", "blur" and "layer" are the three things that are dear for a graphics chip, or keep the processor busy for it.

| For one picture | 0.29.0 | 0.29.1 |
|---|---|---|
| Control Center: blurs | 16 | 1 |
| Control Center: layers of their own | 15 to 19 | 0 to 3 |
| Control Center: masks | 9 | 0 |
| Notifications scrolling: masks | 19 | 0 |
| App Library: masks | 14 to 19 | 0 |
| Home, and the menu of an app: masks | 6 and 17 | 0 |
| Home painted under a panel that covers it | always | never |
| Wake-ups in a minute while another app is in front | 130 | 3 |
| Cards of Notification Center after the pull begins | about half a second | the first picture, 40 ms |

- **Corners.** SKUI cut its corners along Apple's curve, which Android's graphics can only do by painting a mask for each piece on the processor, for every picture anew. Now the cut is a round corner, which costs nothing. The two differ by less than one pixel. Icons keep Apple's curve, because it is part of their picture.
- **One mist.** In Control Center every piece of glass blurred the screen behind it for itself. Now it is blurred once, and all pieces look into the same picture.
- **Panels that are ready.** Over other apps both panels were built from nothing at each pull. Now they are built once, when nothing moves, and wait unseen. The list of notifications goes back to its beginning when it is put away, not when it is next wanted.
- **Clocks that run for nobody.** Timers of widgets, batteries and connections went on behind other apps. They now stop when nobody can see them (`Seen.kt`).
- **A tap in Control Center** rebuilt every control. Now only the one that changed is drawn again.

The counts are from the bench. That they are what the owner felt is a conclusion, and how fast it is on his phone only the phone can tell. The first use of each kind of glass after an update may still stop for a moment, because Android prepares it then.

## The lock screen, and an app on its way home (0.29.2)

The owner's recording of 1 January 2027 (S24+, One UI 9) was gone through picture by picture. In 13 seconds there are about 120 pictures a second while something moves, and hardly one is missing. What looked wrong was where things went.

| Seen in the recording | Why | Now |
|---|---|---|
| After closing an app its icon stopped 9 dp to the right of its place and 17 dp below it, stood there for 0.3 s, and jumped | One UI does not always ask Home where a window should go. Then SKUI aimed at the place the icon has while Home is drawn 6.5 percent smaller | It aims at where the icon comes to rest. Both ways give the same place on the bench, to a tenth of a pixel |
| In that case the icon set out from the middle of the screen, beside the shrinking window | It was the way meant for the Home button | After a swipe it comes out of the window, which is 55 ms later then |
| In the App Library it came back to below its place | It went to where the finger had been | To the icon that was touched, in the App Library, its list and in folders. It opens out of it, too |
| Nothing but the icon for a while as an app opens | Android needs about 275 ms until the app is there | SKUI asks for the app some 50 ms sooner. The rest is Android's |

The lock screen cannot be recorded, so this was found by reading and timing:

| When | What fell into the movement | Now |
|---|---|---|
| The screen lights up | The fade began with the first pictures, which take the phone longest | They are spent in the dark, then it fades |
| | The time was that of when the phone was laid down, until Android told the new one | It is right in the first picture |
| | Hey Siri opened the microphone | 0.4 s later |
| The phone is opened | The lock screen's window was taken down about 0.4 s after the finger, while the icons were landing. Home then took up its work again at the same moment | After 0.78 s, when nothing moves |
| | The window was made untouchable at the very start of the flight | After 0.34 s, when the icons turn round |
| | All widgets were brought up to date | After 0.8 s. The same when one comes Home from an app |
| | SKUI's wallpaper was painted anew, and again whenever Android asked | After 1.2 s, and only if something in it has changed |
| | Jarvis's process was woken | After 1.5 s |
| The swipe begins | Android was asked to open after 8 percent of the way | After 3 percent, so Home has more time to be ready |

The times are from the real lock screen over the real Home on the test bench. How it feels on the phone has to be seen there.

## An app that is left soon after it was opened (0.29.3)

The owner's recording of 2 January 2027 has seven apps in it, each left about a second after it was opened. In none of them did an icon fly home: the window faded in the middle of the screen, for about 0.2 s nothing moved, and then the icon stood in its place.

| Seen | Why | Now |
|---|---|---|
| No flight | Android says that Home is covered only when the new app has settled, which can take seconds. Until then SKUI took an app that was left for one that had never opened, and threw the flight away that One UI had just asked for | Whatever had been in front sends its icon home. Only an app that never came shrinks back into it |
| Opening a second app within 1.5 s could undo the first one's cover | A check after 1.5 s asked only whether any app was opening, not which | It asks for its own |
| Home jumped by 2 percent and turned round as it took over from the picture in the wallpaper | The same: without the flight nothing lay over that moment | The picture of Home lies over it, as with every other app |
| A dark square in the Dock where the icon belongs | The empty place showed the bare photo | It shows the Dock's glass |

`Qk` on the test bench leaves apps before and after Android's word, asked and not asked for a place, from the grid and from the Dock.

## Slower with every app that is opened (0.30)

**What was wrong.** Three things, which added up:

1. Apps often switch parts of themselves on or off when they are opened. Android tells every launcher, and SKUI then drew the icons of all apps anew, on all cores, in the very moment the app was starting.
2. Each app that was opened made SKUI write its whole settings file, and Android made Home wait for that before it let go of the screen.
3. Icons and wallpaper were ordinary pictures. With many apps open the memory gets short, Android throws the copies on the graphics chip away, and every way back Home began with sending them there again.

**Now.** An icon is only drawn when its app has really changed, and not before the phone has settled. In the test 40 such messages led to no icon being drawn, where 0.29.3 drew 4,800. Settings are written by a thread of their own, and nobody waits for it. Icons and wallpaper live on the graphics chip.

SKUI Settings, Motion & Touch, How Apps Open counts on the phone itself how long apps take to open and how many pictures were late.

## Groblin (0.30)

Only the light in the wires is drawn anew, as a few dozen lines, 60 times a second at most and only while it is in sight. It runs out after half a minute without a touch, traffic or a notification, and does not run at all in Low Power Mode. RAM and NET are read once a second while Home is in sight, and drawn only when they change. Everything else is one still picture.

A light with its tail is one small picture that is laid along the wire, where the first version drew twelve lines with a gradient for each. The legs of an icon and the light round it are one picture that all icons share, where the first version drew about two dozen shapes for every icon. What it costs on the phone has not been measured.

## Resting icons (0.30)

Every icon on Home used to keep two springs and a hidden minus sign waiting in the background, in case somebody presses or edits. Now they come into being when they are needed. It looks and feels the same.

## Lived with for 50 hours, sped up (0.30)

`Days` on the test bench: somebody opens apps, pulls the panels down, locks and unlocks, carries icons, makes folders, searches, changes Focus, switches Groblin on and off, installs and removes apps, runs low on battery and taps about at random. After every hour SKUI has to be at rest: nothing may keep drawing, no timer or listener may be left over, no app may be lost or stand on Home twice, and the layout has to survive being saved. Three runs of 16.3, 16.4 and 17.2 hours with 1,266 things done, the last one on the build with the chip in Groblin: no crash, no failure, and after every hour the same number of timers and listeners as at the start.

One thing stood out. The memory in use went from about 56 to 89 MB late in each run, and then stayed there. It was the shelf on which SKUI keeps lock screens that it has made lately. It is limited to 64 MB, so it was not a leak, but it was never given back either. Since then SKUI gives back all of them but the one that is shown as soon as Home is out of sight for Android (`onTrimMemory`).

### And for 8,000 hours, more coarsely

Four more runs of 3,000, 1,500, 1,750 and 1,750 hours, 11 months together, with 6,655 things done. SKUI read the test's clock, so dates, nights with the charger, month ends and the change to daylight saving time in New York really came. Between two things it was mostly quiet, and only some of the pictures were drawn. No crash and no failure, the same number of timers and listeners at the end, files of 0.7 MB and settings of 14 KB that did not grow. A fifth run was planned up to 10,000 hours, and the machine was restarted before that.

The memory of the test went up to 228 MB in two of the runs. Followed back, it was held by the bench, which builds all of the screen anew for every picture and kept old ones. On the way two places turned up where SKUI itself held on to the place of an icon or a page that was gone. They are closed.

### Many apps in a row

`Many` opens 30 apps, one after the other, and compares the first ten with the last ten. Opening: 2,220 and 2,156 ms of work of the bench, coming home: 2,675 and 2,459 ms. Memory asked for, remembered values, waiting work, listeners and windows are the same to the last digit. So what SKUI does for an app does not add up. What Android does with its memory when many apps are open can only be seen on the phone.

This is a test bench with stand-ins for Android. It says nothing about the battery, the heat or the speed of the phone itself.
