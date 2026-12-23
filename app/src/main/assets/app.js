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

const sparkles = Array.from({ length: 44 }, (_, i) => ({
  angle: (i / 44) * Math.PI * 2,
  radius: 0.42 + (i % 7) * 0.075,
  speed: 0.35 + (i % 5) * 0.14,
  tilt: ((i % 4) - 1.5) * 0.35,
  star: i % 5 === 0,
  colIdx: i % 3
}));

let t = 0;
function renderOrb(canvasId) {
  const c = document.getElementById(canvasId);
  if (!c) return;
  const ctx = c.getContext("2d");
  const w = c.width, h = c.height, cx = w / 2, cy = h / 2;
  ctx.clearRect(0, 0, w, h);

  const pal = aiState === "THINKING"
    ? ["168,85,247", "236,72,153", "56,189,248"]
    : aiState === "SPEAKING"
      ? ["34,211,238", "16,185,129", "250,204,21"]
      : ["0,229,255", "236,72,153", "250,204,21"];

  const spd = aiState === "THINKING" ? 2.1 : (aiState === "LISTENING" || aiState === "SPEAKING") ? 1.5 : 0.8;
  const pulse = 1 + Math.sin(t * 2.2) * 0.03 + ((aiState === "LISTENING" || aiState === "SPEAKING") ? audioLevel * 0.12 : 0);
  const R = (w * 0.42) * pulse;

  ctx.save();
  ctx.globalCompositeOperation = "lighter";

  // Volumetric core glow
  const aura = ctx.createRadialGradient(cx, cy, R * 0.04, cx, cy, R * 1.12);
  aura.addColorStop(0, `rgba(255,255,255,0.45)`);
  aura.addColorStop(0.25, `rgba(${pal[0]},0.45)`);
  aura.addColorStop(0.6, `rgba(${pal[1]},0.22)`);
  aura.addColorStop(1, "rgba(0,0,0,0)");
  ctx.fillStyle = aura;
  ctx.beginPath(); ctx.arc(cx, cy, R * 1.12, 0, Math.PI * 2); ctx.fill();

  // Silky intersecting plasma wave lobes (matching your orb images)
  const lobes = [
    { c1: pal[0], c2: pal[1], rot: -0.45, dir: 1, sy: 0.44 },
    { c1: pal[1], c2: pal[2], rot: 0.55, dir: -1, sy: 0.40 },
    { c1: "59,130,246", c2: pal[0], rot: 1.15, dir: 1, sy: 0.46 },
    { c1: pal[2], c2: pal[1], rot: -1.1, dir: -1, sy: 0.36 }
  ];
  lobes.forEach((lb, i) => {
    ctx.save();
    ctx.translate(cx, cy);
    ctx.rotate(lb.rot + t * 0.42 * spd * lb.dir + i * 0.3);
    ctx.scale(1, lb.sy + Math.sin(t + i) * 0.05);
    const g = ctx.createLinearGradient(-R, -R, R, R);
    g.addColorStop(0, `rgba(${lb.c1},0.72)`);
    g.addColorStop(1, `rgba(${lb.c2},0.72)`);
    ctx.strokeStyle = g;
    ctx.lineWidth = w > 250 ? 4.2 : 2.8;
    ctx.beginPath(); ctx.arc(0, 0, R * 0.92, 0, Math.PI * 2); ctx.stroke();

    const fillG = ctx.createLinearGradient(-R, 0, R, 0);
    fillG.addColorStop(0, `rgba(${lb.c1},0.16)`);
    fillG.addColorStop(1, `rgba(${lb.c2},0.16)`);
    ctx.fillStyle = fillG;
    ctx.beginPath(); ctx.arc(0, 0, R * 0.88, 0, Math.PI * 2); ctx.fill();
    ctx.restore();
  });

  // Star sparkles & particles
  for (const s of sparkles) {
    const a = s.angle + t * s.speed * spd;
    const x = cx + Math.cos(a) * R * s.radius;
    const y = cy + Math.sin(a) * R * s.radius * 0.62 + Math.sin(a + s.tilt) * R * 0.2;
    const alpha = 0.45 + 0.5 * Math.abs(Math.sin(t * 2 + s.angle));
    ctx.fillStyle = `rgba(${pal[s.colIdx]}, ${alpha})`;
    if (s.star) {
      const sz = w > 250 ? 5.5 : 3.6;
      ctx.beginPath();
      ctx.moveTo(x, y - sz); ctx.lineTo(x + sz * 0.3, y - sz * 0.3); ctx.lineTo(x + sz, y);
      ctx.lineTo(x + sz * 0.3, y + sz * 0.3); ctx.lineTo(x, y + sz); ctx.lineTo(x - sz * 0.3, y + sz * 0.3);
      ctx.lineTo(x - sz, y); ctx.lineTo(x - sz * 0.3, y - sz * 0.3); ctx.closePath(); ctx.fill();
    } else {
      ctx.beginPath(); ctx.arc(x, y, w > 250 ? 2 : 1.4, 0, Math.PI * 2); ctx.fill();
    }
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
  ["#22d3ee", "#ec4899", "#facc15"].forEach((col, idx) => {
    ctx.beginPath(); ctx.strokeStyle = col; ctx.lineWidth = 2.2;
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
    chat: "Hey! I'm here—tell me whatever is on your mind today.",
    study: "Act as my AI Study Partner. Ask me what subject I'm studying and explain it clearly.",
    code: "Act as my Coding Assistant. Ask what language or coding bug I need help with.",
    research: "Ask me today's live news, weather, cricket score, or tell me to open YouTube or Gmail!",
    planner: "Ask me my top tasks today, or tell me to set an alarm or timer.",
    reminder: "Tell me anything you want me to tap, open, swipe, call, or message on your phone!"
  };
  startNewChat();
  if (mode === "chat" || mode === "research" || mode === "planner" || mode === "reminder") addMessage("ai", prompts[mode], false);
  else { document.getElementById("chatInput").value = prompts[mode] || ""; sendChat(); }
}

function pickPhoto() { bridge?.pickImage?.(); }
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
        i += 8; cDiv.innerHTML = renderMarkdown(text.slice(0, i)); scrollChat();
        if (i >= text.length) { clearInterval(tm); cDiv.innerHTML = renderMarkdown(text); }
      }, 14);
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
  const photo = pendingPhoto; clearPhoto();
  addMessage("user", photo ? `📷 ${text}` : text, true);
  setTyping(true); setState("THINKING");
  if (bridge) { if (photo) bridge.sendImageChat(text, photo.b64, photo.mime); else bridge.sendChat(text); }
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
  document.getElementById("voiceLiveText").textContent = "Listening...";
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

function pickGender(g) { bridge?.setVoiceGender?.(g); updateGenderButtons(g); showToast(g === "male" ? "Male (Jarvis) active!" : "Female (Baarish) active!"); }
function updateGenderButtons(g) { document.getElementById("btnVoiceFemale")?.classList.toggle("primary", g !== "male"); document.getElementById("btnVoiceMale")?.classList.toggle("primary", g === "male"); }
function saveVoicePrefs() { bridge?.saveVoiceSettings(document.getElementById("selLang").value, parseFloat(document.getElementById("rangeSpeed").value)); }
function saveUserName() { localStorage.setItem("baarish_user", document.getElementById("etUserName").value.trim()); showToast("Profile saved"); }
function nativeCall(fn) { if (bridge && typeof bridge[fn] === "function") bridge[fn](); }

function syncNativeState() {
  if (!bridge) return;
  try {
    const st = JSON.parse(bridge.getNativeState());
    document.getElementById("homeWakeBadge").classList.toggle("on", !!st.wakeOn);
    document.getElementById("wakeBadgeText").textContent = st.wakeOn ? "Wake: ON" : "Wake: OFF";
    document.getElementById("toggleWakeWord").checked = !!st.wakeOn;
    document.getElementById("selLang").value = st.lang || "en-IN";
    document.getElementById("rangeSpeed").value = st.speed || 1.12; updateSpeedLabel(st.speed || 1.12);
    updateGenderButtons(st.voiceGender || "female");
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
