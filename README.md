# 🌧️ BAARISH AI — Autonomous Android & Laptop AI Companion

**Baarish AI** (with **Ash** male persona mode) is a fast, voice-first, context-aware AI companion and zero-touch automation assistant built for **Android (Kotlin + WebView)** and **Laptop/Desktop (Windows, macOS & Linux)**.

Designed to feel natural, fast, and truly hands-free, Baarish combines multi-provider AI reasoning, offline voice execution, real-time permission-gated screen awareness, shopping & PDF intelligence, and full app automation.

---

## 🧠 Shared Intelligence (Android & Laptop)

### 1. Multi-Model AI Brain & Flexible Sign-In
- **5 Supported AI Providers:** **Google Gemini**, **ChatGPT (OpenAI)**, **Claude (Anthropic)**, **Groq**, and **OpenRouter**, with automatic model & provider fallback on network or quota errors.
- **Fast API Mode vs Sign-In Mode:** Connect directly with an API key for ultra-fast responses & full automation, or use **1-Tap Sign In (OpenRouter • Google/GitHub)** via local OAuth loopback without manually copying keys.
- **3x Faster Smart Tool Filtering:** Dynamically sends only the relevant tool schemas for each command instead of bloating prompts with all 55+ tools.
- **Long-Term SQLite Memory (`MemoryBrain`):** Learns personal facts, relationships (*brother, boss, mom*), addresses, rules, and time-of-day habits using on-device **TF-IDF cosine similarity** + offline recall.

### 2. Real-Time Screen, Shopping & Document Intelligence
- **Real-Time Screen Awareness (Explicit Permission Only):** Captures your screen only when explicitly permitted and requested—understanding open websites, browser tabs, apps, images, and documents without manual explanation.
- **Intelligent Shopping Assistant:** Analyzes visible product pages (Amazon, Flipkart, etc.), comparing prices, ratings, discounts, reviews, and specs to honestly answer *"Should I buy this?"*, *"Which is better?"*, and *"Is this worth the price?"*.
- **PDF & Document Intelligence:** Reads visible questions or opened PDF files and delivers clear, step-by-step, exam-ready explanations for math, programming, engineering, and any subject.
- **Context-Aware Follow-Ups:** Caches active screen & window context so follow-up questions work smoothly without repeatedly re-capturing screenshots.
- ---

## 📱 Android App — Full Feature Breakdown (`com.baarish.assistant`)

### 🎙️ Always-On Wake Word & Built-In Offline Mode
- **Hands-Free Wake Listener (`BaarishService.kt`):** Listens in the background and on lock screen for *"Rain"*, *"Ash"*, *"Baby"*, *"Bro"*, or *"Hi"*, popping up a draggable floating anime HUD (`AnimePopupView` + `EdgeGlowView`) with emotion-reactive glow (`CALM`, `CARING`, `HAPPY`, `SAD`, `ANGRY`).
- **Single-Mic Offline Vosk Engine:** Uses seamless `setPause(true/false)` mic sharing on Android 12–16 / HyperOS—supporting offline commands (calls, Speed Dial, timers, alarms, flashlight, volume/brightness, DND, hotspot, airplane mode, apps, NepTune, Spotify, math, expenses, Udhaar, and memory recall) even with zero internet.
- **Multilingual Indian Voice & Fast TTS (`VoiceEngine.kt`):** Auto-detects English (India/Hinglish), Hindi, Telugu, Tamil, Kannada, Malayalam, Bengali, Urdu, and international locales with natural conversational pacing and barge-in support.

### 🤖 Universal Zero-Touch App Automation (`BaarishAccessibilityService.kt`)
- **App-Aware UI Engine:** Reads active app package (`APP: pkg`), labels clickable cards (`gatherChildText`), auto-opens search bars during `typeText(..., submit=true)`, auto-scrolls with `scrollAndTap`, and supports `takeScreenshot()` Vision on Android 11+.
- **WhatsApp Expert (`WhatsAppTools.kt`):** Voice/video calls, smart messaging, **Step-by-Step Status Upload**, Status viewing/liking/replying, **Unread & Missed Calls Digest**, group chat summarization, in-chat keyword search, current/live location sharing, saving unknown numbers from screen, muting groups, and message reactions.
- **Instagram Expert (`InstagramTools.kt`):** Hands-free **Reels** (open, scroll next/prev, like, save, comment, share), **DMs** (inbox, read, reply), Stories, Feed, Search, Profiles, Follow, Notifications & step-by-step Uploads.
- **Gmail & LinkedIn (`OfficeTools.kt`):** Inbox, unread (`is:unread`), spam, search, read, reply, draft & send Gmail (with automatic Contact email resolution); LinkedIn feed, notifications, messages, search & posts.
- **YouTube, Spotify & NepTune (`AppAgentTools.kt`):** Auto-play top YouTube results, pause/next, like & **skip ads**; 1-shot search & playback control in **Spotify** and **NepTune**.
- **Google Maps & Device Control (`SystemTools.kt`):** Nearby search with place/rating readout, hands-free **Directions → Start** navigation, Wi-Fi auto-connect, Bluetooth pairing, Brightness, Volume, Ringer/DND, Hotspot, Airplane Mode, Screen Timeout, Notifications summary & Lock Screen.
- **Contacts, Speed Dial & Reminders (`ContactTools.kt`, `ReminderHelper.kt`):** 1ms cached contacts with Indian phonetic aliases (*saab/sahb, mom/mother, dad/father, bhai/bhaiya*), unified Speed Dial (`"call speed dial Naresh"`), SIM calls, SMS, Calendar CRUD & scheduled reminders.

### ⚡ Lifestyle & Productivity Tools (`UniqueTools.kt`)
- **Offline Expense & "Udhaar" Tracker:** Log spending (*"Spent 180 on auto"*) and money owed (*"Naresh owes me 500"*) locally in SQLite.
- **Anti-Distraction Study Focus Guardian:** Enables DND and automatically redirects away from distracting apps (Instagram, YouTube, Snapchat) during focus sessions.
- **Morning/Night Daily Briefing, Voice Macros & Selfie Timer:** One-command weather/calendar/money/notification briefings, *Sleep / Gym / Driving / Study* macros (plus custom saved routines), Mood Comfort Care & countdown voice selfies.
- ---

## 📱 Android Setup, Permissions & Auto-Updates

1. **Install & Launch:** Install the APK and open **Baarish**.
2. **9-Step Guided Setup (`SetupGuide.kt`):** Automatically walks first-time users through:
   - Runtime permissions (Mic, Contacts, Phone, SMS, Calendar, Bluetooth, Notifications)
   - Unrestricted Battery (keeps wake word alive)
   - Display Over Other Apps (floating Baarish HUD)
   - Modify System Settings (brightness & sleep timer)
   - Do Not Disturb Access (Silent / Vibrate / DND)
   - Lock-Screen Full-Screen Wake (Android 14+)
   - **App Info (Crucial on Android 14–16 / HyperOS / MIUI):**
     - Tap **⋮ → Allow restricted settings**
     - Open **Other permissions → Turn ON Display pop-up windows while running in the background**
     - Turn ON **Autostart**
   - Finger Screen Control (Accessibility Service)
   - Wake Word + AI Provider Setup
3. **Play-Store-Style Auto-Updates (`AppUpdater.kt`):** Automatically checks GitHub Releases on launch (and via Settings/Bridge), shows release notes, downloads the APK with a live progress bar, and launches the installer over the existing app.
   - *For developers releasing updates:* Bump `versionCode` & `versionName` in `app/build.gradle.kts`, build the `.apk`, and publish a GitHub Release tagged `v<versionName>` with the `.apk` attached.

### 💬 Example Voice Commands (Android)
- **Offline / Instant:** *"Call speed dial Naresh"*, *"Set timer for 5 minutes"*, *"Spent 150 on coffee"*, *"Naresh owes me 500"*, *"Start study mode for 45 minutes"*, *"Sleep mode"*, *"Take a selfie in 3 seconds"*
- **Zero-Touch Apps:** *"Open my WhatsApp"*, *"Catch me up on WhatsApp"*, *"Upload a WhatsApp status"*, *"Next reel"*, *"Like this reel"*, *"Play Kesariya on Spotify"*, *"Skip ad"*, *"Check my unread Gmail"*, *"Find best biryani near me on Maps"*
- **Screen / Shopping / PDF:** *"What's on my screen?"*, *"Should I buy this?"*, *"Which is better?"*, *"Solve this question step by step"*
- ---

## 💻 Baarish Desktop (Windows / macOS / Linux)

The **`BaarishDesktop/`** companion brings Baarish's floating intelligence directly to your laptop:
- **Floating Always-On-Top Window:** Compact dark HUD (`Float Top` toggle) that stays above browsers, PDF readers, and editors.
- **Explicit-Permission Screen Sight:** Prompts for user consent before enabling `👁️ Screen Sight`, plus an instant **`📸 Ask Screen`** button and **Active Window Title** context awareness.
- **PDF & Study Companion:** Built-in **`📄 Open PDF`** extractor (`pypdf`) + screen reading for step-by-step math, programming & engineering solutions.
- **Voice Input & Hotkey:** Global **`Ctrl+Alt+B`** keyboard shortcut via `pynput` + spoken replies via `pyttsx3` (with graceful fallbacks if mic or OS permissions aren't enabled).
- **Unified AI Settings:** Supports **Gemini, ChatGPT, Claude, Groq, OpenRouter APIs** + **`1-Tap Sign In (OpenRouter • Google/GitHub)`** (locally stored in `~/.baarish_desktop_config.json`).

### How to Download & Run on Laptop

#### Option A: Download Without Git (Easiest)
1. Open **https://github.com/ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH** in your laptop browser.
2. Click the green **`<> Code`** button → **`Download ZIP`**.
3. Extract the ZIP and open the **`BaarishDesktop`** folder inside it.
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

#### Optional Microphone Setup (For Laptop Voice Input)
- **Windows:** `pip install pyaudio`
- **macOS:** `brew install portaudio && pip install pyaudio`
- **Ubuntu / Debian Linux:** `sudo apt install python3-pyaudio xdotool`
- ---

## 🏗️ Complete Project Architecture

### Android (`app/src/main/java/com/baarish/assistant/`)
| File | Responsibility |
| :--- | :--- |
| `MainActivity.kt` | WebView HUD host, `BaarishBridge`, IME keyboard focus & Permissions Checklist |
| `SetupGuide.kt` | Automatic 9-step naive-user onboarding walkthrough with live state detection |
| `ConnectActivity.kt` | Fast API login (Gemini, ChatGPT, Claude, OpenRouter, Groq) + OpenRouter OAuth |
| `AppUpdater.kt` | GitHub Releases Play-Store-style in-app APK update checker & downloader |
| `BaarishService.kt` | Foreground Vosk wake listener, floating overlay & single-mic offline command engine |
| `BaarishAccessibilityService.kt` | Screen reader, smart card text, auto-search typing, Focus Guardian & `takeScreenshot` |
| `VoiceEngine.kt` / `OverlayViews.kt` | Multilingual Android TTS, clean `AudioRecord` release & animated overlay canvas |
| `GeminiHelper.kt` | Gemini, OpenAI, Claude, Groq & OpenRouter loop, Live Screen Sight & context cache |
| `PhoneTools.kt` | 55+ tool schemas, Smart Tool Filtering, execution router & instant offline fallback |
| `MemoryBrain.kt` / `UniqueTools.kt` | SQLite TF-IDF memory, offline Expense/Udhaar tracker, Briefing, Macros & Selfie |
| `WhatsAppTools.kt` / `InstagramTools.kt` | Zero-touch WhatsApp & Instagram automation |
| `OfficeTools.kt` / `SystemTools.kt` / `AppAgentTools.kt` | Gmail, LinkedIn, Maps, Wi-Fi/BT/Hardware, YouTube, Spotify & NepTune |
| `ContactTools.kt` / `ReminderHelper.kt` / `CalendarTools.kt` / `NetTools.kt` | 1ms cached contacts, Android 14+ launches, Speed Dial, Calendar, Alarms & Web/Weather |
| `assets/` & `res/xml/file_paths.xml` | WebView HUD (`index.html`, `connect.html`, `style.css`, `app.js`) & `FileProvider` paths |

### Laptop (`BaarishDesktop/`)
| File | Responsibility |
| :--- | :--- |
| `baarish_desktop.py` | Always-on-top floating UI, explicit screen consent, PDF picker, voice & `Ctrl+Alt+B` hotkey |
| `ai_brain.py` | Multi-provider vision/PDF/shopping brain (`Gemini`, `ChatGPT`, `Claude`, `Groq`, `OpenRouter`) |
| `requirements.txt` | Python dependencies (`requests`, `mss`, `pillow`, `pypdf`, `pynput`, `pyttsx3`, `SpeechRecognition`) |

---

## 🔒 Privacy & Transparency
- **Explicit Screen Consent:** Neither Android nor Desktop captures or transmits screen data without explicit Accessibility / Screen Sight permission and user-initiated queries.
- **Local Data Control:** API keys, chat history, Speed Dials, memories, and expense logs stay stored locally on your own device.

---

*Built with ❤️ by **Ashfaq**.*
