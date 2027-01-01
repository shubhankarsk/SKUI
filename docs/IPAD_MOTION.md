# The motion of iPadOS 27, measured

SKUI 0.25 moves on springs fitted to five screen recordings of the owner's iPad (iPadOS 27, 2360 by 1640 pixels, 60 pictures a second, 30 December 2026). Icons, cards and windows were followed picture by picture, and a spring was fitted to each path. The rest of a fit is mostly between 0.1 and 1% of the way.

Nothing here has been watched on the phone yet. SKUI's side was checked by running its source on a computer, with stand-ins for Android, and looking at the pictures it draws.

A spring is written as response / damping. Response is about the time in seconds that a move takes. Damping 1 means no bounce at all. All of them are in the object `Motion` in `Physics.kt`.

## What was measured

| Movement | Spring on the iPad |
|---|---|
| App opens | 0.29–0.32 / 1. The icon's picture is stretched over the card and gone within three pictures |
| App closes, sideways | 0.40 / 0.85 |
| App closes, up and down | 0.44–0.47 / 0.91–1 |
| App closes, size | about 0.5 / 0.86, with the speed of the swipe. The icon shrinks to 0.45–0.64 of its size and swells back |
| Home Screen behind a closing app | 0.957 to 1 on 0.56–0.60 / 1, wallpaper from 43% light to full |
| App Library out of the Dock | sideways 0.33–0.35 / 0.79, up 0.36 / 0.95, size 0.36 / 0.88, cards 20 ms apart |
| App Library back into the Dock | 0.32 / 0.91, last card first |
| Category opens, closes | 0.48 / 1, outermost first; 0.33 / 0.92–1.05, middle first |
| Control Center | dims to 56% within 100 ms; closes on 0.314 / 1; springs back from a pull on 0.48 / 0.68 |
| Control Center, next page | 0.39 / 0.77 |
| A control unfolds, folds | 0.29–0.33 / 0.84–0.87; 0.26 / 0.94 |
| Notification Center comes, goes | 0.366 / 0.98; 0.46–0.575 / 1 |
| Pile of notifications | 0.525 / 0.91 |
| Search or Ask | field across 0.40 / 0.73, down 0.41 / 0.82; the results grow from about 0.75 |
| Lists | bounce 0.5 / 1 under a finger that lets go, 0.65 / 1 when a throw runs into the end |

**Three things make it look smooth.** Nothing changes its picture halfway: icon, card and window are one body. Every move takes over the speed of the finger or of the move before it. And the parts of one move start a few hundredths of a second apart instead of all together.

## Siri

| Moment | On the iPad |
|---|---|
| Comes | Black pours out of the upper edge, lets go after 0.18 s and hangs still after 0.35 s. Its light is on after 0.07 s |
| Listens | One ribbon of white light. Only its edges are coloured, and each edge changes its colour by itself. White haze above it, a white glow below the glass |
| Starts to think | The ribbon runs together into one glowing point within 0.05 s, which shrinks while the drop does |
| Thinks | Six points in a ring of 12.7 pt. The ring turns once in 8 s, and a swell runs round it in 0.87 s |
| Answers | The body widens in about 0.3 s. The words come out of a blur over the next 0.3 s |
| Speaks | A band of light along the lower edge follows the voice, white with a little blue or orange |

The iPad's drop is a ball of 125 pt. SKUI keeps the shape of the iPhone, 170 by 126 pt, and its black capsule for thinking, and takes light and timing from the iPad.

**The band follows the real voice.** Android's speech engine hands over the sound that it is about to play. SKUI measures how loud that is, 31 times a second, and needs no microphone for it. An engine that keeps its sound to itself gets a calm, even light, and so do answers that Bixby speaks.

## Opening and closing apps

Samsung moves the windows of other apps, and an app cannot change that. In a recording of the phone, One UI does not lead the window to SKUI's icon. It shrinks towards the lower middle and fades within about 100 ms, then the wallpaper is bare for 100 to 150 ms, and when an app opens, its window zooms a second time.

So SKUI draws both moves itself, in the window of SKUI Panels that lies over everything:

- **Opening.** The icon grows into a card in the colour of the app's own first screen, which SKUI looks up beforehand. The app's window arrives under it. SKUI also asks Android not to show the icon a second time in the middle of the empty window. Whether One UI follows that has to be seen.
- **Closing.** The icon comes up over Samsung's shrinking window, follows it for the first 31 ms, takes on its speed, and flies home from there on the iPad's springs. After the Home button there is no window to follow, and the icon sets off from the middle of the screen.

Without SKUI Panels both are drawn on the Home Screen itself. The end of opening and the start of closing are then hidden behind what Samsung shows.

### What 0.26 changed

The recording of 0.25 showed two faults, and both came from waiting.

- **Opening left an empty card.** The icon was gone after 50 ms, and the app's first picture came up to a second later. Now the icon, or the cover of the song for a player, stays in the middle of the card until the app's window is there. SKUI Panels sees the window arrive, and only then the card dissolves. The colour runs from the edge of the icon into the app's own first colour. The corners stay those of the screen until the card is larger than the screen, so nothing square shows. If the window is not seen, the card goes after 1.1 s at the latest.
- **Closing showed bare wallpaper.** Samsung's Home comes back slowly. SKUI now keeps a picture of its own Home, made 0.7 s after it came to rest, and lays it over everything within about 60 ms while the icon flies home. If the icon is not on the page that shows, nothing flies at all: that picture fades in once.

The picture of Home is in memory only, is made anew after every change, and is let go with the page.

`Voyage.kt` has the flights, `Splash.kt` the colours, `HomePicture.kt` the picture of Home.

## Speed

SKUI Settings, Motion & Touch has a slider for the speed of everything. The numbers above hold at 100%. The first start of 0.25 sets it to 100% once, because the older springs were slower and many a slider was set to make up for that.

## Not the same as on the iPad

- **The window under the finger.** While an app is being swiped away it is Samsung's.
- **Glass over other apps.** Android does not show SKUI what another app draws, so there Siri's glass is clear but bends nothing. On the Home Screen it does.
- **Pictures a second.** The iPad was recorded at 60, the phone runs at up to 120. What happens between two of the 60 pictures was not measured.

## What 0.27 changed

The owner's recording of 0.26 (100 seconds, 48 apps opened and closed or left early) showed three faults.

- **A coloured band on Home.** SKUI's status bar for other apps fades in 70 ms, and its window went to sleep after 140 ms. If the phone was busy just then, the fade had not even begun, and the bar stood still over Home, whole or half. It is now taken away as a whole after that time, whether it has faded or not.
- **An icon in mid-air.** With a second press of the Home button Home turned to its first page while an icon was still flying to a place on another one. The flight now ends when the page changes.
- **Bare wallpaper, 0.3 to 0.5 s.** From the moment a finger begins to swipe an app away, Samsung shows the phone's wallpaper behind it, and lets Home in only after the finger has gone. No app can draw anything between the two. But the wallpaper itself can be SKUI's: `HomeWallpaper.kt` is a still picture of the photo with Home's icons on it, without the icon of the app that is open. It is drawn anew when Home changes, and shows only the photo while the phone is locked or another launcher is in use. The owner turns it on in Settings, Motion & Touch, in Android's own dialog.

Samsung's list of recent apps flashes up now and then between an app and Home. That is Samsung's, and SKUI has no say in it.

## Gestures, haptics and frames (0.28)

- **Sheets** go exactly where the finger goes, can be caught on their way, and carry on at the finger's speed. A pull at the top of a list in one takes the sheet along, and pushing back puts it in place before the list moves. The dark behind belongs to the same movement. Checked in the bench: 1:1 within a point, and a finger that rested lets go at no speed.
- **Folders** do the same, see ICONS_AND_WIDGETS.
- **Haptics** (`Taps.kt`) are light, one for each thing: held long enough, a step, a page in its place, an icon put down, a switch on and off, a slider at its end. They use Android's own names for them, so their strength is the one set in the phone's settings.
- **Frames.** Control Center asked Android a dozen things while it was opening, on the thread that draws. That now happens aside. The brightness and the volume are only written when a slider reaches the next step. Switches, the small island and the status bar no longer rebuild their part of the screen for each frame of a movement.
- **At rest** nothing of SKUI's moves on Home but the second hand. The look at an app's colours, which takes a picture of the screen, comes after 9 seconds, then 18, 36 and 72 as long as nothing changes, and not at all while the phone saves power. The bars beside a song stand still then, too.

Not measured on the phone: real frame times, and what this saves.
