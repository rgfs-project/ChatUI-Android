ChatUI for Android: language models on your phone, working offline.

**New in 1.2:**
- Replies stream in smoothly: your message moves to the top and the reply writes itself in below it, new words fading in. Nothing jumps, jitters or blinks, while a reply is written or when it finishes, and long replies continue below the screen with a button to jump down.
- Voice input on phones without Google's speech service: the mic uses an installed voice input app (such as FUTO Voice Input), or a model that understands audio, like Gemma 3n.
- The web search toggle now really turns web search off.
- A new design: a search bar and chips in the chat list, simpler settings with one switch for online features.
- The status bar icons are dark in light mode.

**Which file:** almost every phone needs `ChatUI-…-arm64-v8a.apk`. The `x86_64` file is for emulators.

**Install:** open the APK on the phone and allow installs from that source when Android asks. You need Android 8.0 or newer. If Android won't install it over a build you already have (one signed with a different key), uninstall that one first, which removes its chats and models.

**First steps:** add a model from the model menu at the top of a chat, or turn on Settings → Online and use Get models. The [README](https://github.com/rgfs-project/ChatUI-Android/blob/claude/nifty-albattani-put90b/README.md) covers models, offline libraries and the online features.
