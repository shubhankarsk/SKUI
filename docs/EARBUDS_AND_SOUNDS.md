# Earbuds that connect, and SKUI's sounds (0.26)

## The card

When earbuds connect, a card comes up from the foot of the screen, in every app and on its side too: their name, the two buds and their case turning in the air, and their charge. It follows the light or dark theme. It goes after 8 seconds, with its cross, when it is pushed down, or with the first touch elsewhere. A finger that goes across turns them.

- **Measured on the owner's recording of an iPhone:** one turn in 6.5 s, 6 pt from the edges, the name in 26 to 28 pt, the charge below the buds.
- **The model is SKUI's own.** It is not a picture of Samsung's or Apple's earbuds. The shapes are worked out for every pixel from spheres, rounded slabs and sticks, in one shader in `BudsArt.kt`. That needs Android 13. On older phones the island says who has connected, as before.
- **One number for the charge.** Android tells apps a single level for both buds, and nothing about the case. It needs the permission Nearby Devices, which SKUI already had.
- **What counts as earbuds** goes by the name, since Android calls cars, speakers and headphones by the same kind. Others are announced by the island.
- It does not show on the locked phone.

It needs SKUI Panels. Settings, Dynamic Island, Earbuds has a switch and a preview.

## Samsung's sign

Samsung greets earbuds with a small sign below the camera. No recording shows it so far, so where it comes from is not known. For 6.5 seconds after earbuds connect, SKUI Quick Panel Buttons looks for a small window of Samsung's near the top. If there is one, it is flicked up as a finger would do it, twice at most. SKUI notes whose window that was and how large, and shows it under Settings, Dynamic Island, Earbuds. If the sign stays, that line tells what to look for next.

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
