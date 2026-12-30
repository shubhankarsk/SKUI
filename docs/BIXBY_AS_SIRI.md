# Bixby behind Siri

Why: a Galaxy has a small chip that listens for a phrase at almost no cost. Android gives it only to apps that come with the phone. Bixby is one, and since 2023 it can be woken by a phrase of its owner's choice.

## How it works

1. The owner sets "Hey Siri" as Bixby's own phrase, in Bixby's settings under Labs. The chip then listens for that, also with the screen off.
2. Bixby opens. SKUI's accessibility service hears of that window and lays Siri over it: a still picture of the app that was there, and Siri in the island.
3. SKUI reads the words in Bixby's window about nine times a second, tells the question from the answer (`BixbyReader.kt`), and shows them as Siri's.
4. When Bixby closes, so does Siri. Pulling Siri's card down shows Bixby itself.

SKUI opens Bixby the same way from the side button and the Home Screen when "Then Bixby Answers, Seen as Siri" is on.

## Limits

- **Never tried on a phone.** Samsung describes Bixby's window nowhere. SKUI Settings, Hey Siri has "Copy What Bixby's Window Said" for when it takes the wrong words.
- Woken by voice, Bixby may be seen for a moment before Siri is over it.
- Bixby speaks with its own voice.
- If no words can be read for nine seconds, SKUI steps aside.
- SKUI cannot make the chip hear better. Bixby's own settings can: sensitivity High, and wake-up while media is playing.
