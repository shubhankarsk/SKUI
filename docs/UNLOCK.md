# Unlocking like an iPhone

Measured in December 2026 on the owner's recording of an iPhone with a Dynamic Island, filmed from above at 60 pictures a second. The screen was straightened in the picture, and each icon, the Dock and the sheet were followed from picture to picture. Points are those of a screen 393 wide. Times count from the moment the finger lets go.

## What the iPhone does

| Part | Movement | Fits the recording to |
|---|---|---|
| Lock screen | A pane of clear glass. It follows the finger, then leaves with the finger's speed: spring with response 0.374 s, damping 0.95 | 0.7 points on average |
| Its lower edge | Corners like the screen's own (about 55). Along the last 30 points or so it bends what is behind it | By eye |
| Clock and the lock screen's own colours | Gone within one or two pictures of letting go. The buttons, the bar and "No Older Notifications" leave with the sheet | By eye |
| Photo | Does not move or grow at all | Under 1 point |
| Photo below the sheet | 37 percent darker at first, back to normal by the time the sheet has passed four fifths of the screen | 2 percent |
| Icons and widgets | Come from in front of the screen, first seen at about 4 times their size after 0.1 s. They end up 3 percent too small after 0.35 s and grow back until 0.7 s | 1.4 points over 534 measured places |
| Their order | From the middle outwards. The farther an icon is from the middle, in rows and columns, the slower it is: 0.43 s in the middle, 0.65 s for the widgets at the top | |
| Dock and search button | Only slide up. 15 points too high after 0.4 s, then back | 0.3 points |
| Status bar | Fades in where it belongs, 0.15 to 0.19 s | By eye |
| Padlock | The island is 168 wide with it, 127 without. It turns open in 0.2 s, stays 0.3 s and goes | By eye |
| Not recognised | After 1.1 s the island widens by a tenth for 0.3 s, and "Swipe up to unlock" replaces the day | By eye |
| Waking | Up from black in 0.24 s, the words ahead of the photo | By eye |

The formulas are in `UnlockMotion.kt`, the glass sheet in `CoverSheet.kt`.

## How SKUI does it

An iPhone plays this as one move. On Android two windows have to: SKUI's lock screen and Home.

1. When the phone already knows its owner, SKUI asks Android to unlock while the finger is still pulling. With a PIN to enter, Samsung's PIN screen comes first and the sheet leaves after it.
2. Android then lets SKUI's lock screen be seen through. It hides what is under it with the same photo Home has, until Home is drawn.
3. When the finger lets go, that photo goes, the sheet flies on, and Home's icons come. If Home is late, they begin later but move the same.

## What is not known

- All this was compiled against stand-ins for Android and calculated against the recording. It has not run on a phone.
- How quickly One UI hands over in step 2, and whether it adds an animation of its own there.
- With SKUI's lock screen switched off, Samsung's own lock screen leaves in Samsung's way. Only Home's part is an iPhone's then.
- The recording is one unlock with one flick. How a slow swipe looks on an iPhone was not measured.
