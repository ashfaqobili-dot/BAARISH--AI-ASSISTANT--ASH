# 🌧️ BAARISH 2.0 — Autonomous Android & Laptop AI Companion

**Baarish AI** (with **Ash** male persona mode) is a fast, voice-first, context-aware AI companion and zero-touch automation agent for **Android (Kotlin + WebView)** and **Laptop/Desktop (Windows, macOS & Linux)**.

Built for real hands-free daily use, Baarish combines multi-provider AI reasoning, on-device Voiceprint ID, offline Vosk execution, permission-gated screen vision, shopping & PDF intelligence, Phone ↔ Laptop Wi-Fi bridging, and full app automation.

---

## 🧠 Shared Intelligence (Android & Laptop)

### 1. Multi-Model AI Brain & Fast API Setup
- **6 Supported Providers:** **Google Gemini**, **NVIDIA NIM (Free `nvapi-`)**, **Groq (Free Llama 3.3)**, **ChatGPT (OpenAI)**, **Claude (Anthropic)**, and **OpenRouter**, with live **`🧪 Test`** verification and automatic fallback.
- **3x Faster Smart Tool Filtering:** Dynamically sends only relevant tool schemas per user intent instead of all 55+ schemas.
- **Long-Term SQLite Memory (`MemoryBrain`):** Learns facts, relationships (*brother, boss, mom*), addresses, and time-of-day habits using on-device **TF-IDF cosine similarity** + offline recall.

### 2. Real-Time Screen, Shopping & PDF Intelligence
- **Real-Time Screen Awareness (Explicit Consent Only):** Captures your active screen only when explicitly permitted and requested—understanding open websites, tabs, apps, images, and documents.
- **Intelligent Shopping Assistant:** Compares prices, ratings, discounts, reviews, and specs on shopping pages (*"Should I buy this?"*, *"Which is better?"*, *"Is this worth the price?"*).
- **PDF & Document Intelligence:** Reads visible questions or opened PDF files and gives step-by-step, exam-ready explanations for math, programming, engineering, and any subject.
- **Context-Aware Follow-Ups:** Caches recent screen & window context so follow-up questions work smoothly without re-capturing every turn.
- ---

## 📱 Android App — Full Feature Breakdown (`com.baarish.assistant`)

### 🔐 Voiceprint ID, Wake Word & Call Screening
- **On-Device "My Voice Only" (`VoiceAuth.kt`):** Pure-Kotlin MFCC + FFT speaker verification (3-line local enrollment) so background wake ignores other people's voices.
- **Always-On Vosk + Online STT (`BaarishService.kt`):** Responds to *"Rain"*, *"Ash"*, *"Baby"*, *"Bro"*, or *"Hi"* with a floating anime HUD (`AnimePopupView` + `EdgeGlowView`), supports continuous subtasks (*"Anything else I can do?"*), and falls back cleanly to offline Vosk when internet is off.
- **Incoming Call Screening (`CallScreener.kt`):** Announces incoming callers and lets you say *"Pick up"* (`TelecomManager.acceptRingingCall`) or *"Reject and tell him..."* (declines call and sends your message via WhatsApp/SMS).
- **Custom `BAARISH 2.0` Boot HUD & Zero-Lag UI (`app.js`):** GPU-accelerated orbital loading screen, live Profile diagnostics, and 30fps-throttled interactive neural background.

### 🤖 Zero-Touch Apps, Security & Lifestyle Tools
- **Universal App Automation (`BaarishAccessibilityService.kt`):** App-aware UI tree, smart card labels, auto-search typing, `scrollAndTap`, and `takeScreenshot` Vision.
- **WhatsApp (`WhatsAppTools.kt`):** Calls, messages, step-by-step Status Upload, Status like/reply, Unread & Missed Calls Digest, group summaries, in-chat search, live location sharing, saving unknown numbers from screen, muting & reactions.
- **Instagram (`InstagramTools.kt`):** Hands-free Reels (open/scroll/like/save/comment/share), DMs (inbox/read/reply), Stories, Feed, Search, Profiles, Follow & Uploads.
- **Gmail, LinkedIn, YouTube, Spotify, NepTune & Maps (`OfficeTools`, `AppAgentTools`, `SystemTools`):** Read/unread/search/reply/send Gmail; LinkedIn feed/messages/posts; YouTube play & skip ads; Spotify & NepTune search/playback; Maps auto-Start navigation & place ratings; verified Hotspot, Bluetooth, DND, Wi-Fi, Brightness & Volume controls.
- **Defensive Security Guard (`SecurityGuard.kt`):** Offline phishing URL checker (*"Is this link safe?"*) + local phone hardening audit (`"Check phone security"`).
- **Phone ↔ Laptop Bridge (`LaptopBridge.kt`):** Pair over local Wi-Fi with PIN to lock your PC, open Spotify, or inspect your laptop screen straight from your phone.
- **JARVIS Morning Routine & Unique Tools (`ReminderHelper.kt`, `UniqueTools.kt`):** Daily scheduled morning wake briefing (weather + calendar + money + music offer), offline Expense & "Udhaar" tracker, *Sleep / Gym / Driving / Study* macros, Study Focus Guardian, Mood Comfort Care & Selfie Timer.
- ---

## 📱 Android Setup, Permissions & Play-Store-Style Updates

1. **Install & Launch:** Install the APK and open **Baarish**.
2. **9-Step Guided Setup (`SetupGuide.kt`):** Walks users step-by-step through Runtime Permissions (Mic, Contacts, Phone, Call Screening, SMS, Calendar), Unrestricted Battery, Floating Overlay, Modify System Settings, DND Access, Lock-Screen Wake, App Info, Finger Control, and Wake Word.
3. **Important Android 14–16 / HyperOS / MIUI Settings (Step 7):**
   - In **App Info**: tap **⋮ → Allow restricted settings**
   - Open **Other permissions → Turn ON Display pop-up windows while running in the background**
   - Turn ON **Autostart**
4. **In-App Auto-Updater (`AppUpdater.kt`):** Checks GitHub Releases on launch and via **Profile → 🔄 Update**, downloads new APKs with a live progress bar, and launches the installer cleanly.
   - *Releasing updates:* Bump `versionCode` & `versionName` in `app/build.gradle.kts`, build the `.apk`, and publish a GitHub Release tagged `v<versionName>` with the `.apk` attached.

### 💬 Example Voice Commands (Android)
- **Offline / Instant:** *"Call speed dial Naresh"*, *"Set timer for 5 minutes"*, *"Spent 150 on coffee"*, *"Naresh owes me 500"*, *"Is this link safe?"*, *"Check phone security"*, *"Set morning routine for 7 AM"*
- **Zero-Touch Apps & PC:** *"Open WhatsApp"* → *"Message Naresh I'm coming"*, *"Next reel"*, *"Play Kesariya on Spotify"*, *"Connect laptop 192.168.1.12 pin 4821"*, *"Lock my laptop"*
- **Screen / Shopping / PDF:** *"What's on my screen?"*, *"Should I buy this?"*, *"Solve this question step by step"*
- ---

## 💻 Baarish Desktop (Windows / macOS / Linux)

The **`BaarishDesktop/`** companion brings Baarish's floating intelligence and PC automation to your laptop:
- **Floating Always-On-Top HUD:** Compact dark window (`Top` toggle) with active window title awareness.
- **Voiceprint ID & Wake Word (`voice_id.py`):** 3-line local speaker enrollment (`🔐 Voice ID`) + optional **`🎙️ Wake`** listener + **`Ctrl+Alt+B`** global voice shortcut + **`🔊 TTS`** replies.
- **Real PC System Control (`ai_brain.py`):** Open Spotify & play tracks, launch apps/websites, adjust volume (`up/down/mute`), media keys (`play/pause/next/prev`), lock PC, local reminders & morning weather briefing.
- **Explicit Screen Sight, Shopping & PDF Reader:** Consent-gated **`👁️ Screen`** capture + **`📸 Screen`** + **`📄 PDF`** reader (`pypdf`).
- **Phone ↔ Laptop Wi-Fi Bridge (`pc_bridge.py`):** Local PIN-protected HTTP server displaying your Laptop IP & PIN for remote commands from Baarish Android.

### How to Download & Run on Laptop

#### Option A: Download Without Git (Easiest)
1. Open **https://github.com/ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH** in your browser.
2. Click **`<> Code`** → **`Download ZIP`**.
3. Extract the ZIP and open the **`BaarishDesktop`** folder.
4. Open Terminal / Command Prompt inside `BaarishDesktop` and run:
```bash
pip install -r requirements.txt
python baarish_desktop.py
```

#### Option B: Clone Using Git
```bash
git clone https://github.com/ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH.git
cd BAARISH--AI-ASSISTANT--ASH/BaarishDesktop
pip install -r requirements.txt
python baarish_desktop.py
```

#### Optional Mic Setup on Laptop
- **Windows:** `pip install pyaudio`
- **macOS:** `brew install portaudio && pip install pyaudio`
- **Ubuntu / Debian Linux:** `sudo apt install python3-pyaudio xdotool`
- ---

## 🏗️ Complete Project Architecture

### Android (`app/src/main/java/com/baarish/assistant/`)
| File | Responsibility |
| :--- | :--- |
| `MainActivity.kt` / `SetupGuide.kt` | WebView HUD host, `BaarishBridge`, IME focus & 9-step guided setup |
| `ConnectActivity.kt` / `AppUpdater.kt` | 6-provider Fast API key setup + `Test` button & GitHub Releases APK auto-updater |
| `BaarishService.kt` / `VoiceAuth.kt` | Wake listener, floating overlay, single-mic/STT loop & on-device MFCC Voiceprint ID |
| `CallScreener.kt` / `VoiceEngine.kt` | Incoming call screening (answer/reject + reply) & fast multilingual Android TTS |
| `BaarishAccessibilityService.kt` | Screen reader, smart card labels, auto-search typing, Focus Guardian & `takeScreenshot` |
| `GeminiHelper.kt` / `PhoneTools.kt` | Multi-provider loop (Gemini/NVIDIA/Groq/ChatGPT/Claude/OpenRouter) & Smart Tool Filtering |
| `SecurityGuard.kt` / `LaptopBridge.kt` | Offline phishing URL scanner, phone hardening audit & Wi-Fi laptop remote bridge |
| `MemoryBrain.kt` / `UniqueTools.kt` | SQLite TF-IDF memory, offline Expense/Udhaar tracker, Daily Briefing, Macros & Selfie |
| `WhatsAppTools.kt` / `InstagramTools.kt` | Full zero-touch WhatsApp & Instagram automation |
| `OfficeTools.kt` / `SystemTools.kt` / `AppAgentTools.kt` | Gmail, LinkedIn, Maps, verified Hotspot/BT/DND/Wi-Fi, YouTube, Spotify & NepTune |
| `ContactTools.kt` / `ReminderHelper.kt` / `OverlayViews.kt` | Cached contacts, Android 14+ launches, Speed Dial, Morning Routine & overlay canvas |
| `assets/` & `res/xml/file_paths.xml` | `BAARISH 2.0` boot HUD (`index.html`, `connect.html`, `style.css`, `app.js`) & `FileProvider` |

### Laptop (`BaarishDesktop/`)
| File | Responsibility |
| :--- | :--- |
| `baarish_desktop.py` | Floating always-on-top UI, explicit screen consent, PDF picker, Voice ID UI, Wake & `Ctrl+Alt+B` |
| `ai_brain.py` | Multi-provider AI vision/PDF/shopping brain & PC control (`Spotify`, apps, volume, lock, reminders) |
| `voice_id.py` | Local NumPy MFCC spectral Voiceprint enrollment & speaker verification (`~/.baarish_voiceprint.json`) |
| `pc_bridge.py` | Local PIN-protected Wi-Fi HTTP bridge (`port 8765`) for phone-to-laptop remote commands |
| `requirements.txt` | Python dependencies (`requests`, `mss`, `pillow`, `pypdf`, `pynput`, `pyttsx3`, `SpeechRecognition`, `numpy`) |

---

## 🔒 Privacy & Security Principles
- **Explicit Screen Consent:** Screen capture only runs when Accessibility / Screen Sight is explicitly enabled and requested by you.
- **100% Local Voiceprint & Data:** Voiceprint embeddings, API keys, chat history, Speed Dials, memories, and expenses stay stored locally on your own device.

---

*Built with ❤️ by **Ashfaq**.*
