# SKUI

An iOS-style Home Screen for Android, in Kotlin and Jetpack Compose. A personal project, not connected with Apple.

- `docs/IOS_GAPS.md`: what of iOS 27 is still missing, what comes next, and what Android does not allow
- `docs/IOS_MATCH.md`: 94 points of iOS 27, each compared with SKUI, and how much of it is there
- `docs/IPAD_MOTION.md`: how iPadOS 27 moves, measured on recordings, and how apps, panels and Siri follow it
- `docs/PERFORMANCE.md`: what SKUI costs other apps, and the status bar over them without delay
- `docs/JARVIS.md`: the small model that learns the owner's days, the language model one can talk with, what both may do, and the kill switch
- `docs/FOCUS.md`: Do Not Disturb, Personal, Work, Sleep and your own, what Android does for them, and what it does not allow
- `docs/SETTINGS.md`: SKUI Settings, laid out like iOS 27, and what of it belongs to the phone
- `docs/LIQUID_GLASS.md`: why Apple's glass looks quiet, measured, and how SKUI's is made since 0.27
- `docs/EARBUDS_AND_SOUNDS.md`: the card with turning earbuds, Samsung's sign for them, and SKUI's own sounds
- `docs/SECURITY.md`: what asks for the fingerprint, which holes were closed, and what no launcher can prevent
- `docs/BANNERS_AND_SAMSUNG.md`: SKUI's notification banners, and what of Samsung's it covers or shuts
- `docs/ICONS_AND_WIDGETS.md`: how any icon becomes one of iOS, SKUI's own widgets, Today View and frosted glass
- `docs/LOCK_SCREEN.md`: customizing the lock screen as in iOS 27, how its notifications come and go, what is missing, and how it was tested
- `docs/BIXBY_AS_SIRI.md`: how Bixby can listen and answer while Siri is what one sees
- `docs/UNLOCK.md`: how an iPhone unlocks, measured picture by picture, and how SKUI does the same with two windows
- `docs/HEY_SIRI.md`: how SKUI listens for its name, how well that was measured to work, and what Android and Samsung keep for themselves
- `docs/CONTROLS_ISLAND_AND_GLASS.md`: Samsung's Quick Panel and what an app may switch, how apps and the island meet, and the glass of Control Center
- `docs/IOS_SIRI_ISLAND.md`: how Siri looks and works in iOS 27, and what Android lets SKUI do
- `docs/IOS_27_FROM_VIDEO.md`: sizes, springs and gestures of iOS 27's island, Siri and search, read off five videos
- `docs/IOS_ISLAND_STATES.md`: the island's other states, from an earlier video
- `docs/IOS_MOTION_AND_SPACING.md`: springs and sizes measured from a video of an iPhone
- `docs/IOS26_SPEC.md`: earlier notes on Liquid Glass and layout
- `docs/THIRD_PARTY_NOTICES.md`: licences, and where Siri's answers come from

Siri uses the internet for weather, facts and exchange rates only, and only when asked. SKUI Settings, Siri switches it off. Jarvis's language model is fetched once, after a tap, and then works without the internet.

"Hey Siri" is off until it is switched on. The microphone's sound stays in memory for a second and a half and never leaves the phone.
