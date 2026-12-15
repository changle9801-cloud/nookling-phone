// Mobile Memory viewer & editor modeled after desktop Nookling's memory.js:
// Shows her recent memories with layer (认知 / 经历 / 没聊完), feeling strip (感觉：...),
// provenance, pinned/public/faded badges, detail actions, manual write, and one-tap chat tidying.

import { mountNotebook } from "./notebook_ui.js";

const app = window.nooklingAndroid || null;
const $ = (id) => document.getElementById(id);

let viewMode = "notebook"; // "notebook" | "memory" | "habits"
const nbCtrl = mountNotebook($("pane-notebook"), {
  app,
  onToast: (msg) => toast(msg),
});

function switchMode(next) {
  viewMode = next === "memory" ? "memory" : (next === "habits" ? "habits" : "notebook");
  $("pane-notebook").style.display = viewMode === "notebook" ? "block" : "none";
  $("pane-memory").style.display = viewMode === "memory" ? "block" : "none";
  $("pane-habits").style.display = viewMode === "habits" ? "block" : "none";
  $("btn-add").style.display = viewMode === "memory" ? "" : "none";
  for (const b of $("mode-switch").querySelectorAll("button[data-mode]")) {
    b.classList.toggle("on", b.dataset.mode === viewMode);
  }
  renderHeader();
  if (viewMode === "habits") renderHabits();
}
$("mode-switch").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-mode]");
  if (b) switchMode(b.dataset.mode);
});

const LAYER_META = {
  knowledge: { label: "认知", icon: "💡" },
  experience: { label: "经历", icon: "📖" },
  thread: { label: "没聊完", icon: "🧵" },
};

let allRows = [];
let allHabits = [];
let stats = { active: 0, felt: 0, faded: 0, publicCount: 0, pinned: 0 };
let herName = "她";

const filter = {
  layer: "",
  activeOnly: true,
  feltOnly: false,
  fadedOnly: false,
  pubOnly: false,
  q: "",
};

let picked = null;
let addLayer = "knowledge";
let addScope = "private";
let toastTimer = 0;

function toast(msg) {
  const el = $("toast");
  el.textContent = msg;
  el.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove("show"), 2300);
}

function fmtDay(ms) {
  if (!ms) return "";
  const d = new Date(ms);
  const m = d.getMonth() + 1;
  const day = d.getDate();
  const hh = String(d.getHours()).padStart(2, "0");
  const mm = String(d.getMinutes()).padStart(2, "0");
  return `${m}月${day}日 ${hh}:${mm}`;
}

function fmtShortDay(ms) {
  if (!ms) return "";
  const d = new Date(ms);
  return `${d.getMonth() + 1}月${d.getDate()}日`;
}

function reloadFromApp() {
  if (!app?.getMemories) {
    renderHeader();
    return;
  }
  try {
    const data = JSON.parse(app.getMemories());
    herName = data.herName || "她";
    allRows = data.memories || [];
    allHabits = data.habits || [];
    stats = data.stats || stats;
    if (data.notebook) nbCtrl.setData(data.notebook);
    else nbCtrl.reload();
    render();
    renderHabits();
  } catch {}
}

function renderHeader() {
  if (viewMode === "notebook") {
    const nb = nbCtrl.getState();
    const totalActive = (nb.counts?.user || 0) + (nb.counts?.her || 0) + (nb.counts?.together || 0);
    $("title").textContent = `${herName}的小笔记`;
    $("subtitle").textContent = `惦记中 ${totalActive} 条 · 与书桌共用同一本`;
  } else if (viewMode === "habits") {
    $("title").textContent = `${herName}学到的习惯`;
    $("subtitle").textContent = `共 ${allHabits.length} 条默契 · 随时可纠正或忘掉`;
  } else {
    $("title").textContent = `${herName}的记忆本`;
    $("subtitle").textContent = `有效 ${stats.active} 条 · 常驻 ${stats.pinned} 条`;
  }
}

const HABIT_KIND_META = {
  nickname: "💬 专属称呼",
  action_pref: "✨ 动作偏好",
  inside_joke: "🤭 共同的梗",
  game_pref: "🎲 邀约频率",
  companion_pref: "💗 默认陪伴方式",
};

const COMPANION_STYLES = [
  { id: "", label: "不固定（每次按需选）" },
  { id: "accompany", label: "🤗 陪陪我" },
  { id: "listen", label: "👂 听我说说" },
  { id: "cheer", label: "🎉 逗我开心" },
  { id: "quiet", label: "🤫 安静待着" },
  { id: "advise", label: "💡 帮我想办法" },
];

function renderHabits() {
  const pane = $("pane-habits");
  if (!pane) return;
  pane.innerHTML = "";

  const rememberedStyle = (allHabits.find((h) => h.kind === "companion_pref")?.value) || "";
  const intro = document.createElement("div");
  intro.className = "habit-card";
  intro.innerHTML = `
    <div style="font-size:13.5px;font-weight:700;color:var(--ink);">💗 情绪低落时的陪伴方式（仅你愿意时记住）</div>
    <div style="font-size:12px;color:var(--muted);margin-top:4px;line-height:1.55;">
      平时默认只对当次聊天生效；不会凭你熬夜、沉默或用的软件猜测情绪。全部默契仅保存在本机，绝不放进串门名片。
    </div>
  `;
  const pills = document.createElement("div");
  pills.className = "style-pills";
  for (const st of COMPANION_STYLES) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "style-pill" + (rememberedStyle === st.id ? " on" : "");
    b.textContent = st.label;
    b.onclick = () => {
      app?.setRememberedCompanionStyle?.(st.id);
      toast(st.id ? `已记住下次优先「${st.label}」` : "已恢复为每次按需选择");
      if (!app?.setRememberedCompanionStyle) {
        allHabits = allHabits.filter((h) => h.kind !== "companion_pref");
        if (st.id) allHabits.unshift({ id: "companion_pref", kind: "companion_pref", key: "companion_style", label: `情绪低落时偏好：${st.label}`, value: st.id, updatedAt: Date.now() });
        renderHabits();
      }
    };
    pills.append(b);
  }
  intro.append(pills);
  pane.append(intro);

  const visibleHabits = allHabits.filter((h) => h.kind !== "companion_pref");
  if (!visibleHabits.length) {
    const empty = document.createElement("div");
    empty.className = "empty";
    empty.innerHTML = "她还没有学到特别的习惯。<br>试着在聊天里告诉她「以后叫我…」「我喜欢看你吹泡泡」，或多玩几次小游戏，她学到的默契都会出现在这里，每一条都可以纠正或忘掉。";
    pane.append(empty);
    return;
  }

  for (const h of visibleHabits) {
    const card = document.createElement("article");
    card.className = "habit-card";
    const kindLabel = HABIT_KIND_META[h.kind] || "💞 默契";
    card.innerHTML = `
      <div class="habit-top">
        <div class="habit-label"></div>
      </div>
      <div class="habit-meta">
        <span class="tag">${kindLabel}</span>
        <span>更新于 ${fmtShortDay(h.updatedAt)}</span>
        <span class="tag">🔒 仅本机私密</span>
      </div>
    `;
    card.querySelector(".habit-label").textContent = h.label;

    const acts = document.createElement("div");
    acts.className = "habit-acts";

    if (h.kind === "action_pref") {
      const flip = document.createElement("button");
      flip.type = "button";
      flip.className = "btn-sm";
      const nextVal = h.value === "like" ? "dislike" : "like";
      flip.textContent = nextVal === "like" ? "改为喜欢（多做）" : "改为少做";
      flip.onclick = () => {
        const nextLabel = nextVal === "like" ? h.label.replace(/不太喜欢|已改口减少/g, "喜欢看") : h.label.replace(/喜欢看|会更常做/g, "少做");
        app?.updateHabit?.(h.id, nextLabel, nextVal);
        toast("已纠正这条偏好");
      };
      acts.append(flip);
    }

    const editBtn = document.createElement("button");
    editBtn.type = "button";
    editBtn.className = "btn-sm";
    editBtn.textContent = "✏️ 纠正";
    editBtn.onclick = () => {
      const next = window.prompt("改成你希望她记住的说法：", h.label);
      if (next && next.trim()) {
        const newVal = h.kind === "nickname" ? next.trim().replace(/^叫你[「“]?|[」”]$/g, "") : h.value;
        app?.updateHabit?.(h.id, next.trim(), newVal);
        toast("已更新这条习惯");
      }
    };
    acts.append(editBtn);

    const delBtn = document.createElement("button");
    delBtn.type = "button";
    delBtn.className = "btn-sm danger";
    delBtn.textContent = "🗑️ 忘掉";
    delBtn.onclick = () => {
      app?.deleteHabit?.(h.id);
      toast("她已经把这条习惯忘掉啦");
      if (!app?.deleteHabit) {
        allHabits = allHabits.filter((x) => x.id !== h.id);
        renderHabits();
      }
    };
    acts.append(delBtn);

    card.append(acts);
    pane.append(card);
  }
}

function filteredRows() {
  const q = filter.q.trim().toLowerCase();
  return allRows.filter((m) => {
    if (filter.activeOnly && m.status !== "active") return false;
    if (filter.layer && m.layer !== filter.layer) return false;
    if (filter.feltOnly && !m.felt) return false;
    if (filter.fadedOnly && !m.faded) return false;
    if (filter.pubOnly && m.scope !== "public") return false;
    if (q) {
      const hay = `${m.text} ${m.felt || ""} ${m.source || ""}`.toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  });
}

function render() {
  renderHeader();
  $("cnt-felt").textContent = stats.felt;
  $("cnt-faded").textContent = stats.faded;
  $("cnt-pub").textContent = stats.publicCount;

  const list = $("mem-list");
  list.innerHTML = "";
  const rows = filteredRows();
  if (!rows.length) {
    list.innerHTML = `
      <div class="empty">
        ${allRows.length
          ? "当前筛选条件下没有匹配的记忆。"
          : "这里还没有记下什么事。<br>平时和她多聊几句、点 👁️ 眼睛一起看屏幕、或点右上角「✨ 整理」和「＋ 写一条」，她记下的事都会出现在这里。"}
      </div>`;
    return;
  }

  for (const m of rows) {
    const meta = LAYER_META[m.layer] || LAYER_META.experience;
    const card = document.createElement("article");
    card.className = "mem-card" +
      (m.felt ? " has-felt" : "") +
      (m.faded ? " is-faded" : "") +
      (m.status !== "active" ? " is-inactive" : "");

    const textEl = document.createElement("p");
    textEl.className = "mem-text";
    textEl.textContent = m.text;
    card.append(textEl);

    if (m.felt) {
      const feltEl = document.createElement("div");
      feltEl.className = "mem-felt";
      feltEl.textContent = `感觉：${m.felt}`;
      card.append(feltEl);
    }

    const foot = document.createElement("div");
    foot.className = "mem-foot";
    const addTag = (txt, cls = "") => {
      const s = document.createElement("span");
      s.className = `tag ${cls}`;
      s.textContent = txt;
      foot.append(s);
    };
    addTag(`${meta.icon} ${meta.label}`);
    if (m.pinned) addTag("📌 常驻", "pin");
    if (m.scope === "public") addTag("🌿 串门公开", "pub");
    if (m.faded) addTag("已淡化", "dim");
    if (m.status === "stale") addTag("已过期", "dim");
    if (m.status === "closed") addTag("已完结", "dim");

    const src = document.createElement("span");
    src.className = "mem-src";
    src.textContent = `${fmtShortDay(m.at)} · ${m.source || "聊天时"}`;
    foot.append(src);

    card.append(foot);
    card.onclick = () => openDetail(m);
    list.append(card);
  }
}

// ---- Detail & Edit Sheet ----

function openDetail(m) {
  picked = m;
  const meta = LAYER_META[m.layer] || LAYER_META.experience;
  $("detail-title").textContent = `${meta.icon} ${meta.label}记忆`;
  $("detail-view").style.display = "block";
  $("detail-edit").style.display = "none";

  const tags = $("detail-tags");
  tags.innerHTML = "";
  const putTag = (txt, cls = "") => {
    const s = document.createElement("span");
    s.className = `tag ${cls}`;
    s.textContent = txt;
    tags.append(s);
  };
  putTag(m.scope === "public" ? "🌿 串门可聊" : "🔒 仅本机私密", m.scope === "public" ? "pub" : "");
  if (m.pinned) putTag("📌 常驻", "pin");
  if (m.faded) putTag("已淡化", "dim");
  if (m.status !== "active") putTag(m.status === "closed" ? "已完结" : "已过期", "dim");

  $("detail-text").textContent = m.text;

  const facts = [
    `记于 ${fmtDay(m.at)} · 出处：${m.source || "聊天时"}`,
    m.felt ? `她当时的感觉：${m.felt}` : "",
    m.uses > 0 ? `在聊天里想起过 ${m.uses} 次（最近一次：${fmtDay(m.used)}）` : "记下后还没有被重新想起过",
    m.askedAt ? `上次主动问过：${fmtDay(m.askedAt)}（没回复就不再追问）` : "",
    m.faded ? `于 ${fmtShortDay(m.faded)} 自然淡化（聊到很相关的话题时会重新变清晰）` : "",
  ].filter(Boolean);
  const ul = $("detail-facts");
  ul.innerHTML = "";
  for (const f of facts) {
    const li = document.createElement("li");
    li.textContent = f;
    ul.append(li);
  }

  const actions = $("detail-actions");
  actions.innerHTML = "";
  const mk = (txt, cls, fn) => {
    const b = document.createElement("button");
    b.type = "button";
    b.className = `btn-sm ${cls}`;
    b.textContent = txt;
    b.onclick = fn;
    actions.append(b);
  };

  if (m.linkedNoteId) {
    mk("🗒️ 翻到关联小笔记", "pri", () => {
      closeDetail();
      switchMode("notebook");
      nbCtrl.openNoteById(m.linkedNoteId);
    });
  }

  mk("✏️ 编辑", "", () => {
    $("edit-text").value = m.text;
    $("edit-felt").value = m.felt || "";
    $("detail-view").style.display = "none";
    $("detail-edit").style.display = "block";
  });

  mk(m.pinned ? "取消常驻" : "📌 设为常驻", m.pinned ? "" : "pri", () => {
    app?.updateMemory?.(JSON.stringify({ id: m.id, pinned: !m.pinned }));
    closeDetail();
    toast(m.pinned ? "已取消常驻" : "已设为常驻记忆");
  });

  mk(m.scope === "public" ? "🔒 改为私密" : "🌿 设为串门公开", "", () => {
    const nextScope = m.scope === "public" ? "private" : "public";
    app?.updateMemory?.(JSON.stringify({ id: m.id, scope: nextScope }));
    closeDetail();
    toast(nextScope === "public" ? "串门时可以聊起这条啦" : "已改为仅本机私密");
  });

  if (m.faded) {
    mk("✨ 变清晰", "pri", () => {
      app?.updateMemory?.(JSON.stringify({ id: m.id, clearFade: true }));
      closeDetail();
      toast("这条记忆又清晰起来了");
    });
  }

  if (m.status === "active") {
    const nextSt = m.layer === "thread" ? "closed" : "stale";
    mk(m.layer === "thread" ? "✅ 标为已完结" : "🌫️ 标为过期", "", () => {
      app?.updateMemory?.(JSON.stringify({ id: m.id, status: nextSt }));
      closeDetail();
      toast(nextSt === "closed" ? "已完结这条跟进" : "已标为过期");
    });
  } else {
    mk("↩️ 恢复有效", "pri", () => {
      app?.updateMemory?.(JSON.stringify({ id: m.id, status: "active" }));
      closeDetail();
      toast("已恢复为有效记忆");
    });
  }

  mk("🗑️ 删除", "danger", () => {
    app?.deleteMemory?.(m.id);
    closeDetail();
    toast("已删除这条记忆");
  });

  $("detail-backdrop").classList.add("open");
}

function closeDetail() {
  $("detail-backdrop").classList.remove("open");
  picked = null;
}

$("detail-close").onclick = closeDetail;
$("detail-backdrop").addEventListener("click", (e) => {
  if (e.target === $("detail-backdrop")) closeDetail();
});
$("edit-cancel").onclick = () => {
  $("detail-edit").style.display = "none";
  $("detail-view").style.display = "block";
};
$("edit-save").onclick = () => {
  if (!picked) return;
  const text = $("edit-text").value.trim();
  if (!text) { toast("记忆内容不能为空"); return; }
  app?.updateMemory?.(JSON.stringify({ id: picked.id, text, felt: $("edit-felt").value.trim() }));
  closeDetail();
  toast("已保存修改");
};

// ---- Add Memory Sheet ----

function openAdd() {
  $("add-text").value = "";
  $("add-pinned").checked = false;
  $("add-backdrop").classList.add("open");
  setTimeout(() => $("add-text").focus(), 180);
}
function closeAdd() { $("add-backdrop").classList.remove("open"); }

$("btn-add").onclick = openAdd;
$("add-close").onclick = closeAdd;
$("add-backdrop").addEventListener("click", (e) => {
  if (e.target === $("add-backdrop")) closeAdd();
});

$("add-layer").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  addLayer = b.dataset.val;
  for (const x of $("add-layer").querySelectorAll("button")) x.classList.toggle("on", x.dataset.val === addLayer);
});

$("add-scope").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  addScope = b.dataset.val;
  for (const x of $("add-scope").querySelectorAll("button")) x.classList.toggle("on", x.dataset.val === addScope);
});

$("add-submit").onclick = () => {
  const text = $("add-text").value.trim();
  if (!text) { toast("先写点内容再记下来吧"); return; }
  app?.addMemory?.(JSON.stringify({
    text,
    layer: addLayer,
    scope: addScope,
    pinned: $("add-pinned").checked,
  }));
  closeAdd();
  toast("已经写进她的记忆本啦");
};

// ---- Filters & Top Actions ----

$("btn-back").onclick = () => app?.close?.();
$("search").addEventListener("input", (e) => { filter.q = e.target.value; render(); });
$("btn-export").onclick = () => app?.exportMemories?.();

$("layer-chips").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-layer]");
  if (!b) return;
  filter.layer = b.dataset.layer;
  for (const x of $("layer-chips").querySelectorAll("button")) x.classList.toggle("on", x.dataset.layer === filter.layer);
  render();
});

$("chip-status").onclick = () => {
  filter.activeOnly = !filter.activeOnly;
  $("chip-status").classList.toggle("on", filter.activeOnly);
  $("chip-status").textContent = filter.activeOnly ? "仅看有效" : "全部状态";
  render();
};

$("chip-felt").onclick = () => {
  filter.feltOnly = !filter.feltOnly;
  $("chip-felt").classList.toggle("on", filter.feltOnly);
  render();
};

$("chip-faded").onclick = () => {
  filter.fadedOnly = !filter.fadedOnly;
  $("chip-faded").classList.toggle("on", filter.fadedOnly);
  render();
};

$("chip-pub").onclick = () => {
  filter.pubOnly = !filter.pubOnly;
  $("chip-pub").classList.toggle("on", filter.pubOnly);
  render();
};

$("btn-tidy").onclick = () => {
  const btn = $("btn-tidy");
  btn.disabled = true;
  btn.textContent = "整理中…";
  app?.tidyNow?.();
};

// ---- Kotlin -> JS Hooks ----

window.nooklingMemory = {
  refresh: () => reloadFromApp(),
  onTidyDone: (ok, msg) => {
    const btn = $("btn-tidy");
    btn.disabled = false;
    btn.textContent = "✨ 整理";
    toast(msg);
    if (ok) reloadFromApp();
  },
};

const qpMem = new URLSearchParams(location.search);
if (qpMem.get("demo") === "1") {
  nbCtrl.setData({
    herName: "小窝",
    counts: { user: 1, her: 2, together: 0 },
    plans: [{
      id: "whale_bookmark", emoji: "🐋", title: "画鲸鱼书签",
      noteText: "我想画一张鲸鱼书签。尾巴要画得翘一点。",
      detail: "在书桌前准备起稿，画好以后还可以一起给小鲸鱼取名字~",
      inviteProposal: "等鲸鱼书签画好了，我们一起给小鲸鱼取名字吧",
      started: true, done: false,
    }],
    notes: [
      { id: 1, page: "user", text: "你想周末读完那本小说，还剩最后两章", detail: "", status: "active", source: "屋里聊天", planId: "", pendingInvite: false, whenLabel: "周末", askCount: 0, outcome: "", feeling: "", history: [{ at: Date.now() - 3600000, kind: "created", text: "记下：你想周末读完那本小说" }], createdAt: Date.now() - 3600000, updatedAt: Date.now() - 3600000 },
      { id: 2, page: "her", text: "我想画一张鲸鱼书签。尾巴要画得翘一点。", detail: "在书桌前准备起稿，画好以后还可以一起给小鲸鱼取名字~", status: "active", source: "小屋计划", planId: "whale_bookmark", pendingInvite: false, whenLabel: "", askCount: 0, outcome: "", feeling: "", history: [{ at: Date.now() - 1800000, kind: "created", text: "记下：画鲸鱼书签" }], createdAt: Date.now() - 1800000, updatedAt: Date.now() - 1800000 },
      { id: 3, page: "her", text: "周六一起给小鲸鱼取名字", detail: "她先记在了自己这页，等你答应后再翻到「一起约好的」", status: "active", source: "屋里聊天", planId: "", pendingInvite: true, whenLabel: "周六", askCount: 0, outcome: "", feeling: "", history: [{ at: Date.now() - 600000, kind: "created", text: "提议：周六一起给小鲸鱼取名字" }], createdAt: Date.now() - 600000, updatedAt: Date.now() - 600000 },
    ],
  });
  allHabits = [
    { id: "nickname", kind: "nickname", key: "nickname", label: "叫你「阿明」", value: "阿明", updatedAt: Date.now() - 7200000 },
    { id: "act_bubbles", kind: "action_pref", key: "bubbles", label: "喜欢看你「吹泡泡」（会更常做）", value: "like", updatedAt: Date.now() - 3600000 },
    { id: "game_ttt", kind: "game_pref", key: "ttt", label: "少邀你玩「井字棋」（多次跳过/婉拒）", value: "less", updatedAt: Date.now() - 1800000 },
    { id: "companion_pref", kind: "companion_pref", key: "companion_style", label: "情绪低落时偏好：👂 听我说说", value: "listen", updatedAt: Date.now() - 900000 },
  ];
}
const initTab = qpMem.get("tab");
switchMode(initTab === "memory" ? "memory" : (initTab === "habits" ? "habits" : "notebook"));
reloadFromApp();
