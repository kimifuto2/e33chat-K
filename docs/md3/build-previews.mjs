import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const DIR = path.dirname(fileURLToPath(import.meta.url));

/* ------------------------------------------------------------------ */
/* icons                                                               */
/* ------------------------------------------------------------------ */
const ICONS = {
  menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.6-3.6"/>',
  add: '<path d="M12 5v14M5 12h14"/>',
  close: '<path d="M6 6l12 12M18 6 6 18"/>',
  moon: '<path d="M20.5 14.2A8.5 8.5 0 0 1 9.8 3.5 8.5 8.5 0 1 0 20.5 14.2Z"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
  send: '<path fill="currentColor" stroke="none" d="M3.4 20.4l17.45-7.48a1 1 0 0 0 0-1.84L3.4 3.6a.993.993 0 0 0-1.39.91L2 9.12c0 .5.37.93.87.99L17 12 2.87 13.88c-.5.07-.87.5-.87 1l.01 4.61c0 .71.73 1.2 1.39.91z"/>',
  image: '<rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="8.5" cy="9.5" r="1.5"/><path d="m4 17 5-5 4 4 3-3 4 4"/>',
  emoji: '<circle cx="12" cy="12" r="9"/><path d="M8 14.5a4.5 4.5 0 0 0 8 0"/><circle cx="9" cy="10" r="1.1" fill="currentColor" stroke="none"/><circle cx="15" cy="10" r="1.1" fill="currentColor" stroke="none"/>',
  settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .34 1.87l.06.06-2.83 2.83-.06-.06a1.7 1.7 0 0 0-1.87-.34 1.7 1.7 0 0 0-1.03 1.56V21h-4v-.08A1.7 1.7 0 0 0 8.98 19.4a1.7 1.7 0 0 0-1.87.34l-.06.06-2.83-2.83.06-.06A1.7 1.7 0 0 0 4.62 15 1.7 1.7 0 0 0 3.06 14H3v-4h.08A1.7 1.7 0 0 0 4.6 8.97a1.7 1.7 0 0 0-.34-1.87l-.06-.06L7.03 4.2l.06.06a1.7 1.7 0 0 0 1.87.34A1.7 1.7 0 0 0 10 3.08V3h4v.08a1.7 1.7 0 0 0 1.03 1.54 1.7 1.7 0 0 0 1.87-.34l.06-.06 2.83 2.83-.06.06a1.7 1.7 0 0 0-.34 1.87A1.7 1.7 0 0 0 20.94 10H21v4h-.08A1.7 1.7 0 0 0 19.4 15Z"/>',
  more: '<circle cx="5" cy="12" r="1.8" fill="currentColor" stroke="none"/><circle cx="12" cy="12" r="1.8" fill="currentColor" stroke="none"/><circle cx="19" cy="12" r="1.8" fill="currentColor" stroke="none"/>',
  globe: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 2.7 4.5 5.7 4.5 9S15 18.3 12 21c-3-2.7-4.5-5.7-4.5-9S9 5.7 12 3Z"/>',
  users: '<path d="M16 19v-1.5a3.5 3.5 0 0 0-3.5-3.5h-4A3.5 3.5 0 0 0 5 17.5V19"/><circle cx="10.5" cy="8" r="3.2"/><path d="M18.5 19v-1.2a3.3 3.3 0 0 0-2.4-3.2M15.5 5.2a3.2 3.2 0 0 1 0 5.6"/>',
  back: '<path d="M19 12H5m6-6-6 6 6 6"/>',
  chevron: '<path d="m9 5 7 7-7 7"/>',
  down: '<path d="m6 9 6 6 6-6"/>',
  check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>',
  tune: '<path d="M4 7h10M18 7h2M4 17h2M10 17h10"/><circle cx="16" cy="7" r="2"/><circle cx="8" cy="17" r="2"/>',
  chat: '<path d="M4 5h16v11H9l-4 3v-3H4V5Z"/><path d="M8 10h8M8 13h5"/>',
  bell: '<path d="M6 16v-5a6 6 0 0 1 12 0v5l2 2H4l2-2Z"/><path d="M10 21h4"/>',
  palette: '<path d="M12 3a9 9 0 1 0 0 18h1.5a1.8 1.8 0 0 0 .4-3.55 1.8 1.8 0 0 1 1.4-3.2H17a4 4 0 0 0 4-4C21 6.5 17 3 12 3Z"/><circle cx="7.5" cy="11" r="1.1" fill="currentColor" stroke="none"/><circle cx="10" cy="7.2" r="1.1" fill="currentColor" stroke="none"/><circle cx="14.6" cy="7.2" r="1.1" fill="currentColor" stroke="none"/>',
  sliders: '<path d="M5 4v7m0 4v5M12 4v3m0 4v9M19 4v11m0 4v1"/><circle cx="5" cy="13" r="2"/><circle cx="12" cy="9" r="2"/><circle cx="19" cy="17" r="2"/>',
  shield: '<path d="m12 3 8 3v5c0 5-3.4 8.5-8 10-4.6-1.5-8-5-8-10V6l8-3Z"/><path d="m9 12 2 2 4-4"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v6"/><circle cx="12" cy="7.5" r="1.1" fill="currentColor" stroke="none"/>',
  quote: '<path d="M5 11h5v6H5v-6Zm0 0c0-3 1.5-5 4-6M14 11h5v6h-5v-6Zm0 0c0-3 1.5-5 4-6"/>',
  bookmark: '<path d="M6 4h12v17l-6-4-6 4V4Z"/>',
  download: '<path d="M12 3v12m0 0 4.5-4.5M12 15l-4.5-4.5M4 20h16"/>',
  fullscreen: '<path d="M8 3H3v5M16 3h5v5M21 16v5h-5M3 16v5h5"/>',
  arrowUp: '<path d="M12 20V4m0 0-6 6m6-6 6 6"/>',
  pause: '<path d="M8 5v14M16 5v14"/>',
  play: '<path fill="currentColor" stroke="none" d="M8 5v14l11-7z"/>',
  hand: '<path d="M8 12V5a1.5 1.5 0 0 1 3 0v5m0 0V4a1.5 1.5 0 0 1 3 0v6m0 0V5.5a1.5 1.5 0 0 1 3 0V13c0 4.5-2.5 7-6 7-2.5 0-4-1-5.5-3.5L4 13a1.6 1.6 0 0 1 2.6-1.8L8 13"/>',
  edit: '<path d="M4 20h4l11-11-4-4L4 16v4Z"/><path d="m13.5 6.5 4 4"/>',
  eye: '<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z"/><circle cx="12" cy="12" r="2.8"/>',
  link: '<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1"/><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"/>',
};

const icon = (name, size = 20, cls = "") =>
  `<svg class="ic ${cls}" width="${size}" height="${size}" aria-hidden="true"><use href="#i-${name}"/></svg>`;

const sprite = () =>
  `<svg width="0" height="0" style="position:absolute;width:0;height:0;overflow:hidden" aria-hidden="true"><defs>${Object.entries(ICONS)
    .map(([k, v]) => `<symbol id="i-${k}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">${v}</symbol>`)
    .join("")}</defs></svg>`;

/* ------------------------------------------------------------------ */
/* pixel avatars                                                       */
/* ------------------------------------------------------------------ */
const AVATARS = {
  alex: {
    H: "#2E211B", h: "#4B3526", s: "#D8A37B", d: "#BE8862", E: "#2F5B43", M: "#7B473A",
    rows: ["HHHHHHHH", "HhhhhhhH", "hssssssh", "hssssssh", "sEEssEEs", "ssssssss", "ssdMMdss", "ssssssss"],
  },
  kimi: {
    H: "#17151C", h: "#342E40", s: "#E5B991", d: "#C99A72", E: "#2C2440", M: "#8A5145",
    rows: ["HHHHHHHH", "HHhhhhHH", "hhsssshh", "hssssssh", "sEEssEEs", "ssssssss", "ssdMMdss", "ssssssss"],
  },
  xiaoman: {
    H: "#9E4E28", h: "#CE7440", s: "#ECC29F", d: "#D2A27E", E: "#24506C", M: "#9A564A",
    rows: ["HHHHHHHH", "HhhhhhhH", "hhhhhhhh", "hssssssh", "sEEssEEs", "ssssssss", "ssdMMdss", "ssssssss"],
  },
  ache: {
    H: "#1E2A39", h: "#34475D", s: "#E8C6AE", d: "#CBA68D", E: "#263A63", M: "#8D5B5B",
    rows: ["HHHHHHHH", "HhhhhhhH", "hssssssh", "hssssssh", "sEEssEEs", "ssssssss", "ssdMMdss", "ssssssss"],
  },
  mika: {
    H: "#8C3D68", h: "#BF6495", s: "#F0CEB7", d: "#D6AF97", E: "#4B2F55", M: "#A55665",
    rows: ["HHHHHHHH", "HhhhhhhH", "hssssssh", "hssssssh", "sEEssEEs", "hssssssh", "hsdMMdsh", "hssssssh"],
  },
  lin: {
    H: "#233B2E", h: "#3D5D49", s: "#C9956C", d: "#AF7E58", E: "#2A2119", M: "#7A4437",
    rows: ["HHHHHHHH", "HhhhhhhH", "hhhhhhhh", "hssssssh", "sEEssEEs", "ssssssss", "ssdMMdss", "ssssssss"],
  },
  chen: {
    H: "#7C5D28", h: "#BE9547", s: "#E2B58F", d: "#C79B77", E: "#3D4A63", M: "#91574C",
    rows: ["HHHHHHHH", "HhhhhhhH", "hhhhhhhh", "hssssssh", "sEEssEEs", "ssssssss", "ssdMMdss", "ssssssss"],
  },
};

function pixelSvg(id) {
  const a = AVATARS[id];
  const rects = [];
  for (let y = 0; y < 8; y += 1) {
    const row = a.rows[y];
    let x = 0;
    while (x < 8) {
      const code = row[x];
      let run = 1;
      while (x + run < 8 && row[x + run] === code) run += 1;
      rects.push(`<rect x="${x}" y="${y}" width="${run}" height="1" fill="${a[code] || "#888"}"/>`);
      x += run;
    }
  }
  return `<svg viewBox="0 0 8 8" preserveAspectRatio="none" shape-rendering="crispEdges" aria-hidden="true">${rects.join("")}</svg>`;
}

const avatar = (id, size = 36, extra = "") =>
  `<span class="avatar ${extra}" style="width:${size}px;height:${size}px;border-radius:${Math.round(size * 0.3)}px">${pixelSvg(id)}</span>`;

const groupAvatar = (ids, size = 36) => {
  const cols = ids.length > 4 ? 3 : 2;
  return `<span class="group-avatar" style="width:${size}px;height:${size}px;border-radius:${Math.round(size * 0.3)}px;grid-template-columns:repeat(${cols},1fr)">${ids
    .map((id) => `<span class="cell">${pixelSvg(id)}</span>`)
    .join("")}</span>`;
};

/* ------------------------------------------------------------------ */
/* backdrop                                                            */
/* ------------------------------------------------------------------ */
function backdrop(mode) {
  const dark = mode === "dark";
  const skyA = dark ? "#0C1426" : "#8EBCEA";
  const skyB = dark ? "#2A385C" : "#DCEFFB";
  const sun = dark ? "#E6ECFF" : "#FFF1BF";
  const cloud = dark ? "rgba(170,190,255,.12)" : "rgba(255,255,255,.72)";
  const far = dark ? "#24364B" : "#93B1D7";
  const mid = dark ? "#1F3A46" : "#6CA682";
  const midLight = dark ? "#2E555A" : "#8DC092";
  const ground = dark ? "#1A2930" : "#5E8C58";
  const dirt = dark ? "#2B2A2A" : "#7C5B3D";
  const water = dark ? "#214668" : "#4E93D5";
  const star = dark ? "rgba(255,255,255,.65)" : "rgba(255,255,255,0)";
  const stars = Array.from({ length: 18 })
    .map((_, i) => {
      const x = 40 + ((i * 197) % 1360);
      const y = 24 + ((i * 71) % 260);
      const s = 2 + (i % 3);
      return `<rect x="${x}" y="${y}" width="${s}" height="${s}" fill="${star}"/>`;
    })
    .join("");
  return `<div class="backdrop"><svg viewBox="0 0 1440 900" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
    <defs>
      <linearGradient id="sky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${skyA}"/><stop offset="1" stop-color="${skyB}"/></linearGradient>
      <filter id="bgblur" x="-10%" y="-10%" width="120%" height="120%"><feGaussianBlur stdDeviation="12"/></filter>
    </defs>
    <rect width="1440" height="900" fill="url(#sky)"/>
    ${stars}
    <g filter="url(#bgblur)">
      <circle cx="1180" cy="150" r="${dark ? 46 : 58}" fill="${sun}"/>
      <rect x="120" y="118" width="190" height="26" rx="13" fill="${cloud}"/>
      <rect x="182" y="140" width="130" height="20" rx="10" fill="${cloud}"/>
      <rect x="900" y="86" width="150" height="20" rx="10" fill="${cloud}"/>
      <rect x="440" y="70" width="110" height="16" rx="8" fill="${cloud}"/>
      <path d="M0 380 L0 600 L120 600 L120 520 L220 520 L220 450 L340 450 L340 540 L470 540 L470 430 L590 430 L590 520 L760 520 L760 420 L900 420 L900 500 L1040 500 L1040 410 L1180 410 L1180 500 L1320 500 L1320 440 L1440 440 L1440 380Z" fill="${far}"/>
      <path d="M0 560 L120 560 L120 500 L240 500 L240 555 L360 555 L360 480 L500 480 L500 550 L640 550 L640 500 L800 500 L800 560 L960 560 L960 490 L1120 490 L1120 550 L1280 550 L1280 500 L1440 500 L1440 900 L0 900Z" fill="${mid}"/>
      <path d="M0 600 L0 585 L110 585 L110 560 L250 560 L250 590 L390 590 L390 565 L540 565 L540 600 L700 600 L700 575 L860 575 L860 600 L1020 600 L1020 565 L1180 565 L1180 595 L1330 595 L1330 575 L1440 575 L1440 640 L0 640Z" fill="${midLight}"/>
      <path d="M580 900 L610 720 L670 650 L840 650 L900 730 L930 900Z" fill="${water}"/>
      <path d="M640 900 L660 760 L700 690 L800 690 L840 760 L860 900Z" fill="${dark ? "#2B5A80" : "#68A9E2"}" opacity=".7"/>
      <rect x="0" y="640" width="1440" height="260" fill="${ground}"/>
      <rect x="0" y="710" width="1440" height="190" fill="${dirt}"/>
      <rect x="0" y="640" width="1440" height="36" fill="${midLight}"/>
      <rect x="80" y="430" width="24" height="150" fill="${dark ? "#2F2621" : "#6B4A2E"}"/>
      <rect x="36" y="360" width="112" height="54" fill="${dark ? "#244233" : "#4D8B5A"}"/>
      <rect x="60" y="318" width="64" height="48" fill="${dark ? "#2B4E39" : "#5C9B66"}"/>
      <rect x="1300" y="470" width="22" height="130" fill="${dark ? "#2F2621" : "#6B4A2E"}"/>
      <rect x="1258" y="400" width="104" height="52" fill="${dark ? "#244233" : "#4D8B5A"}"/>
      <rect x="1280" y="360" width="60" height="46" fill="${dark ? "#2B4E39" : "#5C9B66"}"/>
      <rect x="1040" y="640" width="170" height="82" fill="${dark ? "#3B2F2A" : "#D8BD93"}"/>
      <rect x="1028" y="606" width="194" height="38" fill="${dark ? "#50392F" : "#9A5E45"}"/>
    </g>
  </svg><div class="veil"></div></div>`;
}

/* ------------------------------------------------------------------ */
/* image message illustration                                          */
/* ------------------------------------------------------------------ */
function sceneImage() {
  return `<svg viewBox="0 0 336 192" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
    <defs>
      <linearGradient id="imsky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#83B3E8"/><stop offset="1" stop-color="#DDEFFF"/></linearGradient>
      <linearGradient id="imwater" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#62A8E6"/><stop offset="1" stop-color="#3F85CB"/></linearGradient>
    </defs>
    <rect width="336" height="192" fill="url(#imsky)"/>
    <circle cx="278" cy="36" r="19" fill="#FFF0BE"/>
    <rect x="34" y="27" width="52" height="10" rx="5" fill="#fff" opacity=".76"/>
    <rect x="56" y="37" width="38" height="8" rx="4" fill="#fff" opacity=".62"/>
    <rect x="120" y="48" width="36" height="7" rx="3.5" fill="#fff" opacity=".5"/>
    <path d="M0 116 L38 116 L38 98 L80 98 L80 86 L122 86 L122 100 L160 100 L160 112 L202 112 L202 92 L246 92 L246 106 L286 106 L286 116 L336 116 L336 192 L0 192Z" fill="#8CB0DB"/>
    <path d="M0 116 L38 116 L38 104 L50 104 L50 120 L0 120Z M80 86 L122 86 L122 92 L108 92 L108 100 L80 100Z" fill="#B3CEE9" opacity=".8"/>
    <path d="M0 140 L30 140 L30 128 L68 128 L68 136 L104 136 L104 122 L142 122 L142 136 L182 136 L182 128 L222 128 L222 138 L264 138 L264 130 L336 130 L336 192 L0 192Z" fill="#6FA27C"/>
    <path d="M0 140 L30 140 L30 132 L44 132 L44 146 L0 146Z M104 122 L142 122 L142 128 L126 128 L126 134 L104 134Z M264 130 L336 130 L336 136 L288 136 L288 140 L264 140Z" fill="#8CC093" opacity=".85"/>
    <path d="M148 192 L158 156 L180 141 L226 141 L252 158 L260 192Z" fill="#D9C591"/>
    <path d="M153 192 L163 160 L183 146 L224 146 L247 160 L254 192Z" fill="url(#imwater)"/>
    <rect x="174" y="156" width="38" height="3" rx="1.5" fill="#A9D6FA" opacity=".8"/>
    <rect x="190" y="166" width="44" height="3" rx="1.5" fill="#A9D6FA" opacity=".65"/>
    <rect x="164" y="178" width="26" height="3" rx="1.5" fill="#A9D6FA" opacity=".55"/>
    <rect x="204" y="150" width="26" height="5" rx="1" fill="#8C6547"/>
    <rect x="212" y="155" width="4" height="11" fill="#6B4A2E"/>
    <rect x="236" y="155" width="4" height="11" fill="#6B4A2E"/>
    <rect x="0" y="158" width="112" height="34" fill="#7C5B3D"/>
    <rect x="0" y="152" width="112" height="10" fill="#8DBF6B"/>
    <rect x="264" y="160" width="72" height="32" fill="#7C5B3D"/>
    <rect x="264" y="154" width="72" height="10" fill="#8DBF6B"/>
    <rect x="18" y="150" width="14" height="10" fill="#6B4A2E"/>
    <rect x="8" y="136" width="34" height="12" rx="2" fill="#3F7A4E"/>
    <rect x="4" y="144" width="42" height="10" rx="2" fill="#4E8D59"/>
    <rect x="14" y="130" width="22" height="10" rx="2" fill="#5B9D66"/>
    <rect x="54" y="162" width="34" height="22" fill="#E8D8BA"/>
    <path d="M48 163 L71 146 L94 163Z" fill="#A65C45"/>
    <rect x="66" y="170" width="10" height="14" fill="#7C5B3D"/>
    <rect x="57" y="167" width="7" height="7" fill="#9BCBE9"/>
    <rect x="78" y="167" width="7" height="7" fill="#9BCBE9"/>
    <rect x="286" y="142" width="6" height="18" fill="#6B4A2E"/>
    <rect x="276" y="128" width="26" height="9" rx="2" fill="#3F7A4E"/>
    <rect x="272" y="137" width="34" height="9" rx="2" fill="#4E8D59"/>
  </svg>`;
}

/* ------------------------------------------------------------------ */
/* fragments                                                           */
/* ------------------------------------------------------------------ */
function drawer() {
  const item = (o) => {
    const lead = o.lead || (o.avatar
      ? `<span class="avatar-wrap">${avatar(o.avatar, 36)}${o.online === undefined ? "" : `<i class="presence-dot ${o.online ? "" : "offline"}"></i>`}</span>`
      : groupAvatar(o.group, 36));
    const title = `<span class="name">${o.name}</span>${o.dnd ? icon("moon", 13) : ""}`;
    return `<div class="nav-item ${o.selected ? "selected" : ""}">
      <span class="lead" ${o.lead ? "" : 'style="background:transparent;width:36px;height:36px"'}${o.lead ? `>${icon(o.lead, 20)}</span>` : `>${lead}</span>`}
      <span class="nav-text"><span class="nav-title">${title}</span><span class="nav-preview">${o.preview}</span></span>
      <span class="nav-side"><span class="nav-time">${o.time}</span>${o.badge ? `<span class="badge ${o.badge.tone || ""}">${o.badge.text}</span>` : ""}</span>
    </div>`;
  };
  return `<aside class="nav-drawer">
    <div class="brand-row">
      <span class="brand-logo">${icon("chat", 21)}</span>
      <span><div class="brand-name">E33Chat</div><div class="brand-sub">Minecraft 聊天工作台</div></span>
    </div>
    <div class="drawer-search">
      <div class="search-bar">${icon("search", 18)}<span class="placeholder">搜索会话或玩家</span>${icon("tune", 17)}</div>
      <span class="fab-small" title="新建群聊">${icon("add", 21)}</span>
    </div>
    <div class="nav-section">频道<span class="nav-count">1</span></div>
    ${item({ name: "世界频道", preview: "Alex：河湾很平，适合做码头。", time: "20:43", selected: true, lead: "globe" })}
    <div class="nav-section">私聊<span class="nav-count">4</span></div>
    ${item({ name: "Alex", preview: "我准备了地图和火把，明…", time: "20:42", avatar: "alex", online: true, badge: { text: "2" } })}
    ${item({ name: "小满", preview: "收到，那我在营地门口等你们", time: "20:39", avatar: "xiaoman", online: true })}
    ${item({ name: "阿澈", preview: "明天可能晚点上线", time: "昨天", avatar: "ache", online: false, dnd: true })}
    ${item({ name: "Mika", preview: "图片 ×2", time: "昨天", avatar: "mika", online: true })}
    <div class="nav-section">群聊<span class="nav-count">2</span></div>
    ${item({ name: "建筑小队", preview: "小满：我在河边找到了一个…", time: "20:35", group: ["alex", "kimi", "xiaoman", "lin"], badge: { text: "5" } })}
    ${item({ name: "周末探险", preview: "Alex：周六上午九点出发", time: "昨天", group: ["alex", "mika", "chen", "lin", "kimi", "xiaoman", "ache", "alex", "mika"], badge: { text: "9" } })}
    <div class="presence-card">
      <span class="presence-dot big"></span>
      <span><div class="presence-title">8 人在线</div><div class="presence-sub">服务端已连接 · 聊天同步正常</div></span>
    </div>
  </aside>`;
}

function lightChat() {
  const action = (name, sz = 20, cls = "") => `<span class="icon-btn ${cls}">${icon(name, sz)}</span>`;
  return `<div class="app">
    ${drawer()}
    <main class="chat-pane">
      <header class="top-bar">
        <span class="conv-icon">${icon("globe", 21)}</span>
        <div class="conv-meta"><div class="conv-title">世界频道</div><div class="conv-sub">公开聊天 · 8 人在线</div></div>
        <span class="spacer"></span>
        ${action("search")}
        ${action("moon", 19)}
        ${action("more")}
        ${action("close")}
      </header>
      <section class="messages">
        <div class="scroll-thumb"></div>
        <div class="date-chip">今天 19:52</div>
        <div class="msg">
          ${avatar("mika", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span class="who">Mika</span><span>19:52</span></div>
            <div class="bubble in">今晚八点营地集合，记得带好装备。</div>
          </div>
        </div>
        <div class="date-chip">今天 20:41</div>

        <div class="msg">
          ${avatar("alex", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span class="who">Alex</span><span>20:41</span></div>
            <div class="bubble in">晚上好！明天要不要一起去新区域探探路？我准备了地图和火把。</div>
          </div>
        </div>

        <div class="msg out">
          ${avatar("kimi", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span>20:42</span><span class="who">Kimi</span></div>
            <div class="bubble out">可以，我先整理下装备。二十分钟后营地门口见。</div>
            <div class="quote">↳ 引用 Alex：我在河边找到一个很适合建家的地方。</div>
          </div>
        </div>

        <div class="msg">
          ${avatar("xiaoman", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span class="who">小满</span><span>20:43</span></div>
            <div class="image-card">${sceneImage()}</div>
            <div class="bubble in caption-bubble">这里的河湾很平，适合做码头。</div>
          </div>
        </div>

        <div class="sys-row"><span class="chip-mini">${icon("hand", 13)}</span> Alex 拍了拍 你 <span class="chip-mini">互动动作</span></div>
      </section>
      <footer class="composer-zone">
        <div class="reply-chip">
          <span class="reply-accent"></span>
          <span><div class="reply-label">回复 Alex</div><div class="reply-text">我准备了地图和火把，明天要不要一起…</div></span>
          <span class="icon-btn sm">${icon("close", 17)}</span>
        </div>
        <div class="composer-row">
          <div class="input-pill">
            ${action("emoji", 21)}
            <span class="placeholder">输入消息…  @ 提及玩家</span>
            ${action("image", 21)}
          </div>
          <span class="send-fab">${icon("send", 22)}</span>
        </div>
      </footer>
    </main>
  </div>`;
}

function darkChat() {
  const EMOJI = ["🕐", "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊",
    "😇", "🙂", "🙃", "😉", "😌", "😍", "🥰", "😘", "😗", "😙",
    "😚", "😋", "😛", "😜", "🤪", "😝", "🤗", "🤭", "🤫", "🤔"];
  const cell = (e, i) => `<span class="emoji-cell ${i === 7 ? "selected" : ""}">${e}</span>`;
  return `<div class="app" style="background:#141218">
    <main class="chat-pane">
      <header class="top-bar group">
        <span class="icon-btn tonal">${icon("menu", 21)}</span>
        ${groupAvatar(["alex", "kimi", "xiaoman", "lin"], 38)}
        <div class="conv-meta"><div class="conv-title">建筑小队</div><div class="conv-sub">4 位成员 · 2 人在线</div></div>
        <span class="spacer"></span>
        <span class="icon-btn">${icon("search", 20)}</span>
        <span class="icon-btn tonal-tertiary">${icon("moon", 19)}</span>
        <span class="icon-btn">${icon("settings", 20)}</span>
        <span class="icon-btn">${icon("close", 20)}</span>
      </header>

      <div class="top-banner">
        ${avatar("alex", 28)}
        <span class="banner-title">Alex 提到了你</span><span class="banner-sub">「晚上八点集合？」</span>
        <span class="banner-action">查看</span>
      </div>

      <section class="messages with-banner" style="padding-bottom:262px">
        <div class="date-chip">今天 21:06</div>
        <div class="msg">
          ${avatar("alex", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span class="who">Alex</span><span>21:06</span></div>
            <div class="bubble in">河湾的地形图我发群里了，大家看看码头放哪儿？</div>
          </div>
        </div>
        <div class="msg">
          ${avatar("xiaoman", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span class="who">小满</span><span>21:07</span></div>
            <div class="bubble in">东岸看起来坡度更缓，但要多砍两棵树。</div>
          </div>
        </div>
        <div class="msg out">
          ${avatar("kimi", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span>21:08</span><span class="who">Kimi</span></div>
            <div class="bubble out">那就东岸。小满负责木头，我来铺路。</div>
            <div class="quote">↳ 引用 小满：东岸看起来坡度更缓，但要多砍两棵树。</div>
          </div>
        </div>
        <div class="msg">
          ${avatar("alex", 36)}
          <div class="msg-body">
            <div class="msg-meta"><span class="who">Alex</span><span>21:08</span></div>
            <div class="bubble in">好，我先把材料清单列出来。</div>
          </div>
        </div>
        <div class="sys-row"><span class="chip-mini">${icon("hand", 13)}</span> 小满 拍了拍 你</div>
      </section>

      <div class="emoji-sheet">
        <div class="sheet-handle"></div>
        <div class="sheet-head">
          <span class="sheet-title">表情</span>
          <span class="chip selected">${icon("check", 13)} 表情</span>
          <span class="chip">颜文字</span>
          <span class="chip">表情包</span>
          <span class="spacer"></span>
          <span class="icon-btn sm">${icon("close", 18)}</span>
        </div>
        <div class="emoji-cats">
          <span class="chip selected">最近</span>
          <span class="chip">表情与情感</span>
          <span class="chip">人物与手势</span>
          <span class="chip">动物与自然</span>
          <span class="chip">食物与饮品</span>
          <span class="chip">符号</span>
        </div>
        <div class="emoji-grid">${EMOJI.map(cell).join("")}</div>
      </div>

      <footer class="composer-zone">
        <div class="composer-row">
          <div class="input-pill">
            <span class="icon-btn active">${icon("emoji", 21)}</span>
            <span class="placeholder">发消息到 建筑小队…</span>
            <span class="icon-btn">${icon("image", 21)}</span>
          </div>
          <span class="send-fab">${icon("send", 22)}</span>
        </div>
      </footer>
    </main>
  </div>`;
}

/* ------------------------------------------------------------------ */
/* preview 2 (original layout, Material 3 styling)                     */
/* ------------------------------------------------------------------ */
function worldBackdrop() {
  return `<div class="orig-world"><svg viewBox="0 0 1440 900" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
    <defs>
      <linearGradient id="wsky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#7EB2E6"/><stop offset="0.62" stop-color="#C9E4F9"/><stop offset="1" stop-color="#E7F3FD"/></linearGradient>
      <linearGradient id="wlake" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#66ABE8"/><stop offset="1" stop-color="#3F84C8"/></linearGradient>
    </defs>
    <rect width="1440" height="900" fill="url(#wsky)"/>
    <circle cx="1312" cy="118" r="42" fill="#FFF0BC"/>
    <circle cx="1312" cy="118" r="62" fill="#FFF0BC" opacity=".18"/>
    <rect x="60" y="86" width="150" height="22" rx="8" fill="#fff" opacity=".75"/>
    <rect x="104" y="104" width="116" height="18" rx="8" fill="#fff" opacity=".62"/>
    <rect x="1150" y="210" width="96" height="18" rx="8" fill="#fff" opacity=".62"/>
    <rect x="1182" y="224" width="58" height="14" rx="7" fill="#fff" opacity=".5"/>
    <path d="M0 380 L0 490 L84 490 L84 430 L160 430 L160 382 L236 382 L236 336 L326 336 L326 402 L420 402 L420 344 L520 344 L520 426 L610 426 L610 372 L716 372 L716 456 L820 456 L820 360 L930 360 L930 420 L1010 420 L1010 342 L1120 342 L1120 300 L1208 300 L1208 354 L1296 354 L1296 304 L1380 304 L1380 350 L1440 350 L1440 490 L0 490Z" fill="#8EAED4"/>
    <path d="M1010 342 L1120 342 L1120 300 L1208 300 L1208 354 L1170 354 L1170 376 L1010 376Z" fill="#B4CFE9" opacity=".7"/>
    <path d="M0 520 L0 600 L90 600 L90 536 L180 536 L180 580 L280 580 L280 512 L392 512 L392 564 L492 564 L492 500 L600 500 L600 574 L690 574 L690 512 L800 512 L800 580 L900 580 L900 514 L1000 514 L1000 566 L1100 566 L1100 520 L1440 520 L1440 640 L0 640Z" fill="#6CA482"/>
    <path d="M0 530 L90 530 L90 548 L30 548 L30 590 L0 590Z M280 512 L392 512 L392 526 L330 526 L330 548 L280 548Z M492 500 L600 500 L600 516 L548 516 L548 540 L492 540Z" fill="#8DC194" opacity=".82"/>
    <path d="M1040 548 L1440 548 L1440 900 L1120 900 L1088 770 L1030 700Z" fill="#D9C592"/>
    <path d="M1088 900 L1116 786 L1072 700 L1128 604 L1240 574 L1352 604 L1408 720 L1440 770 L1440 900Z" fill="url(#wlake)"/>
    <path d="M1148 624 L1236 598 L1316 618 L1300 632 L1232 614 L1170 640Z" fill="#A9D6FA" opacity=".65"/>
    <path d="M1190 676 L1310 650 L1330 666 L1210 696Z" fill="#A9D6FA" opacity=".5"/>
    <path d="M1180 738 L1300 716 L1322 732 L1200 758Z" fill="#A9D6FA" opacity=".45"/>
    <path d="M1210 806 L1330 790 L1350 806 L1230 826Z" fill="#A9D6FA" opacity=".38"/>
    <rect x="0" y="652" width="1440" height="248" fill="#6E9C62"/>
    <rect x="0" y="652" width="1440" height="12" fill="#8FC072"/>
    <rect x="0" y="748" width="1440" height="152" fill="#7B5B3E"/>
    <rect x="0" y="736" width="1440" height="22" fill="#8F6C48"/>
    <rect x="120" y="590" width="1440" height="70" fill="#5E905B" opacity=".55"/>
    <rect x="96" y="440" width="24" height="170" fill="#6B4A2E"/>
    <rect x="52" y="388" width="112" height="42" rx="4" fill="#3F7A4E"/>
    <rect x="40" y="414" width="136" height="40" rx="4" fill="#4E8C59"/>
    <rect x="74" y="360" width="68" height="40" rx="4" fill="#5B9C66"/>
    <rect x="1292" y="470" width="26" height="134" fill="#6B4A2E"/>
    <rect x="1248" y="418" width="112" height="38" rx="4" fill="#3F7A4E"/>
    <rect x="1230" y="444" width="148" height="38" rx="4" fill="#4E8C59"/>
    <rect x="1262" y="394" width="84" height="34" rx="4" fill="#5B9C66"/>
    <rect x="1334" y="558" width="8" height="74" fill="#6B4A2E"/>
    <rect x="1310" y="530" width="56" height="18" rx="4" fill="#3F7A4E"/>
    <rect x="1300" y="546" width="76" height="18" rx="4" fill="#4E8C59"/>
    <rect x="1188" y="600" width="88" height="62" fill="#E7D6B7"/>
    <path d="M1174 602 L1232 564 L1290 602Z" fill="#A65C45"/>
    <path d="M1196 602 L1232 578 L1268 602Z" fill="#BD6C52"/>
    <rect x="1224" y="624" width="18" height="38" fill="#7C5B3D"/>
    <rect x="1200" y="614" width="14" height="14" fill="#9BCBE9"/>
    <rect x="1248" y="614" width="14" height="14" fill="#9BCBE9"/>
    <rect x="1050" y="592" width="20" height="86" fill="#8A6A4B"/>
    <rect x="1036" y="572" width="48" height="24" rx="4" fill="#A17B56"/>
    <rect x="1092" y="706" width="22" height="88" fill="#8A6A4B"/>
    <rect x="1078" y="684" width="50" height="24" rx="4" fill="#A17B56"/>
    <rect x="1122" y="856" width="120" height="10" rx="2" fill="#7C5B3D"/>
    <rect x="1130" y="862" width="10" height="34" fill="#6B4A2E"/>
    <rect x="1224" y="862" width="10" height="34" fill="#6B4A2E"/>
    <rect x="900" y="652" width="46" height="46" rx="3" fill="#65A05F"/>
    <rect x="912" y="648" width="22" height="12" rx="3" fill="#7FB777"/>
    <rect x="1016" y="742" width="40" height="40" rx="3" fill="#65A05F"/>
    <rect x="1026" y="738" width="20" height="10" rx="3" fill="#7FB777"/>
  </svg></div>`;
}

function darkChatOriginal() {
  const row = (o) => `<div class="orig-row ${o.group ? "group" : ""} ${o.selected ? "selected" : ""}">
    ${o.group ? groupAvatar(o.group, 36) : `<span class="avatar-wrap">${avatar(o.avatar, 34)}${o.online ? `<i class="presence-dot ${o.online === "off" ? "offline" : ""}"></i>` : ""}</span>`}
    <span class="orig-row-txt"><div class="orig-row-name"><span class="nm">${o.name}</span>${o.dnd ? `<span class="moon">${icon("moon", 12)}</span>` : ""}</div><div class="orig-row-prev">${o.preview}</div></span>
    ${o.unread ? `<span class="orig-unread">${o.unread}</span>` : ""}
  </div>`;
  const rows = [
    { name: "Alex", avatar: "alex", online: true, preview: "我准备了地图和火把，明…", unread: "2" },
    { name: "小满", avatar: "xiaoman", online: true, preview: "收到，那我在营地门口等你们" },
    { name: "阿澈", avatar: "ache", online: "off", dnd: true, preview: "明天可能晚点上线" },
    { name: "Mika", avatar: "mika", online: true, preview: "图片 ×2" },
    { name: "林檎", avatar: "lin", online: true, preview: "今晚八点见" },
    { name: "陈默", avatar: "chen", online: true, preview: "在挖矿，稍等" },
    { name: "小鹿", avatar: "xiaoman", online: "off", preview: "晚点上线" },
    { name: "星野", avatar: "mika", online: true, preview: "收到！" },
    { name: "方块", avatar: "alex", online: true, preview: "还差一点木头" },
    { name: "建筑小队", group: ["alex", "kimi", "xiaoman", "lin"], selected: true, preview: "小满：我在河边找到了一个…" },
    { name: "周末探险", group: ["alex", "mika", "chen", "lin", "kimi", "xiaoman", "ache", "alex", "mika"], unread: "3", preview: "Alex：周六上午九点出发" },
  ];
  const eRecent = ["😂", "👍", "❤️", "🎉", "😊", "🔥", "😭", "🥰", "🤔",
    "👀", "✨", "🙏", "💪", "🎮", "⛏️", "🏕️", "🌙", "🌊"];
  const eMood = ["😀", "😃", "😄", "😁", "😆", "😅", "🤣", "🙂", "🙃",
    "😉", "😌", "😍", "😘", "😗", "😙", "😚", "😋", "😛"];
  const cells = (arr, hoverIdx = -1) => arr.map((e, i) => `<span class="orig-ecell ${i === hoverIdx ? "hover" : ""}">${e}</span>`).join("");
  return `<div class="orig-app">
    <aside class="orig-sidebar">
      <div class="orig-side-head">
        <div class="orig-search">${icon("search", 15)}<span>查找玩家</span></div>
        <span class="orig-add" title="新建群聊">${icon("add", 19)}</span>
      </div>
      <div class="orig-side-list">
        <div class="orig-public">
          <span class="lead">${icon("globe", 19)}</span>
          <span class="orig-pub-text"><div class="orig-pub-name">世界频道</div><div class="orig-pub-prev">Alex：河湾很平，适合做码头。</div></span>
        </div>
        <div class="orig-side-line"></div>
        ${rows.map(row).join("")}
      </div>
      <div class="orig-side-foot"><i></i><span>在线 8 人</span></div>
    </aside>
    <main class="orig-main">
      <header class="orig-top">
        <span class="orig-ib">${icon("menu", 18)}</span>
        <span class="orig-ib tertiary">${icon("moon", 17)}</span>
        <div class="orig-title">建筑小队</div>
        <div class="orig-time">21:08</div>
        <span class="spacer"></span>
        <span class="orig-ib">${icon("settings", 17)}</span>
        <span class="orig-ib">${icon("close", 18)}</span>
      </header>

      <section class="orig-msgs">
        <div class="orig-date">21:06</div>
        <div class="orig-msg">
          ${avatar("alex", 40)}
          <div class="orig-body"><div class="orig-name">Alex</div><div class="orig-bubble in">河湾的地形图我发群里了，大家看看码头放哪儿？</div></div>
        </div>
        <div class="orig-msg">
          ${avatar("xiaoman", 40)}
          <div class="orig-body"><div class="orig-name">小满</div><div class="orig-bubble in">东岸看起来坡度更缓，但要多砍两棵树。</div></div>
        </div>
        <div class="orig-msg out">
          ${avatar("kimi", 40)}
          <div class="orig-body">
            <div class="orig-name">Kimi</div>
            <div class="orig-bubble out">那就东岸。小满负责木头，我来铺路。</div>
            <div class="orig-quote">↳ 引用 小满：东岸看起来坡度更缓，但要多砍两棵树。</div>
          </div>
        </div>
        <div class="orig-msg">
          ${avatar("alex", 40)}
          <div class="orig-body"><div class="orig-name">Alex</div><div class="orig-bubble in">好，我先把材料清单列出来。</div></div>
        </div>
        <div class="orig-msg">
          ${avatar("xiaoman", 40)}
          <div class="orig-body"><div class="orig-name">小满</div><div class="orig-bubble in">收到，木头的数量我算一下。</div></div>
        </div>
      </section>

      <div class="orig-emoji">
        <div class="orig-tabs">
          <div class="orig-tab active"><span>😊 Emoji</span></div>
          <div class="orig-tab"><span>✧ 颜文字</span></div>
          <div class="orig-tab"><span>表情包</span></div>
        </div>
        <div class="orig-emoji-div"></div>
        <div class="orig-emoji-body">
          <div class="orig-ehead"><span>常用</span><i></i></div>
          <div class="orig-egrid">${cells(eRecent, 7)}</div>
          <div class="orig-ehead"><span>表情与情感</span><i></i></div>
          <div class="orig-egrid">${cells(eMood)}</div>
          <span class="orig-esb"></span>
        </div>
      </div>

      <footer class="orig-bottom">
        <span class="orig-ib" style="left:8px">${icon("settings", 17)}</span>
        <div class="orig-input"><span class="ph">发消息到 建筑小队…</span></div>
        <span class="orig-ib" style="left:882px">${icon("image", 17)}</span>
        <span class="orig-ib emoji-active" style="left:920px">${icon("emoji", 17)}</span>
        <span class="orig-ib send" style="left:958px">${icon("send", 16)}</span>
      </footer>
    </main>
  </div>
  <div class="orig-caption"><div class="ct">E33Chat × Material 3</div><div class="cs">原布局 · 深色主题 · 群聊 + 表情面板</div><span class="tag">设计预览稿 · 按 2× 放大绘制 · 非实机截图</span></div>`;
}

function lightChatOriginal() {
  const row = (o) => `<div class="orig-row ${o.group ? "group" : ""} ${o.selected ? "selected" : ""}">
    ${o.group ? groupAvatar(o.group, 36) : `<span class="avatar-wrap">${avatar(o.avatar, 34)}${o.online ? `<i class="presence-dot ${o.online === "off" ? "offline" : ""}"></i>` : ""}</span>`}
    <span class="orig-row-txt"><div class="orig-row-name"><span class="nm">${o.name}</span>${o.dnd ? `<span class="moon">${icon("moon", 12)}</span>` : ""}</div><div class="orig-row-prev">${o.preview}</div></span>
    ${o.unread ? `<span class="orig-unread">${o.unread}</span>` : ""}
  </div>`;
  const rows = [
    { name: "Alex", avatar: "alex", online: true, selected: true, preview: "我准备了地图和火把，明…" },
    { name: "小满", avatar: "xiaoman", online: true, preview: "收到，那我在营地门口等你们" },
    { name: "阿澈", avatar: "ache", online: "off", dnd: true, preview: "明天可能晚点上线" },
    { name: "Mika", avatar: "mika", online: true, preview: "图片 ×2" },
    { name: "林檎", avatar: "lin", online: true, preview: "今晚八点见" },
    { name: "陈默", avatar: "chen", online: true, preview: "在挖矿，稍等" },
    { name: "小鹿", avatar: "xiaoman", online: "off", preview: "晚点上线" },
    { name: "星野", avatar: "mika", online: true, preview: "收到！" },
    { name: "方块", avatar: "alex", online: true, preview: "还差一点木头" },
    { name: "建筑小队", group: ["alex", "kimi", "xiaoman", "lin"], preview: "小满：我在河边找到了一个…", unread: "5" },
    { name: "周末探险", group: ["alex", "mika", "chen", "lin", "kimi", "xiaoman", "ache", "alex", "mika"], unread: "3", preview: "Alex：周六上午九点出发" },
  ];
  return `<div class="orig-app">
    <aside class="orig-sidebar">
      <div class="orig-side-head">
        <div class="orig-search">${icon("search", 15)}<span>查找玩家</span></div>
        <span class="orig-add" title="新建群聊">${icon("add", 19)}</span>
      </div>
      <div class="orig-side-list">
        <div class="orig-public">
          <span class="lead">${icon("globe", 19)}</span>
          <span class="orig-pub-text"><div class="orig-pub-name">世界频道</div><div class="orig-pub-prev">Alex：河湾很平，适合做码头。</div></span>
        </div>
        <div class="orig-side-line"></div>
        ${rows.map(row).join("")}
      </div>
      <div class="orig-side-foot"><i></i><span>在线 8 人</span></div>
    </aside>
    <main class="orig-main">
      <header class="orig-top">
        <span class="orig-ib">${icon("menu", 18)}</span>
        <span class="orig-ib tertiary">${icon("moon", 17)}</span>
        <div class="orig-title">Alex</div>
        <div class="orig-time">20:42</div>
        <span class="spacer"></span>
        <span class="orig-ib">${icon("close", 18)}</span>
      </header>

      <section class="orig-msgs">
        <div class="orig-date">20:41</div>
        <div class="orig-msg">
          ${avatar("alex", 40)}
          <div class="orig-body"><div class="orig-name">Alex</div><div class="orig-bubble in">晚上好！明天要不要一起去新区域探探路？我准备了地图和火把。</div></div>
        </div>
        <div class="orig-msg out">
          ${avatar("kimi", 40)}
          <div class="orig-body">
            <div class="orig-name">Kimi</div>
            <div class="orig-bubble out">可以，我先整理下装备。二十分钟后营地门口见。</div>
            <div class="orig-quote">↳ 引用 Alex：我在河边找到一个很适合建家的地方。</div>
          </div>
        </div>
        <div class="orig-msg">
          ${avatar("alex", 40)}
          <div class="orig-body">
            <div class="orig-name">Alex</div>
            <div class="orig-bubble in">这是我昨天找到的河湾，适合做码头。</div>
            <div class="orig-img">${sceneImage()}</div>
          </div>
        </div>
        <div class="orig-msg">
          ${avatar("xiaoman", 40)}
          <div class="orig-body"><div class="orig-name">小满</div><div class="orig-bubble in">我带了木头，随时可以开工。</div></div>
        </div>
        <div class="orig-sys"><span class="tag">${icon("hand", 12)}</span> Alex 拍了拍 你</div>
        <div class="orig-msg">
          ${avatar("alex", 40)}
          <div class="orig-body"><div class="orig-name">Alex</div><div class="orig-bubble in">好，明天见！</div></div>
        </div>
      </section>

      <footer class="orig-bottom">
        <span class="orig-ib" style="left:8px">${icon("settings", 17)}</span>
        <div class="orig-input"><span class="ph">发消息到 Alex…</span></div>
        <span class="orig-ib" style="left:882px">${icon("image", 17)}</span>
        <span class="orig-ib" style="left:920px">${icon("emoji", 17)}</span>
        <span class="orig-ib send" style="left:958px">${icon("send", 16)}</span>
      </footer>
    </main>
  </div>
  <div class="orig-caption"><div class="ct">E33Chat × Material 3</div><div class="cs">原布局 · 浅色主题 · 私聊 + 图片消息</div><span class="tag">设计预览稿 · 按 2× 放大绘制 · 非实机截图</span></div>`;
}

function settingsOriginal() {
  const PALETTE = ["#6750A4", "#00639B", "#2E6B4F", "#B3261E", "#7D5260", "#E8DEF8", "#49454F", "#FFFFFF"];
  const cats = [
    ["chat", "聊天框", true, true],
    ["image", "HUD", false, false],
    ["bell", "通知", false, false],
    ["menu", "侧边栏", false, false],
    ["sliders", "高级", false, false],
  ];
  const tree = `<div class="cfg-tree">
    ${cats.map(([ic, name, sel, open]) => `<div class="cfg-cat ${sel ? "sel" : ""}">${icon(open ? "down" : "chevron", 15)}${icon(ic, 18)}<span>${name}</span></div>${open ? `
      <div class="cfg-sub">面板</div>
      <div class="cfg-sub sel">气泡与字体</div>
      <div class="cfg-sub">消息显示</div>
      <div class="cfg-sub">屏蔽列表</div>` : ""}`).join("")}
  </div>`;
  const row = (label, value, o = {}) => `<div class="cfg-row">
    <div class="cfg-label">${label}${o.hint ? `<small>${o.hint}</small>` : ""}</div>
    ${o.palette ? `<span class="cfg-palette">${PALETTE.map((c) => `<i style="background:${c}"></i>`).join("")}</span>` : ""}
    ${o.color ? `<span class="cfg-color-preview" style="background:${o.color}"></span>` : ""}
    <div class="cfg-input ${o.focus ? "focus" : ""}">${value ? `<span>${value}</span>` : `<span class="ph">${o.ph || "自动"}</span>`}${o.focus ? `<span class="caret"></span>` : ""}</div>
  </div>`;
  return `${worldBackdrop()}
  <div class="cfg-surface">
    <div class="cfg-title">E33Chat 设置</div>
    ${tree}
    <div class="cfg-vline"></div>
    <div class="cfg-preview">
      <span class="b in">你好，明天一起去探路吗？</span>
      <span class="b out">好，营地门口见。</span>
    </div>
    <div class="cfg-rows">
      ${row("气泡字号", "9")}
      ${row("气泡圆角半径", "4")}
      ${row("自己的气泡色", "#6750A4", { color: "#6750A4", palette: true })}
      ${row("别人的气泡色", "#ECE6F0", { color: "#ECE6F0", palette: true })}
      ${row("自己的文字颜色", "#FFFFFF", { color: "#FFFFFF", palette: true })}
      ${row("别人的文字颜色", "#1D1B20", { color: "#1D1B20", palette: true })}
    </div>
    <div class="cfg-done">${icon("check", 17)} 完成</div>
  </div>
  <div class="caption-strip"><span><b>E33Chat × Material 3</b> · 原设置布局（分类树 + 选项行 + 气泡预览）· 按 2× 绘制</span><span class="tag">设计预览稿 · 非实机截图</span></div>`;
}

function groupDialogOriginal() {
  const row = (o) => `<div class="orig-row ${o.group ? "group" : ""} ${o.selected ? "selected" : ""}">
    ${o.group ? groupAvatar(o.group, 36) : `<span class="avatar-wrap">${avatar(o.avatar, 34)}${o.online ? `<i class="presence-dot ${o.online === "off" ? "offline" : ""}"></i>` : ""}</span>`}
    <span class="orig-row-txt"><div class="orig-row-name"><span class="nm">${o.name}</span>${o.dnd ? `<span class="moon">${icon("moon", 12)}</span>` : ""}</div><div class="orig-row-prev">${o.preview}</div></span>
    ${o.unread ? `<span class="orig-unread">${o.unread}</span>` : ""}
  </div>`;
  const rows = [
    { name: "Alex", avatar: "alex", online: true, preview: "我准备了地图和火把，明…", unread: "2" },
    { name: "小满", avatar: "xiaoman", online: true, preview: "收到，那我在营地门口等你们" },
    { name: "阿澈", avatar: "ache", online: "off", dnd: true, preview: "明天可能晚点上线" },
    { name: "Mika", avatar: "mika", online: true, preview: "图片 ×2" },
    { name: "林檎", avatar: "lin", online: true, preview: "今晚八点见" },
    { name: "陈默", avatar: "chen", online: true, preview: "在挖矿，稍等" },
    { name: "小鹿", avatar: "xiaoman", online: "off", preview: "晚点上线" },
    { name: "星野", avatar: "mika", online: true, preview: "收到！" },
    { name: "方块", avatar: "alex", online: true, preview: "还差一点木头" },
    { name: "建筑小队", group: ["alex", "kimi", "xiaoman", "lin"], selected: true, preview: "小满：我在河边找到了一个…" },
    { name: "周末探险", group: ["alex", "mika", "chen", "lin", "kimi", "xiaoman", "ache", "alex", "mika"], preview: "Alex：周六上午九点出发", unread: "3" },
  ];
  const members = [
    ["alex", "Alex", true, true],
    ["xiaoman", "小满", true, true],
    ["lin", "林檎", true, true],
    ["mika", "Mika", true, false],
    ["chen", "陈默", true, false],
    ["kimi", "Kimi", true, false],
    ["ache", "阿澈", false, false],
    ["alex", "方块", true, false],
  ];
  return `<div class="orig-app">
    <aside class="orig-sidebar">
      <div class="orig-side-head">
        <div class="orig-search">${icon("search", 15)}<span>查找玩家</span></div>
        <span class="orig-add" title="新建群聊">${icon("add", 19)}</span>
      </div>
      <div class="orig-side-list">
        <div class="orig-public">
          <span class="lead">${icon("globe", 19)}</span>
          <span class="orig-pub-text"><div class="orig-pub-name">世界频道</div><div class="orig-pub-prev">Alex：河湾很平，适合做码头。</div></span>
        </div>
        <div class="orig-side-line"></div>
        ${rows.map(row).join("")}
      </div>
      <div class="orig-side-foot"><i></i><span>在线 8 人</span></div>
    </aside>
    <main class="orig-main">
      <header class="orig-top">
        <span class="orig-ib">${icon("menu", 18)}</span>
        <span class="orig-ib tertiary">${icon("moon", 17)}</span>
        <div class="orig-title">建筑小队</div>
        <div class="orig-time">21:08</div>
        <span class="spacer"></span>
        <span class="orig-ib">${icon("settings", 17)}</span>
        <span class="orig-ib">${icon("close", 18)}</span>
      </header>
      <section class="orig-msgs">
        <div class="orig-date">21:06</div>
        <div class="orig-msg">${avatar("alex", 40)}<div class="orig-body"><div class="orig-name">Alex</div><div class="orig-bubble in">河湾的地形图我发群里了，大家看看码头放哪儿？</div></div></div>
        <div class="orig-msg">${avatar("xiaoman", 40)}<div class="orig-body"><div class="orig-name">小满</div><div class="orig-bubble in">东岸看起来坡度更缓，但要多砍两棵树。</div></div></div>
      </section>
      <footer class="orig-bottom">
        <span class="orig-ib" style="left:8px">${icon("settings", 17)}</span>
        <div class="orig-input"><span class="ph">发消息到 建筑小队…</span></div>
        <span class="orig-ib" style="left:882px">${icon("image", 17)}</span>
        <span class="orig-ib" style="left:920px">${icon("emoji", 17)}</span>
        <span class="orig-ib send" style="left:958px">${icon("send", 16)}</span>
      </footer>
      <div class="orig-scrim"></div>
      <div class="orig-dialog">
        <div class="od-title">添加新群聊</div>
        <div class="od-field focus"><span class="val">周末建造小队</span><span class="caret"></span></div>
        <div class="od-row">
          <div class="od-field">搜索玩家</div>
          <span class="od-searchbtn">搜索</span>
        </div>
        <div class="od-list">
          ${members.map(([av, name, online, on]) => `<div class="od-item">
            <span class="od-check ${on ? "on" : ""}">${icon("check", 14)}</span>
            ${avatar(av, 30)}
            <span class="nm">${name}</span><span class="st ${online ? "" : "off"}"></span>
          </div>`).join("")}
        </div>
        <div class="od-foot">
          <span class="od-btn cancel">取消</span>
          <span class="od-btn ok">${icon("check", 16)} 完成</span>
        </div>
      </div>
    </main>
  </div>
  <div class="orig-caption"><div class="ct">E33Chat × Material 3</div><div class="cs">原布局 · 深色主题 · 面板内「添加新群聊」模态</div><span class="tag">设计预览稿 · 按 2× 放大绘制 · 非实机截图</span></div>`;
}

function hudOriginal() {
  return `${worldBackdrop()}
  <div class="hud-veil"></div>
  <div class="hud-banner-wrap">
    <div class="hud-mention">
      ${avatar("alex", 28)}
      <span class="t">Alex 提到了你</span><span class="s">「晚上八点集合？」</span>
      <span class="act">查看</span>
    </div>
    <div class="hud-music">
      <span class="album"></span>
      <span class="txt"><div class="t">Nuvole Bianche</div><div class="s">Ludovico Einaudi · DangoMusic</div></span>
      <span class="time">1:26 / 3:35</span>
      <span class="pause">${icon("pause", 16)}</span>
    </div>
  </div>
  <div class="hud-stack">
    <div class="hud-bubble"><b>Alex</b>河湾的地形图我发群里了</div>
    <div class="hud-bubble"><b>小满</b>东岸坡度更缓，但要多砍两棵树</div>
    <div class="hud-bubble sys">${icon("hand", 13)} Alex 拍了拍 你</div>
  </div>
  <div class="hud-chat">
    <div class="hud-chat-btn">${icon("chat", 19)}<i class="dot"></i></div>
    <span class="hud-key">T</span>
  </div>
  <div class="orig-caption"><div class="ct">E33Chat × Material 3</div><div class="cs">原布局 HUD · 公屏小窗（每行气泡）· 提及 / 音乐横幅</div><span class="tag">设计预览稿 · 按 2× 放大绘制 · 非实机截图</span></div>`;
}

function settingsPage() {
  const modeOptions = [
    { name: "紫罗兰", desc: "Baseline · #6750A4", cols: ["#6750A4", "#E8DEF8", "#FFD8E4", "#D0BCFF"], selected: true },
    { name: "海蓝", desc: "Ocean · #00639B", cols: ["#00639B", "#D1E4FF", "#D7E3F7", "#A8C7FA"] },
    { name: "森林绿", desc: "Forest · #2E6B4F", cols: ["#2E6B4F", "#B7EBCB", "#DDE9DF", "#8ED6AE"] },
  ];
  const seed = (s) => `<div class="seed ${s.selected ? "selected" : ""}">
    <div class="name"><span>${s.name}</span>${s.selected ? `<span style="color:var(--primary);display:inline-flex">${icon("check", 15)}</span>` : ""}</div>
    <div class="swatches">${s.cols.map((c) => `<span style="background:${c}"></span>`).join("")}</div>
    <div class="desc">${s.desc}</div>
  </div>`;
  const option = (title, desc, control) => `<div class="option-row"><div class="option-text"><div class="option-title">${title}</div><div class="option-desc">${desc}</div></div>${control}</div>`;
  const slider = (pct, value) => `<div class="slider-box"><div class="slider"><span class="fill" style="width:${pct}%"></span><span class="thumb" style="left:${pct}%"></span></div><span class="slider-value">${value}</span></div>`;
  const sw = (on) => `<span class="switch ${on ? "on" : ""}"><span class="knob">${on ? icon("check", 13) : ""}</span></span>`;
  const nav = [
    ["chat", "聊天框", true],
    ["image", "HUD", false],
    ["bell", "通知", false],
    ["menu", "侧边栏", false],
    ["sliders", "高级", false],
  ];
  return `<div class="scrim-layer"></div>
  <div class="settings-window">
    <aside class="settings-nav">
      <h1>设置</h1>
      <div class="sub">E33Chat · 本地配置即时预览</div>
      ${nav.map(([ic, label, on]) => `<div class="nav-item ${on ? "selected" : ""}">${icon(ic, 20)}<span>${label}</span></div>`).join("")}
      <div class="nav-footer">
        ${avatar("kimi", 34)}
        <span><div class="t">Kimi</div><div class="s">Material 3 · 已同步</div></span>
      </div>
    </aside>
    <section class="settings-main">
      <header class="settings-top"><span class="title">聊天框</span><span class="spacer"></span><span class="icon-btn">${icon("close", 20)}</span></header>
      <div class="settings-chips">
        <span class="chip selected">外观</span><span class="chip">面板</span><span class="chip">气泡与字体</span><span class="chip">消息显示</span><span class="chip">屏蔽列表</span>
      </div>
      <div class="settings-body">
        <div class="settings-col">
          <div class="card">
            <div class="card-head"><div><div class="card-title">配色方案</div><div class="card-note">Material 动态配色 · 由种子色生成一组语义角色</div></div><span class="chip outlined">MD3 动态色</span></div>
            <div class="seed-row">${modeOptions.map(seed).join("")}</div>
            <div class="mode-row">
              <div><div class="mode-label">外观模式</div><div class="mode-hint">切换浅色 / 深色，不改变语义角色</div></div>
              <div class="segmented"><span class="seg selected">${icon("sun", 15)} 浅色</span><span class="seg">${icon("moon", 15)} 深色</span></div>
            </div>
          </div>
          <div class="card">
            <div class="card-head"><div><div class="card-title">面板</div><div class="card-note">浮层使用色调表面（tonal surface）区分层级，不再依赖硬描边</div></div></div>
            ${option("背景模糊", "让聊天窗口后的世界柔化，文字更清晰", sw(true))}
            ${option("面板不透明度", "0–100；低于 100% 时背景模糊生效", slider(80, "80%"))}
            ${option("面板动画", "面板与侧栏开合的运动曲线", `<span class="select-pill"><span>滑入</span>${icon("down", 15)}</span>`)}
          </div>
          <div class="card">
            <div class="card-head"><div><div class="card-title">气泡与字体</div><div class="card-note">气泡颜色跟随主色 / 容器角色；自定义颜色可在高级中覆盖</div></div></div>
            ${option("气泡圆角", "12px：外容器 16px 内缩，保持对话气泡的不对称角", slider(67, "12 px"))}
            ${option("消息间距", "连续消息组之间的垂直留白", slider(50, "6 px"))}
          </div>
        </div>
        <aside class="preview-card">
          <div class="preview-head"><span class="t">实时预览</span><span class="s">浅色 · 紫罗兰</span></div>
          <div class="mini-chat">
            <div class="mini-top">${avatar("alex", 26)}<span>世界频道<div class="sub">8 人在线</div></span><span class="spacer"></span>${icon("more", 16)}</div>
            <div class="mini-msgs">
              <div class="mini-date">今天 20:41</div>
              <div class="mini-msg">${avatar("alex", 22)}<div class="mini-stack"><span class="mini-name">Alex</span><div class="mini-bubble in">明天要不要一起去新区域探探路？</div></div></div>
              <div class="mini-msg out">${avatar("kimi", 22)}<div class="mini-stack"><span class="mini-name">Kimi</span><div class="mini-bubble out">可以，二十分钟后营地门口见。</div><div class="mini-quote">↳ 引用 Alex：我在河边找到一个很适合建家的地方。</div></div></div>
              <div class="mini-msg">${avatar("alex", 22)}<div class="mini-stack"><div class="mini-image">${sceneImage()}</div></div></div>
              <div class="mini-msg">${avatar("xiaoman", 22)}<div class="mini-stack"><span class="mini-name">小满</span><div class="mini-bubble in">河湾很平，适合做码头。</div></div></div>
            </div>
            <div class="mini-composer">${icon("emoji", 15)}<span>输入消息…</span><span class="mini-send">${icon("send", 14)}</span></div>
          </div>
          <div class="palette-row">${["#6750A4", "#EADDFF", "#E8DEF8", "#FFD8E4", "#ECE6F0", "#B3261E"].map((c) => `<span style="background:${c}"></span>`).join("")}</div>
          <div class="palette-labels"><span>primary</span><span>container</span><span>secondary</span><span>tertiary</span><span>surface</span><span>error</span></div>
        </aside>
      </div>
      <footer class="settings-footer">
        <div class="dirty"><i></i><span>已修改 3 项 · 保存后立即生效</span></div>
        <div style="display:flex;align-items:center;gap:6px"><span class="btn text">放弃更改</span><span class="btn filled">${icon("check", 16)} 保存更改</span></div>
      </footer>
    </section>
  </div>`;
}

/* ------------------------------------------------------------------ */
/* board 1: system                                                     */
/* ------------------------------------------------------------------ */
function systemBoard() {
  const lightSwatches = [
    ["Primary", "#6750A4"], ["Pri. container", "#EADDFF"], ["Sec. container", "#E8DEF8"],
    ["Tertiary", "#7D5260"], ["Error", "#B3261E"], ["Surface", "#FEF7FF"],
    ["Surf. low", "#F7F2FA"], ["Surf. high", "#ECE6F0"], ["Outline", "#79747E"],
  ];
  const darkSwatches = [
    ["Primary", "#D0BCFF"], ["Pri. container", "#4F378B"], ["Sec. container", "#4A4458"],
    ["Tertiary", "#EFB8C8"], ["Error", "#F2B8B5"], ["Surface", "#141218"],
    ["Surf. low", "#1D1B20"], ["Surf. high", "#2B2930"], ["Outline", "#938F99"],
  ];
  const swatchRow = (label, list) => `<div class="swatch-row"><div class="row-label">${label}</div>${list.map(([n, c]) => `<div class="swatch"><div class="chipcolor" style="background:${c}"></div><div class="nm">${n}</div><div class="hex">${c}</div></div>`).join("")}</div>`;
  const shapes = [
    ["28", "28px"], ["20", "20px"], ["16", "16px"], ["12", "12px"], ["8", "8px"],
  ];
  const shapeRow = shapes.map(([n, r]) => `<div class="shape-item"><div class="shape-box" style="width:${Number(n) >= 16 ? 52 : 44}px;border-radius:${r}">${n}</div><div class="cap">${n === "28" ? "Dialog" : n === "20" ? "Sheet" : n === "16" ? "FAB · 气泡" : n === "12" ? "菜单 · 卡片" : "Chip"}</div></div>`).join("") + `<div class="shape-item"><div class="shape-box" style="width:56px;height:30px;border-radius:15px">Pill</div><div class="cap">按钮 · 搜索栏</div></div>`;
  return `<div class="board-wrap">
    <header class="board-head">
      <div><div class="eyebrow">E33Chat · Material Design 3</div><div class="board-title">组件与浮层 <span>/ Design system</span></div><div class="board-sub">以 Material 3 的色彩角色、形状阶梯与状态层，替换当前的贴图叠层；所有数值均为 Minecraft GUI 逻辑像素下的紧凑版建议。</div></div>
      <div class="board-meta"><span class="meta-pill">Seed #6750A4</span><span class="meta-pill outline">预览稿 · 非实机截图</span></div>
    </header>
    <div style="display:flex;flex-direction:column;gap:16px;flex:1;min-height:0">
      <div style="display:grid;grid-template-columns:1.56fr 1fr;gap:16px;height:246px;flex:none">
        <section class="panel-card">
          <div class="panel-title"><span class="num">01</span><span class="txt">色彩角色</span><span class="note">Surface 决定层级；Primary 只给真正的主操作与选中态</span></div>
          ${swatchRow("Light", lightSwatches)}
          ${swatchRow("Dark", darkSwatches)}
        </section>
        <section class="panel-card">
          <div class="panel-title"><span class="num">02</span><span class="txt">形状与字阶</span><span class="note">4px 栅格 · 紧凑字阶</span></div>
          <div class="shape-row">${shapeRow}</div>
          <div class="type-list">
            <div class="type-line"><span class="demo t-display">今晚八点，营地见</span><span class="spec">Display · 24</span></div>
            <div class="type-line"><span class="demo t-title">世界频道 · 建筑小队</span><span class="spec">Title · 17 / 13</span></div>
            <div class="type-line"><span class="demo t-body">晚上好！明天要不要一起去新区域探探路？</span><span class="spec">Body · 13</span></div>
            <div class="type-line"><span class="demo t-label">频道 · 私聊 · 群聊 · 20:41</span><span class="spec">Label · 11 / 10</span></div>
          </div>
        </section>
      </div>

      <div style="display:grid;grid-template-columns:1.56fr 1fr;gap:16px;height:322px;flex:none">
        <section class="panel-card">
          <div class="panel-title"><span class="num">03</span><span class="txt">控件</span><span class="note">24–40px 视觉高度；命中区另行包一层（见 05）</span></div>
          <div class="comp-label">按钮 · 填充 / 色调 / 描边 / 文字 / 阴影 / 禁用</div>
          <div class="comp-row">
            <span class="md-btn filled">${icon("send", 16)} 发送</span>
            <span class="md-btn tonal">新建群聊</span>
            <span class="md-btn outlined">搜索结果</span>
            <span class="md-btn text">放弃更改</span>
            <span class="md-btn elevated">${icon("palette", 16)} 主题</span>
            <span class="md-btn disabled">禁用</span>
          </div>
          <div class="comp-label">图标按钮 · FAB · 筛选 Chip</div>
          <div class="comp-row">
            <span class="round-icon tonal">${icon("moon", 19)}</span>
            <span class="round-icon filled">${icon("search", 19)}</span>
            <span class="round-icon outlined">${icon("more", 19)}</span>
            <span class="round-icon tertiary">${icon("bell", 19)}</span>
            <span class="square-fab">${icon("add", 23)}</span>
            <span class="mini-chip assist">${icon("search", 14)} 搜索会话</span>
            <span class="mini-chip filter">${icon("check", 13)} 最近</span>
            <span class="mini-chip input">${icon("emoji", 14)} 表情</span>
            <span class="mini-chip suggest">${icon("bookmark", 14)} 快捷回复</span>
          </div>
          <div class="comp-label">选择与输入</div>
          <div class="comp-row" style="gap:14px;margin-bottom:0">
            <span class="switch on"><span class="knob">${icon("check", 13)}</span></span>
            <span class="switch dark-off"><span class="knob"></span></span>
            <div class="slider-box" style="width:158px"><div class="slider"><span class="fill" style="width:64%"></span><span class="thumb" style="left:64%"></span></div><span class="slider-value">80%</span></div>
            <div class="s-field focused" style="max-width:190px"><span>#6750A4</span><span class="caret"></span></div>
            <div class="badge-demo"><span class="big-badge">5</span><span class="dot-badge"></span><span class="pill-dnd">${icon("moon", 14)} 免打扰</span></div>
          </div>
        </section>
        <section class="panel-card">
          <div class="panel-title"><span class="num">04</span><span class="txt">对话框</span><span class="note">群聊 · 新建</span></div>
          <div class="dialog-demo" style="height:252px">
            <div class="md-dialog">
              <h3>添加新群聊</h3>
              <div class="d-sub">起个名字，再勾选要邀请的玩家。</div>
              <div class="dialog-input"><span>周末建造小队</span><span class="caret"></span></div>
              <div class="member-list">
                <div class="member-row">${avatar("alex", 22)}<span class="nm">Alex</span><span class="cbox on">${icon("check", 13)}</span></div>
                <div class="member-row">${avatar("xiaoman", 22)}<span class="nm">小满</span><span class="cbox on">${icon("check", 13)}</span></div>
              </div>
              <div class="dialog-actions"><span class="md-btn text" style="height:32px;font-size:11.5px;padding:0 10px">取消</span><span class="md-btn filled" style="height:32px;font-size:11.5px;padding:0 14px">创建群聊</span></div>
            </div>
          </div>
        </section>
      </div>

      <div style="display:grid;grid-template-columns:1.56fr 1fr;gap:16px;flex:1;min-height:0">
        <section class="panel-card">
          <div class="panel-title"><span class="num">05</span><span class="txt">通知与反馈</span><span class="note">Inverse surface 承载最高优先级的瞬时信息</span></div>
          <div style="display:flex;flex-wrap:wrap;gap:10px 12px;align-items:flex-start">
            <div class="b-mention">${avatar("alex", 28)}<span class="t">Alex 提到了你</span><span class="s">「晚上八点集合？」</span><span class="act">查看</span></div>
            <div class="b-snack"><span class="txt">已保存到 E33Chat/images</span><span class="act">打开文件夹</span></div>
            <div class="b-music"><span class="album"></span><span class="txt"><div class="t">Nuvole Bianche</div><div class="s">Ludovico Einaudi · DangoMusic</div></span><span class="time">1:26 / 3:35</span><span class="round-icon tonal" style="width:34px;height:34px;border-radius:17px">${icon("pause", 17)}</span></div>
          </div>
          <div style="margin-top:12px;padding-top:10px;border-top:1px solid rgba(103,80,164,.12);font-size:11.5px;line-height:1.6;color:#62596F">
            <b style="color:#2E2837">规则：</b>提及 / 群邀请用胶囊横幅，系统确认用 Snackbar，音乐用独立媒体胶囊；三者都靠 <code style="font-family:var(--font-mono);font-size:10px">inverseSurface / inverseOnSurface</code> 与普通界面拉开层级，不再使用纯黑阴影托底。
          </div>
        </section>
        <section class="panel-card">
          <div class="panel-title"><span class="num">06</span><span class="txt">列表状态</span><span class="note">整行着色，不靠文字变色</span></div>
          <div class="state-list">
            <div class="state-row">${avatar("xiaoman", 30)}<span class="txt"><div class="t"><span>小满</span></div><div class="s">收到，那我在营地门口等你们</div></span><span class="cap">default</span></div>
            <div class="state-row hover">${avatar("alex", 30)}<span class="txt"><div class="t"><span>Alex</span></div><div class="s">我准备了地图和火把，明…</div></span><span class="cap">hover +8%</span></div>
            <div class="state-row pressed">${avatar("mika", 30)}<span class="txt"><div class="t"><span>Mika</span></div><div class="s">图片 ×2</div></span><span class="cap">pressed 12%</span></div>
            <div class="state-row selected">${avatar("ache", 30)}<span class="txt"><div class="t"><span>阿澈</span>${icon("moon", 13)}</div><div class="s">明天可能晚点上线</div></span><span class="badge">2</span><span class="cap" style="margin-left:8px">selected</span></div>
          </div>
        </section>
      </div>
    </div>
    <div style="position:absolute;left:52px;right:52px;bottom:14px;display:flex;justify-content:space-between;font-size:10.5px;color:#8A8195;letter-spacing:.2px"><span>E33Chat × Material 3 · 设计预览，非实机截图</span><span>令牌：颜色角色 30 · 形状 6 · 字阶 5 · 状态层 4 · 高度 5 档</span></div>
  </div>`;
}

/* ------------------------------------------------------------------ */
/* board 2: compact / spatial                                          */
/* ------------------------------------------------------------------ */
function compactBoard() {
  const wide = `<div class="c-stage">
    <aside class="c-drawer">
      <div class="cd-brand"><span class="cd-logo">${icon("chat", 15)}</span><span class="cd-name">E33Chat</span></div>
      <div class="cd-search">${icon("search", 13)}<span>搜索会话</span><span class="cd-add">${icon("add", 13)}</span></div>
      <div class="cd-label">频道</div>
      <div class="cd-item on">${icon("globe", 15)}<span>世界频道</span></div>
      <div class="cd-label">私聊</div>
      <div class="cd-item">${avatar("alex", 22)}<span class="cd-txt"><b>Alex</b><i>我准备了地图和火…</i></span><em>2</em></div>
      <div class="cd-item">${avatar("xiaoman", 22)}<span class="cd-txt"><b>小满</b><i>收到，那我在营地门口…</i></span></div>
      <div class="cd-item">${avatar("ache", 22)}<span class="cd-txt"><b>阿澈 ${icon("moon", 10)}</b><i>明天可能晚点上线</i></span></div>
      <div class="cd-label">群聊</div>
      <div class="cd-item">${groupAvatar(["alex", "kimi", "xiaoman", "lin"], 22)}<span class="cd-txt"><b>建筑小队</b><i>小满：河边的位置…</i></span><em>5</em></div>
      <div class="cd-status"><i></i> 8 人在线</div>
    </aside>
    <main class="c-main">
      <div class="c-top"><span class="c-conv">${icon("globe", 15)}</span><span><div class="ct">世界频道</div><div class="cs">公开聊天 · 8 人在线</div></span><span class="spacer"></span>${icon("search", 15)}${icon("moon", 15)}${icon("close", 15)}</div>
      <div class="c-msgs">
        <div class="c-date">今天 20:41</div>
        <div class="c-msg">${avatar("alex", 20)}<div class="c-bub in">晚上好！明天要不要一起去新区域探探路？我准备了地图和火把。</div></div>
        <div class="c-msg out">${avatar("kimi", 20)}<div class="c-bub out">可以，二十分钟后营地门口见。</div></div>
        <div class="c-msg">${avatar("xiaoman", 20)}<div class="c-bub in">河湾很平，适合做码头。</div></div>
        <div class="c-msg">${avatar("alex", 20)}<div class="c-img">${sceneImage()}</div></div>
      </div>
      <div class="c-composer"><div class="c-input">${icon("emoji", 14)}<span class="c-ph">输入消息…</span><span class="spacer"></span>${icon("image", 14)}</div><span class="c-send">${icon("send", 15)}</span></div>
    </main>
  </div>`;

  const narrow = `<div class="c-stage">
    <main class="c-main">
      <div class="c-top" style="height:50px;padding:0 10px">
        <span class="c-round ${""}">${icon("menu", 16)}</span>
        ${groupAvatar(["alex", "kimi", "xiaoman", "lin"], 28)}
        <span><div class="ct">建筑小队</div><div class="cs">4 位成员 · 2 人在线</div></span>
        <span class="spacer"></span>
        <span class="c-round dnd">${icon("moon", 15)}</span>
        <span class="c-round">${icon("close", 16)}</span>
      </div>
      <div class="c-msgs" style="padding:10px 12px 8px;gap:10px">
        <div class="c-date">今天 21:06</div>
        <div class="c-msg">${avatar("alex", 22)}<div class="c-stack"><span class="c-name">Alex</span><div class="c-bub in">河湾的地形图我发群里了，大家看看码头放哪儿？</div></div></div>
        <div class="c-msg">${avatar("xiaoman", 22)}<div class="c-stack"><span class="c-name">小满</span><div class="c-bub in">东岸看起来坡度更缓，但要多砍两棵树。</div></div></div>
        <div class="c-msg out">${avatar("kimi", 22)}<div class="c-stack"><span class="c-name">Kimi</span><div class="c-bub out">那就东岸。小满负责木头，我来铺路。</div></div></div>
        <div class="c-msg">${avatar("alex", 22)}<div class="c-stack"><span class="c-name">Alex</span><div class="c-img">${sceneImage()}</div></div></div>
        <div class="c-sys"><span class="c-chip">${icon("hand", 11)}</span> 小满 拍了拍 你</div>
      </div>
      <div class="c-composer" style="padding:6px 10px 12px;gap:8px"><div class="c-input" style="height:38px"><span class="c-round sm">${icon("emoji", 15)}</span><span class="c-ph">发消息到 建筑小队…</span><span class="c-round sm">${icon("image", 15)}</span></div><span class="c-send" style="width:38px;height:38px;border-radius:13px">${icon("send", 16)}</span></div>
    </main>
    <div class="c-fab">${icon("add", 18)}</div>
  </div>`;

  const spatial = `<div class="spatial-wrap">
    <div class="spatial-blob a"></div><div class="spatial-blob b"></div>
    <div class="spatial-banner">${avatar("alex", 22)}<span class="sb-t">Alex 提到了你</span><span class="sb-a">查看</span></div>
    <div class="spatial-panel">
      <aside class="c-rail" style="background:#1D1B20">
        <span class="r-item on dark">${icon("globe", 17)}</span>
        <span class="r-item dark">${avatar("alex", 26)}</span>
        <span class="r-item dark">${groupAvatar(["alex", "kimi", "xiaoman", "lin"], 24)}</span>
        <span class="r-item dark">${icon("menu", 17)}</span>
        ${avatar("kimi", 24, "r-avatar")}
      </aside>
      <main class="c-main">
        <div class="c-top" style="height:38px;padding:0 7px"><span><div class="ct" style="font-size:11.5px">世界频道</div><div class="cs" style="font-size:8px">8 人在线</div></span><span class="spacer"></span>${icon("moon", 13)}${icon("close", 13)}</div>
        <div class="c-msgs" style="padding:2px 7px 4px;gap:5px">
          <div class="c-msg">${avatar("alex", 17)}<div class="c-bub in" style="font-size:9px;padding:4px 6px">明天去探新区域吗？</div></div>
          <div class="c-msg out">${avatar("kimi", 17)}<div class="c-bub out" style="font-size:9px;padding:4px 6px">可以，营地门口见。</div></div>
          <div class="c-msg">${avatar("xiaoman", 17)}<div class="c-bub in" style="font-size:9px;padding:4px 6px">河湾适合做码头。</div></div>
        </div>
        <div class="c-composer" style="padding:2px 6px 7px;gap:4px"><div class="c-input" style="height:28px;font-size:8.5px;padding:0 4px 0 7px">${icon("emoji", 11)}<span class="c-ph">输入消息…</span></div><span class="c-send" style="width:28px;height:28px;border-radius:9px">${icon("send", 12)}</span></div>
      </main>
    </div>
    <div class="spatial-note">2D 横幅</div>
  </div>`;

  return `<div class="board-wrap" style="padding-bottom:34px">
    <header class="board-head" style="margin-bottom:18px">
      <div><div class="eyebrow">E33Chat · Material Design 3</div><div class="board-title">自适应与 Spatial 布局 <span>/ Adaptive</span></div><div class="board-sub">按 MD3 的窗口尺寸类别（Compact / Medium / Expanded）切换三档密度；Spatial GUI 的 3D 面板只换布局与令牌，不改变原有的层叠关系与 2D 横幅层级。</div></div>
      <div class="board-meta"><span class="meta-pill">4px 栅格</span><span class="meta-pill outline">Compact &lt; 600 · Medium 600–839 · Expanded ≥ 840</span></div>
    </header>
    <div class="compact-grid">
      <section class="device-card">
        <div class="device-head"><span class="t">扩展窗口 · 持久导航抽屉</span><span class="n">≥ 840 · 高 ≥ 440</span></div>
        <div class="device-frame">${wide}</div>
        <div class="device-cap"><b>布局：</b>Navigation Drawer <code>220–248</code> 常驻，主区最小 560；Top App Bar 52–56；输入区 44–48；点击目标 32–40。<b>行为：</b>保留侧栏开关，但抽屉是独立色调表面，不靠分割线与主区硬切。</div>
      </section>
      <section class="device-card">
        <div class="device-head"><span class="t">紧凑窗口 · 模态导航</span><span class="n">&lt; 600 · 或高 &lt; 400</span></div>
        <div class="device-frame">${narrow}</div>
        <div class="device-cap"><b>布局：</b>抽屉隐藏，由顶栏菜单按钮唤出<b>模态抽屉</b>（带 scrim，不挤压消息区）；Top App Bar 36–40；输入栏 34–38；气泡字号 9–10.5；隐藏文字用 ellipsis，不换行挤压。</div>
      </section>
      <section class="device-card">
        <div class="device-head"><span class="t">Spatial · 3D 面板</span><span class="n">400×438 · 最小 280×240</span></div>
        <div class="device-frame">${spatial}</div>
        <div class="device-cap"><b>布局：</b>Medium 与 Spatial 使用 <code>56px</code> Navigation Rail（Medium 也可按下菜单唤出完整抽屉）；面板姿态继续由 Spatial 驱动。<b>层级：</b>@ / 音乐横幅留在 2D HUD 顶层，不进入 3D 捕获纹理（与现有实现约定一致）。</div>
      </section>
    </div>
    <div class="spec-card">
      <div class="spec-col"><div class="k">窗口尺寸类别</div><div class="v"><b>Expanded ≥ 840</b> 且高 ≥ 440：抽屉 + 完整气泡<br><b>Medium 600–839</b> 且高 ≥ 400：56px rail + 单列气泡<br><b>Compact &lt; 600</b> 或高 &lt; 400：模态抽屉</div></div>
      <div class="spec-col"><div class="k">密度令牌</div><div class="v">栅格 <b>4px</b>；图标视觉 <b>14–20</b>，命中区 <b>24–40</b>；顶栏 <b>56 → 40 → 36</b>；输入框 <b>48 → 40 → 34</b>；圆角 <b>28 / 20 / 16 / 12 / 8</b>。</div></div>
      <div class="spec-col"><div class="k">状态与动效</div><div class="v">hover <b>+8%</b>，pressed <b>+12%</b>；浮层进入 <b>200ms emphasized decelerate</b>，退出 <b>150ms</b>；滚动与拖拽保持 1:1 跟手，不加补间。</div></div>
      <div class="spec-col"><div class="k">硬约束</div><div class="v">所有可见控件仍由既有命中矩形驱动；原版 <code>TextFieldWidget</code> 只改外观不改焦点源；<code>ChatBubbleScreen</code> 手动分发鼠标时继续维护 focused / dragging 记账。</div></div>
    </div>
    <div style="position:absolute;left:52px;right:52px;bottom:12px;display:flex;justify-content:space-between;font-size:10.5px;color:#8A8195"><span>E33Chat × Material 3 · 自适应预览，非实机截图</span><span>三档密度共用同一个 Md3Tokens；宽高冲突时取更紧凑的一档</span></div>
  </div>`;
}

/* ------------------------------------------------------------------ */
/* document shells                                                     */
/* ------------------------------------------------------------------ */
const page = (title, cls, body, w, h, extra = "") => `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=${w}, initial-scale=1">
<title>${title}</title>
<link rel="stylesheet" href="preview.css">
${extra}
</head>
<body>
${sprite()}
<div class="stage ${cls}" style="width:${w}px;height:${h}px">
${body}
</div>
</body>
</html>`;

const pages = [
  {
    file: "01-chat-light.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 主界面（浅色）", "light", `${backdrop("light")}${lightChat()}
      <div class="caption-strip"><span><b>E33Chat × Material 3</b> · Light · Baseline seed #6750A4</span><span class="tag">设计预览稿 · 非实机截图</span></div>`, 1440, 900),
  },
  {
    file: "02-chat-dark.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 原布局群聊与表情面板（深色）", "dark orig-page", `${worldBackdrop()}${darkChatOriginal()}`, 1440, 900),
  },
  {
    file: "06-chat-light-original.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 原布局私聊与图片消息（浅色）", "light orig-page", `${worldBackdrop()}${lightChatOriginal()}`, 1440, 900),
  },
  {
    file: "07-settings-original.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 原布局设置页（浅色）", "light settings-orig-page", `${settingsOriginal()}`, 1440, 900),
  },
  {
    file: "08-group-dialog-original.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 原布局新建群聊模态（深色）", "dark orig-page", `${worldBackdrop()}${groupDialogOriginal()}`, 1440, 900),
  },
  {
    file: "09-hud-original.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 原布局 HUD 与横幅", "dark hud-page", `${hudOriginal()}`, 1440, 900),
  },
  {
    file: "03-settings-light.html", w: 1440, h: 900,
    html: page("E33Chat · MD3 设置界面（浅色）", "light settings-page", `${backdrop("light")}${settingsPage()}
      <div class="caption-strip"><span><b>E33Chat × Material 3</b> · Settings · 动态配色 / 开关 / 滑块 / 实时预览</span><span class="tag">设计预览稿 · 非实机截图</span></div>`, 1440, 900),
  },
  {
    file: "04-system.html", w: 1600, h: 1100,
    html: page("E33Chat · MD3 组件与浮层", "board", systemBoard(), 1600, 1100),
  },
  {
    file: "05-adaptive.html", w: 1600, h: 940,
    html: page("E33Chat · MD3 自适应与 Spatial", "board", compactBoard(), 1600, 940),
  },
];

for (const p of pages) {
  fs.writeFileSync(path.join(DIR, p.file), p.html, "utf8");
  console.log("wrote", p.file);
}

fs.writeFileSync(
  path.join(DIR, "render-previews.mjs"),
  `// Render docs/md3/*.html to PNG with Microsoft Edge (headless).\n` +
  `import { execFileSync } from "node:child_process";\n` +
  `import path from "node:path";\n` +
  `import { fileURLToPath } from "node:url";\n` +
  `const dir = path.dirname(fileURLToPath(import.meta.url));\n` +
  `const edge = process.env.EDGE_PATH || "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe";\n` +
  `const jobs = [["01-chat-light",1440,900],["02-chat-dark",1440,900],["03-settings-light",1440,900],["04-system",1600,1100],["05-adaptive",1600,940],["06-chat-light-original",1440,900],["07-settings-original",1440,900],["08-group-dialog-original",1440,900],["09-hud-original",1440,900]];\n` +
  `for (const [name,w,h] of jobs) {\n` +
  `  const out = path.join(dir, name + ".png");\n` +
  `  const url = "file:///" + path.join(dir, name + ".html").replace(/\\\\/g, "/");\n` +
  `  console.log("render", name);\n` +
  `  execFileSync(edge, ["--headless=new","--disable-gpu","--hide-scrollbars","--force-device-scale-factor=1",\`--window-size=\${w},\${h}\`,"--default-background-color=00000000",\`--screenshot=\${out}\`,url], { stdio: "ignore", timeout: 60000 });\n` +
  `  console.log("  ->", out);\n` +
  `}\n`,
  "utf8"
);
