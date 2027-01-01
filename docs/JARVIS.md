# Jarvis (0.29)

A small model that learns how its owner's days go and speaks up when that is of use. He is off until he is switched on in SKUI Settings, Jarvis. He is not a chat assistant and understands no language: he works with times, battery levels and answers on his card.

## What he talks about

| Topic | He speaks when | The card offers |
|---|---|---|
| Battery won't last | He thinks it more likely than usual that the battery is under 10% before the charger comes | Helpful, Not Now, Never This |
| No alarm for tomorrow | It is near bedtime, mornings like tomorrow's usually have an alarm, and none is set | Set 7:00 AM, Not Now, Never This |

His owner chose these two, at most one message a day, and early battery warnings. All three can be changed.

## When he keeps quiet

Fixed, and nothing he learns can change it: never in a call, a chat or a game, never while somebody types, in Focus, on the locked phone or with the phone on its side, never over another notification, never twice within 45 minutes, never more often than allowed, and never again about what was answered with "Never This". He watches for three days before he says anything.

Within that, a second small network judges whether now is a good moment, from how his messages were taken before.

## How he works

1. SKUI Panels notes when the phone is opened and laid down and how full the battery is then. It hears of these moments anyway. Nobody is woken for it.
2. While somebody looks at the phone, at most every 20 minutes (every 5 if something waits to be said), SKUI starts his process, hands him his memory and these numbers, takes his answer and lets the process go. That is about 19 times a day, and half a millisecond of counting each time on the computer it was measured on. Starting the process costs more than the thinking. What it costs on the phone has not been measured.
3. Once a week, while the phone charges, he goes through what he has seen and learns from it. He begins again from what he came with each time. What he learns only counts if it makes him 6% better on days he was not shown.

His memory is one file of about 35 KB in SKUI's private folder. It holds times, percentages and answers. No app, no name and no text is in it, only which of eight kinds of app was open when he spoke. It is not in backups. "Forget Everything" deletes it.

## The fence and the kill switch

There are two locks, and both stand outside of him.

- **Android's.** He thinks in an isolated process (`JarvisProcess.kt`). Android gives such a process no permission of SKUI's, no files and no internet. Before each thought he checks that, and does not think if it is not so.
- **SKUI's** (`jarvis/Fence.kt`). Every answer of his passes it, and it has no part that learns.

One breach of a rule stops him, also after a restart, until his owner's fingerprint lets him go on:

| Rule | What counts as a breach |
|---|---|
| No internet | His process turns out to have the right to it, or not to be isolated |
| No growing | He has more cells than he was made with |
| No alarm by himself | An alarm is asked for that was not approved with a touch. Each approval counts once, for one time |
| Nothing else | An answer that is none of the things he may say |

A wrong guess is not a breach. He learns from it. If Android ends his process or cannot start it, he says nothing and is not stopped.

An alarm is set by the phone's own clock app, which also rings it, with the name "Set by Jarvis". SKUI says that it is set only after Android reports it as the next alarm.

## What he cannot do, and why

- **Write or change his code.** An app on Android cannot rebuild itself, and an installed update has to be signed. Changes to him come as updates of SKUI, which his owner installs.
- **Grow with use.** In 600 trials a larger network learned nothing more from one person's days than this one. So he does not grow.
- **Read anything on the internet**, Google Scholar included. That would take away the lock above, and he has no understanding of text to read it with.
- **Change settings of the phone.** He may only propose an alarm.

## How good he is

He was trained and tested on made-up owners: people with jobs, shifts, weekends, old batteries and bad habits, all invented by a program. **Nobody's real days were used, and he has not been tried on a phone.** On 250 made-up owners he had never met, over 13 weeks, of which the first two are not counted, with the settings above:

| | Early (chosen) | Careful |
|---|---|---|
| Battery messages a week | 0.66 | 0.38 |
| Of these, the battery really ran low | 38% | 52% |
| Of the times it ran low, he had warned | 57% | 38% |
| How long before, in the middle | 6 hours | |
| His time was off by, in the middle | 64 minutes | |
| Alarm messages a week | 0.10 | |
| Of these, really forgotten | 96% | |

So in Early more than half of his battery warnings turn out not to have been needed, and he still misses four in ten of the bad days. People whose days have no pattern get less from him: he warned them before 44% of the bad stretches.

With five topics and three messages a day, a version that learns from answers rose from 58% welcome messages in the first week to 67% in the seventh. Fixed rules went from 43% to 54%.

## Files

`Jarvis.kt` is SKUI's side, `JarvisProcess.kt` the isolated process, `JarvisCard.kt` his card and `JarvisPage.kt` his page in Settings. In `jarvis/`: `Mind.kt` (what he makes of it), `Net.kt` (the network), `Habits.kt`, `Lessons.kt`, `Manners.kt`, `Fence.kt`, and `Schooling.kt` with the weights he comes with.
