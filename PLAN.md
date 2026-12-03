# ChatUI for Android: Plan

An offline-first AI chat app for Android. A model running on the phone answers questions, using offline Kiwix libraries as its knowledge. Internet features are optional add-ons, each off until the user turns it on.

## Goals

- Work with **no internet at all**.
- Use a chat UI in the style of the reference screenshot: a minimal top bar, user messages in bubbles, assistant replies as full-width text, and a floating input pill.
- Use the best available local inference setup (based on how Unsloth runs models locally).
- Offer internet features (model downloads, web search, Claude) as optional add-ons.

## Design principles

1. **Design the way Google intends.** Follow the **Material 3 (Expressive)** guidelines (m3.material.io) and Android's design guidance as written, without inventing a custom design language:
   - **Stock components with their default tokens** (color roles, type scale, shapes, elevation, motion). No custom-drawn widgets where a Material component exists. Theming changes only fonts and the seed color.
   - **For patterns the guidelines don't cover** (chat layouts, streaming replies), follow how **Google's own apps** do it, such as Gemini and Google Messages.
   - **The reference screenshot (iOS) sets only the content and layout:** a clean top bar, the user's messages as bubbles, assistant replies as full-width text, and a bottom input area. On Android these become a small top app bar, a modal expanded navigation rail for the chat list, and a bottom input area built from a Material text field and icon buttons.
   - **Platform behavior:** dynamic color (Material You), edge-to-edge, predictive back, IME insets, haptics, ripples, system dialogs and share sheet, per-app language, and adaptive layouts for tablets and foldables.
   - **Accessibility:** 48 dp touch targets, TalkBack labels on every control, support for font scaling, and contrast that comes from Material's color roles.
   - **Material 3 Expressive rules that apply here** (from m3.material.io, read 2026-12-03):
     - **Chat list:** the navigation drawer is *no longer recommended* in M3 Expressive. Use a **modal expanded navigation rail** (`ModalWideNavigationRail`), opened from the menu button and dismissed by tapping the scrim or swiping. On large screens it becomes a permanent expanded rail.
     - **Top app bar:** the small app bar, with leading menu button, title or model picker, and **at most 1–2 actions** (New chat). *Avoid an overflow menu in the app bar*; secondary actions (rename, delete, settings) go in the chat list or on the chat itself. The baseline medium and large app bars are no longer recommended (replaced by the medium and large flexible app bars).
     - **Wait indicators, by expected wait:** under 200 ms, show nothing. 200 ms–5 s (time to first token, a Kiwix search): the **loading indicator**, a shape-morphing Material shape (`LoadingIndicator`). Over 5 s (loading a model, downloads, indexing): a **progress indicator**, determinate when progress is known. Never turn a loading indicator into a progress indicator.
     - **Motion:** the **physics-based spring system** with the **expressive** motion scheme (`MotionScheme.expressive()`) and its spring tokens (fast/default/slow × spatial/effects). No hand-picked durations or easing curves.
     - **Icon buttons:** Send is the one **filled** icon button on the screen (Stop replaces it while streaming). Attach, mic and the Kiwix toggle are standard or tonal; the Kiwix toggle and thinking toggle are *toggle* icon buttons. Group them in a **button group** so they react to each other when pressed. Touch targets are at least 48 dp.
     - **Toolbars:** the baseline bottom app bar is deprecated. Contextual actions (for example, on a selected message: copy, share, regenerate) use a **floating toolbar**.
   - **AI-specific visuals follow Google's Gemini design principles** ([Illustrating the Gemini App](https://design.google/library/gemini-ai-visual-design)), in our own colors:
     - **Gradients show the AI working.** Each has a sharp, almost opaque leading edge that diffuses at the tail and points the eye to what matters. Uses: the "thinking" indicator, a streaming reply as it arrives, and voice input. Colors come from the user's dynamic color scheme (primary → tertiary), not Gemini's brand colors.
     - **Circles and rounded shapes.** Rounded containers and buttons from Material shapes. The thinking state uses the M3 Expressive shape-morphing loading indicator, softened with the gradient.
     - **Motion with purpose.** Every animation has a clear start and end that follows the user's action: anticipation, then release. A rippling radial gradient reacts to the voice level while listening. Gradients introduce new feature icons.
     - **Soft and transparent.** Show what the model is doing (thinking, searching the Kiwix library, reading an article) with clear wording and gentle motion, so it never looks frozen. Errors are forgiving and say how to fix them.
     - **Not copied:** the Gemini sparkle icon, its name, and its exact gradient palette.
2. **Prefer native libraries.** Order of preference: the **Android platform**, then **Jetpack/AndroidX**, then **Google (Android-specific)** libraries, and only then third-party. A third-party library is used only when nothing native exists, and that choice is noted in this plan.

## Research: how Unsloth runs models locally

Sources: https://github.com/unslothai/unsloth and https://unsloth.ai/docs, read on 2026-12-03.

- **Unsloth Studio** (Unsloth's chat app) runs **GGUF models with llama.cpp**. It adds a thinking toggle, "self-healing" tool calls (repairing malformed tool-call JSON), web search that reads the pages themselves (DuckDuckGo), document and image attachments, and cloud models (Claude, OpenAI) in the same chat.
- **Unsloth's phone guide** uses **ExecuTorch**: fine-tune with QAT, export a `.pte` file, and run it at about 40 tokens/s on a Pixel 8 (Qwen3-0.6B). That route needs a separate conversion for each model.
- **Phone-sized models:** Gemma 4 **E2B** and **E4B** are "designed for phones". The **QAT** versions keep near-original quality at 4-bit, and Unsloth publishes them as Dynamic `UD-Q4_K_XL` GGUFs.
- **Licensing:** the Unsloth core is Apache-2.0, but the **Studio UI is AGPL-3.0**. We reimplement its ideas and copy none of its code.

**Takeaway:** Unsloth's recommended models and sampling settings carry over. The runtime decision is in the next section.

### Recommended models

| Model | Quant | Size | RAM needed | Role |
|---|---|---|---|---|
| `litert-community/gemma-4-E2B-it-litert-lm` | `.litertlm` | 2.58 GB | 676 MB CPU on GPU | **Default (LiteRT-LM).** Text, image and audio |
| `unsloth/gemma-4-E2B-it` (QAT) | `UD-Q4_K_XL` | 2.6 GB | ~3 GB | Default for llama.cpp. Text, image and audio; 128K context |
| `unsloth/gemma-4-E4B-it` (QAT) | `UD-Q4_K_XL` | 4.2 GB | ~5 GB | Higher quality, for phones with 8 GB+ RAM |
| Qwen3.5 0.8B / 2B | 4-bit | — | ~3.5 GB | Lite option for older phones |

### Sampling presets (from the Unsloth docs)

- **Gemma 4:** temperature 1.0, top_p 0.95, top_k 64.
- **Qwen3.5, thinking mode:** temperature 1.0, top_p 0.95, top_k 20, min_p 0, presence_penalty 1.5.
- **Qwen3.5, non-thinking mode:** temperature 0.7, presence_penalty 1.5. Thinking is off by default on the small sizes.
- **Thinking switch:** the chat template's `enable_thinking` flag, for both families.

## Research: choosing the on-device runtime

Researched on 2026-12-03 from each project's README and docs.

| Runtime | Model format | Acceleration on Android | Android API | Notes |
|---|---|---|---|---|
| **LiteRT-LM** (Google; TensorFlow Lite is now called LiteRT) | `.litertlm` | CPU, **GPU**, NPU | **Kotlin, stable**, on Google Maven (`com.google.ai.edge.litertlm:litertlm-android`) | Powers Chrome, Chromebook Plus and Pixel Watch. Vision, audio, tool use, multi-token prediction. Apache-2.0 |
| **llama.cpp** | GGUF (any) | CPU (Arm kernels up to SME2); OpenCL/Vulkan GPU builds | Kotlin binding in `examples/llama.android`; we build it with the NDK | Runs any GGUF, including Unsloth Dynamic quants. Used by Unsloth Studio. MIT |
| ExecuTorch (Meta/PyTorch) | `.pte` | CPU, Vulkan, NPU backends | Android AAR on Maven Central | Unsloth's phone guide uses it. Each model needs export (often after QAT) |
| MNN (Alibaba) | MNN | CPU, OpenCL GPU | Own chat app; we build it with the NDK | Strong on Qwen models |
| MLC LLM | compiled | OpenCL (Adreno) | Own app and SDK | Each model must be compiled |

**Published Gemma 4 E2B numbers from LiteRT-LM (Samsung S26 Ultra):**

| Backend | Prefill (tok/s) | Decode (tok/s) | Time to first token | Peak CPU memory |
|---|---|---|---|---|
| CPU | 557 | 47 | 1.8 s | 1733 MB |
| GPU | 3808 | 52 | **0.3 s** | **676 MB** |

The same table lists Gemma 4 E4B at 22 tok/s decode on GPU (18 on CPU). llama.cpp publishes no comparable Android numbers, so we will measure it ourselves.

**Ready-made LiteRT-LM models** (`litert-community` on Hugging Face) include Gemma 4 E2B/E4B/12B, Qwen3.5 0.8B/2B/4B, Qwen3 0.6B–4B, Phi-4-mini, and LFM2.5 1.2B. The same place also has **whisper-tiny** and **Parakeet** (speech-to-text), **Kokoro** (text-to-speech), and **EmbeddingGemma 2** (embeddings, useful for semantic search over Kiwix).

### Decision: LiteRT-LM first, llama.cpp second

- **Primary engine: LiteRT-LM.** On the GPU, prefill is about 7x faster than on the CPU (the part that matters most when we feed it Kiwix passages), the first token arrives in 0.3 s, and it uses less CPU memory. It ships as a stable Kotlin library from Google, so there's no NDK build. It also handles images, audio and tool use for Gemma 4 out of the box.
- **Secondary engine: llama.cpp**, for "bring any GGUF" (including Unsloth's Dynamic quants and models with no `.litertlm` version). It is built with the NDK in a later step.
- **Both sit behind one `LlmEngine` interface**, so the chat code doesn't care which engine runs. A built-in benchmark screen will compare them on the user's own phone.
- **Trade-off:** LiteRT-LM only runs converted `.litertlm` models, so the model list is smaller than GGUF's. Unsloth's GGUFs need llama.cpp.

## Tech stack

Source column: **P** = Android platform, **J** = Jetpack/AndroidX, **G** = Google library for Android, **3P** = third party.

| Area | Choice | Source |
|---|---|---|
| Language and UI | Kotlin, Jetpack Compose, Material 3 with the Expressive APIs (`MaterialExpressiveTheme`, `MotionScheme`, `LoadingIndicator`, `ModalWideNavigationRail`, button groups, floating toolbars), dynamic color | J |
| Architecture | Single activity, ViewModel + StateFlow, Navigation Compose | J |
| Local inference (primary) | LiteRT-LM (GPU/NPU, Kotlin API) | G |
| Local inference (secondary) | llama.cpp via the NDK, for GGUF files | 3P (no native equivalent for GGUF) |
| Offline knowledge | libkiwix (ZIM files, full-text search) | 3P (the only ZIM reader) |
| Storage | Room (chats), DataStore (settings) | J |
| Secrets (API key) | Android Keystore, which encrypts the key | P |
| File access | Storage Access Framework (`OpenDocument`) for models and ZIM files | P |
| Images | Photo picker (`PickVisualMedia`); `ImageDecoder` for loading and resizing | P/J |
| Voice input | `SpeechRecognizer.createOnDeviceSpeechRecognizer` (offline, Android 12+); Gemma 4 audio as an option | P |
| Text-to-speech (optional) | `TextToSpeech` | P |
| Markdown | Our own small renderer to Compose `AnnotatedString` (headings, lists, bold/italic, links, code blocks, tables) | own code |
| Code blocks | Google Sans Code; copy button via `ClipboardManager` | P |
| Downloads (online add-on) | `DownloadManager` for model and ZIM files (resumes, shows a notification) | P |
| HTTP (online add-on) | `HttpURLConnection` for web search and Claude calls | P |
| Claude (online add-on) | Anthropic Java SDK | 3P (official SDK) |
| Background work | WorkManager (downloads, indexing) | J |
| Fonts | Google Sans Flex, Google Sans, Google Sans Code, bundled; mapped onto the Material 3 type scale | G (OFL) |
| Icons | Material Symbols (Rounded) as vector drawables | G (Apache-2.0) |
| Minimum Android version | API 26 (Android 8.0); arm64-v8a. On-device speech requires Android 12+ | — |

**Removed in favor of native options:** Coil (now `ImageDecoder`), OkHttp (now `HttpURLConnection` and `DownloadManager`), a markdown library (now our own renderer), Jetpack Security Crypto (deprecated; now Android Keystore), whisper.cpp (now Android's on-device `SpeechRecognizer`).

## Features

### Offline core
1. **Chat screen** in the layout of the reference screenshot, built from Material 3 components:
   - **Top bar:** menu (opens the chat list), model picker as the title, and New chat. No overflow menu.
   - **Messages:** the user's in rounded bubbles on the right; the assistant's as full-width text with no bubble.
   - **Input pill:** a floating bar with **+** (attachments), a text field, a mic button, and a send button that becomes a stop button while a reply is streaming.
   - **↓ button:** appears when scrolled up, to jump to the latest message.
2. **On-device model:** load a `.litertlm` (LiteRT-LM) or GGUF (llama.cpp) file; choose CPU or GPU; stream replies; stop; a thinking toggle with collapsible reasoning; sampling presets for each model; a context-size cap and a warning when RAM is low.
3. **Kiwix knowledge:**
   - **Library:** add `.zim` files through the system file picker.
   - **Retrieval:** before the model answers, the app searches the ZIM files and passes it the best passages.
   - **Tools:** the model can also call `kiwix_search` and `kiwix_read` itself. Malformed tool calls are repaired, as in Studio.
   - **Sources:** 📚 chips on answers open a built-in offline article reader.
   - **Toggle:** lookups can be turned off from the input bar.
4. **Conversations:** saved on the device, listed in the navigation rail, auto-titled from the first message; delete and rename.
5. **Markdown and code blocks**, with a copy button.
6. **Image attachments:** understood on the device by Gemma 4.
7. **Voice input:** Android's on-device `SpeechRecognizer` (offline, Android 12+), with Gemma 4 audio input as an option.
8. **Settings:** model manager, ZIM library, theme (system/light/dark), and default sampling settings.

### Online add-ons (optional, off by default)
- **Model downloads:** a curated list of Unsloth GGUFs from Hugging Face, with resumable downloads.
- **Web search:** an input-bar toggle; DuckDuckGo, reading the pages themselves.
- **Claude:** an API key unlocks a "Claude" choice in the model picker (`claude-opus-5-5`, streamed replies). Claude uses the same Kiwix and web tools.
- **ZIM downloads:** browse the Kiwix catalog in the app.

## Features carried over from the ChatUI server

Source: [rgfs-project/ChatUI](https://github.com/rgfs-project/ChatUI), a self-hosted web chat for llama.cpp. Only features that work **fully offline** and make sense **on a phone** are carried over. Desktop-only features are left out: keyboard shortcuts, Ctrl/⌘+K, drag and drop, multi-user accounts, admin, Docker, and server operations.

| ChatUI server feature | On the phone | Step |
|---|---|---|
| Reasoning shown separately ("Thought for 12s"), Think toggle | Collapsible thinking section with duration; Think toggle in the input bar | 3 |
| Stop, regenerate, edit and resend, delete a turn | Long-press a message for a floating toolbar: Copy, Edit, Regenerate, Delete, Share | 3 |
| Per-message model choice | Model picker in the top bar; each reply labeled with its model | 3 |
| Markdown, highlighted code, tables (copy as rows), math | Our Compose Markdown renderer; code highlighting; tables scroll sideways; math rendered as text | 5 |
| Read aloud | Android `TextToSpeech` (offline voices) | 5 |
| Attach images, audio and text files | Photo picker and file picker; text files go into the prompt | 6 |
| Dictation | Android on-device `SpeechRecognizer` | 6 |
| Search across chats and files | Search in the chat list (Room full-text search, FTS4) | 2 |
| Pinned chats, projects (folders) | Pin and folders in the chat list | 2 |
| Temporary chats | "Temporary chat" toggle on a new chat: never saved, excluded from search and memory | 2 |
| Library of files and created files | Library screen: every attachment and every file a reply created | 6 |
| **Memory** (notes kept in every chat; the model suggests, the user approves) | Memory screen in Settings; suggestions appear as a chip the user taps to save | 4 |
| Tools: search earlier chats and files, time, calculator, create file | Same tools on the device, plus `kiwix_search` and `kiwix_read`; tool calls shown as chips | 4 |
| Interactive blocks in replies (cards, steps, tabs, charts, quizzes), parsed, never run as code | Native Compose renderers for the same ` ```ui ` blocks, so replies are compatible with the server | later |
| Canonical Markdown per chat, export and import as ZIP | Export and import chats as the server's Markdown/ZIP format, so chats move between phone and server | later |
| Settings: theme, accent, text size, reduce motion | Theme (system/light/dark), dynamic color or accent, follow system font size and animation settings | 2 |
| Prompt truncation to the context budget | Replaced by compaction (next section) | 3 |
| Connect to a llama.cpp/OpenAI-compatible server | **Optional online add-on:** use your ChatUI server's model over the LAN | later |

## Long chats: context compaction

Research summary (2026-12-03). Phone models have small working contexts (we cap at 4K–16K tokens for speed and memory, even though Gemma 4 E2B supports 128K). Very long chats therefore need compaction. Techniques considered:

| Technique | How it works | Verdict |
|---|---|---|
| Truncate oldest turns | Drop the oldest messages until the prompt fits (what the ChatUI server does) | Simple but forgets the start of the chat. Kept as the last-resort fallback |
| **Drop old bulky content first** | Remove old Kiwix passages, tool results, file text and reasoning before touching conversation text, leaving a one-line stub ("[Read: Canon EF lens, Wikipedia]") | **Use.** Cheapest, and these take most of the space |
| **Rolling summary** | When the context reaches a threshold, the model summarizes the older turns into a short summary that replaces them; the most recent turns stay verbatim. Repeating this folds older summaries into newer ones | **Use.** The same approach as Claude Code's auto-compact |
| **Retrieval of old turns** | Every turn is stored and indexed (Room FTS, plus EmbeddingGemma vectors later); the most relevant old turns are pulled back in when the user refers to them | **Use**, as the "search earlier chats" tool and automatic recall |
| KV-cache shifting (llama.cpp context shift, StreamingLLM "attention sinks") | Discard old tokens directly in the model's cache without re-reading the prompt | Fast but drops text silently and depends on the engine. Not relied on |
| Prefix reuse | Keep the start of the prompt (system prompt, memory, summary) stable so the engine reuses its cache; LiteRT-LM sessions can be `clone()`d after prefill | **Use**, so compaction doesn't slow every reply |

### Design

1. **Budget:** `context size − reply reserve (~1K tokens) − system prompt and memory`. Token counts come from the engine's tokenizer.
2. **Compaction at about 80% full, in order:**
   1. Strip reasoning from all earlier replies (it is never sent back to the model).
   2. Replace old tool results and Kiwix passages with one-line stubs. The full text stays in the database and opens from the source chips.
   3. If the context is still over the threshold, summarize the oldest turns (all but the last 4–6) into a **running summary** with the on-device model. This runs in the background after a reply finishes, so the user never waits for it.
   4. If a single message is still too large, truncate it and say so.
3. **Prompt layout** (stable to unstable, for cache reuse): system prompt → memory → running summary → recalled old turns → recent turns → new message. With LiteRT-LM this maps to a `Conversation` created with `systemInstruction` (system prompt, memory, summary) and `initialMessages` (recent turns).
4. **Nothing is lost:** every message stays in the database exactly as written. Compaction only changes what the model sees. The chat screen shows a subtle "Earlier messages summarized" divider; tapping it shows the summary.
5. **Context meter** (modeled on Claude Code's context panel): the model picker sheet shows how full the context is, broken down as system and memory, summary, messages, and sources, with a "Compact now" button and the auto-compact threshold.
6. **Settings:** context size (4K/8K/16K/32K, limited by RAM), auto-compact on/off, and the number of recent turns kept verbatim.

## Project layout

```
app/src/main/
  java/com/rgfs/chatui/
    data/        Room entities and DAOs, repositories, settings
    llm/         LlmEngine interface, LiteRtEngine, LlamaEngine (JNI wrapper), chat templates, sampling presets, tool-call repair
    kiwix/       ZIM library, search, retrieval
    online/      downloads, web search, Claude client
    ui/chat/     ChatScreen, MessageBubble, AssistantMessage, InputBar, CodeBlock, SourceChips
    ui/chatlist/ Chat list (modal expanded navigation rail)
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
2. Room storage, chat list (search, pinned, folders, temporary chats), settings screen.
3. LiteRT-LM engine: model loading, GPU/CPU, streaming, stop, thinking toggle, presets, message actions, compaction and the context meter.
4. Kiwix: library, search, retrieval, source chips, article reader; on-device tools and memory.
5. Markdown and code blocks.
6. Image attachments and voice input.
7. llama.cpp engine (NDK build) for GGUF files, plus a benchmark screen.
8. Online add-ons: model downloads, web search, Claude.
9. GitHub Actions APK build and a README.

## Risks

- **Speed and memory vary by phone.** The app's design is checked by compiling; speed and memory use must be measured on a real device.
- **Native builds** (llama.cpp, libkiwix) are the part most likely to need iteration.
- **GPU support varies by phone.** LiteRT-LM falls back to the CPU when the GPU backend isn't available.
- **LiteRT-LM's published numbers come from flagship phones.** Mid-range phones will be slower.
- **APK size:** an estimated 40–60 MB. Models and ZIM files are separate downloads.
- **Small models make more mistakes than Claude.** Kiwix retrieval and source citations help offset that.

## Decisions

1. **Name and package:** `ChatUI` / `com.rgfs.chatui`.
2. **Minimum phone:** 6 GB RAM, with Gemma 4 E2B as the default model. On phones with 8 GB or more (the owner's test phone has 12 GB), the app suggests Gemma 4 E4B for better answers. 4 GB phones are not a target for v1.
3. **llama.cpp/GGUF engine:** added in step 7, after the offline core works on LiteRT-LM.
4. **Order:** the offline core (steps 1–6) comes before any online add-on.
5. **Differences from the reference screenshot:**
   - **No ⋯ menu** in the top bar, following Material 3. Rename and delete live in the chat list.
   - **Floating pill input bar** over the content, as in the screenshot, built from a Material text field and icon buttons.
   - **One trailing button:** mic when the field is empty, Send when there's text, Stop while a reply streams. Voice is speech-to-text only in v1, with no voice-conversation mode.
