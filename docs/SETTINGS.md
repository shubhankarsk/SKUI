# SKUI Settings (0.29)

Laid out like Settings in iOS 27, after the owner's recordings of a real iPhone: a large title that shrinks as the page scrolls, groups with corners of 26, rows 52 high, a round glass button to go back, and Search in a glass pill at the bottom.

- **Order.** The groups are an iPhone's. What SKUI does itself stands where Apple's own page would. For the rest (Wi-Fi, Bluetooth, Mobile Networks, Battery, Display, Privacy, Apps and the pages under General) a row opens the phone's own page, because Android lets no app change those. A page this phone does not have is left out.
- **Values.** Airplane Mode, Wi-Fi, Bluetooth and Battery say how they stand. They are read when the page is opened.
- **Search** finds every setting by its name and by other words for it, opens its page, scrolls there and lets the row light up. The phone's pages open at once.
- **Going back** follows the finger from anywhere on the page, and Android's own gesture from the edge.

Everything is set in Inter, which is close to Apple's San Francisco and free (see `THIRD_PARTY_NOTICES.md`).

## Always On Display

Samsung draws that screen while the phone sleeps, and no other app can be on it. The page says whether it is on, presses Samsung's own switch if SKUI Quick Panel Buttons is on, and leads to Samsung's page for when it shows, its
clock and its wallpaper. How that page is reached differs between versions of One UI, so there are four ways, and the last always works.

## New in 0.28.1

- **Status Bar, In Other Apps: SKUI, Clear.** SKUI's clock and signs stand on the app itself. For that, Samsung's have to be hidden once: Open QuickStar on the same page, switch QuickStar on, switch off everything under Visibility of indicator icons, and hide the clock.
- **Sounds, Volume Buttons in Every App.** Off at first. See `SECURITY.md` for what it lets SKUI Panels notice.
- **Dynamic Island, Earbuds Picture.** Film, 3D Model or Your Photo, and Use a Video on the Card.

## New in 0.29

- **Jarvis.** Off at first. What he may speak about, how often, how early he warns, what he has learned, and Forget Everything. See `JARVIS.md`.
- **Hey Siri.** The page told people to record "Hey Siri" in Bixby, which Samsung refuses. It now says "Hey Jarvis" for Bixby, and keeps "Hey Siri" for SKUI's own listening.
- **Liquid Glass** has a preview of widgets.
- **Bank Apps** says how SKUI can be allowed to switch its panels on again by itself, without a computer. Without that, Home asks after a bank app to swipe up with two fingers, which is Android's own gesture for accessibility services, and to turn them on one by one. The card says which of them are on and goes when all are.
- **Siri, Use My Location.** Off at first. The weather is then that of the place where the phone is.

## Menus and Focus (0.29.2)

- **The double arrow opens a menu**, as on the iPhone, with every choice at once and a tick before the one that counts. Before, each touch went one choice further without showing what there was. This holds for all rows of SKUI with that sign (`ChoiceMenu.kt`).
- **Focus** is SKUI's own page now, see `FOCUS.md`. Samsung's page is still linked below it.
