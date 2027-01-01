# Why Apple's glass looks quiet, and what SKUI does since 0.27

Measured on 31 December 2026 in two recordings of the owner's own: his iPad with iPadOS 27 (2360 by 1640 pixels, sharp to the pixel) for the Dock, the App Library and Control Center, and an iPhone's lock screen for the clock. Compared with the measurements of [shayann07/liquidglass](https://github.com/shayann07/liquidglass/blob/main/docs/research/measured-model.md) on an iPhone 13 with iOS 27, which agree in kind.

Nothing here has been watched on the phone yet. It was drawn by the real source on a test bench.

## What was wrong

The owner asked why Apple's glass has a subtlety that SKUI's lacks. His screenshot of 0.26 shows it: the photo under the Dock was drawn out into stripes, and every piece had an equally bright line all the way round.

| | iPad | SKUI 0.26 | SKUI 0.27 |
|---|---|---|---|
| How far the edge bends | 22 pt, over a band of 19 pt | up to 66 pt, over 26 pt | 1.16 times the band, at 75% |
| How wide the band is | about 0.6 of the corner's radius | a third of the height | 0.6 of the corner's radius, 20 dp at most |
| Middle | flat | flat | flat |
| Colour fringe | none | yes | none |
| Fine line, level edges | light is added, 60 to 68 of 255 | white, 90% on two sides | light is added, 30% of white |
| Fine line, upright edges | none | 16 to 60% white | none |
| Beside upright edges | a hair of shade, 40% | none | a hair of shade, 40% |
| Inside the line | +25 of 255, gone after 5 pt | almost none | +27, gone after 5 pt |
| Body | adds 18 to 22 of 255 in the App Library, 15 in the Dock | a film of white, 16.5% | adds 20 and 14 |
| Contrast behind the Dock | brightest spots from 151 down to 62 | unchanged | the photo out of focus is mixed in, 39% at Frost 2 |
| Shadow around it | none in the App Library or the Dock | a shadow as of 10 dp | none; menus keep theirs |

**In one sentence:** Apple's glass changes little, and only where one would expect glass to do it, along the edges that face the light.

The bend was found by comparing rows of pixels in the gaps between the icons of the Dock: the row 1 px below its edge shows the same as the row 30 px below, 5 px the same as 23 px, 10 px the same as 16 px. So the edge mirrors what lies a little further in.

**Added light instead of white.** A white line covers the colour behind it. Light that is added keeps it, so the line is bluish on blue and pink on pink, as on the iPad.

**Tilt.** At rest light falls from straight above. When the phone is tilted, it reaches further down one side.

## Control Center

The iPad darkens the screen behind it by exactly half (0.50 of the light is left, everywhere on the screen). An iPhone leaves 0.36 and adds 10 of 255. SKUI left about 0.75, which made its buttons look flat. It leaves 0.5 now, and 0.38 on a bright photo. The buttons have the soft inner light as well.

## The sliders

They mean the same everywhere. Settings, Liquid Glass shows Home, the App Library and the Quick Panel, one at a time.

- **Clear to Tinted** goes over the whole range. At Clear the dark under menus and sheets is down to a third.
- **Frost** is how much of the soft photo is mixed in, and how soft that is.
- **Refraction** is the bend and the strength of the edges. 75% is as measured.

`Glass.kt` has the lens, `GlassMix.kt` what the sliders mean, and `IosTokens.kt` the line and the shade along the edges.

## The large clock

SKUI pulled the outlines of a font taller. Bows got kinks, and strokes different weights. `TallDigits.kt` draws each digit with one pen of the same width instead, as straight lines and half circles, and only the straight lines grow. Proportions are those of the iPhone in the recording: a digit 3.7 times as wide as its stroke, dots at 0.3 and 0.7 of the height.

The glass of the digits is the photo out of focus, lighter by about half, with a fine line inside its edge. The dark halo and the outline are gone.

## The page in Settings (0.28)

One slider from clear to tinted, as in iOS 27, with a page of words and pictures above it that scrolls under two glass buttons. Below, the same can be seen on Home, in the App Library and in Control Center. Fine Tuning has the single values.

**What it changes:** everything of SKUI's: the Dock and its Search button, menus, folders, Search, the App Library, Control Center, Notification Center, banners, the buttons of the Lock Screen and the sheets. Six of these were compared at both ends of the slider, and each of them changed. On Home the difference is small, because little of Home is glass. It does not change Samsung's screens or other apps, which no app can.

## One set of values (0.28)

A comparison of all screens found the same thing done in different ways in 13 places. Since then sheets have one grey (#1C1C1E), one corner (38), one darkness behind them (half) and one spring (0.33 s, no bounce). A page of Settings moves as fast as an app opens (0.29 s), and search fields and round buttons in Settings are 44 high. The values are in `IosTokens.kt` and in `Motion`.

## Sheets (0.28)

Everything that slides up is one sheet now (`Sheets.kt`): Customize, Add Widget, Edit Widget, Add a Control, all sheets of the lock screen's editor, and Focus. They are glass over what is really
behind them, darkened so that white words can be read over a bright sky as well as over dark leaves, and end 8 points from the edges. The cards on Home that ask for something and the one in Notification Center
are glass, too.
