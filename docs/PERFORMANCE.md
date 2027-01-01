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

**From the first start.** `app/src/main/baseline-prof.txt` has Android translate SKUI's code as it is installed. Without it, everything is slow after each update until the phone has learned what is used.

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
