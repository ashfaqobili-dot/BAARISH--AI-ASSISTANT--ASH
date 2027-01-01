const bridge = window.BaarishBridge || null;
let aiState = "IDLE";
let currentEmotion = "CALM";
let currentGender = "female";
let animEnabled = localStorage.getItem("baarish_anim") !== "0";
let audioLevel = 0.2;
let mouthPulse = 0;
let inVoiceOverlay = false;
let isMuted = false;
let lastUserPrompt = "";
let pendingPhoto = null;
let chats = JSON.parse(localStorage.getItem("baarish_chats") || "[]");
let activeChatId = null;
let neuralNodes = [];
let ptrX = -999, ptrY = -999;
let lastNeuralDraw = 0;

function injectSciFiTheme() {
  if (document.getElementById("scifiCss")) return;
  const st = document.createElement("style");
  st.id = "scifiCss";
  st.textContent = `
    #baarishBoot { position:fixed; inset:0; z-index:99999; background:radial-gradient(circle at center, #071426 0%, #02050e 75%); display:flex; flex-direction:column; align-items:center; justify-content:center; gap:18px; transition:opacity 0.35s ease; }
    #baarishBoot.hide { opacity:0; pointer-events:none; }
    .boot-corner { position:absolute; width:22px; height:22px; border-color:rgba(34,211,238,0.55); border-style:solid; }
    .bc-tl { top:18px; left:18px; border-width:2px 0 0 2px; } .bc-tr { top:18px; right:18px; border-width:2px 2px 0 0; }
    .bc-bl { bottom:18px; left:18px; border-width:0 0 2px 2px; } .bc-br { bottom:18px; right:18px; border-width:0 2px 2px 0; }
    .boot-stage { position:relative; width:190px; height:190px; display:flex; align-items:center; justify-content:center; }
    .boot-rays { position:absolute; inset:-40px; border-radius:50%; background:repeating-conic-gradient(from 0deg, rgba(34,211,238,0.22) 0deg 3deg, transparent 3deg 15deg); -webkit-mask-image:radial-gradient(circle, #000 10%, transparent 68%); animation:hudSpin 12s linear infinite; will-change:transform; }
    .boot-orbit { position:absolute; inset:8px; will-change:transform; animation:hudSpin 3.2s linear infinite; }
    .boot-orbit-rev { position:absolute; inset:22px; will-change:transform; animation:hudSpinRev 2.4s linear infinite; }
    .boot-core { width:68px; height:68px; border-radius:50%; background:radial-gradient(circle, #67e8f9, #0284c7 65%, #082f49); border:2px solid #a5f3fc; box-shadow:0 0 28px rgba(34,211,238,0.85), 0 0 60px rgba(56,189,248,0.35); display:flex; align-items:center; justify-content:center; font-family:monospace; font-size:17px; font-weight:800; color:#fff; letter-spacing:1px; animation:bootPulse 1.1s ease-in-out infinite; }
    .boot-title { font-family:monospace; font-size:24px; font-weight:800; letter-spacing:5px; color:#e0f2fe; text-shadow:0 0 14px rgba(34,211,238,0.55); }
    .boot-dev { font-family:monospace; font-size:11px; letter-spacing:3px; color:#38bdf8; opacity:0.85; margin-top:-10px; }
    .boot-bar-wrap { width:210px; height:4px; border-radius:99px; background:rgba(30,41,59,0.9); overflow:hidden; border:1px solid rgba(56,189,248,0.28); }
    .boot-bar-fill { width:0%; height:100%; background:linear-gradient(90deg, #22d3ee, #a855f7); transition:width 0.12s linear; }
    .boot-status { font-family:monospace; font-size:10.5px; letter-spacing:1.6px; color:#94a3b8; }
    @keyframes bootPulse { 0%,100%{transform:scale(0.96)} 50%{transform:scale(1.06)} }
    .cyber-grid-bg { position:fixed; inset:0; pointer-events:none; z-index:0; background-image:linear-gradient(rgba(34,211,238,0.04) 1px, transparent 1px), linear-gradient(90deg, rgba(34,211,238,0.04) 1px, transparent 1px); background-size:36px 36px; -webkit-mask-image:radial-gradient(circle at 50% 45%, #000 28%, transparent 80%); }
    #neuralBgCanvas { position:fixed; inset:0; width:100%; height:100%; pointer-events:none; z-index:0; opacity:0.8; }
    body.light-theme #neuralBgCanvas, body.light-theme .cyber-grid-bg { opacity:0.12; }
    .quick-chips { display:flex; flex-wrap:wrap; justify-content:center; gap:8px; padding:10px 6px 4px; animation:fadeIn 0.25s ease; }
    .q-chip { padding:7px 12px; border-radius:99px; font-size:12px; font-weight:600; color:#e2e8f0; background:rgba(15,23,42,0.72); border:1px solid rgba(56,189,248,0.35); cursor:pointer; }
    .hero.compact ~ .quick-chips { display:none !important; }
    .diag-grid { display:grid; grid-template-columns:1fr 1fr; gap:8px; }
    .diag-pill { padding:8px 10px; border-radius:12px; font-size:11.5px; font-weight:600; background:rgba(15,23,42,0.62); border:1px solid rgba(56,189,248,0.22); display:flex; align-items:center; justify-content:space-between; }
    .diag-pill.ok { border-color:rgba(52,211,153,0.45); color:#34d399; }
    .diag-pill.off { border-color:rgba(248,113,113,0.45); color:#fca5a5; }
    .profile-hero { border:1px solid rgba(56,189,248,0.38) !important; }
    .profile-hero .avatar { width:76px; height:76px; padding:2px; border:2px solid #22d3ee; overflow:hidden; }
    .msg.ai { border:1px solid rgba(56,189,248,0.38); }
    .msg.user { background:linear-gradient(135deg, rgba(14,165,233,0.85), rgba(168,85,247,0.85)); border:1px solid rgba(236,72,153,0.4); }
    body.ash-theme .msg.user { background:linear-gradient(135deg, rgba(2,132,199,0.9), rgba(59,130,246,0.9)); border-color:rgba(56,189,248,0.55); }
    .hud-ring { position:absolute; inset:-14px; pointer-events:none; z-index:3; will-change:transform; animation:hudSpin 16s linear infinite; opacity:0.75; }
    .hud-ring-inner { position:absolute; inset:-6px; pointer-events:none; z-index:3; will-change:transform; animation:hudSpinRev 10s linear infinite; opacity:0.65; }
    .avatar-stage.thinking .hud-ring { animation-duration:3s; opacity:1; }
    .avatar-stage.speaking .hud-ring-inner { animation-duration:3.5s; opacity:1; }
    .hero.compact .hud-ring, .hero.compact .hud-ring-inner, .hero.compact .hud-telemetry { display:none; }
    .hud-telemetry { font-family:monospace; font-size:9.5px; letter-spacing:1.1px; color:#38bdf8; background:rgba(3,7,18,0.72); border:1px solid rgba(56,189,248,0.35); padding:3px 10px; border-radius:99px; margin-top:4px; text-transform:uppercase; }
    body.thinking-blur .topbar, body.thinking-blur .chat-scroll, body.thinking-blur .composer, body.thinking-blur .bottom-nav, body.thinking-blur #photoPreviewBar { filter:blur(8px); transition:filter 0.2s ease; }
    @keyframes hudSpin { from{transform:rotate(0deg)} to{transform:rotate(360deg)} }
    @keyframes hudSpinRev { from{transform:rotate(360deg)} to{transform:rotate(0deg)} }
  `;
  document.head.appendChild(st);
}
function showBaarishBoot() {
  if (inVoiceOverlay || sessionStorage.getItem("baarish_booted") === "1") return;
  sessionStorage.setItem("baarish_booted", "1");
  const boot = document.createElement("div");
  boot.id = "baarishBoot";
  boot.innerHTML = `
    <div class="boot-corner bc-tl"></div><div class="boot-corner bc-tr"></div>
    <div class="boot-corner bc-bl"></div><div class="boot-corner bc-br"></div>
    <div class="boot-stage">
      <div class="boot-rays"></div>
      <svg class="boot-orbit" viewBox="0 0 100 100"><circle cx="50" cy="50" r="46" fill="none" stroke="#22d3ee" stroke-width="1.3" stroke-dasharray="18 8 4 8"/><ellipse cx="50" cy="50" rx="44" ry="20" fill="none" stroke="#38bdf8" stroke-width="1" transform="rotate(35 50 50)"/></svg>
      <svg class="boot-orbit-rev" viewBox="0 0 100 100"><circle cx="50" cy="50" r="38" fill="none" stroke="#ec4899" stroke-width="1.1" stroke-dasharray="12 10"/><ellipse cx="50" cy="50" rx="42" ry="18" fill="none" stroke="#a855f7" stroke-width="0.9" transform="rotate(-35 50 50)"/></svg>
      <div class="boot-core">B 2.0</div>
    </div>
    <div class="boot-title">BAARISH 2.0</div>
    <div class="boot-dev">DEVELOPED BY ASHFAQ</div>
    <div class="boot-bar-wrap"><div id="bootFill" class="boot-bar-fill"></div></div>
    <div id="bootMsg" class="boot-status">ASSEMBLING NEURAL CORE • 0%</div>
  `;
  document.body.appendChild(boot);

  let pct = 0;
  const finish = () => {
    clearInterval(tm);
    boot.classList.add("hide");
    setTimeout(() => boot.remove(), 350);
  };
  boot.onclick = finish;
  const tm = setInterval(() => {
    if (inVoiceOverlay) { finish(); return; }
    pct = Math.min(100, pct + 14);
    const fill = document.getElementById("bootFill"), msg = document.getElementById("bootMsg");
    if (fill) fill.style.width = `${pct}%`;
    if (msg) {
      msg.textContent = pct < 45 ? `ASSEMBLING NEURAL CORE • ${pct}%` : pct < 90 ? `VOICE MATRIX ONLINE • ${pct}%` : `SYSTEM READY • 100%`;
    }
    if (pct >= 100) setTimeout(finish, 240);
  }, 160);
}

function mountHudRing(containerId, idx) {
  const host = document.getElementById(containerId);
  if (!host || host.querySelector(".hud-ring")) return;
  const ring = document.createElement("div"); ring.className = "hud-ring";
  ring.innerHTML = `<svg viewBox="0 0 100 100" width="100%" height="100%"><circle cx="50" cy="50" r="47" fill="none" stroke="#22d3ee" stroke-width="0.8" stroke-dasharray="14 6 4 6"/><circle cx="50" cy="50" r="44" fill="none" stroke="#ec4899" stroke-width="0.6" stroke-dasharray="2 5"/></svg>`;
  const inner = document.createElement("div"); inner.className = "hud-ring-inner";
  inner.innerHTML = `<svg viewBox="0 0 100 100" width="100%" height="100%"><circle cx="50" cy="50" r="46" fill="none" stroke="#38bdf8" stroke-width="0.9" stroke-dasharray="24 18"/></svg>`;
  host.appendChild(ring); host.appendChild(inner);
  ensureEmotionBadge(containerId, "emoBadge_" + idx);
}

function updateHudTelemetry() {
  let tel = document.getElementById("hudTelemetry");
  const copy = document.querySelector(".hero-copy");
  if (!tel && copy) { tel = document.createElement("div"); tel.id = "hudTelemetry"; tel.className = "hud-telemetry"; copy.appendChild(tel); }
  if (!tel) return;
  const name = currentGender === "male" ? "ASH.CORE" : "BAARISH.CORE";
  const act = { IDLE: "STANDBY • READY", LISTENING: "MIC.CAPTURE • ACTIVE", THINKING: "NEURAL.PROCESS • THINKING", SPEAKING: "VOICE.SYNTH • STREAMING" }[aiState] || "ONLINE";
  tel.textContent = `${name} | ${act} | EMO:${currentEmotion}`;
}

function setImgSafe(el, pngName) {
  if (!el || el.dataset.target === pngName) return;
  el.dataset.target = pngName;
  el.onerror = () => {
    if (el.src.endsWith(".png")) el.src = pngName.replace(".png", ".jpg");
    else if (el.src.endsWith(".jpg")) { el.onerror = null; el.src = pngName.replace(".png", ".jpeg"); }
  };
  el.src = pngName;
}

function ensureEmotionBadge(containerId, badgeId) {
  const host = document.getElementById(containerId); if (!host) return null;
  let b = document.getElementById(badgeId);
  if (!b) {
    b = document.createElement("div"); b.id = badgeId;
    b.style.cssText = "position:absolute;top:6px;right:6px;z-index:5;width:30px;height:30px;border-radius:50%;background:rgba(11,16,32,0.88);border:1px solid rgba(56,189,248,0.55);display:flex;align-items:center;justify-content:center;font-size:15px;box-shadow:0 0 10px rgba(0,0,0,0.5);pointer-events:none;";
    host.appendChild(b);
  }
  return b;
}

function applyEmotionVisuals() {
  const emoGlow = {
    ANGRY: "radial-gradient(circle, rgba(239,68,68,0.6), rgba(249,115,22,0.28), transparent 72%)",
    SAD: "radial-gradient(circle, rgba(59,130,246,0.55), rgba(30,64,175,0.28), transparent 72%)",
    HAPPY: "radial-gradient(circle, rgba(250,204,21,0.52), rgba(34,211,238,0.28), transparent 72%)",
    CARING: "radial-gradient(circle, rgba(236,72,153,0.55), rgba(168,85,247,0.28), transparent 72%)"
  }[currentEmotion];
  const badgeIcon = { ANGRY: "💢", SAD: "🫂", HAPPY: "🙌", CARING: "💗" }[currentEmotion]
    || { LISTENING: "🎙️", THINKING: "🤔", SPEAKING: "👋" }[aiState] || "✨";

  ["homeAvatar", "voiceAvatar"].forEach((id, i) => {
    const el = document.getElementById(id); if (!el) return;
    const aura = el.querySelector(".avatar-aura");
    if (aura) aura.style.background = emoGlow || "";
    const b = ensureEmotionBadge(id, "emoBadge_" + i);
    if (b) b.textContent = badgeIcon;
  });
  updateHudTelemetry();
}

function applyPersonaVisuals(g) {
  currentGender = g === "male" ? "male" : "female";
  document.body.classList.toggle("ash-theme", currentGender === "male");
  const prefix = currentGender === "male" ? "ash" : "baarish";
  const isCompact = document.getElementById("heroSection")?.classList.contains("compact");
  const titleEl = document.getElementById("heroTitle");
  if (titleEl) titleEl.textContent = currentGender === "male" ? "Hello, I'm Ash." : "Hello, I'm Baarish.";
  setImgSafe(document.getElementById("homeImg"), isCompact ? `${prefix}_circle.png` : `${prefix}_stage.png`);
  setImgSafe(document.getElementById("voiceImg"), `${prefix}_circle.png`);
  setImgSafe(document.getElementById("profAvatarImg"), `${prefix}_circle.png`);
  updateHudTelemetry();
}
function initNeuralBg() {
  if (!document.querySelector(".cyber-grid-bg")) {
    const g = document.createElement("div"); g.className = "cyber-grid-bg"; document.body.prepend(g);
  }
  if (!document.getElementById("neuralBgCanvas")) {
    const cv = document.createElement("canvas"); cv.id = "neuralBgCanvas"; document.body.prepend(cv);
    const resize = () => { cv.width = window.innerWidth; cv.height = window.innerHeight; };
    resize(); window.addEventListener("resize", resize);
    const cols = ["#22d3ee", "#38bdf8", "#a855f7", "#ec4899"];
    neuralNodes = Array.from({ length: 20 }, (_, i) => ({
      x: Math.random() * cv.width, y: Math.random() * cv.height,
      vx: (Math.random() - 0.5) * 0.65, vy: (Math.random() - 0.5) * 0.65,
      r: 1.5 + Math.random() * 1.6, col: cols[i % cols.length]
    }));
    document.addEventListener("pointermove", (e) => { ptrX = e.clientX; ptrY = e.clientY; }, { passive: true });
  }
}

function renderNeuralBg() {
  if (document.hidden || inVoiceOverlay) return;
  const homeActive = document.getElementById("view-home")?.classList.contains("active");
  if (!homeActive) return;
  const cv = document.getElementById("neuralBgCanvas");
  if (!cv || !neuralNodes.length) return;
  const ctx = cv.getContext("2d"), w = cv.width, h = cv.height;
  ctx.clearRect(0, 0, w, h);
  const boost = aiState === "THINKING" ? 2.1 : aiState === "SPEAKING" ? 1.5 + mouthPulse : 1.0;
  for (let i = 0; i < neuralNodes.length; i++) {
    const n = neuralNodes[i];
    n.x += n.vx * boost; n.y += n.vy * boost;
    if (n.x < 0 || n.x > w) n.vx *= -1;
    if (n.y < 0 || n.y > h) n.vy *= -1;
    if (ptrX > 0) {
      const dx = ptrX - n.x, dy = ptrY - n.y, d = Math.hypot(dx, dy);
      if (d < 120 && d > 8) { n.x += dx * 0.005; n.y += dy * 0.005; }
    }
    ctx.beginPath(); ctx.fillStyle = n.col; ctx.arc(n.x, n.y, n.r, 0, Math.PI * 2); ctx.fill();
    for (let j = i + 1; j < neuralNodes.length; j++) {
      const m = neuralNodes[j], dist = Math.hypot(n.x - m.x, n.y - m.y);
      if (dist < 105) {
        ctx.beginPath(); ctx.strokeStyle = `rgba(56,189,248,${(1 - dist / 105) * 0.2})`;
        ctx.lineWidth = 0.8; ctx.moveTo(n.x, n.y); ctx.lineTo(m.x, m.y); ctx.stroke();
      }
    }
  }
}

let t = 0;
function renderWave() {
  const c = document.getElementById("waveCanvas"); if (!c || !inVoiceOverlay) return;
  const ctx = c.getContext("2d"), w = c.width, h = c.height, mid = h / 2;
  ctx.clearRect(0, 0, w, h);
  const active = aiState === "LISTENING" || aiState === "SPEAKING";
  const amp = active ? 8 + audioLevel * 18 + mouthPulse * 9 : aiState === "THINKING" ? 7 : 3;
  ["#22d3ee", "#ec4899", "#a855f7"].forEach((col, idx) => {
    ctx.beginPath(); ctx.strokeStyle = col; ctx.lineWidth = 2.2;
    for (let x = 0; x <= w; x += 6) {
      const y = mid + Math.sin(x * (0.03 + idx * 0.01) + t * (4 + idx)) * amp * Math.sin((x / w) * Math.PI);
      if (x === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.stroke();
  });
}

function animLoop(now) {
  if (animEnabled && !document.hidden) {
    t += 0.035;
    if (!lastNeuralDraw || (now - lastNeuralDraw) >= 32) {
      lastNeuralDraw = now;
      renderNeuralBg();
    }
    const sc = 1.36 + (aiState === "SPEAKING" ? mouthPulse * 0.09 : aiState === "LISTENING" ? audioLevel * 0.06 : 0);
    const vImg = document.getElementById("voiceImg");
    if (inVoiceOverlay) { renderWave(); if (vImg) vImg.style.transform = `scale(${sc.toFixed(3)})`; }
    const hImg = document.getElementById("homeImg");
    if (hImg && aiState === "SPEAKING") {
      const isComp = document.getElementById("heroSection")?.classList.contains("compact");
      hImg.style.transform = isComp ? `scale(${(1.36 + mouthPulse * 0.08).toFixed(3)})` : `scale(${(1 + mouthPulse * 0.03).toFixed(3)})`;
    } else if (hImg) hImg.style.transform = "";
  }
  audioLevel *= 0.9; mouthPulse *= 0.85;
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
  setTyping(false); setState("IDLE");
  document.getElementById("chatMessages").innerHTML = "";
  document.getElementById("heroSection").classList.remove("compact");
  currentEmotion = "CALM"; applyEmotionVisuals(); applyPersonaVisuals(currentGender);
  clearPhoto(); nativeCall("clearNativeHistory"); switchTab("home"); showToast("New chat started");
}

function launchExplore(mode) {
  if (mode === "image") { switchTab("home"); pickPhoto(); return; }
  const prompts = {
    chat: "Hey! I'm right here—tell me whatever is on your mind today.",
    study: "Act as my AI Study Partner. Ask me what subject I'm studying and explain it clearly.",
    code: "Act as my Coding Assistant. Ask what language or coding bug I need help with.",
    research: "Ask me for nearby restaurants on Google Maps, LinkedIn notifications, or Gmail!",
    planner: "Ask me to edit your Google Calendar, save a note, or set a reminder to call someone!",
    reminder: "Tell me to turn on hotspot, bluetooth, brightness, airplane mode, or speed dial!"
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
  applyPersonaVisuals(currentGender);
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
        i += 10; cDiv.innerHTML = renderMarkdown(text.slice(0, i)); scrollChat();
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
  applyPersonaVisuals(currentGender); nativeCall("clearNativeHistory"); renderHistoryList(); showToast("History cleared");
}

function renderSpeedDials() {
  const box = document.getElementById("speedDialList");
  if (!box || !bridge?.getSpeedDials) return;
  box.innerHTML = "";
  try {
    const items = JSON.parse(bridge.getSpeedDials());
    if (!items.length) { box.innerHTML = `<span class="muted">No speed dials added yet.</span>`; return; }
    items.forEach(it => {
      const r = document.createElement("div");
      r.className = "row-between";
      r.style.cssText = "padding:6px 10px;border-radius:10px;background:rgba(15,23,42,0.55);border:1px solid rgba(56,189,248,0.2);font-size:13px;";
      r.innerHTML = `<span>⚡ <strong>${escapeHtml(it.name)}</strong> → ${escapeHtml(it.number)}</span><button class="mini-btn danger">✕</button>`;
      r.querySelector("button").onclick = () => removeSpeedDial(it.name);
      box.appendChild(r);
    });
  } catch (_) {}
}

function addSpeedDial() {
  const n = document.getElementById("sdName").value.trim();
  const num = document.getElementById("sdNum").value.trim();
  if (!n || !num) { showToast("Enter both slot/name and number"); return; }
  bridge?.addSpeedDial?.(n, num);
  document.getElementById("sdName").value = ""; document.getElementById("sdNum").value = "";
  renderSpeedDials(); showToast(`Speed dial '${n}' saved`);
}

function removeSpeedDial(name) { bridge?.deleteSpeedDial?.(name); renderSpeedDials(); showToast("Removed speed dial"); }
function saveAppAwake(v) { bridge?.setAppAwakeMinutes?.(parseInt(v, 10) || 0); showToast(v === "0" ? "App awake timer off" : `Screen kept awake ${v} min`); }
function savePhoneTimeout(v) { bridge?.setPhoneTimeoutMinutes?.(parseInt(v, 10) || 2); }
function openVoiceMode() {
  inVoiceOverlay = true; isMuted = false; applyPersonaVisuals(currentGender);
  document.getElementById("btnVoiceMute").textContent = "🔇 Mute";
  document.getElementById("voiceOverlay").classList.remove("hidden");
  document.getElementById("voiceLiveText").textContent = "Listening...";
  setState("LISTENING"); bridge?.startVoiceMode();
}
function closeVoiceMode() { inVoiceOverlay = false; document.getElementById("voiceOverlay").classList.add("hidden"); setState("IDLE"); bridge?.stopVoiceMode(); }
function toggleVoiceMute() { isMuted = !isMuted; document.getElementById("btnVoiceMute").textContent = isMuted ? "🎙️ Unmute" : "🔇 Mute"; bridge?.setVoiceMuted(isMuted); }

function setState(s) {
  aiState = s;
  document.body.classList.toggle("thinking-blur", s === "THINKING");
  const lbl = { IDLE: "● Ready", LISTENING: "● Listening...", THINKING: "● Thinking...", SPEAKING: "● Speaking..." }[s] || "● Ready";
  document.getElementById("homeStatusPill").textContent = lbl;
  document.getElementById("voiceStateLabel").textContent = lbl.replace("● ", "");
  ["homeAvatar", "voiceAvatar"].forEach(id => {
    const el = document.getElementById(id);
    if (el) { el.classList.remove("listening", "thinking", "speaking"); if (s !== "IDLE") el.classList.add(s.toLowerCase()); }
  });
  applyEmotionVisuals();
}

function setTyping(on) { document.getElementById("typingIndicator").classList.toggle("hidden", !on); scrollChat(); }
function toggleWake() { bridge?.toggleWakeService(); setTimeout(syncNativeState, 350); }
function toggleThemeMode(l) { document.body.classList.toggle("light-theme", l); localStorage.setItem("baarish_theme", l ? "light" : "dark"); }
function toggleAnimPref(on) { animEnabled = on; document.body.classList.toggle("no-anim", !on); localStorage.setItem("baarish_anim", on ? "1" : "0"); }
function updateSpeedLabel(v) { document.getElementById("speedVal").textContent = `${v}x`; }
function pickGender(g) { bridge?.setVoiceGender?.(g); updateGenderButtons(g); applyPersonaVisuals(g); showToast(g === "male" ? "Male (Ash) active!" : "Female (Baarish) active!"); }
function updateGenderButtons(g) { document.getElementById("btnVoiceFemale")?.classList.toggle("primary", g !== "male"); document.getElementById("btnVoiceMale")?.classList.toggle("primary", g === "male"); }
function saveVoicePrefs() { bridge?.saveVoiceSettings(document.getElementById("selLang").value, parseFloat(document.getElementById("rangeSpeed").value)); }
function saveUserName() { const n = document.getElementById("etUserName").value.trim(); localStorage.setItem("baarish_user", n); bridge?.setUserName?.(n); showToast("Profile saved"); }
function nativeCall(fn) { if (bridge && typeof bridge[fn] === "function") bridge[fn](); }

function upgradeProfileView() {
  const av = document.querySelector("#view-profile .profile-hero .avatar");
  if (av && !document.getElementById("profAvatarImg")) {
    av.innerHTML = `<img id="profAvatarImg" src="baarish_circle.png" style="width:100%;height:100%;object-fit:cover;border-radius:50%;transform:scale(1.36);" />`;
  }
  const prof = document.getElementById("view-profile");
  if (prof && !document.getElementById("profDiagCard")) {
    const wipeCard = prof.querySelector(".danger-btn")?.closest(".card");
    const card = document.createElement("div");
    card.id = "profDiagCard"; card.className = "card glass";
    card.innerHTML = `<div class="row-between"><span class="set-title">System Diagnostics</span><span id="profMemCount" class="pro-badge">0 Memories</span></div><div id="diagPills" class="diag-grid"></div><div style="display:flex;gap:6px;"><button class="action-btn primary" style="flex:1;" onclick="bridge?.runGuidedSetup?.()">⚡ Setup</button><button class="action-btn" style="flex:1;" onclick="bridge?.openVoiceIdSetup?.()">🔐 Voice ID</button><button class="action-btn" style="flex:1;" onclick="bridge?.checkUpdates?.()">🔄 Update</button></div>`;
    if (wipeCard) prof.insertBefore(card, wipeCard); else prof.appendChild(card);
  }
}

function mountQuickChips() {
  const home = document.getElementById("view-home"), hero = document.getElementById("heroSection");
  if (!home || !hero || document.getElementById("quickChips")) return;
  const bar = document.createElement("div"); bar.id = "quickChips"; bar.className = "quick-chips";
  const items = [
    ["☀️ Briefing", "Give me my daily briefing"],
    ["💬 WhatsApp", "Catch me up on WhatsApp"],
    ["💸 Expenses", "How much did I spend this week?"],
    ["👁️ See Screen", "What's on my screen?"]
  ];
  items.forEach(([lbl, prompt]) => {
    const b = document.createElement("button"); b.className = "q-chip"; b.textContent = lbl;
    b.onclick = () => { document.getElementById("chatInput").value = prompt; sendChat(); };
    bar.appendChild(b);
  });
  hero.insertAdjacentElement("afterend", bar);
}

function syncNativeState() {
  if (!bridge) return;
  try {
    const st = JSON.parse(bridge.getNativeState());
    document.getElementById("homeWakeBadge").classList.toggle("on", !!st.wakeOn);
    document.getElementById("wakeBadgeText").textContent = st.wakeOn ? "Wake: ON" : "Wake: OFF";
    document.getElementById("toggleWakeWord").checked = !!st.wakeOn;
    document.getElementById("selLang").value = st.lang || "en-IN";
    document.getElementById("rangeSpeed").value = st.speed || 1.12; updateSpeedLabel(st.speed || 1.12);
    document.getElementById("selAppAwake").value = String(st.appAwakeMins || 0);
    document.getElementById("selPhoneTimeout").value = String(st.phoneTimeoutMins || 2);
    if (st.userName) { document.getElementById("etUserName").value = st.userName; localStorage.setItem("baarish_user", st.userName); }
    const pp = document.getElementById("profProvider"), pwd = document.getElementById("profWakeDebug"), pmc = document.getElementById("profMemCount");
    if (pp) pp.textContent = st.provider ? `${st.provider} • ${st.model || ""}` : "-";
    if (pwd) pwd.textContent = st.wakeDebug || "Waiting...";
    if (pmc) pmc.textContent = `${st.memCount || 0} Memories`;
    const dp = document.getElementById("diagPills");
    if (dp) {
      const p = (lbl, ok) => `<div class="diag-pill ${ok ? "ok" : "off"}"><span>${lbl}</span><span>${ok ? "✅" : "❌"}</span></div>`;
      dp.innerHTML = p("Finger Ctrl", !!st.accOn) + p("Overlay", !!st.ovlOn) + p("Battery", !!st.batOn) + p("Wake", !!st.wakeOn) + p("Voice ID", !!st.voiceIdOn) + p("Offline Vosk", true);
    }
    const g = st.gender || "female";
    updateGenderButtons(g); applyPersonaVisuals(g); renderSpeedDials();
  } catch (_) {}
}

function showToast(msg) {
  let el = document.getElementById("toast");
  if (!el) { el = document.createElement("div"); el.id = "toast"; document.body.appendChild(el); }
  el.style.cssText = "position:fixed;top:66px;bottom:auto;left:50%;transform:translateX(-50%);background:rgba(8,14,34,0.94);color:#f8fafc;border:1px solid rgba(34,211,238,0.55);box-shadow:0 4px 20px rgba(0,0,0,0.5);padding:8px 16px;border-radius:99px;font-size:12.5px;z-index:9999;pointer-events:none;transition:opacity 0.25s;";
  el.textContent = msg; el.style.opacity = "1"; el.classList.remove("hidden");
  clearTimeout(window._toastTm);
  window._toastTm = setTimeout(() => { el.style.opacity = "0"; setTimeout(() => el.classList.add("hidden"), 250); }, 2000);
}

window.onNativeStateSync = syncNativeState;
window.onMouthPulse = () => { mouthPulse = 1.0; };
window.onAudioRms = (lvl) => { audioLevel = Math.max(0.1, Math.min(1.0, Number(lvl) || 0.2)); };
window.onEmotionChange = (emo) => { currentEmotion = emo || "CALM"; applyEmotionVisuals(); };
window.onAiStateChange = (s) => { setState(s || "IDLE"); };
window.onPhotoSelected = (b64, mime) => {
  pendingPhoto = { b64, mime };
  document.getElementById("photoPreviewBar")?.classList.remove("hidden");
  const img = document.getElementById("photoThumb");
  if (img) img.src = `data:${mime};base64,${b64}`;
};
window.onVoiceRecognized = (u) => { const el = document.getElementById("voiceLiveText"); if (el) el.textContent = u; addMessage("user", u, true, false); };
window.onAiReply = (text, isVoice) => { setTyping(false); if (isVoice) { const el = document.getElementById("voiceLiveText"); if (el) el.textContent = text; } addMessage("ai", text, true, true); };
window.onVoiceClosed = () => { inVoiceOverlay = false; document.getElementById("voiceOverlay")?.classList.add("hidden"); setState("IDLE"); };

window.addEventListener("DOMContentLoaded", () => {
  injectSciFiTheme(); showBaarishBoot(); initNeuralBg(); upgradeProfileView(); mountQuickChips();
  mountHudRing("homeAvatar", 0); mountHudRing("voiceAvatar", 1);
  if (localStorage.getItem("baarish_theme") === "light") toggleThemeMode(true);
  if (!animEnabled) toggleAnimPref(false);
  const savedUser = localStorage.getItem("baarish_user");
  if (savedUser && document.getElementById("etUserName")) document.getElementById("etUserName").value = savedUser;
  document.getElementById("chatInput")?.addEventListener("keydown", (e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); sendChat(); } });
  document.querySelector(".composer")?.addEventListener("click", (e) => { if (e.target.closest("button")) return; document.getElementById("chatInput")?.focus(); bridge?.focusKeyboard?.(); });
  document.getElementById("chatInput")?.addEventListener("focus", () => { bridge?.focusKeyboard?.(); });
  applyEmotionVisuals(); applyPersonaVisuals(currentGender); syncNativeState(); requestAnimationFrame(animLoop);
});




