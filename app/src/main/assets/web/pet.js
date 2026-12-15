// Tight-fitting 3D floating companion canvas:
// - Window now hugs ONLY her body (no giant invisible hitbox blocking desktop icons!).
// - Action orbs (👁️/💬/🫧/🏠/✕) and speech bubbles live in their own unclipped native Android overlay.
// - Soap bubbles float way up across the screen in their own click-through native BubbleOverlay!
// - Strictly one-shot actions (no looping trip/fall!), directional left/right/up/down drag dangling physics,
//   and smooth bone-driven edge peeking with left-right head scanning.

import * as THREE from "three";
import { Her, HEIGHT, blobShadow, drawLoop, app, resolveRenderStyle } from "./her.js";

// Frames a second. 12 made her idle breathing look like stop-motion; standing she now gets 22, and only a sitting or
// sleeping her (who barely moves) drops to 10.
const FAST = 30, IDLE = 22, RESTING = 10;
const AWAKE_FOR = 6000;

const stage = document.getElementById("stage");
const fxCanvas = document.getElementById("fx");
const fx = fxCanvas.getContext("2d");
const rand = (a, b) => a + Math.random() * (b - a);
const pick = (list) => list[Math.floor(Math.random() * list.length)];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// Pick from a list of clips she has, never one of the last three she played.
const recent = [];
function fresh(list) {
  const have = list.filter((c) => her?.has(c));
  if (!have.length) return "idle";
  const pool = have.filter((c) => !recent.includes(c));
  const c = pick(pool.length ? pool : have);
  recent.push(c);
  if (recent.length > 3) recent.shift();
  return c;
}

// Small things she does now and then while standing about (3–4 s each), and bigger ones less often.
const MICRO = ["relax_shift", "relax_shift2", "look_a", "look_b", "wait", "stretch_a"];
const BIG = ["stretch_yawn", "stretch_b", "stretch_c", "sing_short", "clap_short", "cheer_short", "heart_short",
  // from the computer home: two more songs, a little spell, a bow, a swagger, a round of a game, a phone call
  "sing_short3", "sing_short4", "cast_a_spell", "bow", "swagger", "game_short", "call_short"];

// ---- Mood (set by the app: window.nookling.setMood) ----
// How she holds her head and turns her body (added on top of the idle look-about), how fast her clips play, which
// small things she does on her own and how often she does the big ones or goes for a stroll.
const MOODS = {
  calm:      { yaw: 0,     pitch: 0,     roll: 0,     turn: 0,     speed: 1.0,  glance: 1.0, big: 1.0, stroll: 1.0,
               micro: MICRO },
  happy:     { yaw: 0,     pitch: -0.05, roll: 0.04,  turn: 0,     speed: 1.1,  glance: 1.1, big: 0.6, stroll: 0.8,
               micro: [...MICRO, "laugh_short", "laugh_short2", "heart_short", "agree"], hop: 0.35 },
  excited:   { yaw: 0,     pitch: -0.07, roll: 0,     turn: 0,     speed: 1.15, glance: 1.4, big: 0.45, stroll: 0.7,
               micro: ["look_a", "look_b", "clap_short", "cheer_short", "laugh_short", "swagger", "greet_04"], hop: 0.5 },
  shy:       { yaw: -0.12, pitch: 0.12,  roll: 0.13,  turn: -0.22, speed: 0.95, glance: 0.6, big: 1.8, stroll: 1.5,
               micro: ["relax_shift", "relax_shift2", "look_b", "wait"] },
  sleepy:    { yaw: 0,     pitch: 0.12,  roll: 0.09,  turn: 0,     speed: 0.85, glance: 0.5, big: 2.5, stroll: 2.2,
               micro: ["stretch_yawn", "stretch_a", "relax_shift", "relax_shift2", "wait"], doze: true },
  sulky:     { yaw: 0.2,   pitch: 0.1,   roll: -0.05, turn: 0.38,  speed: 0.95, glance: 0.5, big: 2.2, stroll: 1.6,
               micro: ["relax_shift", "relax_shift2", "look_b", "complain_short", "complain_short2", "angry_02"] },
  surprised: { yaw: 0,     pitch: -0.08, roll: 0,     turn: 0,     speed: 1.05, glance: 1.5, big: 1.5, stroll: 1.5,
               micro: ["look_a", "look_b", "afraid", "scared_02"] },
  sad:       { yaw: 0.05,  pitch: 0.18,  roll: 0.06,  turn: 0.12,  speed: 0.85, glance: 0.4, big: 2.5, stroll: 2.0,
               micro: ["relax_shift", "relax_shift2", "wait", "cry_short", "sob"] },
  cozy:      { yaw: 0,     pitch: 0.02,  roll: 0.03,  turn: 0,     speed: 0.92, glance: 0.65, big: 1.8, stroll: 1.5,
               micro: ["relax_shift", "relax_shift2", "look_a", "look_b", "wait"] },
};
let mood = "calm";
let energy = 0.7; // 0..1, from the time of day
let moodTurn = 0; // her body turned away (sulky) or a little aside (shy), eased in the main loop
let emphasisUntil = 0; // for a few seconds after she says something, the mood pose is stronger
let talkStart = 0, talkUntil = 0; // nodding along while her bubble is up
const M = () => MOODS[mood] || MOODS.calm;

// ---- Three.js stage (tight body framing!) ----

const isPixelStyle = resolveRenderStyle() === "pixel";
const renderer = new THREE.WebGLRenderer({ antialias: !isPixelStyle, alpha: true, premultipliedAlpha: true });
renderer.setPixelRatio(isPixelStyle ? 0.5 : Math.min(window.devicePixelRatio, 2));
renderer.setClearColor(0x000000, 0);
renderer.outputColorSpace = THREE.SRGBColorSpace;
if (isPixelStyle) renderer.domElement.style.imageRendering = "pixelated";
stage.append(renderer.domElement);

const scene = new THREE.Scene();
scene.add(new THREE.HemisphereLight("#fff8ee", "#b59a7c", 1.85));
const key = new THREE.DirectionalLight("#fff3e0", 1.85);
key.position.set(1.5, 3.2, 4.2);
scene.add(key);

const shadow = blobShadow(0.36, 0.26);
scene.add(shadow);

const holder = new THREE.Group();
scene.add(holder);

const camera = new THREE.PerspectiveCamera(28, 1, 0.1, 50);
let viewW = 142, viewH = 170;
let camZoom = 1, camZoomGoal = 1;
const _camLook = new THREE.Vector3(0, HEIGHT * 0.54, 0);
function applyCamera() {
  camera.aspect = viewW / viewH;
  // Generous zero-clip framing calibrated across all 5 chibi models (twin-tails, whale tail, dragon horns) & all 26+ clips
  // while keeping her rendered height on screen identical (~118dp in medium 142x170dp window)!
  const tall = HEIGHT * 1.44 * camZoom;
  const wide = HEIGHT * 1.20 * camZoom;
  const tan = Math.tan(THREE.MathUtils.degToRad(camera.fov / 2));
  const d = Math.max(tall / 2 / tan, wide / 2 / tan / camera.aspect);
  camera.position.set(0, _camLook.y + d * 0.11, d);
  camera.lookAt(_camLook);
  camera.updateProjectionMatrix();
}
function frame() {
  viewW = Math.max(1, stage.clientWidth);
  viewH = Math.max(1, stage.clientHeight);
  if (isPixelStyle) {
    const pxRatio = Math.max(0.32, Math.min(0.62, 76 / Math.max(80, viewH)));
    renderer.setPixelRatio(pxRatio);
  }
  renderer.setSize(viewW, viewH);
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  fxCanvas.width = Math.round(viewW * dpr);
  fxCanvas.height = Math.round(viewH * dpr);
  fx.setTransform(dpr, 0, 0, dpr, 0, 0);
  applyCamera();
}
window.addEventListener("resize", frame);
frame();

function projectToScreen(worldVec) {
  const p = worldVec.clone().project(camera);
  return { x: ((p.x + 1) / 2) * viewW, y: ((1 - p.y) / 2) * viewH };
}

// ---- state ----

let her = null;
let hitBox = null;
let touched = 0;
let mode = "float"; // "peek" | "climbed" | "float" | "retreat" | "hide_seek" | "run_in" | "run_out"
const isStandingMode = () => mode === "float" || mode === "climbed";
let edge = "bottom"; // "bottom" | "left" | "right" | "top"
let depthRunKind = ""; // "" | "in" | "out"
let depthRunT = 0;
let depthRunDur = 1.55;
let depthRunStartRy = 0.15;
let depthRunFxAt = 0;
let depthRunScale = 1.0;
let depthRunOffY = 0;
let depthRunHopY = 0;
let depthRunRy = 0.15;
let depthRunRz = 0;
let depthRunFrozen = false;
let sleeping = false;
let sittingOnLedge = false;
let airborne = false; // let go of in mid-air: falling (the app moves the window)
let walking = false; // strolling or jogging along the bottom, top rail, or across the screen
let walkPace = 1.0; // 1.0 normal stroll, ~1.5 lively jog/run
let walkFxAt = 0;
let sideLeanDir = 0; // -1 leaning against left screen edge, +1 leaning against right screen edge
let slidingOnRamp = 0; // -1 sliding down-left, +1 sliding down-right along an invisible sloped slide
let slideSparkAt = 0;
let musicPlaying = false;
let musicNoteAt = 0;
let cleanSweepUntil = 0;
let cleanFxAt = 0;
let scrollImpulse = 0;
let scrollLookDir = 0; // +1 swiped UP (look up), -1 swiped DOWN (look down)
let scrollLookAmt = 0; // 0..1 smooth look-up/down intensity
let scrollLookHoldUntil = 0;
let scrollFxAt = 0;
let skatingDir = 0; // -1 skating LEFT, +1 skating RIGHT, 0 idle
let skatingSpeed = 0; // 0..1 ice-skating glide intensity
let skateHoldUntil = 0;
let skatePhase = 0;
let skateFxAt = 0;
let tiltGoal = 0;
let tiltVal = 0;
let tiltSlidingDir = 0; // -1 gravity-sliding LEFT, +1 sliding RIGHT, 0 not sliding
let tiltSlideSpeed = 0; // 0..1
let tiltAtWall = false; // pressed & bracing against downhill screen border
let tiltSlideStartedAt = 0;
let tiltSlideFxAt = 0;
let upsideDown = false;
let flipFxAt = 0;
let hangingOnIsland = false;
let islandMusicGroove = false;
let islandAngle = 0;
let islandAngVel = 0;
let islandTiltTarget = 0;
let islandPivotY = HEIGHT * 0.92;
let islandPivotCalibrated = false;
let islandMusicFxAt = 0;
let airDir = 0;
let lastPoke = 0; // last time someone touched her
let squash = 0, squashVel = 0; // landing squash and stretch
let clinging = 0; // dragged along: -1/1 the way she is pulled while she holds on to the screen edge (cling_drag)
let fastSince = 0, slowSince = 0; // how long the drag has been fast / slow, to start and stop clinging
let popping = false; // jumping out from below the bottom edge (pop_out)

// Dragging & directional dangling physics (left vs right clearly differentiated!)
let dragging = false;
let dragVx = 0;
let dragVy = 0;
let swayAngle = 0;
let swayVel = 0;
let dragTurnY = 0;
let bounceY = 0;
let bounceVel = 0;
let kickPhase = 0;
let lastShakeSay = 0;

// Head look-at & curious micro-glances
let lookTarget = { yaw: 0, pitch: 0, until: 0 };
let shyShakeUntil = 0;
let gameLook = { yaw: 0, pitch: 0, roll: 0, lean: 0, moveX: 0, moveY: 0, until: 0 };
let idleGlance = { yaw: 0, pitch: 0, roll: 0, nextAt: 0 };
let pokeTimes = [];

// Smooth holder transform
const goal = { x: 0, y: 0, rz: 0, ry: 0.15 };
const cur = { x: 0, y: 0, rz: 0, ry: 0.15 };
let animating = false;
let retreatNotified = false;
let elapsed = 0;

// Local tiny particles (hearts / notes / zZz / 💢) near her head
const floaters = [];
function spawnFloater(x, y, text, color = "#e2557a", size = 15) {
  floaters.push({
    x: x + rand(-6, 6), y, vx: rand(-8, 8), vy: -rand(22, 34),
    text, color, size, life: 0, maxLife: rand(1.1, 1.6),
  });
  touched = performance.now();
}

// Rings where her knuckles touch the glass.
const ripples = [];
function spawnRipple(x, y) {
  ripples.push({ x, y, life: 0 });
  touched = performance.now();
}

let fxDrawn = false; // something is on the effects canvas
function updateAndDrawFx(dt) {
  if (!floaters.length && !ripples.length) {
    // Clearing an empty canvas still marks it changed, and the WebView then composites it again every frame.
    if (fxDrawn) fx.clearRect(0, 0, viewW, viewH);
    fxDrawn = false;
    return;
  }
  fxDrawn = true;
  fx.clearRect(0, 0, viewW, viewH);
  for (let i = floaters.length - 1; i >= 0; i--) {
    const f = floaters[i];
    f.life += dt;
    if (f.life >= f.maxLife) { floaters.splice(i, 1); continue; }
    f.x += f.vx * dt + Math.sin(f.life * 4) * 6 * dt;
    f.y += f.vy * dt;
    const t = f.life / f.maxLife;
    const a = t < 0.2 ? t / 0.2 : 1 - (t - 0.2) / 0.8;
    fx.globalAlpha = Math.max(0, a);
    fx.font = `700 ${f.size}px system-ui, sans-serif`;
    fx.textAlign = "center";
    fx.fillStyle = f.color;
    fx.fillText(f.text, f.x, f.y);
  }
  for (let i = ripples.length - 1; i >= 0; i--) {
    const r = ripples[i];
    r.life += dt;
    if (r.life >= 0.55) { ripples.splice(i, 1); continue; }
    const t = r.life / 0.55;
    fx.globalAlpha = 0.35 * (1 - t); // a soft dark edge so the ring shows on white too
    fx.strokeStyle = "#5a3a2a";
    fx.lineWidth = 2.2 * (1 - t) + 2.2;
    fx.beginPath();
    fx.arc(r.x, r.y, 4 + t * 20, 0, Math.PI * 2);
    fx.stroke();
    fx.globalAlpha = 0.8 * (1 - t);
    fx.strokeStyle = "#ffffff";
    fx.lineWidth = 2.2 * (1 - t) + 0.6;
    fx.beginPath();
    fx.arc(r.x, r.y, 4 + t * 20, 0, Math.PI * 2);
    fx.stroke();
    fx.globalAlpha = 0.45 * (1 - t);
    fx.beginPath();
    fx.arc(r.x, r.y, 2 + t * 11, 0, Math.PI * 2);
    fx.stroke();
  }
  fx.globalAlpha = 1;
}

// ---- Bone-driven edge peeking ----

function peekPose(whichEdge) {
  switch (whichEdge) {
    case "left":
      return { x: -HEIGHT * 0.56, y: 0.0, rz: -0.10, ry: 0.42 };
    case "right":
      return { x: HEIGHT * 0.56, y: 0.0, rz: 0.10, ry: -0.42 };
    case "island":
      return { x: 0, y: HEIGHT * 1.74, rz: Math.PI, ry: 0.10 };
    case "top":
      return { x: 0, y: HEIGHT * 1.80, rz: Math.PI, ry: 0.12 };
    case "bottom":
    default:
      return { x: 0, y: -HEIGHT * 0.52, rz: 0, ry: 0.08 };
  }
}

function hideSeekPose(whichEdge) {
  switch (whichEdge) {
    case "left":
      return { x: -HEIGHT * 0.68, y: 0.0, rz: -0.13, ry: 0.35 };
    case "right":
      return { x: HEIGHT * 0.68, y: 0.0, rz: 0.13, ry: -0.35 };
    case "island":
      return { x: 0, y: HEIGHT * 1.98, rz: Math.PI, ry: 0.08 };
    case "top":
      return { x: 0, y: HEIGHT * 2.02, rz: Math.PI, ry: 0.10 };
    case "icon_top":
      return { x: 0, y: HEIGHT * 0.22, rz: 0, ry: 0.05 };
    case "icon_left":
      return { x: HEIGHT * 0.14, y: HEIGHT * 0.26, rz: 0.34, ry: -0.26 };
    case "icon_right":
      return { x: -HEIGHT * 0.14, y: HEIGHT * 0.26, rz: -0.34, ry: 0.26 };
    case "bottom":
    default:
      return { x: 0, y: -HEIGHT * 0.64, rz: 0, ry: 0.06 };
  }
}

function hiddenPose(whichEdge) {
  switch (whichEdge) {
    case "left":
      return { x: -HEIGHT * 1.28, y: 0.0, rz: -0.10, ry: 0.42 };
    case "right":
      return { x: HEIGHT * 1.28, y: 0.0, rz: 0.10, ry: -0.42 };
    case "island":
      return { x: 0, y: HEIGHT * 2.68, rz: Math.PI, ry: 0.10 };
    case "top":
      return { x: 0, y: HEIGHT * 2.68, rz: Math.PI, ry: 0.12 };
    case "icon_top":
      return { x: 0, y: -HEIGHT * 0.22, rz: 0, ry: 0.05 };
    case "icon_left":
      return { x: HEIGHT * 0.52, y: -HEIGHT * 0.10, rz: 0.06, ry: -0.12 };
    case "icon_right":
      return { x: -HEIGHT * 0.52, y: -HEIGHT * 0.10, rz: -0.06, ry: 0.12 };
    case "bottom":
    default:
      return { x: 0, y: -HEIGHT * 1.44, rz: 0, ry: 0.08 };
  }
}

function setPoseInstant(p) {
  Object.assign(cur, p);
  Object.assign(goal, p);
  applyPose();
}

function setPoseGoal(p) {
  Object.assign(goal, p);
  animating = true;
  touched = performance.now();
}

function resetDepthRun() {
  depthRunKind = "";
  depthRunT = 0;
  depthRunScale = 1.0;
  depthRunOffY = 0;
  depthRunHopY = 0;
  depthRunRy = 0.15;
  depthRunRz = 0;
  depthRunFrozen = false;
  renderer.domElement.style.opacity = "1";
  shadow.scale.setScalar(1);
  shadow.position.y = 0;
}

function updateDepthRun(dt) {
  if (!depthRunKind) return;
  if (!depthRunFrozen) depthRunT += dt;
  const u = THREE.MathUtils.clamp(depthRunT / Math.max(0.2, depthRunDur), 0, 1);

  if (depthRunKind === "in") {
    // True 1/Z optical perspective: small & higher on the horizon -> accelerates toward screen glass with a cute brake stop!
    const p = Math.pow(u, 1.72);
    const brake = u > 0.90 ? Math.sin(((u - 0.90) / 0.10) * Math.PI) * 0.045 : 0;
    depthRunScale = THREE.MathUtils.clamp(0.14 + 0.86 * p + brake, 0.10, 1.06);
    depthRunOffY = (1 - Math.pow(u, 1.32)) * HEIGHT * 0.30;
    const settle = 1 - Math.max(0, (u - 0.86) / 0.14);
    const phase = depthRunT * 13.5;
    depthRunHopY = u < 0.92 ? Math.abs(Math.sin(phase)) * 0.055 * depthRunScale : 0;
    depthRunRy = 0.04 + Math.sin(phase) * 0.065 * settle;
    depthRunRz = Math.sin(phase) * 0.055 * settle;
    renderer.domElement.style.opacity = String(THREE.MathUtils.clamp(u / 0.18, 0, 1));
    shadow.visible = true;
    shadow.scale.setScalar(depthRunScale);
    shadow.position.y = depthRunOffY;

    if (!depthRunFrozen && u > 0.20 && u < 0.88 && depthRunT - depthRunFxAt >= 0.25) {
      depthRunFxAt = depthRunT;
      app?.sfx?.(`step:${depthRunScale.toFixed(2)}`);
      if (u > 0.34) {
        const foot = projectToScreen(new THREE.Vector3(0, depthRunOffY + 0.05, 0));
        spawnFloater(
          THREE.MathUtils.clamp(foot.x + rand(-14, 14) * depthRunScale, 16, viewW - 16),
          THREE.MathUtils.clamp(foot.y - 4, 18, viewH - 12),
          Math.random() < 0.55 ? "💨" : "✨",
          "#c8a27a",
          Math.round(10 + 4 * depthRunScale),
        );
      }
    }

    if (!depthRunFrozen && u >= 1.0) {
      resetDepthRun();
      mode = "float";
      cur.x = 0; cur.y = 0; cur.rz = 0; cur.ry = 0.04;
      setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.14 });
      squash = -0.13;
      squashVel = 0;
      bounceVel = 0.85;
      her?.triggerHappyEyes(2400);
      app?.haptic?.("land_soft");
      const hp = projectToScreen(her.head());
      spawnFloater(THREE.MathUtils.clamp(hp.x + 14, 16, viewW - 16), Math.max(16, hp.y - 6), "✨", "#e6a229", 15);
      once(fresh(["greet_01", "cheer_short", "beckon"]));
      app?.onRunInFinished?.();
    }
    return;
  }

  // depthRunKind === "out": crisp 180-deg turn showing back & wagging tail, then scurry back into the screen getting tiny!
  const turnSpan = 0.18;
  if (u < turnSpan) {
    const t = u / turnSpan;
    const easeT = 1 - Math.pow(1 - t, 2.5);
    depthRunScale = 1.0;
    depthRunOffY = 0;
    depthRunHopY = Math.sin(t * Math.PI) * 0.05;
    depthRunRy = depthRunStartRy + (Math.PI - depthRunStartRy) * easeT;
    depthRunRz = Math.sin(t * Math.PI) * 0.08;
    renderer.domElement.style.opacity = "1";
    shadow.visible = true;
    shadow.scale.setScalar(1);
    shadow.position.y = 0;
  } else {
    const q = THREE.MathUtils.clamp((u - turnSpan) / (1 - turnSpan), 0, 1);
    depthRunScale = 0.09 + 0.91 * Math.pow(1 - q, 1.85);
    depthRunOffY = Math.pow(q, 0.85) * HEIGHT * 0.32;
    const phase = (depthRunT - depthRunDur * turnSpan) * 15.0;
    depthRunHopY = Math.abs(Math.sin(phase)) * 0.055 * depthRunScale;
    depthRunRy = Math.PI + Math.sin(phase) * 0.07;
    depthRunRz = Math.sin(phase) * 0.05;
    renderer.domElement.style.opacity = String(THREE.MathUtils.clamp((1 - q) / 0.22, 0, 1));
    shadow.visible = true;
    shadow.scale.setScalar(depthRunScale);
    shadow.position.y = depthRunOffY;

    if (!depthRunFrozen && q < 0.72 && depthRunT - depthRunFxAt >= 0.24) {
      depthRunFxAt = depthRunT;
      app?.sfx?.(`step:${depthRunScale.toFixed(2)}`);
      if (q < 0.56) {
        const foot = projectToScreen(new THREE.Vector3(0, depthRunOffY + 0.05, 0));
        spawnFloater(
          THREE.MathUtils.clamp(foot.x + rand(-12, 12) * depthRunScale, 16, viewW - 16),
          THREE.MathUtils.clamp(foot.y - 2, 18, viewH - 12),
          "💨",
          "#b59a7c",
          Math.round(9 + 5 * depthRunScale),
        );
      }
    }
  }

  if (!depthRunFrozen && u >= 1.0) {
    depthRunKind = "";
    renderer.domElement.style.opacity = "0";
    shadow.visible = false;
    if (!retreatNotified) {
      retreatNotified = true;
      app?.onRetreated?.();
    }
  }
}

function applyPose() {
  if (depthRunKind) {
    const sx = (1 - squash * 0.35) * depthRunScale;
    const sy = (1 + squash) * depthRunScale;
    holder.position.set(0, depthRunOffY + depthRunHopY + bounceY * depthRunScale, 0);
    holder.rotation.set(0, depthRunRy, depthRunRz);
    holder.scale.set(sx, sy, sx);
    return;
  }
  if (hangingOnIsland) {
    // True bar-pendulum pivot around her overhead hands (0, islandPivotY) so her grip stays PINNED on the Dynamic Island!
    const sinA = Math.sin(islandAngle);
    const cosA = Math.cos(islandAngle);
    const px = cur.x + islandPivotY * sinA;
    const py = cur.y + islandPivotY * (1 - cosA) + bounceY;
    holder.position.set(px, py, 0);
    holder.rotation.set(0, cur.ry, islandAngle);
    holder.scale.set(1 - squash * 0.35, 1 + squash, 1 - squash * 0.35);
    return;
  }
  const tiltBodyRoll = !upsideDown && !dragging && !slidingOnRamp && !tiltSlidingDir && !skatingDir && isStandingMode()
    ? -tiltVal * 0.24
    : (tiltSlidingDir !== 0 && tiltAtWall ? -tiltVal * 0.26 : 0);
  // Behind-App-Icon / Behind-Folder Hide-and-Seek: compact tucked scale + sly periodic peek-out wave!
  const isIconHide = mode === "hide_seek" && typeof edge === "string" && edge.startsWith("icon_");
  let iconOffX = 0, iconOffY = 0, iconScale = 1.0;
  if (isIconHide) {
    iconScale = 0.82;
    const wave = Math.pow(Math.max(0, Math.sin(elapsed * 1.45)), 1.8);
    if (edge === "icon_top") iconOffY = wave * HEIGHT * 0.12;
    else if (edge === "icon_left") iconOffX = -wave * HEIGHT * 0.10;
    else if (edge === "icon_right") iconOffX = wave * HEIGHT * 0.10;
  }
  holder.position.set(cur.x + iconOffX, cur.y + bounceY + iconOffY, 0);
  holder.rotation.set(0, cur.ry + dragTurnY + moodTurn, cur.rz + swayAngle + tiltBodyRoll);
  holder.scale.set((1 - squash * 0.45) * iconScale, (1 + squash) * iconScale, (1 - squash * 0.45) * iconScale);
}

function lookAtScreen(sx, sy, durationMs = 2000) {
  if (!her) return;
  const h = projectToScreen(her.head());
  const dx = (sx - h.x) / Math.max(30, viewW * 0.5);
  const dy = (sy - h.y) / Math.max(30, viewH * 0.5);
  lookTarget = {
    yaw: THREE.MathUtils.clamp(dx * 0.45, -0.45, 0.45),
    pitch: THREE.MathUtils.clamp(dy * 0.25, -0.22, 0.25),
    until: performance.now() + durationMs,
  };
}

function restPoseName() {
  if (hangingOnIsland && her?.has("island_hang")) return "island_hang";
  if (slidingOnRamp > 0 && her?.has("slide")) return "slide";
  if (slidingOnRamp < 0 && her?.has("slide_l")) return "slide_l";
  if (slidingOnRamp !== 0) return "sit";
  if (tiltSlidingDir > 0 && !tiltAtWall && her?.has("slide")) return "slide";
  if (tiltSlidingDir < 0 && !tiltAtWall && her?.has("slide_l")) return "slide_l";
  if (walking) return "walk";
  const isEdgePeek = mode === "peek" || mode === "hide_seek";
  if (isEdgePeek && (edge === "bottom" || (typeof edge === "string" && edge.startsWith("icon_"))) && her?.has("crouch_idle")) return "crouch_idle";
  if (isEdgePeek && edge === "left" && her?.has("edge_peek")) return "edge_peek";
  if (isEdgePeek && edge === "right" && her?.has("edge_peek_r")) return "edge_peek_r";
  if (sittingOnLedge || sleeping) return "sit";
  return "idle";
}

function isPoseLocked() {
  return hangingOnIsland || slidingOnRamp !== 0 || tiltSlidingDir !== 0 || upsideDown;
}

async function once(name) {
  if (!her || isPoseLocked()) return;
  const ok = await her.play(name, { once: true, fade: 0.24 });
  if (ok && !dragging && !airborne && !isPoseLocked() && skatingDir === 0) {
    her.play(restPoseName(), { once: false, fade: 0.28 });
  }
}

const QUIET_CLIPS = {
  reading: "quiet_read",
  daydream: "quiet_daydream",
  music_swing: "quiet_music",
  watch_video: "quiet_watch",
  work_desk: "quiet_work",
  night_nap: "quiet_nap",
};
function quietClipName(sceneId = quietScene) {
  const c = QUIET_CLIPS[sceneId];
  return c && her?.has?.(c) ? c : (her?.has?.("sit") ? "sit" : "idle");
}

let quietMode = false;
let quietScene = "";
let quietFxAt = 0;
let glassInteract = ""; // "" | "palm_press" | "high_five" | "hold_hand" | "lean" | "gaze"
let glassInteractUntil = 0;
let glassPalmAligned = false;
let lastHandAnchorAt = 0;
let napBlanketOn = false;
let fishingPhase = ""; // "" | "cast" | "wait" | "bite" | "reel" | "catch"
let fishingFishSpec = null;
let orbitFishCount = 0;
let lastRodTipAt = 0;

function reportRodTip(force = false) {
  if (!her || !fishingPhase || !app?.onFishingRodTip) return;
  const now = performance.now();
  if (!force && now - lastRodTipAt < 42) return;
  lastRodTipAt = now;
  const wp = her.getFishingRodTipWorld?.();
  if (!wp) return;
  const sp = projectToScreen(wp);
  const nx = THREE.MathUtils.clamp(sp.x / Math.max(1, viewW), -0.35, 1.35);
  const ny = THREE.MathUtils.clamp(sp.y / Math.max(1, viewH), -0.35, 1.35);
  app.onFishingRodTip(nx, ny);
}

function applyFishingState(nextPhase = "", fishJson = null) {
  const clean = String(nextPhase || "").trim();
  let spec = null;
  if (fishJson) {
    try { spec = typeof fishJson === "string" ? JSON.parse(fishJson) : fishJson; } catch {}
  }
  fishingPhase = clean;
  fishingFishSpec = spec;
  touched = performance.now();
  if (!her) return;

  if (!clean) {
    her.setFishingState?.("", null);
    if (!quietMode) {
      sittingOnLedge = false;
      shadow.visible = true;
      setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
      if (!dragging && !airborne && !hangingOnIsland && !upsideDown) {
        her.play("idle", { once: false, fade: 0.24 });
      }
    }
    return;
  }

  sleeping = false;
  walking = false;
  clearDynamicStates();
  if (mode === "climbed") mode = "float";
  sittingOnLedge = true;
  shadow.visible = false;
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.08 });
  her.setFishingState?.(clean, spec);

  const clipMap = {
    cast: "fish_cast",
    wait: "fish_idle",
    bite: "fish_reel",
    reel: "fish_reel",
    catch: "fish_catch",
  };
  const desired = clipMap[clean] || "fish_idle";
  const clip = her.has(desired) ? desired : (her.has("fish_idle") ? "fish_idle" : "sit");
  const isOnce = clip === "fish_cast" || clip === "fish_catch";
  her.play(clip, { once: isOnce, fade: 0.20 });

  if (clean === "bite") {
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, Math.max(12, hp.y - 8), "❗", "#e85d3f", 18);
  } else if (clean === "catch") {
    her.triggerHappyEyes?.(3600);
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x - 10, Math.max(12, hp.y - 8), spec?.emoji || "🐠", "#f09d38", 18);
    spawnFloater(hp.x + 14, Math.max(14, hp.y - 4), "✨", "#ffd15c", 16);
  }
  setTimeout(() => reportRodTip(true), 120);
}

function reportHandAnchor(force = false) {
  if (!her || !app?.onHandAnchor) return;
  const now = performance.now();
  if (!force && now - lastHandAnchorAt < 120) return;
  lastHandAnchorAt = now;
  const handBone = her.bones.rightHand || her.bones.leftHand;
  if (!handBone) {
    app.onHandAnchor(0.56, 0.44);
    return;
  }
  const wp = handBone.getWorldPosition(new THREE.Vector3());
  const sp = projectToScreen(wp);
  const nx = THREE.MathUtils.clamp(sp.x / Math.max(1, viewW), 0.16, 0.84);
  const ny = THREE.MathUtils.clamp(sp.y / Math.max(1, viewH), 0.14, 0.82);
  app.onHandAnchor(nx, ny);
}

function startGlassInteract(kind = "", durationMs = 7500) {
  const next = String(kind || "").trim();
  glassInteract = next;
  glassPalmAligned = false;
  glassInteractUntil = next ? performance.now() + Math.max(1200, Number(durationMs) || 7500) : 0;
  touched = performance.now();
  if (!her) return;
  if (!next) {
    her.setOverlay({ glassInteract: "", glassPulse: 0 });
    return;
  }
  if (next === "palm_press" || next === "high_five") {
    if (!quietMode && !hangingOnIsland) her.play("idle", { once: false, fade: 0.18 });
    her.triggerHappyEyes?.(durationMs);
    setTimeout(() => reportHandAnchor(true), 240);
    setTimeout(() => reportHandAnchor(true), 480);
  } else if (next === "hold_hand") {
    her.triggerHappyEyes?.(3200);
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 8, Math.max(14, hp.y - 6), "🤝", "#df8450", 16);
  } else if (next === "lean") {
    her.triggerHappyEyes?.(3800);
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 6, Math.max(14, hp.y - 8), "♥", "#e26885", 16);
  } else if (next === "gaze") {
    her.triggerHappyEyes?.(4200);
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x, Math.max(14, hp.y - 8), "✨", "#e0a94f", 14);
  }
}

function clearDynamicStates() {
  skatingDir = 0;
  skatingSpeed = 0;
  skateHoldUntil = 0;
  tiltSlidingDir = 0;
  tiltSlideSpeed = 0;
  tiltAtWall = false;
  scrollLookDir = 0;
  scrollLookAmt = 0;
  scrollLookHoldUntil = 0;
  walkPace = 1.0;
  sideLeanDir = 0;
}

function enterMode(nextMode, nextEdge) {
  resetDepthRun();
  mode = nextMode || "float";
  edge = nextEdge || edge || "bottom";
  airborne = false;
  walking = false;
  slidingOnRamp = 0;
  hangingOnIsland = false;
  islandMusicGroove = false;
  islandAngle = 0;
  islandAngVel = 0;
  upsideDown = false;
  tiltGoal = 0;
  clearDynamicStates();
  retreatNotified = false;
  sleeping = false;
  touched = performance.now();

  if (mode === "run_in") {
    shadow.visible = true;
    sittingOnLedge = false;
    depthRunKind = "in";
    depthRunT = 0;
    depthRunDur = 1.58;
    depthRunFxAt = 0;
    setPoseInstant({ x: 0, y: 0, rz: 0, ry: 0.04 });
    her?.play(her.has("walk") ? "walk" : "idle", { once: false, fade: 0.10 });
    updateDepthRun(0);
    applyPose();
  } else if (mode === "run_out") {
    shadow.visible = true;
    sittingOnLedge = false;
    depthRunKind = "out";
    depthRunT = 0;
    depthRunDur = 1.48;
    depthRunStartRy = cur.ry;
    depthRunFxAt = 0;
    bounceVel = 0.55;
    squash = -0.09;
    squashVel = 0;
    her?.play(her.has("walk") ? "walk" : "idle", { once: false, fade: 0.12 });
    const foot = projectToScreen(new THREE.Vector3(0, 0.08, 0));
    spawnFloater(THREE.MathUtils.clamp(foot.x, 16, viewW - 16), THREE.MathUtils.clamp(foot.y - 6, 18, viewH - 12), "💨", "#b59a7c", 14);
    updateDepthRun(0);
    applyPose();
  } else if (mode === "hide_seek") {
    shadow.visible = false;
    sittingOnLedge = false;
    setPoseInstant(hiddenPose(edge));
    setPoseGoal(hideSeekPose(edge));
    her?.play(restPoseName(), { once: false, fade: 0.2 });
  } else if (mode === "peek") {
    shadow.visible = false;
    sittingOnLedge = false;
    setPoseInstant(hiddenPose(edge));
    setPoseGoal(peekPose(edge));
    her?.play(restPoseName(), { once: false, fade: 0.2 });
    if (edge === "bottom" && her?.has("pop_out") && Math.random() < 0.5) {
      const at = performance.now();
      setTimeout(() => {
        if (mode !== "peek" || edge !== "bottom" || dragging || lastPoke > at) return;
        app?.climbOut?.();
        enterMode("climbed", "bottom");
      }, rand(3.5, 7) * 1000);
    }
  } else if (mode === "climbed") {
    shadow.visible = true;
    sittingOnLedge = false;
    if (edge === "bottom" && her?.has("pop_out")) {
      popOut();
      return;
    }
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.14 });
    bounceVel = 1.5;
    squashVel = 1.2;
    once(fresh(["cheer_jump", "greet_01", "beckon"])).then(() => {
      if (mode === "climbed") mode = "float";
    });
  } else if (mode === "float") {
    shadow.visible = true;
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
    her?.play(restPoseName(), { once: false, fade: 0.25 });
  } else if (mode === "retreat") {
    shadow.visible = false;
    sittingOnLedge = false;
    setPoseGoal(hiddenPose(edge));
  }
}

// From below the bottom edge: she crouches holding the edge, ducks, and jumps up with a 「哈！」 (pop_out, 3.4 s:
// takes off at 1.7 s, lands at 2.2 s). The window part of her below the edge rises with the jump.
function popOut() {
  popping = true;
  shadow.visible = false;
  setPoseGoal({ ...goal, y: goal.y + HEIGHT * 0.12 }); // pop_out crouches lower than crouch_idle: keep her eyes up
  once("pop_out").then(() => {
    popping = false;
    if (mode === "climbed") mode = "float";
  });
  const start = performance.now();
  const at = (s, fn) => setTimeout(() => { if (popping && performance.now() - start < 4000) fn(); }, s * 1000);
  at(1.62, () => setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.14 }));
  at(1.75, () => app?.onTouchEvent?.("pop_out")); // the app shows the 「哈！」 bubble (the window is too tight for it)
  at(2.2, () => { shadow.visible = true; squash = -0.12; squashVel = 0; });
}

// Knocking on the glass to get your attention (knock_screen, 3.8 s): a ring where her knuckles hit, at 1.13, 1.47
// and 2.03 s.
function knock(notifyIcon = "") {
  touched = performance.now();
  sleeping = false;
  sittingOnLedge = false;
  if (notifyIcon) {
    const hp = projectToScreen(her.head());
    spawnFloater(THREE.MathUtils.clamp(hp.x + 14, 16, viewW - 16), Math.max(16, hp.y - 6), notifyIcon, "#e08a3e", 16);
  }
  if (!her?.has("knock_screen")) {
    once(fresh(["greet_01", "beckon"]));
    app?.haptic?.("knock");
    return;
  }
  once("knock_screen");
  for (const s of [1.13, 1.47, 2.03]) {
    setTimeout(() => {
      if (her?.playing !== "knock_screen" || !her.bones.rightHand) return;
      const p = projectToScreen(her.bones.rightHand.getWorldPosition(new THREE.Vector3()));
      spawnRipple(p.x, p.y);
      app?.haptic?.("knock");
    }, s * 1000);
  }
}

function performAction(action) {
  if (!her || dragging || mode === "retreat") return;
  touched = performance.now();
  // While firmly holding onto the Dynamic Island, NEVER interrupt island_hang with standing clips!
  // Express every reaction through eyes, ears, particles, and lively pendulum swings instead.
  if (hangingOnIsland) {
    const hp = projectToScreen(her.head());
    const kick = (Math.random() < 0.5 ? 1 : -1);
    if (action === "charge_plug") {
      her.triggerHappyEyes(2800);
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 1.4, -3.2, 3.2);
      spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), "⚡", "#e6a229", 16);
      setTimeout(() => spawnFloater(hp.x - 10, Math.max(14, hp.y - 8), "✨", "#e08a3e", 14), 300);
    } else if (action === "watch_laugh" || action === "game_win" || action === "game_cheer" || action === "snack_catch") {
      her.triggerHappyEyes(2800);
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 1.3, -3.2, 3.2);
      spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), action === "watch_laugh" ? "😆" : "✨", "#e08a3e", 15);
    } else if (action === "watch_surprised" || action === "game_lose" || action === "sulking" || action === "snack_miss") {
      her.triggerEarTwitch();
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 1.6, -3.2, 3.2);
      spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), action === "watch_surprised" ? "❗" : "💢", "#d95b43", 15);
    } else if (action === "hum" || action === "blow_bubbles") {
      her.triggerHappyEyes(2000);
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 1.0, -3.2, 3.2);
      spawnFloater(hp.x - 10, Math.max(14, hp.y - 4), action === "hum" ? "♪" : "🫧", "#c67d4b", 15);
    } else if (action === "low_battery") {
      spawnFloater(hp.x + 8, Math.max(14, hp.y - 4), "🪫", "#d95b43", 15);
    } else if (action === "say" || action === "call") {
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 0.65, -3.2, 3.2);
    } else if (action === "notify_knock" || action === "notify_sms") {
      her.triggerEarTwitch(kick);
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 1.55, -3.2, 3.2);
      spawnFloater(hp.x + 12, Math.max(16, hp.y - 4), action === "notify_sms" ? "✉️" : "💬", "#e08a3e", 16);
      setTimeout(() => spawnFloater(hp.x - 10, Math.max(16, hp.y - 8), "❗", "#d95b43", 15), 240);
    } else if (action === "shy_hide") {
      her.triggerShyHide(2600);
      shyShakeUntil = performance.now() + 1450;
      islandAngVel = THREE.MathUtils.clamp(islandAngVel + kick * 1.8, -3.2, 3.2);
      spawnFloater(hp.x + 12, Math.max(16, hp.y - 4), "🙈", "#d95b43", 16);
      setTimeout(() => spawnFloater(hp.x - 12, Math.max(16, hp.y - 8), "💦", "#5b9bd5", 15), 200);
    }
    return;
  }
  if (slidingOnRamp !== 0 || tiltSlidingDir !== 0 || upsideDown) return;
  if (skatingDir !== 0) {
    skatingDir = 0;
    skatingSpeed = 0;
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
  }
  if (action === "blow_bubbles") {
    sleeping = false;
    once(fresh(["cheer_short", "greet_01", "stretch_a"]));
  } else if (action === "hum") {
    sleeping = false;
    once(fresh(["sing_short", "sing_short2"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x - 10, hp.y - 4, "♪", "#c67d4b", 15);
    setTimeout(() => spawnFloater(hp.x + 10, hp.y - 10, "♫", "#d97757", 16), 520);
  } else if (action === "sit_rest") {
    if (her.has("sit")) {
      sleeping = true;
      her.play("sit", { once: false, fade: 0.35 });
      wakeLater();
      const hp = projectToScreen(her.head());
      spawnFloater(hp.x + 8, hp.y - 2, "z", "#7d8da6", 12);
      setTimeout(() => sleeping && spawnFloater(hp.x + 14, hp.y - 10, "Z", "#7d8da6", 15), 650);
    }
  } else if (action === "say") {
    sleeping = false;
    once(fresh(["greet_01", "beckon", "look_a", "greet_04", "agree"]));
  } else if (action === "call") { // she starts talking by herself: knock on the glass first
    knock();
  } else if (action === "notify_knock" || action === "notify_sms") {
    her.triggerEarTwitch();
    knock(action === "notify_sms" ? "✉️" : "💬");
  } else if (action === "shy_hide") {
    sleeping = false;
    sittingOnLedge = false;
    walking = false;
    bounceVel = 1.65;
    squashVel = 1.15;
    shyShakeUntil = performance.now() + 1450;
    her.triggerShyHide(2600);
    once(her.has("scared_01") ? "scared_01" : "complain_short");
    const hp = projectToScreen(her.head());
    spawnFloater(THREE.MathUtils.clamp(hp.x + 14, 16, viewW - 16), Math.max(16, hp.y - 4), "🙈", "#d95b43", 16);
    setTimeout(() => spawnFloater(THREE.MathUtils.clamp(hp.x - 14, 16, viewW - 16), Math.max(16, hp.y - 8), "💦", "#5b9bd5", 15), 220);
  } else if (action === "drag_edge_warn") {
    // One-shot startled gesture — never loops!
    once(fresh(["scared_01", "afraid", "scared_02", "complain_01"]));
  } else if (action === "sulking") {
    sleeping = false;
    once(fresh(["complain_short", "angry_01", "angry_02", "angry_03"]));
  } else if (action === "wave_bye") {
    once(fresh(["wave_goodbye_02", "bow"]));
  } else if (action === "charge_plug") {
    sleeping = false;
    bounceVel = 1.65;
    squashVel = 1.2;
    her.triggerHappyEyes(2800);
    once(fresh(["cheer_short", "clap_short", "heart_short"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), "⚡", "#e6a229", 16);
    setTimeout(() => spawnFloater(hp.x - 10, Math.max(14, hp.y - 8), "✨", "#e08a3e", 14), 320);
  } else if (action === "low_battery") {
    if (her.has("sit")) {
      sleeping = true;
      her.play("sit", { once: false, fade: 0.35 });
      wakeLater();
    }
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 8, Math.max(14, hp.y - 4), "🪫", "#d95b43", 15);
  } else if (action === "watch_laugh") {
    sleeping = false;
    bounceVel = 1.35;
    squashVel = 0.9;
    her.triggerHappyEyes(3000);
    once(fresh(["laugh_short", "laugh_short2", "cheer_short"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, Math.max(14, hp.y - 4), "😆", "#e08a3e", 15);
  } else if (action === "watch_surprised") {
    sleeping = false;
    bounceVel = 1.55;
    squashVel = 1.1;
    her.triggerEarTwitch();
    once(fresh(["scared_01", "look_a", "afraid", "scared_02"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, Math.max(14, hp.y - 4), "❗", "#d95b43", 16);
  } else if (action === "stretch_yawn") {
    sleeping = false;
    sittingOnLedge = false;
    once(her.has("stretch_yawn") ? "stretch_yawn" : "stretch_a");
  } else if (action === "game_win") {
    sleeping = false;
    bounceVel = 1.6;
    squashVel = 1.1;
    her.triggerHappyEyes(3200);
    once(fresh(["cheer_short", "heart_short", "laugh_short", "swagger"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, Math.max(14, hp.y - 4), "✨", "#e6a229", 16);
    setTimeout(() => spawnFloater(hp.x - 10, Math.max(14, hp.y - 8), "♥", "#e2557a", 14), 260);
  } else if (action === "game_lose") {
    sleeping = false;
    her.triggerEarTwitch();
    once(fresh(["scared_01", "complain_short", "angry_02", "complain_short2"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, Math.max(14, hp.y - 4), "💢", "#d95b43", 15);
  } else if (action === "game_cheer") {
    sleeping = false;
    bounceVel = 1.25;
    squashVel = 0.85;
    her.triggerHappyEyes(2400);
    once(fresh(["clap_short", "cheer_short", "greet_01", "greet_04"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), "✨", "#e08a3e", 14);
  } else if (action === "game_move") {
    sleeping = false;
    her.triggerEarTwitch();
    once(fresh(["look_a", "beckon"]));
  } else if (action === "game_found") {
    sleeping = false;
    bounceVel = 1.75;
    squashVel = 1.25;
    her.triggerHappyEyes(3000);
    once(fresh(["scared_01", "laugh_short2"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), "❗", "#d95b43", 16);
    setTimeout(() => spawnFloater(hp.x - 10, Math.max(14, hp.y - 8), "😆", "#e08a3e", 15), 240);
  } else if (action === "snack_catch") {
    sleeping = false;
    bounceVel = 2.0;
    squashVel = 1.4;
    her.triggerHappyEyes(2800);
    once(fresh(["cheer_short", "heart_short", "laugh_short"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x, Math.max(14, hp.y - 6), "♥", "#e2557a", 16);
    setTimeout(() => spawnFloater(hp.x + 12, Math.max(14, hp.y - 10), "✨", "#e6a229", 14), 180);
  } else if (action === "snack_miss") {
    sleeping = false;
    her.triggerEarTwitch();
    once(fresh(["complain_short", "look_a", "complain_short2"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 10, Math.max(14, hp.y - 4), "💨", "#8c7a6b", 14);
  }
}

// ---- Directional Drag Physics (left vs right distinct leaning, turning & leg-kicking — NO looping fall!) ----

function onDragStart() {
  if (!her) return;
  const wasDepth = depthRunKind !== "";
  if (wasDepth) resetDepthRun();
  const wasSliding = slidingOnRamp !== 0 || tiltSlidingDir !== 0;
  const wasFlipped = upsideDown;
  const wasIsland = hangingOnIsland;
  const wasSkating = skatingDir !== 0;
  dragging = true;
  airborne = false;
  walking = false;
  slidingOnRamp = 0;
  hangingOnIsland = false;
  islandMusicGroove = false;
  islandAngle = 0;
  islandAngVel = 0;
  upsideDown = false;
  tiltGoal = 0;
  tiltVal = 0;
  clearDynamicStates();
  lastPoke = performance.now();
  dragVx = 0;
  dragVy = 0;
  clinging = 0;
  fastSince = 0;
  popping = false;
  sleeping = false;
  sittingOnLedge = false;
  shadow.visible = false;
  touched = performance.now();
  if (mode === "peek" || mode === "climbed" || mode === "hide_seek" || mode === "run_in" || mode === "run_out" || wasDepth || wasSliding || wasFlipped || wasIsland || wasSkating) {
    mode = "float";
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.14 });
  }
  // Base clean idle pose underneath our procedural suspended dangling legs + directional sway!
  setPoseGoal({ ...goal, ry: 0.14 });
  her.play("idle", { once: false, fade: 0.16 });
}

function onDragMove(vx, vy) {
  touched = performance.now();
  dragVx = THREE.MathUtils.clamp(dragVx * 0.45 + vx * 0.55, -75, 75);
  dragVy = THREE.MathUtils.clamp(dragVy * 0.45 + vy * 0.55, -75, 75);
  // Pendulum impulse opposite to horizontal drag direction
  const targetSway = THREE.MathUtils.clamp(-dragVx * 0.0082, -0.38, 0.38);
  swayVel += (targetSway - swayAngle) * 20 * 0.016;
  const speed = Math.hypot(vx, vy);
  updateCling();
  if (!clinging && speed > 44 && performance.now() - lastShakeSay > 2600) {
    lastShakeSay = performance.now();
    app?.onTouchEvent?.("drag_shake");
  }
}

// Pulled sideways for a moment: she grabs the screen edge behind her and holds on (cling_drag when pulled left,
// cling_drag_l when pulled right) and shouts once per drag; when the finger slows down she lets go again.
let clingSaid = false;
function updateCling() {
  if (!her?.has("cling_drag")) return;
  const now = performance.now();
  // dragVx: the page's smoothed finger speed (about 10–20 for a steady sideways pull); a little slower still counts
  // as pulling once she is holding on.
  const fast = Math.abs(dragVx) > (clinging ? 4 : 7) && Math.abs(dragVx) > Math.abs(dragVy) * 0.8;
  if (fast) { if (!fastSince) fastSince = now; slowSince = 0; }
  else { if (!slowSince) slowSince = now; fastSince = 0; }
  const dir = dragVx < 0 ? -1 : 1;
  if (!clinging && fast && now - fastSince > 300) {
    clinging = dir;
    her.play(dir < 0 ? "cling_drag" : "cling_drag_l", { once: false, fade: 0.18 });
    if (!clingSaid) {
      clingSaid = true;
      app?.onTouchEvent?.("drag_cling");
    }
  } else if (clinging && fast && dir !== clinging && now - fastSince > 300) {
    clinging = dir; // pulled the other way now
    her.play(dir < 0 ? "cling_drag" : "cling_drag_l", { once: false, fade: 0.22 });
  } else if (clinging && !fast && now - slowSince > 700) {
    clinging = 0;
    her.play("idle", { once: false, fade: 0.3 });
  }
}

// Let go of. falling: she is in the air and the app drops the window (land() comes when she hits the bottom);
// otherwise she was put down standing.
let shakenInAir = false;
function onDragEnd(shaken, falling) {
  dragging = false;
  if (clinging) her?.play("idle", { once: false, fade: 0.25 });
  clinging = 0;
  clingSaid = false;
  dragVx = 0;
  dragVy = 0;
  touched = performance.now();
  sittingOnLedge = false;
  if (falling) {
    airborne = true;
    shakenInAir = Boolean(shaken);
    shadow.visible = false;
    return;
  }
  if (mode === "climbed") mode = "float";
  if (quietMode && quietScene && !shaken) {
    sittingOnLedge = true;
    shadow.visible = false;
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.04 });
    her.play(quietClipName(), { once: false, fade: 0.20 });
    return;
  }
  shadow.visible = true;
  bounceVel = -1.2;
  once(shaken ? fresh(["complain_short", "scared_01"]) : fresh(["relax_shift", "look_a"]));
}

// In the air: which way she is flying (-1 left .. 1 right), for her legs and arms.
function air(dir) {
  if (!airborne) return; // a late one, after she has landed
  airDir = THREE.MathUtils.clamp(Number(dir) || 0, -1, 1);
  touched = performance.now();
}

// Feet on the bottom of the screen or an invisible ledge. impact 0..1: how hard.
function land(impact) {
  const k = THREE.MathUtils.clamp(Number(impact) || 0, 0, 1);
  if (mode === "climbed" || mode === "peek" || mode === "hide_seek") mode = "float";
  airborne = false;
  slidingOnRamp = 0;
  hangingOnIsland = false;
  islandMusicGroove = false;
  islandAngle = 0;
  islandAngVel = 0;
  clearDynamicStates();
  airDir = 0;
  shadow.visible = true;
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
  touched = performance.now();
  squash = -0.06 - 0.16 * k;
  squashVel = 0;
  bounceVel = -0.6 - 1.6 * k;
  swayVel += (Math.random() - 0.5) * 2.4 * k;
  const shaken = shakenInAir;
  shakenInAir = false;
  if (!her) return;
  if (quietMode && quietScene && !shaken && k <= 0.55) {
    sittingOnLedge = true;
    shadow.visible = false;
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.04 });
    her.play(quietClipName(), { once: false, fade: 0.22 });
    return;
  }
  if (shaken) once(fresh(["complain_short", "angry_01"]));
  else if (k > 0.55) {
    once(fresh(["scared_01", "complain_short", "afraid"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, hp.y - 2, "💫", "#c9a227", 14);
  } else if (k > 0.2) once(fresh(["relax_shift", "look_a", "look_b"]));
  else her.play(restPoseName(), { once: false, fade: 0.25 });
}

// Strolling / jogging: the app moves the window; she turns that way and walks or runs on the spot.
function walk(dir, pace = 1.0) {
  if (!her || dragging || airborne || hangingOnIsland) return;
  clearDynamicStates();
  walking = true;
  walkPace = THREE.MathUtils.clamp(Number(pace) || 1.0, 0.85, 1.85);
  walkFxAt = 0;
  sleeping = false;
  sittingOnLedge = false;
  shadow.visible = true;
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: (dir > 0 ? 1 : -1) * 1.15 });
  her.play("walk", { once: false, fade: walkPace > 1.25 ? 0.16 : 0.3 });
}

function walkEnd() {
  if (!walking) return;
  walking = false;
  walkPace = 1.0;
  setPoseGoal({ ...goal, ry: 0.15 });
  if (!her || dragging || hangingOnIsland) return;
  if (Math.random() < 0.55) once(fresh(["look_a", "look_b", "wait"]));
  else her.play("idle", { once: false, fade: 0.35 });
}

// Gently leaning her shoulder against the left (-1) or right (+1) screen border while watching the user.
function leanSide(side) {
  if (!her || dragging || airborne || hangingOnIsland) return;
  clearDynamicStates();
  const s = Number(side) < 0 ? -1 : 1;
  sideLeanDir = s;
  walking = false;
  sleeping = false;
  sittingOnLedge = false;
  shadow.visible = false;
  touched = performance.now();
  setPoseGoal({ x: s * 0.08, y: 0, rz: 0, ry: -s * 0.34 });
  her.play("idle", { once: false, fade: 0.28 });
  const hp = projectToScreen(her.head());
  spawnFloater(hp.x - s * 10, Math.max(14, hp.y - 4), "✨", "#c67d4b", 12);
}

function clearSideLean() {
  if (!sideLeanDir) return;
  sideLeanDir = 0;
  shadow.visible = true;
  touched = performance.now();
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
}

// Perched on top of a chat box or UI card edge found via visual grounding.
function sitOnSpot() {
  if (!her || dragging || airborne || hangingOnIsland) return;
  clearDynamicStates();
  walking = false;
  sleeping = false;
  sittingOnLedge = true;
  shadow.visible = false;
  touched = performance.now();
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.12 });
  if (her.has("sit")) {
    her.play("sit", { once: false, fade: 0.3 });
  } else {
    her.play("idle", { once: false, fade: 0.25 });
  }
  const hp = projectToScreen(her.head());
  spawnFloater(hp.x + 8, Math.max(14, hp.y - 4), "♪", "#c67d4b", 13);
}

// Standing beside a specific chat message or post to point at it and comment (side: -1 left, +1 right).
function pointAt(side) {
  if (!her || dragging || airborne || hangingOnIsland) return;
  clearDynamicStates();
  walking = false;
  sleeping = false;
  sittingOnLedge = false;
  shadow.visible = true;
  touched = performance.now();
  const s = Number(side) < 0 ? -1 : 1;
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: s * 0.58 });
  lookTarget = { yaw: s * 0.34, pitch: 0.04, until: performance.now() + 4500 };
  once(fresh(["beckon", "greet_01", "cheer_short"]));
  const hp = projectToScreen(her.head());
  spawnFloater(hp.x + s * 14, Math.max(16, hp.y + 4), s < 0 ? "👈" : "👉", "#c67d4b", 15);
}

function clearLedge() {
  if (!sittingOnLedge) return;
  sittingOnLedge = false;
  shadow.visible = true;
  touched = performance.now();
  if (!hangingOnIsland) her?.play("idle", { once: false, fade: 0.25 });
}

// Anticipation crouch before launching a parabolic jump onto another invisible ledge or slide.
function jumpStart(dir) {
  if (!her || dragging) return;
  const d = Number(dir) < 0 ? -1 : 1;
  walking = false;
  sleeping = false;
  sittingOnLedge = false;
  slidingOnRamp = 0;
  hangingOnIsland = false;
  islandMusicGroove = false;
  upsideDown = false;
  clearDynamicStates();
  touched = performance.now();
  squash = -0.16;
  squashVel = 1.4;
  bounceVel = 0.8;
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: d * 0.45 });
  her.play("idle", { once: false, fade: 0.14 });
}

// Sliding joyfully down an invisible sloped slide (dir: +1 down-right, -1 down-left; angleDeg: signed screen slope).
function slide(dir, angleDeg) {
  if (!her || dragging) return;
  resetDepthRun();
  const d = Number(dir) < 0 ? -1 : 1;
  const deg = THREE.MathUtils.clamp(Number(angleDeg) || d * 26, -40, 40);
  clearDynamicStates();
  slidingOnRamp = d;
  airborne = false;
  walking = false;
  sleeping = false;
  sittingOnLedge = false;
  shadow.visible = false;
  touched = performance.now();
  slideSparkAt = performance.now();

  const clip = d > 0 ? "slide" : "slide_l";
  const hasNative = her.has(clip);
  const tiltRad = -THREE.MathUtils.degToRad(deg) * (hasNative ? 0.78 : 0.62);
  // Lift seated body up to match PetService.SLIDE_Y_FRAC (0.72) and center outstretched boots + fluffy tail inside the window!
  const slopeExtraY = (Math.abs(deg) / 40) * 0.08;
  const slideX = hasNative ? -d * 0.14 : -d * 0.06;
  const slideY = hasNative ? (0.28 + slopeExtraY) : 0.24;
  camZoom = 1.08;
  camZoomGoal = 1.08;
  applyCamera();
  cur.x = slideX;
  cur.y = slideY;
  setPoseGoal({ x: slideX, y: slideY, rz: tiltRad, ry: hasNative ? 0 : d * 0.68 });
  applyPose();
  her.play(hasNative ? clip : "sit", { once: false, fade: 0.16 });
  const hp = projectToScreen(her.head());
  spawnFloater(hp.x - d * 8, Math.max(16, hp.y - 4), "✨", "#e08a3e", 14);
}

function slideEnd(airborneAfter) {
  if (!slidingOnRamp) return;
  const prevDir = slidingOnRamp;
  slidingOnRamp = 0;
  touched = performance.now();
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
  if (airborneAfter) {
    airborne = true;
    airDir = prevDir * 0.7;
    shadow.visible = false;
    her?.play("idle", { once: false, fade: 0.16 });
  } else {
    shadow.visible = true;
    her?.play("idle", { once: false, fade: 0.25 });
  }
}

// Asleep on her own: after a while she wakes up and stretches, unless someone already woke her.
function wakeLater() {
  const at = performance.now();
  setTimeout(() => {
    if (!sleeping || lastPoke > at || dragging) return;
    sleeping = false;
    once(fresh(["stretch_a", "relax_shift"]));
  }, rand(40, 90) * 1000);
}

// ---- Tight Body-Only Raycast Tapping ----

const raycaster = new THREE.Raycaster();
renderer.domElement.addEventListener("click", (e) => {
  if (!her || !hitBox || dragging) return;
  touched = performance.now();
  lastPoke = touched;
  if (walking) { // the app stops moving the window when it hears of the tap
    walking = false;
    setPoseGoal({ ...goal, ry: 0.15 });
  }
  const r = renderer.domElement.getBoundingClientRect();
  const sx = e.clientX - r.left;
  const sy = e.clientY - r.top;

  if (mode === "hide_seek") {
    app?.onPeekTapped?.();
    enterMode("climbed", edge);
    return;
  }

  raycaster.setFromCamera(
    new THREE.Vector2((sx / r.width) * 2 - 1, -(sy / r.height) * 2 + 1),
    camera,
  );
  if (raycaster.intersectObject(hitBox).length === 0) return;

  lookAtScreen(sx, sy, 2000);

  if (mode === "peek") {
    app?.onPeekTapped?.();
    enterMode("climbed", edge);
    return;
  }

  if (sleeping) {
    sleeping = false;
    sittingOnLedge = false;
    once(her.has("stretch_yawn") ? "stretch_yawn" : "relax_shift");
    app?.onTouchEvent?.("wake_up");
    return;
  }

  // Rapid-poke detection (3+ taps within 2.4s)
  const now = performance.now();
  pokeTimes = pokeTimes.filter((t) => now - t < 2400);
  pokeTimes.push(now);
  if (pokeTimes.length >= 3) {
    pokeTimes = [];
    her.triggerEarTwitch();
    if (!hangingOnIsland) once(fresh(["angry_01", "complain_short", "scared_01"]));
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 10, hp.y - 2, "💢", "#d95b43", 14);
    app?.onTouchEvent?.("rapid_poke");
    return;
  }

  // Head pat (top ~30% of body) vs Hand hold (direct touch on projected hand!) vs Daydream mutual gaze vs body tap
  const headPos = projectToScreen(her.head());
  const isHeadTap = sy < headPos.y + viewH * 0.08;
  if (isHeadTap) {
    if (quietMode && quietScene === "daydream") {
      // Module 09 · Gentle calm eye-contact during daydream without breaking quiet mood
      startGlassInteract("gaze", 4200);
      app?.onTouchEvent?.("gaze");
      return;
    }
    her.triggerHappyEyes(2700);
    if (!hangingOnIsland && !quietMode) once(fresh(["heart_short", "laugh_short2", "laugh_short"]));
    spawnFloater(headPos.x, Math.max(14, headPos.y - 6), "♥", "#e2557a", 16);
    app?.onTouchEvent?.("head_pat");
    return;
  }

  // Direct hand-region touch -> Hold Hand ("牵手") strictly from hand region, preserving head pat, body tap & drag!
  const handBones = [her.bones.rightHand, her.bones.leftHand].filter(Boolean);
  const handHitR = Math.max(22, Math.min(viewW, viewH) * 0.145);
  let tappedHand = false;
  for (const hb of handBones) {
    const hp2 = projectToScreen(hb.getWorldPosition(new THREE.Vector3()));
    if (Math.hypot(sx - hp2.x, sy - hp2.y) <= handHitR) {
      tappedHand = true;
      break;
    }
  }
  if (tappedHand && !hangingOnIsland) {
    startGlassInteract("hold_hand", 3600);
    app?.onTouchEvent?.("hold_hand");
    return;
  }

  her.triggerEarTwitch();
  if (!hangingOnIsland && !quietMode) once(fresh(["greet_01", "beckon", "laugh_short"]));
  app?.onBodyTapped?.();
});

document.addEventListener("contextmenu", (e) => {
  e.preventDefault();
  app?.menu?.();
});

// ---- Life while nobody touches her ----
// Every 6–13 s a small thing (a weight shift, a look round, a stretch); every 45–90 s a bigger one; every 25–60 s
// she asks the app to stroll along the bottom of the screen (it says no when she is not standing there).

function free() {
  return her && !quietMode && !fishingPhase && !dragging && !airborne && !walking && !slidingOnRamp && !tiltSlidingDir && !skatingDir &&
    !hangingOnIsland && !upsideDown && !sleeping && !sittingOnLedge && !sideLeanDir &&
    Math.abs(tiltVal) < 0.16 && scrollLookAmt < 0.05 &&
    (mode === "float" || mode === "climbed") && her.current?.loop !== THREE.LoopOnce &&
    performance.now() - lastPoke > 5000;
}

// Even while sitting on a ledge or leaning against a screen edge, she can decide to get up and roam again!
function canStrollNow() {
  return her && !quietMode && !fishingPhase && !dragging && !airborne && !walking && !slidingOnRamp && !tiltSlidingDir && !skatingDir &&
    !hangingOnIsland && !upsideDown && !sleeping &&
    Math.abs(tiltVal) < 0.16 && scrollLookAmt < 0.05 &&
    (mode === "float" || mode === "climbed") &&
    performance.now() - lastPoke > 5000;
}

async function ambientLife() {
  let nextBig = performance.now() + rand(45, 90) * 1000;
  let nextStroll = performance.now() + rand(14, 28) * 1000;
  for (;;) {
    await sleep(rand(6, 12) * 1000);
    const now = performance.now();
    const m = M();
    if (now > nextStroll && isStandingMode() && canStrollNow()) {
      nextStroll = now + rand(20, 44) * 1000 * m.stroll;
      app?.wantStroll?.();
      continue;
    }
    if (!free()) continue;
    // Sleepy and low on energy: now and then she sits down and dozes off (she wakes by herself later).
    if (m.doze && energy < 0.5 && isStandingMode() && Math.random() < 0.25) {
      performAction("sit_rest");
      continue;
    }
    if (now > nextBig) {
      nextBig = now + rand(45, 90) * 1000 * m.big;
      const clip = fresh(BIG);
      if (clip.startsWith("sing")) {
        const hp = projectToScreen(her.head());
        spawnFloater(hp.x - 10, hp.y - 4, "♪", "#c67d4b", 15);
      }
      await once(clip);
      continue;
    }
    if (musicPlaying && Math.random() < 0.42) {
      const clip = fresh(["sing_short", "sing_short2", "clap_short"]);
      const hp = projectToScreen(her.head());
      spawnFloater(hp.x - 10, Math.max(14, hp.y - 4), "♪", "#c67d4b", 15);
      await once(clip);
      continue;
    }
    if (m.hop && Math.random() < m.hop) { // a little bounce on the spot
      bounceVel = 1.1 + Math.random() * 0.5;
      squashVel = 0.8;
      touched = performance.now();
      continue;
    }
    await once(fresh(m.micro));
  }
}

// ---- Mood and talking ----

function setMood(next, e) {
  const n = Number(e);
  if (Number.isFinite(n)) energy = THREE.MathUtils.clamp(n, 0, 1);
  const normalized = next === "lonely" ? "cozy" : next;
  const m = MOODS[normalized] ? normalized : "calm";
  if (m === mood) return;
  mood = m;
  touched = performance.now(); // ease into the new pose at full frame rate
}

// What she does when she has just said something in this mood (once, if she is not busy with a clip).
const SHOW = {
  happy:     { clips: ["heart_short", "laugh_short", "laugh_short2"], fx: ["♥", "#e2557a"] },
  excited:   { clips: ["cheer_short", "clap_short"], fx: ["✨", "#d9a21b"], hop: true },
  shy:       { clips: [], fx: ["///", "#e07a93"] },
  sleepy:    { clips: ["stretch_a"], fx: ["z", "#7d8da6"] },
  sulky:     { clips: ["complain_short", "angry_01"], fx: ["💢", "#d95b43"] },
  surprised: { clips: ["scared_01"], fx: ["!", "#d97757"], hop: true },
  sad:       { clips: [], fx: ["💧", "#6f9bd1"] },
  cozy:      { clips: ["relax_shift"], fx: ["☁️", "#6bb38e"] },
};

function showMood() {
  const s = SHOW[mood];
  if (!s || !her) return;
  emphasisUntil = performance.now() + 2600;
  if (s.fx) {
    const hp = projectToScreen(her.head());
    spawnFloater(hp.x + 12, Math.max(14, hp.y - 4), s.fx[0], s.fx[1], 14);
  }
  // Never break Dynamic Island grip, sliding, skating, walking, or upside-down with standing reaction clips!
  if (hangingOnIsland) {
    if (mood === "happy" || mood === "excited") her.triggerHappyEyes(2200);
    if (s.hop) islandAngVel = THREE.MathUtils.clamp(islandAngVel + (Math.random() < 0.5 ? 1.1 : -1.1), -3.2, 3.2);
    return;
  }
  if (slidingOnRamp !== 0 || tiltSlidingDir !== 0 || skatingDir !== 0 || upsideDown || walking) return;
  if (s.hop) { bounceVel = 1.4; squashVel = 1.0; }
  if (s.clips.length) once(fresh(s.clips));
}

// Her words are up for about ms: she nods along. express: the words just set her mood, so she shows it too.
function talk(ms, express) {
  const now = performance.now();
  talkStart = now;
  talkUntil = now + THREE.MathUtils.clamp(Number(ms) || 1500, 600, 4000);
  touched = now;
  if (!her || dragging || airborne || sleeping || mode === "peek" || mode === "retreat") return;
  if (express && (hangingOnIsland || her.current?.loop !== THREE.LoopOnce)) showMood();
}

// The nod while talking: small pitch beats like syllables, a slow tilt, fading in and out.
function talkNod(now) {
  if (now >= talkUntil) return null;
  const t = (now - talkStart) / 1000;
  const fade = Math.min(1, t / 0.2, (talkUntil - now) / 300);
  return {
    pitch: (Math.abs(Math.sin(t * 5.2)) * 0.07 - 0.03) * fade,
    roll: Math.sin(t * 1.9) * 0.07 * fade,
    yaw: Math.sin(t * 1.1) * 0.05 * fade,
  };
}

// Expressive 3D head whip for "看看这边！" (Look That Way): dir = "up" | "down" | "left" | "right"
function lookDir(dir) {
  if (!her) return;
  sleeping = false;
  touched = performance.now();
  const d = String(dir || "").toLowerCase();
  let yaw = 0, pitch = 0, roll = 0, lean = 0, bodyRy = 0.15, bodyY = 0, mx = 0, my = 0, icon = "✨";
  if (d === "left") {
    yaw = -0.45; roll = -0.18; lean = 0.24; bodyRy = -0.72; mx = -1.2; icon = "⬅️";
  } else if (d === "right") {
    yaw = 0.45; roll = 0.18; lean = -0.24; bodyRy = 0.78; mx = 1.2; icon = "➡️";
  } else if (d === "up") {
    pitch = -0.42; bodyRy = 0.12; bodyY = 0.04; my = 1.0; icon = "⬆️";
  } else if (d === "down") {
    pitch = 0.42; bodyRy = 0.12; bodyY = -0.05; my = -1.0; icon = "⬇️";
  }
  gameLook = { yaw, pitch, roll, lean, moveX: mx, moveY: my, until: performance.now() + 1450 };
  her.triggerEarTwitch(d === "left" ? -1 : 1);
  if (!hangingOnIsland) setPoseGoal({ x: 0, y: bodyY, rz: 0, ry: bodyRy });
  const hp = projectToScreen(her.head());
  const fx = d === "left" ? hp.x - 36 : d === "right" ? hp.x + 36 : hp.x + 34;
  spawnFloater(THREE.MathUtils.clamp(fx, 20, viewW - 20), Math.max(20, hp.y - 26), icon, "#7d63d9", 17);
  setTimeout(() => {
    if (performance.now() >= gameLook.until - 80 && !dragging && !walking && !slidingOnRamp && !hangingOnIsland && !tiltSlidingDir && !skatingDir) {
      setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
    }
  }, 1500);
}

// Vertical screen-scroll look-up / look-down reaction (vel: -1..+1; positive = finger swiped UP -> look UP!)
function onScroll(vel) {
  if (!her || dragging || airborne || slidingOnRamp || tiltSlidingDir || upsideDown) return;
  if (!isStandingMode() && !hangingOnIsland) return;
  if (mode === "climbed") mode = "float";
  const v = THREE.MathUtils.clamp(Number(vel) || 0, -1, 1);
  if (Math.abs(v) < 0.05) return;
  const now = performance.now();
  touched = now;
  sleeping = false;
  const dir = v > 0 ? 1 : -1;
  const mag = THREE.MathUtils.clamp(Math.abs(v), 0.15, 1);
  scrollImpulse = THREE.MathUtils.clamp(scrollImpulse * 0.45 + v * 0.85, -1, 1);
  scrollLookDir = dir;
  scrollLookAmt = THREE.MathUtils.clamp(Math.max(scrollLookAmt * 0.65, 0.56 + mag * 0.44), 0, 1);
  scrollLookHoldUntil = now + 560 + mag * 340;
  if (!hangingOnIsland) {
    bounceVel = THREE.MathUtils.clamp(bounceVel + dir * 0.36 * mag, -0.9, 0.9);
  }
  if (mag > 0.68) {
    her.triggerEarTwitch(dir);
    if (now - scrollFxAt > 1500) {
      scrollFxAt = now;
      const hp = projectToScreen(her.head());
      spawnFloater(
        THREE.MathUtils.clamp(hp.x + (dir > 0 ? 34 : -34), 16, viewW - 16),
        Math.max(16, hp.y - 26),
        "💨",
        "#8c7a6b",
        13,
      );
    }
  }
}

// Horizontal screen-swipe ice-skating glide (dir: -1 left, +1 right; speedNorm: 0..1)
function onSkate(dir, speedNorm = 0.72) {
  if (!her || dragging || airborne || slidingOnRamp || tiltSlidingDir || hangingOnIsland || upsideDown || !isStandingMode()) return;
  if (mode === "climbed") mode = "float";
  const d = Number(dir) < 0 ? -1 : 1;
  const spd = THREE.MathUtils.clamp(Number(speedNorm) || 0.72, 0.30, 1.0);
  const now = performance.now();
  const changed = skatingDir !== d;
  touched = now;
  sleeping = false;
  walking = false;
  sittingOnLedge = false;
  skatingDir = d;
  skatingSpeed = THREE.MathUtils.clamp(Math.max(skatingSpeed * 0.55, spd), 0.30, 1.0);
  skateHoldUntil = now + 460;
  if (her.playing !== "idle") {
    her.play("idle", { once: false, fade: 0.14 });
  }
  setPoseGoal({ x: 0, y: 0, rz: -d * 0.15 * skatingSpeed, ry: d * 0.62 });
  if (changed) {
    squash = -0.07;
    squashVel = 0.55;
    bounceVel = 0.48;
    her.triggerEarTwitch(d);
    app?.sfx?.("skate");
    skateFxAt = now;
    const fxX = THREE.MathUtils.clamp(viewW * (d > 0 ? 0.28 : 0.72), 14, viewW - 14);
    spawnFloater(fxX, viewH * 0.84, Math.random() < 0.55 ? "❄️" : "✨", "#7cc6ee", 13);
  }
}

function skateEnd() {
  if (!skatingDir) return;
  const now = performance.now();
  skateHoldUntil = Math.min(skateHoldUntil, now + 120);
  touched = now;
}

// Continuous phone gravity tilt (-1 tilted left .. +1 tilted right)
function setTilt(tx) {
  const v = THREE.MathUtils.clamp(Number(tx) || 0, -1, 1);
  tiltGoal = Math.abs(v) < 0.12 ? 0 : v;
  if (Math.abs(tiltGoal - tiltVal) > 0.03) touched = performance.now();
}

// Real gravity-driven slide & edge wall-brace while phone is tilted steeply!
function setTiltSlide(dir, speedNorm = 0.7, atWall = false) {
  if (!her || dragging || airborne || slidingOnRamp || hangingOnIsland || upsideDown) return;
  const d = Number(dir) > 0 ? 1 : Number(dir) < 0 ? -1 : 0;
  const wall = Boolean(atWall);
  const now = performance.now();
  touched = now;
  if (d === 0) {
    if (tiltSlidingDir === 0) return;
    const wasLong = now - tiltSlideStartedAt > 420;
    tiltSlidingDir = 0;
    tiltSlideSpeed = 0;
    tiltAtWall = false;
    shadow.visible = true;
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
    squash = -0.09;
    squashVel = 0;
    bounceVel = -0.45;
    if (wasLong && !dragging && !airborne) {
      once(fresh(["relax_shift", "look_a"]));
    } else {
      her.play(restPoseName(), { once: false, fade: 0.22 });
    }
    return;
  }

  const prevDir = tiltSlidingDir;
  const prevWall = tiltAtWall;
  sleeping = false;
  walking = false;
  sittingOnLedge = false;
  skatingDir = 0;
  skatingSpeed = 0;
  if (prevDir === 0) tiltSlideStartedAt = now;
  tiltSlidingDir = d;
  tiltSlideSpeed = THREE.MathUtils.clamp(Number(speedNorm) || 0.7, 0.15, 1.0);
  tiltAtWall = wall;

  if (wall) {
    shadow.visible = true;
    if (!prevWall) {
      squash = -0.11;
      squashVel = 0;
      swayVel = -d * 1.5;
      bounceVel = 0.55;
      her.triggerEarTwitch(-d);
      const hp = projectToScreen(her.head());
      spawnFloater(THREE.MathUtils.clamp(hp.x + d * 12, 16, viewW - 16), Math.max(14, hp.y - 4), "💫", "#e08a3e", 14);
    }
    if (her.playing !== "idle") {
      her.play("idle", { once: false, fade: 0.16 });
    }
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: -d * 0.24 });
  } else {
    shadow.visible = false;
    const clip = d > 0 ? "slide" : "slide_l";
    const hasNative = her.has(clip);
    const tiltRad = -THREE.MathUtils.clamp(tiltVal || d * 0.58, -1, 1) * 0.24;
    const sx = hasNative ? -d * 0.10 : -d * 0.05;
    const sy = hasNative ? 0.13 : 0.10;
    setPoseGoal({ x: sx, y: sy, rz: tiltRad, ry: hasNative ? 0 : d * 0.52 });
    if (hasNative && her.playing !== clip) {
      her.play(clip, { once: false, fade: 0.15 });
    } else if (!hasNative && her.playing !== "sit") {
      her.play("sit", { once: false, fade: 0.15 });
    }
    if (prevDir !== d || prevWall) {
      her.triggerEarTwitch(d);
      tiltSlideFxAt = now;
      const hp = projectToScreen(her.head());
      spawnFloater(THREE.MathUtils.clamp(hp.x - d * 12, 16, viewW - 16), Math.max(14, hp.y - 2), "💨", "#8c7a6b", 14);
    }
  }
}

// 180° Upside-Down Phone Flip!
function setFlip(inverted) {
  const next = Boolean(inverted);
  if (next === upsideDown) return;
  upsideDown = next;
  clearDynamicStates();
  touched = performance.now();
  if (!her) return;
  if (upsideDown) {
    sleeping = false;
    walking = false;
    sittingOnLedge = false;
    shadow.visible = false;
    flipFxAt = performance.now();
    setPoseGoal({ x: 0, y: HEIGHT * 1.02, rz: Math.PI, ry: 0.06 });
    her.triggerEarTwitch();
    her.play(her.has("scared_01") ? "scared_01" : "complain_short", { once: true, fade: 0.2 });
    spawnFloater(viewW * 0.62, viewH * 0.36, "💫", "#e08a3e", 15);
  } else {
    shadow.visible = true;
    setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
    squash = -0.10;
    squashVel = 0;
    bounceVel = -0.8;
    once(fresh(["relax_shift", "look_a"]));
  }
}

// Dynamic Island ("灵动岛") two-handed bar hang + real gravity pendulum swing!
function islandHang(musicMode = false, initialImpulse = 0) {
  if (!her) return;
  resetDepthRun();
  dragging = false;
  airborne = false;
  walking = false;
  slidingOnRamp = 0;
  upsideDown = false;
  sleeping = false;
  sittingOnLedge = false;
  clearDynamicStates();
  mode = "float";
  hangingOnIsland = true;
  islandMusicGroove = Boolean(musicMode);
  shadow.visible = false;
  touched = performance.now();
  islandMusicFxAt = performance.now();

  const imp = THREE.MathUtils.clamp(Number(initialImpulse) || 0, -2.6, 2.6);
  islandAngVel = THREE.MathUtils.clamp(islandAngVel + (imp || (Math.random() < 0.5 ? 0.95 : -0.95)), -2.8, 2.8);
  bounceVel = -0.65;
  squash = 0.08;
  squashVel = 0;

  // Auto-calibrate exact scaled hand-grip height from her live skeleton once island_hang settles!
  islandPivotCalibrated = false;
  const scaleY = her.body?.scale?.y || 1;
  islandPivotY = Math.min(HEIGHT * 1.05, 1.32 * scaleY);

  // Frame cleanly so her curled overhead fingers sit right at ~13% from window top (exact Dynamic Island bottom edge!)
  // while both kicking boots & fluffy tail stay 100% inside the frame even during pendulum swings!
  camZoomGoal = 1.04;
  camZoom = 1.04;
  applyCamera();
  setPoseGoal({ x: 0, y: 0.24, rz: 0, ry: 0.06 });
  cur.y = 0.24;
  applyPose();
  if (her.has("island_hang")) {
    her.play("island_hang", { once: false, fade: 0.16 });
  } else {
    her.play("idle", { once: false, fade: 0.16 });
  }
  her.triggerHappyEyes(2200);
  spawnFloater(viewW * 0.5 + 14, viewH * 0.24, islandMusicGroove ? "🎵" : "✨", "#e08a3e", 15);
}

function islandSwing(tiltX = 0, kickVel = 0) {
  if (!hangingOnIsland) return;
  const tx = THREE.MathUtils.clamp(Number(tiltX) || 0, -1, 1);
  islandTiltTarget = Math.abs(tx) < 0.10 ? 0 : tx;
  const kv = THREE.MathUtils.clamp(Number(kickVel) || 0, -3.5, 3.5);
  if (Math.abs(kv) > 0.01) {
    islandAngVel = THREE.MathUtils.clamp(islandAngVel + kv, -3.4, 3.4);
    touched = performance.now();
  }
  if (Math.abs(islandTiltTarget) > 0.10) touched = performance.now();
}

function islandSetMusic(on) {
  islandMusicGroove = Boolean(on);
  if (hangingOnIsland && islandMusicGroove) {
    islandMusicFxAt = performance.now();
    touched = performance.now();
  }
}

function islandDrop() {
  if (!hangingOnIsland) return;
  const swingDir = THREE.MathUtils.clamp(islandAngVel * 0.5 + islandAngle * 1.4, -1, 1);
  hangingOnIsland = false;
  islandMusicGroove = false;
  islandAngle = 0;
  islandAngVel = 0;
  islandTiltTarget = 0;
  airborne = true;
  airDir = swingDir;
  shadow.visible = false;
  touched = performance.now();
  setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
  her?.triggerEarTwitch();
  her?.play("idle", { once: false, fade: 0.14 });
}

// ---- Kotlin -> JS API ----

let pendingInit = null;
window.nookling = {
  setAwake: (yes) => loop.setAwake(Boolean(yes)),
  setMode: (nextMode, nextEdge) => {
    if (!her) {
      pendingInit = { nextMode, nextEdge };
      return;
    }
    enterMode(nextMode, nextEdge);
  },
  setStandingMode: () => {
    if (mode === "climbed") mode = "float";
  },
  setAccessories: (raw) => {
    const list = Array.isArray(raw)
      ? raw
      : String(raw || "").split(",").map((s) => s.trim()).filter(Boolean);
    her?.setAccessories?.(list);
    touched = performance.now();
  },
  setDepthRunPreview: (kind, progress) => {
    if (!her) return;
    resetDepthRun();
    if (kind !== "in" && kind !== "out") {
      mode = "float";
      applyPose();
      return;
    }
    mode = kind === "in" ? "run_in" : "run_out";
    depthRunKind = kind;
    depthRunDur = kind === "in" ? 1.58 : 1.48;
    depthRunStartRy = 0.14;
    depthRunT = THREE.MathUtils.clamp(Number(progress) || 0, 0, 1) * depthRunDur;
    depthRunFrozen = true;
    her.play(her.has("walk") ? "walk" : "idle", { once: false, fade: 0 });
    updateDepthRun(0);
    applyPose();
  },
  perform: performAction,
  onDragStart,
  onDragMove,
  onDragEnd,
  air,
  land,
  walk,
  walkEnd,
  leanSide,
  clearSideLean,
  sitOnSpot,
  pointAt,
  clearLedge,
  jumpStart,
  slide,
  slideEnd,
  onScroll,
  onSkate,
  skateEnd,
  setTilt,
  setTiltSlide,
  setFlip,
  islandHang,
  islandSwing,
  islandSetMusic,
  islandDrop,
  setMusic: (on) => {
    const next = Boolean(on);
    if (next === musicPlaying) return;
    musicPlaying = next;
    musicNoteAt = 0;
    touched = performance.now();
  },
  startGlassInteract: (kind, durationMs = 7500) => startGlassInteract(kind, durationMs),
  setGlassPalmAligned: (aligned) => {
    glassPalmAligned = Boolean(aligned);
    if (glassPalmAligned && her) {
      her.triggerHappyEyes?.(3600);
      const hp = projectToScreen(her.head());
      spawnFloater(hp.x, Math.max(14, hp.y - 8), "♥", "#e27848", 16);
    }
  },
  setNapBlanket: (on) => {
    napBlanketOn = Boolean(on);
    her?.setNapBlanketVisible?.(napBlanketOn);
    if (napBlanketOn && her) {
      her.triggerHappyEyes?.(2800);
      const hp = projectToScreen(her.head());
      spawnFloater(hp.x, Math.max(14, hp.y - 8), "🌙", "#e6b45a", 15);
    }
  },
  queryHandAnchor: () => reportHandAnchor(true),
  setFishingState: (phase, fishJsonStr = "") => applyFishingState(phase, fishJsonStr || null),
  setOrbitFish: (jsonStr) => {
    try {
      const list = typeof jsonStr === "string" ? JSON.parse(jsonStr) : (Array.isArray(jsonStr) ? jsonStr : []);
      orbitFishCount = Array.isArray(list) ? list.length : 0;
      her?.setOrbitFish?.(list);
      touched = performance.now();
    } catch {}
  },
  setQuietCompanion: (active, sceneId = "reading") => {
    const nextActive = Boolean(active);
    const nextScene = nextActive ? (String(sceneId || "reading").trim() || "reading") : "";
    quietMode = nextActive;
    quietScene = nextScene;
    quietFxAt = 0;
    touched = performance.now();
    if (!her) return;
    if (quietMode) {
      sleeping = false;
      walking = false;
      clearDynamicStates();
      if (mode === "climbed") mode = "float";
      sittingOnLedge = true;
      shadow.visible = false;
      setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.04 });
      her.setQuietScene?.(quietScene);
      her.play(quietClipName(quietScene), { once: false, fade: 0.24 });
    } else {
      her.setQuietScene?.("");
      sittingOnLedge = false;
      shadow.visible = true;
      setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
      if (!dragging && !airborne && !hangingOnIsland && !upsideDown) {
        her.play("idle", { once: false, fade: 0.24 });
      }
    }
  },
  cleanSweep: (durationMs = 2350) => {
    if (!her) return;
    sleeping = false;
    sittingOnLedge = false;
    walking = false;
    if (mode === "climbed") mode = "float";
    goal.ry = 0.06;
    animating = true;
    her.play("idle", { once: false, fade: 0.14 });
    her.setCleanBroomVisible?.(true);
    her.triggerHappyEyes?.(durationMs + 500);
    cleanSweepUntil = performance.now() + Math.max(800, Number(durationMs) || 2350);
    cleanFxAt = 0;
    touched = performance.now();
  },
  cleanFinish: () => {
    cleanSweepUntil = 0;
    if (!her) return;
    her.setCleanBroomVisible?.(false);
    her.triggerHappyEyes?.(2800);
    const clip = fresh(["cheer_short", "clap_short", "heart_short"]);
    once(clip);
    const hp = projectToScreen(her.head());
    for (let i = 0; i < 4; i++) {
      spawnFloater(hp.x + rand(-24, 24), Math.max(14, hp.y + rand(-8, 12)), i % 2 === 0 ? "✨" : "🌟", i % 2 === 0 ? "#45cfa6" : "#f2b838", 16);
    }
    touched = performance.now();
  },
  setMood,
  talk,
  lookDir,
};

// ---- Main Loop ----

const loop = drawLoop((dt) => {
  elapsed += dt;

  if (animating) {
    const k = Math.min(1, dt * 8.5);
    cur.x += (goal.x - cur.x) * k;
    cur.y += (goal.y - cur.y) * k;
    cur.rz += (goal.rz - cur.rz) * k;
    cur.ry += (goal.ry - cur.ry) * k;
    const diff = Math.abs(goal.x - cur.x) + Math.abs(goal.y - cur.y) + Math.abs(goal.rz - cur.rz);
    if (diff < 0.008) {
      Object.assign(cur, goal);
      animating = false;
      if (mode === "retreat" && !retreatNotified) {
        retreatNotified = true;
        app?.onRetreated?.();
      }
    }
  }

  // Decay drag velocity smoothly when finger pauses mid-air
  if (dragging) {
    dragVx *= Math.pow(0.08, dt);
    dragVy *= Math.pow(0.08, dt);
    kickPhase += dt * (4.6 + Math.min(4, Math.hypot(dragVx, dragVy) * 0.08));
  }

  // Spring pendulum sway + directional yaw turn when dragging left vs right!
  const stiffness = dragging ? 16 : 28;
  const damping = dragging ? 5.5 : 7.8;
  swayVel += (-swayAngle * stiffness - swayVel * damping) * dt;
  swayAngle += swayVel * dt;
  if (Math.abs(swayAngle) < 0.0005 && Math.abs(swayVel) < 0.0005) { swayAngle = 0; swayVel = 0; }

  const targetTurnY = dragging && !clinging ? THREE.MathUtils.clamp(dragVx * 0.015, -0.52, 0.52) : 0;
  dragTurnY += (targetTurnY - dragTurnY) * Math.min(1, dt * 10);

  squashVel += (-squash * 180 - squashVel * 14) * dt;
  squash += squashVel * dt;
  if (Math.abs(squash) < 0.0008 && Math.abs(squashVel) < 0.0008) { squash = 0; squashVel = 0; }

  if (airborne || upsideDown) kickPhase += dt * (upsideDown ? 8.2 : 7.5);
  if (hangingOnIsland) {
    // True gravity-driven pendulum around her overhead hands gripping the Dynamic Island!
    const eqAngle = THREE.MathUtils.clamp(islandTiltTarget * 0.24, -0.25, 0.25);
    const grooveAmp = islandMusicGroove || musicPlaying ? 0.065 : 0.026;
    const grooveFreq = islandMusicGroove || musicPlaying ? 5.2 : 2.15;
    const naturalSway = Math.sin(elapsed * grooveFreq) * grooveAmp;
    islandAngVel += ((eqAngle + naturalSway - islandAngle) * 14.5 - islandAngVel * 2.4) * dt;
    islandAngle = THREE.MathUtils.clamp(islandAngle + islandAngVel * dt, -0.28, 0.28);
  }
  scrollImpulse *= Math.pow(0.03, dt);
  if (Math.abs(scrollImpulse) < 0.004) scrollImpulse = 0;
  const nowFrame = performance.now();
  if (scrollLookAmt > 0 && nowFrame > scrollLookHoldUntil) {
    scrollLookAmt *= Math.pow(0.05, dt);
    if (scrollLookAmt < 0.015) {
      scrollLookAmt = 0;
      scrollLookDir = 0;
    }
  }
  if (skatingDir !== 0) {
    skatePhase += dt * (4.8 + skatingSpeed * 3.8);
    if (nowFrame > skateHoldUntil) {
      skatingSpeed *= Math.pow(0.025, dt);
      if (skatingSpeed < 0.05) {
        skatingDir = 0;
        skatingSpeed = 0;
        setPoseGoal({ x: 0, y: 0, rz: 0, ry: 0.15 });
      }
    }
  }
  tiltVal += (tiltGoal - tiltVal) * Math.min(1, dt * 8);
  if (Math.abs(tiltGoal - tiltVal) < 0.002) tiltVal = tiltGoal;

  // Sulky turns her body away a little, shy a little aside; not while she is moving or peeking.
  const still = !dragging && !airborne && !walking && !slidingOnRamp && !tiltSlidingDir && !skatingDir &&
    !hangingOnIsland && !upsideDown && Math.abs(tiltVal) < 0.16 && (mode === "float" || mode === "climbed");
  const turnGoal = still ? M().turn * (nowFrame < emphasisUntil ? 1.15 : 1) : 0;
  moodTurn += (turnGoal - moodTurn) * Math.min(1, dt * 3);
  if (Math.abs(turnGoal - moodTurn) < 0.002) moodTurn = turnGoal;
  if (her) {
    her.mixer.timeScale = depthRunKind === "in" ? 1.72
      : depthRunKind === "out" ? 1.92
      : hangingOnIsland
      ? (islandMusicGroove || musicPlaying ? 1.24 : 1.0)
      : walking ? walkPace
      : (dragging || airborne || slidingOnRamp || tiltSlidingDir || skatingDir || upsideDown ? 1 : M().speed * (0.94 + energy * 0.1));
  }
  bounceVel += (-bounceY * 65 - bounceVel * 10) * dt;
  bounceY += bounceVel * dt;
  if (Math.abs(bounceY) < 0.001 && Math.abs(bounceVel) < 0.001) { bounceY = 0; bounceVel = 0; }

  updateDepthRun(dt);
  applyPose();

  const oneShotPlaying = her?.current?.loop === THREE.LoopOnce && mode !== "peek" && mode !== "hide_seek";
  camZoomGoal = slidingOnRamp !== 0 ? 1.08
    : (tiltSlidingDir !== 0 && !tiltAtWall) ? 1.08
    : hangingOnIsland ? 1.04
    : upsideDown ? 1.06
    : skatingDir !== 0 ? 1.06
    : (quietMode && quietScene === "work_desk" && !dragging && !airborne) ? 1.08
    : fishingPhase ? 1.24
    : orbitFishCount > 0 ? 1.16
    : (popping || oneShotPlaying) ? 1.06
    : Math.abs(tiltVal) > 0.22 ? 1.05
    : 1;
  if (Math.abs(camZoom - camZoomGoal) > 0.001) {
    camZoom += (camZoomGoal - camZoom) * Math.min(1, dt * 11);
    if (Math.abs(camZoom - camZoomGoal) <= 0.001) camZoom = camZoomGoal;
    applyCamera();
  }

  if (her) {
    const now = nowFrame;
    // Ironclad Dynamic Island grip invariant: NEVER let arms leave the Dynamic Island while hanging!
    if (hangingOnIsland && her.has("island_hang") && her.playing !== "island_hang") {
      her.play("island_hang", { once: false, fade: 0.12 });
    }
    const zeroBody = {
      spineLean: 0, spinePitch: 0, spineYaw: 0,
      armGrip: "", dangle: 0, dragDir: 0, kickPhase: 0,
      tiltBalance: 0, tiltWall: 0, musicGroove: 0, broomSweep: 0,
      quietScene: "",
      glassInteract: "", glassPulse: 0,
      skateDir: 0, skateAmt: 0, skatePhase: 0,
    };
    if (depthRunKind === "in") {
      her.setOverlay({
        ...zeroBody,
        headYaw: Math.sin(depthRunT * 6.5) * 0.10,
        headPitch: -0.06,
        headRoll: Math.sin(depthRunT * 13.5) * 0.06,
        spinePitch: -0.14,
        tailSpeed: 1.9,
        tailAmp: 1.35,
        moveX: Math.sin(depthRunT * 13.5) * 0.35,
        moveY: 0.55,
        eyeMode: "happy",
      });
    } else if (depthRunKind === "out") {
      her.setOverlay({
        ...zeroBody,
        headYaw: 0,
        headPitch: -0.04,
        headRoll: Math.sin(depthRunT * 15.0) * 0.06,
        spinePitch: -0.18,
        tailSpeed: 2.15,
        tailAmp: 1.48,
        moveX: Math.sin(depthRunT * 15.0) * 0.4,
        moveY: -0.78,
        eyeMode: "auto",
      });
    } else if (airborne) {
      her.setOverlay({
        ...zeroBody,
        headYaw: airDir * 0.3, headPitch: 0.16, headRoll: -airDir * 0.12,
        dangle: 1, dragDir: airDir, kickPhase,
        moveX: airDir * 1.1, moveY: 0.75, eyeMode: "auto",
      });
    } else if (slidingOnRamp !== 0) {
      const hasNativeSlide = her.playing === "slide" || her.playing === "slide_l";
      if (now - slideSparkAt > 360) {
        slideSparkAt = now;
        const hp = projectToScreen(her.head());
        spawnFloater(hp.x - slidingOnRamp * 12, hp.y + 8, Math.random() < 0.5 ? "✨" : "💨", "#e08a3e", 12);
      }
      her.setOverlay(hasNativeSlide ? {
        ...zeroBody,
        headYaw: 0, headPitch: 0, headRoll: 0,
        moveX: slidingOnRamp * 1.15, moveY: 0.35, eyeMode: "happy",
      } : {
        ...zeroBody,
        headYaw: slidingOnRamp * 0.22 + Math.sin(elapsed * 4.5) * 0.06,
        headPitch: -0.06,
        headRoll: -slidingOnRamp * 0.08,
        moveX: slidingOnRamp * 1.15, moveY: 0.35, eyeMode: "happy",
      });
    } else if (tiltSlidingDir !== 0) {
      const d = tiltSlidingDir;
      const effTilt = tiltVal || d * 0.65;
      if (tiltAtWall) {
        // Braced firmly against the downhill screen wall while phone remains tilted!
        her.setOverlay({
          ...zeroBody,
          headYaw: -d * 0.28,
          headPitch: -0.10,
          headRoll: -effTilt * 0.20,
          spineLean: -effTilt * 0.34,
          spinePitch: -0.12,
          tiltBalance: effTilt,
          tiltWall: 1.0,
          tailSpeed: 1.85, tailAmp: 1.35,
          moveX: -effTilt * 1.25,
          moveY: 0,
          eyeMode: "alert",
        });
      } else {
        // Actively sliding across the tilted screen in her real 3D slide/slide_l clip!
        const hasNativeSlide = her.playing === "slide" || her.playing === "slide_l";
        if (now - tiltSlideFxAt > 320) {
          tiltSlideFxAt = now;
          const hp = projectToScreen(her.head());
          spawnFloater(
            THREE.MathUtils.clamp(hp.x - d * 14, 14, viewW - 14),
            Math.max(14, hp.y + 10),
            Math.random() < 0.65 ? "💨" : "✨",
            "#8c7a6b",
            13,
          );
        }
        her.setOverlay({
          ...zeroBody,
          headYaw: hasNativeSlide ? 0 : d * 0.22,
          headPitch: hasNativeSlide ? 0 : -0.06,
          headRoll: hasNativeSlide ? 0 : -effTilt * 0.14,
          tailSpeed: 2.0, tailAmp: 1.45,
          moveX: d * 1.35 * tiltSlideSpeed,
          moveY: 0.25,
          eyeMode: "alert",
        });
      }
    } else if (hangingOnIsland) {
      const hasNativeHang = her.playing === "island_hang";
      const groove = islandMusicGroove || musicPlaying;
      if (groove && now - islandMusicFxAt > 2600) {
        islandMusicFxAt = now;
        const hp = projectToScreen(her.head());
        spawnFloater(THREE.MathUtils.clamp(hp.x + rand(-16, 16), 16, viewW - 16), Math.max(16, hp.y), Math.random() < 0.5 ? "♪" : "♫", "#c67d4b", 14);
      }
      const nod = talkNod(now);
      const scrollPitchHang = -scrollLookDir * scrollLookAmt * 0.28;
      const swingMoveX = THREE.MathUtils.clamp(-islandAngVel * 0.72 + islandAngle * 0.85, -1.2, 1.2);
      her.setOverlay({
        ...zeroBody,
        headYaw: (hasNativeHang ? 0 : Math.sin(elapsed * 1.4) * 0.22) + (nod?.yaw || 0),
        headPitch: (hasNativeHang ? 0.04 : 0.14) + (nod?.pitch || 0) + scrollPitchHang,
        headRoll: -islandAngle * 0.22 + (nod?.roll || 0),
        dangle: hasNativeHang ? 0 : 1,
        dragDir: hasNativeHang ? 0 : THREE.MathUtils.clamp(islandAngle * 1.8, -1, 1),
        kickPhase: hasNativeHang ? 0 : elapsed * (groove ? 7.5 : 4.8),
        musicGroove: groove ? 0.85 : 0,
        tailSpeed: groove ? 2.0 : 1.55,
        tailAmp: groove ? 1.45 : 1.25,
        moveX: swingMoveX,
        moveY: THREE.MathUtils.clamp(-Math.abs(islandAngVel) * 0.28 + scrollLookDir * scrollLookAmt * 0.45, -0.7, 0.7),
        eyeMode: groove ? "happy" : "auto",
      });
    } else if (upsideDown) {
      if (now - flipFxAt > 1400) {
        flipFxAt = now;
        spawnFloater(viewW * 0.5 + rand(-18, 18), viewH * 0.36, Math.random() < 0.5 ? "💫" : "❗", "#e08a3e", 14);
      }
      her.setOverlay({
        ...zeroBody,
        headYaw: Math.sin(elapsed * 4.2) * 0.28,
        headPitch: -0.14,
        headRoll: Math.cos(elapsed * 3.1) * 0.14,
        spineLean: Math.sin(elapsed * 3.6) * 0.12,
        dangle: 1,
        dragDir: Math.sin(elapsed * 3.2) * 0.45,
        kickPhase,
        moveX: Math.sin(elapsed * 3.5) * 0.6,
        moveY: -1.0,
        eyeMode: "alert",
      });
    } else if (dragging && clinging) {
      her.setOverlay({
        ...zeroBody,
        headYaw: 0, headPitch: 0, headRoll: 0,
        moveX: clinging * 0.9, moveY: 0.2, eyeMode: "auto",
      });
    } else if (dragging) {
      const dir = THREE.MathUtils.clamp(dragVx / 28, -1, 1);
      const pitch = THREE.MathUtils.clamp(-dragVy / 50, -0.20, 0.22);
      her.setOverlay({
        ...zeroBody,
        headYaw: dir * 0.38,
        headPitch: pitch,
        headRoll: -dir * 0.14,
        dangle: 1,
        dragDir: dir,
        kickPhase,
        moveX: dir * 1.1,
        moveY: THREE.MathUtils.clamp(-dragVy / 38, -0.9, 0.9),
        eyeMode: "auto",
      });
    } else if (mode === "peek" && (her.playing === "edge_peek" || her.playing === "edge_peek_r" || popping)) {
      her.setOverlay({
        ...zeroBody,
        headYaw: 0, headPitch: 0, headRoll: 0,
        moveX: 0, moveY: popping ? 0.5 : 0, eyeMode: "auto",
      });
    } else if (mode === "hide_seek" && typeof edge === "string" && edge.startsWith("icon_")) {
      const scanYaw = Math.sin(elapsed * 1.35) * 0.34;
      const scanRoll = Math.cos(elapsed * 0.95) * 0.08;
      her.setOverlay({
        ...zeroBody,
        headYaw: scanYaw, headPitch: 0.04, headRoll: scanRoll,
        moveX: 0, moveY: 0, eyeMode: "auto",
      });
    } else if (mode === "peek") {
      const scanYaw = Math.sin(elapsed * 1.55) * 0.40 + Math.sin(elapsed * 0.63) * 0.10;
      const scanPitch = Math.sin(elapsed * 0.9) * 0.09;
      const scanRoll = Math.cos(elapsed * 1.1) * 0.10;
      const lean = edge === "left" ? -0.40 : edge === "right" ? 0.40 : 0;
      const grip = edge === "left" ? "left" : edge === "right" ? "right" : "";
      her.setOverlay({
        ...zeroBody,
        headYaw: scanYaw, headPitch: scanPitch, headRoll: scanRoll,
        spineLean: lean, armGrip: grip,
        moveX: 0, moveY: 0, eyeMode: "auto",
      });
    } else if (popping) {
      her.setOverlay({
        ...zeroBody,
        headYaw: 0, headPitch: 0, headRoll: 0,
        moveX: 0, moveY: 0.4, eyeMode: "happy",
      });
    } else if (skatingDir !== 0) {
      // Smooth ice-skating glide following horizontal screen swipes!
      const d = skatingDir;
      const s = THREE.MathUtils.clamp(skatingSpeed * 1.15, 0, 1);
      if (s > 0.28 && now - skateFxAt > 240) {
        skateFxAt = now;
        const fxX = THREE.MathUtils.clamp(viewW * (d > 0 ? 0.26 : 0.74) + rand(-6, 6), 12, viewW - 12);
        spawnFloater(fxX, viewH * 0.85, Math.random() < 0.55 ? "❄️" : "✨", "#7cc6ee", 12);
      }
      const scrollPitchSkate = -scrollLookDir * scrollLookAmt * 0.34;
      her.setOverlay({
        ...zeroBody,
        headYaw: d * 0.24 * s,
        headPitch: -0.06 * s + scrollPitchSkate,
        headRoll: -d * 0.12 * s,
        spineLean: -d * 0.16 * s,
        spinePitch: -0.22 * s,
        spineYaw: d * 0.18 * s,
        skateDir: d,
        skateAmt: s,
        skatePhase,
        tailSpeed: 1.9,
        tailAmp: 1.4,
        moveX: d * 1.3 * s,
        moveY: 0.18 * s,
        eyeMode: s > 0.38 ? "happy" : "auto",
      });
    } else if (now < cleanSweepUntil) {
      if (now - cleanFxAt > 260) {
        cleanFxAt = now;
        const hp = projectToScreen(her.head());
        spawnFloater(
          hp.x + rand(-26, 26),
          THREE.MathUtils.clamp(hp.y + rand(20, 62), 18, viewH - 18),
          Math.random() < 0.6 ? "✨" : "🍃",
          Math.random() < 0.55 ? "#45cfa6" : "#f2b838",
          15,
        );
      }
      her.setOverlay({
        ...zeroBody,
        broomSweep: 1.0,
        tailSpeed: 2.35,
        tailAmp: 1.45,
        moveX: Math.sin(elapsed * 11.4) * 0.72,
        moveY: Math.abs(Math.sin(elapsed * 11.4)) * 0.25,
        eyeMode: "happy",
      });
    } else if (now < shyShakeUntil) {
      const shake = Math.sin(elapsed * 22);
      her.setOverlay({
        ...zeroBody,
        headYaw: shake * 0.44,
        headPitch: 0.14,
        headRoll: shake * 0.15,
        spineLean: -shake * 0.10,
        spinePitch: -0.10,
        moveX: shake * 0.9,
        moveY: 0.15,
        eyeMode: "closed",
      });
    } else if (now < gameLook.until) {
      her.setOverlay({
        ...zeroBody,
        headYaw: gameLook.yaw,
        headPitch: gameLook.pitch,
        headRoll: gameLook.roll,
        spineLean: gameLook.lean,
        spinePitch: -gameLook.pitch * 0.32,
        moveX: gameLook.moveX, moveY: gameLook.moveY, eyeMode: "auto",
      });
    } else if (now < lookTarget.until) {
      const nod = talkNod(now);
      her.setOverlay({
        ...zeroBody,
        headYaw: lookTarget.yaw + (nod?.yaw || 0),
        headPitch: lookTarget.pitch + (nod?.pitch || 0),
        headRoll: lookTarget.yaw * 0.16 + (nod?.roll || 0),
        moveX: 0, moveY: 0, eyeMode: "auto",
      });
    } else if (sleeping) {
      her.setOverlay({
        ...zeroBody,
        headYaw: 0, headPitch: 0.24, headRoll: 0.14,
        moveX: 0, moveY: 0, eyeMode: "closed",
      });
    } else if (quietMode && quietScene && !walking && (mode === "float" || mode === "climbed")) {
      // Cozy Silent Companion Mode driven by dedicated handcrafted Blender quiet_* loops!
      const targetClip = quietClipName(quietScene);
      if (her.playing !== targetClip && her.current?.loop !== THREE.LoopOnce) {
        her.play(targetClip, { once: false, fade: 0.22 });
      }
      const nod = talkNod(now);
      const clipT = her.current?.time || 0;
      let qEye = "auto";
      let qTailSpd = 0.72, qTailAmp = 0.72;
      if (quietScene === "daydream") {
        if (now - quietFxAt > 5600) {
          quietFxAt = now;
          const hp = projectToScreen(her.head());
          spawnFloater(hp.x + 18, Math.max(14, hp.y - 8), Math.random() < 0.6 ? "☁️" : "✨", "#89b79f", 13);
        }
      } else if (quietScene === "music_swing") {
        qEye = Math.sin(elapsed * 1.1) > 0.25 ? "happy" : "auto";
        qTailSpd = 1.45;
        qTailAmp = 1.15;
        if (now - quietFxAt > 2500) {
          quietFxAt = now;
          const hp = projectToScreen(her.head());
          const cols = ["#ff8aa8", "#e8a545", "#6bb38e", "#8fa8f5"];
          spawnFloater(hp.x + rand(-18, 18), Math.max(12, hp.y - 6), Math.random() < 0.5 ? "♪" : "♫", cols[Math.floor(Math.random() * cols.length)], 14);
        }
      } else if (quietScene === "watch_video") {
        qTailSpd = 0.95;
      } else if (quietScene === "work_desk") {
        // Warm smiling glance up at the owner during quiet_work's F062..F082 pause (2.06s..2.73s)!
        qEye = (clipT >= 2.05 && clipT <= 2.75) ? "happy" : "auto";
      } else if (quietScene === "night_nap") {
        qEye = "closed";
        qTailSpd = 0.42;
        qTailAmp = 0.45;
        if (now - quietFxAt > 3400) {
          quietFxAt = now;
          const hp = projectToScreen(her.head());
          spawnFloater(hp.x + 14, Math.max(12, hp.y - 6), Math.random() < 0.5 ? "z" : "Z", "#8a98b5", 13);
        }
      }
      if (quietScene === "night_nap") {
        her.setNapBlanketVisible?.(napBlanketOn);
      } else if (napBlanketOn) {
        napBlanketOn = false;
        her.setNapBlanketVisible?.(false);
      }
      if (glassInteract && now >= glassInteractUntil) {
        glassInteract = "";
        glassPalmAligned = false;
      }
      her.setOverlay({
        ...zeroBody,
        headYaw: nod?.yaw || 0,
        headPitch: nod?.pitch || 0,
        headRoll: nod?.roll || 0,
        quietScene,
        glassInteract,
        glassPulse: glassPalmAligned ? 1 : 0,
        tailSpeed: qTailSpd,
        tailAmp: qTailAmp,
        moveX: 0,
        moveY: 0,
        eyeMode: glassInteract === "gaze" ? "happy" : qEye,
      });
    } else {
      const m = M();
      if (now > idleGlance.nextAt) {
        const g = m.glance;
        idleGlance = {
          yaw: rand(-0.24, 0.24) * g,
          pitch: rand(-0.08, 0.08) * g,
          roll: rand(-0.07, 0.07) * g,
          nextAt: now + rand(2600, 5200) / Math.max(0.6, g),
        };
      }
      // The mood pose, stronger for a moment after she has said something; sleepy also droops and catches herself.
      const k = walking ? 0.4 : now < emphasisUntil ? 1.6 : 1;
      const droop = mood === "sleepy" ? Math.max(0, Math.sin(elapsed * 0.45)) ** 6 * 0.12 : 0;
      const nod = talkNod(now);
      const grooveActive = musicPlaying && !sleeping && !walking && scrollLookAmt < 0.14 && Math.abs(tiltVal) < 0.24;
      const musicGroove = grooveActive ? 1.0 : (musicPlaying && !sleeping ? 0.45 : 0.0);
      if (grooveActive && now - musicNoteAt > 1600) {
        musicNoteAt = now;
        const hp = projectToScreen(her.head());
        const noteColors = ["#ff7fa5", "#f2a438", "#68aef7", "#b084f5"];
        const glyphs = ["♪", "♫", "♬"];
        spawnFloater(
          hp.x + rand(-22, 22),
          Math.max(12, hp.y - 6),
          glyphs[Math.floor(Math.random() * glyphs.length)],
          noteColors[Math.floor(Math.random() * noteColors.length)],
          16,
        );
      }
      // Expressive vertical swipe look-up / look-down!
      const lookWeight = scrollLookAmt;
      const baseFade = 1 - lookWeight * 0.88;
      // scrollLookDir > 0 (finger swiped UP) -> negative headPitch (LOOK UP 抬头) + positive spinePitch (chest opens up)
      // scrollLookDir < 0 (finger swiped DOWN) -> positive headPitch (LOOK DOWN 低头) + negative spinePitch (upper body bows)
      const scrollPitch = scrollLookDir > 0 ? -0.46 * lookWeight : scrollLookDir < 0 ? 0.44 * lookWeight : 0;
      const scrollSpinePitch = scrollLookDir > 0 ? 0.17 * lookWeight : scrollLookDir < 0 ? -0.16 * lookWeight : 0;
      const scrollMoveY = THREE.MathUtils.clamp(scrollLookDir * lookWeight * 0.95, -1.0, 1.0);

      // Moderate phone tilt tightrope balance pose (arms out waving + leaning + uphill leg lift!)
      const tiltAbs = Math.abs(tiltVal);
      const tiltBalance = tiltAbs > 0.22 && !walking && !sittingOnLedge
        ? Math.sign(tiltVal) * THREE.MathUtils.clamp((tiltAbs - 0.22) / 0.42, 0, 1)
        : 0;
      const tiltRoll = -tiltVal * 0.22;
      const tiltLean = -tiltVal * 0.30;
      const tiltYaw = tiltVal * 0.24;
      const tiltMoveX = -tiltVal * 1.15;

      const tailHappy = mood === "happy" || mood === "excited" || musicPlaying || now < talkUntil || slidingOnRamp !== 0;
      const tailSleepy = mood === "sleepy" || mood === "sad" || sleeping;
      const eyeMode = Math.abs(tiltBalance) > 0.45 ? "alert"
        : mood === "sleepy" ? "sleepy"
        : mood === "shy" ? "shy"
        : (grooveActive && Math.sin(elapsed * 1.52) > 0.35) ? "happy"
        : (mood === "happy" || mood === "excited") && now < emphasisUntil ? "happy"
        : "auto";
      if (glassInteract && now >= glassInteractUntil) {
        glassInteract = "";
        glassPalmAligned = false;
      }
      if (!sleeping && !quietMode && napBlanketOn) {
        napBlanketOn = false;
        her.setNapBlanketVisible?.(false);
      }
      const runLeanForward = walking && walkPace > 1.22 ? -0.12 * Math.min(1, (walkPace - 1.0) / 0.65) : 0;
      const sideWallLean = sideLeanDir !== 0 && !walking && !sittingOnLedge ? -sideLeanDir * 0.21 : 0;
      const sideWallYaw = sideLeanDir !== 0 && !walking && !sittingOnLedge ? -sideLeanDir * 0.18 : 0;
      const sideWallHeadRoll = sideLeanDir !== 0 && !walking && !sittingOnLedge ? -sideLeanDir * 0.10 : 0;
      if (walking && walkPace > 1.28 && now - walkFxAt > 300) {
        walkFxAt = now;
        const footP = projectToScreen(new THREE.Vector3(0, 0.08, 0));
        const trailX = footP.x - (goal.ry >= 0 ? 12 : -12);
        spawnFloater(trailX, Math.min(window.innerHeight - 10, footP.y), "✦", "#e5b27a", 10);
      }
      her.setOverlay({
        ...zeroBody,
        headYaw: (idleGlance.yaw + Math.sin(elapsed * 0.8) * 0.03 + m.yaw * k) * baseFade + (nod?.yaw || 0) + tiltYaw + sideWallYaw,
        headPitch: (idleGlance.pitch + Math.sin(elapsed * 1.3) * 0.02 + m.pitch * k + droop) * baseFade + (nod?.pitch || 0) + scrollPitch,
        headRoll: (idleGlance.roll + m.roll * k) * baseFade + (nod?.roll || 0) + tiltRoll + sideWallHeadRoll,
        spineLean: tiltLean + sideWallLean,
        spinePitch: scrollSpinePitch - Math.abs(tiltBalance) * 0.10 + runLeanForward,
        tiltBalance,
        musicGroove,
        glassInteract,
        glassPulse: glassPalmAligned ? 1 : 0,
        tailSpeed: Math.abs(tiltBalance) > 0.25 ? 1.85 : (walking && walkPace > 1.25) ? 2.1 : tailHappy ? 1.95 : tailSleepy ? 0.55 : walking ? 1.35 : 1.0,
        tailAmp: Math.abs(tiltBalance) > 0.25 ? 1.35 : (walking && walkPace > 1.25) ? 1.45 : tailHappy ? 1.45 : tailSleepy ? 0.6 : 1.0,
        moveX: THREE.MathUtils.clamp((walking ? (goal.ry > 0 ? 0.55 : -0.55) * walkPace : 0) + tiltMoveX, -1.3, 1.3),
        moveY: THREE.MathUtils.clamp(bounceVel * 0.45 + scrollMoveY, -1.0, 1.0),
        eyeMode: glassInteract ? "happy" : eyeMode,
      });
    }

    const quietPropNow = !fishingPhase && quietMode && quietScene && !dragging && !airborne && !hangingOnIsland &&
      !upsideDown && slidingOnRamp === 0 && tiltSlidingDir === 0 && skatingDir === 0 &&
      depthRunKind === "" && now >= cleanSweepUntil && (mode === "float" || mode === "climbed");
    her.setQuietScene?.(quietPropNow ? quietScene : "");
    her.setHandPropsVisible?.(!fishingPhase && !hangingOnIsland && slidingOnRamp === 0 && !quietPropNow);
    her.update(dt);
    if (fishingPhase) reportRodTip(false);
    if (hangingOnIsland && !islandPivotCalibrated && her.playing === "island_hang" && her.bones.leftHand && her.bones.rightHand) {
      // Once crossfade completes (~0.25s), measure the exact scaled hand midpoint in holder-local Y so pendulum pivot is 100% locked!
      if (her.current && her.current.time > 0.22) {
        holder.updateMatrixWorld(true);
        const lh = holder.worldToLocal(her.bones.leftHand.getWorldPosition(new THREE.Vector3()));
        const rh = holder.worldToLocal(her.bones.rightHand.getWorldPosition(new THREE.Vector3()));
        const midY = (lh.y + rh.y) * 0.5 + 0.04;
        if (Number.isFinite(midY) && midY > 0.6 && midY < 2.2) {
          islandPivotY = midY;
          islandPivotCalibrated = true;
        }
      }
    }
    if (hitBox) hitBox.position.set(0, HEIGHT * 0.50, 0);
  }

  renderer.render(scene, camera);
  updateAndDrawFx(dt);
}, () => {
  const active = animating || dragging || airborne || walking || slidingOnRamp !== 0 || tiltSlidingDir !== 0 ||
    skatingDir !== 0 || hangingOnIsland || upsideDown || depthRunKind !== "" || musicPlaying || Boolean(glassInteract) ||
    Boolean(fishingPhase) || orbitFishCount > 0 ||
    performance.now() < cleanSweepUntil ||
    floaters.length > 0 || ripples.length > 0 || popping || mode === "peek" || mode === "hide_seek" ||
    Math.abs(swayAngle) > 0.004 || Math.abs(bounceY) > 0.004 || Math.abs(squash) > 0.004 ||
    scrollLookAmt > 0.02 || Math.abs(scrollImpulse) > 0.03 ||
    Math.abs(tiltVal) > 0.14 || Math.abs(tiltVal - tiltGoal) > 0.02 ||
    performance.now() < shyShakeUntil || performance.now() < talkUntil || performance.now() - touched < AWAKE_FOR;
  if (active) return FAST; // the small things she does on her own stay at IDLE: they come every few seconds
  return sleeping || sittingOnLedge ? RESTING : IDLE;
});

her = await Her.load();
holder.add(her.root);
// Tighter cylinder hitbox hugging her actual body (radius 0.30 instead of 0.46!)
hitBox = new THREE.Mesh(
  new THREE.CylinderGeometry(0.30, 0.26, HEIGHT * 0.96),
  new THREE.MeshBasicMaterial({ visible: false }),
);
holder.add(hitBox);
her.play("idle", { once: false });
applyPose();

if (pendingInit) {
  enterMode(pendingInit.nextMode, pendingInit.nextEdge);
  pendingInit = null;
}
const initGlass = new URLSearchParams(location.search).get("glass") || "";
if (initGlass) {
  if (initGlass === "blanket") {
    window.nookling.setQuietCompanion(true, "night_nap");
    window.nookling.setNapBlanket(true);
  } else {
    startGlassInteract(initGlass, 60000);
  }
}
const initFish = new URLSearchParams(location.search).get("fishDemo") || "";
if (initFish) {
  window.nookling.setOrbitFish([
    { id: "goldfish_orange", bodyShape: "goldfish", colorPrimary: "#FF8C42", colorSecondary: "#FFE0B2", glowColor: "" },
    { id: "moon_jelly", bodyShape: "jellyfish", colorPrimary: "#B49BFF", colorSecondary: "#7AE5FF", glowColor: "#C4A8FF" },
    { id: "cloud_whale_calf", bodyShape: "whale_calf", colorPrimary: "#8EC8F8", colorSecondary: "#FFFFFF", glowColor: "#B8E1FF" },
  ]);
  if (initFish !== "orbit") {
    const sampleFish = { id: "starlight_koi", emoji: "🌌", bodyShape: "koi", colorPrimary: "#5A4AE3", colorSecondary: "#FFD86B", glowColor: "#9D8CFF" };
    applyFishingState(initFish, sampleFish);
  }
}
const initDemoPose = new URLSearchParams(location.search).get("demoPose") || "";
if (initDemoPose === "run") {
  window.nookling.walk(1, 1.55);
} else if (initDemoPose === "lean_left") {
  window.nookling.leanSide(-1);
} else if (initDemoPose === "lean_right") {
  window.nookling.leanSide(1);
} else if (initDemoPose === "sit") {
  window.nookling.sitOnSpot();
}
app?.ready?.();
ambientLife();
