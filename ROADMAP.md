# ChatUI for Android: Roadmap

A checklist of the build order in [PLAN.md](PLAN.md). Each step ends with a commit that compiles. Items are ticked only once they are built and the app compiles. Items that also need testing on a real phone are marked 📱.

**Status:** Steps 4 to 10 done: version 1.0.0 builds and passes its tests in GitHub Actions. The on-phone checks remain.

## Planning
- [x] Plan written ([PLAN.md](PLAN.md))
- [x] Runtime chosen: LiteRT-LM first, llama.cpp second
- [x] Design rules: Material 3 Expressive as Google documents it, native libraries first
- [x] Features from the ChatUI server chosen
- [x] Long-chat compaction researched and designed (Ledger)

## Step 1: Skeleton and chat UI ✅
- [x] Gradle project (AGP 9.5, Kotlin 2.5, compileSdk 37.2, minSdk 26)
- [x] Material 3 Expressive theme: dynamic color, expressive motion scheme
- [x] Google Sans Flex and Google Sans Code bundled; Material Symbols Rounded icons
- [x] Top app bar: menu, model picker, New chat
- [x] Chat list in a modal wide navigation rail
- [x] User bubbles, full-width assistant text
- [x] Loading indicator while waiting for the first token
- [x] Floating pill input bar: attach, text, mic / Send / Stop
- [x] Jump-to-bottom button
- [x] Simulated streaming replies
- [ ] 📱 Check on a real phone: layout, keyboard, edge-to-edge, dark mode

## Step 2: Storage, chat list, settings ✅
- [x] Room database: chats, messages (append-only log), folders
- [x] Chats saved and reopened; auto-title from the first message
- [x] Rename and delete (long-press or ⋮ on a chat in the list)
- [x] Search across chats: titles and message text (Room FTS4, prefix match, snippets)
- [x] Pinned chats
- [x] Folders (projects): create, rename, delete (chats stay), move chats in and out
- [x] Temporary chats: never saved, excluded from search and memory
- [x] Settings screen: theme (system/light/dark), dynamic color, delete all chats, version
- [x] DataStore for settings
- [x] Large-screen layout: permanent expanded rail on tablets and foldables
- [x] Chat list layout: one left edge, 48dp rows, contained search bar and Settings on top, chats grouped by time (Today, Yesterday, Previous 7/30 days, months), New chat extended FAB at the bottom; Temporary chat only as a toggle (with tooltip) in a new chat's top bar
- [x] Timestamps in the chat: date and time above the first message and after gaps of 30+ minutes
- [x] Temporary chat toggle in the top bar of an empty chat
- [x] Collapsible sections in the chat list; New chat highlighted while on an empty chat
- [x] Input: attach button in its own circle beside the pill; tonal mic button
- [x] Material 3 pass (I/O 2026 guidance): contained `SearchBar`, Expressive vertical menus for chat, folder, reply and model menus (replacing bottom sheets and plain dropdowns), default list selection colors, 24dp icons in 48dp buttons, Google Sans Flex across the baseline and emphasized type scales
- [x] M3 review fixes: one New chat per layout (app bar on phones, sidebar on tablets), tonal composer with no drop shadows, M3 shape tokens and medium icon button, chat ⋮ on hover and keyboard focus, section expanded/collapsed announced, rows grow with font size (200% render), composer never covers messages (IME and multi-line)
- [x] Unit tests (Robolectric): saving, search, delete cascade, folder delete, titles, time groups
- [x] Attachments table (built in step 7, with image input)
- [ ] Moved to Later: accent color picker for phones without dynamic color (they get the default palette for now)
- [ ] 📱 Check on a real phone: list gestures, dialogs, search, settings, tablet/foldable layout

## Step 3: On-device model (LiteRT-LM)
- [x] `LlmEngine` interface; `LiteRtEngine` on LiteRT-LM 0.20.0 (`litertlm-android`)
- [x] Load a `.litertlm` model through the system file picker (copied into app storage, excluded from backups, with progress)
- [x] GPU backend with CPU fallback; "Use GPU" setting reloads the model
- [x] Streaming replies; Stop keeps what was written
- [x] Thinking toggle ("Think" chip, only for models that can reason); collapsible reasoning with "Thought for Ns", saved with the reply
- [x] Activity timeline above a reply while it works (built in step 5 with the tools)
- [x] A dot on a chat in the list while its reply is still being written; replies keep going when you switch saved chats
- [x] Per-model sampling presets (Gemma 4, Qwen3.5 thinking / non-thinking, presence penalty)
- [x] Each reply labeled with its model
- [x] Action row under each reply: Copy, Read aloud (on-device `TextToSpeech`), Share, ⋮ Regenerate on the last reply
- [x] Edit a sent message in place (tap the message → Edit; Cancel / Send), then resend from there; turns already summarized stay as they are
- [x] Fast-path context trimming (drop oldest exchanges, last-resort prompt truncation; tool-result stubs come with tools in step 5)
- [x] Loading state and clear error messages (missing file, not a LiteRT-LM model, load failure, copy failure, not enough storage)
- [x] Tests: trimming, presets and model names, view model against a fake engine (streaming, saved thinking, Stop, Regenerate, background reply)
- [ ] 📱 Check on the test phone (12 GB RAM): load E2B and E4B, GPU and CPU, speed and memory

## Step 4: Long chats (Ledger compaction) ✅
- [x] Token budget: LiteRT-LM has no tokenizer call, so estimates are calibrated from each conversation's own token count; the window is shared out as facts ≤10%, summaries ≤25%, recall ≤15%, recent turns the rest
- [x] Working view builder: facts → ledger → recall → recent → new message (facts and summaries as the system instruction, recalled turns quoted before the message, so the KV cache is still reused between replies)
- [ ] Pinned messages layer (moved to Later: there's no way to pin a message yet)
- [x] Episode summaries: written once per block of about 1,500 tokens of whole exchanges, with turn ranges and dates, never edited
- [x] Fact sheet: fact, decision, preference, open question; each with its source turn; a newer fact on the same subject supersedes the older one
- [x] Chapters: the oldest summaries merged when they outgrow their share, written from the raw turns (from the summaries when the raw turns don't fit, still checked against the raw turns)
- [x] Recall: full-text search over the summarized turns, fact subjects as extra keys, time words ("yesterday", "last week", "3 days ago")
- [x] Background compaction after a reply above 75% of the budget; before a reply, if the chat no longer fits; a new message cancels it
- [x] Checks against small-model errors: citations inside the block; names and numbers must appear in the source; extractive fallback ("Picked sentences")
- [x] "Summarized up to here" divider that opens the context sheet with the facts and summaries
- [ ] Links from a summary to its original turns
- [x] Context meter in the top bar (a ring; spins while summarizing) and a sheet with the token count and Summarize now
- [ ] Per-layer breakdown in the context sheet
- [x] Settings: context size (4K–32K, capped at the model's limit), summarize automatically, exchanges kept word for word
- [x] Database version 3 (auto-migration adds the episodes and facts tables)
- [x] Tests: grounding checks, note parsing and validation, extractive fallback, view building, recall ranking and time words, compaction against Room with a scripted model (blocks, chapters, fallback, facts), view model (Summarize now, then the next reply sees summaries and recall)
- [ ] 📱 Check on the test phone: summary quality from Gemma 4 E2B, how long compaction takes

## Step 5: Kiwix, tools and memory ✅
- [x] libkiwix integration (`org.kiwix:libkiwix` 2.7.0 from Maven Central, no NDK build); add `.zim` files with the file picker. Files stay where they are: the app keeps a read permission and opens them by file descriptor, so a 100 GB Wikipedia needs no copy
- [x] Library manager in Settings: each file with its size and article count, a switch for searching it, Open (main page) and Remove; files without a search index are shown but can't be searched
- [x] Automatic retrieval: the message's keywords searched across the enabled files, and the best-matching paragraphs of the top articles quoted before the message with numbered sources (30% of the context window at most)
- [x] `kiwix_search` and `kiwix_read` tools (LiteRT-LM's automatic tool calling; `kiwix_read` also takes a title, which small models often pass instead of the path)
- [ ] Repair of malformed tool calls (LiteRT-LM parses tool calls itself; needs its manual mode and a phone to see what Gemma gets wrong)
- [x] 📚 Source chips under answers ("[1] Aqua Appia"), saved with the reply (database version 4)
- [x] Offline article reader: a WebView served entirely from the ZIM file (pages, images, styles, links between articles); nothing else loads
- [x] Library toggle: "Search offline library" in the + menu, shown as a Library chip in the composer while on (two chips move to a row under the text); "Add an offline library" in the same menu before there is one
- [x] Other tools: search earlier chats (leaves out the current one), time, calculator (exact arithmetic with its own parser; nothing else is evaluated)
- [x] Create-file tool (built in step 7, with the Files screen)
- [x] Tool calls shown in the reply as activity rows ("Searched the library for “aqueducts”", "Read “Aqua Appia”"), saved with it (database version 5); articles it reads become source chips
- [x] "Let the model use tools" setting (Gemma and Qwen models)
- [x] Memory: a "Remember …" chip under a message that says something about the user (name, preferences, "always answer in…"; never questions), saved only when tapped; Memory screen in Settings (switch, edit, forget, add, Forget everything); memories go first in the model's context, newest first, within 5% of the window; temporary chats never use them (database version 6)
- [x] Tests: calculator, each tool (results, errors as JSON, title instead of path, chat search), the view model saving tool activity; HTML to text, source encoding, retrieval (passage choice, numbering, budget, no match) against a fake library, view model (passages reach the model, sources saved, library off searches nothing); memory suggestions, duplicates, the pinned layer, and the view model offering, saving and sending memories (and sending nothing when memory is off)
- [ ] 📱 Check on the test phone: add a Wikipedia ZIM, search speed, answer quality with sources, the reader

## Step 6: Rich replies ✅
- [x] Own Markdown parser and renderer (headings, paragraphs, bold/italic/strikethrough, inline code, links and bare URLs, nested and ordered lists, task lists, quotes, rules); never fails, safe mid-stream (an unclosed fence runs to the end, an unclosed `**` shows as written)
- [x] Code blocks as cards: header with the language and a Copy button (✓ for two seconds after copying); long lines scroll sideways
- [x] Long documents a reply writes (a `markdown` or `text` block of 12+ lines) as cards with the title and first lines; tap opens them full screen with Copy and Share
- [x] Code in Google Sans Code with highlighting (Kotlin, Java, JS/TS, Python, C/C++/C#, Rust, Go, Swift, shell, SQL, JSON, YAML/TOML, CSS, HTML/XML) in the theme's colors
- [x] Tables: columns as wide as their content (up to 280 dp), header band, alignment from the divider row, sideways scrolling
- [x] Citations "[1]" in the text open the source they name
- [x] Read aloud without the markup (no asterisks or citation numbers read out)
- [x] Tests: blocks, emphasis, code, links, citations, lists, quotes, tables, speech text, odd input; highlighting per language

## Step 7: Attachments and voice ✅
- [x] Attachments table in Room (database version 7); files kept in the app's own storage, those of temporary chats in the cache; files of deleted chats removed at the next start
- [x] Attach sheet from the + button: Camera, Photos, Files tiles on top (Camera and Photos off, with a note, for models that can't see images); below, Search offline library and Think longer switches
- [x] Attached files in the composer before sending (thumbnails and type badges, each removable) and on the message after (tap opens: images full screen, text files in the document viewer)
- [x] System photo picker (no storage permission) and the camera app (no camera permission); images shrunk to 1,024 px JPEGs
- [x] Images sent to Gemma on the device (`Content.ImageBytes`); the vision encoder loads when the model has one (from the model file's metadata), and the model loads without it if the encoder fails
- [x] Text files attached into the prompt (code, Markdown, CSV, JSON, logs…; binary files refused with a clear message); each quoted with its name, at most 40% of the window shared between them, cut with a note when longer; kept in later turns' history
- [x] Files screen (Settings → Files): files replies created and files attached, with Share, Go to chat and Delete
- [x] `create_file` tool: replies can write a text file, shown as a file card under the reply ("Created “packing-list.md”")
- [x] Voice input with Android's `SpeechRecognizer`, on the device where the phone has an offline model (Android 12+), otherwise preferring offline; words appear as they are heard; asks for the microphone the first time
- [x] Listening animation: soft gradient bands that drift across the composer and glow brighter and wider with the voice level
- [x] Tests: prompt with files (quoting, long files cut, fences inside files, images named), file helpers, text import, binary refused, image shrunk, orphaned files pruned, create-file tool; view model (a text file reaches the model and stays in history, an image refused by a text-only model, a created file saved with the reply)
- [ ] 📱 Check voice input and image understanding on the test phone

## Step 8: llama.cpp, benchmark and evaluation
- [x] llama.cpp (tag b12950) built with the NDK (arm64-v8a, CPU variants up to Armv9.2, KleidiAI); JNI bridge. Also builds on a desktop for tests (`LlamaHostTest`)
- [x] `LlamaEngine`: load any GGUF (for example Unsloth `UD-Q4_K_XL`); keeps the chat in llama.cpp's context between replies; `<think>` reasoning shown as thinking. CPU only, no tools or images (those stay with LiteRT-LM)
- [x] Benchmark screen: prefill and decode speed, time to first token, memory, for both engines; results kept to compare models
- [x] Compaction evaluation on the desktop: truncation 0/6, rolling summary 3/6, Ledger 6/6 ([docs/evaluation/compaction.md](docs/evaluation/compaction.md))
- [ ] 📱 Run the benchmark on the test phone

## Step 9: Online add-ons (optional, off by default)
- [x] One "Online features" switch, off by default; while off the app opens no connections
- [x] Model downloads from Hugging Face with `DownloadManager` (a curated list of LiteRT-LM and Unsloth GGUF files; Wi-Fi only by default)
- [x] Kiwix catalog (OPDS) and ZIM downloads; downloaded libraries are added automatically
- [x] Web search toggle in the + menu (DuckDuckGo; reads the top pages) and `web_search`/`web_read` tools; web sources open in the browser
- [x] Claude: API key encrypted with an Android Keystore key and kept out of backups; Claude Opus 5.5 in the model picker with streamed replies, summarized thinking, images and the app's tools (official Anthropic Java SDK)
- [x] Connect to a ChatUI server (or any OpenAI-compatible server) on the LAN; its models join the model picker
- [ ] 📱 Check on the phone: a real download, a web search (DuckDuckGo shows a bot check to cloud machines, so only the parser is tested), and Claude with a real key (tested against a stand-in API)

## Step 10: Release
- [x] GitHub Actions workflow: unit tests, release APKs per processor (arm64, x86_64), optional signing from secrets
- [x] README: install, getting models and ZIM files, online features, building, licences
- [x] Accessibility pass: TalkBack labels on every icon button, 48 dp touch targets, switch rows announce on/off, layouts checked at 200% font size
- [x] Release build: R8 with rules for llama.cpp JNI and the Anthropic SDK, resource shrinking, version 1.0.0
- [ ] 📱 Install the release APK on the phone and check: Claude with a real key, a model download, web search, llama.cpp speed

## Later
- [ ] Pin messages so they always stay in the model's context (Ledger layer L0, moved from step 4)
- [ ] Accent color picker for phones without dynamic color (moved from step 2)
- [ ] Interactive ` ```ui ` blocks compatible with the ChatUI server
- [ ] Export and import chats in the ChatUI server's Markdown/ZIP format
- [ ] Semantic search with EmbeddingGemma (Kiwix and chat recall)
