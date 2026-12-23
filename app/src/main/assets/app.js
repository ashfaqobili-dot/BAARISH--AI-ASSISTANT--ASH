const bridge = window.BaarishBridge || null;
let aiState = "IDLE";
let animEnabled = localStorage.getItem("baarish_anim") !== "0";
let audioLevel = 0.2;
let mouthPulse = 0;
let inVoiceOverlay = false;
let isMuted = false;
let lastUserPrompt = "";
let pendingPhoto = null;
let chats = JSON.parse(localStorage.getItem("baarish_chats") || "[]");
let activeChatId = null;

function mountGirlAvatar(containerId, sfx) {
  const el = document.getElementById(containerId);
  if (!el) return;
  el.innerHTML = `<div class="avatar-aura"></div>
  <svg class="avatar-svg" viewBox="0 0 240 270" xmlns="http://www.w3.org/2000/svg">
    <defs>
      <linearGradient id="hg_${sfx}" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#291916"/><stop offset="55%" stop-color="#4e302a"/><stop offset="100%" stop-color="#1e1210"/></linearGradient>
      <linearGradient id="sk_${sfx}" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#fff4f5"/><stop offset="100%" stop-color="#fcdce0"/></linearGradient>
      <linearGradient id="ku_${sfx}" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#5cc8ff"/><stop offset="100%" stop-color="#0284c7"/></linearGradient>
      <linearGradient id="ey_${sfx}" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#2a150e"/><stop offset="100%" stop-color="#854d34"/></linearGradient>
    </defs>
    <path d="M72,72 C50,118 52,192 72,240 C90,252 150,252 168,240 C188,192 190,118 168,72 C152,30 88,30 72,72 Z" fill="url(#hg_${sfx})"/>
    <path d="M84,136 Q120,125 156,136 L168,265 L72,265 Z" fill="url(#ku_${sfx})"/>
    <path d="M101,134 L120,164 L139,134" fill="none" stroke="#e0f2fe" stroke-width="2.4" stroke-dasharray="3 2.5"/>
    <path d="M104,136 L120,159 L136,136 Z" fill="url(#sk_${sfx})"/>
    <path d="M85,146 Q68,194 88,216 L126,186" fill="none" stroke="url(#sk_${sfx})" stroke-width="15" stroke-linecap="round"/>
    <path d="M155,146 Q172,190 148,208 L124,186" fill="none" stroke="url(#sk_${sfx})" stroke-width="15" stroke-linecap="round"/>
    <g stroke="#e2e8f0" stroke-width="1.6" fill="none">
      <path d="M84,200 Q92,206 98,198"/><path d="M86,204 Q94,210 100,202"/><path d="M88,208 Q96,214 102,206"/>
      <path d="M142,196 Q150,202 158,194"/><path d="M140,200 Q148,206 156,198"/><path d="M138,204 Q146,210 154,202"/>
    </g>
    <rect x="110" y="114" width="20" height="26" rx="8" fill="url(#sk_${sfx})"/>
    <path d="M110,120 Q120,128 130,120 L130,115 L110,115 Z" fill="rgba(225,29,72,0.12)"/>
    <g fill="#cbd5e1" stroke="#64748b" stroke-width="0.9">
      <circle cx="82" cy="100" r="3"/><path d="M75,112 Q82,102 89,112 Z"/><circle cx="78" cy="115" r="1.4"/><circle cx="82" cy="116" r="1.4"/><circle cx="86" cy="115" r="1.4"/>
      <circle cx="158" cy="100" r="3"/><path d="M151,112 Q158,102 165,112 Z"/><circle cx="154" cy="115" r="1.4"/><circle cx="158" cy="116" r="1.4"/><circle cx="162" cy="115" r="1.4"/>
    </g>
    <path d="M86,76 Q86,115 120,123 Q154,115 154,76 Q154,42 120,42 Q86,42 86,76 Z" fill="url(#sk_${sfx})"/>
    <circle cx="120" cy="67" r="1.8" fill="#1e1311"/>
    <path d="M94,63 Q103,58 112,62 M128,62 Q137,58 146,63" fill="none" stroke="#3b231e" stroke-width="2.1" stroke-linecap="round"/>
    <ellipse cx="94" cy="91" rx="8" ry="4" fill="#fb7185" opacity="0.28"/>
    <ellipse cx="146" cy="91" rx="8" ry="4" fill="#fb7185" opacity="0.28"/>
    <g id="eyesOpen_${sfx}">
      <ellipse cx="103" cy="79" rx="8.5" ry="7.2" fill="#fff"/><ellipse cx="137" cy="79" rx="8.5" ry="7.2" fill="#fff"/>
      <ellipse cx="103" cy="79" rx="6.2" ry="7" fill="url(#ey_${sfx})"/><ellipse cx="137" cy="79" rx="6.2" ry="7" fill="url(#ey_${sfx})"/>
      <circle cx="103" cy="80" r="2.8" fill="#110a08"/><circle cx="137" cy="80" r="2.8" fill="#110a08"/>
      <circle cx="100.5" cy="76.5" r="2.2" fill="#fff"/><circle cx="134.5" cy="76.5" r="2.2" fill="#fff"/>
      <circle cx="105.5" cy="82" r="1.1" fill="#fff"/><circle cx="139.5" cy="82" r="1.1" fill="#fff"/>
      <path d="M93,76 Q103,69 113,77 M127,77 Q137,69 147,76" fill="none" stroke="#1c110e" stroke-width="2.8" stroke-linecap="round"/>
    </g>
    <g id="eyesClosed_${sfx}" style="display:none;">
      <path d="M94,80 Q103,84 112,80 M128,80 Q137,84 146,80" fill="none" stroke="#1c110e" stroke-width="2.6" stroke-linecap="round"/>
    </g>
    <path d="M119,88 Q121,91 119,93" fill="none" stroke="#e18d96" stroke-width="1.4" stroke-linecap="round"/>
    <path id="mouthClosed_${sfx}" d="M112,102 Q120,108 128,102" fill="none" stroke="#e11d48" stroke-width="2.2" stroke-linecap="round"/>
    <g id="mouthOpen_${sfx}" style="display:none;">
      <ellipse id="mouthCav_${sfx}" cx="120" cy="103.5" rx="7.2" ry="3.5" fill="#881337" stroke="#f43f5e" stroke-width="1.4"/>
      <ellipse id="mouthTongue_${sfx}" cx="120" cy="105" rx="4.5" ry="1.8" fill="#fb7185"/>
      <rect x="115" y="100.8" width="10" height="1.7" rx="0.8" fill="#ffffff"/>
    </g>
    <path d="M120,38 C90,38 74,64 78,104 C84,78 96,58 118,48 Z" fill="url(#hg_${sfx})"/>
    <path d="M120,38 C150,38 166,64 162,104 C156,78 144,58 122,48 Z" fill="url(#hg_${sfx})"/>
    <path d="M88,56 Q104,44 118,48 M122,48 Q136,44 152,56" fill="none" stroke="#7c5349" stroke-width="2" stroke-linecap="round" opacity="0.65"/>
  </svg>`;
}

let t = 0;
function updateAvatarAnim(sfx) {
  const openG = document.getElementById(`eyesOpen_${sfx}`);
  const closedG = document.getElementById(`eyesClosed_${sfx}`);
  const mClosed = document.getElementById(`mouthClosed_${sfx}`);
  const mOpen = document.getElementById(`mouthOpen_${sfx}`);
  const mCav = document.getElementById(`mouthCav_${sfx}`);
  const mTongue = document.getElementById(`mouthTongue_${sfx}`);
  if (!openG || !mClosed || !mOpen) return;

  const blink = (t % 3.8) > 3.63;
  openG.style.display = blink ? "none" : "block";
  closedG.style.display = blink ? "block" : "none";

  const openAmt = aiState === "SPEAKING" ? Math.min(1, mouthPulse * 0.8 + Math.abs(Math.sin(t * 9.5)) * 0.25) : 0;
  if (openAmt < 0.1) {
    mClosed.style.display = "block";
    mOpen.style.display = "none";
  } else {
    mClosed.style.display = "none";
    mOpen.style.display = "block";
    const ry = 2 + openAmt * 5.2;
    mCav.setAttribute("ry", ry.toFixed(2));
    mTongue.setAttribute("cy", (102.5 + ry * 0.45).toFixed(2));
    mTongue.setAttribute("ry", (ry * 0.45).toFixed(2));
  }
}

function renderWave() {
  const c = document.getElementById("waveCanvas");
  if (!c || !inVoiceOverlay) return;
  const ctx = c.getContext("2d"), w = c.width, h = c.height, mid = h / 2;
  ctx.clearRect(0, 0, w, h);
  const active = aiState === "LISTENING" || aiState === "SPEAKING";
  const amp = active ? 8 + audioLevel * 18 + mouthPulse * 8 : aiState === "THINKING" ? 7 : 3;
  ["#22d3ee", "#ec4899", "#a855f7"].forEach((col, idx) => {
    ctx.beginPath(); ctx.strokeStyle = col; ctx.lineWidth = 2.2;
    for (let x = 0; x <= w; x += 4) {
      const y = mid + Math.sin(x * (0.03 + idx * 0.01) + t * (4 + idx)) * amp * Math.sin((x / w) * Math.PI);
      if (x === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.stroke();
  });
}

function animLoop() {
  if (animEnabled) {
    t += 0.03;
    updateAvatarAnim("h");
    if (inVoiceOverlay) { updateAvatarAnim("v"); renderWave(); }
  }
  audioLevel *= 0.9;
  mouthPulse *= 0.84;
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
    chat: "Hey! I'm right here—tell me whatever is on your mind today.",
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
function speakBubble(btn) { const r = btn.parentElement.dataset.raw || ""; if (bridge && r) { setState("SPEAKING"); bridge.speakText(r); } }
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
  ["homeAvatar", "voiceAvatar"].forEach(id => {
    const el = document.getElementById(id);
    if (el) { el.classList.remove("listening", "thinking", "speaking"); if (s !== "IDLE") el.classList.add(s.toLowerCase()); }
  });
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
window.onMouthPulse = () => { mouthPulse = 1.0; };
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
  mountGirlAvatar("homeAvatar", "h");
  mountGirlAvatar("voiceAvatar", "v");
  if (localStorage.getItem("baarish_theme") === "light") { document.body.classList.add("light-theme"); document.getElementById("toggleTheme").checked = true; }
  document.getElementById("toggleAnim").checked = animEnabled; document.body.classList.toggle("no-anim", !animEnabled);
  document.getElementById("etUserName").value = localStorage.getItem("baarish_user") || "";
  document.getElementById("chatInput").addEventListener("keydown", e => { if (e.key === "Enter") { e.preventDefault(); sendChat(); } });
  animLoop(); syncNativeState();
});
