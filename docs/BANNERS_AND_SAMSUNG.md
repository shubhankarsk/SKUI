# SKUI's banners, and what Samsung still draws (0.24)

From the owner's screenshots and recording of the evening of 30 December 2026. Everything here ran on a test bench with the real source, not on a phone.

Android gives an app no way to switch off another app's pop-ups, the system's charging pill or its panel. SKUI can only lie over them, since an accessibility service draws above the status bar, or shut them.

| What he saw | Now |
|---|---|
| Samsung's pop-up for a new notification | SKUI's own banner lies over it. It slides in from the left as in iOS 27, waits 5.2 s, and longer if Samsung's is still there. Up or to the right sends it away, down opens it for an answer |
| Two clocks side by side | Samsung's clock comes with its pop-up. SKUI's status bar is laid over it for that time |
| Samsung's battery pill as the phone begins to charge | Covered for 5.2 s with the part of the wallpaper that is there anyway, and SKUI's battery |
| The Charging island over the clock | 200 dp wide, was 262 |
| Samsung's panel, and SKUI's Notification Center over it | Samsung's is shut as soon as it opens, and SKUI's comes instead |
| Android's Internet window behind SKUI's Wi-Fi list | Whatever SKUI opened for a switch is shut again, also when time runs out in the middle. The list has a ground of its own when there is no picture of the app |

## How it knows

SKUI Panels is told by Android that a window of the system has opened. SKUI Quick Panel Buttons then looks where Samsung's windows are and what their parts are called, not what is in them. The question for a fingerprint, the power menu and similar windows are as large as the panel. They are recognised and left alone.

A banner appears by Android's own rules for pop-ups: important enough, not silenced, not the second alert of one that may only alert once, and only the right one of a group.

## Limits

- **Calls and alarms stay Samsung's.** If SKUI failed there, one would be missed.
- Both accessibility services have to be on. Without them SKUI shows no banners, since two of the same would be worse than Samsung's alone.
- Samsung's pop-up may be seen for a moment if it is faster than SKUI.
- Sending a banner away makes one gesture: SKUI flicks Samsung's pop-up up after it. Android then keeps that app's pop-ups back for about a minute.
- On Home the cover for the status bar works only where SKUI has its own wallpaper, and while nothing is open.
- How One UI 9 names its panel for accessibility services is not known. If SKUI does not recognise it, it stays open as before.

## Samsung's status bar over SKUI's panels (0.26)

Every pull from the very top of Home also calls Android's own status bar for about a second, and no app can prevent that. In 0.25 it lay over SKUI's panel. Now a pull that begins at the very top opens the panel in the window of SKUI Panels, which lies above that bar. A picture of Home without its status bar stands behind it. A touch at the top that turns out to be something else is handed back to Home.

**Left open:** a pull on the island for Siri or Search still goes to Home itself, so there Samsung's bar can show for a moment.

Notification Center comes down as a pane of clear glass whose edge bends what is behind it, and Home stands still under it. The list, the clock and the buttons are those of the lock screen, see `LOCK_SCREEN.md`.

For Samsung's sign when earbuds connect see `EARBUDS_AND_SOUNDS.md`.

