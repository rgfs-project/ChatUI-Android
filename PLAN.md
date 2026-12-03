# ChatUI for Android: Plan

An offline-first AI chat app for Android. A model running on the phone answers questions, using offline Kiwix libraries as its knowledge. Internet features are optional add-ons, each off until the user turns it on.

## Goals

- Work with **no internet at all**.
- Use a chat UI in the style of the reference screenshot: a minimal top bar, user messages in bubbles, assistant replies as full-width text, and a floating input pill.
- Use the best available local inference setup (based on how Unsloth runs models locally).
- Offer internet features (model downloads, web search, Claude) as optional add-ons.

## Research: how Unsloth runs models locally

Sources: https://github.com/unslothai/unsloth and https://unsloth.ai/docs, read on 2026-12-03.

- **Unsloth Studio** (Unsloth's chat app) runs **GGUF models with llama.cpp**. It adds a thinking toggle, "self-healing" tool calls (repairing malformed tool-call JSON), web search that reads the pages themselves (DuckDuckGo), document and image attachments, and cloud models (Claude, OpenAI) in the same chat.
- **Unsloth's phone guide** uses **ExecuTorch**: fine-tune with QAT, export a `.pte` file, and run it at about 40 tokens/s on a Pixel 8 (Qwen3-0.6B). That route needs a separate conversion for each model.
- **Phone-sized models:** Gemma 4 **E2B** and **E4B** are "designed for phones". The **QAT** versions keep near-original quality at 4-bit, and Unsloth publishes them as Dynamic `UD-Q4_K_XL` GGUFs.
- **Licensing:** the Unsloth core is Apache-2.0, but the **Studio UI is AGPL-3.0**. We reimplement its ideas and copy none of its code.

**Decision:** llama.cpp + Unsloth GGUFs. It is what Studio uses for chat, it loads the files without conversion, and it runs any GGUF.

### Recommended models

| Model | Quant | Size | RAM needed | Role |
|---|---|---|---|---|
| `unsloth/gemma-4-E2B-it` (QAT) | `UD-Q4_K_XL` | 2.6 GB | ~3 GB | **Default.** Text, image and audio; 128K context |
| `unsloth/gemma-4-E4B-it` (QAT) | `UD-Q4_K_XL` | 4.2 GB | ~5 GB | Higher quality, for phones with 8 GB+ RAM |
| Qwen3.5 0.8B / 2B | 4-bit | — | ~3.5 GB | Lite option for older phones |

### Sampling presets (from the Unsloth docs)

- **Gemma 4:** temperature 1.0, top_p 0.95, top_k 64.
- **Qwen3.5, thinking mode:** temperature 1.0, top_p 0.95, top_k 20, min_p 0, presence_penalty 1.5.
- **Qwen3.5, non-thinking mode:** temperature 0.7, presence_penalty 1.5. Thinking is off by default on the small sizes.
- **Thinking switch:** the chat template's `enable_thinking` flag, for both families.

## Tech stack

| Area | Choice |
|---|---|
| Language and UI | Kotlin, Jetpack Compose, Material 3 (dynamic color) |
| Architecture | Single activity, MVVM (ViewModel + StateFlow) |
| Local inference | llama.cpp via the NDK and JNI, with multimodal support (`mtmd`) for images and audio |
| Offline knowledge | libkiwix (reads ZIM files, with full-text search) |
| Storage | Room (chats and messages), DataStore (settings), encrypted storage (API key) |
| Images | Android photo picker, Coil |
| Fonts | Google Sans Flex (UI), Google Sans (fallback), Google Sans Code (code), bundled (OFL license) |
| Icons | Material Symbols (Rounded), only the icons we use, bundled as vector drawables so they work offline (Apache-2.0) |
| Online add-ons | OkHttp (downloads, web search), Anthropic Java SDK (Claude) |
| Minimum Android version | API 26 (Android 8.0); arm64-v8a |

## Features

### Offline core
1. **Chat screen** in the style of the reference screenshot:
   - **Top bar:** menu (opens the chat drawer), new chat, and an overflow menu.
   - **Messages:** the user's in rounded bubbles on the right; the assistant's as full-width text with no bubble.
   - **Input pill:** a floating bar with **+** (attachments), a text field, a mic button, and a send button that becomes a stop button while a reply is streaming.
   - **↓ button:** appears when scrolled up, to jump to the latest message.
2. **On-device model:** load any GGUF file; stream replies; stop; a thinking toggle with collapsible reasoning; sampling presets for each model; a context-size cap and a warning when RAM is low.
3. **Kiwix knowledge:**
   - **Library:** add `.zim` files through the system file picker.
   - **Retrieval:** before the model answers, the app searches the ZIM files and passes it the best passages.
   - **Tools:** the model can also call `kiwix_search` and `kiwix_read` itself. Malformed tool calls are repaired, as in Studio.
   - **Sources:** 📚 chips on answers open a built-in offline article reader.
   - **Toggle:** lookups can be turned off from the input bar.
4. **Conversations:** saved on the device, listed in a drawer, auto-titled from the first message; delete and rename.
5. **Markdown and code blocks**, with a copy button.
6. **Image attachments:** understood on the device by Gemma 4.
7. **Voice input:** on the device, through Gemma 4's audio support if llama.cpp handles it on Android; otherwise whisper.cpp.
8. **Settings:** model manager, ZIM library, theme (system/light/dark), and default sampling settings.

### Online add-ons (optional, off by default)
- **Model downloads:** a curated list of Unsloth GGUFs from Hugging Face, with resumable downloads.
- **Web search:** an input-bar toggle; DuckDuckGo, reading the pages themselves.
- **Claude:** an API key unlocks a "Claude" choice in the model picker (`claude-opus-5-5`, streamed replies). Claude uses the same Kiwix and web tools.
- **ZIM downloads:** browse the Kiwix catalog in the app.

## Project layout

```
app/src/main/
  java/com/rgfs/chatui/
    data/        Room entities and DAOs, repositories, settings
    llm/         LlamaEngine (JNI wrapper), chat templates, sampling presets, tool-call repair
    kiwix/       ZIM library, search, retrieval
    online/      downloads, web search, Claude client
    ui/chat/     ChatScreen, MessageBubble, AssistantMessage, InputBar, CodeBlock, SourceChips
    ui/drawer/   ConversationDrawer
    ui/reader/   Offline article reader
    ui/settings/ Settings, model manager, library manager
    ui/theme/    Theme, colors, typography (Google Sans)
  cpp/           llama.cpp (git submodule), JNI bridge, CMakeLists.txt
  res/font/      Google Sans Flex, Google Sans, Google Sans Code
  res/drawable/  Material Symbols icons (vector drawables)
.github/workflows/build.yml
```

## Build order

Each step ends with a commit that compiles.

1. Project skeleton, fonts, icons, theme, and the chat UI with fake replies.
2. Room storage, conversation drawer, settings screen.
3. llama.cpp: NDK build, model loading, streaming, stop, thinking toggle, presets.
4. Kiwix: library, search, retrieval, source chips, article reader.
5. Markdown and code blocks.
6. Image attachments and voice input.
7. Online add-ons: model downloads, web search, Claude.
8. GitHub Actions APK build and a README.

## Risks

- **Speed and memory vary by phone.** The app's design is checked by compiling; speed and memory use must be measured on a real device.
- **Native builds** (llama.cpp, libkiwix) are the part most likely to need iteration.
- **Audio input** through llama.cpp on Android is unconfirmed; whisper.cpp is the fallback.
- **APK size:** an estimated 40–60 MB. Models and ZIM files are separate downloads.
- **Small models make more mistakes than Claude.** Kiwix retrieval and source citations help offset that.

## Open questions

1. Is the app name and package `ChatUI` / `com.rgfs.chatui`?
2. What is the minimum phone: 6 GB RAM (E2B default), or also 4 GB (Qwen3.5 0.8B)?
3. Should the offline core (steps 1–6) be finished before any online add-on?
