# 🌧️ BAARISH AI — Autonomous Android Companion & Zero-Touch Phone Agent

**Baarish AI** (with **Ash** male persona mode) is an autonomous, voice-first Android assistant and phone automation agent built in **Kotlin + WebView**. Combining multi-provider LLM reasoning, an interactive Sci-Fi HUD, built-in offline Vosk speech recognition, SQLite TF-IDF long-term memory, and Android Accessibility automation, Baarish executes complex multi-step tasks across apps without requiring manual screen taps.

---

## ✨ Core Intelligence & Voice Architecture

### 🧠 Multi-Model Brain & Speed
- **Multi-Provider AI with Automatic Fallbacks (`GeminiHelper.kt`):** Supports **Google Gemini** (`gemini-3.5-flash-lite` with minimal thinking config), **Groq**, **OpenRouter** (OAuth & API key), and **OpenAI**, seamlessly falling back across models and providers on network or quota errors.
- **3x Faster Smart Tool Filtering (`PhoneTools.kt`):** Dynamically selects only the relevant 4–15 tool schemas per user intent instead of sending all 50+ schemas on every turn.
- **Live Screen Sight (`BaarishAccessibilityService.kt` + Vision):** On Android 11+, captures the active screen via `takeScreenshot()` and routes it directly into Vision AI—allowing Baarish to read, explain, or solve quizzes, images, and errors on screen.
- **Long-Term SQLite Memory (`MemoryBrain.kt`):** Learns user facts, relationships (*brother, boss, mom*), addresses, preferences, and time-of-day habits using on-device **TF-IDF cosine similarity** and offline recall.
- **Emotion-Aware HUD & Persona (`app.js`, `OverlayViews.kt`):** Detects user mood (`CALM`, `CARING`, `HAPPY`, `SAD`, `ANGRY`) and dynamically adapts aura colors, emotion badges, and speech tone.

### 🎙️ Always-On Wake Word & Built-In Offline Mode
- **Background Vosk Wake Listener (`BaarishService.kt`):** Listens hands-free (even on lock screen) for *"Rain"*, *"Ash"*, *"Baby"*, *"Bro"*, or *"Hi"* and launches the floating anime overlay.
- **Automatic Built-In Vosk Offline Mode:** When internet is unavailable or Google `SpeechRecognizer` fails, the overlay automatically switches to the bundled **Vosk offline speech model**, normalizes spoken number words, and executes offline actions locally.
- **Multilingual Indian Voice Support:** Supports English (India/Hinglish), Hindi, Telugu, Tamil, Kannada, Malayalam, Bengali, Urdu, and international English/European locales.
- ---

## 🤖 Zero-Touch App & System Automation

Powered by **`BaarishAccessibilityService.kt`** (app-aware UI tree, smart container text extraction, `ACTION_CLICK` + gesture fallback, `scrollAndTap`, and IME typing):

- **WhatsApp Expert (`WhatsAppTools.kt`):**
  - Voice & video calls (with speakerphone support) and smart message sending.
  - **Step-by-Step Status Upload** (guides Text vs Photo/Video status and confirms before posting) + Status viewing, liking, and replying.
  - **Unread & Missed Calls Digest**, group chat summarization, in-chat keyword search, current/live location sharing, saving unknown numbers from screen, muting groups, and message reactions.
- **Instagram Expert (`InstagramTools.kt`):**
  - Hands-free **Reels** (open, scroll next/previous, like, save, comment, share), **DMs** (inbox, read, reply), Stories, Feed, Search, Profiles, Follow, Notifications, and step-by-step uploads.
- **Gmail & LinkedIn (`OfficeTools.kt`):**
  - Read, unread filter (`is:unread`), spam check, search, reply, draft, and send Gmail—with automatic Contact email resolution.
  - Open LinkedIn feed, notifications, messages, search, and draft/publish posts.
- **YouTube & NepTune (`AppAgentTools.kt`):**
  - Play top YouTube search results, pause/next, like, and **skip ads** automatically.
  - Search and control **NepTune** music (`play`, `pause`, `next`, `shuffle`, `repeat`, `like`, `playlists`).
- **Google Maps & Device Control (`SystemTools.kt`):**
  - Nearby search with place/rating readout and hands-free **Directions → Start** navigation.
  - Wi-Fi auto-connect, Bluetooth pairing, Brightness, Volume, Ringer/DND, Hotspot, Airplane Mode, Screen Timeout, Notifications summary, and Lock Screen.
- **Contacts, Speed Dial & Reminders (`ContactTools.kt`, `ReminderHelper.kt`):**
  - 1ms cached contact lookup with Indian phonetic aliases (*saab/sahb, mom/mother, dad/father, bhai/bhaiya*), unified Speed Dial (`"call speed dial Naresh"`), SIM calls, SMS, Calendar CRUD, and scheduled reminders.

---

## ⚡ Unique Productivity & Sci-Fi HUD Features

- **9-Step Guided Setup Walkthrough (`SetupGuide.kt`):** Automatically walks first-time users through every required Android permission on launch with live ✅/❌ auto-detection on return from Settings.
- **Interactive Rotating Sci-Fi Login HUD (`ConnectActivity.kt`):** Counter-rotating concentric HUD rings (`hud_cyan`) with touch-movable 3D parallax and translucent glass cards on the AI Brain & Sign-In screen.
- **Offline Expense & "Udhaar" Tracker (`UniqueTools.kt`):** Log daily expenses (*"Spent 180 on auto"*) and track money owed (*"ashfaq owes me 500"*) locally in SQLite.
- **Anti-Distraction Study Focus Guardian:** Activates DND and automatically redirects away from distracting apps (Instagram, YouTube, Snapchat) during focus sessions.
- **Morning/Night Daily Briefing, Voice Macros & Selfie Timer:** One-command weather/calendar/money/notification briefings, *Sleep / Gym / Driving / Study* macros (plus custom saved routines), mood comfort care, and countdown voice selfies.
- ---

## 🏗️ Project Architecture (`com.baarish.assistant`)

| Component | Responsibility |
| :--- | :--- |
| `MainActivity.kt` | WebView HUD host, `BaarishBridge` JS interface, IME keyboard handling & Permissions Checklist |
| `SetupGuide.kt` | Automatic 9-step naive-user onboarding walkthrough with live permission state tracking |
| `ConnectActivity.kt` | AI provider login (Gemini, Groq, OpenRouter OAuth, OpenAI) + animated rotating Sci-Fi HUD |
| `BaarishService.kt` | Foreground Vosk wake listener, floating overlay & built-in offline Vosk command engine |
| `BaarishAccessibilityService.kt` | Screen reader, smart card labeling, `scrollAndTap`, Focus Guardian & `takeScreenshot` vision |
| `GeminiHelper.kt` | Multi-provider LLM loop, Live Screen Sight, emotion detection & expert playbooks |
| `PhoneTools.kt` | 50+ tool schemas, Smart Tool Filtering, execution router & instant offline fallback engine |
| `MemoryBrain.kt` | SQLite TF-IDF long-term memory, habit tracker, relationship learner & offline recall |
| `UniqueTools.kt` | Daily briefing, offline Expense/Udhaar SQLite tracker, Voice Macros, Selfie Timer & Comfort Care |
| `WhatsAppTools.kt` / `InstagramTools.kt` | Full zero-touch WhatsApp & Instagram automation |
| `OfficeTools.kt` / `SystemTools.kt` / `AppAgentTools.kt` | Gmail, LinkedIn, Notes, Math, Call Recorder, Maps, Wi-Fi/BT/Hardware, YouTube & NepTune |
| `ContactTools.kt` / `ReminderHelper.kt` / `CalendarTools.kt` / `NetTools.kt` | Cached contacts, unified Speed Dial, alarms/reminders, Calendar CRUD, web search & weather |
| `assets/` (`index.html`, `style.css`, `app.js`, `connect.html`, `hud_cyan.png`) | Sci-Fi HUD frontend, chat UI, waveform canvas & holographic login assets |

---

## 💬 Example Voice Commands

- **Offline / Instant:** *"Call speed dial Naresh"*, *"Set timer for 5 minutes"*, *"Spent 150 on coffee"*, *"Naresh owes me 500"*, *"Start study mode for 45 minutes"*, *"Sleep mode"*
- **Social & Apps:** *"Catch me up on WhatsApp"*, *"Upload a WhatsApp status"*, *"Next reel"*, *"Like this reel"*, *"Check my unread Gmail"*, *"Find best biryani near me on Maps"*
- **Screen Vision:** *"What's on my screen?"*, *"Solve this question on screen"*

---

## ⚙️ Setup & Installation

1. Build and install the Android APK via Android Studio or GitHub Actions.
2. Open **Baarish AI** — the **9-Step Guided Setup** automatically guides you through Runtime Permissions, Unrestricted Battery, Floating Overlay, Modify System Settings, DND Access, Lock-Screen Wake, Restricted Settings (`⋮ → Allow restricted settings` in App Info), Finger Screen Control, and Wake Word activation.
3. Place your cyan HUD asset (`hud_cyan.png` or `.jpg`) in `app/src/main/assets/` for the rotating Login HUD.
4. Connect a **Gemini, Groq, OpenRouter, or OpenAI** key in **AI Brain & Sign-In** (or use offline voice commands immediately).

---

*Built with ❤️ by **Ashfaq**.*
