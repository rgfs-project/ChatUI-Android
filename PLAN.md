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
| Markdown, highlighted code, tables (copy as rows), math | Our Compose Markdown renderer; code highlighting; tables scroll sideways; math rendered as text | 6 |
| Read aloud | Android `TextToSpeech` (offline voices) | 6 |
| Attach images, audio and text files | Photo picker and file picker; text files go into the prompt | 7 |
| Dictation | Android on-device `SpeechRecognizer` | 7 |
| Search across chats and files | Search in the chat list (Room full-text search, FTS4) | 2 |
| Pinned chats, projects (folders) | Pin and folders in the chat list | 2 |
| Temporary chats | "Temporary chat" toggle on a new chat: never saved, excluded from search and memory | 2 |
| Library of files and created files | Library screen: every attachment and every file a reply created | 7 |
| **Memory** (notes kept in every chat; the model suggests, the user approves) | Memory screen in Settings; suggestions appear as a chip the user taps to save | 5 |
| Tools: search earlier chats and files, time, calculator, create file | Same tools on the device, plus `kiwix_search` and `kiwix_read`; tool calls shown as chips | 5 |
| Interactive blocks in replies (cards, steps, tabs, charts, quizzes), parsed, never run as code | Native Compose renderers for the same ` ```ui ` blocks, so replies are compatible with the server | later |
| Canonical Markdown per chat, export and import as ZIP | Export and import chats as the server's Markdown/ZIP format, so chats move between phone and server | later |
| Settings: theme, accent, text size, reduce motion | Theme (system/light/dark), dynamic color or accent, follow system font size and animation settings | 2 |
| Prompt truncation to the context budget | Replaced by Ledger compaction (next section) | 3–4 |
| Connect to a llama.cpp/OpenAI-compatible server | **Optional online add-on:** use your ChatUI server's model over the LAN | later |

## Long chats: "Ledger" compaction

Phone models work with small contexts (we cap them at 4K–16K tokens for speed and memory, even though Gemma 4 E2B supports 128K), so long chats need compaction. Below is the research, then our own design built from what held up.

### Research findings (2026-12-03)

| Source | Finding | What we take from it |
|---|---|---|
| Wang et al. 2023, *Recursively Summarizing Enables Long-Term Dialogue Memory* ([2308.15022](https://arxiv.org/abs/2308.15022)) | Repeatedly folding new turns into a running summary keeps long dialogues consistent, and complements long-context and retrieval methods | Summaries work. But see the next row |
| DMC-5, 2026 ([2611.30412](https://arxiv.org/abs/2611.30412)) | **Rewriting a summary over and over causes semantic drift**, and recompressing the full history keeps getting more expensive. Their fix: an **append-only canonical log** plus a compact working view, which also gives a stable prefix that can be cached | Never rewrite summaries. Keep the raw log append-only |
| SSGM 2026 ([2603.11768](https://arxiv.org/abs/2603.11768)); Synthius-Mem 2026 ([2604.11563](https://arxiv.org/abs/2604.11563)) | Sliding windows lose information, summaries drift, and extracted facts can be hallucinated. Memory needs provenance and the ability to answer "you never told me that" | Every summary line and fact links back to the turns it came from |
| Mem0, 2025 ([2504.19413](https://arxiv.org/abs/2504.19413)) | Extracting and consolidating **salient facts** beat full-context and RAG baselines on LOCOMO: 26% better (LLM-as-judge) than OpenAI's memory, 91% lower p95 latency, over 90% fewer tokens | Keep a small, structured fact sheet instead of long prose |
| LongMemEval, 2024 ([2410.10813](https://arxiv.org/abs/2410.10813)) | Long-context models lose about 30% accuracy on long chat memory. What helps: **turn-level granularity**, **fact-augmented index keys**, and **time-aware queries**. Knowledge updates (a fact changing later) are a key failure | Index individual turns; add extracted facts to the search keys; latest fact supersedes older ones; understand "earlier", "yesterday" |
| Small-model summarization study, 2026 ([2602.00665](https://arxiv.org/abs/2602.00665)) | Small models vary widely: some are near large-model quality at history summaries, others lose continuity | Summaries are short, structured tasks; quality is measured per model; a per-model fallback exists |
| StreamingLLM, 2023 ([2309.17453](https://arxiv.org/abs/2309.17453)); *lost in the middle* | Models rely on the first tokens of the prompt; information in the middle is used least | Stable, important content first (system, facts); recent turns last |
| SumOne, 2026 ([2611.06445](https://arxiv.org/abs/2611.06445)) | A good summary is one from which the original can be reconstructed (75–78% cost cut) | Our quality test: can the model answer questions about the original turns from the summary alone? |

### Our design: Ledger compaction

The idea: **the raw chat is a permanent log, and the model's context is a view built from it**. The view is made of short summaries that are each **written once and never rewritten**, a fact sheet where newer facts replace older ones, and exact old turns recalled on demand.

**1. Canonical log (Room).** Every message, tool result and Kiwix passage is stored verbatim and append-only. Compaction never edits or deletes it. Anything shown in the chat is always the original.

**2. The working view** is rebuilt for each reply, in this order (stable first, so the engine can reuse its cache, and the most important content sits at the start and end):

| Layer | Contents | Size target |
|---|---|---|
| L0 Pinned | System prompt, user memory | fixed |
| L1 Fact sheet | Short structured lines: `[fact] user's camera is a Canon R6 (turn 12)`. Types: fact, decision, preference, open question. A newer fact on the same subject **supersedes** the old one, which stays in the log marked superseded | ≤ 10% |
| L2 Ledger | An append-only list of **episode summaries**, each covering a fixed block of old turns (about 1.5K raw tokens), with its turn range and time: `Turns 1–14 (Tue 10:02): compared Canon ED lenses…`. Written once when those turns leave the recent window, **never edited** | ≤ 25% |
| L3 Recall | 0–3 **exact** old turns, pulled back when the new message refers to them (Room full-text search on turns, with the facts added to the search keys; EmbeddingGemma vectors later; "earlier"/"yesterday" narrow the time range) | ≤ 15% |
| L4 Recent | The last N turns verbatim. Old reasoning is dropped and old tool and Kiwix results become one-line stubs | rest |
| New | The user's new message | — |

**3. When the ledger itself gets too long**, the oldest episodes merge into a **chapter**. The chapter is written **from the original raw turns, not from the episode summaries**, so there is never a summary of a summary and no drift accumulates. This is the only rewrite, and it is rare.

**4. Timing (the user never waits):**
- After each reply, if the view is above 75% of the budget, a background job turns the oldest recent turns into the next episode and extracts their facts.
- If a new message would overflow before that job has run, the fast path applies instantly with no model call: stub old tool results → drop the oldest recent turns, which already exist as pending episodes → truncate as a last resort, with a notice.

**5. Guarding against small-model errors (no model call needed):**
- Every episode and fact must cite turn numbers, and must not cite turns outside its block.
- Names, numbers and dates in a summary must appear in the cited turns; any line that fails is dropped.
- If a model repeatedly produces invalid summaries, the app falls back to extractive summaries: key sentences picked by text ranking, with no generation.

**6. Visible to the user:**
- A "Summarized up to here" divider in the chat; tapping it shows the episode summaries and facts, with links to the original turns.
- A context meter (like Claude Code's context panel), with segments for pinned, facts, ledger, recall, recent, and free space, plus a **Compact now** button.
- Settings: context size (4K–32K, limited by RAM), auto-compact on/off, number of recent turns kept.

**7. Measuring it.** Before shipping, a desktop evaluation runs the same models (GGUF via llama.cpp) on synthetic long chats with LongMemEval-style questions (recall a fact, follow a fact that changed, time questions, and "you never said that"). It compares: truncation (what the ChatUI server does), rolling summary, and Ledger. Metrics are accuracy, tokens per reply, and compaction time. Ledger has to beat both before it becomes the default.

### Why not other methods
- **Running summary that is rewritten each time:** drifts (DMC-5).
- **KV-cache eviction (StreamingLLM, H2O, context shift):** fast, but it drops text silently and depends on the engine; LiteRT-LM doesn't expose it. It may be used later only as an optimization under Ledger.
- **Token-level prompt compression (LLMLingua):** needs a second model and makes text hard to read; not worth it on a phone.
- **Knowledge-graph memory (Mem0 graph, G-Long):** about 2% better than plain facts in Mem0's tests, at a lot more complexity. Not for v1.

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

Each step ends with a commit that compiles. The detailed checklist is in [ROADMAP.md](ROADMAP.md).

1. Project skeleton, fonts, icons, theme, and the chat UI with fake replies.
2. Room storage, chat list (search, pinned, folders, temporary chats), settings screen.
3. LiteRT-LM engine: model loading, GPU/CPU, streaming, stop, thinking toggle, presets, message actions, and the fast-path context trimming.
4. Long chats: Ledger compaction and the context meter.
5. Kiwix: library, search, retrieval, source chips, article reader; on-device tools and memory.
6. Markdown, code blocks, read aloud.
7. Image and file attachments, Library, voice input.
8. llama.cpp engine (NDK build) for GGUF files, a benchmark screen, and the compaction evaluation.
9. Online add-ons: model downloads, web search, Claude, connecting to a ChatUI server.
10. GitHub Actions APK build and a README.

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
3. **llama.cpp/GGUF engine:** added in step 8, after the offline core works on LiteRT-LM.
4. **Order:** the offline core (steps 1–7) comes before any online add-on.
5. **Differences from the reference screenshot:**
   - **No ⋯ menu** in the top bar, following Material 3. Rename and delete live in the chat list.
   - **Floating pill input bar** over the content, as in the screenshot, built from a Material text field and icon buttons.
   - **One trailing button:** mic when the field is empty, Send when there's text, Stop while a reply streams. Voice is speech-to-text only in v1, with no voice-conversation mode.
