# 🌧️🌧️🌧️❤️🌸 BAARISH AI — Personal Voice Companion & Autonomous Android Agent

> **Intelligence Beyond Imagination** • Created by **Ashfaq**

**BAARISH AI** is a custom, completely hands-free native Android AI assistant and autonomous phone agent built in **Kotlin + WebView Hybrid UI**. Designed to feel like talking to a real, caring companion while giving you full voice-driven control over your phone—combining Siri-style wake convenience, Gemini/ChatGPT intelligence, and Iron Man JARVIS-level automation.

---

## ✨ What Makes BAARISH AI Unique

### 👩‍💻 Animated Lip-Syncing Anime Companion (No Globe!)
* **Custom Indian Anime Avatar:** Floats seamlessly both inside the app and as a transparent pop-up overlay over any app when woken in the background.
* **Real-Time Word-by-Word Lip Sync:** Uses Android's native `UtteranceProgressListener.onRangeStart` word tracker so her lips and mouth open and close in real-time sync with every spoken word, paired with natural eye blinking and gentle breathing animations.
* **Gemini-Style Screen Edge Lighting:** Lights up all four edges of your phone screen with a smooth, non-touchable neon cyan/blue/pink/violet glow whenever she wakes up.

### 🎙️ Custom Hands-Free Wake Words & Greetings
* **Offline Wake Detection:** Uses **Vosk (`vosk-model-small-en-in-0.4`)** inside a persistent background Foreground Service to listen offline for **`"Rain"`**, **`"Hey Rain"`**, **`"Baby"`**, **`"Bro"`**, **`"Hi"`**, and **`"Hey Baarish"`** (with whole-word protection against false triggers and live notification diagnostics).
* **Locked-Screen Wake-Up:** Wakes locked black screens via `WakeLock` + `FullScreenIntent` directly into Voice Mode.
* **Personalized Time & Language Greetings:**
  * **English:** *"Good morning / afternoon / evening sir"* (Male) or *"Good morning / afternoon / evening, tell me darling"* (Female)
  * **Hindi:** *"बोलिए जान"* (Female) / *"बोलिए जी"* (Male)
  * **Telugu:** *"చెప్పు బంగారం"* (`Cheppu bangaram`)

### ❤️ Human-Like Emotional Supporter & Dual Personalities
* **👩 Female Mode (`Baarish`):** Warm, affectionate, emotionally intelligent best friend. Never uses robotic *"As an AI..."* phrases—listens gently, validates feelings, and automatically softens and slows her voice pace when comforting you.
* **🤵 Male Mode (`Jarvis`):** Sharp, witty, loyal Tony Stark JARVIS-style AI partner.
* **Long-Term Memory Vault:** Quietly saves important feelings, friends, birthdays, and preferences across days using `save_memory`.
* **12+ Languages & Auto-Match Voice:** Understands and automatically switches spoken voice script across **English (India/Hinglish), Hindi, Telugu, Tamil, Kannada, Malayalam, Bengali, Urdu, US/UK English, Spanish, and French**.

### 🤖 Full Finger & Phone Automation
* **Autonomous Screen Control (`BaarishAccessibilityService`):** Opens YouTube (with search), Gmail, WhatsApp, or any installed app; reads numbered buttons, switches, input fields, and unlabeled icons with `(x%, y%)` coordinates; taps by ID, text, or coordinates; long-presses, double-taps, types with auto-Enter/Search, swipes, scrolls, takes screenshots, and pulls down Notifications / Quick Settings.
* **Calls, Loudspeaker & Messaging:** Dials contacts or raw phone numbers (`dial_number`), turns on **Speakerphone / Loudspeaker** automatically on request (*"Wife ko call karo loudspeaker mein"*), sends SMS, sends WhatsApp messages (auto-tapping Send when Accessibility is ON), and composes emails.
* **Everyday & Live Tools:** Sets alarms & timers, toggles flashlight, controls music playback (`play/pause/next/previous`), checks live time/date/battery, fetches live city weather (`Open-Meteo`), searches live web facts, and analyzes Gallery photos (`📷` Photo Vision).
* **Offline Identity:** Answers *"I was created by Ashfaq Bro!"* both online and completely offline.

### 🔌 Multi-Provider AI & Automatic Failover
* **Connect Any Brain (`ConnectActivity`):** Supports **Google AI (Gemini)**, **ChatGPT (OpenAI)**, **OpenRouter (1-Tap OAuth PKCE Sign-In)**, and **Groq (`llama-3.3-70b-versatile`)**.
* **Zero-Failure Backup:** If a model hits high demand (`503` / `429`), Baarish automatically fails over across free Gemini models (`gemini-3.5-flash-lite` → `gemini-helium` → `gemini-3.8-flash` → `gemini-3.6-flash`), backup provider keys, and instant on-device command execution.

### 🎨 Flagship Pro UI/UX
* Glassmorphism dark & light themes, animated neon pill toggle switches, custom voice cards, glowing speed slider, real-time audio waveforms, Markdown & code blocks, **Play / Copy / Retry**, 8 Explore AI modes, and persistent local Conversation History.

---

## 🛠️ Tech Stack
* **Language:** Kotlin (`minSdk 26`, `targetSdk 35`)
* **Wake Word:** Vosk Android (`0.3.75`) — Indian English offline model
* **Speech & Voice:** Android `SpeechRecognizer` + `TextToSpeech` (with `onRangeStart` lip-sync & script auto-detection)
* **Frontend UI:** Android `WebView` + `@JavascriptInterface` Bridge (HTML5, CSS3 Glassmorphism, Canvas 2D, Dynamic SVG)
* **Automation:** Android `AccessibilityService` (`GestureDescription` + Node Tree Inspector)
* **CI/CD:** GitHub Actions (`gradle assembleDebug` + automated direct APK Releases)

---

## 📲 Installation & Setup (Android 14–16)
1. Download the latest **`Baarish-AI.apk`** directly from the **Releases** section of this repository and install it.
2. Open **Baarish** and connect an API key under **Settings → AI Brain & Sign-In** (**Google AI Studio**, **Groq**, **OpenRouter 1-Tap Sign-In**, or **ChatGPT**).
3. Open **Settings → Lock-Screen, Battery & SMS** and enable:
   * **Unrestricted** battery usage
   * **Allow display over other apps**
   * **Allow full-screen notifications** *(for waking locked screens)*
   * **App Info → 3 dots (top-right) → Allow restricted settings** *(required on Android 15/16 for SMS & Accessibility)*
4. Open **Settings → Finger Screen Control** and turn **ON** **Baarish Screen Control**.
5. *(Recommended for Hindi/Telugu)* Download Hindi/Telugu voice data in **Phone Settings → Text-to-speech output → Google Speech Services**.
6. Toggle **Hands-Free Wake Word** ON and just say **`"Rain"`**, **`"Baby"`**, **`"Bro"`**, or **`"Hi"`**!

---

## 👨‍💻 Creator
Designed, customized, and built by **Ashfaq**.
