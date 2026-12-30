# The Dynamic Island's states, read off a video

For music, the timer and the flashlight `IOS_27_FROM_VIDEO.md` has newer and better measurements, and SKUI follows those.

Source: a recording of the video "Dynamic Island: How To Make It (Really) Useful In 2026" (Nikias Molina), played on the
owner's phone. It shows an iPhone with an older iOS than 27, filmed by a camera and shown about 250 pixels wide, so
sizes are good to about 2 points. Only the flashlight was played at normal speed, so only it could be timed.

| State | Closed | Open |
|---|---|---|
| Call | Green handset and time on the left, moving waveform on the right. 238 pt wide on a 440 pt screen, and the signal bars leave the status bar | One row: face, green time over the name, speaker, red button |
| Incoming call | Face on the left, handset on the right | One row: face, name, red and green button |
| Timer | Orange ring that runs out, time on the right. 200 pt wide | Round buttons, "Timer", large time |
| Screen recording | Only a red dot. 169 pt wide | Red dot and time over "Screen Recording", white ring with a red square |
| Voice recording | Red waveform and time | Waveform, time and the same stop button |
| Directions | Only the next turn, in light blue. 191 pt wide | Not shown |
| AirPods | Picture and a ring | Picture, "Connected" over the name, green ring with the charge |
| Music | Cover and waveform | Cover beside the camera, name below it, times at both ends of the line, star, back, pause, forward, output. 204 pt high |
| Flashlight | Torch on the left. 192 pt wide | Tall panel. Off: the beam draws back into the lens over about 0.6 s, then the panel folds |

One-row panels are 84 pt high.

Springs fitted to the flashlight's lower edge, 30 frames a second, error under 1% of the travel:

| Movement | Response | Damping |
|---|---|---|
| Opens | 0.45 s | 0.90 |
| Folds | 0.49 s | 0.85 |
