# Bixby behind Siri

Why: a Galaxy has a small chip that listens for a phrase at almost no cost. Android gives it only to apps that come with the phone. Bixby is one, and since 2023 it can be woken by a phrase of its owner's choice.

## How it works

1. The owner sets "Hey Jarvis" as Bixby's own phrase, in Bixby's settings under Labs. The chip then listens for that, also with the screen off. Until 0.28.1 SKUI said to use "Hey Siri" here. Samsung refuses that, as the owner's picture of 1 January 2027 shows ("That phrase can't be used to wake up Bixby") and as [Android Authority](https://www.androidauthority.com/bixby-custom-wake-word-3523642/) had written: no phrase with Google, Alexa or Siri.
2. Bixby opens. SKUI's accessibility service hears of that window and lays Siri over it: a still picture of the app that was there, and Siri in the island. Since 0.29.3 it knows Bixby at work by its own words, see below.
3. SKUI reads the words in Bixby's window about nine times a second, tells the question from the answer (`BixbyReader.kt`), and shows them as Siri's.
4. When Bixby closes, so does Siri. Pulling Siri's card down shows Bixby itself.

SKUI opens Bixby the same way from the side button and the Home Screen when "Then Bixby Answers, Seen as Siri" is on.

## Limits

- **Only partly tried on a phone.** What Bixby's window says while it listens is from the owner's copy of 2 January 2027, and the order of things from his recording of the same day. How its lists are built inside is a guess. Samsung describes its window nowhere. SKUI Settings, Hey Siri has "Copy What Bixby's Window Said" for when it takes the wrong words.
- Woken by voice, Bixby may be seen for a moment before Siri is over it.
- Bixby speaks with its own voice.
- If no words can be read for nine seconds, SKUI steps aside.
- SKUI cannot make the chip hear better. Bixby's own settings can: sensitivity High, and wake-up while media is playing.

## Why Bixby was seen instead of Siri (0.29.3)

The owner's recording of 2 January 2027 shows Bixby's own bar over Home, although "Then Bixby Answers, Seen as Siri" was chosen.

- SKUI asked whether the app under Bixby could still be seen. Under one of Bixby's settings pages it cannot, and those are to be left alone. But Android does not report a window that is wholly covered, and the Bixby of One UI 9 covers the whole screen while it listens, too. So SKUI always stepped aside, and said nothing about it.
- Now Bixby's own words tell: "Listening", "Thinking", "Searching" or "Responding". SKUI looks for them for up to 1.2 seconds. On the bench Siri stands in front 0.18 seconds after Bixby has come.
- After "Open Bixby Settings" SKUI kept away for five minutes. Now only until its owner is back in SKUI or on Home.
- Bixby's answer reaches nearly to the top of the screen, so all of it is covered. Home draws itself, and of other apps there is a picture. Where Android gives none, the whole screen is shown out of focus.
- Steps such as "Searching for information" are not taken for the answer. An answer stays while Bixby listens for more, until a new word is heard.
- Things to choose from, such as alarms, stand in Siri's card with circles to tick. A touch is passed on to Bixby.
- "Last time" in Settings now always gives the reason when Siri did not stand in front.

## Then SKUI's Siri answers (0.29)

The owner recorded it on 1 January 2027: Bixby hears its phrase, SKUI's Siri hears the question and answers it, but for 4.7 seconds only Bixby's bar was seen, and with it the message that it had been interrupted. Siri's window had been there from the first moment. Android held it back, because it opened under a window that stays above it, and 5 seconds is how long Android waits for such a thing.

`Takeover.kt` does it the other way round:

1. On Home Siri comes up at once in Home itself and needs no window.
2. Bixby is sent away with Android's Back. SKUI presses it only while it is certain that Bixby hears it: on Home because Home has lost the focus, and in other apps because SKUI Quick Panel Buttons sees Bixby's window in front. Otherwise nobody presses anything, and it stays as it was.
3. A picture of what was there before lies over Bixby's bar until it has gone.
4. Only then does Siri open the microphone, so Bixby has nothing to complain of. What is said before that is lost.

On the bench Siri is there in the first frame and listens 0.2 seconds after Bixby has closed. **How fast Bixby closes on Back, and whether it does, has not been tried on a phone.** If it stays after three presses, Siri listens all the same.
