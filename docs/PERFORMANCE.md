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
