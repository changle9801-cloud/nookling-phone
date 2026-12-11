// Live interactive 3D preview stage inside Settings -> Character & Style tab.
// Lazily initializes WebGL ONLY when the Character tab is opened, pauses completely when hidden,
// supports 360-degree touch turntable spinning, tap-to-react, pose switching, happy-eye toggle,
// and instant Figurine <-> Wax Crayon art-style comparison with clean GPU resource disposal.

import * as THREE from "three";
import { Her, HEIGHT, blobShadow, drawLoop, resolveRenderStyle, getStyleMeta } from "./her.js";

const MODEL_NAMES = {
  her_v2: "Claude 暖橘书卷",
  gemini_cat: "Gemini 星耀猫娘",
  qwen_goth: "Qwen 哥特双马尾",
  deepseek_whale: "DeepSeek 深海鲸尾",
  gpt_dragon: "GPT 薄荷小龙娘",
  home_claude: "Claude 向日葵",
  home_codex: "Codex 小熊帽",
  home_codex_dragon: "Codex 白龙",
  home_grok: "Grok 银发猫帽",
  home_grok_blonde: "Grok 金发",
  home_deepseek: "DeepSeek 鲸鱼帽",
};

const TAP_CLIPS = ["greet_01", "heart_short", "cheer_short", "laugh_short", "clap_short", "greet_04", "swagger"];
const LOOP_POSES = new Set(["idle", "walk", "sit"]);

const stageEl = document.getElementById("model-preview-stage");
const canvasHost = document.getElementById("model-preview-canvas");
const badgeEl = document.getElementById("preview-style-badge");
const zoomBtnEl = document.getElementById("preview-zoom-btn");
const spinHintEl = document.getElementById("preview-spin-hint");
const loadingEl = document.getElementById("preview-loading");
const posesBar = document.getElementById("preview-poses");

let active = false;
let initialized = false;
let renderer = null;
let scene = null;
let camera = null;
let loop = null;
let holder = null;
let shadowMesh = null;
let currentHer = null;
let resizeObs = null;

let curModel = "her_v2";
let curStyle = "figurine";
let curAccessories = [];
let loadedKey = "";
let loadingKey = "";
let loadToken = 0;

let curPose = "idle";
let happyOn = false;
let tapIdx = 0;

// Camera zoom preset ("full" | "head") smoothly interpolated in the render loop
let camMode = "full";
let curCamY = HEIGHT * 0.56;
let curCamZ = 3.62;
let curLookY = HEIGHT * 0.50;

function targetCamParams() {
  if (camMode === "head") {
    return { y: HEIGHT * 0.78, z: 1.98, lookY: HEIGHT * 0.76 };
  }
  const hasTall = curAccessories.includes("umbrella_pastel") || curAccessories.includes("halo_angel");
  if (hasTall) {
    return { y: HEIGHT * 0.62, z: 4.24, lookY: HEIGHT * 0.56 };
  }
  return { y: HEIGHT * 0.56, z: 3.62, lookY: HEIGHT * 0.50 };
}

function applyCamImmediate() {
  const t = targetCamParams();
  curCamY = t.y;
  curCamZ = t.z;
  curLookY = t.lookY;
  if (camera) {
    camera.position.set(0, curCamY, curCamZ);
    camera.lookAt(0, curLookY, 0);
  }
}

// Turntable rotation state (radians around Y)
let yaw = 0.08;
let yawVel = 0;
let targetYaw = null;
let autoReturnTimer = 0;
let dragPointerId = null;
let dragStartX = 0;
let dragStartY = 0;
let dragLastX = 0;
let dragMode = ""; // "" | "spin" | "scroll"
let dragMoved = false;

function disposeObject(root) {
  if (!root) return;
  const mats = new Set();
  const geos = new Set();
  root.traverse((o) => {
    if (o.geometry) geos.add(o.geometry);
    if (o.material) {
      if (Array.isArray(o.material)) o.material.forEach((m) => mats.add(m));
      else mats.add(o.material);
    }
  });
  for (const g of geos) g.dispose?.();
  for (const m of mats) {
    for (const k of ["map", "normalMap", "roughnessMap", "metalnessMap", "emissiveMap", "aoMap"]) {
      m[k]?.dispose?.();
    }
    m.dispose?.();
  }
  renderer?.renderLists?.dispose?.();
}

function updateBadgeAndChips() {
  if (badgeEl) {
    const mName = MODEL_NAMES[curModel] || MODEL_NAMES.her_v2;
    const sm = getStyleMeta(curStyle);
    badgeEl.textContent = `${sm.emoji} ${sm.name} · ${mName}`;
  }
  if (stageEl) {
    stageEl.dataset.style = curStyle;
  }
  if (posesBar) {
    for (const b of posesBar.querySelectorAll("button[data-pose]")) {
      b.classList.toggle("on", b.dataset.pose === curPose);
    }
    const hb = posesBar.querySelector("button[data-eye='happy']");
    if (hb) hb.classList.toggle("on", happyOn);
  }
  if (spinHintEl) {
    const offCenter = Math.abs(((yaw + Math.PI) % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2) - Math.PI) > 0.25;
    spinHintEl.textContent = offCenter ? "↺ 回正视角" : "↔ 滑转 360°";
  }
  if (zoomBtnEl) {
    zoomBtnEl.textContent = camMode === "head" ? "🧍 全身" : "🔍 特写";
    zoomBtnEl.classList.toggle("on", camMode === "head");
  }
}

function setLoading(show, text = "加载 3D 预览…") {
  if (!loadingEl) return;
  if (show) loadingEl.textContent = text;
  loadingEl.classList.toggle("show", !!show);
}

function applyPoseToHer(her, poseName, { fade = 0.2 } = {}) {
  if (!her) return;
  const isLoop = LOOP_POSES.has(poseName);
  const clip = her.has(poseName) ? poseName : "idle";
  her.play(clip, {
    once: !isLoop,
    fade,
    onEnd: !isLoop
      ? () => {
          if (currentHer === her && curPose === poseName) {
            curPose = "idle";
            her.play("idle", { once: false, fade: 0.25 });
            updateBadgeAndChips();
          }
        }
      : null,
  });
  // Slight camera elevation tweak when sitting so she stays nicely centered
  if (holder) {
    holder.position.y = clip === "sit" ? 0.14 : 0;
  }
}

function sizeRenderer() {
  if (!renderer || !camera || !canvasHost) return;
  const w = Math.max(160, canvasHost.clientWidth || 320);
  const h = Math.max(160, canvasHost.clientHeight || 200);
  const isPx = curStyle === "pixel";
  const pr = isPx ? Math.max(0.32, Math.min(0.56, 86 / h)) : Math.min(window.devicePixelRatio || 1, 2);
  renderer.setPixelRatio(pr);
  renderer.setSize(w, h, false);
  renderer.domElement.style.imageRendering = isPx ? "pixelated" : "auto";
  camera.aspect = w / h;
  camera.updateProjectionMatrix();
}

function initWebGL() {
  if (initialized || !canvasHost) return;
  initialized = true;

  renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, powerPreference: "default" });
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.setClearColor(0x000000, 0);
  renderer.domElement.className = "preview-gl";
  canvasHost.appendChild(renderer.domElement);

  scene = new THREE.Scene();
  scene.add(new THREE.HemisphereLight("#fff9f0", "#baa184", 1.85));
  const key = new THREE.DirectionalLight("#fff4e3", 1.85);
  key.position.set(1.6, 3.2, 4.0);
  scene.add(key);
  const rim = new THREE.DirectionalLight("#dceaff", 0.58);
  rim.position.set(-2.2, 2.2, -2.6);
  scene.add(rim);

  holder = new THREE.Group();
  scene.add(holder);

  shadowMesh = blobShadow(0.36, 0.20);
  shadowMesh.position.y = 0.004;
  holder.add(shadowMesh);

  camera = new THREE.PerspectiveCamera(27, 1.25, 0.05, 40);
  camera.position.set(0, HEIGHT * 0.56, 3.62);
  camera.lookAt(0, HEIGHT * 0.50, 0);

  sizeRenderer();
  if (typeof ResizeObserver !== "undefined") {
    resizeObs = new ResizeObserver(() => sizeRenderer());
    resizeObs.observe(canvasHost);
  }

  wireInteractions();

  loop = drawLoop((dt) => {
    if (!active || !renderer || !scene || !camera) return;

    // Smooth turntable physics
    if (dragMode !== "spin") {
      if (targetYaw !== null) {
        const diff = targetYaw - yaw;
        yaw += diff * Math.min(1, dt * 10);
        yawVel = diff * 2.2;
        if (Math.abs(diff) < 0.004) {
          yaw = targetYaw;
          yawVel = 0;
          targetYaw = null;
        }
      } else {
        yaw += yawVel * dt;
        yawVel *= Math.exp(-5.5 * dt);
        if (Math.abs(yawVel) < 0.005) yawVel = 0;
      }
    }

    if (holder) {
      holder.rotation.y = yaw;
    }

    // Smoothly glide camera between full-body and head close-up framing
    const camGoal = targetCamParams();
    const camK = Math.min(1, dt * 8.5);
    curCamY += (camGoal.y - curCamY) * camK;
    curCamZ += (camGoal.z - curCamZ) * camK;
    curLookY += (camGoal.lookY - curLookY) * camK;
    camera.position.set(0, curCamY, curCamZ);
    camera.lookAt(0, curLookY, 0);

    if (currentHer) {
      const spinWind = THREE.MathUtils.clamp(-yawVel * 0.35, -1.15, 1.15);
      currentHer.setOverlay({
        moveX: spinWind,
        moveY: 0,
        headYaw: 0,
        headPitch: 0,
        headRoll: spinWind * 0.04,
        eyeMode: happyOn ? "happy" : "auto",
        tailSpeed: curPose === "walk" ? 1.45 : happyOn ? 1.65 : 1.0,
        tailAmp: happyOn ? 1.3 : 1.0,
      });
      currentHer.update(dt);
    }

    if (autoReturnTimer > 0) {
      autoReturnTimer = Math.max(0, autoReturnTimer - dt);
    }
    updateBadgeAndChips();
    renderer.render(scene, camera);
  }, () => 24);
}

function wireInteractions() {
  if (!canvasHost) return;

  canvasHost.addEventListener("pointerdown", (e) => {
    if (e.button !== 0 && e.pointerType === "mouse") return;
    dragPointerId = e.pointerId;
    dragStartX = dragLastX = e.clientX;
    dragStartY = e.clientY;
    dragMode = "";
    dragMoved = false;
    targetYaw = null;
    yawVel = 0;
  });

  canvasHost.addEventListener("pointermove", (e) => {
    if (dragPointerId !== e.pointerId) return;
    const dxTotal = e.clientX - dragStartX;
    const dyTotal = e.clientY - dragStartY;
    if (!dragMode) {
      if (Math.hypot(dxTotal, dyTotal) < 6) return;
      if (Math.abs(dxTotal) >= Math.abs(dyTotal) * 0.85) {
        dragMode = "spin";
        try { canvasHost.setPointerCapture(e.pointerId); } catch {}
      } else {
        dragMode = "scroll";
        return;
      }
    }
    if (dragMode !== "spin") return;
    dragMoved = true;
    const dx = e.clientX - dragLastX;
    dragLastX = e.clientX;
    yaw += dx * 0.0135;
    yawVel = THREE.MathUtils.clamp(dx * 0.45, -7, 7);
    e.preventDefault();
  });

  const endDrag = (e) => {
    if (dragPointerId !== e.pointerId) return;
    const wasTap = !dragMoved && dragMode !== "scroll";
    dragPointerId = null;
    dragMode = "";
    if (wasTap && currentHer) {
      const nextClip = TAP_CLIPS[tapIdx % TAP_CLIPS.length];
      tapIdx += 1;
      curPose = nextClip;
      applyPoseToHer(currentHer, nextClip, { fade: 0.16 });
      currentHer.triggerHappyEyes?.(1800);
      updateBadgeAndChips();
    }
  };
  canvasHost.addEventListener("pointerup", endDrag);
  canvasHost.addEventListener("pointercancel", endDrag);

  spinHintEl?.addEventListener("click", (e) => {
    e.stopPropagation();
    // Normalize current yaw near 0 before smoothly easing back to front-facing
    yaw = ((yaw + Math.PI) % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2) - Math.PI;
    targetYaw = 0.08;
    yawVel = 0;
  });

  zoomBtnEl?.addEventListener("click", (e) => {
    e.stopPropagation();
    camMode = camMode === "head" ? "full" : "head";
    updateBadgeAndChips();
  });

  posesBar?.addEventListener("click", (e) => {
    const btn = e.target.closest("button");
    if (!btn) return;
    if (btn.dataset.eye === "happy") {
      happyOn = !happyOn;
      updateBadgeAndChips();
      return;
    }
    const p = btn.dataset.pose;
    if (!p) return;
    curPose = p;
    if (currentHer) applyPoseToHer(currentHer, p, { fade: 0.18 });
    updateBadgeAndChips();
  });
}

async function ensureLoaded({ playGreet = false } = {}) {
  if (!active) return;
  initWebGL();
  sizeRenderer();

  const key = `${curModel}|${curStyle}`;
  if (key === loadedKey && currentHer) {
    if (playGreet) {
      curPose = "greet_01";
      applyPoseToHer(currentHer, "greet_01", { fade: 0.15 });
    }
    updateBadgeAndChips();
    return;
  }
  if (key === loadingKey) {
    updateBadgeAndChips();
    return;
  }

  loadingKey = key;
  const token = ++loadToken;
  const sm = getStyleMeta(curStyle);
  const showDelay = setTimeout(() => {
    if (token === loadToken) setLoading(true, `切换${sm.name}画风…`);
  }, 110);

  try {
    const nextHer = await Her.load({ shadows: false, model: curModel, style: curStyle, accessories: curAccessories });
    clearTimeout(showDelay);
    if (token !== loadToken) {
      disposeObject(nextHer.root);
      return;
    }

    if (currentHer) {
      holder.remove(currentHer.root);
      disposeObject(currentHer.root);
      currentHer = null;
    }

    currentHer = nextHer;
    loadedKey = key;
    loadingKey = "";
    holder.add(currentHer.root);
    // Re-apply latest accessories in case Kotlin pushState() or a fast user tap updated them mid-load!
    currentHer.setAccessories(curAccessories);

    if (playGreet) {
      curPose = "greet_01";
      yaw = ((yaw + Math.PI) % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2) - Math.PI;
      targetYaw = 0.08;
    }
    applyPoseToHer(currentHer, curPose, { fade: 0 });
    // Advance two tiny steps so initial frame is already in exact pose (never Rest T/A-pose flash!)
    currentHer.update(0.016);
    currentHer.update(0.016);
    setLoading(false);
    updateBadgeAndChips();
    if (renderer && scene && camera) renderer.render(scene, camera);
  } catch (err) {
    clearTimeout(showDelay);
    if (token === loadToken) {
      loadingKey = "";
      setLoading(true, "预览加载失败，请重试");
      console.error("[ModelPreview]", err);
    }
  }
}

window.nooklingModelPreview = {
  setActive(visible) {
    const next = !!visible;
    active = next;
    if (next) {
      initWebGL();
      sizeRenderer();
      loop?.setAwake(true);
      ensureLoaded({ playGreet: false });
    } else {
      loop?.setAwake(false);
    }
  },
  sync(modelId, renderStyle, { playGreet = false, accessories = null } = {}) {
    const nextModel = modelId || "her_v2";
    const nextStyle = resolveRenderStyle(renderStyle);
    const modelChanged = nextModel !== curModel;
    curModel = nextModel;
    curStyle = nextStyle;
    if (Array.isArray(accessories)) {
      curAccessories = accessories.slice();
      currentHer?.setAccessories?.(curAccessories);
    }
    updateBadgeAndChips();
    if (active) {
      sizeRenderer();
      ensureLoaded({ playGreet: playGreet || modelChanged });
    }
  },
  setAccessories(accessories = []) {
    curAccessories = Array.isArray(accessories) ? accessories.slice() : [];
    if (currentHer) {
      currentHer.setAccessories(curAccessories);
      currentHer.triggerHappyEyes?.(1600);
      currentHer.update(0.016);
      if (renderer && scene && camera) renderer.render(scene, camera);
    }
  },
  setCameraMode(mode, { immediate = false } = {}) {
    camMode = mode === "head" ? "head" : "full";
    if (immediate) applyCamImmediate();
    updateBadgeAndChips();
    if (immediate && renderer && scene && camera) renderer.render(scene, camera);
  },
  getCameraMode() {
    return camMode;
  },
  forceResize() {
    sizeRenderer();
    if (renderer && scene && camera) renderer.render(scene, camera);
  },
  setPose(poseName) {
    curPose = poseName || "idle";
    if (currentHer) applyPoseToHer(currentHer, curPose, { fade: 0.16 });
    updateBadgeAndChips();
  },
  setHappy(on) {
    happyOn = !!on;
    updateBadgeAndChips();
  },
};

// Pick up any initial model/style/tab state pushed by settings.js before module load completed
const pending = window.__nooklingPreviewPending;
if (pending) {
  curModel = pending.model || curModel;
  curStyle = resolveRenderStyle(pending.style);
  if (Array.isArray(pending.accessories)) curAccessories = pending.accessories.slice();
  updateBadgeAndChips();
  if (pending.active) {
    window.nooklingModelPreview.setActive(true);
  }
} else {
  updateBadgeAndChips();
  const cardPane = document.getElementById("pane-card");
  if (cardPane && cardPane.classList.contains("on")) {
    window.nooklingModelPreview.setActive(true);
  }
}
