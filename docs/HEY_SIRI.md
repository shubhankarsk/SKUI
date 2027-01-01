# "Hey Siri" in SKUI

State: 30 December 2026, version 0.21. The detector was measured on a computer. Nothing here was run on a phone yet.

## In short

1. **Apple's hardware route is closed to apps on Android.** Samsung's listening chip answers only to Samsung's own assistant. The one way to it is Bixby, which can learn a phrase of its owner's choosing, but none with Siri in it. "Hey Jarvis" goes there instead.
2. **SKUI therefore offers both.** Bixby hears the phrase at almost no cost and SKUI's Siri takes over. Or SKUI listens by itself, built the way Apple describes its own detector, but on the main processor.
3. **SKUI's own detector found 98 of 100 phrases in a quiet room** and 84 of 100 with other voices or noise close by. It woke by mistake about once in two hours of uninterrupted talk.
4. **The voices in the measurements are synthetic.** Its owner says that it wakes on his phone, but nobody has counted how often. A second phrase, trained the same way, was tested on recordings of real people and was found in 113 of 115.

## What Android allows

- The listening chip needs a [permission that only the phone's maker can give](https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/35f28d1bb2cd7b11e0a9e3c5d71dbef54f05cdc3).
- Bixby can take a [wake-up phrase of one's own](https://www.androidauthority.com/bixby-custom-wake-word-3523642/), under Labs. Not every version has it, and one owner reports that Bixby's language [has to be US English](https://r1.community.samsung.com/t5/others/create-a-custom-wake-up-phrase-for-bixby/m-p/31992570/highlight/true).
- Any app with the owner's permission may listen through the microphone. Android then shows a green dot and a notification, and lets the listening begin only while the app is on the screen. Since SKUI is the Home Screen, that is the first unlock after a restart.

## How SKUI listens

| Step | What it does | When it runs |
|---|---|---|
| Gate | Compares each hundredth of a second with how quiet the room has been | Always while listening |
| Network | Google's speech_embedding turns sound into 96 numbers for every 80 ms | Only while somebody makes a sound |
| Phrase | Two small networks trained for SKUI say how sure they are | With the network |
| Voice | Compares the last 1.5 seconds with the owner's five phrases | With the network |

Sound is held in memory for 1.5 seconds and never written down. What is kept of the owner's voice are 4,800 numbers in SKUI's private folder, left out of backups. "Forget My Voice" deletes them.

After the phrase the microphone stays open and what follows is handed to the phone's speech recognition, so that "Hey Siri, what's the weather" can be said in one go. A recognizer that does not take sound from apps opens the microphone itself instead.

## Listening for less

Since 0.23 there is a step between the first check and the network, as Apple describes for its own detector: a tiny network ("scout", about 45,000 weights) that listens for anything a little like the phrase. Only then does the large one run, over the last seconds of sound.

| What is heard | Time the large network runs, before | Now |
|---|---|---|
| Somebody reading without a pause | 100% | 31% |
| Speech in noise | 100% | 23% |
| Noise alone | 87% | 14% |

On 612 recordings of voices it had never heard, it found 87.7% instead of 87.9% in quiet and 77.9% instead of 78.0% in noise, before the owner's voice is compared. Mistakes stayed the same.

The sound is now also read half a second at a time while it is quiet, so the processor wakes up less often. And **After Pick-Up**, which is now the setting to start with, opens the microphone only for 20 seconds when the screen lights up, or while the phone charges.

## Measurements

Training: 2,359 synthetic "Hey Siri" by 776 voices, 3,600 look-alikes such as "hey city" and "a serious", and 19 hours of real speech with noise. Testing used other voices, other noises and other recordings.

| Sensitivity | Found, quiet room | Found, noise or talk close by | By mistake, per hour of talk and noise |
|---|---|---|---|
| Low | 96% | 80% | 0.2 |
| Normal | 98% | 84% | 0.5 |
| High | 99% | 88% | 1.2 |

- Found: 30 voices, each taught with five phrases, then 420 more in quiet and 630 in noise.
- By mistake: 12 hours of read text, other wake words and noise. A silent room causes none, because the network does not run.
- **It does not tell people apart reliably.** With two spoken digits as the phrase, half of the other speakers passed. Somebody else's "Hey Siri" will often work.
- Speed: one second of sound takes 0.04 seconds of one core on the test computer. The battery cost on the phone is unknown.

## On the locked phone

"Allow Siri When Locked" is off at first. With it on, Siri lights the screen and answers what anybody may hear: weather, facts, sums, music, volume, brightness, flashlight, battery. Calls, messages, notifications, the calendar, timers and apps ask for the phone to be unlocked first.

## Open

- How well it hears the owner, in his rooms and with his accent. Sensitivity is there for that.
- What it costs in battery. It cannot come near a chip made for this; see `BIXBY_AS_SIRI.md` for the way to that.
- Whether the phone's recognizer takes over the open microphone.
