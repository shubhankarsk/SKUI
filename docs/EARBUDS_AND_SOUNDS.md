# Earbuds that connect, and SKUI's sounds (0.26)

## The card

When earbuds connect, a card comes up from the foot of the screen, in every app and on its side too: their name, the two buds and their case turning side by side, how full they are, and Done. The screen behind it becomes dark by half. It follows the light or dark theme. It goes after 8 seconds, with Done, when it is pushed down, or with a touch beside it. A finger that goes across turns the buds.

**Made anew in 0.27 after the owner's recording of an iPhone.** Its pictures were straightened first, so that the card could be measured like a flat one:

| | iPhone | SKUI |
|---|---|---|
| Card | 378 by 348 pt, 6 pt from the edges | the same height, as wide as the screen allows |
| Name | 28 pt, light | the same |
| Buds, case | 66 and 98 pt tall | 69 and 97 |
| One turn | 5.8 to 6.2 s, even | 6 s |
| Up and down | none | none |
| Shadow below | none | none |
| Light on the case | front 95%, sides 90%, underside 75% of the card | the same |
| Button | 44 pt tall, corner 8 pt | the same, corner 9 pt |

- **The buds are SKUI's own model,** not a picture of Samsung's or Apple's. The shapes are worked out for every pixel in one shader in `BudsArt.kt`, four times each, so that every edge is clean. A phone that cannot keep up works them out once. That needs Android 13. On older phones the island says who has connected, as before.
- **One number for the charge.** Android tells apps a single level for both buds, and nothing about the case. It needs the permission Nearby Devices, which SKUI already had.
- **What counts as earbuds** goes by the name, since Android calls cars, speakers and headphones by the same kind. Others are announced by the island.
- It does not show on the locked phone.

It needs SKUI Panels. Settings, Dynamic Island, Earbuds has a switch and a preview.

## Samsung's sign

Samsung greets earbuds with a small sign below the camera. No recording shows it so far, so where it comes from is not known. For 6.5 seconds after earbuds connect, SKUI Quick Panel Buttons looks for a small window of Samsung's near the top. If there is one, it is flicked up as a finger would do it, twice at most. The dark behind the card lets that one touch through. SKUI notes whose window that was and how large, and shows it under Settings, Dynamic Island, Earbuds. If the sign stays, that line tells what to look for next.

SKUI's own banner does not repeat what Samsung's app for earbuds and watches says in those seconds.

## Sounds

Apple's sounds belong to Apple and are not in SKUI. These are SKUI's own, calculated in `Chimes.kt` from sines and a little noise, for moments at which an iPhone has a sound:

| Moment | Sound | Needs |
|---|---|---|
| The phone locks | A light click and a bolt, 0.16 s | SKUI Panels, and Samsung's off |
| It begins to charge | Two warm glasses a fifth apart, 1.15 s | SKUI Panels, and Samsung's off |
| A fingerprint has let an app be installed | A step up, 0.75 s | |
| The timer's dial turns | A quiet tick for each step | |

- They keep quiet on silent, on vibrate and during calls.
- **Never two at once.** Samsung has its own sounds for locking and charging, and no app may switch those off. While they are on, SKUI's keep quiet. Settings, Sounds says so and leads to the right page.
- **No sound for Siri.** Its microphone opens at the same moment and would hear it.
- **None for unlocking** either, as on iPhones with Face ID.

Settings, Sounds also puts four tones on the phone: Glasswork for calls, Droplet and Pebble for messages, Daybreak for alarms. They are chosen in Samsung's own settings, like any other tone. The melodies are SKUI's own.

## Since 0.28: the owner's own pair

The card shows the owner's own earbuds, from one of his photos. The photo was cut out of its background, and the shape under it was worked out by hand as a picture of depths. `BudsPhoto.kt` sends a ray through that relief for every point, so the case turns about 20 degrees to each side and keeps its own light, its sticker and its smoky lid. It turns by itself as the card comes up, and a finger can take it further.

It is one side of the case only. A full turn needs pictures from all round, and until those are good enough SKUI's own drawing, which turns all the way with buds and case apart, stays as the other choice: Settings, Dynamic Island, Earbuds Picture. Other people's earbuds always get the drawing.

Nothing of Apple's animation or of Samsung's design files is in it.

## Since 0.28.1: a film in which the case turns all the way round

- The card shows a film of a case that opens, turns by the full 360 degrees in six seconds and shuts again. The card stays until it has (9.2 seconds). A finger that goes across takes hold of the film and turns the case as far as it likes; let go, it runs on from there.
- **Where it comes from.** The owner made it with Google Gemini and gave it to SKUI on 1 January 2027. That film turned the case by half, faded back to the front, ran at 24 pictures a second and stood in a frame of its own. For the card the case was taken off its background, the second half of the turn was made from the first one, seen in a mirror and running back, the pictures in between were worked out so that there are 60 a second, and its jumps were evened out. It is `res/raw/buds.mp4`, 960 by 552, 1.9 MB, without sound.
- It is Gemini's idea of such a case and not a picture of any real one.
- **Earbuds Picture** in Settings, Dynamic Island: this film, SKUI's own 3D model (`BudsArt.kt`, a clear lid, worked out for every pixel on the phone), or the photo that turns a little to each side.
- **Use a Video on the Card**: the owner chooses a video and where it begins. SKUI cuts twelve seconds out of it without its sound, leaves out black borders, and plays that on the card. It stays in SKUI's own folder on the phone and is in no backup.
- The first picture of the film is in the app by itself as well, so that the card never comes up empty. If a phone cannot play the film, the model takes its place.
