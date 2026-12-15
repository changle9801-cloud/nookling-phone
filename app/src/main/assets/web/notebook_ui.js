// Shared 3-Page "她的小笔记" (Her Little Notebook) UI component.
// Used identically by BOTH the 1F Desk sheet in room.html AND the Memory Book in memory.html —
// both read & write the exact same SQLite `notes` table ("同一件事，用户只需要改一次").
// Core principles: zero overdue red badges, zero completion %, zero guilt, works 100% offline without API!

const PAGE_TABS = [
  { id: "user", icon: "📌", label: "你想做的", empty: "你还没有记下想做的事。<br>聊天时随口说一句「我想周末读完这本书」，或点右上角「＋ 添一笔」，都会温柔记在这里。" },
  { id: "her", icon: "✨", label: "她想做的", empty: "她现在还没定下新计划。<br>可以在上面帮她开一个「画鲸鱼书签」小计划，断网也能选~" },
  { id: "together", icon: "🤝", label: "一起约好的", empty: "这里只放你们双方都答应好的约定。<br>她单方面的提议会先留在「她想做的」那一页，等你点头才会翻过来。" },
];

const STATUS_META = {
  active: { label: "惦记中", cls: "st-active" },
  paused: { label: "暂放中", cls: "st-paused" },
  done: { label: "已完成", cls: "st-done" },
  dropped: { label: "放下了", cls: "st-dropped" },
};

const RESCHEDULE_PRESETS = ["明天下午", "后天", "周五", "周末", "下周", "清空时间"];

function ensureStyles() {
  if (document.getElementById("nb-shared-css")) return;
  const st = document.createElement("style");
  st.id = "nb-shared-css";
  st.textContent = `
.nb-root { display: flex; flex-direction: column; gap: 10px; font: 13.5px/1.5 system-ui, "PingFang SC", "HarmonyOS Sans SC", "Microsoft YaHei UI", sans-serif; color: var(--ink, #352b22); }
.nb-tabs { display: grid; grid-template-columns: repeat(3, 1fr); gap: 4px; padding: 4px; background: var(--card-soft, var(--card, #f7efe3)); border: 1px solid var(--line, var(--border, rgba(96,68,42,0.14))); border-radius: 14px; }
.nb-tab { border: 0; background: transparent; color: var(--muted, var(--soft, #7c6c5d)); padding: 8px 3px; border-radius: 10px; font: 11.5px/1.15 system-ui, sans-serif; font-weight: 700; display: flex; align-items: center; justify-content: center; gap: 3px; cursor: pointer; white-space: nowrap; }
.nb-tab.on { background: var(--who, var(--accent, #c67d4b)); color: #fff; box-shadow: 0 3px 10px rgba(198,125,75,0.28); }
.nb-cnt { font-size: 10.5px; padding: 1px 5px; border-radius: 999px; background: rgba(96,68,42,0.12); color: inherit; }
.nb-tab.on .nb-cnt { background: rgba(255,255,255,0.24); color: #fff; }
.nb-bar { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.nb-sub-note { font-size: 11.5px; color: var(--muted, var(--soft, #7c6c5d)); }
.nb-bar-acts { display: flex; align-items: center; gap: 6px; }
.nb-chip-btn { border: 1px solid var(--line, var(--border, rgba(96,68,42,0.16))); background: var(--card, #fffdf8); color: var(--ink, #352b22); border-radius: 999px; padding: 5px 10px; font: 12px/1.1 system-ui, sans-serif; font-weight: 600; cursor: pointer; }
.nb-chip-btn.on { background: rgba(76,154,118,0.14); border-color: rgba(76,154,118,0.42); color: #2b7a56; }
.nb-chip-btn.pri { background: var(--who, var(--accent, #c67d4b)); border-color: transparent; color: #fff; }
body.night .nb-chip-btn.on { color: #8ee0b5; background: rgba(76,154,118,0.24); }
.nb-plan-card { background: linear-gradient(135deg, rgba(236,247,241,0.92), rgba(251,245,232,0.95)); border: 1.5px solid rgba(76,154,118,0.34); border-radius: 16px; padding: 11px 12px; display: flex; flex-direction: column; gap: 7px; }
body.night .nb-plan-card { background: linear-gradient(135deg, rgba(44,68,58,0.65), rgba(56,48,42,0.72)); border-color: rgba(126,214,170,0.35); }
.nb-plan-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.nb-plan-top b { font-size: 13.5px; }
.nb-plan-desc { font-size: 12px; color: var(--muted, var(--soft, #6e5f50)); line-height: 1.45; }
.nb-plan-btns { display: flex; gap: 6px; flex-wrap: wrap; align-items: center; }
.nb-share-card { background: linear-gradient(135deg, rgba(255,246,232,0.96), rgba(255,252,246,0.98)); border: 1.5px solid rgba(198,125,75,0.42); border-radius: 16px; padding: 11px 12px; display: flex; flex-direction: column; gap: 7px; }
body.night .nb-share-card { background: linear-gradient(135deg, rgba(72,54,38,0.68), rgba(50,42,36,0.75)); border-color: rgba(232,166,112,0.42); }
.nb-swatch { width: 12px; height: 12px; border-radius: 999px; display: inline-block; border: 1px solid rgba(0,0,0,0.18); vertical-align: -2px; margin-right: 4px; }
.nb-plan-grid { display: flex; flex-direction: column; gap: 8px; }
.nb-mini-plans { display: flex; flex-wrap: wrap; gap: 6px; }
.nb-name-row { display: flex; gap: 6px; align-items: center; margin-top: 2px; }
.nb-name-row input { flex: 1; }
.nb-add-box { background: var(--card, #fffdf8); border: 1.5px solid rgba(198,125,75,0.35); border-radius: 16px; padding: 11px 12px; display: flex; flex-direction: column; gap: 8px; }
.nb-input, .nb-textarea { width: 100%; border: 1px solid var(--line, var(--border, rgba(96,68,42,0.18))); border-radius: 11px; padding: 8px 10px; background: var(--card-soft, #faf4ea); color: var(--ink, #352b22); font: 13.5px/1.45 system-ui, sans-serif; outline: none; }
body.night .nb-input, body.night .nb-textarea { background: rgba(255,255,255,0.08); color: #f6efe4; }
.nb-textarea { min-height: 62px; resize: vertical; }
.nb-page-pick { display: grid; grid-template-columns: repeat(3, 1fr); gap: 5px; }
.nb-page-pick button { border: 1px solid var(--line, var(--border, rgba(96,68,42,0.16))); background: transparent; color: var(--muted, var(--soft, #7c6c5d)); border-radius: 9px; padding: 6px 4px; font-size: 12px; font-weight: 600; cursor: pointer; }
.nb-page-pick button.on { background: var(--who, var(--accent, #c67d4b)); border-color: transparent; color: #fff; }
.nb-list { display: flex; flex-direction: column; gap: 8px; }
.nb-empty { text-align: center; padding: 24px 14px; border: 1px dashed var(--line, var(--border, rgba(96,68,42,0.22))); border-radius: 16px; color: var(--muted, var(--soft, #867667)); font-size: 12.5px; line-height: 1.65; }
.nb-card { background: var(--card, #fffdf8); border: 1px solid var(--line, var(--border, rgba(96,68,42,0.14))); border-radius: 15px; padding: 11px 12px; display: flex; flex-direction: column; gap: 6px; box-shadow: 0 3px 12px rgba(72,48,24,0.05); }
.nb-card.is-paused { opacity: 0.78; border-style: dashed; }
.nb-card.is-done, .nb-card.is-dropped { opacity: 0.72; }
.nb-card.is-invite { border-color: rgba(198,125,75,0.45); background: linear-gradient(135deg, rgba(255,248,238,0.96), rgba(255,253,248,0.98)); }
body.night .nb-card.is-invite { background: rgba(198,125,75,0.14); }
.nb-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 8px; cursor: pointer; }
.nb-card-text { margin: 0; font-size: 14px; line-height: 1.5; font-weight: 600; word-break: break-word; flex: 1; }
.nb-card-detail { font-size: 12px; color: var(--muted, var(--soft, #7c6c5d)); line-height: 1.45; }
.nb-meta { display: flex; flex-wrap: wrap; align-items: center; gap: 5px; font-size: 11px; color: var(--muted, var(--soft, #847465)); }
.nb-pill { display: inline-flex; align-items: center; gap: 3px; padding: 2px 7px; border-radius: 999px; font-size: 11px; font-weight: 600; background: var(--card-soft, rgba(96,68,42,0.08)); border: 1px solid var(--line, var(--border, rgba(96,68,42,0.12))); }
.nb-pill.time { background: rgba(76,154,118,0.12); color: #2b7a56; border-color: rgba(76,154,118,0.28); }
.nb-pill.invite { background: rgba(198,125,75,0.16); color: #9c582b; border-color: rgba(198,125,75,0.34); }
.nb-pill.st-done { background: rgba(76,154,118,0.15); color: #2b7a56; border-color: transparent; }
.nb-pill.st-paused, .nb-pill.st-dropped { background: rgba(128,112,96,0.14); color: var(--muted, #7c6c5d); border-color: transparent; }
body.night .nb-pill.time, body.night .nb-pill.st-done { color: #8ee0b5; }
body.night .nb-pill.invite { color: #f6c49a; }
.nb-outcome { background: rgba(76,154,118,0.10); border-radius: 10px; padding: 6px 9px; font-size: 12px; line-height: 1.45; color: var(--ink, #352b22); }
.nb-expand { margin-top: 4px; padding-top: 8px; border-top: 1px dashed var(--line, var(--border, rgba(96,68,42,0.15))); display: flex; flex-direction: column; gap: 8px; }
.nb-acts { display: flex; flex-wrap: wrap; gap: 6px; }
.nb-btn { border: 1px solid var(--line, var(--border, rgba(96,68,42,0.16))); background: var(--card-soft, rgba(96,68,42,0.06)); color: var(--ink, #352b22); border-radius: 9px; padding: 6px 9px; font: 12px/1.1 system-ui, sans-serif; font-weight: 600; cursor: pointer; }
.nb-btn.pri { background: var(--who, var(--accent, #c67d4b)); border-color: transparent; color: #fff; }
.nb-btn.sage { background: #4c9a76; border-color: transparent; color: #fff; }
.nb-btn.danger { color: #bf453c; border-color: rgba(191,69,60,0.28); background: rgba(191,69,60,0.07); }
.nb-subform { background: var(--card-soft, rgba(96,68,42,0.05)); border-radius: 11px; padding: 8px 9px; display: flex; flex-direction: column; gap: 6px; }
.nb-hist { margin: 0; padding-left: 16px; font-size: 11.5px; color: var(--muted, var(--soft, #7c6c5d)); line-height: 1.55; }
`;
  document.head.appendChild(st);
}

function fmtNoteTime(ms) {
  if (!ms) return "";
  const d = new Date(ms);
  return `${d.getMonth() + 1}月${d.getDate()}日 ${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
}

export function mountNotebook(container, { app = null, onToast = () => {}, onDataChanged = () => {} } = {}) {
  ensureStyles();

  let state = {
    herName: "她",
    notes: [],
    plans: [
      {
        id: "whale_bookmark",
        emoji: "🐋",
        title: "画鲸鱼书签",
        noteText: "我想画一张鲸鱼书签。尾巴要画得翘一点。",
        detail: "在书桌前准备起稿，画好以后还可以一起给小鲸鱼取名字~",
        inviteProposal: "等鲸鱼书签画好了，我们一起给小鲸鱼取名字吧",
        started: false,
        done: false,
      },
    ],
    counts: { user: 0, her: 0, together: 0 },
  };
  let curPage = "user";
  let showArchived = false;
  let addOpen = false;
  let addPage = "user";
  let expandedId = -1;
  let subMode = ""; // "" | "edit" | "reschedule" | "done" | "move"

  function setData(nextData) {
    if (!nextData) return;
    try {
      const parsed = typeof nextData === "string" ? JSON.parse(nextData) : nextData;
      if (parsed && Array.isArray(parsed.notes)) {
        state = { ...state, ...parsed };
        onDataChanged(state);
        render();
      }
    } catch {}
  }

  function reload() {
    if (app?.getNotebook) {
      setData(app.getNotebook());
    } else {
      render();
    }
  }

  function openNoteById(noteId) {
    const found = state.notes.find((n) => n.id === noteId);
    if (!found) return false;
    curPage = found.page || "user";
    if (found.status !== "active") showArchived = true;
    expandedId = found.id;
    subMode = "";
    render();
    return true;
  }

  function render() {
    container.innerHTML = "";
    const root = document.createElement("div");
    root.className = "nb-root";

    // 1. 3-Page Tabs (你想做的 / 她想做的 / 一起约好的)
    const tabs = document.createElement("div");
    tabs.className = "nb-tabs";
    for (const p of PAGE_TABS) {
      const cnt = state.counts?.[p.id] ?? state.notes.filter((n) => n.page === p.id && n.status === "active").length;
      const b = document.createElement("button");
      b.type = "button";
      b.className = "nb-tab" + (curPage === p.id ? " on" : "");
      b.innerHTML = `<span>${p.icon} ${p.label}</span><span class="nb-cnt">${cnt}</span>`;
      b.onclick = () => {
        curPage = p.id;
        addPage = p.id;
        expandedId = -1;
        subMode = "";
        render();
      };
      tabs.appendChild(b);
    }
    root.appendChild(tabs);

    // 2. Top Toolbar (Privacy note + Archive toggle + Manual Add)
    const bar = document.createElement("div");
    bar.className = "nb-bar";
    const sub = document.createElement("span");
    sub.className = "nb-sub-note";
    sub.textContent = "🔒 仅存本机私密，不进串门名片 · 日期可留空";
    const acts = document.createElement("div");
    acts.className = "nb-bar-acts";

    const archBtn = document.createElement("button");
    archBtn.type = "button";
    archBtn.className = "nb-chip-btn" + (showArchived ? " on" : "");
    const archivedCount = state.notes.filter((n) => n.page === curPage && n.status !== "active").length;
    archBtn.textContent = showArchived ? "隐藏归档" : `归档 (${archivedCount})`;
    archBtn.onclick = () => { showArchived = !showArchived; render(); };

    const addBtn = document.createElement("button");
    addBtn.type = "button";
    addBtn.className = "nb-chip-btn pri";
    addBtn.textContent = addOpen ? "收起输入" : "＋ 添一笔";
    addBtn.onclick = () => { addOpen = !addOpen; addPage = curPage; render(); };

    acts.append(archBtn, addBtn);
    bar.append(sub, acts);
    root.appendChild(bar);

    // 3. Inline Manual Add Panel
    if (addOpen) {
      const box = document.createElement("div");
      box.className = "nb-add-box";

      const pPick = document.createElement("div");
      pPick.className = "nb-page-pick";
      for (const p of PAGE_TABS) {
        const pb = document.createElement("button");
        pb.type = "button";
        pb.className = addPage === p.id ? "on" : "";
        pb.textContent = `${p.icon} ${p.label}`;
        pb.onclick = () => { addPage = p.id; render(); };
        pPick.appendChild(pb);
      }
      box.appendChild(pPick);

      const ta = document.createElement("textarea");
      ta.className = "nb-textarea";
      ta.placeholder = addPage === "her"
        ? "记下她想做的小事，比如：我想画一张鲸鱼书签"
        : addPage === "together"
        ? "写下你们约好的事，比如：周六一起给小鲸鱼取名字"
        : "只写一句话就行，比如：我想周末读完那本小说";
      box.appendChild(ta);

      const whenIn = document.createElement("input");
      whenIn.className = "nb-input";
      whenIn.type = "text";
      whenIn.placeholder = "可选时间（如：明天下午 / 周五 / 周末；留空则不自动问）";
      box.appendChild(whenIn);

      const btnRow = document.createElement("div");
      btnRow.className = "nb-acts";
      const saveBtn = document.createElement("button");
      saveBtn.type = "button";
      saveBtn.className = "nb-btn pri";
      saveBtn.textContent = "记进小本子";
      saveBtn.onclick = () => {
        const txt = ta.value.trim();
        if (!txt) { onToast("先写一句话再记下来吧"); return; }
        if (app?.addNote) {
          app.addNote(JSON.stringify({ page: addPage, text: txt, whenLabel: whenIn.value.trim() }));
        } else {
          state.notes.unshift({
            id: Date.now(), page: addPage, text: txt, detail: "", status: "active",
            source: "手写一笔", planId: "", pendingInvite: false, whenLabel: whenIn.value.trim(),
            askCount: 0, outcome: "", feeling: "", history: [{ at: Date.now(), kind: "created", text: `记下：${txt}` }],
            createdAt: Date.now(), updatedAt: Date.now(),
          });
          render();
        }
        curPage = addPage;
        addOpen = false;
        onToast("已经记到小本子里啦 🗒️");
      };
      const cancelBtn = document.createElement("button");
      cancelBtn.type = "button";
      cancelBtn.className = "nb-btn";
      cancelBtn.textContent = "取消";
      cancelBtn.onclick = () => { addOpen = false; render(); };
      btnRow.append(saveBtn, cancelBtn);
      box.appendChild(btnRow);
      root.appendChild(box);
    }

    // 4. Module 07 Sharing Choices & Module 06 Cross-Day Living Plans on '她想做的' page (100% offline!)
    if (curPage === "her") {
      // 4a. Pending / Reversible Sharing Choices ("她来找你分享，也请你拿主意")
      const shares = Array.isArray(state.shares) ? state.shares : [];
      if (shares.length) {
        for (const sh of shares) {
          if (sh.kind === "bookmark_ready_show") continue; // handled inline on bookmark plan card!
          const sc = document.createElement("div");
          sc.className = "nb-share-card";
          const answered = Boolean(sh.answeredOption);
          sc.innerHTML = `
            <div class="nb-plan-top">
              <b>${sh.title}</b>
              <span class="nb-pill ${answered ? "st-done" : "invite"}">${answered ? "已拿主意（可改回）" : "请你拿主意"}</span>
            </div>
            <div class="nb-plan-desc"></div>
          `;
          sc.querySelector(".nb-plan-desc").textContent = sh.prompt;
          const optsRow = document.createElement("div");
          optsRow.className = "nb-plan-btns";
          for (const opt of (sh.options || [])) {
            const b = document.createElement("button");
            b.type = "button";
            const isPicked = sh.answeredOption === opt.id;
            b.className = "nb-btn" + (isPicked ? " pri" : "");
            b.innerHTML = `${opt.swatch ? `<span class="nb-swatch" style="background:${opt.swatch}"></span>` : ""}${opt.label}${isPicked ? " ✓" : ""}`;
            b.onclick = () => {
              if (app?.answerShare) {
                app.answerShare(sh.id, opt.id);
              } else {
                sh.answeredOption = opt.id;
                render();
              }
              onToast(`已选「${opt.label}」，随时可以改回来 ✨`);
            };
            optsRow.appendChild(b);
          }
          sc.appendChild(optsRow);
          root.appendChild(sc);
        }
      }

      // 4b. Cross-Day Living Plans (6 plans: whale_bookmark, grow_flower, read_novel, practice_dance, knit_scarf, prep_gift)
      const livingPlans = Array.isArray(state.livingPlans) && state.livingPlans.length ? state.livingPlans : null;
      if (livingPlans) {
        const startedPlans = livingPlans.filter((p) => p.started);
        const unstartedPlans = livingPlans.filter((p) => !p.started);
        const grid = document.createElement("div");
        grid.className = "nb-plan-grid";

        for (const lp of startedPlans) {
          const card = document.createElement("div");
          card.className = "nb-plan-card";
          const statusLabel = lp.done
            ? "已完成 ✨"
            : lp.waitingForUser
            ? "画完啦 · 等你取名"
            : `${lp.stageTitle} (${lp.stage + 1}/${lp.totalStages})`;
          card.innerHTML = `
            <div class="nb-plan-top">
              <b>${lp.emoji} ${lp.title}${lp.colorName ? ` · ${lp.colorName}` : ""}</b>
              <span class="nb-pill ${lp.done ? "st-done" : lp.waitingForUser ? "invite" : "time"}">${statusLabel}</span>
            </div>
            <div class="nb-plan-desc"></div>
          `;
          card.querySelector(".nb-plan-desc").textContent = lp.stageSummary || "";

          const btns = document.createElement("div");
          btns.className = "nb-plan-btns";

          if (!lp.done && !lp.waitingForUser) {
            const stepBtn = document.createElement("button");
            stepBtn.type = "button";
            stepBtn.className = "nb-btn sage";
            stepBtn.textContent = "⏩ 推进一步（按本地时间也会自动推进）";
            stepBtn.onclick = () => {
              if (app?.advanceHerPlan) app.advanceHerPlan(lp.id);
              else {
                lp.stage = Math.min(lp.totalStages - 1, lp.stage + 1);
                render();
              }
              onToast(`${lp.emoji}「${lp.title}」向前推进了一步~`);
            };
            btns.appendChild(stepBtn);
          }

          if (lp.supportsColor) {
            const palette = lp.id === "knit_scarf"
              ? [["cream", "奶油白", "#F4E7D2"], ["caramel", "暖焦糖", "#C97E48"], ["mist_blue", "雾霾蓝", "#7EA6C9"]]
              : [["sky_blue", "浅蓝色", "#76B8EC"], ["star_purple", "星空紫", "#9B7FE8"], ["warm_coral", "暖珊瑚", "#EB8C72"]];
            for (const [cid, cname, chex] of palette) {
              const cb = document.createElement("button");
              cb.type = "button";
              cb.className = "nb-btn" + (lp.color === cid ? " pri" : "");
              cb.innerHTML = `<span class="nb-swatch" style="background:${chex}"></span>${cname}`;
              cb.onclick = () => {
                if (app?.setPlanColor) app.setPlanColor(lp.id, cid);
                else { lp.color = cid; lp.colorName = cname; lp.colorHex = chex; render(); }
                onToast(`已换成${cname}，书桌与笔记同步更新啦`);
              };
              btns.appendChild(cb);
            }
          }
          card.appendChild(btns);

          // Waiting for user naming (whale_bookmark stage 2)
          if (lp.id === "whale_bookmark" && lp.waitingForUser && !lp.customName) {
            const nameRow = document.createElement("div");
            nameRow.className = "nb-name-row";
            const nameIn = document.createElement("input");
            nameIn.type = "text";
            nameIn.className = "nb-input";
            nameIn.placeholder = "一起给小鲸鱼取个名字吧（如：蓝小鲸 / 浪花）";
            const okBtn = document.createElement("button");
            okBtn.type = "button";
            okBtn.className = "nb-btn pri";
            okBtn.textContent = "🔖 取名并珍藏";
            okBtn.onclick = () => {
              const nm = nameIn.value.trim();
              if (!nm) { onToast("先给小鲸鱼想一个名字吧~"); return; }
              if (app?.nameWhaleBookmark) app.nameWhaleBookmark(nm);
              else { lp.customName = nm; lp.done = true; lp.waitingForUser = false; render(); }
              onToast(`书签取名「${nm}」，已珍藏进小屋纪念品 🔖`);
            };
            nameRow.append(nameIn, okBtn);
            card.appendChild(nameRow);
          }
          grid.appendChild(card);
        }

        if (unstartedPlans.length) {
          const picker = document.createElement("div");
          picker.className = "nb-plan-card";
          picker.innerHTML = `<div class="nb-plan-top"><b>🌱 帮她挑一件小屋日常计划（6 项可选 · 离线推进）</b></div>`;
          const mini = document.createElement("div");
          mini.className = "nb-mini-plans";
          for (const up of unstartedPlans) {
            const b = document.createElement("button");
            b.type = "button";
            b.className = "nb-btn sage";
            b.textContent = `+ ${up.emoji} ${up.title}`;
            b.onclick = () => {
              if (app?.startHerPlan) app.startHerPlan(up.id);
              else { up.started = true; up.stage = 0; render(); }
              onToast(`她把「${up.title}」记进小本子开始做啦 ${up.emoji}`);
            };
            mini.appendChild(b);
          }
          picker.appendChild(mini);
          grid.appendChild(picker);
        }
        root.appendChild(grid);
      } else if (Array.isArray(state.plans) && state.plans.length) {
        for (const plan of state.plans) {
          const card = document.createElement("div");
          card.className = "nb-plan-card";
          const top = document.createElement("div");
          top.className = "nb-plan-top";
          top.innerHTML = `<b>${plan.emoji} 小屋计划 · ${plan.title}</b><span class="nb-pill ${plan.started ? "time" : ""}">${plan.done ? "已完成" : plan.started ? "进行中" : "离线可开始"}</span>`;
          const desc = document.createElement("div");
          desc.className = "nb-plan-desc";
          desc.textContent = `「${plan.noteText}」${plan.detail ? " " + plan.detail : ""}`;
          const btns = document.createElement("div");
          btns.className = "nb-plan-btns";
          if (!plan.started) {
            const startBtn = document.createElement("button");
            startBtn.type = "button";
            startBtn.className = "nb-btn sage";
            startBtn.textContent = `🎨 让她开始「${plan.title}」`;
            startBtn.onclick = () => {
              if (app?.startHerPlan) app.startHerPlan(plan.id);
              onToast(`她把「${plan.title}」写进小本子啦 🐋`);
            };
            btns.appendChild(startBtn);
          }
          card.append(top, desc, btns);
          root.appendChild(card);
        }
      }
    }

    // 5. Notes List for current page
    const list = document.createElement("div");
    list.className = "nb-list";
    const rows = state.notes.filter((n) => n.page === curPage && (showArchived || n.status === "active"));

    if (!rows.length) {
      const meta = PAGE_TABS.find((p) => p.id === curPage) || PAGE_TABS[0];
      const empty = document.createElement("div");
      empty.className = "nb-empty";
      empty.innerHTML = meta.empty;
      list.appendChild(empty);
    } else {
      for (const n of rows) {
        const isOpen = expandedId === n.id;
        const card = document.createElement("article");
        card.className = "nb-card" +
          (n.status === "paused" ? " is-paused" : "") +
          (n.status === "done" ? " is-done" : "") +
          (n.status === "dropped" ? " is-dropped" : "") +
          (n.pendingInvite ? " is-invite" : "");

        const head = document.createElement("div");
        head.className = "nb-card-head";
        const pTxt = document.createElement("p");
        pTxt.className = "nb-card-text";
        pTxt.textContent = n.text;
        const chev = document.createElement("span");
        chev.style.cssText = "font-size:11px;color:var(--muted,var(--soft,#8a7b6c));flex:0 0 auto;padding-top:2px;";
        chev.textContent = isOpen ? "收起 ▲" : "展开 ▼";
        head.append(pTxt, chev);
        head.onclick = () => {
          expandedId = isOpen ? -1 : n.id;
          subMode = "";
          render();
        };
        card.appendChild(head);

        if (n.detail) {
          const det = document.createElement("div");
          det.className = "nb-card-detail";
          det.textContent = n.detail;
          card.appendChild(det);
        }

        const meta = document.createElement("div");
        meta.className = "nb-meta";
        const addPill = (txt, cls = "") => {
          const s = document.createElement("span");
          s.className = `nb-pill ${cls}`;
          s.textContent = txt;
          meta.appendChild(s);
        };
        if (n.pendingInvite && n.status === "active") addPill("💌 她提议 · 等你点头", "invite");
        if (n.whenLabel) addPill(`🕒 ${n.whenLabel}`, "time");
        if (n.status !== "active") {
          const sm = STATUS_META[n.status] || STATUS_META.paused;
          addPill(sm.label, sm.cls);
        }
        if (n.askCount > 0 && n.status === "active") addPill("已轻轻问过一次");
        const prov = document.createElement("span");
        prov.style.marginLeft = "auto";
        prov.textContent = `${fmtNoteTime(n.createdAt)} · ${n.source || "聊天时"}`;
        meta.appendChild(prov);
        card.appendChild(meta);

        if (n.outcome || n.feeling) {
          const oc = document.createElement("div");
          oc.className = "nb-outcome";
          oc.textContent = `✨ ${n.outcome || "已完成"}${n.feeling ? `（感受：${n.feeling}）` : ""}`;
          card.appendChild(oc);
        }

        // Quick 1-tap accept button visible right on pending invite card even before expanding!
        if (n.pendingInvite && n.status === "active" && !isOpen) {
          const qRow = document.createElement("div");
          qRow.className = "nb-acts";
          const accBtn = document.createElement("button");
          accBtn.type = "button";
          accBtn.className = "nb-btn pri";
          accBtn.textContent = "🤝 答应约好（翻到「一起约好的」）";
          accBtn.onclick = (ev) => {
            ev.stopPropagation();
            if (app?.updateNote) {
              app.updateNote(JSON.stringify({ id: n.id, acceptInvite: true }));
            } else {
              n.page = "together"; n.pendingInvite = false; n.detail = "";
              render();
            }
            curPage = "together";
            onToast("答应啦！已翻到「一起约好的」那一页 🤝");
          };
          qRow.appendChild(accBtn);
          card.appendChild(qRow);
        }

        if (isOpen) {
          const exp = document.createElement("div");
          exp.className = "nb-expand";

          const aRow = document.createElement("div");
          aRow.className = "nb-acts";
          const mkBtn = (label, cls, fn) => {
            const b = document.createElement("button");
            b.type = "button";
            b.className = `nb-btn ${cls}`;
            b.textContent = label;
            b.onclick = fn;
            aRow.appendChild(b);
          };

          if (n.pendingInvite && n.status === "active") {
            mkBtn("🤝 答应约好", "pri", () => {
              app?.updateNote?.(JSON.stringify({ id: n.id, acceptInvite: true }));
              curPage = "together";
              expandedId = -1;
              onToast("已翻到「一起约好的」 🤝");
            });
          }
          mkBtn("✏️ 改写", "", () => { subMode = subMode === "edit" ? "" : "edit"; render(); });
          mkBtn("📑 换页", "", () => { subMode = subMode === "move" ? "" : "move"; render(); });
          mkBtn("📅 改期", "", () => { subMode = subMode === "reschedule" ? "" : "reschedule"; render(); });
          if (n.status === "active") {
            mkBtn("⏸️ 暂放", "", () => {
              app?.updateNote?.(JSON.stringify({ id: n.id, status: "paused", historyEntry: "手动先暂放，等你再提" }));
              onToast("先暂放好啦，等你再提起");
            });
            mkBtn("✅ 完成", "sage", () => { subMode = subMode === "done" ? "" : "done"; render(); });
            mkBtn("🫧 后来没去", "", () => {
              app?.updateNote?.(JSON.stringify({ id: n.id, status: "dropped", historyEntry: "后来没去了，安心放下" }));
              onToast("已经放下这件事，不会再追问啦");
            });
          } else {
            mkBtn("▶️ 继续惦记", "pri", () => {
              app?.updateNote?.(JSON.stringify({ id: n.id, status: "active", resetAskState: true }));
              onToast("重新拿回当前页啦");
            });
          }
          mkBtn("🗑️ 删除", "danger", () => {
            app?.deleteNote?.(n.id);
            expandedId = -1;
            onToast("已删掉这条小笔记（以后整理聊天也不会抄回来）");
          });
          exp.appendChild(aRow);

          // Inline Sub-Forms
          if (subMode === "edit") {
            const sf = document.createElement("div");
            sf.className = "nb-subform";
            const et = document.createElement("textarea");
            et.className = "nb-textarea";
            et.value = n.text;
            const ew = document.createElement("input");
            ew.className = "nb-input";
            ew.value = n.whenLabel || "";
            ew.placeholder = "可选时间（留空则清空提醒时间）";
            const row = document.createElement("div");
            row.className = "nb-acts";
            const ok = document.createElement("button");
            ok.type = "button"; ok.className = "nb-btn pri"; ok.textContent = "保存改写";
            ok.onclick = () => {
              const t = et.value.trim();
              if (!t) return;
              app?.updateNote?.(JSON.stringify({ id: n.id, text: t, whenLabel: ew.value.trim() }));
              subMode = "";
              onToast("已保存你的改写（手动修改优先保留）");
            };
            row.appendChild(ok);
            sf.append(et, ew, row);
            exp.appendChild(sf);
          } else if (subMode === "move") {
            const sf = document.createElement("div");
            sf.className = "nb-subform";
            const row = document.createElement("div");
            row.className = "nb-page-pick";
            for (const p of PAGE_TABS) {
              const pb = document.createElement("button");
              pb.type = "button";
              pb.className = n.page === p.id ? "on" : "";
              pb.textContent = `${p.icon} ${p.label}`;
              pb.onclick = () => {
                if (p.id !== n.page) {
                  app?.updateNote?.(JSON.stringify({ id: n.id, page: p.id }));
                  curPage = p.id;
                  onToast(`已换到「${p.label}」那一页`);
                }
                subMode = "";
              };
              row.appendChild(pb);
            }
            sf.appendChild(row);
            exp.appendChild(sf);
          } else if (subMode === "reschedule") {
            const sf = document.createElement("div");
            sf.className = "nb-subform";
            const chips = document.createElement("div");
            chips.className = "nb-acts";
            for (const preset of RESCHEDULE_PRESETS) {
              const cb = document.createElement("button");
              cb.type = "button";
              cb.className = "nb-btn";
              cb.textContent = preset;
              cb.onclick = () => {
                if (preset === "清空时间") {
                  app?.updateNote?.(JSON.stringify({ id: n.id, clearSchedule: true }));
                  onToast("已清空时间，只留作念头不催问");
                } else {
                  app?.updateNote?.(JSON.stringify({ id: n.id, status: "active", whenLabel: preset, resetAskState: true }));
                  onToast(`原条目已改期到「${preset}」`);
                }
                subMode = "";
              };
              chips.appendChild(cb);
            }
            sf.appendChild(chips);
            exp.appendChild(sf);
          } else if (subMode === "done") {
            const sf = document.createElement("div");
            sf.className = "nb-subform";
            const outIn = document.createElement("input");
            outIn.className = "nb-input";
            outIn.value = n.outcome || "";
            outIn.placeholder = "结果怎么样？（可选，如：演示过了，很顺利）";
            const feelIn = document.createElement("input");
            feelIn.className = "nb-input";
            feelIn.value = n.feeling || "";
            feelIn.placeholder = "当时感受？（可选，如：松了口气 / 很开心）";
            const row = document.createElement("div");
            row.className = "nb-acts";
            const ok = document.createElement("button");
            ok.type = "button"; ok.className = "nb-btn sage"; ok.textContent = "✅ 记下完成";
            ok.onclick = () => {
              app?.updateNote?.(JSON.stringify({
                id: n.id,
                status: "done",
                outcome: outIn.value.trim(),
                feeling: feelIn.value.trim(),
              }));
              subMode = "";
              onToast("太棒啦，已记下你的真实结果 ✨");
            };
            row.appendChild(ok);
            sf.append(outIn, feelIn, row);
            exp.appendChild(sf);
          }

          // Before/after progress timeline
          const hist = Array.isArray(n.history) ? n.history : [];
          if (hist.length) {
            const ul = document.createElement("ul");
            ul.className = "nb-hist";
            for (const h of hist.slice().reverse()) {
              const li = document.createElement("li");
              li.textContent = `${fmtNoteTime(h.at)} · ${h.text}`;
              ul.appendChild(li);
            }
            exp.appendChild(ul);
          }

          card.appendChild(exp);
        }

        list.appendChild(card);
      }
    }

    root.appendChild(list);
    container.appendChild(root);
  }

  render();
  return {
    setData,
    reload,
    openNoteById,
    setPage: (p) => { curPage = p; render(); },
    getState: () => state,
  };
}
