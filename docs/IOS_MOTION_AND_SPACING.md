# Match the iPhone with measured springs

Since 0.25 the springs in SKUI are those of iPadOS 27 in `IPAD_MOTION.md`, which were measured on direct recordings. What this page says about springs is history. Its sizes still hold.

Your recording fills the gap Apple leaves: iPhone system screens settle in roughly **0.2 to 0.4 seconds, almost always without bounce**. Only the closing app and the long-press menu overshoot, and only slightly. Spacing carries over with a single factor, because the S24+ screen has nearly the same shape as this iPhone's: **multiply points by 0.955 to get dp**. Glass brightens what lies behind it and strengthens its colour, which a plain white film cannot copy. iOS 27 changes the look of the glass and several gestures, but we found no evidence that it changed animation timing. SKUI can reproduce all of this on surfaces it draws itself. Android does not let it control another app's window, so opening and closing apps can only be imitated. The recording shows iOS 26, so nothing here is a first-hand iOS 27 measurement, and nothing was tested on your S24+.

**How to read this.** Each value carries one of four labels.

| Label | Meaning |
|---|---|
| **Measured** | Read frame by frame from your recording. A second camera filmed the phone at 30 frames per second, so allow ±1.5 pt and ±33 ms |
| **Apple** | Published by Apple |
| **Third party** | Someone else's claim, not confirmed by Apple |
| **Calculated** | Our arithmetic or starting value, to tune by eye |

## Most screens settle within 0.4 seconds, without bounce

Springs are written for Compose as `spring(dampingRatio, stiffness)`. "Fit" means the spring was matched to the recorded frames. "Start" means we calculated it from the measured time alone.

| Movement | Measured | Spring |
|---|---|---|
| App opens | 200–230 ms; card corner stays 45–50 pt | `1.0, 469` fit |
| App closes | 240–270 ms after release | `0.86, 273` fit |
| Page swipe | No bounce | `1.0, 400` fit |
| Unlock | Replaced in 0.22 by a closer measurement, see `UNLOCK.md` | |
| Spotlight | About 300 ms | `1.0, 386` start |
| Notification Center | About 370 ms after release | `1.0, 247` start |
| Control Center | About 400 ms overall | `0.86, 224` start |
| Long-press menu | 165–200 ms, slight overshoot; closes in 70 ms when edit mode starts | `0.8, 542` start |
| Notification removed | Gap closes in about 250 ms | `1.0, 542` start |

One frame of error is about 15% of an app opening, so finer tuning than that has no basis. To convert other values, stiffness is (2π ÷ response in seconds)².

**What moves, screen by screen (measured).**

| Screen | Behaviour to copy |
|---|---|
| App open and close | Icon and app content swap within about one frame. The whole Home Screen, wallpaper and Dock included, blurs heavily and shrinks to 0.93–0.94. On return it sharpens over about 200 ms |
| App Library | An ordinary page. The Dock and Search pill slide away with the last Home page and the wallpaper blurs. No cards fly in |
| Page dots | Stay 0.7–1 s after a swipe, then crossfade to "Search" |
| Spotlight | Home shrinks to 0.93 in about 100 ms. The field grows out of the Search pill while rising with the keyboard |
| Control Center | Fades in at full size, with no scaling from the corner. Content follows the finger 40–45 pt too far, then springs back |
| Notification Center | A glass sheet with a rounded, refracting bottom edge follows the finger. Home icons fly outward and fade as it covers them |
| Long-press menu | Grows from the icon's corner. Home is neither blurred nor dimmed |
| Dynamic Island timer | The shape grows first, then the content sharpens and fades in over about 130 ms |

**How this fits what Apple says.** Apple's design talk gives a tap [100% damping because it carries no momentum, and a dismissing swipe 80%](https://developer.apple.com/videos/play/wwdc2018/803/?time=587). The measured app opening (1.0) and closing (0.86) follow that logic. Do not borrow SwiftUI's default spring: its [documented response of 0.55 s](https://developer.apple.com/documentation/swiftui/animation/default.md) is 1.4 to 2.5 times slower than the springs fitted here. We found no Apple figure for any of these system animations. One third-party comparison supports the fast start, putting app opening about [150 ms quicker than on iOS 18](https://9to5mac.com/2025/08/14/ios-26-animation-speed-old-iphone-feel-faster/).

**One conflict.** An image caption in Apple's guide describes [a blurred Home Screen behind the long-press menu](https://support.apple.com/en-ie/guide/iphone/iphcc8f419db/ios). The recording shows none. Follow the recording.

**In SKUI 0.16.** These springs are in one place, the object `Motion` in `Physics.kt`, and the Home Screen, panels, Search and unlocking all use it. The App Library is an ordinary page unless "iPad App Library Animation" is switched on in SKUI Settings. None of this has been watched on the phone yet.

## One factor, 0.955, converts every measured size

The dp column assumes a 384 dp wide screen. Heights convert the same way, since both screens are about 2.17 times as tall as they are wide. In code, pass the point value to SKUI's `pt()` helper, which rescales if the display size setting changes.

| Control Center | Measured, pt | S24+, dp |
|---|---|---|
| Cell / gap | 68.6 / 15.8 | 65.5 / 15.1 |
| Centre to centre, both ways | 84.4 | 80.6 |
| Side margin | 39.7 | 37.9 |
| Status row centre / first module top | 107 / 135.6 | 102 / 129.5 |
| Large module corner | 28–30 | 27–29 |
| Connectivity circles, large / small | 56 / 25.5 | 53.5 / 24.4 |
| Media artwork / AirPlay circle | 53 / 40 | 51 / 38 |

Four cells, three gaps and two margins add up to 401.2 of 402 pt, so the measurements check out. Eight rows also fit, matching the third-party description of a [4 by 8 grid](https://www.macrumors.com/how-to/ios-reorder-resize-buttons-control-center/). Small modules are circles and sliders are capsules. The plus button (left) and power button (right) sit level with the island. Page icons run down the right edge. The connectivity group has three large circles (Airplane, AirDrop, Wi-Fi) and a 2×2 cluster (mobile data, Bluetooth, hotspot, satellite).

| Other screens | Measured, pt | S24+, dp |
|---|---|---|
| Clock digit height | About 96 | 92 |
| Date text | 17–20 | 16–19 |
| Notification Center title / close button | 26 / 33 | 25 / 32 |
| Notification card side margin / corner | 15.6 / 24–28 | 15 / 23–27 |
| Card icon / its inset / text start | 39 / 13 / 63 | 37 / 12 / 60 |
| Flashlight and camera circles | 56 | 53.5 |
| Spotlight field height / card corner | 45 / about 28 | 43 / 27 |
| Long-press menu width | About 250 | 239 |

**Details worth copying (measured).** A notification count is a round badge on the icon's top right corner, and a stack shows two or three hairline outlines. The long-press menu puts icons on the left, Remove first in red, and icon or widget sizes in the last row. In edit mode, a light grey minus badge is centred on each icon's top left corner, with Edit and Done capsules level with the island. App Library search shows a field with Cancel, an alphabetical list with letter headers, and an index on the right edge.

**Home Screen grid.** The recording was not used to measure it. SKUI's `IosTokens.kt` uses 64 pt icons, 92.3 pt apart across and 100.3 pt down, and credits Apple's iOS 27 pictures. Scaled, that is 61, 88 and 96 dp. Working backwards from [Apple's widget sizes](https://developer.apple.com/design/human-interface-guidelines/widgets.md) gives 60, 88 and 96 dp, so keep the current grid.

**Dynamic Island (Apple).** On a 393 pt wide iPhone, each side of the compact island is [52.33 × 36.67 pt, and the expanded island is 371 pt wide and 84–160 pt high](https://developer.apple.com/design/human-interface-guidelines/live-activities.md). Apple lists no 402 pt size.

**Jiggle.** We have no measurement. Two third-party recreations use tilts of about [1–2°](https://gist.github.com/markmals/075273b58a94db20917235fdd5cda3cc) and [0.22–0.33 s per cycle](https://www.kirupa.com/html5/creating_the_ios_icon_jiggle_wobble_effect_in_css.htm). SKUI's icons take 0.24–0.32 s, so leave them.

## Glass adds light and contrast, not white film

| Surface | Behind it → on it (measured RGB) | Calculated fit |
|---|---|---|
| Control Center module | (66,94,108) → (127,160,180) | 1.24 × colour + 43 |
| Notification card | (44,67,150) → (70,101,194) | 1.16 × colour + 21 |
| Clock digits | (36,34,55) → (94,100,143) | About +60 to +90 per channel |

A white film pulls all colours towards each other. The iPhone pushes them slightly apart while lifting them. For Control Center, the best single white film misses the samples by up to 17 levels, while multiply-and-add misses by at most 5. SKUI 0.16 uses a stronger white film and the bright rim of about 1 px, near (176,203,219). **A colour matrix with these numbers would be closer still**, and is the next step for Control Center.

Treat this as a starting point. It rests on two Control Center samples and one card, all over fairly dark blue backgrounds and seen through another camera. Above a brightness of about 170 the Control Center formula clips to white, so keep SKUI's extra darkening over bright photos. That is our readability choice, not measured iPhone behaviour.

Apple gives few optical numbers. The clearest is for see-through "clear" glass, which needs a [35% dark layer underneath when the content is bright](https://developer.apple.com/design/human-interface-guidelines/materials.md). For the Dock and buttons, use third-party values from Kyant's open-source Android glass. Its bottom bar uses [8 dp blur with a 24/24 dp lens](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt), and its buttons use [2 dp blur with a 12/24 dp lens](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidButton.kt). Apply [colour first, then blur, then lens](https://kyant.gitbook.io/backdrop/api/backdrop-effects).

## iOS 27 changes looks and gestures, not proven timing

Everything here is published information, not something seen in your recording.

| Area | iOS 27 change | Source |
|---|---|---|
| Glass | Darker edge, brighter highlights, stronger diffusion | Third party ([MacRumors](https://macrumors.com/2026/06/10/how-liquid-glass-is-changing-in-ios-27)) |
| Glass slider | From More Clear through Default to More Tinted | Third party ([MacStories](https://www.macstories.net/stories/ios-and-ipados-27-review/2/)) |
| Clear icons | Ignore that slider | Apple ([session 8012](https://developer.apple.com/videos/play/wwdc2026/8012/?time=0)) |
| Control Center | Plus and power sit in round buttons | Third party, one early hands-on ([Smartprix](https://www.smartprix.com/bytes/ios-27-hands-on-first-impressions-after-36-hours-this-is-what-ios-26-should-have-been/)) |
| Banners | Enter from the left | Third party ([9to5Mac](https://9to5mac.com/2026/11/24/ios-27-just-broke-15-years-of-muscle-memory-on-iphone-and-ipad/)) |
| Pull-downs, with the new Siri on | Top centre opens Search or Ask; top left opens Notification Center | Third party ([PhoneArena](https://www.phonearena.com/news/ios-27-new-notification-center-gesture_id185098)) |
| Spotlight | One Search or Ask field; four suggested apps, eight on request | Third party ([MacStories](https://www.macstories.net/stories/ios-and-ipados-27-review/5/)) |
| Island timer | Slider from 1 minute to 2 hours | Third party ([iOSHacker](https://ioshacker.com/iphone/ios-27-brings-a-new-timer-interface-to-dynamic-island)) |
| Lock Screen | Optional small clock beside the date | Third party ([MacStories](https://www.macstories.net/stories/ios-and-ipados-27-review/3/)) |

Apple's "up to 30% faster" claim concerns [how quickly apps launch](https://www.macrumors.com/guide/ios-27-performance-improvements/), not the length of the animation. **Keep the iOS 26 springs for both styles.** An iOS 27 option in SKUI then needs only a darker rim, one 0-to-1 glass slider and the new gestures.

## Android lets SKUI animate itself, not other apps

These limits come from reading Android code without Samsung's changes, so One UI 9 may differ.

| iPhone behaviour | What Android does | Use instead |
|---|---|---|
| Icon becomes the app window | [Ignores a launcher's custom animation](https://github.com/LineageOS/android_frameworks_base/blob/a13cf5bff16adc794aabde96c1855f2851fcbd4f/libs/WindowManager/Shell/src/com/android/wm/shell/transition/DefaultTransitionHandler.java#L1033) for normal app launches. Full control needs a [system-only permission](https://github.com/LineageOS/android_frameworks_base/blob/a13cf5bff16adc794aabde96c1855f2851fcbd4f/core/res/AndroidManifest.xml#L9015-L9019) | Grow a card inside SKUI and start the app late in that growth. SKUI 0.16 does it at 62%, about 95 ms after the tap, to keep the delay short |
| App shrinks into its icon | Android has a [handover for this](https://github.com/MM2-0/Kvaesitso/blob/b808b023307d8e1be10d443be830821e5346fcd3/core/base/src/main/java/com/android/launcher3/GestureNavContract.kt), but a launcher developer said in 2025 that [Samsung does not support it](https://www.androidauthority.com/third-party-launchers-one-ui-3527788/) | Add it anyway, since it does nothing if unsupported. Otherwise only animate Home returning |
| App window follows the finger or blurs | Not available to a normal app. Even [a picture of its last frame](https://github.com/LineageOS/android_frameworks_base/blob/a13cf5bff16adc794aabde96c1855f2851fcbd4f/services/core/java/com/android/server/wm/ActivityTaskManagerService.java#L4549) is protected | Nothing equivalent |
| Clean pull-down from the top edge | Samsung's own bar [appears briefly](https://developer.android.com/develop/ui/views/layout/immersive) | Decide after about 8 dp of movement; stock Android reacts at [24 dp](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/core/res/res/values/dimens.xml) |
| Glass bends the wallpaper | Reading the system wallpaper [fails without access to all files](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/core/java/android/app/WallpaperManager.java#L1007-L1036) | Have the user pick the photo in SKUI |
| Volume slider over other apps | Android 17 [silently ignores volume changes](https://developer.android.com/about/versions/17/changes/bg-audio) from apps with no visible activity or suitable foreground service | Test SKUI's panel over another app; add a foreground service if the slider does nothing |

SKUI's Lock Screen is also an ordinary screen of its own. Android still checks the fingerprint, face or PIN.

**Blur works differently from 0.16 on.** SKUI used to fade a fixed blur in over sharp icons, so both showed at once halfway through, which was our earlier advice. Now a quarter-size copy **deepens its blur radius**, with a short fade only near zero, and the blur layer does not exist while nothing is open, because Android [still paints invisible layers](https://github.com/LineageOS/android_frameworks_base/blob/a13cf5bff16adc794aabde96c1855f2851fcbd4f/libs/hwui/pipeline/skia/RenderNodeDrawable.cpp#L164-L170).

**Two things to check on the phone.** Both need only the phone itself.

- **Opening an app.** SKUI 0.16 starts the app about a tenth of a second after the tap, once the icon has grown over most of the screen, so that little of Samsung's own animation can be seen. A slow-motion recording of a few apps opening shows whether that is early or late enough.
- **Closing an app.** Answered in 0.25: One UI does not lead its windows to SKUI's icons, so SKUI draws the way home itself, see `IPAD_MOTION.md`.

An app opening lasts only about 26 frames at 120 Hz, so dropped frames show. SKUI's GitHub build is already optimised and not debuggable, which matters because [debug mode costs performance](https://developer.android.com/develop/ui/compose/performance?hl=en).

## Conclusion

The iPhone feels smooth less because of bounce than because of speed: motion starts fast, ends softly, and the whole Home Screen moves as one sheet. SKUI's earlier slower, springier and staggered values worked against that, so matching the iPhone mostly meant removing effects.

The largest remaining unknowns are on your side of the glass. The two checks above decide how close app opening and closing can get. A direct iOS screen recording at 60 frames per second would halve the timing error and give true colours, and one from iOS 27 would show whether the timing changed.

## Home beside an iPhone (0.29.1)

The owner photographed an iPhone and SKUI side by side on 1 January 2027. Both screens were straightened by their edges and laid over each other. SKUI's own sizes, which are known, came out within half a point, so the iPhone's can be trusted as far. Points are of a screen 402 wide.

| | iPhone | SKUI 0.29.0 | SKUI 0.29.1 |
|---|---|---|---|
| First row of icons from the top | 80.8 | 89.6 | 80.6 |
| From row to row | 99.7 | 99.5 | 99.7 |
| Names, and the word in the Search button | 11.25 | 12.5 and 12.7 | 11.25 |
| Dock from the sides / from the bottom | 11.6 / 9.6 | 17 / 15.5 | 11.6 / 9.8 |
| Height of the Dock | 99.5 | 104 | 99.5 |
| Icons of the Dock | in line with the columns | 4 points closer together | in line |
| Search button | 73 by 28.8 | 82.6 by 29.7 | 73 by 28.8 |
| Light along the edge of the Dock, where the photo behind is equally bright | 1 | 1.7 | 1 |
| Widgets | 3.7 wider than the icons on both sides, 2 lower at the top | as wide as the icons | as on the iPhone |
| Small icons in a folder | 13, 15 apart, 10.5 from the edge | 14.7, 17.9 apart, 6.4 from the edge | 13, 15 apart, 10.5 from the edge |
| Count on an icon | 24.4 high, the whole number | 22.4 high, "99+" at most | 24.4 high, the whole number |

- Behind the Dock, folders and the Search button the photo is hardly softened as long as Liquid Glass stands in its clear half. Before, a second and much softer copy was mixed in.
- The shadow under names is almost gone, as on the iPhone. Over a very bright photo they are therefore harder to read, there as here.
- The edges of icons were already as bright as the iPhone's and have stayed.
- The island and the status bar stand 6 points higher than on the iPhone, because the hole of the camera does.
