import platform
import subprocess
import threading
import time
import tkinter as tk
from tkinter import filedialog, messagebox, scrolledtext, ttk

from ai_brain import DEFAULT_MODELS, BaarishBrain
from pc_bridge import start_bridge
from voice_id import VoiceID

try:
    import speech_recognition as sr
except Exception:
    sr = None

try:
    import pyttsx3
except Exception:
    pyttsx3 = None

try:
    from pynput import keyboard as pynput_kb
except Exception:
    pynput_kb = None


def get_active_window_title() -> str:
    sys_name = platform.system()
    try:
        if sys_name == "Windows":
            import ctypes
            user32 = ctypes.windll.user32
            hwnd = user32.GetForegroundWindow()
            length = user32.GetWindowTextLengthW(hwnd)
            buf = ctypes.create_unicode_buffer(length + 1)
            user32.GetWindowTextW(hwnd, buf, length + 1)
            return buf.value.strip()
        if sys_name == "Darwin":
            out = subprocess.check_output(
                ["osascript", "-e", 'tell application "System Events" to get name of first application process whose frontmost is true'],
                timeout=0.5, text=True
            )
            return out.strip()
        if sys_name == "Linux":
            out = subprocess.check_output(["xdotool", "getactivewindow", "getwindowname"], timeout=0.5, text=True)
            return out.strip()
    except Exception:
        pass
    return ""


class BaarishDesktop:
    def __init__(self):
        self.brain = BaarishBrain()
        self.voice_id = VoiceID()
        self.root = tk.Tk()
        self.root.title("Baarish AI • Laptop Companion")
        self.root.geometry("430x630")
        self.root.configure(bg="#0f172a")
        self.root.attributes("-topmost", True)

        self.last_reply = ""
        self.listening = False
        self.wake_running = False
        self.topmost_var = tk.BooleanVar(value=True)
        self.screen_var = tk.BooleanVar(value=bool(self.brain.cfg.get("screen_consent", False)))
        self.voice_out_var = tk.BooleanVar(value=bool(self.brain.cfg.get("voice_out", True)))
        self.wake_var = tk.BooleanVar(value=bool(self.brain.cfg.get("wake_on", False)))

        self._build_ui()
        self._start_hotkey()
        self._start_reminder_loop()
        if self.wake_var.get():
            self._start_wake_loop()

        self.bridge_info = start_bridge(self.brain, self._handle_remote_cmd)
        self.refresh_status()
        self.append_msg("Baarish", "Ready! Enable '🔐 Voice ID' to lock onto YOUR voice only, or press Ctrl+Alt+B anytime.")
        ip, port, pin = self.bridge_info
        if ip:
            self.append_msg("Baarish", f"🔗 Phone Bridge Ready! On Android say:\n'Connect laptop {ip} pin {pin}'")
            def _handle_remote_cmd(self, cmd: str) -> str:
        win = get_active_window_title()
        self.root.after(0, lambda: self.append_msg("Phone Remote", cmd))
        ans = self.brain.ask(cmd, active_window=win, force_screen=False)
        self.last_reply = ans
        self.root.after(0, lambda: (self.append_msg("Baarish", ans), self.refresh_status()))
        return ans

    def _build_ui(self):
        top = tk.Frame(self.root, bg="#1e293b", pady=8, padx=10)
        top.pack(fill="x")
        tk.Label(top, text="🌧️ BAARISH AI", fg="#38bdf8", bg="#1e293b", font=("Segoe UI", 12, "bold")).pack(side="left")
        self.status_lbl = tk.Label(top, text="Ready", fg="#94a3b8", bg="#1e293b", font=("Segoe UI", 9))
        self.status_lbl.pack(side="right")

        bar = tk.Frame(self.root, bg="#0f172a", padx=10, pady=5)
        bar.pack(fill="x")
        tk.Checkbutton(bar, text="Top", variable=self.topmost_var, command=lambda: self.root.attributes("-topmost", self.topmost_var.get()),
                       fg="#cbd5e1", bg="#0f172a", selectcolor="#1e293b", activebackground="#0f172a").pack(side="left")
        tk.Checkbutton(bar, text="👁️ Screen", variable=self.screen_var, command=self.toggle_screen_consent,
                       fg="#38bdf8", bg="#0f172a", selectcolor="#1e293b", activebackground="#0f172a").pack(side="left", padx=4)
        tk.Checkbutton(bar, text="🎙️ Wake", variable=self.wake_var, command=self.toggle_wake,
                       fg="#f472b6", bg="#0f172a", selectcolor="#1e293b", activebackground="#0f172a").pack(side="left", padx=4)
        tk.Checkbutton(bar, text="🔊 TTS", variable=self.voice_out_var, command=self.save_voice_pref,
                       fg="#cbd5e1", bg="#0f172a", selectcolor="#1e293b", activebackground="#0f172a").pack(side="left")

        btns = tk.Frame(self.root, bg="#0f172a", padx=10, pady=2)
        btns.pack(fill="x")
        for txt, cmd in [
            ("📸 Screen", self.capture_and_ask),
            ("📄 PDF", self.pick_pdf),
            ("🔐 Voice ID", self.open_voice_id_enroll),
            ("📋 Copy", self.copy_last),
            ("⚙️ Settings", self.open_settings),
        ]:
            tk.Button(btns, text=txt, command=cmd, bg="#1e293b", fg="#e2e8f0", relief="flat", padx=6, pady=4, font=("Segoe UI", 8.5)).pack(side="left", padx=2)

        self.chat = scrolledtext.ScrolledText(self.root, wrap="word", bg="#0b1120", fg="#e2e8f0", font=("Segoe UI", 10), relief="flat", padx=10, pady=10, state="disabled")
        self.chat.pack(fill="both", expand=True, padx=10, pady=6)
        self.chat.tag_config("user", foreground="#38bdf8", font=("Segoe UI", 10, "bold"))
        self.chat.tag_config("ai", foreground="#f472b6", font=("Segoe UI", 10, "bold"))

        inp_row = tk.Frame(self.root, bg="#1e293b", padx=8, pady=8)
        inp_row.pack(fill="x", padx=10, pady=(0, 10))
        tk.Button(inp_row, text="🎙️", command=self.on_voice, bg="#0ea5e9", fg="#fff", relief="flat", width=3, font=("Segoe UI", 10, "bold")).pack(side="left", padx=(0, 6))
        self.entry = tk.Entry(inp_row, bg="#0f172a", fg="#f8fafc", insertbackground="#fff", relief="flat", font=("Segoe UI", 10))
        self.entry.pack(side="left", fill="x", expand=True, ipady=6, padx=4)
        self.entry.bind("<Return>", lambda _e: self.on_send())
        tk.Button(inp_row, text="➤", command=self.on_send, bg="#2e5a88", fg="#fff", relief="flat", width=4, font=("Segoe UI", 10, "bold")).pack(side="right", padx=(6, 0))
        def save_voice_pref(self):
        self.brain.cfg["voice_out"] = self.voice_out_var.get()
        self.brain.save_cfg()

    def toggle_wake(self):
        on = self.wake_var.get()
        self.brain.cfg["wake_on"] = on
        self.brain.save_cfg()
        if on:
            self._start_wake_loop()
        else:
            self.wake_running = False
        self.refresh_status()

    def toggle_screen_consent(self):
        want = self.screen_var.get()
        if want:
            ok = messagebox.askyesno(
                "Screen Awareness Permission",
                "Allow Baarish Desktop to capture your screen ONLY when you click 'Ask Screen' or ask about products, PDFs, or what's on screen?"
            )
            if not ok:
                self.screen_var.set(False)
                want = False
        self.brain.cfg["screen_consent"] = want
        self.brain.save_cfg()
        self.refresh_status()

    def pick_pdf(self):
        path = filedialog.askopenfilename(title="Select PDF Document", filetypes=[("PDF Files", "*.pdf")])
        if path:
            self.append_msg("Baarish", self.brain.load_pdf(path))

    def append_msg(self, sender: str, text: str):
        self.chat.configure(state="normal")
        tag = "user" if sender in ("You", "Phone Remote") else "ai"
        self.chat.insert("end", f"{sender}: ", tag)
        self.chat.insert("end", f"{text}\n\n")
        self.chat.configure(state="disabled")
        self.chat.see("end")

    def copy_last(self):
        if self.last_reply:
            self.root.clipboard_clear()
            self.root.clipboard_append(self.last_reply)
            self.status_lbl.config(text="Copied reply!")

    def speak_async(self, text: str):
        if not self.voice_out_var.get() or pyttsx3 is None:
            return
        def run():
            try:
                eng = pyttsx3.init()
                eng.setProperty("rate", 178)
                eng.say(text.replace("*", "").replace("#", "")[:600])
                eng.runAndWait()
            except Exception:
                pass
        threading.Thread(target=run, daemon=True).start()

    def _start_reminder_loop(self):
        def tick():
            for msg in self.brain.check_due_reminders():
                self.append_msg("Baarish", f"⏰ Reminder: {msg}")
                self.speak_async(f"Reminder: {msg}")
            self.root.after(5000, tick)
        self.root.after(5000, tick)

    def capture_and_ask(self):
        if not self.screen_var.get():
            self.screen_var.set(True)
            self.toggle_screen_consent()
            if not self.screen_var.get():
                return
        q = self.entry.get().strip() or "Analyze what is on my screen right now and help me."
        self.entry.delete(0, "end")
        self._ask_worker(q, force_screen=True)

    def on_send(self):
        q = self.entry.get().strip()
        if not q:
            return
        self.entry.delete(0, "end")
        self._ask_worker(q, force_screen=False)

    def _ask_worker(self, q: str, force_screen: bool):
        win = get_active_window_title()
        self.append_msg("You", q)
        self.status_lbl.config(text="Thinking 🤔...")
        def run():
            ans = self.brain.ask(q, active_window=win, force_screen=force_screen)
            self.last_reply = ans
            self.root.after(0, lambda: (self.append_msg("Baarish", ans), self.refresh_status(), self.speak_async(ans)))
        threading.Thread(target=run, daemon=True).start()
        def on_voice(self):
        if sr is None:
            self.append_msg("Baarish", "Voice requires SpeechRecognition + PyAudio.")
            return
        if self.listening:
            return
        self.listening = True
        self.status_lbl.config(text="🎙️ Listening...")
        def run():
            try:
                rec = sr.Recognizer()
                with sr.Microphone() as src:
                    rec.adjust_for_ambient_noise(src, duration=0.25)
                    audio = rec.listen(src, timeout=6, phrase_time_limit=12)
                pcm = audio.get_raw_data(convert_rate=16000, convert_width=2)
                ok, pct = self.voice_id.verify(pcm)
                if not ok:
                    self.root.after(0, lambda: (self.append_msg("Baarish", f"🔒 Voiceprint mismatch ({pct}%) — ignored."), self.refresh_status()))
                    return
                txt = rec.recognize_google(audio)
                self.root.after(0, lambda: self._ask_worker(txt, force_screen=False))
            except Exception as e:
                self.root.after(0, lambda: (self.append_msg("Baarish", f"Mic note: {e}"), self.refresh_status()))
            finally:
                self.listening = False
        threading.Thread(target=run, daemon=True).start()

    def _start_wake_loop(self):
        if sr is None or self.wake_running:
            return
        self.wake_running = True
        def loop():
            rec = sr.Recognizer()
            while self.wake_running and self.wake_var.get():
                if self.listening:
                    time.sleep(0.4)
                    continue
                try:
                    with sr.Microphone() as src:
                        audio = rec.listen(src, timeout=3, phrase_time_limit=5)
                    pcm = audio.get_raw_data(convert_rate=16000, convert_width=2)
                    ok, _ = self.voice_id.verify(pcm)
                    if not ok:
                        continue
                    txt = rec.recognize_google(audio).lower()
                    for w in ("hey baarish", "baarish", "hey rain", "ultron", "hey ash"):
                        if w in txt:
                            cmd = txt.split(w, 1)[1].strip(" ,.!?")
                            if cmd:
                                self.root.after(0, lambda c=cmd: self._ask_worker(c, force_screen=False))
                            else:
                                self.root.after(0, lambda: (self.root.deiconify(), self.root.lift(), self.on_voice()))
                            break
                except Exception:
                    time.sleep(0.3)
        threading.Thread(target=loop, daemon=True).start()

    def _start_hotkey(self):
        if pynput_kb is None:
            return
        try:
            def trigger():
                self.root.after(0, lambda: (self.root.deiconify(), self.root.lift(), self.on_voice()))
            self.hotkey = pynput_kb.GlobalHotKeys({"<ctrl>+<alt>+b": trigger})
            self.hotkey.start()
        except Exception:
            pass
            def refresh_status(self):
        p = self.brain.cfg.get("provider", "gemini").upper()
        v = "🔒" if self.voice_id.enabled else ""
        s = "👁️" if self.screen_var.get() else ""
        self.status_lbl.config(text=f"{p} {v}{s}".strip())

    def open_voice_id_enroll(self):
        if sr is None:
            messagebox.showinfo("Voice ID", "Install SpeechRecognition + PyAudio first.")
            return
        dlg = tk.Toplevel(self.root)
        dlg.title("Baarish Voice ID (My Voice Only)")
        dlg.geometry("380x270")
        dlg.configure(bg="#0f172a")
        dlg.attributes("-topmost", True)

        lines = ["Hey Baarish, are you online?", "Open Spotify and play my music", "This is my personal voice"]
        samples = []
        state_lbl = tk.Label(dlg, text="Speak 3 short lines locally (never leaves PC):", fg="#cbd5e1", bg="#0f172a", font=("Segoe UI", 9.5))
        state_lbl.pack(pady=(14, 6))
        line_lbl = tk.Label(dlg, text=f'Line 1/3: "{lines[0]}"', fg="#38bdf8", bg="#0f172a", font=("Segoe UI", 11, "bold"))
        line_lbl.pack(pady=8)

        def rec_line():
            rec_btn.config(state="disabled", text="🎙️ Speak now...")
            def run():
                try:
                    r = sr.Recognizer()
                    with sr.Microphone() as src:
                        r.adjust_for_ambient_noise(src, duration=0.2)
                        audio = r.listen(src, timeout=5, phrase_time_limit=4)
                    pcm = audio.get_raw_data(convert_rate=16000, convert_width=2)
                    if self.voice_id.extract_embedding(pcm) is None:
                        dlg.after(0, lambda: (state_lbl.config(text="Too quiet—speak clearly and retry!"), rec_btn.config(state="normal", text="🎙️ Retry Line")))
                        return
                    samples.append(pcm)
                    if len(samples) < 3:
                        n = len(samples)
                        dlg.after(0, lambda: (state_lbl.config(text=f"✅ Line {n}/3 saved!"), line_lbl.config(text=f'Line {n+1}/3: "{lines[n]}"'), rec_btn.config(state="normal", text=f"🎙️ Record Line {n+1}")))
                    else:
                        ok = self.voice_id.enroll(samples)
                        dlg.after(0, lambda: (state_lbl.config(text="🎉 Voice ID Active! Only your voice works." if ok else "Enrollment failed."), self.refresh_status(), rec_btn.config(state="normal", text="Re-enroll")))
                except Exception as e:
                    dlg.after(0, lambda: (state_lbl.config(text=f"Error: {e}"), rec_btn.config(state="normal", text="🎙️ Retry")))
            threading.Thread(target=run, daemon=True).start()

        rec_btn = tk.Button(dlg, text="🎙️ Record Line 1", command=rec_line, bg="#2e5a88", fg="#fff", relief="flat", pady=7)
        rec_btn.pack(fill="x", padx=24, pady=8)
        tk.Button(dlg, text="Turn Off Voice ID", command=lambda: (setattr(self.voice_id, "enabled", False), self.voice_id.save(), self.refresh_status(), dlg.destroy()),
                  bg="#1e293b", fg="#fca5a5", relief="flat", pady=6).pack(fill="x", padx=24, pady=4)

    def open_settings(self):
        win = tk.Toplevel(self.root)
        win.title("Baarish AI Settings")
        win.geometry("380x380")
        win.configure(bg="#0f172a")
        win.attributes("-topmost", True)

        tk.Label(win, text="Fast API Settings (Gemini, NVIDIA Free, ChatGPT, Claude, Groq, OpenRouter)", fg="#94a3b8", bg="#0f172a", font=("Segoe UI", 8.5), wraplength=340).pack(pady=(10, 6))
        prov_var = tk.StringVar(value=self.brain.cfg.get("provider", "gemini"))
        cb = ttk.Combobox(win, textvariable=prov_var, values=list(DEFAULT_MODELS.keys()), state="readonly")
        cb.pack(fill="x", padx=16, pady=4)

        tk.Label(win, text="Model ID:", fg="#cbd5e1", bg="#0f172a").pack(anchor="w", padx=16)
        mod_entry = tk.Entry(win, bg="#1e293b", fg="#fff", relief="flat")
        mod_entry.pack(fill="x", padx=16, pady=4, ipady=4)

        tk.Label(win, text="API Key:", fg="#cbd5e1", bg="#0f172a").pack(anchor="w", padx=16)
        key_entry = tk.Entry(win, show="*", bg="#1e293b", fg="#fff", relief="flat")
        key_entry.pack(fill="x", padx=16, pady=4, ipady=4)

        def load_fields(*_):
            p = prov_var.get()
            mod_entry.delete(0, "end"); mod_entry.insert(0, self.brain.cfg.get("models", {}).get(p, DEFAULT_MODELS[p]))
            key_entry.delete(0, "end"); key_entry.insert(0, self.brain.cfg.get("keys", {}).get(p, ""))

        cb.bind("<<ComboboxSelected>>", load_fields); load_fields()

        def save():
            p = prov_var.get()
            self.brain.cfg["provider"] = p
            self.brain.cfg.setdefault("models", {})[p] = mod_entry.get().strip() or DEFAULT_MODELS[p]
            self.brain.cfg.setdefault("keys", {})[p] = key_entry.get().strip()
            self.brain.save_cfg(); self.refresh_status(); win.destroy()

        tk.Button(win, text="Save API Key", command=save, bg="#2e5a88", fg="#fff", relief="flat", pady=7).pack(fill="x", padx=16, pady=(12, 6))
        tk.Button(win, text="🗑️ Clear Chat Context", command=lambda: (self.brain.clear_history(), win.destroy()), bg="#1e293b", fg="#fca5a5", relief="flat", pady=6).pack(fill="x", padx=16, pady=4)
        ip, port, pin = self.bridge_info
        tk.Label(win, text=f"🔗 Phone Bridge: {ip or 'Offline'}:{port}  |  PIN: {pin}", fg="#38bdf8", bg="#0f172a", font=("Segoe UI", 9, "bold")).pack(pady=(10, 4))

    def run(self):
        self.root.mainloop()


if __name__ == "__main__":
    BaarishDesktop().run()
