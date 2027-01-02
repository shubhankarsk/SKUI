# Bend sharp light, follow the finger

SKUI can get close to the iOS 26 look on a Galaxy S24+, but no source we found gives Apple's exact numbers for most of it. Apple describes Liquid Glass as a material that bends light instead of blurring it, and describes motion that follows the finger and can be interrupted at any moment. SKUI falls short on both for fixable reasons: its glass bends an already blurred 360-pixel picture, and Control Center opens only after a set pull distance. Three things are out of reach: reading the system wallpaper without "All files access", stopping Android's own status bar from appearing on a top-edge swipe, and bending the live content of other apps. **No videos were watched.** Apple's talks were read as transcript extracts, and nothing was tested on a phone. Motion evidence comes from Apple talks of 2018 and 2023, not from measurements of iOS 26.

**How to read the tables.** **Apple** means Apple published it. **Third party** means another developer's value, unconfirmed by Apple. **Estimate** means our calculation or starting guess, to be tuned by eye. Springs are written as Compose takes them, `spring(dampingRatio, stiffness)`: 1.0 means no bounce, and higher stiffness means faster. Code references are to the working copy of 29 December 2026.

## Glass needs a sharp picture and a thin bright edge

**Target behaviour.** Apple says earlier materials scattered light, while this one [bends and concentrates it](https://developer.apple.com/videos/play/wwdc2025/219/?time=89). Highlights follow the shape's edge and sometimes respond to tilt. Larger glass looks thicker, with a deeper shadow and stronger bending. Glass appears by gradually bending light, not by fading in. On touch, a glow starts under the fingertip and spreads.

On the Home Screen, one journalist's guide describes the [dock and search button as transparent and folders as frosted](https://www.macrumors.com/guide/ios-26-home-screen/), with lighting that shifts on all three as the phone moves. Default app icons look like layered glass but are not see-through. Draw them as solid art, since Apple also advises against [glass on glass](https://developer.apple.com/videos/play/wwdc2025/219/?time=89).

**What to fix first.** With no photo chosen, SKUI draws a plain white gradient and no lens (`Glass.kt`). With a photo, there is too little detail left to bend. The lens curve itself matches the leading open-source version, [Kyant's AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/backdrop/src/commonMain/kotlin/com/kyant/backdrop/internal/Shaders.kt), so leave it alone.

| Setting | Use | Origin |
|---|---|---|
| Source picture | At least half the screen's pixel width (now 360 px) | Estimate |
| Order of effects | Saturation, then blur, then lens | Third party ([Backdrop](https://kyant.gitbook.io/backdrop/api/backdrop-effects)) |
| Saturation | 1.5 | Third party ([Kyant](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/backdrop/src/commonMain/kotlin/com/kyant/backdrop/effects/ColorFilter.kt)) |
| Dock | Blur 4 dp; lens depth 24 dp, shift 24 dp | Third party (blur: [Haze](https://chrisbanes.github.io/haze/latest/effects/liquid-glass/); lens: [Kyant's bar](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt)) |
| Search pill, buttons | Blur 2 dp; lens 12 / 24 dp | Third party ([Kyant](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidButton.kt)) |
| Closed folders | Blur 8 dp; lens 12 / 24 dp | Estimate |
| Tint | Black 5%; remove the constant grey lift (`+0.035`) | Estimate for SKUI |
| Edge highlight | 0.5 dp line, white 50%, brightest at two opposite corners | Third party ([Kyant](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/backdrop/src/commonMain/kotlin/com/kyant/backdrop/highlight/HighlightStyle.kt)) |
| Outer shadow | 24 dp soft, 4 dp down, black 10%, cut out under the glass | Third party ([Kyant](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/backdrop/src/commonMain/kotlin/com/kyant/backdrop/shadow/Shadow.kt)) |
| Rainbow fringe | Off, except on small moving pieces | Estimate |
| Touch glow | White 8% fill plus 15% spot; `spring(0.5, 300)` | Third party ([Kyant](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/InteractiveHighlight.kt)) |
| Merge distance | 20, from an Apple code sample, not a stated standard | Apple ([session 284](https://developer.apple.com/videos/play/wwdc2025/284?time=677)) |

Keep lens depth at or below the [smallest corner radius](https://kyant.gitbook.io/backdrop/api/backdrop-effects), or corners show visible breaks. To make glass appear, animate lens shift, blur and highlight together from zero.

**What Android prevents.** For an app targeting Android 14 or later, as SKUI does, reading the system wallpaper [throws an error](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/core/java/android/app/WallpaperManager.java#L1007-L1036) unless the user grants access to all files. Android can blur what lies behind a window, but it never hands over those pixels, so they cannot be bent. **Ask for a photo during first run, then offer to set the same photo as the system wallpaper.** The lens also needs [Android 13 or later](https://kyant.gitbook.io/backdrop/api/backdrop-effects), which One UI 9 satisfies.

## Springs replace timers, and bounce must be earned

**Target behaviour.** Apple's rule is to [start with no bounce and add it only when the gesture had momentum](https://developer.apple.com/wwdc18/803). Its example is 100% damping for a tap and 80% for a swipe. An opening app stretches elastically out of its icon and can be reversed midway. Content stays attached to the exact point the finger grabbed.

| Movement | Use | Origin |
|---|---|---|
| Tap-driven moves, icon reflow | `spring(1.0, 247)` | Third party ([design notes](https://mcpservers.org/agent-skills/emilkowalski/apple-design)), converted |
| Sheets and swipe releases | `spring(0.8, 439)` | Third party (same), converted; damping agrees with Apple |
| Movement before a swipe counts | 10 points | Apple ([2018 talk](https://developer.apple.com/wwdc18/803)) |
| Landing point after a flick | Position + 0.5 s × release speed | Third party (same notes), simplified |
| Pull past an edge | `x × size × 0.55 ÷ (size + 0.55 × x)` | Third party (same notes) |
| Unlock fly-in | Keep SKUI's `spring(0.82, 210)` and 28 ms stagger | Estimate |
| Icon press | Keep SKUI's scale of 0.88 | Estimate |

To convert other Apple-style springs, stiffness is `(2π ÷ response in seconds)²`. **Do not copy the damping formula in Apple's [2023 session page](https://developer.apple.com/wwdc23/10158).** As extracted, it produces heavy wobble where the same page promises none. Use damping ratio = 1 − bounce.

**The unlock animation has no source at all.** We found no figure for its origin, delay or speed, nor for app-opening duration, corner rounding or wallpaper zoom. Keep SKUI's current guesses until they can be compared frame by frame with slow-motion footage of a real iOS 26 device.

**What Android prevents.** SKUI opens apps with Android's `makeScaleUpAnimation`, which hands the animation to the system. SKUI therefore cannot make another app's window stretch, follow the finger or reverse midway. This comes from reading the code; whether One UI offers a launcher any more control was not researched. Apply the iOS behaviour to surfaces SKUI owns: folders, search, menus, Control Center and the icon itself.

## The iPhone grid fits 384 dp almost exactly

**Target behaviour.** Apple publishes [widget sizes](https://developer.apple.com/design/human-interface-guidelines/widgets.md), and simple arithmetic on them yields icons of exactly 60 or 64 points on every size checked. That supports the grid below, though Apple does not state it. Since iOS 18, [icons can sit anywhere, gaps included](https://www.macstories.net/stories/ios-and-ipados-18-the-macstories-review/2), and small widgets occupy the left or right pair of columns. We did not check whether iOS 26 changed this.

| Item | Use on the S24+ | Origin |
|---|---|---|
| Icon | 60 dp | Estimate from Apple sizes |
| Column spacing, centre to centre | 88 dp | Estimate from Apple sizes |
| Row spacing, centre to centre | 96 dp | Estimate from Apple sizes |
| Side margin to icons | 30 dp | Estimate from Apple sizes |
| Widgets | Small 156 × 156, medium 332 × 156, large 332 × 348 dp; gap 20 dp | Estimate from Apple sizes |
| Icon corners | About 13.5 dp, continuous curve | Estimate, from memory |
| Labels | 11 to 12 sp | Estimate, from memory |
| Jiggle | Keep SKUI's ±1.8°, about 120 to 160 ms each way | Estimate |

**Page swipes.** Follow the finger exactly. On release, choose the page nearest the projected landing point, limited to one page per swipe, and pass the finger's speed into the spring. Resist at the first and last pages. These rules apply Apple's principles; the one-page limit is our estimate.

**Still unknown.** We found nothing for dock height, dock corner radius, folder-creation delay, edge-paging delay, long-press timing or App Library motion. Make each a named constant, so tuning means changing one number. Measure the dock from a screenshot.

**What Android prevents.** We found no platform barrier to this grid or to page swiping, since SKUI draws both itself.

## Control Center must track the pull from the first 8 dp

**Target behaviour.** Apple says a pressed module [grows towards the finger, in the direction of its final state, then pops open](https://developer.apple.com/wwdc18/803). The iOS 26 version uses [glass with depth and shifting light](https://www.macrumors.com/guide/ios-26-home-screen/). We found no Apple figures for start area, tile size or pull distance.

**Likely causes of missed swipes.** The Dynamic Island sits above SKUI's status bar and takes any touch that starts on it, across 116 to 168 dp of a 384 dp screen. SKUI also waits for about 44 dp of movement, while Android's code reveals its own bar at [24 dp](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/core/res/res/values/dimens.xml). A second attempt can then land on Samsung's real bar.

| Item | Use | Origin |
|---|---|---|
| Start area | Top 60 dp: right of the island for Control Center, elsewhere for notifications | Estimate |
| Decide what the gesture is | At about 8 dp of movement | Estimate; must beat Android's 24 dp |
| Pull distance, closed to open | About 356 dp | Third party ([Kyant](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/destinations/ControlCenterContent.kt)'s 1,000 px, converted) |
| Release | Open if the projected position is past halfway | Estimate |
| Opening spring | `spring(0.8, 300)` with finger speed | Estimate; Kyant uses 0.5, bouncier than Apple's 80% example |
| Closing spring | `spring(1.0, 300)` with finger speed | Third party (Kyant) |
| Background | Blur up to 4 dp, black up to 40% | Third party (Kyant) |
| Tiles | 68 dp, corners 34 dp, lens 24 / 48 dp, black 5% | Third party (Kyant) |

**Instructions for the coding tool.** Handle the top strip once, at the root of the screen, using `PointerEventPass.Initial`, so the island cannot hide it. Leave taps to the island. Drive the whole panel from one progress value. If Android cancels the touch after the 8 dp decision, finish opening. A pull should always open, never toggle. Exclude the strip from the long-press handler, and keep the right-half pull on the Home Screen as a fallback.

**What Android prevents.** We found no public way to stop the system bar from [appearing briefly](https://developer.android.com/develop/ui/views/layout/immersive) on a top-edge swipe, or to receive touches that land on it. In the Android code we read, dated March 2025, the app [keeps the touch](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/services/core/java/com/android/server/wm/DisplayPolicy.java#L2233-L2302). One UI 9 may differ, so log cancelled touches on the phone before rebuilding.

## Smoothness starts with the build, not the effects

Do these in order, checking each on the phone before starting the next.

| Step | Change | Why |
|---|---|---|
| 1 | Ship a minified release build, not `assembleDebug` | Google says debug mode [costs performance](https://developer.android.com/develop/ui/compose/performance?hl=en). A [second-hand figure](https://composables.com/skills/skydoves-testing-compose-in-release-mode) claims 60% better frame rendering. |
| 2 | Keep a permanent signing key as a GitHub secret | Done on 2 January 2027, see `SECURITY.md`. Before, every build had a new key, which forced a reinstall and wiped the layout. |
| 3 | Replace the animated 26 dp full-screen blur with one fixed blurred copy that fades in | Likely the heaviest per-frame cost |
| 4 | Load Control Center's camera, volume and network data before it opens | It now loads during the first animation frames |
| 5 | Read the jiggle angle inside `graphicsLayer` | Every icon is now rebuilt on each frame |
| 6 | Fix the glass, then rebuild the gestures | Uses the tables above |
| 7 | Request 120 Hz with `preferredRefreshRate = 120f` | It is a [request](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/core/java/android/view/WindowManager.java#L4128-L4161), not a guarantee, and helps only if frames finish within 8.3 ms |

Copy Kyant's shader and highlight code into SKUI instead of adding the library, which is [built with newer tools](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/gradle/libs.versions.toml) than SKUI's Kotlin 2.0.21. Its Apache 2.0 licence allows this if the notice is kept and changes are stated.

## Conclusion

The missing Apple numbers matter less than they seem to. SKUI's largest gaps are structural: what the glass has to bend, and whether the finger stays in control. Both can be fixed without knowing any secret Apple value.

Exact matching is a measuring job, not a research job. Slow-motion footage of an iOS 26 iPhone's unlock, app opening and Control Center pull, plus one Home Screen screenshot, would replace most of the estimates here. Until then, coding tools should treat every "Estimate" as adjustable and never describe it as Apple's.
