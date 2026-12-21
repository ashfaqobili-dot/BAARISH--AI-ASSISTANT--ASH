const bridge = window.BaarishBridge || null;
let aiState = "IDLE"; // IDLE, LISTENING, THINKING, SPEAKING
let animEnabled = true;
let audioLevel = 0.2;
let inVoiceOverlay = false;
let isMuted = false;
let lastUserPrompt = "";
let chats = JSON.parse(localStorage.getItem("baarish_chats") || "[]");
let activeChatId = null;

// ===== 3D REALISTIC PARTICLE & PLASMA ORB =====
const particles = Array.from({ length: 120 }, (_, i) => {
  const phi = Math.acos(1 - (2 * (i + 0.5)) / 120);
  const theta = Math.PI * (1 + Math.sqrt(5)) * i;
  return { phi, theta, size: 1 + (i % 3) * 0.6, speed: 0.4 + (i % 5) * 0.12 };
});

let t = 0;
function renderOrb(canvasId) {
  const c = document.getElementById(canvasId);
  if (!c) return;
  const ctx = c.getContext("2d");
  const w = c.width, h = c.height, cx = w / 2, cy = h / 2;
  ctx.clearRect(0, 0, w, h);

  const palette = {
    IDLE: ["59,130,246", "139,92,246", "34,211,238"],
    LISTENING: ["34,211,238", "59,130,246", "165,243,252"],
    THINKING: ["168,85,247", "236,72,153", "99,102,241"],
    SPEAKING: ["16,185,129", "34,211,238", "59,130,246"]
  }[aiState] || ["59,130,246", "139,92,246", "34,211,238"];

  const speedMult = aiState === "THINKING" ? 2.4 : aiState === "LISTENING" || aiState === "SPEAKING" ? 1.7 : 0.8;
  const pulse = 1 + Math.sin(t * 2.4) * 0.04 + (aiState === "LISTENING" || aiState === "SPEAKING" ? audioLevel * 0.14 : 0);
  const baseR = (w * 0.3) * pulse;

  ctx.save();
  ctx.globalCompositeOperation = "lighter";

  // Volumetric core glow
  const core = ctx.createRadialGradient(cx, cy, baseR * 0.05, cx, cy, baseR * 1.45);
  core.addColorStop(0, `rgba(${palette[2]}, 0.92)`);
  core.addColorStop(0.38, `rgba(${palette[0]}, 0.55)`);
  core.addColorStop(0.7, `rgba(${palette[1]}, 0.22)`);
  core.addColorStop(1, "rgba(0,0,0,0)");
  ctx.fillStyle = core;
  ctx.beginPath();
  ctx.arc(cx, cy, baseR * 1.45, 0, Math.PI * 2);
  ctx.fill();

  // Flowing holographic plasma rings
  for (let r = 0; r < 3; r++) {
    ctx.save();
    ctx.translate(cx, cy);
    ctx.rotate(t * (0.45 + r * 0.22) * (r % 2 === 0 ? 1 : -1) * speedMult);
    ctx.scale(1, 0.42 + r * 0.14);
    ctx.strokeStyle = `rgba(${palette[r]}, 0.48)`;
    ctx.lineWidth = w > 200 ? 2.4 : 1.6;
    ctx.beginPath();
    ctx.arc(0, 0, baseR * (1.02 + r * 0.08), 0, Math.PI * 2);
    ctx.stroke();
    ctx.restore();
  }

  // 3D projected orbiting particle sphere
  const rotY = t * 0.55 * speedMult;
  const rotX = Math.sin(t * 0.35) * 0.4;
  for (const p of particles) {
    const th = p.theta + rotY * p.speed;
    let x = Math.sin(p.phi) * Math.cos(th);
    let y = Math.cos(p.phi);
    let z = Math.sin(p.phi) * Math.sin(th);
    const y2 = y * Math.cos(rotX) - z * Math.sin(rotX);
    const z2 = y * Math.sin(rotX) + z * Math.cos(rotX);
    const depth = (z2 + 1.6) / 2.6;
    const sx = cx + x * baseR * 1.06;
    const sy = cy + y2 * baseR * 1.06;
    ctx.fillStyle = `rgba(${palette[z2 > 0 ? 2 : 1]}, ${0.25 + depth * 0.7})`;
    ctx.beginPath();
    ctx.arc(sx, sy, p.size * depth * (w > 200 ? 1.3 : 1), 0, Math.PI * 2);
    ctx.fill();
  }
  ctx.restore();
}

function renderWave() {
  const c = document.getElementById("waveCanvas");
  if (!c || !inVoiceOverlay) return;
  const ctx = c.getContext("2d");
  const w = c.width, h = c.height, mid = h / 2;
  ctx.clearRect(0, 0, w, h);

  const active = aiState === "LISTENING" || aiState === "SPEAKING";
  const amp = active ? 8 + audioLevel * 20 : aiState === "THINKING" ? 7 : 3;
  const colors = ["#22d3ee", "#818cf8", "#a855f7"];

  colors.forEach((col, idx) => {
    ctx.beginPath();
    ctx.strokeStyle = col;
    ctx.lineWidth = 2;
    for (let x = 0; x <= w; x += 4) {
      const env = Math.sin((x / w) * Math.PI);
      const y = mid + Math.sin(x * (0.03 + idx * 0.01) + t * (4 + idx)) * amp * env;
      if (x === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.stroke();
  });
}

function animLoop() {
  if (animEnabled) {
    t += 0.025;
    renderOrb("orbCanvas");
    if (inVoiceOverlay) {
      renderOrb("voiceOrbCanvas");
      renderWave();
    }
  }
  audioLevel *= 0.92;
  requestAnimationFrame(animLoop);
}

// ===== NAVIGATION & EXPLORE =====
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
  nativeCall("clearNativeHistory");
  switchTab("home");
  showToast("New chat started");
}

function launchExplore(mode) {
  const prompts = {
    chat: "Hey Baarish, let's chat! Ask me what's on my mind.",
    study: "Act as my AI Study Partner. Ask me what topic I'm studying and explain it simply with a quick quiz.",
    code: "Act as my Coding Assistant. Ask what language or problem I want help with.",
    image: "Act as an AI Image & Visual Prompt Helper. Ask what image idea I want to describe or create.",
    research: "Tell me what you want to open or look up—I can open YouTube, Gmail, or any app on your phone.",
    planner: "Help me make a simple Daily Planner for today. Ask me my top 3 tasks.",
    reminder: "Ask who I want to call, SMS, or WhatsApp right now."
  };
  startNewChat();
  document.getElementById("chatInput").value = prompts[mode] || "";
  if (mode === "chat" || mode === "research") {
    addMessage("ai", prompts[mode], false);
    document.getElementById("chatInput").value = "";
  } else {
    sendChat();
  }
}

// ===== CHAT, MARKDOWN & HISTORY =====
function escapeHtml(s) {
  return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
}

function renderMarkdown(text) {
  let html = escapeHtml(text);
  html = html.replace(/```([\s\S]*?)```/g, (_, code) => `<pre><code>${code.trim()}</code></pre>`);
  html = html.replace(/`([^`]+)`/g, "<code>$1</code>");
  html = html.replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
  html = html.replace(/\n/g, "<br>");
  return html;
}

function saveMessageToHistory(role, text) {
  if (!activeChatId) activeChatId = "chat_" + Date.now();
  let chat = chats.find(c => c.id === activeChatId);
  if (!chat) {
    chat = { id: activeChatId, title: text.slice(0, 42), messages: [], ts: Date.now() };
    chats.unshift(chat);
  }
  chat.messages.push({ role, text });
  chat.ts = Date.now();
  chats = chats.slice(0, 30);
  localStorage.setItem("baarish_chats", JSON.stringify(chats));
}

function addMessage(role, text, save = true, animateType = false) {
  document.getElementById("heroSection").classList.add("compact");
  const box = document.getElementById("chatMessages");
  const div = document.createElement("div");
  div.className = `msg ${role}`;

  if (role === "user") {
    div.textContent = text;
    lastUserPrompt = text;
  } else {
    const contentDiv = document.createElement("div");
    div.appendChild(contentDiv);

    const actions = document.createElement("div");
    actions.className = "msg-actions";
    actions.innerHTML = `<button class="msg-act" onclick="speakBubble(this)">🔊 Play</button><button class="msg-act" onclick="copyBubble(this)">📋 Copy</button><button class="msg-act" onclick="regenLast()">↻ Retry</button>`;
    actions.dataset.raw = text;
    div.appendChild(actions);

    if (animateType && text.length < 700) {
      let idx = 0;
      const timer = setInterval(() => {
        idx += 5;
        contentDiv.innerHTML = renderMarkdown(text.slice(0, idx));
        scrollChat();
        if (idx >= text.length) {
          clearInterval(timer);
          contentDiv.innerHTML = renderMarkdown(text);
        }
      }, 16);
    } else {
      contentDiv.innerHTML = renderMarkdown(text);
    }
  }

  box.appendChild(div);
  scrollChat();
  if (save) saveMessageToHistory(role, text);
}

function scrollChat() {
  const s = document.getElementById("chatScroll");
  s.scrollTop = s.scrollHeight;
}

function sendChat() {
  const input = document.getElementById("chatInput");
  const text = input.value.trim();
  if (!text) return;
  input.value = "";
  addMessage("user", text, true);
  setTyping(true);
  setState("THINKING");
  if (bridge) bridge.sendChat(text);
  else setTimeout(() => window.onAiReply("Connect inside the Baarish APK to chat with AI.", false), 400);
}

function regenLast() {
  if (!lastUserPrompt) return;
  setTyping(true);
  setState("THINKING");
  if (bridge) bridge.sendChat(lastUserPrompt);
}

function speakBubble(btn) {
  const raw = btn.parentElement.dataset.raw || "";
  if (bridge && raw) bridge.speakText(raw);
}

function copyBubble(btn) {
  const raw = btn.parentElement.dataset.raw || "";
  if (bridge) bridge.copyText(raw);
  else if (navigator.clipboard) navigator.clipboard.writeText(raw);
  showToast("Copied to clipboard");
}

function renderHistoryList() {
  const list = document.getElementById("historyList");
  list.innerHTML = "";
  if (!chats.length) {
    list.innerHTML = `<div class="card glass muted">No conversations saved yet.</div>`;
    return;
  }
  chats.forEach(c => {
    const item = document.createElement("div
