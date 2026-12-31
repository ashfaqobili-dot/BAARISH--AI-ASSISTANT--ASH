import base64
import hashlib
import http.server
import io
import json
import secrets
import threading
import time
import urllib.parse
import webbrowser
from pathlib import Path

import mss
import requests
from PIL import Image

try:
    from pypdf import PdfReader
except Exception:
    PdfReader = None

CONFIG_PATH = Path.home() / ".baarish_desktop_config.json"

DEFAULT_MODELS = {
    "gemini": "gemini-2.5-flash",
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
            "user_name": "Ashfaq",
        }
        if CONFIG_PATH.exists():
            try:
                saved = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
                base.update(saved)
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

    def _needs_screen(self, user_text: str) -> bool:
        q = user_text.lower()
        cues = [
            "on screen", "my screen", "this screen", "looking at", "current tab", "website",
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
            f"You are Baarish AI, an intelligent, fast, friendly laptop companion for {name}.\n"
            f"CONTEXT: {win_part}.\n"
            "CAPABILITIES & RULES:\n"
            "1. Screen Awareness: If a screenshot is attached, analyze websites, tabs, apps, images & text accurately.\n"
            "2. Shopping Assistant: Compare prices, ratings, reviews, discounts & specs honestly. Answer 'Should I buy this?', 'Which is better?', 'Is this worth the price?' with clear pros/cons and best-value recommendation.\n"
            "3. PDF & Study Intelligence: Explain selected or visible questions step by step (math, programming, engineering, etc.) with simple, exam-ready clarity.\n"
            "4. Context-Aware: Remember prior conversation & screen context for follow-up questions.\n"
            "5. Never claim you captured the screen if no screenshot/PDF text was provided; tell the user to enable Screen Sight if needed."
            f"{pdf_part}"
        )

    def ask(self, user_text: str, active_window: str = "", force_screen: bool = False) -> str:
        prov = self.cfg.get("provider", "gemini")
        model = self.cfg.get("models", {}).get(prov, DEFAULT_MODELS.get(prov, ""))
        key = self.cfg.get("keys", {}).get(prov, "").strip()
        if not key:
            return f"Please connect your {prov.upper()} API key (or 1-Tap OpenRouter Sign-In) in Settings."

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
            "openrouter": "https://openrouter.ai/api/v1/chat/completions",
        }.get(prov, "https://api.openai.com/v1/chat/completions")
        msgs = [{"role": "system", "content": self._system_prompt(active_window)}]
        for m in self.history:
            if m.get("img") and prov != "groq":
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

    def start_openrouter_oauth(self, on_done):
        verifier = base64.urlsafe_b64encode(secrets.token_bytes(32)).decode().rstrip("=")
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
        holder = {"code": None}

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                parsed = urllib.parse.urlparse(self.path)
                qs = urllib.parse.parse_qs(parsed.query)
                if "code" in qs:
                    holder["code"] = qs["code"][0]
                    self.send_response(200)
                    self.send_header("Content-Type", "text/html")
                    self.end_headers()
                    self.wfile.write(b"<html><body style='background:#0f172a;color:#e2e8f0;font-family:sans-serif;text-align:center;padding:40px;'><h2>Connected to Baarish Desktop!</h2><p>You can close this tab.</p></body></html>")
                else:
                    self.send_response(404); self.end_headers()
            def log_message(self, *args):
                pass

        def worker():
            try:
                srv = http.server.HTTPServer(("127.0.0.1", 0), Handler)
                srv.timeout = 120
                port = srv.server_address[1]
                cb = urllib.parse.quote(f"http://127.0.0.1:{port}/callback", safe="")
                webbrowser.open(f"https://openrouter.ai/auth?callback_url={cb}&code_challenge={challenge}&code_challenge_method=S256")
                deadline = time.time() + 120
                while holder["code"] is None and time.time() < deadline:
                    srv.handle_request()
                srv.server_close()
                if not holder["code"]:
                    on_done(False, "Sign-in timed out.")
                    return
                res = requests.post("https://openrouter.ai/api/v1/auth/keys", json={"code": holder["code"], "code_verifier": verifier, "code_challenge_method": "S256"}, timeout=15).json()
                k = res.get("key", "")
                if k:
                    self.cfg["provider"] = "openrouter"
                    self.cfg.setdefault("keys", {})["openrouter"] = k
                    self.cfg.setdefault("models", {})["openrouter"] = "openrouter/free"
                    self.save_cfg()
                    on_done(True, "Signed in with OpenRouter!")
                else:
                    on_done(False, "Could not retrieve key.")
            except Exception as e:
                on_done(False, str(e))

        threading.Thread(target=worker, daemon=True).start()
      
          
          
