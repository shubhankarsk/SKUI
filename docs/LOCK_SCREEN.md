# The lock screen and its editor

What iOS 27 lets its owner change about the lock screen, and how SKUI does the same on Android.

## What can be done

| iOS 27 | SKUI |
|---|---|
| Hold the lock screen for the gallery | Same. On a phone that is still locked, Android asks for a fingerprint or PIN first |
| Swipe between lock screens, swipe one up to delete it, + for another | Same. The last one stays |
| Customize, then Lock Screen or Home Screen | Same |
| Photos, Photo Shuffle, Emoji, Weather, Color | Same. Shuffle turns on tap, on lock, hourly or daily |
| Astronomy, Collections, live photos, spatial scenes | Not there |
| Swipe for looks, pinch to crop | Natural, Black & White, Duotone, Color Wash; pinching with two fingers |
| Clock: fonts, weight, figures, Glass or Solid, color, strength, size, compact | Eight fonts, figures of 0 to 9, Arabic and Devanagari, all the rest. Instead of Glass or Solid there is a slider from one to the other. The small clock has fonts, weight and figures too |
| Clock grows with its corner | Same, for the first font only, as on iOS |
| Subject in front of the clock | Same. Not with widgets under the clock, and not where it would hide the time |
| A widget beside the day, a row of four under the clock or at the bottom | Same places, with SKUI's own widgets: battery, earbuds, calendar, alarm, two cities, weather, rain, sun, UV, humidity. Widgets of other apps do not work there |
| Change or remove the two buttons | Any control of SKUI's Control Center that fits a small button |
| Tie one to a Focus | Yes, one lock screen to each Focus |
| Wallpaper pair, blur, color, gradient or another photo on Home | Same |

## Files

- `LockDesign.kt`: one lock screen as data, how it is saved, and the drawn scenes. No Android in it.
- `LockStore.kt`: all of them, which one is on, their pictures, and what Home shows with each.
- `GlassClock.kt`: the clock's outlines. `LockWidgets.kt`: the day, the widgets and what they know.
- `LockStudio.kt`: the gallery. `LockEditor.kt`: the editor and its sheets.
- `Depth.kt`: finds what a photo is of.

## Notes

- **Gallery and lock screen are two windows.** The gallery lies over the lock screen, which stays where it is, and its first and last pictures are the lock screen's own, so nothing jumps.
- **Subject.** U²-Net-p with 1.1 million weights runs in Kotlin on the phone, once for each photo. It takes about 5 seconds on two cores of the test computer and about 100 MB for that long. A guided filter then draws the edge along the edges of the photo. No photo leaves the phone.
- **The phone's own wallpaper** cannot be read by apps. Until a photo is chosen in SKUI, the first lock screen shows it only in place, not in the gallery.
- Lock screens are not part of SKUI's backup, because their photos are not either.

## How it was tested

There was no phone and no Android emulator. Instead, the real source code ran on a stand-in for Compose that lays out, draws, animates and takes touches:

- Scripts went through adding, cropping, restyling, fonts, colors, size, widgets, buttons, pairing, deleting and closing, and the pictures were looked at.
- About 5,000 random taps, drags, pinches and Back presses caused no crash.
- 4,000 random lock screens were saved and read back without a difference.
- The lock screen and the first and last pictures of the gallery differ by 1.9 of 255 on average, which is JPEG noise.
- The subject finder agrees with the original network to 0.001 to 0.004 on average on four photos.

The stand-in does not have Android's shaders, keyguard, photo picker or keyboard, so those parts have only been read through.

## The clock (0.24)

The digits were a flat, milky fill with the same thin line all around, and the hole of a 4 was filled in by mistake. Now they are glass with thickness. The photo is a little larger behind the flat of a digit and more and more so toward its rim. Each piece of an edge is lit by how it faces a lamp above and to the left, with light shining through at the far side. Corners are a little round. Notifications and the player are frosted, so that their words can be read over any photo.

## Notifications (0.26)

From the owner's recording of two iPhones side by side, the newer one with iOS 26, looked at 15 pictures a second and more.

| On the iPhone | SKUI |
|---|---|
| At rest there is only the clock. What came before the phone was last put down is out of sight | Same. What has come since then stands low on the screen |
| A swipe from the middle brings the list up from a line just above the buttons, or above the widgets if those stand at the bottom | Same |
| The first card appears on that line, a little narrower and faint, then the title comes out of a blur once the card has left the line | Same |
| Cards that do not fit wait behind the last one that does, two of them looking out | Same, 8.6 and 14 pt |
| The clock keeps its height until the list pushes against it, and then gives way by exactly as much | Same |
| The wallpaper gets darker by about a third within half a second, and is the last thing to clear up again | Same, 36% within 0.52 s |
| Scrolled further, the clock leaves and the time stands beside the island | Same |
| A throw back down ends under the small clock, and the next one puts the list away | Same |
| A swipe from the lower edge opens the phone | Same. Once the list is at its end, a swipe up anywhere does it too |

**The swipe that opens the phone now begins at the lower edge** when there are older notifications, as on an iPhone. Without any, a swipe up anywhere still opens it.

Notification Center uses the same list. There it opens right away, with new notifications above its title. `NoticeShelf.kt` holds the line and the two resting places, `NoticeBoard.kt` the cards, `NoticeCurtain.kt` the pane of glass on which Notification Center comes down.

## Wallpaper (0.28)

- **Home has its own cut of the photo.** Two fingers make it larger, one moves it, two taps zoom, with the owner's own icons on it. The lock screen keeps its own cut. "Same as Lock Screen" takes Home's back.
- **Blur** has a slider, and colours two lines on which any colour can be chosen.
- **SKUI's own wallpaper**, under Add New Wallpaper: a low sun behind fluted glass, painted by `OwnWallpaper.kt`. Dynamic goes with the time of day and is painted again each hour, when Home is next seen. The others stay as they are, and one takes any colour. It is not Apple's wallpaper, which belongs to Apple.
- A pinch no longer lags behind the fingers. Both editors worked from what was drawn last, and lost a movement when two came at once.

## What stands in front of the clock (0.28)

The small network that looks for what a photo is of finds nothing in a skyline. Two more ways come after it:

1. **The sky.** It is followed down from the top edge over everything that changes softly. What is left and stands on the ground is in front: mountains, roofs, trees.
2. **A second look** at the part of the screen where the clock stands. In a wide view a tower is too small to be the subject, but there it is. This takes a few seconds, once for each photo.

What is in front may cover some of the upper half of the clock, or keep to its lower half. The Home wallpaper on the Lock Screen has this effect now, too. It is worked out on the phone. Tried on five photos, one of them rebuilt from
the owner's picture of the Empire State Building.

## Depth with widgets (0.29)

An iPhone ends the depth effect as soon as widgets stand under the clock, and until 0.28.1 SKUI did the same. Its owner wants both. What the photo shows now stands in front of the clock with widgets as well. The widgets themselves are drawn over it, so they can always be read.

## The glass clock (0.29.1)

On Android 13 and later a shader draws the digits (`ClockGlass.kt`). The photo bends towards their rims, the rims catch the light from where the phone is tilted to, and inside there is the photo, soft or sharp. **Font & Color** has a slider for it: at the left end the digits are one plain colour with no glass at all, in the middle they are frosted, and at the right end perfectly clear. A lock screen that was set to Solid stays solid. Over very bright photos the glass is a little darker, or the time could not be read.

Over another app Notification Center shows the lock screen's photo, as on an iPhone, where it is the lock screen that comes down.
