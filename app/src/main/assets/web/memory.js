// Mobile Memory viewer & editor modeled after desktop Nookling's memory.js:
// Shows her recent memories with layer (认知 / 经历 / 没聊完), feeling strip (感觉：...),
// provenance, pinned/public/faded badges, detail actions, manual write, and one-tap chat tidying.

const app = window.nooklingAndroid || null;
const $ = (id) => document.getElementById(id);

const LAYER_META = {
  knowledge: { label: "认知", icon: "💡" },
  experience: { label: "经历", icon: "📖" },
  thread: { label: "没聊完", icon: "🧵" },
};

let allRows = [];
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
  if (!app?.getMemories) return;
  try {
    const data = JSON.parse(app.getMemories());
    herName = data.herName || "她";
    allRows = data.memories || [];
    stats = data.stats || stats;
    render();
  } catch {}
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
  $("title").textContent = `${herName}的记忆`;
  $("subtitle").textContent = `有效 ${stats.active} 条 · 常驻 ${stats.pinned} 条`;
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
    m.uses > 0 ? `已经想起过 ${m.uses} 次（最近一次：${fmtDay(m.used)}）` : "记下后还没有被重新想起过",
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

reloadFromApp();
