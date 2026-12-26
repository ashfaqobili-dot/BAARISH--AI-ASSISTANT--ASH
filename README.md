# 🌧️🌧️🌸 BAARISH & ASH AI — Autonomous Android Companion

> **Intelligence Beyond Imagination** • Created by **ashfaq**

**BAARISH AI** is a custom, hands-free native Android AI assistant and autonomous phone agent built in **Kotlin + WebView Hybrid UI**. It combines Siri-style background wake-up, multi-model AI intelligence, an MCU JARVIS-style Sci-Fi HUD, and full phone automation.

---

## ✨ Key Features

### 👩‍💻 Dual Holographic Personas (`Baarish` & `Ash`)
* **👩 Female (`Baarish`):** Warm, affectionate, emotionally supportive close-friend persona.
* **🤵 Male (`Ash`):** Sharp, witty, loyal Tony Stark JARVIS-style AI partner.
* **MCU Sci-Fi HUD & Emotion Aura:** Rotating holographic reticle rings, live telemetry, emotion-colored glows (`Angry`, `Sad`, `Happy`, `Caring`), gesture badges, word-synced voice rings, and **background blur while thinking**.
* **Cute Animated Login (`connect.html`):** Interactive companion blobs that watch your typing, look away when your API key is hidden, and peek when revealed.
* **Typed & Voice Replies:** Always replies in both text and spoken voice, with real-time **Barge-In interruption** (speak over or tap to interrupt mid-sentence!).

### 🎙️ Custom Wake Words & Personalized Greetings
* **Offline Wake Words (Vosk):** Listens for **`"Rain"`**, **`"Ash"`**, **`"Baby"`**, **`"Bro"`**, **`"Hi"`**, and **`"Hey Baarish"`**, lighting up screen edges like Gemini (`EdgeGlowView`).
* **Name-Based Greetings:** Personalized greetings for **Ashfaq** (*"darling"*, *"बोलिए जान"*, *"చెప్పు బంగారం"*), and polite time-based greetings (*"Good morning / evening [Name]"*) for everyone else.
* **12+ Languages:** Auto-detects and speaks back in **English (India/Hinglish), Hindi, Telugu, Tamil, Kannada, Malayalam, Bengali, Urdu, US/UK English, Spanish, and French**.

### 🤖 Autonomous Phone, App & Executive Agent
* **WhatsApp & Contacts:** Fuzzy Indian contact search (handles emojis & spelling variations), save contacts, SIM & WhatsApp voice/video calls, **Loudspeaker** calling, **Speed Dial** in Settings, WhatsApp messages, and viewing/liking/commenting on WhatsApp Status.
* **Emergency Assistant:** Asks about the situation and calls **`100`**, **`108`**, or **`112`**.
* **LinkedIn, Gmail, Calendar & Notes:** Checks LinkedIn notifications/messages and drafts/posts; reads Gmail Inbox & Spam and writes/drafts/sends emails; lists, adds, edits, and deletes Google Calendar events; polishes grammar and saves notes in your Notes app.
* **Timed Voice Reminders:** Schedules exact reminders to call, message, or complete tasks—pops up at the scheduled time and asks if you want to execute it now.
* **Hardware & System:** Precision math calculator, Google Maps & food suggestions, file deletion helper, call recording helper, **Brightness ±10%**, **Volume ±5**, **Vibrate / Silent / Sound**, **Bluetooth** (turns on, lists devices, connects by name), **Hotspot**, **Airplane Mode**, **Wi-Fi**, **DND**, **Lock Screen**, **Notification Reader**, **App Awake Timer (`1/2/5/10m`)**, and **Phone Display Sleep Timer**.

### 🧠 On-Device ML Memory & Privacy
* **Local SQLite + TF-IDF Memory (`MemoryBrain`):** Extracts facts & moods automatically, learns time-of-day habits, and retrieves relevant context via TF-IDF cosine similarity.
* **Privacy & Identity Rules:** Keeps source/coding details private (*"It's private, ask Ashfaq."*) and answers creator & purpose questions cleanly.

---

## 🛠️ Tech Stack
* **Kotlin** (`minSdk 26`, `targetSdk 35`) • **Vosk Android** (`0.3.75`) • **Android `AccessibilityService` & `AudioRecord` + `AcousticEchoCanceler`** • **SQLite + TF-IDF ML** • **HTML5/CSS3/Canvas WebView Bridge** • **GitHub Actions CI/CD**

---

## 📲 Installation
Download **`Baarish-AI.apk`** from **Releases**, install it, grant permissions under **Settings → Lock-Screen, Battery & Permissions**, enable **Baarish Screen Control** in Accessibility, and save **`Ashfaq`** in **Profile**!
