import base64
import ctypes
import hashlib
import http.server
import io
import json
import os
import platform
import re
import secrets
import subprocess
import threading
import time
import urllib.parse
import webbrowser
from datetime import datetime
from pathlib import Path

import mss
import requests
from PIL import Image

try:
    from pypdf import PdfReader
except Exception:
    PdfReader = None

try:
    from pynput.keyboard import Controller as KbCtrl, Key as KbKey
except Exception:
    KbCtrl = None
    KbKey = None

CONFIG_PATH = Path.home() / ".baarish_desktop_config.json"
REMINDERS_PATH = Path.home() / ".baarish_pc_reminders.json"

DEFAULT_MODELS = {
    "gemini": "gemini-2.5-flash",
    "nvidia": "meta/llama-3.3-70b-instruct",
    "openai": "gpt-4o-mini",
    "claude": "claude-sonnet-4-20250514",
    "groq": "llama-3.3-70b-versatile",
    "openrouter": "openrouter/free",
}


class BaarishBrain:
    def __init__(self):
        self.cfg = self._load_cfg()
        self.history = []
        self.last_screen_b64 = None
        self.last_screen_ts = 0.0
        self.last_window = ""
        self.pdf_name = ""
        self.pdf_text = ""

    def _load_cfg(self):
        base = {
            "provider": "gemini",
            "models": dict(DEFAULT_MODELS),
            "keys": {},
            "screen_consent": False,
            "voice_out": True,
            "wake_on": False,
            "user_name": "Ashfaq",
        }
        if CONFIG_PATH.exists():
            try:
                base.update(json.loads(CONFIG_PATH.read_text(encoding="utf-8")))
            except Exception:
                pass
        return base

    def save_cfg(self):
        CONFIG_PATH.write_text(json.dumps(self.cfg, indent=2), encoding="utf-8")

    def clear_history(self):
        self.history = []
        self.last_screen_b64 = None
        self.last_screen_ts = 0.0

    def load_pdf(self, file_path: str) -> str:
        if PdfReader is None:
            return "Install pypdf first (pip install pypdf)."
        try:
            reader = PdfReader(file_path)
            chunks = []
            for i, page in enumerate(reader.pages[:25], start=1):
                txt = (page.extract_text() or "").strip()
                if txt:
                    chunks.append(f"[Page {i}]\n{txt}")
            self.pdf_name = Path(file_path).name
            self.pdf_text = "\n\n".join(chunks)[:14000]
            return f"Loaded PDF '{self.pdf_name}' ({len(reader.pages)} pages)."
        except Exception as e:
            return f"Could not read PDF: {e}"

    def capture_screen_b64(self) -> str | None:
        if not self.cfg.get("screen_consent", False):
            return None
        try:
            with mss.mss() as sct:
                mon = sct.monitors[1] if len(sct.monitors) > 1 else sct.monitors[0]
                shot = sct.grab(mon)
                img = Image.frombytes("RGB", shot.size, shot.bgra, "raw", "BGRX")
                img.thumbnail((1280, 1280))
                buf = io.BytesIO()
                img.save(buf, format="JPEG", quality=75)
                b64 = base64.b64encode(buf.getvalue()).decode("ascii")
                self.last_screen_b64 = b64
                self.last_screen_ts = time.time()
                return b64
        except Exception:
            return None
            def _tap_key(self, key_name: str, count: int = 1) -> bool:
        if KbCtrl is None or KbKey is None or not hasattr(KbKey, key_name):
            return False
        kb = KbCtrl()
        k = getattr(KbKey, key_name)
        for _ in range(count):
            kb.press(k)
            kb.release(k)
        return True

    def _open_pc_app(self, app_name: str) -> str:
        n = app_name.strip().lower()
        sys_name = platform.system()
        if n in ("youtube", "yt"):
            webbrowser.open("https://www.youtube.com")
            return "Opened YouTube."
        if n in ("gmail", "mail"):
            webbrowser.open("https://mail.google.com")
            return "Opened Gmail."
        if n in ("whatsapp",):
            webbrowser.open("https://web.whatsapp.com")
            return "Opened WhatsApp Web."
        try:
            if sys_name == "Windows":
                aliases = {
                    "spotify": "spotify:", "chrome": "chrome", "notepad": "notepad",
                    "calculator": "calc", "calc": "calc", "vscode": "code",
                    "explorer": "explorer", "files": "explorer", "settings": "ms-settings:",
                }
                cmd = aliases.get(n, n)
                os.startfile(cmd) if ":" in cmd else subprocess.Popen(["cmd", "/c", "start", "", cmd], shell=False)
            elif sys_name == "Darwin":
                subprocess.Popen(["open", "-a", app_name.strip()])
            else:
                subprocess.Popen([n])
            return f"Opened {app_name.strip()}."
        except Exception as e:
            return f"Could not open {app_name}: {e}"

    def _play_spotify(self, query: str) -> str:
        q = query.strip()
        if q:
            webbrowser.open(f"spotify:search:{urllib.parse.quote(q)}")
            time.sleep(1.8)
            self._tap_key("media_play_pause", 1)
            return f"Opened Spotify for '{q}'."
        self._open_pc_app("spotify")
        time.sleep(1.2)
        self._tap_key("media_play_pause", 1)
        return "Opened Spotify and toggled playback."

    def _lock_pc(self) -> str:
        sys_name = platform.system()
        try:
            if sys_name == "Windows":
                ctypes.windll.user32.LockWorkStation()
            elif sys_name == "Darwin":
                subprocess.Popen(["pmset", "displaysleepnow"])
            else:
                subprocess.Popen(["loginctl", "lock-session"])
            return "PC locked."
        except Exception as e:
            return f"Could not lock PC: {e}"

    def _add_reminder(self, mins: int, text: str) -> str:
        items = self._load_reminders()
        due = time.time() + max(1, mins) * 60
        items.append({"due": due, "text": text.strip() or "Reminder"})
        REMINDERS_PATH.write_text(json.dumps(items), encoding="utf-8")
        return f"Reminder set in {mins} min(s): {text.strip()}."

    def _load_reminders(self) -> list:
        if REMINDERS_PATH.exists():
            try:
                return json.loads(REMINDERS_PATH.read_text(encoding="utf-8"))
            except Exception:
                pass
        return []

    def check_due_reminders(self) -> list[str]:
        items = self._load_reminders()
        if not items:
            return []
        now = time.time()
        due = [x["text"] for x in items if x.get("due", 0) <= now]
        if due:
            left = [x for x in items if x.get("due", 0) > now]
            REMINDERS_PATH.write_text(json.dumps(left), encoding="utf-8")
        return due

    def _briefing(self) -> str:
        now = datetime.now().strftime("%A, %d %b %Y, %I:%M %p")
        weather = ""
        try:
            weather = requests.get("https://wttr.in/?format=3", timeout=3).text.strip()
        except Exception:
            pass
        rems = [x["text"] for x in self._load_reminders()]
        parts = [f"Now: {now}."]
        if weather:
            parts.append(f"Weather: {weather}.")
        if rems:
            parts.append(f"Reminders: {', '.join(rems[:5])}.")
        return " ".join(parts)
        def try_pc_action(self, raw_text: str) -> str | None:
        q = raw_text.strip().lower()
        if any(x in q for x in ("volume up", "volume badhao", "increase volume", "raise volume")):
            return "Volume increased." if self._tap_key("media_volume_up", 5) else "Volume key unavailable."
        if any(x in q for x in ("volume down", "volume kam", "decrease volume", "lower volume")):
            return "Volume decreased." if self._tap_key("media_volume_down", 5) else "Volume key unavailable."
        if q in ("mute", "mute volume", "unmute"):
            return "Toggled mute." if self._tap_key("media_volume_mute", 1) else "Mute key unavailable."
        if any(x in q for x in ("lock pc", "lock computer", "lock laptop", "pc lock karo", "lock screen")):
            return self._lock_pc()
        if q in ("pause music", "pause song", "play music", "resume music"):
            return "Toggled playback." if self._tap_key("media_play_pause", 1) else "Media key unavailable."
        if q in ("next song", "next track", "skip song"):
            return "Next track." if self._tap_key("media_next", 1) else "Media key unavailable."
        if q in ("previous song", "prev song"):
            return "Previous track." if self._tap_key("media_previous", 1) else "Media key unavailable."
        if "morning briefing" in q or "daily briefing" in q:
            return self._briefing()
        m_rem = re.search(r"remind(?:er)?(?: me)? (?:in )?(\d+)\s*(?:min|mins|minute|minutes)\s*(?:to|for)?\s*(.+)", q)
        if m_rem:
            return self._add_reminder(int(m_rem.group(1)), m_rem.group(2))
        m_spot = re.search(r"play (.+?) on spotify", q)
        if m_spot:
            return self._play_spotify(m_spot.group(1))
        if q.startswith("open spotify") or "spotify kholo" in q:
            return self._play_spotify("")
        if (q.startswith("open ") or q.startswith("launch ")) and " and " not in q:
            return self._open_pc_app(q.replace("open ", "", 1).replace("launch ", "", 1))
        return None

    def _exec_ai_tags(self, reply: str) -> str:
        def repl(m):
            cmd = m.group(1).strip()
            parts = cmd.split(":", 2)
            op = parts[0].lower()
            arg = parts[1] if len(parts) > 1 else ""
            arg2 = parts[2] if len(parts) > 2 else ""
            if op == "open_app":
                return self._open_pc_app(arg)
            if op == "spotify":
                return self._play_spotify(arg)
            if op == "volume":
                key = {"up": "media_volume_up", "down": "media_volume_down"}.get(arg, "media_volume_mute")
                self._tap_key(key, 5 if arg in ("up", "down") else 1)
                return ""
            if op == "media":
                key = {"next": "media_next", "prev": "media_previous"}.get(arg, "media_play_pause")
                self._tap_key(key, 1)
                return ""
            if op == "lock":
                return self._lock_pc()
            if op == "reminder":
                return self._add_reminder(int(arg) if arg.isdigit() else 10, arg2 or "Reminder")
            if op == "briefing":
                return self._briefing()
            return ""
        cleaned = re.sub(r"\[\[PC:([^\]]+)\]\]", repl, reply).strip()
        return cleaned or "Done."
        def _needs_screen(self, user_text: str) -> bool:
        q = user_text.lower()
        cues = [
            "on screen", "my screen", "this screen", "looking at", "current tab", "website", "screen pe",
            "should i buy", "which is better", "worth the price", "worth buying", "compare",
            "product", "discount", "rating", "review", "price", "amazon", "flipkart",
            "this pdf", "this document", "this question", "solve this", "explain this", "what is this",
        ]
        return any(c in q for c in cues)

    def _system_prompt(self, active_window: str) -> str:
        name = self.cfg.get("user_name", "User")
        pdf_part = f"\nLOADED PDF ({self.pdf_name}):\n{self.pdf_text[:6000]}" if self.pdf_text else ""
        win_part = f"Active laptop window: {active_window}" if active_window else "Active laptop window: unknown"
        return (
            f"You are Baarish AI, a fast, intelligent laptop companion for {name}.\n"
            f"CONTEXT: {win_part}.\n"
            "PC ACTION TAGS (output inside reply ONLY when user asks for a PC action):\n"
            "[[PC:open_app:name]] | [[PC:spotify:song_or_empty]] | [[PC:volume:up|down|mute]] | "
            "[[PC:media:play|pause|next|prev]] | [[PC:lock]] | [[PC:reminder:mins:text]] | [[PC:briefing]]\n"
            "CAPABILITIES & RULES:\n"
            "1. Screen Awareness: If a screenshot is attached, analyze websites, tabs, Excel/docs, images & text accurately.\n"
            "2. Shopping Assistant: Compare prices, ratings, reviews, discounts & specs honestly for 'Should I buy this?', 'Which is better?', etc.\n"
            "3. PDF & Study Intelligence: Explain selected/visible questions step by step (math, coding, engineering, exam-ready).\n"
            "4. Context-Aware: Remember prior conversation & screen context for follow-ups.\n"
            "5. Never claim you saw the screen if no screenshot/PDF was provided."
            f"{pdf_part}"
        )

    def ask(self, user_text: str, active_window: str = "", force_screen: bool = False) -> str:
        if not force_screen:
            quick = self.try_pc_action(user_text)
            if quick is not None:
                return quick

        prov = self.cfg.get("provider", "gemini")
        model = self.cfg.get("models", {}).get(prov, DEFAULT_MODELS.get(prov, ""))
        key = self.cfg.get("keys", {}).get(prov, "").strip()
        if not key:
            return f"Please add your {prov.upper()} API key in Settings."

        img_b64 = None
        if self.cfg.get("screen_consent", False):
            if force_screen or self._needs_screen(user_text):
                img_b64 = self.capture_screen_b64()
            elif self.last_screen_b64 and (time.time() - self.last_screen_ts < 120) and active_window == self.last_window:
                img_b64 = self.last_screen_b64
        self.last_window = active_window

        self.history.append({"role": "user", "text": user_text, "img": img_b64})
        self.history = self.history[-12:]
        try:
            if prov == "gemini":
                reply = self._call_gemini(key, model, active_window)
            elif prov == "claude":
                reply = self._call_claude(key, model, active_window)
            else:
                reply = self._call_openai_compat(prov, key, model, active_window)
            reply = self._exec_ai_tags(reply)
            self.history[-1]["img"] = None
            self.history.append({"role": "assistant", "text": reply, "img": None})
            return reply
        except Exception as e:
            self.history.pop()
            return f"AI error ({prov}): {e}"
            def _call_gemini(self, key: str, model: str, active_window: str) -> str:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={key}"
        contents = []
        for m in self.history:
            parts = [{"text": m["text"]}]
            if m.get("img"):
                parts.append({"inline_data": {"mime_type": "image/jpeg", "data": m["img"]}})
            contents.append({"role": "model" if m["role"] == "assistant" else "user", "parts": parts})
        payload = {
            "system_instruction": {"parts": [{"text": self._system_prompt(active_window)}]},
            "contents": contents,
            "generationConfig": {"maxOutputTokens": 900},
        }
        r = requests.post(url, json=payload, timeout=25).json()
        if "error" in r:
            raise RuntimeError(r["error"].get("message", "Gemini error"))
        return "".join(p.get("text", "") for p in r["candidates"][0]["content"]["parts"]).strip()

    def _call_claude(self, key: str, model: str, active_window: str) -> str:
        msgs = []
        for m in self.history:
            if m.get("img"):
                content = [
                    {"type": "image", "source": {"type": "base64", "media_type": "image/jpeg", "data": m["img"]}},
                    {"type": "text", "text": m["text"]},
                ]
            else:
                content = m["text"]
            msgs.append({"role": m["role"], "content": content})
        headers = {"x-api-key": key, "anthropic-version": "2023-06-01"}
        payload = {"model": model, "max_tokens": 900, "system": self._system_prompt(active_window), "messages": msgs}
        r = requests.post("https://api.anthropic.com/v1/messages", headers=headers, json=payload, timeout=25).json()
        if "error" in r:
            raise RuntimeError(r["error"].get("message", "Claude error"))
        return " ".join(b.get("text", "") for b in r.get("content", []) if b.get("type") == "text").strip()

    def _call_openai_compat(self, prov: str, key: str, model: str, active_window: str) -> str:
        ep = {
            "groq": "https://api.groq.com/openai/v1/chat/completions",
            "nvidia": "https://integrate.api.nvidia.com/v1/chat/completions",
            "openrouter": "https://openrouter.ai/api/v1/chat/completions",
        }.get(prov, "https://api.openai.com/v1/chat/completions")
        msgs = [{"role": "system", "content": self._system_prompt(active_window)}]
        for m in self.history:
            if m.get("img") and prov not in ("groq", "nvidia"):
                content = [
                    {"type": "text", "text": m["text"]},
                    {"type": "image_url", "image_url": {"url": f"data:image/jpeg;base64,{m['img']}"}},
                ]
            else:
                content = m["text"]
            msgs.append({"role": m["role"], "content": content})
        headers = {"Authorization": f"Bearer {key}"}
        if prov == "openrouter":
            headers["HTTP-Referer"] = "https://github.com/ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH"
            headers["X-Title"] = "Baarish Desktop"
        r = requests.post(ep, headers=headers, json={"model": model, "messages": msgs, "max_tokens": 900}, timeout=25).json()
        if "error" in r:
            raise RuntimeError(r["error"].get("message", f"{prov} error"))
        return (r["choices"][0]["message"]["content"] or "").strip()
            
        
        
            
