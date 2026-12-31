# 🌧️ BAARISH AI — Autonomous Android & Laptop AI Companion

**Baarish AI** (with **Ash** male persona option) is a fast, context-aware AI assistant and zero-touch automation agent available for **Android (Kotlin + WebView)** and **Laptop/Desktop (Windows, macOS & Linux)**.

---

## ✨ Key Features (Android & Desktop)

### 🧠 Multi-Model Brain & Sign-In Options
- **5 AI Providers:** Supports **Google Gemini**, **ChatGPT (OpenAI)**, **Claude (Anthropic)**, **Groq**, and **OpenRouter** with automatic fallback.
- **Fast API Mode vs Sign-In Mode:** Connect directly with an API key for instant responses, or use **1-Tap Sign In (OpenRouter • Google/GitHub)** without manually pasting keys.
- **3x Faster Smart Tool Filtering:** Dynamically sends only relevant tool schemas per command.
- **Long-Term SQLite Memory (`MemoryBrain`):** Learns user facts, relationships (*brother, boss, mom*), addresses, and daily habits using on-device TF-IDF cosine similarity + offline recall.

### 👁️ Real-Time Screen, Shopping & PDF Intelligence
- **Real-Time Screen Awareness (Permission-Gated):** Captures your active screen only when explicitly permitted and requested—understanding open websites, browser tabs, apps, images, and documents, and remembering context for follow-ups.
- **Intelligent Shopping Assistant:** Compares prices, ratings, discounts, reviews, and specs on shopping pages (*"Should I buy this?"*, *"Which is better?"*, *"Is this worth the price?"*).
- **PDF & Document Intelligence:** Reads opened PDFs or visible questions on screen and gives step-by-step, exam-ready explanations for math, coding, engineering, and any subject.
---

## 📱 Android App Highlights (`com.baarish.assistant`)

- **Always-On Vosk Wake Word & Built-In Offline Mode (`BaarishService.kt`):** Responds to *"Rain"*, *"Ash"*, *"Baby"*, *"Bro"*, or *"Hi"* in the background/lock screen with a floating anime overlay—and automatically runs offline commands (calls, Speed Dial, alarms, timers, apps, NepTune, Spotify, expenses, memory) via Vosk when internet is off.
- **Universal Zero-Touch Phone Control (`BaarishAccessibilityService.kt`):** Operates apps hands-free (`open_app` → `read_screen` → auto-search `type_text` → `scrollAndTap` → verify):
  - **WhatsApp (`WhatsAppTools`):** Calls, messages, step-by-step Status Upload, Status like/reply, Unread & Missed Calls Digest, group summaries, in-chat search, live location sharing, saving unknown numbers from screen, muting groups, and reactions.
  - **Instagram (`InstagramTools`):** Reels (open/scroll/like/save/comment/share), DMs (inbox/read/reply), Stories, Feed, Search, Profiles, Follow & step-by-step Uploads.
  - **Gmail & LinkedIn (`OfficeTools`):** Inbox, unread (`is:unread`), spam, search, read, reply, draft & send Gmail (with contact email lookup); LinkedIn notifications, messages, search & posts.
  - **YouTube, Spotify & NepTune (`AppAgentTools`):** Auto-play, search, pause/next, skip YouTube ads & like; search & play tracks in Spotify and NepTune.
  - **Google Maps & System Control (`SystemTools`):** Nearby search with ratings readout, hands-free Directions → Start, Wi-Fi, Bluetooth, Brightness, Volume, Ringer/DND, Hotspot, Airplane Mode, Notifications & Lock Screen.
- **Unique Productivity Tools (`UniqueTools.kt`):** Offline Expense & "Udhaar" tracker, Morning/Night Daily Briefing, *Sleep / Gym / Driving / Study* Voice Macros, Anti-Distraction Study Focus Guardian, Mood Comfort Care & Voice Selfie Timer.
- **9-Step Guided Setup & Play-Store-Style Auto-Updater (`SetupGuide.kt`, `AppUpdater.kt`):** Onboards first-time users step-by-step through all permissions and checks GitHub Releases for 1-tap in-app APK updates.
- ---

## 💻 How to Download & Run on Laptop (Windows / macOS / Linux)

**Baarish Desktop** (`BaarishDesktop/`) provides an **Always-On-Top floating window**, active window awareness, explicit-permission Screen Sight, PDF reader, Shopping Assistant, spoken TTS, and **`Ctrl+Alt+B`** voice shortcut.

### Option A: Download Without Git (Easiest)
1. Open **https://github.com/ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH** in your laptop browser.
2. Click the green **`<> Code`** button → **`Download ZIP`**.
3. Extract the downloaded ZIP file and open the **`BaarishDesktop`** folder inside it.
4. Open Terminal / Command Prompt inside the `BaarishDesktop` folder and run:
   ```bash
   pip install -r requirements.txt
   python baarish_desktop.py
   git clone https://github.com/ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH.git
cd BAARISH--AI-ASSISTANT--ASH/BaarishDesktop
pip install -r requirements.txt
python baarish_desktop.py
---

### `README.md` — Part 4 of 4
**Paste directly BELOW:** `- Once running, click **`⚙️ Settings`** ...`

```markdown
---

## 🏗️ Project Architecture

### Android (`app/src/main/java/com/baarish/assistant/`)
| File | Responsibility |
| :--- | :--- |
| `MainActivity.kt` / `SetupGuide.kt` | WebView HUD host, JS bridge, keyboard IME focus & 9-step permission walkthrough |
| `ConnectActivity.kt` / `AppUpdater.kt` | Fast API + OpenRouter OAuth login screen & GitHub Releases in-app APK auto-updater |
| `BaarishService.kt` / `VoiceEngine.kt` | Always-on Vosk wake listener, floating overlay, single-mic offline Vosk & fast TTS |
| `BaarishAccessibilityService.kt` | Screen reader, smart card text, auto-search typing, Focus Guardian & `takeScreenshot` |
| `GeminiHelper.kt` / `PhoneTools.kt` | Gemini/OpenAI/Claude/Groq/OpenRouter loop, Smart Tool Filtering & offline fallback |
| `MemoryBrain.kt` / `UniqueTools.kt` | SQLite TF-IDF memory, offline Expense/Udhaar tracker, Daily Briefing, Macros & Selfie |
| `WhatsAppTools.kt` / `InstagramTools.kt` | Zero-touch WhatsApp & Instagram automation |
| `OfficeTools.kt` / `SystemTools.kt` / `AppAgentTools.kt` | Gmail, LinkedIn, Maps, Wi-Fi/BT/Hardware, YouTube, Spotify & NepTune |
| `ContactTools.kt` / `ReminderHelper.kt` | 1ms cached contacts, Indian aliases, unified Speed Dial, Calendar & Reminders |

### Laptop (`BaarishDesktop/`)
| File | Responsibility |
| :--- | :--- |
| `baarish_desktop.py` | Always-on-top floating UI, explicit screen consent, PDF picker, voice & `Ctrl+Alt+B` hotkey |
| `ai_brain.py` | Multi-provider vision/PDF/shopping brain (`Gemini`, `ChatGPT`, `Claude`, `Groq`, `OpenRouter`) |
| `requirements.txt` | Python dependencies (`requests`, `mss`, `pillow`, `pypdf`, `pynput`, `pyttsx3`, `SpeechRecognition`) |

---

*Built with ❤️ by **Ashfaq**.*
- 
