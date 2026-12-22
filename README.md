# 🌧️ BAARISH AI — Next-Generation Android AI Assistant

> **Intelligence Beyond Imagination** • Built by **Ashfaq**

**BAARISH AI** is a custom, hands-free native Android AI assistant and autonomous phone agent built in **Kotlin + WebView Hybrid UI**—combining the voice wake-up convenience of Siri, the intelligence of Gemini & ChatGPT, and Jarvis-style phone automation.

---

## ✨ Key Features

### 🎙️ Custom Wake-Word & Background Mode
* **Offline Wake Words:** Listens continuously in the background using **Vosk (`vosk-model-small-en-in-0.4`)** for **`"Rain"`**, **`"Hey Rain"`**, and **`"Hey Baarish"`** (with zero cloud audio recording until triggered).
* **Unlocked Pop-Up Overlay:** Displays a sleek Siri-style floating bottom card over your active app without interrupting what you're doing.
* **Locked Screen Wake-Up:** Lights up a locked screen (`WakeLock` + `FullScreenIntent`) into Full-Screen Voice Mode.
* **Hindi, Hinglish & English:** Understands natural Indian English, Hindi, and Hinglish commands (e.g., *"Wife ko call karo loudspeaker mein"*).

### 🔮 Futuristic 2030 Crystal Orb UI
* **Holographic Companion Orb:** Interactive crystal-glass orb featuring an animated holographic companion avatar with orbiting cyan, pink, and gold energy rings and sparkles.
* **Full-Screen Voice Mode:** Real-time animated audio waveforms with *Listening*, *Thinking*, and *Speaking* states, Mute, and End controls.
* **Rich Chat Interface:** Glassmorphism dark/light themes, Markdown & code formatting, **Play (`🔊`)**, **Copy**, **Retry**, **Explore AI** shortcuts, and persistent local **Conversation History**.

### 🗣️ Dual AI Voices & Personalities (₹0 Free Neural TTS)
Powered by Google's free **`gemini-3.8-flash-lite-tts`** (with automatic offline Android TTS fallback):
* **👩 Female Mode (`Baarish` — `Aoede`):** Warm, empathetic, emotionally supportive female companion.
* **🤵 Male Mode (`Jarvis` — `Charon`):** Calm, witty, composed Iron-Man-style AI butler.

### 🔌 Multi-Provider AI Connect (`ConnectActivity`)
Switch models anytime from Settings:
* **Google AI (Gemini):** `gemini-3.5-flash-lite`, `gemini-3.8-flash`
* **OpenRouter (1-Tap OAuth PKCE Sign-In):** Free models, Claude, ChatGPT, DeepSeek
* **ChatGPT (OpenAI):** `gpt-4o-mini`, `gpt-4.1-mini`, `gpt-5-mini`
* **Groq:** Ultra-fast Llama models

### 🤖 Autonomous Phone & Finger Control
* **Live Internet & Weather:** Real-time `web_search` (Google Search grounding / DuckDuckGo / Wikipedia) and live city weather (`Open-Meteo`).
* **Photo Vision (`📷`):** Attach photos from your Gallery for instant AI analysis.
* **Calls, SMS, WhatsApp & Email:** Dial contacts (including **Speakerphone/Loudspeaker** mode), send SMS, open pre-filled WhatsApp chats, and compose emails—with voice confirmation before sending.
* **Hardware Controls:** Set alarms & timers, toggle flashlight, control music playback (`play/pause/next/previous`), and check exact time, date, & battery percentage.
* **Accessibility Finger Agent (`BaarishAccessibilityService`):** Opens YouTube (with search), Gmail, or any installed app; reads numbered UI elements with `(x%, y%)` coordinates; clicks buttons/icons by ID, text, or coordinates; long-presses, double-taps, types with auto-Enter/Search, swipes, scrolls, takes screenshots, and opens Notifications / Quick Settings.
* **Offline Creator Identity:** Works both online and offline.

---

## 🛠️ Tech Stack
* **Language:** Kotlin (`minSdk 26`, `targetSdk 35`)
* **Wake Word:** Vosk Android (`0.3.75`) — Indian English offline model
* **Speech & Voice:** Android `SpeechRecognizer`, `gemini-3.8-flash-lite-tts`, Android `TextToSpeech`
* **UI Engine:** Android `WebView` + Native `@JavascriptInterface` Bridge (HTML5, CSS3 Glassmorphism, Canvas 2D, SMIL SVG)
* **Automation:** Android `AccessibilityService` (`GestureDescription` + Node Tree Inspector)
* **CI/CD:** GitHub Actions (`gradle assembleDebug` + automated GitHub Releases)

---

## 📲 Installation & Setup (Android 14–16)
1. Download the latest **`Baarish-AI.apk`** from the **Releases** section of this repository and install it.
2. Open **Baarish** and connect your AI model (**Google AI Studio**, **OpenRouter 1-Tap Sign-In**, **ChatGPT**, or **Groq**).
3. Open **Settings → 🔧 Fix Lock-Screen / Battery / SMS** and enable:
   * **Unrestricted** battery usage
   * **Allow display over other apps**
   * **Allow full-screen notifications** (for waking locked screens)
   * **App Info → 3 dots (top-right) → Allow restricted settings** *(required on Android 15/16 for SMS & Accessibility)*
4. Open **Settings → 🤖 Enable Finger Control** and turn **ON** **Baarish Screen Control**.
5. Toggle **Hey Rain: ON** at the top-right and start talking!

---

## 👨‍💻 Creator
Created and customized by **Ashfaq**.
