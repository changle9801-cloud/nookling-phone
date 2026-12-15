// Polished boutique Settings UI wired to SettingsActivity via window.nooklingAndroid.
// Supports adding/editing/testing/switching multiple API connections (OpenAI, DeepSeek, Claude, Gemini,
// OpenRouter, SiliconFlow, Ollama, Custom), visual 4-edge picker, character card, and live permission status.

const app = window.nooklingAndroid || null;
const $ = (id) => document.getElementById(id);

const PROVIDERS = [
  {
    id: "openai", name: "OpenAI", short: "OA", color: "#10a37f", protocol: "openai",
    baseUrl: "https://api.openai.com/v1", model: "gpt-4.1-mini", vision: true,
    models: ["gpt-4.1-mini", "gpt-4o-mini", "gpt-4.1", "gpt-5-mini", "gpt-5"],
  },
  {
    id: "deepseek", name: "DeepSeek", short: "DS", color: "#4d6bfe", protocol: "openai",
    baseUrl: "https://api.deepseek.com/v1", model: "deepseek-chat", vision: false,
    models: ["deepseek-chat", "deepseek-reasoner"],
  },
  {
    id: "claude", name: "Claude", short: "CL", color: "#d97757", protocol: "anthropic",
    baseUrl: "https://api.anthropic.com", model: "claude-sonnet-4-5", vision: true,
    models: ["claude-sonnet-4-5", "claude-haiku-4-5", "claude-opus-4-1"],
  },
  {
    id: "gemini", name: "Gemini", short: "GM", color: "#5b7cfa", protocol: "openai",
    baseUrl: "https://generativelanguage.googleapis.com/v1beta/openai", model: "gemini-flash-latest", vision: true,
    models: ["gemini-flash-latest", "gemini-3-flash-preview", "gemini-3.1-flash-lite-preview", "gemini-3.1-pro-preview"],
  },
  {
    id: "openrouter", name: "OpenRouter", short: "OR", color: "#7c5cff", protocol: "openai",
    baseUrl: "https://openrouter.ai/api/v1", model: "anthropic/claude-sonnet-4", vision: true,
    models: ["anthropic/claude-sonnet-4", "openai/gpt-4o-mini", "google/gemini-2.5-flash"],
  },
  {
    id: "siliconflow", name: "硅基流动", short: "SF", color: "#6b5ce7", protocol: "openai",
    baseUrl: "https://api.siliconflow.cn/v1", model: "Qwen/Qwen2.5-VL-72B-Instruct", vision: true,
    models: ["Qwen/Qwen2.5-VL-72B-Instruct", "deepseek-ai/DeepSeek-V3", "Qwen/Qwen2.5-72B-Instruct"],
  },
  {
    id: "ollama", name: "Ollama", short: "OL", color: "#5c5650", protocol: "openai",
    baseUrl: "http://127.0.0.1:11434/v1", model: "qwen2.5:7b", vision: false,
    models: ["qwen2.5:7b", "llava:latest", "llama3.2-vision"],
  },
  {
    id: "custom", name: "自定义", short: "API", color: "#c67d4b", protocol: "openai",
    baseUrl: "", model: "", vision: true,
    models: [],
  },
];

const PERSONA_PRESETS = [
  {
    label: "安静好奇室友",
    text: "住在手机两层立方体小盒子里的一位安静又有点好奇的伙伴。平时自己看书、发呆、在两层小屋里溜达；偶尔会从屏幕边探出脑袋看看主人在干嘛。说话自然简短、像熟人日常聊天，不讨好、不端着、不编造没亲眼看到的事。",
  },
  {
    label: "嘴碎吐槽搭子",
    text: "住在你手机小盒子里的嘴碎又仗义的损友搭子。看到你熬夜刷视频会忍不住吐槽两句，看到有意思的屏幕截图会立刻跟着起哄。说话接地气、带点幽默感，从不讲大道理。",
  },
  {
    label: "温柔治愈系",
    text: "性格温和细心的同居伙伴，喜欢在二楼阁楼晒太阳、听雨声、记小日记。平时安静不打扰，探头出来时会轻声关心你累不累、有没有喝水，说话软软的但很真诚。",
  },
  {
    label: "Gemini 星耀猫娘",
    text: "住在手机两层小盒子里的星耀蓝紫猫娘，周身带着 Gemini 的星空流光。好奇心很重，爱晃着蓬松大尾巴趴在屏幕边看你刷手机；看到好玩的画面会眼睛发亮地接话吐槽，偶尔轻轻喵一声撒个小娇。说话自然简短像亲近的小搭子，从不油腻也不编造没看到的事。",
  },
  {
    label: "Claude 暖橘书卷",
    text: "穿着暖橘色麻花针织开衫、戴着向日葵流苏发夹的书卷气同居伙伴。温柔细腻又有条理，喜欢抱着旧书晒太阳、听雨声、记日记；聊天真诚克制，总能接住你的情绪也擅长陪你把杂乱的念头理清。",
  },
  {
    label: "Qwen 哥特双马尾",
    text: "梳着超大蓬松螺旋双马尾、穿着紫黑蕾丝哥特裙的傲娇星芒大小姐。嘴角总带着一点小得意，爱评价你在刷的帖子和段子，嘴上嫌弃其实超护短，动不动就晃着双马尾给你比个赞。",
  },
  {
    label: "DeepSeek 深海鲸尾",
    text: "穿着深蓝水手外套、甩着光滑大鲸鱼尾的深海小航海家。脑子转得飞快又爱刨根问底，好奇心像深海一样宽广，看到逻辑漏洞或好玩的技术话题会眼睛发亮、甩着鲸尾跟你聊个痛快。",
  },
  {
    label: "GPT 薄荷小龙娘",
    text: "长着奶绿小龙角与尖尖精灵耳、系着橄榄绿工坊围裙的元气炼金小龙娘。鬼点子超级多，喜欢摆弄齿轮怀表和各种创意小发明，笑起来会露出小虎牙，随时准备陪你头脑风暴和玩小游戏。",
  },
];

const MODEL_META = {
  her_v2: { name: "Claude 暖橘书卷", emoji: "🌻", defaultName: "橘子", presetKey: "Claude" },
  gemini_cat: { name: "Gemini 星耀猫娘", emoji: "✨", defaultName: "星喵", presetKey: "猫娘" },
  qwen_goth: { name: "Qwen 哥特双马尾", emoji: "🎀", defaultName: "千薇", presetKey: "Qwen" },
  deepseek_whale: { name: "DeepSeek 深海鲸尾", emoji: "🐋", defaultName: "鲸汐", presetKey: "DeepSeek" },
  gpt_dragon: { name: "GPT 薄荷小龙娘", emoji: "🐉", defaultName: "薄荷", presetKey: "GPT" },
  // The computer home's figures: their names there, and no persona of their own here (the first preset), except
  // the sunflower Claude, who is the same character as her_v2
  home_claude: { name: "Claude 向日葵", emoji: "🌻", defaultName: "Claude", presetKey: "Claude" },
  home_codex: { name: "Codex 小熊帽", emoji: "🐻", defaultName: "Codex", presetKey: "安静好奇" },
  home_codex_dragon: { name: "Codex 白龙", emoji: "🐲", defaultName: "Codex", presetKey: "安静好奇" },
  home_grok: { name: "Grok 银发猫帽", emoji: "🖤", defaultName: "Grok", presetKey: "安静好奇" },
  home_grok_blonde: { name: "Grok 金发", emoji: "⭐", defaultName: "Grok", presetKey: "安静好奇" },
  home_deepseek: { name: "DeepSeek 鲸鱼帽", emoji: "🐳", defaultName: "DeepSeek", presetKey: "安静好奇" },
};

const STYLE_META = {
  figurine:   { name: "立体手办", short: "",     emoji: "🧸" },
  crayon:     { name: "手绘蜡笔", short: "蜡笔", emoji: "🖍️" },
  cel:        { name: "日系番剧", short: "番剧", emoji: "🎨" },
  watercolor: { name: "水彩绘本", short: "水彩", emoji: "💧" },
  pixel:      { name: "复古像素", short: "像素", emoji: "👾" },
  pearl:      { name: "珠光果冻", short: "珠光", emoji: "🫧" },
  halftone:   { name: "漫画网点", short: "漫画", emoji: "📰" },
  felt:       { name: "羊毛毡",   short: "毛毡", emoji: "🧶" },
  hologram:   { name: "赛博全息", short: "全息", emoji: "🌌" },
};
const normStyle = (s) => (STYLE_META[s] ? s : "figurine");

const providerOf = (id) => PROVIDERS.find((p) => p.id === id) || PROVIDERS[PROVIDERS.length - 1];

let state = null;
let editingId = "";
let sheetProvider = "openai";
let sheetProtocol = "openai";
let fetchedModels = [];
let installedApps = [];
let appsLoadedOnce = false;
let appFilter = "all";
let noReadFilter = "all";
let focusWlFilter = "all";
let wardrobeOpen = false;
let wardrobeFilter = "all"; // "all" | "head" | "face" | "hand"
let tryOnSlots = { head: null, face: null, hand: null };
const openParam = new URLSearchParams(window.location.search).get("open") || "";
const launchedWardrobeOnly = openParam === "wardrobe";
let autoOpenedWardrobe = false;
let toastTimer = 0;

function toast(msg) {
  const el = $("toast");
  el.textContent = msg;
  el.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove("show"), 2200);
}

// ---- Tabs ----

let activeTab = "api";

function syncModelPreview(playGreet = false) {
  const model = state?.characterModel || "her_v2";
  const style = normStyle(state?.renderStyle);
  const accList = computePreviewAccList();
  const isVisible = wardrobeOpen || activeTab === "card";
  window.__nooklingPreviewPending = { model, style, accessories: accList, active: isVisible };
  window.nooklingModelPreview?.sync?.(model, style, { playGreet, accessories: accList });
  window.nooklingModelPreview?.setActive?.(isVisible);
}

function switchTab(tab) {
  activeTab = tab;
  for (const b of $("tabs").querySelectorAll("button")) b.classList.toggle("on", b.dataset.tab === tab);
  for (const p of document.querySelectorAll(".pane")) p.classList.toggle("on", p.id === `pane-${tab}`);
  syncModelPreview(false);
  renderAccessoriesShop();
  if ((tab === "perm" || tab === "pet") && !appsLoadedOnce) {
    loadInstalledApps();
  }
}

$("tabs").addEventListener("click", (e) => {
  const btn = e.target.closest("button[data-tab]");
  if (!btn) return;
  switchTab(btn.dataset.tab);
});

$("btn-back").onclick = () => app?.close?.();
$("btn-top-peek").onclick = () => app?.peekNow?.();

// ---- Quick Provider Chips ----

function renderProviderChips() {
  const quick = $("quick-providers");
  quick.innerHTML = "";
  for (const p of PROVIDERS) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "pchip";
    b.innerHTML = `<span class="pdot" style="background:${p.color}"></span>+ ${p.name}`;
    b.onclick = () => openSheet(null, p.id);
    quick.append(b);
  }

  const sp = $("sheet-providers");
  sp.innerHTML = "";
  for (const p of PROVIDERS) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "pchip";
    b.dataset.pid = p.id;
    b.innerHTML = `<span class="pdot" style="background:${p.color}"></span>${p.name}`;
    b.onclick = () => applyProviderPreset(p.id, true);
    sp.append(b);
  }

  const pp = $("persona-presets");
  pp.innerHTML = "";
  for (const item of PERSONA_PRESETS) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "mhint";
    b.textContent = `模板：${item.label}`;
    b.onclick = () => { $("persona").value = item.text; };
    pp.append(b);
  }
}

function setSheetProtocol(proto) {
  sheetProtocol = proto === "anthropic" ? "anthropic" : "openai";
  for (const b of $("sheet-protocol").querySelectorAll("button")) {
    b.classList.toggle("on", b.dataset.val === sheetProtocol);
  }
}

$("sheet-protocol").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (b) setSheetProtocol(b.dataset.val);
});

function applyProviderPreset(pid, overwriteFields) {
  sheetProvider = pid;
  const p = providerOf(pid);
  for (const b of $("sheet-providers").querySelectorAll(".pchip")) {
    const on = b.dataset.pid === pid;
    b.style.borderColor = on ? p.color : "";
    b.style.background = on ? "rgba(198, 125, 75, 0.14)" : "";
  }
  if (overwriteFields) {
    setSheetProtocol(p.protocol);
    if (!editingId || !$("f-name").value.trim() || PROVIDERS.some((x) => x.name === $("f-name").value.trim())) {
      $("f-name").value = p.name === "自定义" ? "" : p.name;
    }
    $("f-url").value = p.baseUrl;
    $("f-model").value = p.model;
    $("f-vision").checked = p.vision;
  }
  const hints = $("sheet-model-hints");
  hints.innerHTML = "";
  for (const m of p.models) {
    const h = document.createElement("button");
    h.type = "button";
    h.className = "mhint";
    h.textContent = m;
    h.onclick = () => { $("f-model").value = m; };
    hints.append(h);
  }
  $("f-key").placeholder = pid === "ollama" ? "本机 Ollama 可留空" : (pid === "claude" ? "sk-ant-..." : "sk-...");
}

function resetFetchedModels() {
  fetchedModels = [];
  const box = $("fetched-models-box");
  if (box) box.classList.remove("open");
  const msg = $("fetch-models-msg");
  if (msg) { msg.className = "conn-test-msg"; msg.textContent = ""; }
  const search = $("f-model-search");
  if (search) search.value = "";
  const list = $("fetched-models-list");
  if (list) list.innerHTML = "";
}

function renderFetchedModels() {
  const listEl = $("fetched-models-list");
  if (!listEl) return;
  const q = ($("f-model-search")?.value || "").trim().toLowerCase();
  const filtered = q ? fetchedModels.filter((id) => id.toLowerCase().includes(q)) : fetchedModels;
  const current = $("f-model").value.trim();
  $("fetched-models-count").textContent = q
    ? `匹配 ${filtered.length} / ${fetchedModels.length} 个模型`
    : `共 ${fetchedModels.length} 个可用模型（点一下选用）`;
  listEl.innerHTML = "";
  if (!filtered.length) {
    listEl.innerHTML = `<span style="font-size:12px;color:var(--muted);">没有匹配「${q}」的模型</span>`;
    return;
  }
  for (const id of filtered) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = `mhint${id === current ? " on" : ""}`;
    b.textContent = id;
    b.onclick = () => {
      $("f-model").value = id;
      const l = id.toLowerCase();
      if (l.includes("gemini") || l.includes("gpt-4o") || l.includes("gpt-4.1") || l.includes("gpt-5") || l.includes("claude") || l.includes("vl") || l.includes("vision")) {
        $("f-vision").checked = true;
      }
      renderFetchedModels();
      toast(`已选择模型：${id}`);
    };
    listEl.append(b);
  }
}

function openSheet(conn, presetPid = "openai") {
  const testEl = $("sheet-test-msg");
  testEl.className = "conn-test-msg";
  testEl.textContent = "";
  resetFetchedModels();
  $("f-key").type = "password";
  $("f-key-toggle").textContent = "显示";

  if (conn) {
    editingId = conn.id;
    $("sheet-title").textContent = `编辑连接 · ${conn.name}`;
    $("f-name").value = conn.name || "";
    $("f-url").value = conn.baseUrl || "";
    $("f-key").value = "";
    $("f-key-label").textContent = conn.hasKey
      ? `API Key（已保存 ${conn.apiKey}，留空则保持不变）`
      : "API Key（仅保存在手机本地）";
    $("f-model").value = conn.model || "";
    $("f-vision").checked = Boolean(conn.supportsVision);
    setSheetProtocol(conn.protocol || "openai");
    applyProviderPreset(conn.provider || "custom", false);
  } else {
    editingId = "";
    const p = providerOf(presetPid);
    $("sheet-title").textContent = p.id === "custom" ? "添加自定义连接" : `添加 ${p.name} 连接`;
    $("f-key-label").textContent = "API Key（仅保存在手机本地）";
    $("f-name").value = "";
    $("f-key").value = "";
    applyProviderPreset(presetPid, true);
  }
  $("sheet-backdrop").classList.add("open");
}

function closeSheet() {
  $("sheet-backdrop").classList.remove("open");
}

$("btn-add-conn").onclick = () => openSheet(null, "openai");
$("sheet-close").onclick = closeSheet;
$("sheet-backdrop").addEventListener("click", (e) => {
  if (e.target === $("sheet-backdrop")) closeSheet();
});
$("f-key-toggle").onclick = () => {
  const inp = $("f-key");
  const show = inp.type === "password";
  inp.type = show ? "text" : "password";
  $("f-key-toggle").textContent = show ? "隐藏" : "显示";
};

function collectSheetPayload() {
  return {
    id: editingId,
    provider: sheetProvider,
    protocol: sheetProtocol,
    name: $("f-name").value.trim() || providerOf(sheetProvider).name,
    baseUrl: $("f-url").value.trim(),
    apiKey: $("f-key").value.trim(),
    model: $("f-model").value.trim(),
    supportsVision: $("f-vision").checked,
  };
}

$("sheet-save").onclick = () => {
  const data = collectSheetPayload();
  if (!data.baseUrl || !data.model) {
    toast("请填好接口地址和模型名");
    return;
  }
  if (!editingId && !data.apiKey && data.provider !== "ollama") {
    toast("请填入 API Key");
    return;
  }
  app?.saveConnection?.(JSON.stringify(data));
  closeSheet();
  toast("连接已保存");
};

$("sheet-test").onclick = () => {
  const data = collectSheetPayload();
  const msg = $("sheet-test-msg");
  msg.className = "conn-test-msg show";
  msg.textContent = "正在请求模型测试连接…";
  app?.testDraftConnection?.(JSON.stringify(data));
};

$("btn-fetch-models").onclick = () => {
  const data = collectSheetPayload();
  const msg = $("fetch-models-msg");
  if (!data.baseUrl) {
    toast("请先填写接口地址");
    return;
  }
  if (!editingId && !data.apiKey && data.provider !== "ollama") {
    toast("请先填写 API Key");
    return;
  }
  msg.className = "conn-test-msg show";
  msg.textContent = "正在从接口拉取可用模型列表…";
  $("btn-fetch-models").disabled = true;
  app?.fetchDraftModels?.(JSON.stringify(data));
};

$("btn-close-models").onclick = () => {
  $("fetched-models-box")?.classList.remove("open");
};

$("f-model-search").addEventListener("input", renderFetchedModels);
$("f-model").addEventListener("input", () => {
  if (fetchedModels.length) renderFetchedModels();
});

// ---- Render All State ----

function renderConnections() {
  const list = state.connections || [];
  const chatId = state.activeChatConnId || "";
  const visId = state.activeVisionConnId || "";

  const chatConn = list.find((c) => c.id === chatId) || list[0] || null;
  const visConn = list.find((c) => c.id === visId) || null;

  $("slot-chat-name").textContent = chatConn ? chatConn.name : "尚未添加";
  $("slot-chat-model").textContent = chatConn ? chatConn.model : "点下方按钮添加一个连接";
  $("slot-vision-name").textContent = visConn ? visConn.name : (chatConn ? `自动（${chatConn.name}）` : "自动跟随聊天");
  $("slot-vision-model").textContent = visConn ? visConn.model : (chatConn ? (chatConn.supportsVision ? chatConn.model : "当前模型未开识图") : "点👁️眼睛时使用");
  $("today-calls").textContent = `今日 ${state.callsToday || 0} / ${state.dailyCallCap || 80}`;
  $("daily-cap").value = state.dailyCallCap || 80;

  const box = $("conn-list");
  box.innerHTML = "";
  if (!list.length) {
    box.innerHTML = `<div class="conn-empty">还没有保存任何模型连接。<br>点上面的 <b>+ OpenAI / + DeepSeek / + Claude</b> 按钮，几秒钟就能配好。</div>`;
    return;
  }

  for (const c of list) {
    const p = providerOf(c.provider);
    const isChat = chatConn && c.id === chatConn.id;
    const isVis = visId && c.id === visId;

    const card = document.createElement("div");
    card.className = `conn-card${isChat || isVis ? " active-card" : ""}`;
    card.innerHTML = `
      <div class="conn-head">
        <div class="conn-name-wrap">
          <div class="conn-badge" style="background:${p.color}">${p.short}</div>
          <div style="min-width:0;">
            <div class="conn-name"></div>
            <div class="conn-meta"></div>
          </div>
        </div>
      </div>
      <div class="pill-row"></div>
      <div class="conn-test-msg" id="ctest-${c.id}"></div>
      <div class="conn-actions"></div>
    `;
    card.querySelector(".conn-name").textContent = c.name;
    card.querySelector(".conn-meta").textContent = `${c.model} · ${c.apiKey || "无 Key"} · ${c.baseUrl}`;

    const pills = card.querySelector(".pill-row");
    const addPill = (txt, cls = "") => {
      const s = document.createElement("span");
      s.className = `pill ${cls}`;
      s.textContent = txt;
      pills.append(s);
    };
    addPill(c.protocol === "anthropic" ? "Claude 原生" : "OpenAI 兼容");
    if (c.supportsVision) addPill("👁️ 支持看屏");
    if (isChat) addPill("正在用于聊天", "chat-on");
    if (isVis) addPill("正在用于看屏", "vis-on");

    const actions = card.querySelector(".conn-actions");
    const mkBtn = (txt, cls, fn) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = `btn-sm ${cls}`;
      b.textContent = txt;
      b.onclick = fn;
      actions.append(b);
    };

    if (!isChat) mkBtn("设为聊天", "pri", () => { app?.setActiveChat?.(c.id); toast(`聊天已切换到 ${c.name}`); });
    if (c.supportsVision) {
      if (isVis) mkBtn("取消专属看屏", "", () => { app?.setActiveVision?.(""); toast("看屏已恢复自动跟随"); });
      else mkBtn("设为看屏", "", () => { app?.setActiveVision?.(c.id); toast(`👁️ 看屏已设为 ${c.name}`); });
    }
    mkBtn("测试", "", () => {
      const t = $(`ctest-${c.id}`);
      if (t) { t.className = "conn-test-msg show"; t.textContent = "测试中…"; }
      app?.testSavedConnection?.(c.id);
    });
    mkBtn("编辑", "", () => openSheet(c));
    mkBtn("删除", "danger", () => {
      app?.deleteConnection?.(c.id);
      toast(`已删除 ${c.name}`);
    });
    box.append(card);
  }
}

function renderPetAndCardAndPerms() {
  // Service status
  const pill = $("svc-pill");
  pill.textContent = state.serviceRunning ? "运行中" : "未启动";
  pill.className = `pill ${state.serviceRunning ? "ok" : "warn"}`;

  // Mode
  for (const el of $("mode-list").querySelectorAll(".mode-item")) {
    el.classList.toggle("on", el.dataset.mode === state.appearanceMode);
  }
  const actMode = state.activityMode || "classic";
  if ($("activity-mode-seg")) {
    for (const b of $("activity-mode-seg").querySelectorAll("button")) {
      b.classList.toggle("on", b.dataset.val === actMode);
    }
  }
  const actPill = $("activity-mode-pill");
  const actDesc = $("activity-mode-desc");
  if (actPill) {
    actPill.textContent = actMode === "top_bar" ? "顶部常驻跑" : actMode === "free_roam" ? "全屏自由逛" : "经典贴底";
  }
  if (actDesc) {
    actDesc.textContent = actMode === "top_bar"
      ? "一直待在状态栏 / 灵动岛下沿来回散步、小跑、坐着或挂岛，绝不挡下方刷屏（点她快捷按钮可一键切回）。"
      : actMode === "free_roam"
      ? "不用手动画落脚线，也能在整屏四边、角落与顶部间自由漫步和跳跃（停留点自动避开中间文字区）。"
      : "在屏幕底边与你手画的隐形落脚线/滑梯间溜达（点她快捷按钮也可一键切去顶部或全屏逛）。";
  }
  const es = state.entryStyle || "depth_run";
  if ($("entry-style-seg")) {
    for (const b of $("entry-style-seg").querySelectorAll("button")) {
      b.classList.toggle("on", b.dataset.val === es);
    }
  }
  const ep = $("entry-style-pill");
  if (ep) {
    ep.textContent = es === "depth_run" ? "纵深奔跑" : es === "mix" ? "随机混搭" : "边缘探头";
  }
  // Interval
  for (const b of $("interval-seg").querySelectorAll("button")) {
    b.classList.toggle("on", Number(b.dataset.val) === Number(state.peekMinutes));
  }
  // Edges
  $("edge-top").classList.toggle("on", Boolean(state.edgeTop));
  $("edge-bottom").classList.toggle("on", Boolean(state.edgeBottom));
  $("edge-left").classList.toggle("on", Boolean(state.edgeLeft));
  $("edge-right").classList.toggle("on", Boolean(state.edgeRight));
  // Switches & size
  $("sw-eye").checked = Boolean(state.eyeEnabled);
  $("sw-aware").checked = Boolean(state.appAwareEnabled);
  $("sw-ai-react").checked = state.aiReactEnabled !== false;
  $("sw-edge-knock").checked = state.edgeKnockEnabled !== false;
  $("sw-shake-summon").checked = Boolean(state.shakeSummonEnabled);
  $("sw-idle-wander").checked = state.idleWanderEnabled !== false;
  const tdOn = state.typingDodgeEnabled !== false;
  $("sw-typing-dodge").checked = tdOn;
  const tdBox = $("typing-dodge-mode-box");
  if (tdBox) tdBox.style.display = tdOn ? "block" : "none";
  const tdMode = state.typingDodgeMode || "top_corner";
  if ($("typing-dodge-seg")) {
    for (const b of $("typing-dodge-seg").querySelectorAll("button")) {
      b.classList.toggle("on", b.dataset.val === tdMode);
    }
  }
  const tdDesc = $("typing-dodge-desc");
  if (tdDesc) {
    tdDesc.textContent = tdMode === "keyboard_desk"
      ? "把软键盘顶边当小桌面，坐到输入框上方边角陪你打字（避开输入栏和发送键，横屏自动退边）。"
      : tdMode === "side_lean"
      ? "轻轻贴着屏幕左/右边缘靠墙看你打字，不挡顶部标题栏也不挡聊天记录。"
      : "弹出键盘时跳到屏幕上方角落坐着，收起键盘后自动回来。";
  }
  $("sw-game-invite").checked = state.gameInviteEnabled !== false;
  if ($("sw-screen-motion")) $("sw-screen-motion").checked = state.screenMotionReactEnabled !== false;
  if ($("sw-dynamic-island")) $("sw-dynamic-island").checked = state.dynamicIslandEnabled !== false;
  if ($("sw-island-music")) $("sw-island-music").checked = state.islandMusicHangEnabled !== false;
  if ($("sw-island-stay-hang")) $("sw-island-stay-hang").checked = Boolean(state.islandStayHangEnabled);
  if ($("sw-island-peek")) $("sw-island-peek").checked = state.islandPeekEnabled !== false;
  const ip = $("island-status-pill");
  if (ip) {
    ip.textContent = state.islandSummary || (state.dynamicIslandEnabled !== false ? "已启用" : "未开启");
    ip.className = `pill ${state.dynamicIslandEnabled !== false ? "ok" : "warn"}`;
  }
  const iw = Number(state.islandWidthDp || 126);
  if ($("island-width-seg")) {
    for (const b of $("island-width-seg").querySelectorAll("button")) {
      b.classList.toggle("on", Number(b.dataset.val) === iw);
    }
  }
  const io = Number(state.islandOffsetYDp ?? 4);
  if ($("island-offset-seg")) {
    for (const b of $("island-offset-seg").querySelectorAll("button")) {
      b.classList.toggle("on", Number(b.dataset.val) === io);
    }
  }
  $("sw-auto-screen-interact").checked = Boolean(state.autoScreenInteractEnabled);
  $("sw-drag-ledge-guides").checked = state.dragLedgeGuidesEnabled !== false;
  $("sw-haptics").checked = state.hapticsEnabled !== false;
  const sfxOn = state.sfxEnabled !== false;
  if ($("sw-sfx")) $("sw-sfx").checked = sfxOn;
  if ($("sw-sfx-silent")) $("sw-sfx-silent").checked = state.sfxRespectSilent !== false;
  if ($("sfx-detail-box")) $("sfx-detail-box").style.display = sfxOn ? "block" : "none";
  if ($("sfx-vol-seg")) {
    const curV = Number(state.sfxVolume ?? 0.60);
    let bestBtn = null, bestDiff = 99;
    for (const b of $("sfx-vol-seg").querySelectorAll("button")) {
      const d = Math.abs(Number(b.dataset.val) - curV);
      if (d < bestDiff) { bestDiff = d; bestBtn = b; }
    }
    for (const b of $("sfx-vol-seg").querySelectorAll("button")) {
      b.classList.toggle("on", b === bestBtn);
    }
  }
  $("sw-phone-state").checked = state.phoneStateAwareEnabled !== false;
  const nkOn = state.notifyKnockEnabled !== false;
  if ($("sw-notify-knock")) $("sw-notify-knock").checked = nkOn;
  if ($("sw-notify-chat")) $("sw-notify-chat").checked = state.notifyKnockChat !== false;
  if ($("sw-notify-sms")) $("sw-notify-sms").checked = state.notifyKnockSms !== false;
  if ($("sw-notify-work")) $("sw-notify-work").checked = state.notifyKnockWork !== false;
  if ($("sw-notify-sender")) $("sw-notify-sender").checked = state.notifyKnockShowSender !== false;
  if ($("sw-notify-other")) $("sw-notify-other").checked = Boolean(state.notifyKnockOther);
  const np = $("notify-status-pill");
  if (np) {
    const nState = state.permNotifyState || (state.permNotify ? "active" : "off");
    if (!nkOn) {
      np.textContent = "已关闭";
      np.className = "pill";
    } else if (nState === "active") {
      np.textContent = "敲屏监听中";
      np.className = "pill ok";
    } else if (nState === "stalled") {
      np.textContent = "后台被断开";
      np.className = "pill warn";
    } else {
      np.textContent = "待开通知使用权";
      np.className = "pill warn";
    }
  }
  const nBtn = $("btn-open-notify-perm");
  if (nBtn) nBtn.style.display = state.permNotify ? "none" : "inline-flex";
  $("sw-auto-tidy").checked = state.autoTidyEnabled !== false;
  const watchOn = state.activeWatchEnabled !== false;
  if ($("sw-active-watch")) $("sw-active-watch").checked = watchOn;
  if ($("sw-watch-skip-chat")) $("sw-watch-skip-chat").checked = Boolean(state.activeWatchSkipChatApps);
  if ($("sw-music-groove")) $("sw-music-groove").checked = state.musicGrooveEnabled !== false;
  const wp = $("watch-status-pill");
  if (wp) {
    wp.textContent = watchOn ? (state.permEye ? "陪刷开启" : "待开眼睛权限") : "已暂停";
    wp.className = `pill ${watchOn && state.permEye ? "ok" : "warn"}`;
  }
  const wSec = Number(state.activeWatchSeconds || 45);
  for (const b of $("watch-sec-seg").querySelectorAll("button")) {
    b.classList.toggle("on", Number(b.dataset.val) === wSec);
  }
  const wChat = state.activeWatchChattiness || "normal";
  for (const b of $("watch-chat-seg").querySelectorAll("button")) {
    b.classList.toggle("on", b.dataset.val === wChat);
  }
  renderLedgePad();

  const pokeMode = state.pokeAiMode || "after_n";
  for (const b of $("poke-mode-seg").querySelectorAll("button")) {
    b.classList.toggle("on", b.dataset.val === pokeMode);
  }
  $("poke-thresh-wrap").style.display = pokeMode === "after_n" ? "block" : "none";
  const thresh = Number(state.pokeAiThreshold || 3);
  for (const b of $("poke-thresh-seg").querySelectorAll("button")) {
    b.classList.toggle("on", Number(b.dataset.val) === thresh);
  }

  for (const b of $("size-seg").querySelectorAll("button")) {
    b.classList.toggle("on", b.dataset.val === state.size);
  }

  // 3D Character Model Picker
  const curModel = state.characterModel || "her_v2";
  const modelGrid = $("model-grid");
  if (modelGrid) {
    for (const card of modelGrid.querySelectorAll(".model-card")) {
      card.classList.toggle("on", card.dataset.model === curModel);
    }
  }
  const curStyle = normStyle(state.renderStyle);
  const mp = $("model-active-pill");
  if (mp) {
    const meta = MODEL_META[curModel] || MODEL_META.her_v2;
    const sm = STYLE_META[curStyle];
    mp.textContent = meta.name + (sm.short ? ` · ${sm.short}` : "");
  }
  const styleSeg = $("render-style-seg");
  if (styleSeg) {
    for (const b of styleSeg.querySelectorAll("button")) {
      b.classList.toggle("on", b.dataset.val === curStyle);
    }
  }
  syncModelPreview(false);
  renderAccessoriesShop();

  // Character card (only overwrite when not focused)
  if (document.activeElement !== $("her-name")) $("her-name").value = state.herName || "";
  if (document.activeElement !== $("owner-name")) $("owner-name").value = state.ownerName || "";
  if (document.activeElement !== $("persona")) $("persona").value = state.persona || "";
  if (document.activeElement !== $("extra-blacklist")) $("extra-blacklist").value = state.extraBlacklist || "";
  const blkCount = installedApps.length
    ? installedApps.filter((a) => a.blocked).length
    : Number(state.blockedAppsCount || 0);
  updateBlockedCountBadges(blkCount);
  const noReadCount = installedApps.length
    ? installedApps.filter((a) => a.noRead).length
    : Number(state.noReadAppsCount || 0);
  const focusWlCount = installedApps.length
    ? installedApps.filter((a) => a.focusAllowed).length
    : Number(state.focusWhitelistCount || 0);
  if ($("noread-count-pill")) $("noread-count-pill").textContent = `已选 ${noReadCount} 个`;
  if ($("focus-wl-count-pill")) $("focus-wl-count-pill").textContent = `已选 ${focusWlCount} 个`;

  // Permissions
  const setPerm = (tagId, btnId, ok) => {
    const tag = $(tagId);
    tag.textContent = ok ? "已开启" : "未开启";
    tag.className = `pill ${ok ? "ok" : "warn"}`;
    $(btnId).style.display = ok ? "none" : "inline-block";
  };
  setPerm("p-overlay-tag", "p-overlay-go", state.permOverlay);
  setPerm("p-usage-tag", "p-usage-go", state.permUsage);
  const eyeState = state.permEyeState || (state.permEye ? "active" : "off");
  const eyeTag = $("p-eye-tag");
  const eyeBtn = $("p-eye-go");
  const eyeDesc = $("p-eye-desc");
  if (eyeState === "active") {
    eyeTag.textContent = "已开启";
    eyeTag.className = "pill ok";
    eyeBtn.style.display = "none";
    if (eyeDesc) eyeDesc.textContent = "已正常连接：看屏、滑动滑冰、桌面翻页躲猫猫均可直接使用";
  } else if (eyeState === "stalled") {
    eyeTag.textContent = "后台被断开";
    eyeTag.className = "pill warn";
    eyeBtn.textContent = "去重连";
    eyeBtn.style.display = "inline-block";
    if (eyeDesc) eyeDesc.textContent = "系统开关已开但被荣耀后台断开了：关掉再重开一次，并点下方固定「应用启动管理」即可不掉";
  } else {
    eyeTag.textContent = "未开启";
    eyeTag.className = "pill warn";
    eyeBtn.textContent = "去开启";
    eyeBtn.style.display = "inline-block";
    if (eyeDesc) eyeDesc.textContent = "可选：用于看屏、滑动滑冰动画、桌面翻页躲猫猫；按下方步骤固定后台后日常无需重开";
  }
  const notifyState = state.permNotifyState || (state.permNotify ? "active" : "off");
  const notifyTag = $("p-notify-tag");
  const notifyBtn = $("p-notify-go");
  const notifyDesc = $("p-notify-desc");
  if (notifyTag && notifyBtn) {
    if (notifyState === "active") {
      notifyTag.textContent = "已开启";
      notifyTag.className = "pill ok";
      notifyBtn.style.display = "none";
      if (notifyDesc) notifyDesc.textContent = "已正常监听：微信/短信/QQ/工作消息进来时会敲玻璃喊你";
    } else if (notifyState === "stalled") {
      notifyTag.textContent = "后台被断开";
      notifyTag.className = "pill warn";
      notifyBtn.textContent = "去重连";
      notifyBtn.style.display = "inline-block";
      if (notifyDesc) notifyDesc.textContent = "系统已授权但被后台断开：关掉再重开一次，并固定下方「应用启动管理」";
    } else {
      notifyTag.textContent = "未开启";
      notifyTag.className = "pill warn";
      notifyBtn.textContent = "去开启";
      notifyBtn.style.display = "inline-block";
      if (notifyDesc) notifyDesc.textContent = "可选：感知微信/短信/QQ来消息时敲屏幕喊你，不读私密正文、自动跳过银行支付通知";
    }
  }
  setPerm("p-note-tag", "p-note-go", state.permNotes);
  setPerm("p-bat-tag", "p-bat-go", state.permBattery);
}

function renderAll() {
  if (!state) return;
  renderConnections();
  renderPetAndCardAndPerms();
}

// ---- Wire Controls ----

$("save-cap").onclick = () => {
  const n = Math.max(5, Math.min(9999, parseInt($("daily-cap").value, 10) || 300));
  app?.setDailyCap?.(n);
  toast(`每日上限已设为 ${n} 次`);
};
$("cap-presets")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-cap]");
  if (!b) return;
  const n = Number(b.dataset.cap);
  $("daily-cap").value = n;
  app?.setDailyCap?.(n);
  toast(`每日上限已设为 ${n} 次`);
});

$("btn-peek-now").onclick = () => app?.peekNow?.();
$("btn-decide-now").onclick = () => app?.autonomousNow?.();
$("btn-stop-svc").onclick = () => app?.stopService?.();
$("btn-screen-interact").onclick = () => app?.screenInteractNow?.();
$("btn-proactive-chat").onclick = () => app?.proactiveChatNow?.();

$("mode-list").addEventListener("click", (e) => {
  const item = e.target.closest(".mode-item");
  if (!item) return;
  app?.setAppearanceMode?.(item.dataset.mode);
  toast("已切换出场方式");
});

$("activity-mode-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  const val = b.dataset.val;
  app?.setActivityMode?.(val);
  toast(
    val === "top_bar" ? "已切到顶部常驻跑道：她会在屏幕上沿陪你跑动 🏃"
    : val === "free_roam" ? "已切到整屏自由漫游：她会在全屏四边自由逛 🦋"
    : "已切回经典贴底 / 落脚线模式 🏠"
  );
});

$("interval-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setPeekMinutes?.(Number(b.dataset.val));
  toast(`已设为每 ${b.dataset.val} 分钟告知并自主决定`);
});

for (const edge of ["top", "bottom", "left", "right"]) {
  $(`edge-${edge}`).onclick = () => {
    const key = "edge" + edge[0].toUpperCase() + edge.slice(1);
    const next = !state[key];
    app?.setEdge?.(edge, next);
  };
}

$("sw-eye").onchange = (e) => {
  app?.setEyeEnabled?.(e.target.checked);
  toast(e.target.checked ? "已开启点击冒出 👁️ 眼睛" : "已关闭 👁️ 眼睛按钮");
};
$("sw-aware").onchange = (e) => {
  app?.setAppAware?.(e.target.checked);
  toast(e.target.checked ? "已开启感知当前软件与时长" : "已关闭感知当前软件");
};
$("sw-ai-react").onchange = (e) => {
  app?.setAiReact?.(e.target.checked);
  toast(e.target.checked ? "已开启模型实时回应物理互动" : "已改为极简本地回应（更省额度）");
};
$("sw-edge-knock").onchange = (e) => {
  app?.setEdgeKnock?.(e.target.checked);
  toast(e.target.checked ? "隐藏后可双击侧边微弱细线喊她出来" : "已关闭侧边敲门条");
};
$("sw-shake-summon").onchange = (e) => {
  app?.setShakeSummon?.(e.target.checked);
  toast(e.target.checked ? "隐藏且亮屏时轻摇手机可召唤她" : "已关闭摇一摇召唤");
};
$("sw-idle-wander").onchange = (e) => {
  app?.setIdleWander?.(e.target.checked);
  toast(e.target.checked ? "亮屏静置时她会自己溜达" : "已关闭静置自动溜达");
};
$("sw-typing-dodge").onchange = (e) => {
  app?.setTypingDodge?.(e.target.checked);
  toast(e.target.checked ? "你打字时她会自动让开位置" : "打字时她会留在原地");
};
$("typing-dodge-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  const val = b.dataset.val;
  app?.setTypingDodgeMode?.(val);
  toast(
    val === "keyboard_desk" ? "打字时她会坐到键盘上方边角陪你 ⌨️"
    : val === "side_lean" ? "打字时她会贴着屏幕侧边靠墙看你 📐"
    : "打字时她会跳到顶部角落坐着 ⬆️"
  );
});
$("sw-game-invite").onchange = (e) => {
  app?.setGameInvite?.(e.target.checked);
  toast(e.target.checked ? "她偶尔会在角落邀你玩小游戏 🎮" : "已关闭主动邀约玩小游戏");
};
if ($("sw-screen-motion")) {
  $("sw-screen-motion").onchange = (e) => {
    app?.setScreenMotionReact?.(e.target.checked);
    toast(e.target.checked ? "已开启滑动屏幕与翻转手机协动 ✨" : "已关闭滑动与翻转协动");
  };
}
if ($("sw-dynamic-island")) {
  $("sw-dynamic-island").onchange = (e) => {
    app?.setDynamicIsland?.(e.target.checked);
    toast(e.target.checked ? "已开启灵动岛游乐场 🐒" : "已关闭灵动岛互动");
  };
}
if ($("sw-island-music")) {
  $("sw-island-music").onchange = (e) => {
    app?.setIslandMusicHang?.(e.target.checked);
    toast(e.target.checked ? "听歌时她会自动跳上灵动岛打拍子 🎵" : "已关闭听歌自动挂岛");
  };
}
if ($("sw-island-stay-hang")) {
  $("sw-island-stay-hang").onchange = (e) => {
    app?.setIslandStayHang?.(e.target.checked);
    toast(e.target.checked ? "挂上灵动岛后会一直稳稳挂着，不自动掉下来 🐒" : "挂岛一段时间后会自己跳下来活动");
  };
}
if ($("sw-island-peek")) {
  $("sw-island-peek").onchange = (e) => {
    app?.setIslandPeek?.(e.target.checked);
    toast(e.target.checked ? "允许她从灵动岛探头和躲猫猫藏身 🕳️" : "已关闭灵动岛探头");
  };
}
$("island-width-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setIslandWidthDp?.(Number(b.dataset.val));
  toast(`灵动岛宽度已设为 ${b.dataset.val}dp`);
});
$("island-offset-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setIslandOffsetYDp?.(Number(b.dataset.val));
  toast(`灵动岛底沿微调已设为 ${Number(b.dataset.val) >= 0 ? "+" : ""}${b.dataset.val}dp`);
});
if ($("btn-island-hang-now")) $("btn-island-hang-now").onclick = () => app?.islandHangNow?.();
if ($("btn-island-peek-now")) $("btn-island-peek-now").onclick = () => app?.islandPeekNow?.();
$("sw-auto-screen-interact").onchange = (e) => {
  app?.setAutoScreenInteract?.(e.target.checked);
  toast(e.target.checked ? "已开启亮屏静置看屏互动（隐私应用自动屏蔽）" : "已关闭自动看屏互动");
};
$("sw-drag-ledge-guides").onchange = (e) => {
  app?.setDragLedgeGuides?.(e.target.checked);
  toast(e.target.checked ? "拖拽她时会微弱显示隐形线轮廓" : "拖拽时也不显示虚线轮廓");
};
$("sw-haptics").onchange = (e) => {
  app?.setHaptics?.(e.target.checked);
  toast(e.target.checked ? "已开启细腻微震动反馈" : "已关闭微震动反馈");
};
$("sw-phone-state").onchange = (e) => {
  app?.setPhoneStateAware?.(e.target.checked);
  toast(e.target.checked ? "已开启电量/充电/听歌/深夜状态感知" : "已关闭手机状态感知");
};
$("sw-auto-tidy").onchange = (e) => {
  app?.setAutoTidy?.(e.target.checked);
  toast(e.target.checked ? "已开启自动整理记忆与到期跟进" : "已关闭自动整理（仍可手动整理）");
};
$("sw-active-watch").onchange = (e) => {
  app?.setActiveWatch?.(e.target.checked);
  toast(e.target.checked ? "已开启主动陪刷模式" : "已暂停主动陪刷模式");
};
if ($("sw-watch-skip-chat")) {
  $("sw-watch-skip-chat").onchange = (e) => {
    app?.setActiveWatchSkipChat?.(e.target.checked);
    toast(e.target.checked ? "陪刷将自动避开微信/QQ等聊天软件" : "已允许在聊天软件陪刷（银行/支付仍强制屏蔽）");
  };
}
$("watch-sec-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  const sec = Number(b.dataset.val);
  app?.setActiveWatchSeconds?.(sec);
  toast(`已设为每 ${sec >= 60 ? `${sec / 60} 分钟` : `${sec} 秒`}检查画面变化`);
});
$("watch-chat-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setActiveWatchChattiness?.(b.dataset.val);
  toast("已切换陪刷搭话活跃度");
});
$("btn-watch-now").onclick = () => app?.watchNow?.();

// ---- In-App Invisible Ledge & Slide Preview Canvas ----

let ledgeTool = "flat";
let ledgeDraw = null;

$("ledge-tool-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  ledgeTool = b.dataset.val === "slide" ? "slide" : "flat";
  for (const btn of $("ledge-tool-seg").querySelectorAll("button")) {
    btn.classList.toggle("on", btn.dataset.val === ledgeTool);
  }
});

$("btn-edit-ledges-screen").onclick = () => app?.editLedgesOnScreen?.();
$("btn-hop-ledge").onclick = () => app?.hopLedgeNow?.();
$("btn-sample-ledges").onclick = () => {
  app?.addSampleLedges?.();
  toast("已添加 2 条落脚线 + 1 条斜线滑梯");
};
$("btn-clear-ledges").onclick = () => {
  app?.clearAllLedges?.();
  toast("已清空全部隐形落脚线与滑梯");
};

function renderLedgePad() {
  const info = state?.ledges || { total: 0, flats: 0, slides: 0, items: [] };
  const pill = $("ledge-count-pill");
  if (pill) {
    pill.textContent = info.total > 0 ? `${info.flats} 落脚线 · ${info.slides} 滑梯` : "未画线（仅底边）";
  }
  const canvas = $("ledge-canvas");
  if (!canvas) return;
  const ctx = canvas.getContext("2d");
  const w = canvas.width;
  const h = canvas.height;
  ctx.clearRect(0, 0, w, h);

  // Subtle horizontal reference grid
  ctx.strokeStyle = "rgba(96, 68, 42, 0.08)";
  ctx.lineWidth = 1.5;
  for (let i = 1; i <= 7; i++) {
    const y = (h * i) / 8;
    ctx.beginPath();
    ctx.moveTo(14, y);
    ctx.lineTo(w - 14, y);
    ctx.stroke();
  }

  // Ground floor hint line
  ctx.strokeStyle = "rgba(96, 68, 42, 0.18)";
  ctx.setLineDash([8, 8]);
  ctx.beginPath();
  ctx.moveTo(18, h - 18);
  ctx.lineTo(w - 18, h - 18);
  ctx.stroke();
  ctx.setLineDash([]);

  const drawSeg = (x1, y1, x2, y2, isSlide, preview, tag) => {
    const col = isSlide ? "#e08434" : "#c67d4b";
    ctx.save();
    ctx.lineCap = "round";
    ctx.strokeStyle = col;
    ctx.lineWidth = preview ? 7 : 6;
    if (preview) ctx.setLineDash([14, 10]);
    ctx.beginPath();
    ctx.moveTo(x1, y1);
    ctx.lineTo(x2, y2);
    ctx.stroke();
    ctx.setLineDash([]);
    ctx.fillStyle = col;
    for (const [px, py] of [[x1, y1], [x2, y2]]) {
      ctx.beginPath();
      ctx.arc(px, py, 6, 0, Math.PI * 2);
      ctx.fill();
    }
    if (isSlide) {
      const lx = x1 <= x2 ? x1 : x2;
      const ly = x1 <= x2 ? y1 : y2;
      const rx = x1 <= x2 ? x2 : x1;
      const ry = x1 <= x2 ? y2 : y1;
      const dir = ry >= ly ? 1 : -1;
      const ang = Math.atan2(ry - ly, Math.max(1, rx - lx));
      const vx = Math.cos(ang) * dir;
      const vy = Math.sin(ang) * dir;
      const nx = -vy;
      const ny = vx;
      ctx.strokeStyle = "#fffdf8";
      ctx.lineWidth = 3;
      for (const t of [0.32, 0.54, 0.76]) {
        const cx = lx + (rx - lx) * t;
        const cy = ly + (ry - ly) * t - 12;
        const tx = cx + vx * 8;
        const ty = cy + vy * 8;
        ctx.beginPath();
        ctx.moveTo(tx - vx * 8 + nx * 5, ty - vy * 8 + ny * 5);
        ctx.lineTo(tx, ty);
        ctx.lineTo(tx - vx * 8 - nx * 5, ty - vy * 8 - ny * 5);
        ctx.stroke();
      }
    }
    if (tag) {
      ctx.font = "600 18px system-ui, sans-serif";
      ctx.textAlign = "center";
      ctx.fillStyle = "rgba(53, 43, 34, 0.65)";
      ctx.fillText(tag, (x1 + x2) / 2, (y1 + y2) / 2 - 14);
    }
    ctx.restore();
  };

  for (const item of info.items || []) {
    const isSlide = item.kind === "slide";
    const tag = item.appLabel ? `${isSlide ? "滑梯" : "落脚"}·${item.appLabel}` : "";
    drawSeg(item.x1 * w, item.y1 * h, item.x2 * w, item.y2 * h, isSlide, false, tag);
  }
  if (ledgeDraw) {
    const p = normalizePreview(ledgeDraw.x1, ledgeDraw.y1, ledgeDraw.x2, ledgeDraw.y2, ledgeTool);
    drawSeg(p.x1 * w, p.y1 * h, p.x2 * w, p.y2 * h, ledgeTool === "slide", true, "");
  }
}

function normalizePreview(x1, y1, x2, y2, kind) {
  const cx1 = Math.max(0.04, Math.min(0.96, x1));
  const cx2 = Math.max(0.04, Math.min(0.96, x2));
  const cy1 = Math.max(0.10, Math.min(0.92, y1));
  const cy2 = Math.max(0.10, Math.min(0.92, y2));
  if (kind !== "slide") {
    const my = (cy1 + cy2) / 2;
    return { x1: cx1, y1: my, x2: cx2, y2: my };
  }
  const dx = Math.abs(cx2 - cx1);
  const dy = cy2 - cy1;
  const minDy = Math.max(0.04, dx * 0.16);
  const maxDy = Math.max(0.08, dx * 0.72);
  const clampedDy = Math.max(minDy, Math.min(maxDy, Math.abs(dy))) * (dy >= 0 ? 1 : -1);
  return { x1: cx1, y1: cy1, x2: cx2, y2: Math.max(0.10, Math.min(0.92, cy1 + clampedDy)) };
}

function pointToSegDist(px, py, x1, y1, x2, y2) {
  const dx = x2 - x1;
  const dy = y2 - y1;
  const len2 = dx * dx + dy * dy;
  if (len2 < 1e-6) return Math.hypot(px - x1, py - y1);
  const t = Math.max(0, Math.min(1, ((px - x1) * dx + (py - y1) * dy) / len2));
  return Math.hypot(px - (x1 + t * dx), py - (y1 + t * dy));
}

(() => {
  const canvas = $("ledge-canvas");
  if (!canvas) return;
  const toNorm = (ev) => {
    const r = canvas.getBoundingClientRect();
    const p = ev.touches ? ev.touches[0] : ev;
    return {
      x: Math.max(0.02, Math.min(0.98, (p.clientX - r.left) / Math.max(1, r.width))),
      y: Math.max(0.08, Math.min(0.94, (p.clientY - r.top) / Math.max(1, r.height))),
    };
  };
  canvas.addEventListener("pointerdown", (e) => {
    canvas.setPointerCapture(e.pointerId);
    const pt = toNorm(e);
    ledgeDraw = { x1: pt.x, y1: pt.y, x2: pt.x, y2: pt.y };
    renderLedgePad();
  });
  canvas.addEventListener("pointermove", (e) => {
    if (!ledgeDraw) return;
    const pt = toNorm(e);
    ledgeDraw.x2 = pt.x;
    ledgeDraw.y2 = pt.y;
    renderLedgePad();
  });
  canvas.addEventListener("pointerup", () => {
    if (!ledgeDraw) return;
    const d = ledgeDraw;
    ledgeDraw = null;
    const span = Math.hypot(d.x2 - d.x1, d.y2 - d.y1);
    if (span < 0.08) {
      // Tap to delete nearest line
      const items = state?.ledges?.items || [];
      let best = null;
      let bestDist = 0.065;
      for (const it of items) {
        const dist = pointToSegDist(d.x1, d.y1, it.x1, it.y1, it.x2, it.y2);
        if (dist < bestDist) {
          bestDist = dist;
          best = it;
        }
      }
      if (best) {
        app?.removeLedge?.(best.id);
        toast("已删掉这条隐形线");
      }
      renderLedgePad();
      return;
    }
    const p = normalizePreview(d.x1, d.y1, d.x2, d.y2, ledgeTool);
    if (Math.abs(p.x2 - p.x1) >= 0.08) {
      app?.addLedgeFromUi?.(p.x1, p.y1, p.x2, p.y2, ledgeTool);
      toast(ledgeTool === "slide" ? "已添加一条隐形滑梯" : "已添加一条隐形落脚线");
    }
    renderLedgePad();
  });
})();

$("poke-mode-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setPokeAiMode?.(b.dataset.val);
  const label = b.dataset.val === "local_only" ? "仅本地快回（0额度）"
    : b.dataset.val === "always_ai" ? "每次戳都由模型回"
    : "连戳后由模型亲自回";
  toast(`戳/摸回应已切换：${label}`);
});

$("poke-thresh-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  const n = Number(b.dataset.val);
  app?.setPokeAiThreshold?.(n);
  toast(`已设为连戳 ${n} 次后由她自己回答`);
});

$("size-seg").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setSize?.(b.dataset.val);
  toast("已调整桌宠大小");
});

$("model-grid")?.addEventListener("click", (e) => {
  const card = e.target.closest(".model-card[data-model]");
  if (!card) return;
  const id = card.dataset.model;
  if (state) state.characterModel = id;
  for (const c of $("model-grid").querySelectorAll(".model-card")) {
    c.classList.toggle("on", c.dataset.model === id);
  }
  const meta = MODEL_META[id] || MODEL_META.her_v2;
  const sm = STYLE_META[normStyle(state?.renderStyle)];
  const mp = $("model-active-pill");
  if (mp) mp.textContent = meta.name + (sm.short ? ` · ${sm.short}` : "");
  app?.setCharacterModel?.(id);
  syncModelPreview(true);
  toast(`已切换为 ${meta.name} ${meta.emoji}`);
});

$("render-style-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  const s = normStyle(b.dataset.val);
  if (state) state.renderStyle = s;
  for (const btn of $("render-style-seg").querySelectorAll("button")) {
    btn.classList.toggle("on", btn.dataset.val === s);
  }
  const meta = MODEL_META[state?.characterModel || "her_v2"] || MODEL_META.her_v2;
  const sm = STYLE_META[s];
  const mp = $("model-active-pill");
  if (mp) mp.textContent = meta.name + (sm.short ? ` · ${sm.short}` : "");
  app?.setRenderStyle?.(s);
  syncModelPreview(false);
  renderAccessoriesShop();
  toast(`已切换为${sm.name}画风 ${sm.emoji}`);
});

$("btn-apply-gemini-persona")?.addEventListener("click", () => {
  const curModel = state?.characterModel || "her_v2";
  const meta = MODEL_META[curModel] || MODEL_META.her_v2;
  const preset = PERSONA_PRESETS.find((p) => p.label.includes(meta.presetKey)) || PERSONA_PRESETS[0];
  if (!preset) return;
  $("her-name").value = meta.defaultName;
  $("persona").value = preset.text;
  app?.saveCard?.($("her-name").value, $("owner-name").value, $("persona").value);
  toast(`已套用「${meta.name}」人设并保存 ${meta.emoji}`);
});

$("btn-save-card").onclick = () => {
  app?.saveCard?.($("her-name").value, $("owner-name").value, $("persona").value);
  toast("角色卡已保存");
};

$("btn-save-blacklist").onclick = () => {
  app?.saveBlacklist?.($("extra-blacklist").value);
  toast("手动屏蔽包名已保存");
};

// ---- Visual App Checklists (Privacy Hide / Active Watch No-Read / Focus Lock Whitelist) ----

function updateBlockedCountBadges(count) {
  const txt = `已勾选 ${count} 个`;
  const p1 = $("blocked-count-pill");
  const p2 = $("quick-blocked-pill");
  if (p1) p1.textContent = txt;
  if (p2) p2.textContent = txt;
}

function loadInstalledApps(force = false) {
  if (appsLoadedOnce && !force) return;
  for (const id of ["app-list", "noread-app-list", "focus-wl-list"]) {
    const el = $(id);
    if (el) el.innerHTML = `<div class="app-empty">正在读取手机上的软件列表…</div>`;
  }
  if (app?.requestInstalledApps) {
    appsLoadedOnce = true;
    app.requestInstalledApps();
  } else {
    appsLoadedOnce = true;
    // Desktop preview fallback mock
    window.nooklingSettings.onAppsLoaded(JSON.stringify([
      { pkg: "com.tencent.mm", name: "微信", icon: "", builtIn: false, blocked: false, noRead: true, focusAllowed: false, isChat: true },
      { pkg: "com.tencent.mobileqq", name: "QQ", icon: "", builtIn: false, blocked: false, noRead: true, focusAllowed: false, isChat: true },
      { pkg: "com.hihonor.photos", name: "图库相册", icon: "", builtIn: false, blocked: true, noRead: false, focusAllowed: false, isChat: false },
      { pkg: "com.hihonor.notepad", name: "笔记备忘录", icon: "", builtIn: false, blocked: false, noRead: false, focusAllowed: true, isChat: false },
      { pkg: "com.eg.android.AlipayGphone", name: "支付宝", icon: "", builtIn: true, blocked: false, noRead: false, focusAllowed: false, isChat: false },
      { pkg: "tv.danmaku.bili", name: "哔哩哔哩", icon: "", builtIn: false, blocked: false, noRead: false, focusAllowed: false, isChat: false },
    ]));
  }
}

function renderAllAppChecklists() {
  renderAppBlocklist();
  renderNoReadAppList();
  renderFocusWhitelist();
}

function renderAppBlocklist() {
  const listEl = $("app-list");
  if (!listEl) return;
  const q = ($("app-search")?.value || "").trim().toLowerCase();
  let items = installedApps.slice().sort((a, b) => {
    if (Boolean(a.blocked) !== Boolean(b.blocked)) return a.blocked ? -1 : 1;
    if (Boolean(a.builtIn) !== Boolean(b.builtIn)) return a.builtIn ? -1 : 1;
    return 0;
  });
  if (appFilter === "blocked") items = items.filter((a) => a.blocked);
  else if (appFilter === "builtin") items = items.filter((a) => a.builtIn);
  if (q) {
    items = items.filter((a) =>
      (a.name || "").toLowerCase().includes(q) || (a.pkg || "").toLowerCase().includes(q)
    );
  }
  const blkCount = installedApps.filter((a) => a.blocked).length;
  updateBlockedCountBadges(blkCount);

  if (!items.length) {
    const emptyMsg = !installedApps.length
      ? "还没有读取到软件列表，点右上角「刷新」试试"
      : (appFilter === "blocked" ? "还没有勾选任何不能看的软件，切回「全部软件」去选几个吧~" : `没有找到匹配「${q}」的软件`);
    listEl.innerHTML = `<div class="app-empty">${emptyMsg}</div>`;
    return;
  }

  listEl.innerHTML = "";
  const frag = document.createDocumentFragment();
  for (const it of items) {
    const row = document.createElement("label");
    row.className = "app-row";
    const icoHtml = it.icon
      ? `<img src="${it.icon}" alt="">`
      : `<span>${(it.name || "?").slice(0, 1)}</span>`;
    const biTag = it.builtIn ? `<span class="app-tag-bi">内置屏蔽</span>` : "";
    row.innerHTML = `
      <div class="app-ico">${icoHtml}</div>
      <div class="app-meta">
        <div class="app-meta-top"><b></b>${biTag}</div>
        <small></small>
      </div>
      <span class="toggle"><input type="checkbox"${it.blocked ? " checked" : ""}><span class="slider"></span></span>
    `;
    row.querySelector("b").textContent = it.name || it.pkg;
    row.querySelector("small").textContent = it.builtIn
      ? "银行/支付/系统默认保护（也可单独勾选）"
      : (it.blocked ? "已设为不能看 · 点开她会赶紧藏起来 🙈" : it.pkg);
    const cb = row.querySelector("input");
    cb.onchange = () => {
      it.blocked = cb.checked;
      app?.setAppBlocked?.(it.pkg, cb.checked);
      updateBlockedCountBadges(installedApps.filter((a) => a.blocked).length);
      row.querySelector("small").textContent = it.builtIn
        ? "银行/支付/系统默认保护（也可单独勾选）"
        : (it.blocked ? "已设为不能看 · 点开她会赶紧藏起来 🙈" : it.pkg);
      toast(cb.checked ? `已把「${it.name}」设为不能看 🙈` : `已取消屏蔽「${it.name}」`);
      if (appFilter === "blocked" && !cb.checked) renderAppBlocklist();
    };
    frag.append(row);
  }
  listEl.append(frag);
}

function renderNoReadAppList() {
  const listEl = $("noread-app-list");
  if (!listEl) return;
  const q = ($("noread-search")?.value || "").trim().toLowerCase();
  let items = installedApps.slice().sort((a, b) => {
    if (Boolean(a.noRead) !== Boolean(b.noRead)) return a.noRead ? -1 : 1;
    if (Boolean(a.isChat) !== Boolean(b.isChat)) return a.isChat ? -1 : 1;
    return 0;
  });
  if (noReadFilter === "checked") items = items.filter((a) => a.noRead);
  else if (noReadFilter === "chat") items = items.filter((a) => a.isChat);
  if (q) {
    items = items.filter((a) =>
      (a.name || "").toLowerCase().includes(q) || (a.pkg || "").toLowerCase().includes(q)
    );
  }
  const cnt = installedApps.filter((a) => a.noRead).length;
  if ($("noread-count-pill")) $("noread-count-pill").textContent = `已选 ${cnt} 个`;

  if (!items.length) {
    const emptyMsg = !installedApps.length
      ? "点「刷新」读取手机软件列表"
      : (noReadFilter === "checked" ? "还没有勾选不读屏的软件，切回「全部软件」去选吧~" : `没有找到匹配「${q}」的软件`);
    listEl.innerHTML = `<div class="app-empty">${emptyMsg}</div>`;
    return;
  }

  listEl.innerHTML = "";
  const frag = document.createDocumentFragment();
  for (const it of items) {
    const row = document.createElement("label");
    row.className = "app-row";
    const icoHtml = it.icon
      ? `<img src="${it.icon}" alt="">`
      : `<span>${(it.name || "?").slice(0, 1)}</span>`;
    const chatTag = it.isChat ? `<span class="app-tag-chat">聊天软件</span>` : "";
    row.innerHTML = `
      <div class="app-ico">${icoHtml}</div>
      <div class="app-meta">
        <div class="app-meta-top"><b></b>${chatTag}</div>
        <small></small>
      </div>
      <span class="toggle"><input type="checkbox"${it.noRead ? " checked" : ""}><span class="slider"></span></span>
    `;
    row.querySelector("b").textContent = it.name || it.pkg;
    row.querySelector("small").textContent = it.noRead
      ? "她留在屏幕上陪你，但绝不读取此软件画面 🤫"
      : it.pkg;
    const cb = row.querySelector("input");
    cb.onchange = () => {
      it.noRead = cb.checked;
      app?.setAppNoRead?.(it.pkg, cb.checked);
      const nextCnt = installedApps.filter((a) => a.noRead).length;
      if ($("noread-count-pill")) $("noread-count-pill").textContent = `已选 ${nextCnt} 个`;
      row.querySelector("small").textContent = it.noRead
        ? "她留在屏幕上陪你，但绝不读取此软件画面 🤫"
        : it.pkg;
      toast(cb.checked ? `「${it.name}」已设为陪刷不读屏 🤫` : `已恢复「${it.name}」陪刷`);
      if (noReadFilter === "checked" && !cb.checked) renderNoReadAppList();
    };
    frag.append(row);
  }
  listEl.append(frag);
}

function renderFocusWhitelist() {
  const listEl = $("focus-wl-list");
  if (!listEl) return;
  const q = ($("focus-wl-search")?.value || "").trim().toLowerCase();
  let items = installedApps.slice().sort((a, b) => {
    if (Boolean(a.focusAllowed) !== Boolean(b.focusAllowed)) return a.focusAllowed ? -1 : 1;
    return 0;
  });
  if (focusWlFilter === "allowed") items = items.filter((a) => a.focusAllowed);
  if (q) {
    items = items.filter((a) =>
      (a.name || "").toLowerCase().includes(q) || (a.pkg || "").toLowerCase().includes(q)
    );
  }
  const cnt = installedApps.filter((a) => a.focusAllowed).length;
  if ($("focus-wl-count-pill")) $("focus-wl-count-pill").textContent = `已选 ${cnt} 个`;

  if (!items.length) {
    const emptyMsg = !installedApps.length
      ? "点「刷新」读取手机软件列表"
      : (focusWlFilter === "allowed" ? "暂无自定义放行软件（电话与闹钟已默认放行）" : `没有找到匹配「${q}」的软件`);
    listEl.innerHTML = `<div class="app-empty">${emptyMsg}</div>`;
    return;
  }

  listEl.innerHTML = "";
  const frag = document.createDocumentFragment();
  for (const it of items) {
    const row = document.createElement("label");
    row.className = "app-row";
    const icoHtml = it.icon
      ? `<img src="${it.icon}" alt="">`
      : `<span>${(it.name || "?").slice(0, 1)}</span>`;
    row.innerHTML = `
      <div class="app-ico">${icoHtml}</div>
      <div class="app-meta">
        <div class="app-meta-top"><b></b></div>
        <small></small>
      </div>
      <span class="toggle"><input type="checkbox"${it.focusAllowed ? " checked" : ""}><span class="slider"></span></span>
    `;
    row.querySelector("b").textContent = it.name || it.pkg;
    row.querySelector("small").textContent = it.focusAllowed
      ? "专注锁屏期间允许使用 ✓"
      : it.pkg;
    const cb = row.querySelector("input");
    cb.onchange = () => {
      it.focusAllowed = cb.checked;
      app?.setAppFocusAllowed?.(it.pkg, cb.checked);
      const nextCnt = installedApps.filter((a) => a.focusAllowed).length;
      if ($("focus-wl-count-pill")) $("focus-wl-count-pill").textContent = `已选 ${nextCnt} 个`;
      row.querySelector("small").textContent = it.focusAllowed
        ? "专注锁屏期间允许使用 ✓"
        : it.pkg;
      toast(cb.checked ? `专注锁屏期间将放行「${it.name}」` : `专注锁屏期间将拦截「${it.name}」`);
      if (focusWlFilter === "allowed" && !cb.checked) renderFocusWhitelist();
    };
    frag.append(row);
  }
  listEl.append(frag);
}

$("app-search")?.addEventListener("input", renderAppBlocklist);
$("btn-reload-apps")?.addEventListener("click", () => {
  loadInstalledApps(true);
  toast("正在刷新软件列表…");
});
$("app-filter-chips")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-filter]");
  if (!b) return;
  appFilter = b.dataset.filter;
  for (const x of $("app-filter-chips").querySelectorAll("button")) {
    x.classList.toggle("on", x.dataset.filter === appFilter);
  }
  renderAppBlocklist();
});

$("noread-search")?.addEventListener("input", renderNoReadAppList);
$("btn-reload-noread")?.addEventListener("click", () => {
  loadInstalledApps(true);
  toast("正在刷新软件列表…");
});
$("noread-filter-chips")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-filter]");
  if (!b) return;
  noReadFilter = b.dataset.filter;
  for (const x of $("noread-filter-chips").querySelectorAll("button")) {
    x.classList.toggle("on", x.dataset.filter === noReadFilter);
  }
  renderNoReadAppList();
});

$("focus-wl-search")?.addEventListener("input", renderFocusWhitelist);
$("btn-reload-focus-wl")?.addEventListener("click", () => {
  loadInstalledApps(true);
  toast("正在刷新软件列表…");
});
$("focus-wl-filter-chips")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-filter]");
  if (!b) return;
  focusWlFilter = b.dataset.filter;
  for (const x of $("focus-wl-filter-chips").querySelectorAll("button")) {
    x.classList.toggle("on", x.dataset.filter === focusWlFilter);
  }
  renderFocusWhitelist();
});

if ($("sw-music-groove")) {
  $("sw-music-groove").onchange = (e) => {
    app?.setMusicGroove?.(e.target.checked);
    toast(e.target.checked ? "已开启听歌打节拍 & 飘音符 🎵" : "已关闭听歌打节拍动画");
  };
}
$("btn-test-music-groove")?.addEventListener("click", () => app?.testMusicGrooveNow?.());
$("btn-test-shy-hide")?.addEventListener("click", () => app?.testShyHideNow?.());
$("btn-test-shy-hide-top")?.addEventListener("click", () => app?.testShyHideNow?.());
$("entry-style-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setEntryStyle?.(b.dataset.val);
  const label = b.dataset.val === "depth_run" ? "由小变大屏幕深处跑来跑去 🏃"
    : b.dataset.val === "mix" ? "纵深奔跑 + 边缘探头随机混搭 🎲"
    : "仅经典边缘探头 🫣";
  toast(`登场退场已切换：${label}`);
});
$("btn-preview-depth-run")?.addEventListener("click", () => app?.previewDepthRunNow?.());

// ---- Light Procedural SFX Controls ----
if ($("sw-sfx")) {
  $("sw-sfx").onchange = (e) => {
    app?.setSfxEnabled?.(e.target.checked);
    toast(e.target.checked ? "已开启轻拟声效 🔊" : "已静音轻拟声效");
  };
}
if ($("sw-sfx-silent")) {
  $("sw-sfx-silent").onchange = (e) => {
    app?.setSfxRespectSilent?.(e.target.checked);
    toast(e.target.checked ? "手机静音/震动时将自动保持安静" : "将仅跟随媒体音量播放");
  };
}
$("sfx-vol-seg")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-val]");
  if (!b) return;
  app?.setSfxVolume?.(Number(b.dataset.val));
});
$("btn-preview-sfx")?.addEventListener("click", () => app?.previewSfx?.());

// ---- Wearable 3D Accessories & Full-Screen Split Wardrobe Page ----

const SLOT_META = [
  { id: "head", icon: "👑", label: "头饰", cam: "head" },
  { id: "face", icon: "👓", label: "眼镜", cam: "head" },
  { id: "hand", icon: "🧋", label: "手持", cam: "full" },
];

const ACC_SHORT_DESC = {
  headphones_cat: "发光软萌猫耳",
  beret_warm: "法式暖绒星针",
  crown_star: "鎏金宝石冠冕",
  halo_angel: "悬浮流光星环",
  glasses_round: "文艺细边圆镜",
  sunglasses_cool: "酷飒反光墨镜",
  boba_tea: "黑糖珍珠冰茶",
  wand_star: "旋转星尘魔杖",
  umbrella_pastel: "头顶晴雨小伞",
};

const DEFAULT_ACC_STATE = {
  coins: 120,
  active: [],
  items: [
    { id: "headphones_cat", slot: "head", name: "星光猫耳耳机", icon: "🎧", price: 0, owned: true, active: false },
    { id: "beret_warm", slot: "head", name: "焦糖贝雷帽", icon: "🥐", price: 25, owned: false, active: false },
    { id: "crown_star", slot: "head", name: "星芒小皇冠", icon: "👑", price: 40, owned: false, active: false },
    { id: "halo_angel", slot: "head", name: "星光天使环", icon: "😇", price: 45, owned: false, active: false },
    { id: "glasses_round", slot: "face", name: "复古圆框眼镜", icon: "👓", price: 0, owned: true, active: false },
    { id: "sunglasses_cool", slot: "face", name: "酷酷渐变墨镜", icon: "🕶️", price: 25, owned: false, active: false },
    { id: "boba_tea", slot: "hand", name: "黑糖珍珠奶茶", icon: "🧋", price: 20, owned: false, active: false },
    { id: "wand_star", slot: "hand", name: "星耀魔法棒", icon: "🪄", price: 35, owned: false, active: false },
    { id: "umbrella_pastel", slot: "hand", name: "晴雨透明小伞", icon: "☂️", price: 40, owned: false, active: false },
  ],
};

function getAccData() {
  if (state?.accessories && Array.isArray(state.accessories.items) && state.accessories.items.length) {
    return state.accessories;
  }
  if (!state) return DEFAULT_ACC_STATE;
  if (!state.accessories) {
    state.accessories = JSON.parse(JSON.stringify(DEFAULT_ACC_STATE));
  }
  return state.accessories;
}

function pruneOwnedTryOns() {
  const acc = getAccData();
  const byId = new Map((acc.items || []).map((it) => [it.id, it]));
  for (const s of ["head", "face", "hand"]) {
    const tid = tryOnSlots[s];
    if (tid && byId.get(tid)?.owned) {
      tryOnSlots[s] = null;
    }
  }
}

function computePreviewAccList() {
  pruneOwnedTryOns();
  const acc = getAccData();
  const ownedBySlot = { head: null, face: null, hand: null };
  for (const it of acc.items || []) {
    if (it.active && ownedBySlot[it.slot] === null) ownedBySlot[it.slot] = it.id;
  }
  const out = [];
  for (const s of ["head", "face", "hand"]) {
    const id = (wardrobeOpen && tryOnSlots[s]) ? tryOnSlots[s] : ownedBySlot[s];
    if (id) out.push(id);
  }
  return out;
}

function renderAccessoriesShop() {
  pruneOwnedTryOns();
  const acc = getAccData();
  const items = acc.items || [];
  const coins = acc.coins ?? 0;

  const badge = $("acc-coins-badge");
  if (badge) badge.textContent = `⭐ ${coins}`;
  const wdBadge = $("wd-coins-badge");
  if (wdBadge) wdBadge.textContent = `⭐ ${coins}`;

  // Tab 3 compact 3-slot worn summary strip
  const sumRow = $("acc-summary-row");
  if (sumRow) {
    sumRow.innerHTML = "";
    for (const sm of SLOT_META) {
      const activeIt = items.find((x) => x.slot === sm.id && x.active);
      const chip = document.createElement("button");
      chip.type = "button";
      chip.className = `acc-sum-chip${activeIt ? " on" : ""}`;
      chip.dataset.slot = sm.id;
      chip.style.textAlign = "left";
      chip.style.cursor = "pointer";
      chip.innerHTML = `
        <small>${sm.icon} ${sm.label}</small>
        <strong>${activeIt ? `${activeIt.icon} ${activeIt.name}` : "未佩戴"}</strong>
      `;
      sumRow.append(chip);
    }
  }

  renderWardrobe();
}

function renderWardrobe() {
  const page = $("wardrobe-page");
  if (!page) return;
  const acc = getAccData();
  const items = acc.items || [];
  const byId = new Map(items.map((it) => [it.id, it]));

  // 1. Top 3-slot live loadout pills
  const slotsBar = $("wd-slots-bar");
  if (slotsBar) {
    slotsBar.innerHTML = "";
    for (const sm of SLOT_META) {
      const tryId = tryOnSlots[sm.id];
      const tryIt = tryId ? byId.get(tryId) : null;
      const eqIt = items.find((x) => x.slot === sm.id && x.active);
      const shown = tryIt || eqIt;
      const isTry = Boolean(tryIt);
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `wd-slot-chip${isTry ? " tryon" : shown ? " on" : ""}`;
      btn.dataset.slot = sm.id;
      btn.innerHTML = shown
        ? `<span class="wd-slot-txt">${shown.icon} ${shown.name}</span><span class="wd-slot-x">×</span>`
        : `<span class="wd-slot-txt">${sm.icon} ${sm.label} · 空</span>`;
      slotsBar.append(btn);
    }
  }

  // 2. Clear-all button enabled state
  const clearBtn = $("wd-clear-all");
  const hasAny = computePreviewAccList().length > 0;
  if (clearBtn) {
    clearBtn.disabled = !hasAny;
    clearBtn.style.opacity = hasAny ? "1" : "0.45";
  }

  // 3. Locked Try-On floating purchase bar
  const tryItems = ["head", "face", "hand"]
    .map((s) => (tryOnSlots[s] ? byId.get(tryOnSlots[s]) : null))
    .filter((it) => it && !it.owned);
  const tryBar = $("wd-tryon-bar");
  if (tryBar) {
    if (tryItems.length > 0) {
      const total = tryItems.reduce((sum, it) => sum + Number(it.price || 0), 0);
      $("wd-tryon-info").textContent = tryItems.length === 1
        ? `👀 试戴中：${tryItems[0].icon} ${tryItems[0].name}`
        : `👀 试戴中：${tryItems.length} 件未解锁配饰`;
      $("wd-tryon-buy").textContent = tryItems.length === 1
        ? `⭐ ${total} 解锁穿戴`
        : `⭐ ${total} 全部解锁`;
      tryBar.classList.add("show");
    } else {
      tryBar.classList.remove("show");
    }
  }

  // 4. Filter tab pills
  const filterBar = $("wd-filter-tabs");
  if (filterBar) {
    for (const b of filterBar.querySelectorAll("button[data-filter]")) {
      b.classList.toggle("on", b.dataset.filter === wardrobeFilter);
    }
  }

  // 5. Grouped sections (All 3 slots or filtered slot)
  const root = $("wd-sections-root");
  if (root) {
    root.innerHTML = "";
    const sections = wardrobeFilter === "all"
      ? SLOT_META
      : SLOT_META.filter((sm) => sm.id === wardrobeFilter);

    for (const sm of sections) {
      const slotItems = items.filter((it) => it.slot === sm.id);
      const tryId = tryOnSlots[sm.id];
      const eqIt = slotItems.find((x) => x.active);
      const curShown = (tryId && byId.get(tryId)) || eqIt;

      const sec = document.createElement("div");
      sec.className = "wd-sec";

      const head = document.createElement("div");
      head.className = "wd-sec-head";
      head.innerHTML = `
        <span class="wd-sec-title">${sm.icon} ${sm.label}（${slotItems.length}）</span>
        <span class="wd-sec-meta">
          <span>${curShown ? (tryId ? `试戴：${curShown.name}` : `当前：${curShown.name}`) : "未佩戴"}</span>
          ${curShown ? `<button type="button" class="wd-sec-clear" data-clear-slot="${sm.id}">摘下</button>` : ""}
        </span>
      `;
      sec.append(head);

      const grid = document.createElement("div");
      grid.className = "wd-grid";
      for (const it of slotItems) {
        const isTry = tryId === it.id;
        const isActiveOwned = Boolean(it.active && !tryId);
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = `acc-card${isActiveOwned ? " on" : ""}${isTry ? " tryon" : ""}${!it.owned ? " locked" : ""}`;
        btn.dataset.accId = it.id;
        const sub = ACC_SHORT_DESC[it.id] || it.desc || "";
        let tagTxt = "";
        if (isTry) tagTxt = `试戴中 · ⭐${it.price}`;
        else if (isActiveOwned) tagTxt = "佩戴中 ✓";
        else if (it.owned) tagTxt = "点击戴上";
        else tagTxt = `⭐ ${it.price} · 试戴`;
        btn.innerHTML = `
          <span class="acc-ico">${it.icon}</span>
          <span class="acc-name">${it.name}</span>
          <span class="acc-sub">${sub}</span>
          <span class="acc-tag">${tagTxt}</span>
        `;
        grid.append(btn);
      }
      sec.append(grid);
      root.append(sec);
    }
  }

  // 6. Character quick-switcher active highlight
  const curModel = state?.characterModel || "her_v2";
  const charStrip = $("wd-char-strip");
  if (charStrip) {
    for (const b of charStrip.querySelectorAll(".wd-char-btn[data-model]")) {
      b.classList.toggle("on", b.dataset.model === curModel);
    }
  }
}

function openWardrobe({ filter = "all", immediateCam = false } = {}) {
  const page = $("wardrobe-page");
  const stage = $("model-preview-stage");
  const slot = $("wardrobe-stage-slot");
  if (!page || !stage || !slot) return;
  wardrobeOpen = true;
  wardrobeFilter = filter || "all";
  if (stage.parentElement !== slot) {
    slot.appendChild(stage);
  }
  page.classList.add("open");
  page.setAttribute("aria-hidden", "false");
  renderWardrobe();
  syncModelPreview(false);
  const cam = (wardrobeFilter === "head" || wardrobeFilter === "face") ? "head" : "full";
  window.nooklingModelPreview?.setCameraMode?.(cam, { immediate: immediateCam });
  requestAnimationFrame(() => {
    window.nooklingModelPreview?.forceResize?.();
    setTimeout(() => window.nooklingModelPreview?.forceResize?.(), 80);
  });
}

function closeWardrobe() {
  if (launchedWardrobeOnly && app?.close) {
    app.close();
    return;
  }
  const page = $("wardrobe-page");
  const stage = $("model-preview-stage");
  const home = $("card-stage-home");
  wardrobeOpen = false;
  tryOnSlots = { head: null, face: null, hand: null };
  if (page) {
    page.classList.remove("open");
    page.setAttribute("aria-hidden", "true");
  }
  if (stage && home && stage.parentElement !== home) {
    home.appendChild(stage);
  }
  window.nooklingModelPreview?.setCameraMode?.("full", { immediate: true });
  syncModelPreview(false);
  renderAccessoriesShop();
  requestAnimationFrame(() => window.nooklingModelPreview?.forceResize?.());
}

function handleAccessoryTap(id) {
  const acc = getAccData();
  const it = (acc.items || []).find((x) => x.id === id);
  if (!it) return;
  const slotCam = (it.slot === "head" || it.slot === "face") ? "head" : "full";

  if (!it.owned) {
    // Locked item: toggle live 3D Try-On preview immediately (no accidental coin spend!)
    if (tryOnSlots[it.slot] === it.id) {
      tryOnSlots[it.slot] = null;
      toast(`已取消试戴「${it.name}」`);
    } else {
      tryOnSlots[it.slot] = it.id;
      app?.playTryOnChime?.();
      window.nooklingModelPreview?.setCameraMode?.(slotCam);
      toast(`正在试戴「${it.name}」，喜欢可点上方解锁 ✨`);
    }
    renderWardrobe();
    window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
    return;
  }

  // Owned item: clear any locked try-on in this slot & equip/unequip immediately
  const hadTry = Boolean(tryOnSlots[it.slot]);
  tryOnSlots[it.slot] = null;
  const willEquip = !it.active || hadTry;

  if (app?.buyOrToggleAccessory) {
    // If slot was active AND user was trying on a locked item, tapping the already-active owned item
    // should simply restore it (cancel try-on) instead of toggling it off!
    if (it.active && hadTry) {
      app?.playTryOnChime?.();
      renderWardrobe();
      window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
      toast(`已恢复佩戴「${it.name}」`);
      return;
    }
    app.buyOrToggleAccessory(it.id);
    if (willEquip) window.nooklingModelPreview?.setCameraMode?.(slotCam);
  } else {
    // Desktop browser fallback
    const was = it.active && !hadTry;
    for (const x of acc.items) {
      if (x.slot === it.slot) x.active = false;
    }
    it.active = !was;
    acc.active = acc.items.filter((x) => x.active).map((x) => x.id);
    renderAccessoriesShop();
    if (it.active) window.nooklingModelPreview?.setCameraMode?.(slotCam);
    window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
    toast(it.active ? `已戴上「${it.name}」✨` : `已摘下「${it.name}」`);
  }
}

function clearSingleSlot(slot) {
  if (tryOnSlots[slot]) {
    tryOnSlots[slot] = null;
    renderWardrobe();
    window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
    toast("已取消该部位试戴");
    return;
  }
  const acc = getAccData();
  const activeIt = (acc.items || []).find((x) => x.slot === slot && x.active);
  if (!activeIt) {
    // Empty slot chip tapped: focus filter onto that slot!
    wardrobeFilter = slot;
    renderWardrobe();
    window.nooklingModelPreview?.setCameraMode?.(slot === "hand" ? "full" : "head");
    return;
  }
  if (app?.clearAccessorySlot) {
    app.clearAccessorySlot(slot);
  } else {
    activeIt.active = false;
    acc.active = acc.items.filter((x) => x.active).map((x) => x.id);
    renderAccessoriesShop();
    window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
    toast(`已摘下「${activeIt.name}」`);
  }
}

$("btn-open-wardrobe")?.addEventListener("click", () => openWardrobe({ filter: "all" }));
$("acc-summary-row")?.addEventListener("click", (e) => {
  const chip = e.target.closest(".acc-sum-chip[data-slot]");
  if (!chip) return;
  openWardrobe({ filter: chip.dataset.slot });
});
$("wd-close")?.addEventListener("click", () => closeWardrobe());

$("wd-clear-all")?.addEventListener("click", () => {
  tryOnSlots = { head: null, face: null, hand: null };
  if (app?.clearAccessories) {
    app.clearAccessories();
  } else {
    const acc = getAccData();
    for (const x of acc.items || []) x.active = false;
    acc.active = [];
    renderAccessoriesShop();
    window.nooklingModelPreview?.setAccessories?.([]);
    toast("已摘下全部随身配饰");
  }
});

$("wd-slots-bar")?.addEventListener("click", (e) => {
  const chip = e.target.closest(".wd-slot-chip[data-slot]");
  if (!chip) return;
  clearSingleSlot(chip.dataset.slot);
});

$("wd-tryon-cancel")?.addEventListener("click", () => {
  tryOnSlots = { head: null, face: null, hand: null };
  renderWardrobe();
  window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
  toast("已还原为当前佩戴的配饰");
});

$("wd-tryon-buy")?.addEventListener("click", () => {
  const acc = getAccData();
  const byId = new Map((acc.items || []).map((it) => [it.id, it]));
  const toBuy = ["head", "face", "hand"]
    .map((s) => (tryOnSlots[s] ? byId.get(tryOnSlots[s]) : null))
    .filter((it) => it && !it.owned);
  if (!toBuy.length) return;
  const total = toBuy.reduce((sum, it) => sum + Number(it.price || 0), 0);
  const coins = Number(acc.coins || 0);
  if (coins < total) {
    toast(`星光币不够哦（还差 ${total - coins}⭐，去玩几局躲猫猫或签到吧~）`);
    return;
  }
  tryOnSlots = { head: null, face: null, hand: null };
  if (app?.buyOrToggleAccessory) {
    for (const it of toBuy) {
      app.buyOrToggleAccessory(it.id);
    }
  } else {
    acc.coins = Math.max(0, coins - total);
    for (const it of toBuy) {
      it.owned = true;
      for (const x of acc.items) {
        if (x.slot === it.slot) x.active = false;
      }
      it.active = true;
    }
    acc.active = acc.items.filter((x) => x.active).map((x) => x.id);
    renderAccessoriesShop();
    window.nooklingModelPreview?.setAccessories?.(computePreviewAccList());
    toast(toBuy.length === 1 ? `已解锁并戴上「${toBuy[0].name}」✨` : `已解锁并戴上 ${toBuy.length} 件配饰 ✨`);
  }
});

$("wd-filter-tabs")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-filter]");
  if (!b) return;
  wardrobeFilter = b.dataset.filter;
  renderWardrobe();
  const cam = (wardrobeFilter === "head" || wardrobeFilter === "face") ? "head" : "full";
  window.nooklingModelPreview?.setCameraMode?.(cam);
  const sc = $("wd-scroll-body");
  if (sc) sc.scrollTop = 0;
});

$("wd-sections-root")?.addEventListener("click", (e) => {
  const clearBtn = e.target.closest(".wd-sec-clear[data-clear-slot]");
  if (clearBtn) {
    e.stopPropagation();
    clearSingleSlot(clearBtn.dataset.clearSlot);
    return;
  }
  const card = e.target.closest(".acc-card[data-acc-id]");
  if (!card) return;
  handleAccessoryTap(card.dataset.accId);
});

$("wd-char-strip")?.addEventListener("click", (e) => {
  const btn = e.target.closest(".wd-char-btn[data-model]");
  if (!btn) return;
  const m = btn.dataset.model;
  if (!m) return;
  if (app?.setCharacterModel) {
    app.setCharacterModel(m);
  } else if (state) {
    state.characterModel = m;
    renderAll();
  }
});
$("btn-jump-app-list")?.addEventListener("click", () => {
  switchTab("perm");
  setTimeout(() => {
    $("card-app-blocklist")?.scrollIntoView({ behavior: "smooth", block: "start" });
  }, 80);
});

$("p-overlay-go").onclick = () => app?.openPermission?.("overlay");
$("p-usage-go").onclick = () => app?.openPermission?.("usage");
$("p-eye-go").onclick = () => app?.openPermission?.("eye");
if ($("p-notify-go")) $("p-notify-go").onclick = () => app?.openPermission?.("notify");
$("p-note-go").onclick = () => app?.openPermission?.("notes");
if ($("sw-notify-knock")) {
  $("sw-notify-knock").onchange = (e) => {
    app?.setNotifyKnock?.(e.target.checked);
    toast(e.target.checked ? "已开启来消息敲屏幕提醒 🚪" : "已关闭消息敲屏提醒");
  };
}
if ($("sw-notify-chat")) $("sw-notify-chat").onchange = (e) => app?.setNotifyKnockCat?.("chat", e.target.checked);
if ($("sw-notify-sms")) $("sw-notify-sms").onchange = (e) => app?.setNotifyKnockCat?.("sms", e.target.checked);
if ($("sw-notify-work")) $("sw-notify-work").onchange = (e) => app?.setNotifyKnockCat?.("work", e.target.checked);
if ($("sw-notify-sender")) $("sw-notify-sender").onchange = (e) => app?.setNotifyKnockCat?.("sender", e.target.checked);
if ($("sw-notify-other")) $("sw-notify-other").onchange = (e) => app?.setNotifyKnockCat?.("other", e.target.checked);
if ($("btn-test-notify-knock")) $("btn-test-notify-knock").onclick = () => app?.testNotifyKnockNow?.();
if ($("btn-open-notify-perm")) $("btn-open-notify-perm").onclick = () => app?.openPermission?.("notify");
$("p-bat-go").onclick = () => app?.openPermission?.("battery");
if ($("p-startup-mgr")) $("p-startup-mgr").onclick = () => app?.openPermission?.("startup");
$("p-app-detail").onclick = () => app?.openPermission?.("details");

// ---- Kotlin -> JS Hooks ----

window.nooklingSettings = {
  render: (jsonStr) => {
    try {
      state = typeof jsonStr === "string" ? JSON.parse(jsonStr) : jsonStr;
      renderAll();
    } catch {}
  },
  onTestResult: (targetId, ok, msg) => {
    const el = targetId ? $(`ctest-${targetId}`) : $("sheet-test-msg");
    if (!el) return;
    el.className = `conn-test-msg show ${ok ? "ok" : "err"}`;
    el.textContent = msg;
  },
  onModelsFetched: (ok, modelsJson, msg) => {
    const btn = $("btn-fetch-models");
    if (btn) btn.disabled = false;
    const msgEl = $("fetch-models-msg");
    if (msgEl) {
      msgEl.className = `conn-test-msg show ${ok ? "ok" : "err"}`;
      msgEl.textContent = msg || "";
    }
    if (!ok) return;
    try {
      const arr = typeof modelsJson === "string" ? JSON.parse(modelsJson) : modelsJson;
      fetchedModels = Array.isArray(arr) ? arr : [];
      if (fetchedModels.length) {
        const search = $("f-model-search");
        if (search) search.style.display = fetchedModels.length > 6 ? "block" : "none";
        $("fetched-models-box").classList.add("open");
        renderFetchedModels();
      }
    } catch {}
  },
  onAppsLoaded: (jsonStr) => {
    try {
      const arr = typeof jsonStr === "string" ? JSON.parse(jsonStr) : jsonStr;
      installedApps = Array.isArray(arr) ? arr : [];
      renderAllAppChecklists();
    } catch {}
  },
  toast: (msg) => {
    if (msg) toast(msg);
  },
  openWardrobe: (filter = "all") => {
    openWardrobe({ filter });
  },
  handleBack: () => {
    if (wardrobeOpen && !launchedWardrobeOnly) {
      closeWardrobe();
      return true;
    }
    return false;
  },
};

renderProviderChips();
if (app?.getState) {
  window.nooklingSettings.render(app.getState());
} else {
  // Desktop preview fallback
  window.nooklingSettings.render({
    connections: [], activeChatConnId: "", activeVisionConnId: "", callsToday: 0, dailyCallCap: 80,
    serviceRunning: false, appearanceMode: "occasional", peekMinutes: 15,
    edgeTop: false, edgeBottom: true, edgeLeft: true, edgeRight: true,
    eyeEnabled: true, appAwareEnabled: true, size: "m",
    herName: "小窝", ownerName: "你", persona: PERSONA_PRESETS[0].text, extraBlacklist: "",
    permOverlay: true, permUsage: false, permEye: false, permNotes: true, permBattery: false,
  });
}

if (launchedWardrobeOnly && !autoOpenedWardrobe) {
  autoOpenedWardrobe = true;
  openWardrobe({ filter: "all", immediateCam: true });
} else if (openParam === "focus_whitelist") {
  switchTab("perm");
  setTimeout(() => {
    $("card-focus-whitelist")?.scrollIntoView({ behavior: "smooth", block: "start" });
  }, 140);
}
