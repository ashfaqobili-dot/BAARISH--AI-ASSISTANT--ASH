const bridge = window.BaarishBridge || null;
let aiState = "IDLE";
let animEnabled = localStorage.getItem("baarish_anim") !== "0";
let audioLevel = 0.2;
let inVoiceOverlay = false;
let isMuted = false;
let lastUserPrompt = "";
let pendingPhoto = null;
let chats = JSON.parse(localStorage.getItem("baarish_chats") || "[]");
let activeChatId = null;

const particles = Array.from({ length: 110 }, (_, i) => {
  const phi = Math.acos(1 - (2 * (i + 0.5)) / 110);
  const theta = Math.PI * (1 + Math.sqrt(5)) * i;
  return { phi, theta, size: 1 + (i % 3) * 0.55, speed: 0.4 + (i % 5) * 0.12 };
});

let t = 0;
function renderOrb(canvasId) {
  const c = document.getElementById(canvasId);
  if (!c) return;
  const ctx = c.getContext("2d");
  const w = c.width, h = c.height, cx = w / 2, cy = h / 2;
  ctx.clearRect(0, 0, w, h);

  const pal = {
    IDLE: ["59,130,246", "139,92,246", "34,211,238"],
    LISTENING: ["34,211,238", "59,130,246", "165,243,252"],
    THINKING: ["168,85,247", "236,72,153", "99,102,241"],
    SPEAKING: ["16,185,129", "34,211,238", "59,130,246"]
  }[aiState] || ["59,130,246", "139,92,246", "34,211,238"];

  const spd = aiState === "THINKING" ? 2.4 : (aiState === "LISTENING" || aiState === "SPEAKING") ? 1.7 : 0.8;
  const pulse = 1 + Math.sin(t * 2.4) * 0.04 + ((aiState === "LISTENING" || aiState === "SPEAKING") ? audioLevel * 0.14 : 0);
  const baseR = (w * 0.3) * pulse;

  ctx.save();
  ctx.globalCompositeOperation = "lighter";

  const core = ctx.createRadialGradient(cx, cy, baseR * 0.05, cx, cy, baseR * 1.45);
  core.addColorStop(0, `rgba(${pal[2]}, 0.92)`);
  core.addColorStop(0.38, `rgba(${pal[0]}, 0.55)`);
  core.addColorStop(0.7, `rgba(${pal[1]}, 0.22)`);
  core.addColorStop(1, "rgba(0,0,0,0)");
  ctx.fillStyle = core;
  ctx.beginPath(); ctx.arc(cx, cy, baseR * 1.45, 0, Math.PI * 2); ctx.fill();

  for (let r = 0; r < 3; r++) {
    ctx.save(); ctx.translate(cx, cy);
    ctx.rotate(t * (0.45 + r * 0.22) * (r % 2 === 0 ? 1 : -1) * spd);
    ctx.scale(1, 0.42 + r * 0.14);
    ctx.strokeStyle = `rgba(${pal[r]}, 0.48)`;
    ctx.lineWidth = w > 200 ? 2.4 : 1.6;
    ctx.beginPath(); ctx.arc(0, 0, baseR * (1.02 + r * 0.08), 0, Math.PI * 2); ctx.stroke();
    ctx.restore();
  }

  const rotY = t * 0.55 * spd, rotX = Math.sin(t * 0.35) * 0.4;
  for (const p of particles) {
    const th = p.theta + rotY * p.speed;
    const x = Math.sin(p.phi) * Math.cos(th), y = Math.cos(p.phi), z = Math.sin(p.phi) * Math.sin(th);
    const y2 = y * Math.cos(rotX) - z * Math.sin(rotX), z2 = y * Math.sin(rotX) + z * Math.cos(rotX);
    const depth = (z2 + 1.6) / 2.6;
    ctx.fillStyle = `rgba(${pal[z2 > 0 ? 2 : 1]}, ${0.25 + depth * 0.7})`;
    ctx.beginPath(); ctx.arc(cx + x * baseR * 1.06, cy + y2 * baseR * 1.06, p.size * depth * (w > 200 ? 1.3 : 1), 0, Math.PI * 2); ctx.fill();
  }
  ctx.restore();
}

function renderWave() {
  const c = document.getElementById("waveCanvas");
  if (!c || !inVoiceOverlay) return;
  const ctx = c.getContext("2d"), w = c.width, h = c.height, mid = h / 2;
  ctx.clearRect(0, 0, w, h);
  const active = aiState === "LISTENING" || aiState === "SPEAKING";
  const amp = active ? 8 + audioLevel * 20 : aiState === "THINKING" ? 7 : 3;
  ["#22d3ee", "#818cf8", "#a855f7"].forEach((col, idx) => {
    ctx.beginPath(); ctx.strokeStyle = col; ctx.lineWidth = 2;
    for (let x = 0; x <= w; x += 4) {
      const y = mid + Math.sin(x * (0.03 + idx * 0.01) + t * (4 + idx)) * amp * Math.sin((x / w) * Math.PI);
      if (x === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.stroke();
  });
}

function animLoop() {
  if (animEnabled) { t += 0.025; renderOrb("orbCanvas"); if (inVoiceOverlay) { renderOrb("voiceOrbCanvas"); renderWave(); } }
  else renderOrb("orbCanvas");
  audioLevel *= 0.92;
  requestAnimationFrame(animLoop);
}

function switchTab(tab) {
  document.querySelectorAll(".view").forEach(v => v.classList.remove("active"));
  document.querySelectorAll(".nav-btn").forEach(b => b.classList.remove("active"));
  document.getElementById(`view-${tab}`)?.classList.add("active");
  document.querySelector(`.nav-btn[data-tab="${tab}"]`)?.classList.add("active");
  if (tab === "history") renderHistoryList();
  if (tab === "profile" || tab === "settings") syncNativeState();
}

function startNewChat() {
  activeChatId = "chat_" + Date.now();
  document.getElementById("chatMessages").innerHTML = "";
  document.getElementById("heroSection").classList.remove("compact");
  clearPhoto(); nativeCall("clearNativeHistory"); switchTab("home"); showToast("New chat started");
}

function launchExplore(mode) {
  if (mode === "image") { switchTab("home"); pickPhoto(); return; }
  const prompts = {
    chat: "Hey Baarish! What would you like to talk about today?",
    study: "Act as my AI Study Partner. Ask me what subject I'm studying and explain it clearly.",
    code: "Act as my Coding Assistant. Ask what language or coding bug I need help with.",
    research: "Ask me today's live news, weather, cricket score, or tell me to open YouTube or Gmail!",
    planner: "Ask me my top tasks today, or tell me to set an alarm or timer.",
    reminder: "Tell me who to call, SMS, or WhatsApp—or say 'turn on flashlight'!"
  };
  startNewChat();
  if (mode === "chat" || mode === "research" || mode === "planner" || mode === "reminder") addMessage("ai", prompts[mode], false);
  else { document.getElementById("chatInput").value = prompts[mode] || ""; sendChat(); }
}

function pickPhoto() { if (bridge && bridge.pickImage) bridge.pickImage(); }
function clearPhoto() { pendingPhoto = null; document.getElementById("photoPreviewBar").classList.add("hidden"); }

function escapeHtml(s) { return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;"); }
function renderMarkdown(text) {
  return escapeHtml(text)
    .replace(/```([\s\S]*?)```/g, (_, code) => `<pre><code>${code.trim()}</code></pre>`)
    .replace(/`([^`]+)`/g, "<code>$1</code>")
    .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
    .replace(/\n/g, "<br>");
}

function saveMsg(role, text) {
  if (!activeChatId) activeChatId = "chat_" + Date.now();
  let chat = chats.find(c => c.id === activeChatId);
  if (!chat) { chat = { id: activeChatId, title: text.slice(0, 42), messages: [], ts: Date.now() }; chats.unshift(chat); }
  chat.messages.push({ role, text }); chat.ts = Date.now(); chats = chats.slice(0, 30);
  localStorage.setItem("baarish_chats", JSON.stringify(chats));
}

function addMessage(role, text, save = true, typeEffect = false) {
  document.getElementById("heroSection").classList.add("compact");
  const box = document.getElementById("chatMessages"), div = document.createElement("div");
  div.className = `msg ${role}`;
  if (role === "user") { div.textContent = text; lastUserPrompt = text; }
  else {
    const cDiv = document.createElement("div"); div.appendChild(cDiv);
    const act = document.createElement("div"); act.className = "msg-actions";
    act.innerHTML = `<button class="msg-act" onclick="speakBubble(this)">🔊 Play</button><button class="msg-act" onclick="copyBubble(this)">📋 Copy</button><button class="msg-act" onclick="regenLast()">↻ Retry</button>`;
    act.dataset.raw = text; div.appendChild(act);
    if (typeEffect && text.length < 700) {
      let i = 0; const tm = setInterval(() => {
        i += 6; cDiv.innerHTML = renderMarkdown(text.slice(0, i)); scrollChat();
        if (i >= text.length) { clearInterval(tm); cDiv.innerHTML = renderMarkdown(text); }
      }, 16);
    } else cDiv.innerHTML = renderMarkdown(text);
  }
  box.appendChild(div); scrollChat(); if (save) saveMsg(role, text);
}

function scrollChat() { const s = document.getElementById("chatScroll"); s.scrollTop = s.scrollHeight; }

function sendChat() {
  const inp = document.getElementById("chatInput");
  let text = inp.value.trim();
  if (!text && !pendingPhoto) return;
  if (!text && pendingPhoto) text = "What is in this image? Explain clearly.";
  inp.value = "";
  const photo = pendingPhoto;
  clearPhoto();
  addMessage("user", photo ? `📷 ${text}` : text, true);
  setTyping(true); setState("THINKING");
  if (bridge) {
    if (photo) bridge.sendImageChat(text, photo.b64, photo.mime);
    else bridge.sendChat(text);
  }
}

function regenLast() { if (!lastUserPrompt) return; setTyping(true); setState("THINKING"); bridge?.sendChat(lastUserPrompt); }
function speakBubble(btn) { const r = btn.parentElement.dataset.raw || ""; if (bridge && r) bridge.speakText(r); }
function copyBubble(btn) { const r = btn.parentElement.dataset.raw || ""; if (bridge) bridge.copyText(r); else navigator.clipboard?.writeText(r); showToast("Copied"); }

function renderHistoryList() {
  const list = document.getElementById("historyList"); list.innerHTML = "";
  if (!chats.length) { list.innerHTML = `<div class="card glass muted">No conversations saved yet.</div>`; return; }
  chats.forEach(c => {
    const row = document.createElement("div"); row.className = "card glass";
    row.innerHTML = `<div class="row-between"><strong>${escapeHtml(c.title)}</strong><button class="mini-btn danger">✕</button></div><div class="muted">${c.messages.length} messages</div>`;
    row.querySelector("strong").onclick = () => loadChat(c.id);
    row.querySelector("button").onclick = (e) => { e.stopPropagation(); chats = chats.filter(x => x.id !== c.id); localStorage.setItem("baarish_chats", JSON.stringify(chats)); renderHistoryList(); };
    list.appendChild(row);
  });
}

function loadChat(id) {
  const chat = chats.find(c => c.id === id); if (!chat) return;
  activeChatId = id; document.getElementById("chatMessages").innerHTML = "";
  chat.messages.forEach(m => addMessage(m.role, m.text, false, false)); switchTab("home");
}

function clearAllHistory() {
  chats = []; activeChatId = null; localStorage.removeItem("baarish_chats");
  document.getElementById("chatMessages").innerHTML = ""; document.getElementById("heroSection").classList.remove("compact");
  nativeCall("clearNativeHistory"); renderHistoryList(); showToast("History cleared");
}

function openVoiceMode() {
  inVoiceOverlay = true; isMuted = false;
  document.getElementById("btnVoiceMute").textContent = "🔇 Mute";
  document.getElementById("voiceOverlay").classList.remove("hidden");
  document.getElementById("voiceLiveText").textContent = "Speak naturally...";
  setState("LISTENING"); bridge?.startVoiceMode();
}
function closeVoiceMode() { inVoiceOverlay = false; document.getElementById("voiceOverlay").classList.add("hidden"); setState("IDLE"); bridge?.stopVoiceMode(); }
function toggleVoiceMute() { isMuted = !isMuted; document.getElementById("btnVoiceMute").textContent = isMuted ? "🎙️ Unmute" : "🔇 Mute"; bridge?.setVoiceMuted(isMuted); }

function setState(s) {
  aiState = s;
  const lbl = { IDLE: "● Ready", LISTENING: "● Listening...", THINKING: "● Thinking...", SPEAKING: "● Speaking..." }[s] || "● Ready";
  document.getElementById("homeStatusPill").textContent = lbl;
  document.getElementById("voiceStateLabel").textContent = lbl.replace("● ", "");
}

function setTyping(on) { document.getElementById("typingIndicator").classList.toggle("hidden", !on); scrollChat(); }
function toggleWake() { bridge?.toggleWakeService(); setTimeout(syncNativeState, 350); }
function toggleThemeMode(l) { document.body.classList.toggle("light-theme", l); localStorage.setItem("baarish_theme", l ? "light" : "dark"); }
function toggleAnimPref(on) { animEnabled = on; document.body.classList.toggle("no-anim", !on); localStorage.setItem("baarish_anim", on ? "1" : "0"); }
function updateSpeedLabel(v) { document.getElementById("speedVal").textContent = `${v}x`; }
function saveVoicePrefs() {
  bridge?.saveVoiceSettings(document.getElementById("selLang").value, parseFloat(document.getElementById("rangeSpeed").value),
    document.getElementById("etElKey").value.trim(), document.getElementById("etElVoice").value.trim());
}
function saveElevenLabs() { saveVoicePrefs(); showToast("Studio voice saved"); }
function saveUserName() { localStorage.setItem("baarish_user", document.getElementById("etUserName").value.trim()); showToast("Profile saved"); }
function nativeCall(fn) { if (bridge && typeof bridge[fn] === "function") bridge[fn](); }

function syncNativeState() {
  if (!bridge) return;
  try {
    const st = JSON.parse(bridge.getNativeState());
    document.getElementById("homeWakeBadge").classList.toggle("on", !!st.wakeOn);
    document.getElementById("wakeBadgeText").textContent = st.wakeOn ? "Hey Rain: ON" : "Hey Rain: OFF";
    document.getElementById("toggleWakeWord").checked = !!st.wakeOn;
    document.getElementById("selLang").value = st.lang || "en-IN";
    document.getElementById("rangeSpeed").value = st.speed || 1.05; updateSpeedLabel(st.speed || 1.05);
    document.getElementById("etElKey").value = st.elKey || ""; document.getElementById("etElVoice").value = st.elVoice || "";
    document.getElementById("profProvider").textContent = `${st.provider || "gemini"} (${st.model || ""})`;
    document.getElementById("profWakeDebug").textContent = st.lastHeard || "Waiting...";
  } catch (_) {}
}

function showToast(msg) {
  const el = document.getElementById("toast"); el.textContent = msg; el.classList.remove("hidden");
  clearTimeout(window._tTimer); window._tTimer = setTimeout(() => el.classList.add("hidden"), 2200);
}

window.onPhotoSelected = (b64, mime) => {
  pendingPhoto = { b64, mime };
  document.getElementById("photoThumb").src = `data:${mime};base64,${b64}`;
  document.getElementById("photoPreviewBar").classList.remove("hidden");
};
window.onAiReply = (text, fromVoice) => {
  setTyping(false); addMessage("ai", text, true, !fromVoice);
  if (inVoiceOverlay) document.getElementById("voiceLiveText").textContent = text;
  if (!fromVoice) setState("IDLE");
};
window.onVoiceRecognized = (text) => {
  addMessage("user", text, true);
  if (inVoiceOverlay) document.getElementById("voiceLiveText").textContent = `"${text}"`;
};
window.onAiStateChange = (s) => setState(s);
window.onAudioRms = (rms) => { audioLevel = Math.min(1, Math.max(0.1, rms)); };
window.onVoiceClosed = () => { inVoiceOverlay = false; document.getElementById("voiceOverlay").classList.add("hidden"); setState("IDLE"); };
window.onNativeStateSync = () => syncNativeState();
window.openVoiceFromWake = () => openVoiceMode();

window.addEventListener("DOMContentLoaded", () => {
  if (localStorage.getItem("baarish_theme") === "light") { document.body.classList.add("light-theme"); document.getElementById("toggleTheme").checked = true; }
  document.getElementById("toggleAnim").checked = animEnabled; document.body.classList.toggle("no-anim", !animEnabled);
  document.getElementById("etUserName").value = localStorage.getItem("baarish_user") || "";
  document.getElementById("chatInput").addEventListener("keydown", e => { if (e.key === "Enter") { e.preventDefault(); sendChat(); } });
  animLoop(); syncNativeState();
});
