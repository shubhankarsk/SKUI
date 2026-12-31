# Build a working Siri island on Android

*Written before any footage of iOS 27 was at hand. `IOS_27_FROM_VIDEO.md` now has the card, the thinking sign and the field, measured.*

A normal sideloaded app can build a real version of this: the drop, live listening, spoken answers and most everyday commands. **The best base is one see-through screen (an activity), not an overlay**, because Android 17 ties sound and volume to something visible, and microphone access is only certain there. Three limits remain. WhatsApp messages end with your tap on Send, Wi-Fi and Bluetooth only open their Settings page, and we found no documented way to submit a question to ChatGPT, Gemini or ordinary Claude chat. For the look, the drop's settled size has been measured by a third party, its springs are that person's tuning, and **no source gives the answer card's width, corners or timing**. By Android's rules SKUI also qualifies as the phone's digital assistant, which would put it on the side button in Gemini's place. Nothing here was tested on your S24+, and the last section lists what only the phone can settle.

| Label | Meaning |
|---|---|
| **Apple** | Published by Apple |
| **Seen** | Described by reviewers or users |
| **Measured** | Read off an iOS 27 capture by the author of SiriGlass, an open-source copy. Not checked by us |
| **Tuned** | That author's own choices |
| **Calculated** | Our arithmetic |

This describes iOS 27 up to version 27.3 (December 2026). We could not open any real iOS 27 image or video, so the look rests on written descriptions and that one copy.

## The drop is measured, the answer card is not

iOS 27 has two entrances. [Apple's keynote](https://developer.apple.com/videos/play/wwdc2026/101/?time=378) gives the side button and "Hey Siri" to spoken questions, and a pull down on the island to typing.

| State | What it does | Basis |
|---|---|---|
| Voice or side button | A dark glass pill pours out of the island and [hides it completely](https://www.macrumors.com/2026/06/16/iphone-18-could-make-siri-a-circle/) | Seen |
| Pull on the island | A dark glass field, ["Search or ask"](https://support.apple.com/105020) | Apple |
| Listening | A slight pulse. The [waveform follows your voice](https://www.macstories.net/stories/ios-and-ipados-27-review/5/) and holds the only colour | Seen |
| Your words | Appear if [Always Show Request](https://support.apple.com/guide/iphone/change-siri-settings-iphc28624b81abc/ios) is on | Apple |
| Thinking | The drop [shrinks to a loading sign](https://www.macstories.net/stories/ios-and-ipados-27-review/5/) | Seen |
| Answer | A [dark, see-through card](https://www.macstories.net/stories/ios-and-ipados-27-review/5/) grows. App cards run [sentence, content, buttons](https://developer.apple.com/design/human-interface-guidelines/snippets.md) | Seen, Apple |
| Follow-up | [Swipe down on the answer](https://support.apple.com/guide/iphone/iphv6zwrg8jvfgr/ios) for the full conversation | Apple |
| Leaving | Swipe up. There is [no time-out, and tapping outside does nothing](https://forums.macrumors.com/threads/siri-ai-persistent-screen-annoying.2490871/) | Seen |

iOS 26's glowing screen edge is [gone](https://9to5mac.com/2026/06/08/new-siri-whats-new/). One VoiceOver user reports [a vibration on opening and closing](https://www.applevis.com/comment/220632).

**Numbers to build with.** Sizes come from SiriGlass's [geometry file](https://github.com/haplollc/SiriGlass/blob/main/Sources/SiriGlass/Drop/DropGeometry.swift), motion from its [engine file](https://github.com/haplollc/SiriGlass/blob/main/Sources/SiriGlass/Drop/DropEngine.swift). Springs are converted to Compose's `spring(dampingRatio, stiffness)`.

| Part | Value | Basis |
|---|---|---|
| Island | 126.67 × 37.33 pt | Measured |
| Settled drop | 170 × 126 pt, from 4 to 130 pt below the screen top | Measured |
| The same on the S24+ | 162 × 120 dp, from 4 to 124 dp | Calculated |
| Starting bead | 32 × 26 pt | Tuned |
| Falling | 2.3 Hz: `0.78, 209` | Tuned |
| Growing longer | 2.0 Hz: `0.62, 158`, 0.03 s late | Tuned |
| Growing wider | 1.7 Hz: `0.60, 114`, 0.09 s late | Tuned |
| Light | Starts at 0.16 s, spreads for 0.42 s | Tuned |
| Thinking | Shrinks 7% in 0.35 s | Tuned |
| Leaving | 0.5 s, light out in 0.22 s | Tuned |
| End of speech | [1.4 s of quiet](https://github.com/haplollc/SiriGlass/blob/main/Sources/SiriGlass/Drop/SpeechEnd.swift) | Tuned |
| An app's own picture in a card | [At most 400 pt high](https://developer.apple.com/design/human-interface-guidelines/snippets.md) | Apple |

If SKUI's island is not iPhone-sized, use ratios: the drop is 1.34 times the island's width and 3.4 times its height (calculated).

**Trust the size more than the springs.** With them, the drop reaches full width at about 0.35 s, overshoots to about 182 pt and settles near 0.8 s (calculated). The iOS 26 movements measured from your own recording settle in 0.2 to 0.4 s, almost without bounce. The Siri drop may really be livelier, but no source confirms it.

**The glass works fully only on your Home Screen.** In SiriGlass, the drop's upper half is near-black ink and [the lower half is clear and bends the icons behind it](https://github.com/haplollc/SiriGlass/blob/main/assets/island-dark.gif). SKUI can bend what it draws itself. Over another app, the most we found is Android's [plain blur behind a floating window](https://github.com/aosp-mirror/platform_frameworks_base/blob/1cdfff555f4a21f71ccc978290e2e212e2f8b168/core/java/android/view/Window.java#L1931-L1965), so a darker, mostly solid drop is the safer design there.

**What we found nobody publishing:** the card's width, corner radius, margins, blur and text size; whether text appears at once or word by word; where your own words sit; what the loading sign or an error looks like; whether the background dims; and what a spoken timer, alarm, call, app launch, flashlight or sum shows. Until then, Apple's expanded island is a sensible stand-in for the card: [371 pt wide on a 393 pt iPhone](https://developer.apple.com/design/human-interface-guidelines/live-activities.md), or about 362 dp on your phone.

Two choices are yours. Closing simple answers after a few seconds would fix iPhone users' main complaint but differs from iOS. Also, SiriGlass's MIT licence requires keeping its notice, and Apple says apps should [never impersonate Siri](https://developer.apple.com/design/human-interface-guidelines/siri.md), which matters if you share SKUI publicly.

## One visible screen unlocks microphone, voice and volume

Android 17 [silences sound and ignores volume changes](https://developer.android.com/about/versions/17/changes/bg-audio) from an app with no visible activity or suitable foreground service. No error appears, and the rule applies whatever Android version the app targets. SKUI's Home Screen counts as visible. An accessibility overlay above another app is a different matter.

| Where Siri opens | Microphone | Sound and volume |
|---|---|---|
| SKUI's Home Screen | Allowed | Allowed |
| See-through activity over an app | Allowed | Allowed |
| Accessibility overlay over an app | Likely, unconfirmed | Assume blocked |

The "likely" comes from Android 17's source code, read without Samsung's changes, which [passes extra capabilities to accessibility services](https://android.googlesource.com/platform/frameworks/base/+/android17-release/services/accessibility/java/com/android/server/accessibility/AccessibilityServiceConnection.java). Google's [list of exemptions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) for background microphone use does not name them. So open a see-through activity over other apps. The cost is that the app underneath pauses, so a video may stop.

**Listening.** Android's [SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer) gives live text and needs only the microphone permission. Its limits shape the design:

| Topic | What to plan for |
|---|---|
| Live words | [Off by default](https://developer.android.com/reference/android/speech/RecognizerIntent.html), and the engine may ignore the request |
| Waveform | One loudness number, and even that is [not guaranteed](https://developer.android.com/reference/android/speech/RecognitionListener). SiriGlass drives [three strands from three voice bands](https://github.com/haplollc/SiriGlass), so SKUI has to vary the strands itself and keep a calm idle wave ready |
| Offline | [Only a request](https://developer.android.com/reference/android/speech/RecognizerIntent.html). Audio may go to the engine's servers, so say so |
| Indian English | Ask the phone at run time. Google's newer ML Kit engine [does not list en-IN](https://developers.google.com/ml-kit/genai/speech-recognition/android), only Hindi (beta) and US English among the likely choices |
| Session | One per tap. The class is [not meant for constant listening](https://developer.android.com/reference/android/speech/SpeechRecognizer) |

Vosk is a fully offline fallback. Its Indian English model is only 36 MB, but its [published error rate is 49%](https://alphacephei.com/vosk/models) on recorded lectures, so treat it as a last resort.

**Speaking.** Choose Google's voice engine by name. A [Samsung developer forum reply](https://forum.developer.samsung.com/t/text-to-speech-availability-on-one-ui-6-1-and-7-0/41656) says Samsung's own voices stopped working in other apps from One UI 7. We found nothing newer. Never listen and speak at once, and always show the answer as text too. One iPhone habit is worth copying: in silent mode, Siri [stays quiet when started by button](https://support.apple.com/guide/iphone/turn-on-and-activate-siri-iph83aad8922/ios) but speaks when started by voice.

**Permissions.** Ask for each one when a command first needs it. Sideloaded apps are [blocked from accessibility and notification access](https://www.androidauthority.com/android-15-enhanced-confirmation-mode-3436697) until you open Settings > Apps > SKUI > three-dot menu > [Allow restricted settings](https://support.google.com/android/answer/12623953?hl=en).

## Most commands finish; WhatsApp and Wi-Fi do not

| Request | Result | Condition |
|---|---|---|
| Open an app | Opens | None |
| Call someone | [Dials at once](https://developer.android.com/guide/components/intents-common) | Phone and Contacts permissions |
| Timer, alarm | [Passed to the Clock app](https://developer.android.com/reference/android/provider/AlarmClock) | It is only asked to stay hidden and never confirms |
| Calendar event | [Saved directly](https://developer.android.com/identity/providers/calendar-provider) | Calendar permission |
| Flashlight | [On, off, strength](https://developer.android.com/reference/android/hardware/camera2/CameraManager?hl=th) | Goes out if SKUI exits or the camera opens |
| Pause, next song | [Controls the playing app](https://developer.android.com/reference/android/media/session/MediaSessionManager) | Notification access |
| Play a song or artist | [Search passed to a music app](https://developer.android.com/guide/components/intents-common) | None |
| Volume | [Changes](https://developer.android.com/about/versions/17/changes/bg-audio) | SKUI must be visible |
| Brightness | [Changes for the whole phone](https://docs.expo.dev/versions/latest/sdk/brightness/) | "Modify system settings" access |
| Do Not Disturb | [Only SKUI's own rule](https://developer.android.com/about/versions/15/behavior-changes-15) | Cannot end one started elsewhere |
| Directions | [Google Maps starts navigating](https://developer.android.com/guide/components/google-maps-intents?hl=en) | None |
| Read notifications | Aloud, but [one-time codes are hidden](https://www.androidauthority.com/android-15-sensitive-notifications-3416414) | Notification access |
| Time, sums, units, battery | Answered on the phone | None |
| **WhatsApp message** | **Text waits [in the message box](https://faq.whatsapp.com/5913398998672934/?locale=en_US)** | **You tap Send** |
| **SMS** | **[Draft opens](https://developer.android.com/guide/components/intents-common)** | **You tap Send** |
| **Wi-Fi, Bluetooth, flight mode, location** | **[Settings page opens](https://developer.android.com/guide/components/intents-common)** | **You flip the switch** |

**The WhatsApp tap is unavoidable** through any documented route. An accessibility service could press Send for you, but it would break when WhatsApp changes and could send the wrong thing, so we advise against it. The SMS tap is softer: Android has a separate permission for sending texts directly, which we did not research for a sideloaded app on One UI 9. A final tap is no failure, though. iPhone Siri also [shows a draft first](https://developer.apple.com/videos/play/wwdc2026/101/?time=378), and sending without asking is [a setting](https://support.apple.com/guide/iphone/change-siri-settings-iphc28624b81abc/ios).

This shapes what SKUI should say. Ask before dialling, and leave emergency numbers to the dialler. Say "I've written it, tap Send", not "sent". Say "I asked your Clock app", not "timer set", or run SKUI's own timer in the island. For reminders, we found no public way into Samsung Reminder or Google Tasks, so use a calendar event with an alert.

**Understanding commands needs no AI.** The open-source assistant [Dicio](https://github.com/Stypox/dicio-android) covers calls, timers, media, navigation and flashlight with sentence patterns on the device. It is GPL-licensed, so learn from it rather than copying code. On-phone models are a later extra: Google's built-in one [does not list the S24 family](https://developers.google.com/ml-kit/genai), and a small phone-actions model is [289 MB](https://huggingface.co/litert-community/functiongemma-270m-ft-mobile-actions) yet knows [only seven actions](https://ai.google.dev/gemma/docs/mobile-actions). Android's route for running functions inside other apps, AppFunctions, is [reserved for authorised system assistants](https://developer.android.com/ai/appfunctions).

Weather and general facts need the internet. We did not compare services for them.

## Questions for ChatGPT, Gemini or Claude travel by clipboard

| App | What is known |
|---|---|
| ChatGPT | A web link ending in `?q=` [fills the box](https://community.openai.com/t/query-parameters-in-chatgpt/1027747), unofficially. Reports differ on whether it sends, and nobody says what the Android app does. Opened as the phone's assistant, it [starts in voice mode only](https://community.openai.com/t/text-replies-in-android-default-assistant/1429036) |
| Gemini | One tester found in November 2026 that [links carry no question](https://discuss.ai.google.dev/t/opening-gemini-from-a-link-or-button-with-a-prompt-what-works-today/204335). Sharing plain text to the app is unconfirmed |
| Claude | An [official link](https://support.claude.com/en/articles/14898120-open-the-claude-mobile-app-with-a-link) fills in a question, but only in the Code section. No equivalent is documented for normal chat |

The safest pattern is a button per installed app under any question SKUI cannot answer. On tap, copy the question, then share it as text if that app accepts text. Otherwise open the app and show "Question copied, paste it". SKUI can ask Android which apps accept text, which beats guessing because this changes between versions.

Showing a strong model's answer inside SKUI's own card needs internet access and your own API key. That is the only route that looks like iOS from start to finish, and it brings cost and privacy choices.

## Android's rules let SKUI take the side button

Holding the side button [opens Gemini by default](https://www.samsung.com/in/support/mobile-devices/how-to-customise-the-side-button-with-new-features-on-your-galaxy-phone-and-tablet/), and Samsung lets you pick another digital assistant. Downloaded apps qualify: [ChatGPT has worked this way](https://sammobile.com/news/summon-chatgpt-side-button-galaxy-phones) since 2025. Android's rules ask for [either a screen that answers the "assist" action or a full voice interaction service](https://source.android.com/docs/core/permissions/android-roles?hl=en), and name no system-app condition.

**Start with the simple assist screen.** It can be the same see-through activity used over other apps, so one screen serves all three entrances. We could not confirm that One UI 9 lists an app offering only this screen. If it does not, the full service is the next step. That service has a [documented microphone exemption](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), but it takes more work and Android [keeps it running all the time](https://developer.android.com/reference/android/service/voice/VoiceInteractionService).

Samsung gives this path for the S26, so yours may differ slightly: [Settings > Advanced features > Side button > Long press > settings icon > Default digital assistant app](https://www.samsung.com/in/support/mobile-devices/how-to-use-perplexity-on-the-samsung-galaxy-s26-series/). Choosing SKUI takes Gemini off the button, so leave it as your choice.

**Skip "Hey Siri".** (Since version 0.21 SKUI has it as a choice, see `HEY_SIRI.md`.) The system's low-power wake word needs [a permission normal apps cannot get](https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/35f28d1bb2cd7b11e0a9e3c5d71dbef54f05cdc3). A home-made one would keep the microphone and its indicator on constantly and drain the battery.

## Eleven checks only the phone can settle

No published source answers these for One UI 9 on an S24+. A diagnostics page inside SKUI can run most of them without a computer.

| Check on the phone | What it decides |
|---|---|
| Which speech engines are installed, and which is the default | Whose recognition is used |
| Whether en-IN, hi-IN and en-US are offered offline | Whether a language download is needed |
| Five commands in flight mode | Whether offline really works |
| Whether loudness and live words arrive | Real or idle waveform |
| Whether the engine beeps at the start | Whether SKUI needs its own sound |
| Listening from the overlay above another app | Whether the see-through activity can be skipped |
| Speaking and changing volume from that overlay | How strict Android 17 is here |
| Blur behind the drop above another app | Glass or solid black there |
| A timer with the "skip screens" option | Whether Samsung Clock stays hidden |
| Which of the three AI apps accept shared text | Share or copy-and-paste |
| Whether SKUI appears in the assistant list, before and after allowing restricted settings | Whether the simple assist screen is enough |

## Conclusion

The hard part is not the one it seems. Commands and listening rest on documented Android features, while the visual match rests on one stranger's measurement and a handful of descriptions. **A direct screen recording of the new Siri on an iPhone with a Dynamic Island would improve the result most.** Measured frame by frame like your earlier video, it would settle the springs, the card and the loading sign at once.

Until then, spend effort on what users notice in either system: react at once, show the words as they are heard, and never claim something was done when it was only handed over.

## Understanding more (0.26)

`SiriSense.kt` lies around the older rules in `SiriMind.kt`. It needs no network and no model.

| What | Examples |
|---|---|
| Follow-up questions, for two minutes | "And tomorrow?", "Make it 10", "Text her that I'm late", "How old is he?", "Plus 18 percent", "Turn it off", "Again" |
| Several requests in one sentence, up to five | "Turn on Wi-Fi and Bluetooth and open Spotify". What stays on the screen is done first, and at most one that leads into an app comes last |
| Looser words | "It's too dark in here", "Let Asha know I'm on my way", "Don't let me forget to pay the rent", "Do I need an umbrella?", "Kitna baja hai", "Gaana bajao" |
| Slips in typed words | "Set an alram", "wether tomorow" |
| A need instead of an app's name | "Book me a cab", "I'm hungry". It opens the app that is on the phone, and orders nothing |
| Small sums | "Split 2400 between 5 people", "15% tip on 860", "How long until 5 pm" |

**Switches.** With SKUI Quick Panel Buttons on, Siri presses Wi-Fi, Bluetooth, mobile data, flight mode, hotspot, power saving and location itself, as Control Center does, once it has left the screen. Before, it only opened the page. Without that service it still does.

**What it does not guess.** After "text", "tell", "remind me" and the like, an "and" belongs to the words, and only "and then" starts something new. An alarm that is changed gets a new one, and Siri says that the old one is still on, because no app may remove an alarm.

125 sentences are checked by a test, 60 of them follow-ups. What a speech recognizer makes of them on the phone is another matter.

