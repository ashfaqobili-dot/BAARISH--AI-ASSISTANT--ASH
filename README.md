# 🌧️ BAARISH AI — Autonomous Android Voice Assistant

**Baarish AI** (with **Ash** male persona option) is a hands-free Android AI companion and autonomous phone agent built in **Kotlin + WebView**. It combines multi-provider AI intelligence, an interactive Sci-Fi HUD & floating anime overlay, offline Vosk wake-word + command execution, and full Accessibility screen control.

---

## ✨ Key Features

### 🧠 Multi-Model Brain & Speed
- **Multi-Provider AI with Auto-Fallback:** Supports **Google Gemini**, **Groq**, **OpenRouter**, and **OpenAI**, with automatic model & provider fallback on errors.
- **3x Faster Smart Tool Filtering:** Dynamically sends only the relevant tool schemas for each command instead of all 50+ tools.
- **Long-Term SQLite Memory (`MemoryBrain`):** Learns user facts, relationships (*brother, boss, mom*), addresses, preferences, and time-of-day habits using on-device TF-IDF cosine similarity + offline recall.
- **Photo Vision & Emotion Detection:** Attach images (`sendImageMessage`) and adapt HUD animations/tone (`CALM`, `CARING`, `HAPPY`, `SAD`, `ANGRY`).

### 🎙️ Hands-Free Wake Word & Built-In Offline Mode
- **Always-On Vosk Wake Word:** Responds to *"Rain"*, *"Ash"*, *"Baby"*, *"Bro"*, *"Hi"* from background or lock screen (`BaarishService`).
- **Built-In Offline Voice Overlay:** Automatically falls back to the bundled **Vosk offline speech model** when internet is off or Google STT fails—supporting instant offline calls, Speed Dial, timers, alarms, flashlight, volume/brightness, DND, hotspot, airplane mode, apps, math, NepTune, and memory recall.
- **Multilingual Indian Voice Support:** Supports English (India/Hinglish), Hindi, Telugu, Tamil, Kannada, Malayalam, Bengali, Urdu, and more.
- ### 🤖 Zero-Touch App & Screen Automation
Powered by **`BaarishAccessibilityService`** (app-aware UI tree, smart container labeling, `ACTION_CLICK` + gesture fallback, `scrollAndTap`, and typing):
- **WhatsApp Expert (`WhatsAppTools`):** Voice/video calls, messages, step-by-step **Status Upload**, Status view/like/reply, **Unread & Missed Calls Digest**, group chat summaries, in-chat search, current/live location sharing, saving unknown numbers from screen, muting groups, and message reactions.
- **Instagram Expert (`InstagramTools`):** Hands-free **Reels** (open/scroll/like/save/comment/share), **DMs** (inbox/read/reply), Stories, Feed, Search, Profiles, Follow, Notifications, and step-by-step uploads.
- **Gmail & LinkedIn (`OfficeTools`):** Read, unread filter, search, reply, draft, and send Gmail (with automatic Contact email lookup); open LinkedIn feed, notifications, DMs, search, and post/draft updates.
- **YouTube & NepTune (`AppAgentTools`):** Auto-play top YouTube results, pause/next, like, and **skip ads**; search & control **NepTune** music (`play`, `pause`, `next`, `shuffle`, `repeat`, `like`, `playlists`).
- **Google Maps & System Control (`SystemTools`):** Nearby search with ratings/distance readout, hands-free **Directions → Start**, Wi-Fi auto-connect, Bluetooth pairing, Brightness, Volume, Ringer/DND, Hotspot, Airplane Mode, Screen Timeout, Notifications summary, and Lock Screen.
- **Contacts & Speed Dial (`ContactTools`, `ReminderHelper`):** 1ms cached contact lookup with Indian phonetic aliases (*saab/sahb, mom/mother, dad/father, bhai*), Speed Dial (`"call speed dial 1"`), SIM calls with speakerphone, SMS, Calendar events, and scheduled reminders.

---

## 🏗️ Project Architecture (`com.baarish.assistant`)

| File | Role |
| :--- | :--- |
| `MainActivity.kt` | WebView HUD host, JS bridge, runtime & ✅/❌ Permissions Checklist wizard |
| `BaarishService.kt` | Foreground Vosk wake listener, floating overlay & offline Vosk command fallback |
| `BaarishAccessibilityService.kt` | Screen reader, smart card labeling, auto-scroll & gesture/click executor |
| `GeminiHelper.kt` | Multi-provider LLM loop, emotion detection, privacy rules & expert playbooks |
| `PhoneTools.kt` | Tool registry, Smart Tool Filtering, dispatcher & instant offline fallback |
| `MemoryBrain.kt` | SQLite TF-IDF memory, habit tracker, relationship learner & planner hints |
| `ContactTools.kt` | Cached contact matcher, phonetic aliases, SIM calling, SMS & app launcher |
| `WhatsAppTools.kt` | Full WhatsApp automation (calls, chats, digest, status upload/like, location) |
| `InstagramTools.kt` | Full Instagram automation (Reels, DMs, Stories, Search, Profile, Follow) |
| `OfficeTools.kt` | Gmail automation, LinkedIn wrapper, Notes, Math parser & Call Recorder |
| `SystemTools.kt` | Google Maps, Wi-Fi, Bluetooth, Brightness, Volume, DND, Hotspot & Lock Screen |
| `AppAgentTools.kt` | YouTube Pro, LinkedIn Pro & NepTune music automation |
| `CalendarTools.kt` / `ReminderHelper.kt` / `NetTools.kt` | Calendar CRUD, Speed Dial, timed reminders, live web search & weather |

---

## ⚙️ Permissions & Setup
1. Install the APK and tap **Settings → Lock-Screen, Battery & Permissions**.
2. Enable **Battery Unrestricted**, **Display Over Other Apps**, **Modify System Settings**, **Do Not Disturb Access**, **Lock-Screen Full-Screen Wake**, and runtime permissions (Mic, Contacts, Phone, SMS, Calendar).
3. In **App Info** (for Android 14–16 / HyperOS / MIUI), tap **⋮ → Allow restricted settings** (and enable **Autostart** if present), then turn ON **Finger Screen Control** in Accessibility Settings.
4. Open **AI Brain & Sign-In** to connect your Gemini, Groq, OpenRouter, or OpenAI key (or use voice/chat directly in **Offline Mode**).

---

*Built with ❤️ by **Ashfaq**.*
