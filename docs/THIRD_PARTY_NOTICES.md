# Third-party notices

## SiriGlass

The drop that Siri appears in (`SiriDrop.kt`) follows SiriGlass, https://github.com/haplollc/SiriGlass, at commit 4ba0bb0:
the size of the settled drop, until version 0.24 the rates of its three springs, and the way ink, light and the bands of the voice are
mixed. The code here was written anew for Android's shading language and Jetpack Compose, with changes to all of it.
SiriGlass is used under this licence:

MIT License

Copyright (c) 2026 Haplo LLC

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## The ear behind "Hey Siri"

`app/src/main/assets/hey_siri.bin` holds three things:

- Google's speech_embedding network (https://tfhub.dev/google/speech_embedding/1), under the Apache License 2.0, which is in
  `LICENSE-APACHE-2.0.txt`. Its numbers were taken from the version in openWakeWord
  (https://github.com/dscripka/openWakeWord, code under the same licence), rounded to half precision and put into a file of SKUI's own.
  `HeySiri.kt` runs it as a stream and was written for SKUI.
- The filters that openWakeWord puts in front of that network.
- Three small networks trained for SKUI. They learned from synthetic voices made with Piper (MIT) and its LibriTTS voice (CC BY 4.0), and
  from the speech and noises of Microsoft's Scalable Noisy Speech Dataset: the Edinburgh 56 speaker dataset (CC BY 4.0), PTDB-TUG
  (ODbL 1.0), Freesound (CC0) and DEMAND (CC BY-SA 3.0). None of those recordings are in SKUI.

They were tested with recordings from Mycroft's Precise Community Data (public domain) and Picovoice's wake word benchmark, which are not in SKUI either.

## Symbols

The symbols in `Signs.kt` are from Phosphor Icons 2.1 (https://phosphoricons.com), some of them turned, put together or drawn a little stronger. The ones for Bluetooth, earbuds and the
mobile network are SKUI's own. Phosphor Icons is under the MIT licence:

```
MIT License

Copyright (c) 2023 Phosphor Icons

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## The font of the whole app

`app/src/main/res/font/inter_*.ttf` is Inter 4, cut down to the letters SKUI uses. Copyright 2016-2023 The Inter Project Authors (https://github.com/rsms/inter), under the SIL Open
Font License 1.1, which is in `LICENSE-OFL-1.1.txt`.

## The clock's fonts

`app/src/main/assets/clock` holds the figures 0 to 9 and the colon of eight fonts, cut out of the originals and renamed "SKUI Clock".

Under the SIL Open Font License 1.1, which is in `LICENSE-OFL-1.1.txt`:

- a: Copyright 2020 The Inter Project Authors (https://github.com/rsms/inter)
- b: Copyright 2014 The Nunito Project Authors (https://github.com/googlefonts/nunito)
- c: Copyright 2014 The Source Serif 4 Project Authors (https://github.com/adobe-fonts/source-serif)
- d: Copyright 2019 The Big Shoulders Project Authors (https://github.com/xotypeco/big_shoulders)
- f: Copyright 2017 The Barlow Project Authors (https://github.com/jpt/barlow)
- g: Copyright 2022 The Instrument Serif Project Authors (https://github.com/Instrument/instrument-serif)
- h: Copyright 2018 The Fraunces Project Authors (https://github.com/undercasetype/Fraunces)

Under the Apache License 2.0, which is in `LICENSE-APACHE-2.0.txt`:

- e: Roboto Slab (https://github.com/googlefonts/robotoslab)

## The subject of a photo

`app/src/main/assets/subject.bin` holds the weights of U²-Net-p by Xuebin Qin and others (https://github.com/xuebinqin/U-2-Net), under the
Apache License 2.0, rounded to half precision and put into a file of SKUI's own. `Depth.kt` runs it and was written for SKUI.

## Data shown by Siri

- Weather: Open-Meteo.com, CC BY 4.0. Free for non-commercial use.
- Facts and pictures: Wikipedia, text under CC BY-SA. Pictures carry their own licences, which "Read More" leads to.
- Exchange rates: https://www.exchangerate-api.com

Siri, iOS and Dynamic Island are Apple's. SKUI is a personal project and has nothing to do with Apple.

## The film on the card of the earbuds

`app/src/main/res/raw/buds.mp4` and `app/src/main/res/drawable-nodpi/buds_still.webp` were made from a film that the owner of this repository had Google Gemini generate, and were changed for the card as described in `docs/EARBUDS_AND_SOUNDS.md`.

## llama.cpp

`app/src/main/cpp/llama`, cut down from https://github.com/ggml-org/llama.cpp at commit 02d8662d58ebc41bbe364f57f7ec19f0e550c790. Copyright (c) 2023-2026 The ggml authors. MIT licence, which lies beside the code. One file was changed (`src/llama-model.cpp`, which knows only the one kind of model SKUI uses).

## Qwen3.5-0.8B

Jarvis's language model, by the Qwen team at Alibaba Cloud, in the small form made by Unsloth (https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF). Apache License 2.0. It is not a part of SKUI or of its APK: the phone fetches it from there, if its owner wishes.

