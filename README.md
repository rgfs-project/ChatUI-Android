# ChatUI for Android

A chat app that runs language models on your phone. Everything works offline: the model, your chats, and offline libraries such as Wikipedia. Online features are optional and off until you turn them on.

<p align="center">
  <img src="docs/screenshots/chat.png" width="240" alt="A chat: the question in a bubble, the reply below it with a collapsed reasoning section and copy, read-aloud and share buttons">
  <img src="docs/screenshots/library.png" width="240" alt="A reply about the first Roman aqueduct citing two Wikipedia articles from an offline library">
  <img src="docs/screenshots/chat-dark.png" width="240" alt="The same chat in dark theme">
</p>

## Features

- **Models on the phone.** LiteRT-LM (`.litertlm`, uses the GPU when it can) and llama.cpp (`.gguf`, on the CPU). Models that can reason get a **Think** button, and their reasoning folds away above the reply.
- **Long chats that remember.** Older turns are summarized into a ledger of facts and episodes, so the model still knows what you told it 50 turns ago. In a test with a small model, it answered 6 of 6 questions about early turns, against 0 of 6 when old turns are simply dropped. See [docs/evaluation/compaction.md](docs/evaluation/compaction.md).
- **Offline libraries.** Search ZIM files (Wikipedia, Stack Exchange and more) through libkiwix. Replies cite numbered sources, and the articles open in a built-in reader.
- **Rich replies.** Markdown, code with syntax colours and a copy button, tables, and documents you can open, copy or share.
- **Attachments and voice.** Pictures (for models that can see), text files, the camera, and speech input.
- **Voice mode.** Tap the waveform button to talk hands-free: it listens, answers, reads the reply aloud and listens again, using the phone's own speech recognition and voices.
- **Your chats, organized.** Search, pinned chats, folders, temporary chats that are never saved, and editing a sent message to ask again.
- **Online add-ons, off by default.** Claude with your own API key, your own OpenAI-compatible server, web search, and downloads of models and libraries.
- **Phones and tablets.** On a tablet or an unfolded foldable, the chat list stays open beside the chat.

The design follows Material 3 Expressive. The build plan is in [PLAN.md](PLAN.md) and progress is in [ROADMAP.md](ROADMAP.md).

## Screenshots

| | | |
|:-:|:-:|:-:|
| <img src="docs/screenshots/chat-list.png" width="240" alt="The chat list with search, pinned chats, folders and chats grouped by day"> | <img src="docs/screenshots/attachments.png" width="240" alt="A photo and a text file attached to a question, and a file the reply created"> | <img src="docs/screenshots/document.png" width="240" alt="A reply containing a packing-list document card"> |
| Chat list | Attachments | Documents |
| <img src="docs/screenshots/edit.png" width="240" alt="A sent message being edited, with Cancel and Send"> | <img src="docs/screenshots/long-chat.png" width="240" alt="A divider marking where older turns are kept only as summaries"> | <img src="docs/screenshots/get-models.png" width="240" alt="The Get models screen with downloadable models and a download in progress"> |
| Editing a message | A long chat, summarized | Get models |
| <img src="docs/screenshots/catalog.png" width="240" alt="The Kiwix catalog in dark theme with Wikipedia libraries to download"> | <img src="docs/screenshots/voice-mode.png" width="240" alt="Voice mode: a glowing circle that follows your voice, with Mute and End buttons"> | |
| Offline library catalog | Voice mode | |

<p align="center">
  <img src="docs/screenshots/tablet.png" width="720" alt="The tablet layout: the chat list in a sidebar beside the chat">
  <br><em>Tablet layout</em>
</p>

The screenshots are drawn by the app's own test suite (`ScreenshotTest`), with the default colours rather than ones taken from a wallpaper.

## Install

You need Android 8.0 or newer. A phone with 8 GB of RAM or more is best for 4B models; 6 GB is enough for smaller ones.

1. Get the APK, from a [release](https://github.com/rgfs-project/ChatUI-Android/releases) when there is one, or from a build:
   1. Open the [list of builds](https://github.com/rgfs-project/ChatUI-Android/actions/workflows/build.yml) and tap the newest one with a green tick.
   2. Scroll to the bottom of that page, to **Artifacts**, and download **apks** (you need to be signed in to GitHub).
   3. Unzip it. Use `app-arm64-v8a-release.apk`; the `x86_64` APK is only for emulators.
2. Open the APK on the phone and allow installs from that source when Android asks.

## Getting a model

The app needs a model before it can chat. There are two ways to get one.

- **Get models** (Settings → Online → Get models). This lists tested models and downloads one for you. Online features must be on. By default, downloads wait for Wi-Fi.
- **Add model file** (the model menu at the top of a chat). This picks a `.litertlm` or `.gguf` file you already have on the phone, and the app copies it into its own storage.

Good first choices:

| Model | Format | Size | Notes |
|---|---|---|---|
| Gemma 4 E2B | `.litertlm` | ~2.6 GB | Fast, uses the GPU, can see pictures |
| Gemma 4 E4B | `.litertlm` | ~3.7 GB | Better answers, needs about 8 GB of RAM |
| Qwen3.5 4B | `.gguf` | ~2.9 GB | Strong reasoning ("Think" chip) |

LiteRT-LM models come from the [litert-community](https://huggingface.co/litert-community) page on Hugging Face. GGUF models work if they are instruction-tuned and their template is one llama.cpp knows, which covers most. Q4_K_M or UD-Q4_K_XL is a good balance of size and quality. **Settings → Model → Benchmark** measures speed on your phone.

## Offline libraries (ZIM files)

1. Get a `.zim` file. In the app, open **Settings → Online → Get libraries** (online features must be on). Libraries downloaded there are added for you. You can also download one from [library.kiwix.org](https://library.kiwix.org) yourself.
2. Files you download elsewhere are added from **Settings → Offline library → Add library file**. The file stays where it is: Wikipedia is large, so the app reads it in place and doesn't copy it.
3. In a chat, tap **+** and turn on **Search offline library**. Replies then cite numbered sources; tap one to read the article.

Only ZIM files with a full-text index can be searched. Nearly all files from the Kiwix catalog have one.

## Online features

These are off by default. Turn on **Settings → Online → Online features**. While they are off, the app never connects to the internet.

- **Claude.** Add an API key from the Claude Console ([platform.claude.com](https://platform.claude.com)). The key is encrypted with the Android Keystore and isn't backed up. Claude then shows up in the model menu.
- **Your own server.** Enter the address of any OpenAI-compatible server (llama.cpp's `llama-server`, Ollama, LM Studio, vLLM). Its models show up in the model menu.
- **Web search.** Adds a **Search the web** switch to the + menu. It uses DuckDuckGo, and the pages it reads are cited like library articles.
- **Wi-Fi only downloads.** Downloads wait for Wi-Fi unless you turn this off.

Your chats are stored only on the phone. When you use Claude or your server, the chat is sent to that service.

## Building

You need JDK 21 and the Android SDK with platform `android-37.2`, NDK `30.0.16248370`, and CMake `4.1.2`.

```bash
./gradlew assembleDebug
```

```bash
./gradlew testDebugUnitTest
```

```bash
./gradlew assembleRelease
```

The release build writes one APK per processor to `app/build/outputs/apk/release/`.

- **llama.cpp source.** The native build clones llama.cpp at a pinned tag. To use a local checkout instead (it's faster, and works offline), set `llama.dir=/path/to/llama.cpp` in `local.properties`.
- **Signing.** Release builds use the debug key unless you give a release key. Set it in `local.properties` (`release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`) or in the environment variables `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`. In GitHub Actions, add the keystore as the base64 secret `RELEASE_KEYSTORE_BASE64`, plus the three passwords and the alias as secrets.
- **Screenshots.** The unit tests render screens with Roborazzi to `app/build/outputs/roborazzi/`.

### Testing llama.cpp on a computer

The llama.cpp bridge also builds for desktop Linux, so the engine and the compaction evaluation can run without a phone:

```bash
cmake -S app/src/main/cpp -B build/host -DCMAKE_BUILD_TYPE=Release -DLLAMA_SOURCE_DIR=/path/to/llama.cpp
```

```bash
cmake --build build/host -j
```

```bash
LLAMA_HOST_LIB=$PWD/build/host LLAMA_TEST_MODEL=/path/to/small.gguf ./gradlew testDebugUnitTest --tests '*LlamaHostTest'
```

`LLAMA_EVAL_MODEL` runs `CompactionEvalTest`, which writes `docs/evaluation/compaction.md`. Both tests are skipped when the variables aren't set.

## Licences

The app's own code is in this repository. It bundles the following:

| Component | Licence |
|---|---|
| Google Sans Flex, Google Sans Code | SIL Open Font License 1.1 |
| Material Symbols Rounded | Apache License 2.0 |
| LiteRT-LM | Apache License 2.0 |
| llama.cpp, ggml | MIT |
| libkiwix, libzim (Kiwix) | GPL-3.0 |
| Anthropic Java SDK | MIT |
| AndroidX, Jetpack Compose, Room | Apache License 2.0 |

Because libkiwix is GPL-3.0, an APK that includes it is distributed under the GPL-3.0's terms.

Models and ZIM files are not part of the app. Each has its own licence: for example, the Gemma terms of use, Apache-2.0 for Qwen, and CC BY-SA for Wikipedia.
