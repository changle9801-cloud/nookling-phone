// Her rotatable two-story cube home (1F living/study + 2F loft bedroom) connected by wooden stairs.
// Phase 2 Living Home:
//  - Starlight Coins earned from desktop mini-games, daily check-in & Pomodoro focus sessions
//  - 4 live-swappable 3D wallpaper/wood themes + 6 animated interactive 3D decor pieces
//  - Interactive furniture tapping (desk -> daily diary, bed -> nap & yawn, couch/chair -> sit, lamp -> toggle)
//  - Daily AI-assisted Companion Diary Journal + Desk Pomodoro Focus Timer + Mini-Game Trophy Wall

import * as THREE from "three";
import { GLTFLoader } from "./vendor/GLTFLoader.js";
import { OrbitControls } from "./vendor/OrbitControls.js";
import { Her, HEIGHT, drawLoop, app } from "./her.js";
import { buildRoomAquarium, build3DFishMesh, animate3DFish, disposeGroup } from "./accessories.js";
import { mountNotebook } from "./notebook_ui.js";

const CELL = 1.0;
const N = 4;
const SIZE = CELL * N;
const FLOOR_H = 2.08;
const SLAB = 0.14;
const THICK = 0.14;
const TOTAL_H = FLOOR_H * 2 + SLAB;
const KAYKIT = 0.68;
const WALK = 0.92;
const FAST = 30, SLOW = 20;
const AWAKE_FOR = 8000;

const STAIR_X = 3.5;
const STAIR_Z0 = 2.55;
const STAIR_Z1 = 0.85;

const $ = (id) => document.getElementById(id);
const stage = $("stage");
const rand = (a, b) => a + Math.random() * (b - a);
const pick = (list) => list[Math.floor(Math.random() * list.length)];
const at = (i) => (i + 0.5) * CELL;
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const floorY = (f) => (f === 2 ? FLOOR_H : 0);

// ---- toast helper ----
let toastTimer = 0;
function showToast(msg, ms = 2600) {
  const el = $("toast");
  if (!el || !msg) return;
  el.textContent = msg;
  el.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove("show"), ms);
}

// ---- renderer & scene ----

const renderer = new THREE.WebGLRenderer({ antialias: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
renderer.setSize(stage.clientWidth, stage.clientHeight);
renderer.outputColorSpace = THREE.SRGBColorSpace;
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;
stage.append(renderer.domElement);

const scene = new THREE.Scene();
scene.background = new THREE.Color("#f2e8d9");

const camera = new THREE.PerspectiveCamera(32, 1, 0.1, 100);
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;
controls.dampingFactor = 0.08;
controls.enablePan = false;
controls.minDistance = 6.2;
controls.maxDistance = 16.5;
controls.minPolarAngle = 0.22;
controls.maxPolarAngle = Math.PI / 2 - 0.05;
controls.target.set(0, FLOOR_H * 0.96, 0);

const cube = new THREE.Group();
cube.position.set(-SIZE / 2, 0, -SIZE / 2);
scene.add(cube);

// Soft warm studio lighting + interior loft glow
const hemi = new THREE.HemisphereLight("#fff8ee", "#b59676", 1.55);
scene.add(hemi);
const sun = new THREE.DirectionalLight("#fff2dd", 2.0);
sun.position.set(5.5, 9.5, 6.5);
sun.castShadow = true;
sun.shadow.mapSize.set(1024, 1024);
Object.assign(sun.shadow.camera, { left: -5, right: 5, top: 6, bottom: -4, near: 1, far: 26 });
sun.shadow.bias = -0.0005;
sun.shadow.normalBias = 0.02;
scene.add(sun);

const lampLight1 = new THREE.PointLight("#ffd699", 1.2, 5.8, 1.45);
lampLight1.position.set(1.5, 1.65, 1.5);
cube.add(lampLight1);

const lampLight2 = new THREE.PointLight("#ffd394", 1.35, 5.8, 1.45);
lampLight2.position.set(0.65, FLOOR_H + 1.42, 2.5);
cube.add(lampLight2);

let lamp2ManualOff = false;
const lampGlowMat = new THREE.MeshBasicMaterial({ color: "#ffe1a6", transparent: true, opacity: 0.2 });
const lampGlowOrb = new THREE.Mesh(new THREE.SphereGeometry(0.14, 14, 14), lampGlowMat);
lampGlowOrb.position.set(0.50, FLOOR_H + 1.28, 2.50);
cube.add(lampGlowOrb);

// Ground soft shadow pad under the floating cube
{
  const c = Object.assign(document.createElement("canvas"), { width: 128, height: 128 });
  const g = c.getContext("2d");
  const r = g.createRadialGradient(64, 64, 12, 64, 64, 62);
  r.addColorStop(0, "rgba(75, 52, 30, 0.24)");
  r.addColorStop(1, "rgba(75, 52, 30, 0)");
  g.fillStyle = r;
  g.fillRect(0, 0, 128, 128);
  const pad = new THREE.Mesh(
    new THREE.PlaneGeometry(SIZE * 1.65, SIZE * 1.65),
    new THREE.MeshBasicMaterial({ map: new THREE.CanvasTexture(c), transparent: true, depthWrite: false }),
  );
  pad.rotation.x = -Math.PI / 2;
  pad.position.set(0, -0.22, 0);
  scene.add(pad);
}

// ---- Procedural Wood & Wallpaper Textures (4 Live-Swappable Room Themes!) ----

function plankTexture(baseRgb, vertical = false) {
  const c = Object.assign(document.createElement("canvas"), { width: 512, height: 512 });
  const g = c.getContext("2d");
  const rows = vertical ? 12 : 8;
  const step = c.width / rows;
  for (let i = 0; i < rows; i++) {
    const jitter = ((i * 37) % 5) * 4 - 8;
    const r = Math.min(255, Math.max(0, baseRgb[0] + jitter));
    const gr = Math.min(255, Math.max(0, baseRgb[1] + jitter));
    const b = Math.min(255, Math.max(0, baseRgb[2] + jitter));
    g.fillStyle = `rgb(${r},${gr},${b})`;
    if (vertical) {
      g.fillRect(i * step, 0, step, c.height);
      g.fillStyle = "rgba(62, 42, 36, 0.24)";
      g.fillRect(i * step, 0, 2, c.height);
      g.fillStyle = "rgba(255, 248, 240, 0.14)";
      g.fillRect(i * step + 2, 0, 2, c.height);
    } else {
      g.fillRect(0, i * step, c.width, step);
      g.fillStyle = "rgba(72, 50, 34, 0.26)";
      g.fillRect(0, i * step, c.width, 2);
      const seam = ((i * 173) % 5) * 90 + 55;
      g.fillRect(seam, i * step, 2, step);
    }
  }
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  t.anisotropy = 4;
  return t;
}

function patternedWallTexture(bgHex, motif) {
  const c = Object.assign(document.createElement("canvas"), { width: 256, height: 256 });
  const g = c.getContext("2d");
  g.fillStyle = bgHex;
  g.fillRect(0, 0, 256, 256);
  if (motif === "stars") {
    g.fillStyle = "rgba(150, 120, 224, 0.22)";
    for (let i = 0; i < 28; i++) {
      const x = ((i * 73 + 19) % 240) + 8;
      const y = ((i * 137 + 29) % 240) + 8;
      const s = (i % 3 === 0) ? 5 : 2.5;
      g.beginPath();
      g.moveTo(x, y - s); g.lineTo(x + s * 0.35, y - s * 0.35); g.lineTo(x + s, y);
      g.lineTo(x + s * 0.35, y + s * 0.35); g.lineTo(x, y + s); g.lineTo(x - s * 0.35, y + s * 0.35);
      g.lineTo(x - s, y); g.lineTo(x - s * 0.35, y - s * 0.35); g.closePath();
      g.fill();
    }
  } else if (motif === "stripes") {
    g.fillStyle = "rgba(120, 152, 108, 0.10)";
    for (let x = 0; x < 256; x += 24) g.fillRect(x, 0, 8, 256);
  } else if (motif === "petals") {
    g.fillStyle = "rgba(232, 146, 172, 0.18)";
    for (let i = 0; i < 24; i++) {
      const x = ((i * 89 + 14) % 240) + 8;
      const y = ((i * 113 + 31) % 240) + 8;
      g.beginPath();
      g.ellipse(x, y, 4.5, 2.5, (i * 0.6), 0, Math.PI * 2);
      g.fill();
    }
  }
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  t.wrapS = THREE.RepeatWrapping;
  t.wrapT = THREE.RepeatWrapping;
  t.repeat.set(2, 1.5);
  return t;
}

const ROOM_THEMES = {
  warm_cream: {
    inner: "#f5ead8", motif: "none",
    f1: [218, 182, 138], f2: [226, 194, 152], outer: [196, 152, 108],
    edge: "#a47449", trim: "#bf9468", roof: "#e8dac5", stair: "#c28e5c", frame: "#8f623d",
  },
  starry_lavender: {
    inner: "#ede5fb", motif: "stars",
    f1: [196, 184, 218], f2: [208, 198, 230], outer: [132, 114, 174],
    edge: "#725ba6", trim: "#9b84cc", roof: "#ddd2f2", stair: "#9c85cb", frame: "#624b92",
  },
  matcha_forest: {
    inner: "#e6f0e2", motif: "stripes",
    f1: [204, 184, 148], f2: [216, 198, 164], outer: [148, 164, 130],
    edge: "#738864", trim: "#95aa84", roof: "#dce6d4", stair: "#a9926c", frame: "#637856",
  },
  sakura_milk: {
    inner: "#fbeaf0", motif: "petals",
    f1: [232, 198, 190], f2: [240, 212, 206], outer: [212, 162, 174],
    edge: "#b57485", trim: "#d498a7", roof: "#f5dfe6", stair: "#d2969f", frame: "#9c5e70",
  },
};
const _themeTexCache = new Map();
function getThemeTextures(id) {
  const key = ROOM_THEMES[id] ? id : "warm_cream";
  if (_themeTexCache.has(key)) return _themeTexCache.get(key);
  const spec = ROOM_THEMES[key];
  const bundle = {
    f1: plankTexture(spec.f1, false),
    f2: plankTexture(spec.f2, false),
    outer: plankTexture(spec.outer, true),
    inner: spec.motif === "none" ? null : patternedWallTexture(spec.inner, spec.motif),
  };
  _themeTexCache.set(key, bundle);
  return bundle;
}

const initTex = getThemeTextures("warm_cream");
const matFloor1Top = new THREE.MeshStandardMaterial({ map: initTex.f1, roughness: 0.85 });
const matFloor2Top = new THREE.MeshStandardMaterial({ map: initTex.f2, roughness: 0.85 });
const matWoodEdge = new THREE.MeshStandardMaterial({ color: "#a47449", roughness: 0.88 });
const matTrim = new THREE.MeshStandardMaterial({ color: "#bf9468", roughness: 0.86 });
const matInnerWall = new THREE.MeshStandardMaterial({ color: "#f5ead8", roughness: 0.95 });
const matOuterWall = new THREE.MeshStandardMaterial({ map: initTex.outer, roughness: 0.85 });
const matRoof = new THREE.MeshStandardMaterial({ color: "#e8dac5", roughness: 0.92 });
const matWindowFrame = new THREE.MeshStandardMaterial({ color: "#8f623d", roughness: 0.82 });
const matWindowGlass = new THREE.MeshStandardMaterial({
  color: "#d4ecfa", emissive: "#ffe4b5", emissiveIntensity: 0.25, roughness: 0.25, metalness: 0.1,
});
const matStair = new THREE.MeshStandardMaterial({ color: "#c28e5c", roughness: 0.84 });

function applyRoomTheme(themeId) {
  const key = ROOM_THEMES[themeId] ? themeId : "warm_cream";
  const spec = ROOM_THEMES[key];
  const tex = getThemeTextures(key);
  matFloor1Top.map = tex.f1; matFloor1Top.needsUpdate = true;
  matFloor2Top.map = tex.f2; matFloor2Top.needsUpdate = true;
  matOuterWall.map = tex.outer; matOuterWall.needsUpdate = true;
  matInnerWall.map = tex.inner;
  matInnerWall.color.set(tex.inner ? "#ffffff" : spec.inner);
  matInnerWall.needsUpdate = true;
  matWoodEdge.color.set(spec.edge);
  matTrim.color.set(spec.trim);
  matRoof.color.set(spec.roof);
  matStair.color.set(spec.stair);
  matWindowFrame.color.set(spec.frame);
  touched = performance.now();
}

// ---- floors & stairwell ----

const floor1Group = new THREE.Group();
const floor2Group = new THREE.Group();
cube.add(floor1Group, floor2Group);

const floor1Hits = [];
const floor2Hits = [];

function makeSlab(w, d, x, y, z, topMat, hitList, parent) {
  const mats = [0, 1, 2, 3, 4, 5].map((i) => (i === 2 ? topMat : matWoodEdge));
  const m = new THREE.Mesh(new THREE.BoxGeometry(w, SLAB, d), mats);
  m.position.set(x, y - SLAB / 2, z);
  m.receiveShadow = true;
  m.castShadow = true;
  parent.add(m);
  if (hitList) hitList.push(m);
  return m;
}

makeSlab(SIZE, SIZE, SIZE / 2, 0, SIZE / 2, matFloor1Top, floor1Hits, floor1Group);
makeSlab(3.0, SIZE, 1.5, FLOOR_H, SIZE / 2, matFloor2Top, floor2Hits, floor2Group);
makeSlab(1.0, 0.85, 3.5, FLOOR_H, 0.85 / 2, matFloor2Top, floor2Hits, floor2Group);
makeSlab(1.0, SIZE - 2.55, 3.5, FLOOR_H, 2.55 + (SIZE - 2.55) / 2, matFloor2Top, floor2Hits, floor2Group);

function rail(x, y, z, w, h, d, parent) {
  const m = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), matTrim);
  m.position.set(x, y, z);
  m.castShadow = true;
  m.receiveShadow = true;
  parent.add(m);
}
rail(3.0, FLOOR_H + 0.62, 1.70, 0.06, 0.06, 1.74, floor2Group);
for (const zp of [0.88, 1.42, 1.98, 2.52]) rail(3.0, FLOOR_H + 0.31, zp, 0.05, 0.62, 0.05, floor2Group);
rail(3.5, FLOOR_H + 0.62, 2.55, 1.0, 0.06, 0.06, floor2Group);
rail(3.5, FLOOR_H + 0.31, 2.55, 0.05, 0.62, 0.05, floor2Group);
rail(3.96, FLOOR_H + 0.31, 2.55, 0.05, 0.62, 0.05, floor2Group);

{
  const steps = 8;
  const run = STAIR_Z0 - STAIR_Z1;
  const stepD = run / steps;
  const stepH = FLOOR_H / steps;
  for (let i = 0; i < steps; i++) {
    const tread = new THREE.Mesh(new THREE.BoxGeometry(0.84, 0.07, stepD + 0.04), matStair);
    tread.position.set(STAIR_X, (i + 1) * stepH - 0.035, STAIR_Z0 - (i + 0.5) * stepD);
    tread.castShadow = true;
    tread.receiveShadow = true;
    floor1Group.add(tread);
  }
  const len = Math.hypot(run, FLOOR_H);
  const angle = Math.atan2(FLOOR_H, run);
  for (const sx of [STAIR_X - 0.42, STAIR_X + 0.42]) {
    const beam = new THREE.Mesh(new THREE.BoxGeometry(0.06, 0.14, len), matWoodEdge);
    beam.position.set(sx, FLOOR_H / 2 - 0.06, (STAIR_Z0 + STAIR_Z1) / 2);
    beam.rotation.x = angle;
    beam.castShadow = true;
    floor1Group.add(beam);
  }
}

// ---- 4 cube walls & roof ----

const wallSides = {};

function addWindow(group, w, h, d, x, y, z, horizontal = true) {
  const frame = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), matWindowFrame);
  frame.position.set(x, y, z);
  group.add(frame);
  const gw = horizontal ? w - 0.12 : w + 0.01;
  const gd = horizontal ? d + 0.01 : d - 0.12;
  const glass = new THREE.Mesh(new THREE.BoxGeometry(gw, h - 0.12, gd), matWindowGlass);
  glass.position.set(x, y, z);
  group.add(glass);
}

function buildSide(name, normal, isZ, pos) {
  const side = { normal, f1: new THREE.Group(), f2: new THREE.Group(), skirt: new THREE.Group() };
  const w = isZ ? SIZE + THICK * 2 : THICK;
  const d = isZ ? THICK : SIZE;
  const cx = isZ ? SIZE / 2 : pos;
  const cz = isZ ? pos : SIZE / 2;

  const makeWallMats = () => {
    const outerIdx = name === "right" ? 0 : name === "left" ? 1 : name === "front" ? 4 : 5;
    const innerIdx = name === "right" ? 1 : name === "left" ? 0 : name === "front" ? 5 : 4;
    return [0, 1, 2, 3, 4, 5].map((i) =>
      i === outerIdx ? matOuterWall : i === innerIdx ? matInnerWall : matTrim,
    );
  };

  const m1 = new THREE.Mesh(new THREE.BoxGeometry(w, FLOOR_H + SLAB, d), makeWallMats());
  m1.position.set(cx, FLOOR_H / 2 - SLAB / 2, cz);
  m1.receiveShadow = true;
  m1.castShadow = true;
  side.f1.add(m1);

  const m2 = new THREE.Mesh(new THREE.BoxGeometry(w, FLOOR_H + SLAB, d), makeWallMats());
  m2.position.set(cx, FLOOR_H + FLOOR_H / 2 - SLAB / 2, cz);
  m2.receiveShadow = true;
  m2.castShadow = true;
  side.f2.add(m2);

  const topTrim = new THREE.Mesh(new THREE.BoxGeometry(w + 0.02, 0.07, d + 0.02), matWoodEdge);
  topTrim.position.set(cx, TOTAL_H - SLAB + 0.035, cz);
  side.f2.add(topTrim);

  const sk = new THREE.Mesh(new THREE.BoxGeometry(w, SLAB + 0.06, d), matWoodEdge);
  sk.position.set(cx, -SLAB / 2 + 0.03, cz);
  side.skirt.add(sk);

  if (name === "front") {
    addWindow(side.f2, 0.95, 0.58, THICK + 0.04, 1.15, FLOOR_H + 1.18, cz, true);
    addWindow(side.f1, 1.10, 0.72, THICK + 0.04, 2.35, 1.08, cz, true);
  } else if (name === "back") {
    addWindow(side.f2, 0.90, 0.60, THICK + 0.04, 2.45, FLOOR_H + 1.15, cz, true);
  } else if (name === "left") {
    addWindow(side.f1, THICK + 0.04, 0.68, 0.95, cx, 1.12, 2.35, false);
    addWindow(side.f2, THICK + 0.04, 0.56, 0.85, cx, FLOOR_H + 1.18, 2.55, false);
  } else if (name === "right") {
    addWindow(side.f2, THICK + 0.04, 0.62, 0.92, cx, FLOOR_H + 1.15, 3.15, false);
  }

  cube.add(side.f1, side.f2, side.skirt);
  wallSides[name] = side;
}

buildSide("back", new THREE.Vector3(0, 0, -1), true, -THICK / 2);
buildSide("front", new THREE.Vector3(0, 0, 1), true, SIZE + THICK / 2);
buildSide("left", new THREE.Vector3(-1, 0, 0), false, -THICK / 2);
buildSide("right", new THREE.Vector3(1, 0, 0), false, SIZE + THICK / 2);

const roof = new THREE.Mesh(
  new THREE.BoxGeometry(SIZE + THICK * 2 + 0.04, 0.14, SIZE + THICK * 2 + 0.04),
  [matWoodEdge, matWoodEdge, matRoof, matInnerWall, matWoodEdge, matWoodEdge],
);
roof.position.set(SIZE / 2, TOTAL_H - SLAB + 0.07, SIZE / 2);
roof.castShadow = true;
roof.receiveShadow = true;
cube.add(roof);

// ---- Base KayKit furniture across 1F & 2F ----

const FURNITURE = [
  { id: "cactus1", floor: 1, model: "cactus_medium_A", at: [0, 0], span: [1, 1], turn: 0 },
  { id: "desk", floor: 1, model: "desk_decorated", at: [1, 0], span: [2, 1], turn: 0 },
  { id: "chair", floor: 1, model: "chair_desk_A", at: [1, 1], span: [1, 1], turn: 180, nudge: [0.15, -0.15], seat: { face: 180 } },
  { id: "rug1", floor: 1, model: "rug_rectangle_stripes_A", middle: [1.85, 2.45], turn: 0, walk: true },
  { id: "couch", floor: 1, model: "couch_pillows", at: [0, 2], span: [1, 2], turn: 90, seat: { face: 90, dx: 0.08, dz: 0.0 } },
  { id: "lowtable", floor: 1, model: "table_low_decorated", at: [2, 3], span: [1, 1], turn: 0 },
  { id: "picture1", floor: 1, model: "pictureframe_large_A", middle: [1.9, 0], turn: 0, hang: 1.15, wallBack: true },

  { id: "bed", floor: 2, model: "bed_single_A", at: [0, 0], span: [1, 2], turn: 0, seat: { face: 90, dx: 0.12, dz: 0.1 } },
  { id: "lamp2", floor: 2, model: "lamp_standing", at: [0, 2], span: [1, 1], turn: 0 },
  { id: "armchair", floor: 2, model: "armchair_pillows", at: [0, 3], span: [1, 1], turn: 90, seat: { face: 90, dx: 0.05 } },
  { id: "rug2", floor: 2, model: "rug_oval_A", middle: [1.75, 2.05], turn: 0, walk: true },
  { id: "shelf2", floor: 2, model: "shelf_B_large_decorated", middle: [1.55, 0], turn: 0, hang: 1.15, wallBack: true },
  { id: "books2", floor: 2, model: "book_set", at: [3, 3], span: [1, 1], turn: -35 },
];

// ---- Souvenir gift boxes on 1F low table ----

const giftBox = new THREE.Group();
const giftHits = [];
const GIFT_SPECS = [
  { pos: [2.50, 0.42, 3.50], size: [0.24, 0.18, 0.24], col: "#e58c73", rib: "#fff3d1" },
  { pos: [2.26, 0.42, 3.36], size: [0.18, 0.14, 0.18], col: "#7ba892", rib: "#fff8e8" },
  { pos: [2.72, 0.42, 3.38], size: [0.16, 0.13, 0.20], col: "#e2b15d", rib: "#fff6e0" },
];
const giftSlots = GIFT_SPECS.map((sp) => {
  const g = new THREE.Group();
  const [w, h, d] = sp.size;
  const body = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), new THREE.MeshStandardMaterial({ color: sp.col, roughness: 0.58 }));
  body.position.y = h / 2;
  body.castShadow = true;
  const r1 = new THREE.Mesh(new THREE.BoxGeometry(w + 0.01, h + 0.01, 0.045), new THREE.MeshStandardMaterial({ color: sp.rib, roughness: 0.4 }));
  r1.position.y = h / 2;
  const r2 = new THREE.Mesh(new THREE.BoxGeometry(0.045, h + 0.01, d + 0.01), new THREE.MeshStandardMaterial({ color: sp.rib, roughness: 0.4 }));
  r2.position.y = h / 2;
  g.add(body, r1, r2);
  g.position.set(...sp.pos);
  g.visible = false;
  giftHits.push(body);
  giftBox.add(g);
  return g;
});
floor1Group.add(giftBox);

// ---- Phase 2: Interactive 3D Desk Diary Book + 6 Unlockable Animated Decor Pieces! ----

const decorGroups = {};
const decorHits = []; // { mesh, kind, floor }
const animRefs = {
  diarySpark: null,
  fairyBulbs: [],
  starOrbCluster: null,
  starLight: null,
  starColorIdx: 0,
  recordDisc: null,
  recordNotes: [],
  catBall: null,
  catBallVel: 0,
  catBallAngle: 0,
  arcadeScreenMat: null,
};

function regHit(mesh, kind, floor) {
  decorHits.push({ mesh, kind, floor });
}

// 0. Always-present Open Diary Journal Book on 1F Desk
{
  const g = new THREE.Group();
  g.position.set(2.44, 0.71, 0.46);
  g.rotation.y = -0.22;
  const cover = new THREE.Mesh(
    new THREE.BoxGeometry(0.32, 0.024, 0.24),
    new THREE.MeshStandardMaterial({ color: "#b66858", roughness: 0.65 }),
  );
  const pageL = new THREE.Mesh(
    new THREE.BoxGeometry(0.145, 0.022, 0.215),
    new THREE.MeshStandardMaterial({ color: "#fff8ec", roughness: 0.9 }),
  );
  pageL.position.set(-0.075, 0.016, 0); pageL.rotation.z = 0.06;
  const pageR = new THREE.Mesh(
    new THREE.BoxGeometry(0.145, 0.022, 0.215),
    new THREE.MeshStandardMaterial({ color: "#fff8ec", roughness: 0.9 }),
  );
  pageR.position.set(0.075, 0.016, 0); pageR.rotation.z = -0.06;
  const ribbon = new THREE.Mesh(
    new THREE.BoxGeometry(0.022, 0.008, 0.16),
    new THREE.MeshStandardMaterial({ color: "#e59a4a", roughness: 0.5 }),
  );
  ribbon.position.set(0.02, 0.029, 0.07);
  const spark = new THREE.Mesh(
    new THREE.OctahedronGeometry(0.045, 0),
    new THREE.MeshBasicMaterial({ color: "#ffd872" }),
  );
  spark.position.set(0, 0.16, 0);
  animRefs.diarySpark = spark;
  g.add(cover, pageL, pageR, ribbon, spark);
  floor1Group.add(g);
  regHit(cover, "diary", 1);
  regHit(pageL, "diary", 1);
  regHit(pageR, "diary", 1);
  regHit(spark, "diary", 1);
}

// 0b. Always-present 3D Little Notebook ("她的小笔记") right beside the Diary on 1F Desk!
{
  const nb = new THREE.Group();
  nb.position.set(1.94, 0.71, 0.48);
  nb.rotation.y = 0.24;
  const nbCover = new THREE.Mesh(
    new THREE.BoxGeometry(0.22, 0.028, 0.27),
    new THREE.MeshStandardMaterial({ color: "#5e9e7e", roughness: 0.6 }),
  );
  const nbPages = new THREE.Mesh(
    new THREE.BoxGeometry(0.20, 0.022, 0.25),
    new THREE.MeshStandardMaterial({ color: "#fffaf0", roughness: 0.88 }),
  );
  nbPages.position.set(0.008, 0.004, 0);
  const nbBand = new THREE.Mesh(
    new THREE.BoxGeometry(0.024, 0.032, 0.276),
    new THREE.MeshStandardMaterial({ color: "#d68452", roughness: 0.5 }),
  );
  nbBand.position.set(0.062, 0.001, 0);
  const nbTag = new THREE.Mesh(
    new THREE.BoxGeometry(0.036, 0.006, 0.09),
    new THREE.MeshStandardMaterial({ color: "#ffd872", roughness: 0.4 }),
  );
  nbTag.position.set(-0.02, 0.017, 0.14);
  nb.add(nbCover, nbPages, nbBand, nbTag);
  floor1Group.add(nb);
  regHit(nbCover, "notebook", 1);
  regHit(nbPages, "notebook", 1);
  regHit(nbBand, "notebook", 1);
}

// 0c. Modules 06/07/08 · Visible 3D Living-Plan & Keepsake Props right on 1F Desk (separate from shop themes!)
const living3d = {};
{
  // (a) Colored 3D Whale Bookmark (moves between flat on desk vs tucked peeking out of the 3D notebook vs stowed!)
  const bmGrp = new THREE.Group();
  bmGrp.position.set(1.74, 0.715, 0.72);
  bmGrp.rotation.y = -0.35;
  const bmCardMat = new THREE.MeshStandardMaterial({ color: "#76b8ec", roughness: 0.45 });
  const bmCard = new THREE.Mesh(new THREE.BoxGeometry(0.085, 0.010, 0.21), bmCardMat);
  const bmWhale = new THREE.Mesh(
    new THREE.SphereGeometry(0.028, 12, 10),
    new THREE.MeshStandardMaterial({ color: "#ffffff", roughness: 0.4 }),
  );
  bmWhale.scale.set(0.95, 0.35, 1.35);
  bmWhale.position.set(0, 0.008, 0.01);
  const bmTail = new THREE.Mesh(
    new THREE.ConeGeometry(0.022, 0.036, 4),
    new THREE.MeshStandardMaterial({ color: "#ffffff", roughness: 0.4 }),
  );
  bmTail.rotation.x = -Math.PI * 0.38;
  bmTail.position.set(0, 0.014, -0.042);
  const bmRibbon = new THREE.Mesh(
    new THREE.BoxGeometry(0.018, 0.006, 0.06),
    new THREE.MeshStandardMaterial({ color: "#ffd872", roughness: 0.4 }),
  );
  bmRibbon.position.set(0, 0.006, 0.12);
  bmGrp.add(bmCard, bmWhale, bmTail, bmRibbon);
  bmGrp.visible = false;
  floor1Group.add(bmGrp);
  regHit(bmCard, "keepsake", 1);
  living3d.bookmark = bmGrp;
  living3d.bookmarkMat = bmCardMat;
  living3d.bookmarkRibbon = bmRibbon;

  // (b) 3D Growing & Blooming Window Flower Pot (grow_flower stages 0..3 — NEVER withers!)
  const flGrp = new THREE.Group();
  flGrp.position.set(2.26, 0.70, 0.26);
  const pot = new THREE.Mesh(
    new THREE.CylinderGeometry(0.082, 0.058, 0.12, 14),
    new THREE.MeshStandardMaterial({ color: "#cf7d52", roughness: 0.78 }),
  );
  pot.position.y = 0.06;
  const soil = new THREE.Mesh(
    new THREE.CylinderGeometry(0.074, 0.074, 0.015, 14),
    new THREE.MeshStandardMaterial({ color: "#5c402c", roughness: 0.92 }),
  );
  soil.position.y = 0.118;
  const sprout = new THREE.Group();
  const stem = new THREE.Mesh(
    new THREE.CylinderGeometry(0.008, 0.010, 0.14, 8),
    new THREE.MeshStandardMaterial({ color: "#4e9e5c", roughness: 0.6 }),
  );
  stem.position.y = 0.18;
  const leafL = new THREE.Mesh(
    new THREE.SphereGeometry(0.032, 10, 8),
    new THREE.MeshStandardMaterial({ color: "#5db86b", roughness: 0.55 }),
  );
  leafL.scale.set(1.4, 0.35, 0.7);
  leafL.position.set(-0.036, 0.17, 0);
  leafL.rotation.z = 0.45;
  const leafR = leafL.clone();
  leafR.position.set(0.036, 0.18, 0);
  leafR.rotation.z = -0.45;
  sprout.add(stem, leafL, leafR);

  const bud = new THREE.Mesh(
    new THREE.SphereGeometry(0.028, 10, 10),
    new THREE.MeshStandardMaterial({ color: "#f69ca8", roughness: 0.42 }),
  );
  bud.position.y = 0.255;

  const bloom = new THREE.Group();
  bloom.position.y = 0.26;
  const petalMat = new THREE.MeshStandardMaterial({ color: "#ff9eb5", roughness: 0.38, emissive: "#e86484", emissiveIntensity: 0.14 });
  for (let i = 0; i < 6; i++) {
    const a = (i / 6) * Math.PI * 2;
    const pet = new THREE.Mesh(new THREE.SphereGeometry(0.026, 10, 8), petalMat);
    pet.scale.set(1.0, 0.45, 1.25);
    pet.position.set(Math.cos(a) * 0.034, 0, Math.sin(a) * 0.034);
    pet.rotation.y = -a;
    bloom.add(pet);
  }
  const center = new THREE.Mesh(
    new THREE.SphereGeometry(0.020, 10, 10),
    new THREE.MeshStandardMaterial({ color: "#ffd85e", roughness: 0.35 }),
  );
  bloom.add(center);

  flGrp.add(pot, soil, sprout, bud, bloom);
  flGrp.visible = false;
  floor1Group.add(flGrp);
  regHit(pot, "notebook", 1);
  living3d.flower = { group: flGrp, sprout, bud, bloom };

  // (c) 3D Prepared Little Gift Box (prep_gift plan!)
  const giftGrp = new THREE.Group();
  giftGrp.position.set(2.22, 0.76, 0.72);
  giftGrp.rotation.y = 0.32;
  const gBox = new THREE.Mesh(
    new THREE.BoxGeometry(0.13, 0.11, 0.13),
    new THREE.MeshStandardMaterial({ color: "#fff2df", roughness: 0.55 }),
  );
  const gRib1 = new THREE.Mesh(
    new THREE.BoxGeometry(0.136, 0.116, 0.024),
    new THREE.MeshStandardMaterial({ color: "#df7652", roughness: 0.42 }),
  );
  const gRib2 = new THREE.Mesh(
    new THREE.BoxGeometry(0.024, 0.116, 0.136),
    new THREE.MeshStandardMaterial({ color: "#df7652", roughness: 0.42 }),
  );
  giftGrp.add(gBox, gRib1, gRib2);
  giftGrp.visible = false;
  floor1Group.add(giftGrp);
  regHit(gBox, "notebook", 1);
  living3d.giftBox = giftGrp;

  // (d) 3D Keepsake Mini Photo Frame (first_meet / project_frame keepsakes!)
  const frGrp = new THREE.Group();
  frGrp.position.set(1.76, 0.78, 0.22);
  frGrp.rotation.y = 0.42;
  const frWood = new THREE.Mesh(
    new THREE.BoxGeometry(0.13, 0.16, 0.022),
    new THREE.MeshStandardMaterial({ color: "#b67746", roughness: 0.52 }),
  );
  const frPic = new THREE.Mesh(
    new THREE.BoxGeometry(0.098, 0.124, 0.025),
    new THREE.MeshStandardMaterial({ color: "#fff7e8", roughness: 0.4 }),
  );
  const frHeart = new THREE.Mesh(
    new THREE.SphereGeometry(0.020, 10, 8),
    new THREE.MeshStandardMaterial({ color: "#e57b65", roughness: 0.35 }),
  );
  frHeart.position.set(0, 0.01, 0.014);
  frGrp.add(frWood, frPic, frHeart);
  frGrp.visible = false;
  floor1Group.add(frGrp);
  regHit(frWood, "keepsake", 1);
  living3d.frame = frGrp;

  // (e) 3D Keepsake Mini Chess Scroll (first_win_board keepsake!)
  const chGrp = new THREE.Group();
  chGrp.position.set(1.56, 0.712, 0.44);
  chGrp.rotation.y = -0.18;
  const chBoard = new THREE.Mesh(
    new THREE.BoxGeometry(0.13, 0.012, 0.13),
    new THREE.MeshStandardMaterial({ color: "#f2dfbe", roughness: 0.65 }),
  );
  const chDot = new THREE.Mesh(
    new THREE.TorusGeometry(0.022, 0.006, 8, 16),
    new THREE.MeshStandardMaterial({ color: "#d66846", roughness: 0.4 }),
  );
  chDot.rotation.x = Math.PI / 2;
  chDot.position.y = 0.009;
  chGrp.add(chBoard, chDot);
  chGrp.visible = false;
  floor1Group.add(chGrp);
  regHit(chBoard, "keepsake", 1);
  living3d.chess = chGrp;

  // (f) 3D Keepsake Mini Focus Lamp (focus_lamp keepsake!)
  const lpGrp = new THREE.Group();
  lpGrp.position.set(2.04, 0.70, 0.16);
  const lpBase = new THREE.Mesh(
    new THREE.CylinderGeometry(0.052, 0.062, 0.024, 14),
    new THREE.MeshStandardMaterial({ color: "#9c6b42", roughness: 0.55 }),
  );
  lpBase.position.y = 0.012;
  const lpStem = new THREE.Mesh(
    new THREE.CylinderGeometry(0.010, 0.012, 0.14, 10),
    new THREE.MeshStandardMaterial({ color: "#cfa26b", roughness: 0.35, metalness: 0.45 }),
  );
  lpStem.position.y = 0.09;
  const lpShade = new THREE.Mesh(
    new THREE.ConeGeometry(0.074, 0.09, 14, 1, true),
    new THREE.MeshStandardMaterial({ color: "#ffe5a8", emissive: "#ffb84c", emissiveIntensity: 0.55, roughness: 0.35, side: THREE.DoubleSide }),
  );
  lpShade.position.y = 0.18;
  lpGrp.add(lpBase, lpStem, lpShade);
  lpGrp.visible = false;
  floor1Group.add(lpGrp);
  regHit(lpShade, "keepsake", 1);
  living3d.lamp = lpGrp;
}

// 0d. Fishing System · 1F 3D Glass Aquarium + Free-Floating Magic Air Fish (separate from shop themes!)
const roomAquarium = buildRoomAquarium();
roomAquarium.position.set(0.46, 0, 1.38);
roomAquarium.rotation.y = Math.PI / 2;
roomAquarium.visible = false;
floor1Group.add(roomAquarium);
regHit(roomAquarium.userData.hitbox, "aquarium", 1);
regHit(roomAquarium.userData.standHitbox, "aquarium", 1);

const roomFloatFishGroup = new THREE.Group();
cube.add(roomFloatFishGroup);
let tankFishEntries = [];
let floatFishEntries = [];

function syncRoomFish3D() {
  const dex = roomContext.fishDex;
  if (!dex) return;
  const mode = dex.roomMode || "tank";
  const roomFish = Array.isArray(dex.roomFish) ? dex.roomFish : [];
  const orbitFish = Array.isArray(dex.orbitFish) ? dex.orbitFish : [];

  // Orbiting 3D fish around her body in the room too!
  her?.setOrbitFish?.(orbitFish);

  // Clear previous tank & floating meshes cleanly
  for (const e of tankFishEntries) { e.mesh.removeFromParent(); disposeGroup(e.mesh); }
  tankFishEntries = [];
  for (const e of floatFishEntries) { e.mesh.removeFromParent(); disposeGroup(e.mesh); }
  floatFishEntries = [];

  const showTank = roomFish.length > 0 && (mode === "tank" || mode === "both");
  const showFloat = roomFish.length > 0 && (mode === "float" || mode === "both");
  roomAquarium.visible = showTank;

  if (showTank) {
    const tankList = mode === "both" ? roomFish.filter((_, idx) => idx % 2 === 0) : roomFish;
    const fg = roomAquarium.userData.fishGroup;
    const b = roomAquarium.userData.tankBounds;
    tankList.forEach((sp, i) => {
      const m = build3DFishMesh(sp, "figurine", 0.58);
      fg.add(m);
      tankFishEntries.push({
        mesh: m,
        rx: b.rx * (0.55 + (i % 3) * 0.16),
        ry: b.ry * (0.45 + (i % 2) * 0.25),
        rz: b.rz * (0.48 + (i % 2) * 0.24),
        speed: (0.72 + (i % 3) * 0.22) * (i % 2 === 0 ? 1 : -1),
        phase: i * 1.45,
        yOff: ((i % 3) - 1) * 0.055,
      });
    });
  }

  if (showFloat) {
    const floatList = mode === "both" ? roomFish.filter((_, idx) => idx % 2 === 1) : roomFish;
    floatList.forEach((sp, i) => {
      const m = build3DFishMesh(sp, "figurine", 0.96);
      roomFloatFishGroup.add(m);
      const onSecond = i % 2 === 1;
      floatFishEntries.push({
        mesh: m,
        cx: onSecond ? 2.0 : 1.9,
        cy: onSecond ? FLOOR_H + 1.22 : 1.38,
        cz: onSecond ? 2.0 : 2.1,
        rx: 0.72 + (i % 3) * 0.18,
        rz: 0.65 + (i % 2) * 0.22,
        bob: 0.12 + (i % 2) * 0.05,
        speed: (0.42 + (i % 3) * 0.12) * (i % 2 === 0 ? 1 : -1),
        phase: i * 1.68,
      });
    });
  }
}

// 1. Fairy Lights (attached to back & left walls on both floors -> respects automatic wall cutaways!)
{
  const gAll = [];
  const wireMat = new THREE.MeshBasicMaterial({ color: "#6c523b" });
  const buildStrand = (parent, pts) => {
    const strand = new THREE.Group();
    strand.visible = false;
    const curve = new THREE.CatmullRomCurve3(pts);
    const tube = new THREE.Mesh(new THREE.TubeGeometry(curve, 24, 0.008, 5, false), wireMat);
    strand.add(tube);
    const bulbGeo = new THREE.SphereGeometry(0.036, 10, 10);
    for (let i = 1; i <= 10; i++) {
      const p = curve.getPoint(i / 11);
      const bMat = new THREE.MeshBasicMaterial({ color: i % 2 === 0 ? "#ffe39a" : "#ffd2b3" });
      const b = new THREE.Mesh(bulbGeo, bMat);
      b.position.copy(p).add(new THREE.Vector3(0, -0.035, 0));
      strand.add(b);
      animRefs.fairyBulbs.push({ mesh: b, phase: i * 0.72 + Math.random() });
    }
    parent.add(strand);
    gAll.push(strand);
  };
  buildStrand(wallSides.back.f1, [
    new THREE.Vector3(0.25, 1.82, 0.08),
    new THREE.Vector3(1.15, 1.62, 0.08),
    new THREE.Vector3(2.05, 1.78, 0.08),
    new THREE.Vector3(2.95, 1.60, 0.08),
    new THREE.Vector3(3.75, 1.80, 0.08),
  ]);
  buildStrand(wallSides.back.f2, [
    new THREE.Vector3(0.25, FLOOR_H + 1.84, 0.08),
    new THREE.Vector3(1.20, FLOOR_H + 1.64, 0.08),
    new THREE.Vector3(2.10, FLOOR_H + 1.80, 0.08),
    new THREE.Vector3(3.00, FLOOR_H + 1.62, 0.08),
    new THREE.Vector3(3.75, FLOOR_H + 1.82, 0.08),
  ]);
  buildStrand(wallSides.left.f2, [
    new THREE.Vector3(0.08, FLOOR_H + 1.82, 0.30),
    new THREE.Vector3(0.08, FLOOR_H + 1.62, 1.85),
    new THREE.Vector3(0.08, FLOOR_H + 1.80, 3.65),
  ]);
  decorGroups.fairy_lights = { setVisible: (v) => gAll.forEach((s) => { s.visible = v; }) };
}

// 2. 2F Rainbow Succulent Planter Trio (front-left window ledge)
{
  const g = new THREE.Group();
  g.position.set(1.48, FLOOR_H, 3.66);
  g.visible = false;
  const standMat = new THREE.MeshStandardMaterial({ color: "#c49363", roughness: 0.8 });
  const top = new THREE.Mesh(new THREE.BoxGeometry(0.76, 0.045, 0.28), standMat);
  top.position.y = 0.24; top.castShadow = true; top.receiveShadow = true;
  g.add(top);
  for (const lx of [-0.32, 0.32]) {
    for (const lz of [-0.09, 0.09]) {
      const leg = new THREE.Mesh(new THREE.BoxGeometry(0.04, 0.24, 0.04), standMat);
      leg.position.set(lx, 0.12, lz); leg.castShadow = true;
      g.add(leg);
    }
  }
  const pots = [
    { x: -0.24, pot: "#f2b8c6", leaf: "#6eb37c", flower: "#ffe08a" },
    { x: 0.0,   pot: "#b8d6f0", leaf: "#5ca074", flower: "#ff9eb5" },
    { x: 0.24,  pot: "#f7dfa4", leaf: "#7cc285", flower: "#d8b4ff" },
  ];
  for (const sp of pots) {
    const pot = new THREE.Mesh(
      new THREE.CylinderGeometry(0.085, 0.065, 0.13, 12),
      new THREE.MeshStandardMaterial({ color: sp.pot, roughness: 0.55 }),
    );
    pot.position.set(sp.x, 0.325, 0); pot.castShadow = true;
    const soil = new THREE.Mesh(
      new THREE.CylinderGeometry(0.075, 0.075, 0.02, 10),
      new THREE.MeshStandardMaterial({ color: "#6b4f3a", roughness: 0.95 }),
    );
    soil.position.set(sp.x, 0.388, 0);
    const leafMat = new THREE.MeshStandardMaterial({ color: sp.leaf, roughness: 0.65 });
    for (let k = 0; k < 6; k++) {
      const a = (k / 6) * Math.PI * 2;
      const leaf = new THREE.Mesh(new THREE.SphereGeometry(0.048, 8, 8), leafMat);
      leaf.scale.set(1, 0.72, 1.35);
      leaf.position.set(sp.x + Math.cos(a) * 0.04, 0.425, Math.sin(a) * 0.04);
      leaf.rotation.y = -a;
      g.add(leaf);
    }
    const bud = new THREE.Mesh(
      new THREE.SphereGeometry(0.032, 8, 8),
      new THREE.MeshStandardMaterial({ color: sp.flower, roughness: 0.45 }),
    );
    bud.position.set(sp.x, 0.475, 0);
    g.add(pot, soil, bud);
    regHit(pot, "window_plant", 2);
  }
  floor2Group.add(g);
  decorGroups.window_plant = { setVisible: (v) => { g.visible = v; } };
}

// 3. 2F Starlight Galaxy Projector (back-right nook, clickable to cycle aurora colors!)
{
  const g = new THREE.Group();
  g.position.set(2.18, FLOOR_H, 0.42);
  g.visible = false;
  const ped = new THREE.Mesh(
    new THREE.CylinderGeometry(0.18, 0.21, 0.34, 16),
    new THREE.MeshStandardMaterial({ color: "#e9dff7", roughness: 0.55 }),
  );
  ped.position.y = 0.17; ped.castShadow = true;
  const ring = new THREE.Mesh(
    new THREE.TorusGeometry(0.15, 0.022, 10, 24),
    new THREE.MeshStandardMaterial({ color: "#e5c176", roughness: 0.35, metalness: 0.4 }),
  );
  ring.rotation.x = Math.PI / 2; ring.position.y = 0.35;
  const domeMat = new THREE.MeshStandardMaterial({
    color: "#9f87ff", emissive: "#7c62f5", emissiveIntensity: 0.85, roughness: 0.2,
  });
  const dome = new THREE.Mesh(new THREE.SphereGeometry(0.135, 16, 12, 0, Math.PI * 2, 0, Math.PI * 0.65), domeMat);
  dome.position.y = 0.35;

  const starCluster = new THREE.Group();
  starCluster.position.set(0, 1.05, 0.42);
  const starGeo = new THREE.OctahedronGeometry(0.032, 0);
  for (let i = 0; i < 18; i++) {
    const a = (i / 18) * Math.PI * 2;
    const rad = 0.28 + (i % 4) * 0.22;
    const sm = new THREE.Mesh(
      starGeo,
      new THREE.MeshBasicMaterial({ color: i % 2 === 0 ? "#c8b8ff" : "#ffe6a6", transparent: true, opacity: 0.86 }),
    );
    sm.position.set(Math.cos(a) * rad, Math.sin(i * 1.9) * 0.28, Math.sin(a) * rad);
    sm.scale.setScalar(0.6 + (i % 3) * 0.35);
    starCluster.add(sm);
  }
  const sLight = new THREE.PointLight("#a78bfa", 1.15, 4.4, 1.5);
  sLight.position.set(0, 0.72, 0.15);

  g.add(ped, ring, dome, starCluster, sLight);
  floor2Group.add(g);
  animRefs.starOrbCluster = starCluster;
  animRefs.starLight = sLight;
  animRefs.starDomeMat = domeMat;
  regHit(ped, "star_projector", 2);
  regHit(dome, "star_projector", 2);
  decorGroups.star_projector = { setVisible: (v) => { g.visible = v; } };
}

// 4. 2F Retro Vinyl Record Player (spinning disc + floating notes, tap to sing!)
{
  const g = new THREE.Group();
  g.position.set(2.48, FLOOR_H, 3.56);
  g.rotation.y = Math.PI;
  g.visible = false;
  const cabMat = new THREE.MeshStandardMaterial({ color: "#b67c4e", roughness: 0.72 });
  const cab = new THREE.Mesh(new THREE.BoxGeometry(0.56, 0.34, 0.40), cabMat);
  cab.position.y = 0.28; cab.castShadow = true; cab.receiveShadow = true;
  g.add(cab);
  for (const lx of [-0.23, 0.23]) {
    for (const lz of [-0.15, 0.15]) {
      const leg = new THREE.Mesh(new THREE.CylinderGeometry(0.022, 0.016, 0.12, 8), cabMat);
      leg.position.set(lx, 0.06, lz);
      g.add(leg);
    }
  }
  const platter = new THREE.Group();
  platter.position.set(-0.04, 0.465, 0);
  const disc = new THREE.Mesh(
    new THREE.CylinderGeometry(0.145, 0.145, 0.014, 24),
    new THREE.MeshStandardMaterial({ color: "#25222b", roughness: 0.32, metalness: 0.2 }),
  );
  const label = new THREE.Mesh(
    new THREE.CylinderGeometry(0.052, 0.052, 0.016, 16),
    new THREE.MeshStandardMaterial({ color: "#f28b79", roughness: 0.5 }),
  );
  const notch = new THREE.Mesh(
    new THREE.BoxGeometry(0.08, 0.018, 0.014),
    new THREE.MeshBasicMaterial({ color: "#ffe4b5" }),
  );
  notch.position.x = 0.08;
  platter.add(disc, label, notch);
  const arm = new THREE.Mesh(
    new THREE.BoxGeometry(0.016, 0.014, 0.18),
    new THREE.MeshStandardMaterial({ color: "#e5c070", metalness: 0.5, roughness: 0.3 }),
  );
  arm.position.set(0.16, 0.485, -0.02); arm.rotation.y = 0.42;
  g.add(platter, arm);

  const noteGeo = new THREE.SphereGeometry(0.028, 8, 8);
  for (let i = 0; i < 3; i++) {
    const n = new THREE.Mesh(noteGeo, new THREE.MeshBasicMaterial({ color: i === 1 ? "#ff9eb5" : "#ffd678", transparent: true, opacity: 0.85 }));
    n.position.set(-0.08 + i * 0.09, 0.65 + i * 0.12, 0);
    g.add(n);
    animRefs.recordNotes.push({ mesh: n, phase: i * 2.1 });
  }
  animRefs.recordDisc = platter;
  floor2Group.add(g);
  regHit(cab, "record_player", 2);
  regHit(disc, "record_player", 2);
  decorGroups.record_player = { setVisible: (v) => { g.visible = v; } };
}

// 5. 1F Mini Retro Arcade & Trophy Corner (left wall nook, tap -> Trophy Wall!)
{
  const g = new THREE.Group();
  g.position.set(0.34, 0, 1.42);
  g.rotation.y = Math.PI / 2;
  g.visible = false;
  const bodyMat = new THREE.MeshStandardMaterial({ color: "#5c4d8c", roughness: 0.55 });
  const base = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.78, 0.38), bodyMat);
  base.position.y = 0.39; base.castShadow = true; base.receiveShadow = true;
  const marquee = new THREE.Mesh(
    new THREE.BoxGeometry(0.44, 0.10, 0.08),
    new THREE.MeshStandardMaterial({ color: "#ffbe6b", emissive: "#ff9b42", emissiveIntensity: 0.55 }),
  );
  marquee.position.set(0, 0.72, 0.17);
  const scrMat = new THREE.MeshBasicMaterial({ color: "#76e4f7" });
  const scr = new THREE.Mesh(new THREE.PlaneGeometry(0.34, 0.25), scrMat);
  scr.position.set(0, 0.53, 0.195);
  animRefs.arcadeScreenMat = scrMat;
  const deck = new THREE.Mesh(
    new THREE.BoxGeometry(0.44, 0.06, 0.16),
    new THREE.MeshStandardMaterial({ color: "#f6efe5", roughness: 0.6 }),
  );
  deck.position.set(0, 0.36, 0.22);
  const stick = new THREE.Mesh(new THREE.SphereGeometry(0.028, 8, 8), new THREE.MeshStandardMaterial({ color: "#e85d5d" }));
  stick.position.set(-0.11, 0.42, 0.24);
  const btnA = new THREE.Mesh(new THREE.CylinderGeometry(0.022, 0.022, 0.02, 10), new THREE.MeshStandardMaterial({ color: "#ffd25a" }));
  btnA.position.set(0.06, 0.40, 0.24);
  const btnB = new THREE.Mesh(new THREE.CylinderGeometry(0.022, 0.022, 0.02, 10), new THREE.MeshStandardMaterial({ color: "#79d992" }));
  btnB.position.set(0.13, 0.40, 0.23);

  // Gleaming miniature Golden Trophy Cup on top of the cabinet!
  const goldMat = new THREE.MeshStandardMaterial({ color: "#f7c852", emissive: "#a87012", emissiveIntensity: 0.25, metalness: 0.65, roughness: 0.28 });
  const cupBase = new THREE.Mesh(new THREE.CylinderGeometry(0.055, 0.065, 0.04, 12), new THREE.MeshStandardMaterial({ color: "#4e392a" }));
  cupBase.position.set(0, 0.80, 0);
  const cupStem = new THREE.Mesh(new THREE.CylinderGeometry(0.018, 0.022, 0.08, 10), goldMat);
  cupStem.position.set(0, 0.86, 0);
  const cupBowl = new THREE.Mesh(new THREE.CylinderGeometry(0.068, 0.036, 0.095, 14), goldMat);
  cupBowl.position.set(0, 0.94, 0);

  g.add(base, marquee, scr, deck, stick, btnA, btnB, cupBase, cupStem, cupBowl);
  floor1Group.add(g);
  regHit(base, "arcade_mini", 1);
  regHit(cupBowl, "arcade_mini", 1);
  decorGroups.arcade_mini = { setVisible: (v) => { g.visible = v; } };
}

// 6. 1F Two-Tier Plush Cat Tower (front-right corner beside low table, with swinging pom-pom!)
{
  const g = new THREE.Group();
  g.position.set(3.58, 0, 3.54);
  g.scale.setScalar(0.88);
  g.visible = false;
  const plushMat = new THREE.MeshStandardMaterial({ color: "#f5e6f8", roughness: 0.92 });
  const cushionMat = new THREE.MeshStandardMaterial({ color: "#c4aef2", roughness: 0.88 });
  const sisalMat = new THREE.MeshStandardMaterial({ color: "#d6b485", roughness: 0.95 });

  const base = new THREE.Mesh(new THREE.BoxGeometry(0.64, 0.07, 0.64), plushMat);
  base.position.y = 0.035; base.castShadow = true; base.receiveShadow = true;
  const post1 = new THREE.Mesh(new THREE.CylinderGeometry(0.055, 0.055, 0.56, 12), sisalMat);
  post1.position.set(-0.14, 0.35, -0.10); post1.castShadow = true;
  const post2 = new THREE.Mesh(new THREE.CylinderGeometry(0.052, 0.052, 0.96, 12), sisalMat);
  post2.position.set(0.14, 0.55, 0.08); post2.castShadow = true;
  const midDeck = new THREE.Mesh(new THREE.CylinderGeometry(0.24, 0.24, 0.06, 16), plushMat);
  midDeck.position.set(-0.14, 0.64, -0.10); midDeck.castShadow = true;
  const topBed = new THREE.Mesh(new THREE.CylinderGeometry(0.25, 0.22, 0.12, 18), plushMat);
  topBed.position.set(0.14, 1.07, 0.08); topBed.castShadow = true;
  const topPad = new THREE.Mesh(new THREE.CylinderGeometry(0.19, 0.19, 0.04, 16), cushionMat);
  topPad.position.set(0.14, 1.13, 0.08);

  // Cute hanging swinging pom-pom toy under top bed!
  const toyPivot = new THREE.Group();
  toyPivot.position.set(-0.04, 1.01, 0.22);
  const str = new THREE.Mesh(new THREE.CylinderGeometry(0.006, 0.006, 0.22, 6), sisalMat);
  str.position.y = -0.11;
  const ball = new THREE.Mesh(
    new THREE.SphereGeometry(0.048, 12, 12),
    new THREE.MeshStandardMaterial({ color: "#ff9ec4", roughness: 0.8 }),
  );
  ball.position.y = -0.23;
  toyPivot.add(str, ball);
  animRefs.catBall = toyPivot;

  g.add(base, post1, post2, midDeck, topBed, topPad, toyPivot);
  floor1Group.add(g);
  regHit(base, "cat_tower", 1);
  regHit(topBed, "cat_tower", 1);
  regHit(ball, "cat_tower", 1);
  decorGroups.cat_tower = { setVisible: (v) => { g.visible = v; } };
}

function applyDecorVisibility(activeList) {
  const set = new Set(activeList || []);
  for (const [id, ctrl] of Object.entries(decorGroups)) {
    ctrl.setVisible(set.has(id));
  }
  touched = performance.now();
}

// ---- Real-time Day-Night Lighting & Atmosphere ----

const ATMO_THEMES = {
  morning: {
    label: "🌤️ 清晨", bg: "#ebeae4", hemiSky: "#fffaf2", hemiGnd: "#b8a38c", hemiInt: 1.48,
    sunCol: "#ffe9c6", sunInt: 1.85, sunPos: [7.5, 7.2, 4.5],
    lamp1: 0.55, lamp2: 0.65, lampOrb: 0.15,
    winCol: "#cde7f8", winEm: "#ffe8bd", winEmInt: 0.18, dark: false,
  },
  day: {
    label: "☀️ 午后", bg: "#f2e8d9", hemiSky: "#fff8ee", hemiGnd: "#b59676", hemiInt: 1.55,
    sunCol: "#fff2dd", sunInt: 2.0, sunPos: [5.5, 9.5, 6.5],
    lamp1: 0.85, lamp2: 0.95, lampOrb: 0.12,
    winCol: "#d4ecfa", winEm: "#ffe4b5", winEmInt: 0.22, dark: false,
  },
  sunset: {
    label: "🌅 晚霞", bg: "#ebd2bc", hemiSky: "#ffe3cc", hemiGnd: "#9c6d54", hemiInt: 1.25,
    sunCol: "#ffb978", sunInt: 1.85, sunPos: [-7.0, 5.2, 5.8],
    lamp1: 1.95, lamp2: 2.15, lampOrb: 0.62,
    winCol: "#f7c7a0", winEm: "#ffbe73", winEmInt: 0.52, dark: false,
  },
  night: {
    label: "🌙 深夜", bg: "#23202a", hemiSky: "#6f7ea8", hemiGnd: "#3d332d", hemiInt: 0.72,
    sunCol: "#9ab2e6", sunInt: 0.62, sunPos: [-4.5, 8.8, -5.0],
    lamp1: 2.85, lamp2: 3.15, lampOrb: 0.92,
    winCol: "#ffe3a8", winEm: "#ffcf73", winEmInt: 0.82, dark: true,
  },
};

const ATMO_CYCLE = ["auto", "morning", "day", "sunset", "night"];
let atmoOverride = "auto";
let roomContext = {
  mood: "calm", moodZh: "", recentEventKind: "", recentEventDetail: "",
  batteryPct: 80, isCharging: false, isMusicPlaying: false, isLateNight: false,
  hour: new Date().getHours(), gifts: [],
  shop: { coins: 45, activeTheme: "warm_cream", activeDecor: [], items: [], focusCount: 0, focusMinutes: 0, games: {} },
  diaries: [],
  todayHighlights: [],
};

function resolveAtmoKey() {
  if (atmoOverride !== "auto" && ATMO_THEMES[atmoOverride]) return atmoOverride;
  const h = Number.isFinite(roomContext.hour) ? roomContext.hour : new Date().getHours();
  if (h >= 6 && h < 10) return "morning";
  if (h >= 10 && h < 17) return "day";
  if (h >= 17 && h < 20) return "sunset";
  return "night";
}

function applyTimeLighting() {
  const key = resolveAtmoKey();
  const t = ATMO_THEMES[key] || ATMO_THEMES.day;
  scene.background.set(t.bg);
  hemi.color.set(t.hemiSky);
  hemi.groundColor.set(t.hemiGnd);
  hemi.intensity = t.hemiInt;
  sun.color.set(t.sunCol);
  sun.intensity = t.sunInt;
  sun.position.set(...t.sunPos);
  lampLight1.intensity = t.lamp1;
  lampLight2.intensity = lamp2ManualOff ? 0.08 : t.lamp2;
  lampGlowMat.opacity = lamp2ManualOff ? 0.02 : t.lampOrb;
  matWindowGlass.color.set(t.winCol);
  matWindowGlass.emissive.set(t.winEm);
  matWindowGlass.emissiveIntensity = t.winEmInt;
  document.body.classList.toggle("night", t.dark);
  app?.setLightBars?.(!t.dark);

  const moodTag = roomContext.moodZh && roomContext.mood !== "calm" ? ` · ${roomContext.moodZh}` : "";
  const autoTag = atmoOverride === "auto" ? "" : " (预览)";
  const pill = $("atmo-pill");
  if (pill) pill.textContent = `${t.label}${moodTag}${autoTag}`;
  touched = performance.now();
}

$("atmo-pill")?.addEventListener("click", () => {
  const idx = ATMO_CYCLE.indexOf(atmoOverride);
  atmoOverride = ATMO_CYCLE[(idx + 1) % ATMO_CYCLE.length];
  applyTimeLighting();
});

// ---- Sheet Manager (keeps only one bottom sheet open at a time) ----

const ALL_SHEETS = ["shop-sheet", "diary-sheet", "focus-sheet", "trophy-sheet", "gift-card", "chat-drawer"];
function closeAllSheets(exceptId = "") {
  for (const id of ALL_SHEETS) {
    if (id === exceptId) continue;
    const el = $(id);
    if (el) {
      el.classList.remove("open");
      el.setAttribute("aria-hidden", "true");
    }
  }
  if (exceptId !== "chat-drawer") $("chat-input")?.blur();
}
function openSheet(id) {
  closeAllSheets(id);
  const el = $(id);
  if (!el) return;
  el.classList.add("open");
  el.setAttribute("aria-hidden", "false");
}
document.querySelectorAll("[data-close]").forEach((btn) => {
  btn.addEventListener("click", () => closeAllSheets());
});

// ---- Shop, Diary, Trophy & Focus UI Rendering ----

function syncShopUi() {
  const shop = roomContext.shop || {};
  const coins = Number(shop.coins ?? 0);
  if ($("coin-pill")) $("coin-pill").textContent = `⭐ ${coins}`;
  if ($("shop-coins-label")) $("shop-coins-label").textContent = `⭐ ${coins}`;
  if ($("focus-stats-label")) {
    $("focus-stats-label").textContent = `${shop.focusCount || 0} 次 · ${shop.focusMinutes || 0} 分钟`;
  }

  applyRoomTheme(shop.activeTheme || "warm_cream");
  applyDecorVisibility(shop.activeDecor || []);

  const themesEl = $("shop-themes");
  const decorEl = $("shop-decor");
  if (!themesEl || !decorEl) return;
  themesEl.innerHTML = "";
  decorEl.innerHTML = "";

  const items = shop.items || [];
  for (const it of items) {
    const card = document.createElement("div");
    card.className = `shop-item${it.active ? " active" : ""}`;
    const badgeText = it.active ? "使用中" : it.owned ? "已拥有" : `⭐ ${it.price}`;
    const btnText = it.active
      ? (it.kind === "theme" ? "当前主题" : "收起摆件")
      : it.owned
        ? (it.kind === "theme" ? "换上主题" : "摆进屋里")
        : `购买 ⭐${it.price}`;
    const btnCls = it.active ? "shop-btn active-btn" : it.owned ? "shop-btn owned" : "shop-btn";
    const floorHint = it.floor === 1 ? " · 1楼" : it.floor === 2 ? " · 2楼" : "";
    card.innerHTML = `
      <div class="shop-top"><span class="shop-icon">${it.icon}</span><span class="shop-badge">${badgeText}</span></div>
      <div class="shop-name">${it.name}${floorHint}</div>
      <div class="shop-desc">${it.desc}</div>
      <button type="button" class="${btnCls}">${btnText}</button>
    `;
    const btn = card.querySelector("button");
    btn.onclick = () => {
      if (it.kind === "theme" && it.active) return;
      if (app?.buyOrToggleDecor) {
        app.buyOrToggleDecor(it.id);
      } else {
        // Standalone browser preview fallback
        if (it.kind === "theme") roomContext.shop.activeTheme = it.id;
        else {
          const s = new Set(roomContext.shop.activeDecor || []);
          if (s.has(it.id)) s.delete(it.id); else s.add(it.id);
          roomContext.shop.activeDecor = [...s];
        }
        syncShopUi();
      }
    };
    (it.kind === "theme" ? themesEl : decorEl).append(card);
  }
}

function renderDiaryUi() {
  const hl = $("diary-highlights");
  const list = $("diary-list");
  if (!hl || !list) return;
  const highlights = roomContext.todayHighlights || [];
  hl.innerHTML = highlights.length
    ? `<b>📌 今日发生的小事：</b><br>${highlights.slice(0, 4).map((x) => `· ${x}`).join("<br>")}`
    : "今天还没攒下太多事件，出去逛逛或玩两局小游戏就会记在这里~";

  const entries = roomContext.diaries || [];
  list.innerHTML = "";
  if (!entries.length) {
    list.innerHTML = `<div class="diary-card"><p style="color:var(--soft)">手账本还是空白的呢，点右上角「✨ 写今天」让她动笔写第一篇吧！</p></div>`;
    return;
  }
  for (const d of entries) {
    const el = document.createElement("div");
    el.className = "diary-card";
    const head = document.createElement("div");
    head.className = "diary-card-head";
    const b = document.createElement("b");
    b.textContent = `${d.mood || "✨"} ${d.title || "小窝手账"}`;
    const sm = document.createElement("small");
    sm.textContent = d.dateLabel || d.dayKey || "";
    head.append(b, sm);
    const p = document.createElement("p");
    p.textContent = d.body || "";
    el.append(head, p);
    list.append(el);
  }
}

function renderTrophyUi() {
  const body = $("trophy-body");
  if (!body) return;
  const g = roomContext.shop?.games || {};
  const bestHide = g.hideBestMs > 0 ? `${(g.hideBestMs / 1000).toFixed(1)} 秒` : "暂无纪录";
  body.innerHTML = `
    <div class="stat-row"><span>👉 猜拳 · 看看这边</span><strong>你赢 ${g.lookWins || 0} / ${g.lookPlays || 0} 局</strong></div>
    <div class="stat-row"><span>🐟 抛零食你丢我接</span><strong>累计接住 ${g.snacksCaught || 0} 颗</strong></div>
    <div class="stat-row"><span>🤔 你问我猜</span><strong>累计猜中 ${g.guessWins || 0} 轮</strong></div>
    <div class="stat-row"><span>🎭 默契二选一</span><strong>命中 ${g.choiceMatches || 0} / ${g.choiceTotal || 0} 题</strong></div>
    <div class="stat-row"><span>⭕ 井字棋战绩</span><strong>${g.tttWins || 0}胜 · ${g.tttDraws || 0}平 · ${g.tttLosses || 0}负</strong></div>
    <div class="stat-row"><span>🫣 全屏躲猫猫</span><strong>抓到 ${g.hideFound || 0} 次 · 最快 ${bestHide}</strong></div>
    <div class="stat-row"><span>🍅 书桌专注陪伴</span><strong>${roomContext.shop?.focusCount || 0} 次 · ${roomContext.shop?.focusMinutes || 0} 分钟</strong></div>
    <div style="font-size:12px;color:var(--soft);text-align:center;margin-top:2px;">回桌面点她头顶 🎮 玩互动小游戏，战绩与星光币都会同步到这里！</div>
  `;
}

function renderGiftCard() {
  const list = $("gift-list");
  const gifts = roomContext.gifts || [];
  if (!list) return;
  list.innerHTML = "";
  if (!gifts.length) {
    list.innerHTML = `<div class="gift-item">茶几上还空着呢，去「串门」和朋友交换名片就能摆上伴手礼啦~</div>`;
    return;
  }
  for (const g of gifts) {
    const div = document.createElement("div");
    div.className = "gift-item";
    const who = g.direction === "out" ? `去 ${g.friendName} 家带回` : `${g.friendName} 来串门送的`;
    const b = document.createElement("b");
    b.textContent = `🎁 ${g.gift}（${who}）`;
    const p = document.createElement("div");
    p.textContent = g.summary || "";
    div.append(b, p);
    list.append(div);
  }
}

const deskNotebook = mountNotebook($("desk-pane-notebook"), {
  app,
  onToast: (msg) => showToast(msg),
});
let activeDeskTab = "notebook";

function openDeskBooks(tab = "notebook") {
  activeDeskTab = tab === "diary" ? "diary" : "notebook";
  const nbPane = $("desk-pane-notebook");
  const dyPane = $("desk-pane-diary");
  if (nbPane) nbPane.style.display = activeDeskTab === "notebook" ? "block" : "none";
  if (dyPane) dyPane.style.display = activeDeskTab === "diary" ? "flex" : "none";
  for (const b of $("desk-tabs")?.querySelectorAll("button[data-tab]") || []) {
    b.classList.toggle("on", b.dataset.tab === activeDeskTab);
  }
  if (activeDeskTab === "notebook") deskNotebook.reload();
  else renderDiaryUi();
  openSheet("diary-sheet");
}

$("desk-tabs")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-tab]");
  if (b) openDeskBooks(b.dataset.tab);
});

$("coin-pill")?.addEventListener("click", () => { syncShopUi(); openSheet("shop-sheet"); });
$("shop-btn")?.addEventListener("click", () => { syncShopUi(); openSheet("shop-sheet"); });
$("diary-btn")?.addEventListener("click", () => openDeskBooks("diary"));
$("focus-btn")?.addEventListener("click", () => { syncShopUi(); openSheet("focus-sheet"); });

$("diary-write-btn")?.addEventListener("click", () => {
  const btn = $("diary-write-btn");
  if (!app?.writeTodayDiary) {
    showToast("在手机 App 里才能写手账哦");
    return;
  }
  btn.disabled = true;
  btn.textContent = "执笔中…";
  doing("坐在书桌前认真写今日手账…");
  sendHerToSit("chair", "在书桌前写今日手账 ✍️");
  app.writeTodayDiary();
});

// ---- Desk Pomodoro & Focus Screen-Lock Supervisor ----

let focusActive = false;
let focusLockedMode = true;
let focusDurationMin = 25;
let focusEndsAt = 0;
let focusInterval = 0;

function formatMmSs(ms) {
  const totalSec = Math.max(0, Math.ceil(ms / 1000));
  const m = Math.floor(totalSec / 60);
  const s = totalSec % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}

function attachFocusTimer(endMs, mins, locked) {
  focusActive = true;
  focusLockedMode = Boolean(locked);
  focusDurationMin = mins;
  focusEndsAt = endMs;
  $("focus-pill")?.classList.add("show");
  const tick = () => {
    if (!focusActive) return;
    const left = focusEndsAt - Date.now();
    const icon = focusLockedMode ? "🔒 锁屏专注" : "🍅 专注中";
    if ($("focus-pill-text")) $("focus-pill-text").textContent = `${icon} ${formatMmSs(left)}`;
    if (left <= 0) finishFocusSession();
  };
  clearInterval(focusInterval);
  tick();
  focusInterval = setInterval(tick, 500);
}

function startFocusSession(minutes) {
  const m = Math.max(1, Math.min(180, Math.round(Number(minutes) || 25)));
  const wantLock = Boolean($("sw-focus-lock")?.checked);
  if (wantLock && app?.startFocusLock) {
    const ok = app.startFocusLock(m, true);
    if (ok === false) return; // Waiting for overlay permission
  } else if (!wantLock && app?.startFocusLock) {
    app.startFocusLock(m, false);
  }
  closeAllSheets();
  attachFocusTimer(Date.now() + m * 60_000, m, wantLock);
  setViewMode("f1");
  sendHerToSit(
    "chair",
    wantLock ? `已替你锁屏看管手机 ${m} 分钟，敢刷手机就抓你 🔒` : `在书桌前安静陪你专注 ${m} 分钟 🍅`,
  );
  app?.haptic?.("tap");
  showToast(wantLock ? `🔒 已开启 ${m} 分钟专注锁屏，刷其他软件她会立刻拦住你！` : `开始 ${m} 分钟专注陪伴，加油！`);
}

function stopFocusSession(cancelled) {
  focusActive = false;
  focusEndsAt = 0;
  clearInterval(focusInterval);
  focusInterval = 0;
  $("focus-pill")?.classList.remove("show");
  if (cancelled) {
    app?.stopFocusLock?.();
    doing("结束专注啦，休息一下吧");
    showToast(focusLockedMode ? "已解除专注锁屏" : "已提前结束本次专注");
    const mine = ++plan;
    setTimeout(() => { if (mine === plan) live(); }, 2500);
  }
}

async function finishFocusSession() {
  const mins = focusDurationMin;
  stopFocusSession(false);
  if (app?.completeFocus) {
    app.completeFocus(mins);
  } else {
    showToast(`🍅 完成 ${mins} 分钟专注！`);
  }
  const mine = ++plan;
  standUp();
  if (her) {
    her.root.rotation.y = towardCamera();
    her.triggerHappyEyes(3400);
    doing("专注完成！一起伸个懒腰休息吧 ✨");
    await her.play(her.has("stretch_yawn") ? "stretch_yawn" : "cheer_short", { once: true, fade: 0.25 });
    if (mine === plan) her.play("idle");
  }
  await wait(3200);
  if (mine === plan) live();
}

$("focus-presets")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-min]");
  if (!b) return;
  startFocusSession(Number(b.dataset.min) || 25);
});
$("focus-custom-start")?.addEventListener("click", () => {
  const v = parseInt($("focus-custom-min")?.value || "30", 10);
  startFocusSession(Number.isFinite(v) ? v : 30);
});
$("focus-whitelist-btn")?.addEventListener("click", () => {
  closeAllSheets();
  app?.openFocusWhitelist?.();
});
$("focus-stop-btn")?.addEventListener("click", () => stopFocusSession(true));

// ---- KayKit furniture loader ----

const gltf = new GLTFLoader();
const pieces = new Map();

async function place(spec) {
  const g = await gltf.loadAsync(`models/kaykit/${spec.model}.gltf`);
  const o = g.scene;
  o.scale.setScalar(KAYKIT);
  o.rotation.y = THREE.MathUtils.degToRad(spec.turn || 0);
  o.traverse((m) => {
    if (m.isMesh) {
      m.castShadow = !spec.walk;
      m.receiveShadow = true;
      // Register interactive base furniture meshes for tap reactions!
      if (["desk", "bed", "couch", "armchair", "lamp2", "chair"].includes(spec.id)) {
        regHit(m, spec.id, spec.floor);
      }
    }
  });
  const parent = spec.wallBack
    ? (spec.floor === 2 ? wallSides.back.f2 : wallSides.back.f1)
    : spec.wallLeft
      ? (spec.floor === 2 ? wallSides.left.f2 : wallSides.left.f1)
      : (spec.floor === 2 ? floor2Group : floor1Group);
  const holder = new THREE.Group();
  holder.add(o);
  parent.add(holder);
  cube.updateMatrixWorld(true);
  const box = new THREE.Box3().setFromObject(o);
  const middle = spec.middle
    ? [spec.middle[0] * CELL, spec.middle[1] * CELL]
    : [(spec.at[0] + spec.span[0] / 2) * CELL, (spec.at[1] + spec.span[1] / 2) * CELL];
  const c = box.getCenter(new THREE.Vector3()).sub(cube.position);
  let x = middle[0] - c.x + (spec.nudge?.[0] || 0) * CELL;
  let z = middle[1] - c.z + (spec.nudge?.[1] || 0) * CELL;
  if (spec.wallBack) z = -(box.min.z - cube.position.z) + 0.01;
  if (spec.wallLeft) x = -(box.min.x - cube.position.x) + 0.01;
  const baseY = floorY(spec.floor);
  const y = baseY + (spec.hang ?? 0) - box.min.y;
  holder.position.set(x, y, z);
  holder.updateMatrixWorld(true);
  pieces.set(spec.id, { spec, object: holder });
}

// ---- navigation on BOTH floors + stairs ----

const blocked = { 1: new Set(["3,0", "3,1", "3,3"]), 2: new Set(["3,1", "3,2"]) };
for (const f of FURNITURE) {
  if (f.walk || !f.at) continue;
  for (let i = 0; i < f.span[0]; i++) {
    for (let j = 0; j < f.span[1]; j++) blocked[f.floor].add(`${f.at[0] + i},${f.at[1] + j}`);
  }
}

const free = (fl, x, z) => x >= 0 && z >= 0 && x < N && z < N && !blocked[fl].has(`${x},${z}`);
const cellOf = (p) => [
  Math.min(N - 1, Math.max(0, Math.floor(p.x / CELL))),
  Math.min(N - 1, Math.max(0, Math.floor(p.z / CELL))),
];

function route(fl, from, to) {
  const key = (c) => `${c[0]},${c[1]}`;
  const back = new Map([[key(from), null]]);
  const queue = [from];
  while (queue.length) {
    const c = queue.shift();
    if (c[0] === to[0] && c[1] === to[1]) {
      const path = [];
      for (let n = c; n; n = back.get(key(n))) path.unshift(n);
      return path;
    }
    for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [1, -1], [-1, 1], [-1, -1]]) {
      const n = [c[0] + dx, c[1] + dz];
      if (!free(fl, ...n) || back.has(key(n))) continue;
      if (dx && dz && (!free(fl, c[0] + dx, c[1]) || !free(fl, c[0], c[1] + dz))) continue;
      back.set(key(n), c);
      queue.push(n);
    }
  }
  return null;
}

function nearestFree(fl, x, z, from) {
  let best = null, far = Infinity;
  for (let i = 0; i < N; i++) {
    for (let j = 0; j < N; j++) {
      if (!free(fl, i, j) || (from && !route(fl, from, [i, j]))) continue;
      const d = Math.hypot(at(i) - x, at(j) - z);
      if (d < far) { far = d; best = [i, j]; }
    }
  }
  return best;
}

// ---- view mode & dynamic wall cutaway ----

let viewMode = "all";
const camGoalTarget = new THREE.Vector3(0, FLOOR_H * 0.96, 0);

function updateVisibility() {
  const rel = camera.position.clone().sub(controls.target);
  const isShell = viewMode === "shell";
  const showF1 = viewMode !== "f2";
  const showF2 = viewMode !== "f1";

  floor1Group.visible = showF1;
  floor2Group.visible = showF2;
  roof.visible = isShell;

  for (const side of Object.values(wallSides)) {
    const facingCam = side.normal.dot(rel) > 0.15;
    const hideWall = !isShell && facingCam;
    side.f1.visible = showF1 && !hideWall;
    side.f2.visible = showF2 && !hideWall;
    side.skirt.visible = showF1 && hideWall;
  }

  if (her) {
    her.root.visible = isShell || viewMode === "all" || (viewMode === "f1" && curFloor === 1) || (viewMode === "f2" && curFloor === 2);
  }
}

function setViewMode(mode) {
  viewMode = mode;
  touched = performance.now();
  for (const b of $("floors").querySelectorAll("button")) {
    b.classList.toggle("on", b.dataset.mode === mode);
  }
  if (mode === "f1") camGoalTarget.set(0, FLOOR_H * 0.45, 0);
  else if (mode === "f2") camGoalTarget.set(0, FLOOR_H * 1.48, 0);
  else camGoalTarget.set(0, FLOOR_H * 0.96, 0);
  updateVisibility();
}

$("floors").addEventListener("click", (e) => {
  const b = e.target.closest("button[data-mode]");
  if (b) setViewMode(b.dataset.mode);
});

// ---- her movement across 1F & 2F ----

let her = null;
let curFloor = 1;
let touched = 0;
let moving = false;
let plan = 0;
let seated = null;
let napping = false;

const doing = (text) => { $("doing").textContent = text; };
const faceTo = (deg) => THREE.MathUtils.degToRad(deg);
const towardCamera = () => {
  const p = her.root.getWorldPosition(new THREE.Vector3());
  return Math.atan2(camera.position.x - p.x, camera.position.z - p.z);
};

function turnTo(goal, k) {
  const r = her.root.rotation;
  const d = Math.atan2(Math.sin(goal - r.y), Math.cos(goal - r.y));
  r.y += d * Math.min(1, k);
}

const clock = new THREE.Clock();

async function movePoints(points, mine, speed = WALK) {
  if (!points.length) return true;
  her.play("walk");
  moving = true;
  try {
    for (const p of points) {
      while (true) {
        if (mine !== plan) return false;
        const pos = her.root.position;
        const dx = p.x - pos.x, dy = p.y - pos.y, dz = p.z - pos.z;
        const d = Math.hypot(dx, dy, dz);
        if (d < 0.03) {
          pos.copy(p);
          break;
        }
        await new Promise((r) => requestAnimationFrame(r));
        const dt = Math.min(0.1, clock.getDelta());
        const step = Math.min(d, speed * dt);
        pos.x += (dx / d) * step;
        pos.y += (dy / d) * step;
        pos.z += (dz / d) * step;
        if (Math.hypot(dx, dz) > 0.01) turnTo(Math.atan2(dx, dz), dt * 9);
      }
    }
    return true;
  } finally {
    moving = false;
  }
}

async function walkOnFloor(fl, cells, mine) {
  const y = floorY(fl);
  const pts = cells.map(([i, j]) => new THREE.Vector3(at(i), y, at(j)));
  return movePoints(pts, mine);
}

async function goToFloor(targetFloor, mine) {
  if (curFloor === targetFloor) return true;
  const here = cellOf(her.root.position);
  if (targetFloor === 2) {
    const p1 = route(1, here, [3, 2]);
    if (!p1 || !(await walkOnFloor(1, p1, mine))) return false;
    doing("上二楼阁楼");
    const climb = [
      new THREE.Vector3(STAIR_X, 0, STAIR_Z0 + 0.12),
      new THREE.Vector3(STAIR_X, FLOOR_H, STAIR_Z1 - 0.30),
      new THREE.Vector3(at(2), FLOOR_H, at(0)),
    ];
    if (!(await movePoints(climb, mine, WALK * 0.85))) return false;
    curFloor = 2;
    return true;
  } else {
    const p2 = route(2, here, [2, 0]);
    if (!p2 || !(await walkOnFloor(2, p2, mine))) return false;
    doing("下楼去一楼");
    const descend = [
      new THREE.Vector3(STAIR_X, FLOOR_H, STAIR_Z1 - 0.30),
      new THREE.Vector3(STAIR_X, 0, STAIR_Z0 + 0.12),
      new THREE.Vector3(at(3), 0, at(2)),
    ];
    if (!(await movePoints(descend, mine, WALK * 0.85))) return false;
    curFloor = 1;
    return true;
  }
}

function seatOf(id) {
  const p = pieces.get(id);
  const s = p.spec.seat, face = faceTo(s.face);
  const box = new THREE.Box3().setFromObject(p.object);
  const mid = box.getCenter(new THREE.Vector3()).sub(cube.position);
  mid.x += s.dx || 0;
  mid.z += s.dz || 0;
  const baseY = floorY(p.spec.floor);
  const ray = new THREE.Raycaster(
    new THREE.Vector3(mid.x, baseY + 2.0, mid.z).add(cube.position),
    new THREE.Vector3(0, -1, 0),
  );
  const hit = ray.intersectObject(p.object, true)[0];
  const top = hit ? hit.point.y : baseY + 0.42;
  return { floor: p.spec.floor, face, point: new THREE.Vector3(mid.x, top, mid.z) };
}

async function sitOn(id, mine) {
  const seat = seatOf(id);
  if (!(await goToFloor(seat.floor, mine))) return false;
  const here = cellOf(her.root.position);
  const goal = nearestFree(seat.floor, seat.point.x, seat.point.z, here);
  if (!goal) return false;
  const path = route(seat.floor, here, goal);
  if (!path || !(await walkOnFloor(seat.floor, path, mine))) return false;
  const h = her.sitHips || new THREE.Vector3(0, HEIGHT * 0.45, 0);
  const off = new THREE.Vector3(h.x, 0, h.z).applyAxisAngle(new THREE.Vector3(0, 1, 0), seat.face);
  const from = her.root.position.clone();
  const to = new THREE.Vector3(seat.point.x - off.x, seat.point.y + 0.02 - h.y, seat.point.z - off.z);
  const r0 = her.root.rotation.y;
  her.play("sit", { fade: 0.45 });
  for (let t = 0; t < 1; ) {
    if (mine !== plan) return false;
    await new Promise((r) => requestAnimationFrame(r));
    t = Math.min(1, t + clock.getDelta() / 0.55);
    her.root.position.lerpVectors(from, to, t);
    her.root.rotation.y = r0 + Math.atan2(Math.sin(seat.face - r0), Math.cos(seat.face - r0)) * t;
  }
  seated = id;
  return true;
}

function standUp() {
  napping = false;
  if (!seated) return;
  const p = her.root.position;
  const c = nearestFree(curFloor, p.x, p.z);
  if (c) p.set(at(c[0]), floorY(curFloor), at(c[1]));
  else p.y = floorY(curFloor);
  seated = null;
}

async function sendHerToSit(seatId, label, napAfter = false) {
  if (!her) return;
  const mine = ++plan;
  standUp();
  doing("走过去坐下…");
  if (await sitOn(seatId, mine)) {
    doing(label);
    if (napAfter) {
      napping = true;
    } else if (!focusActive) {
      await wait(16000);
      if (mine === plan && !focusActive) live();
    }
  }
}

const PLACES = [
  { floor: 1, seat: "chair", doing: "在一楼书桌前坐着", stay: [26, 55] },
  { floor: 1, seat: "couch", doing: "在一楼沙发上窝着", stay: [24, 50] },
  { floor: 1, cell: [2, 2], face: null, doing: "在一楼客厅走神", acts: ["relax_shift", "look_a", "look_b"], stay: [12, 22] },
  { floor: 1, cell: [0, 1], face: 180, doing: "看看一楼的小仙人掌", acts: ["look_a", "look_b", "wait"], stay: [10, 18] },
  { floor: 2, seat: "bed", doing: "在二楼床边发呆", stay: [24, 50] },
  { floor: 2, seat: "armchair", doing: "在二楼阁楼椅上休息", stay: [24, 52] },
  { floor: 2, cell: [1, 0], face: 180, doing: "在二楼翻看书架", acts: ["wait", "look_b", "relax_shift2"], stay: [12, 22] },
  { floor: 2, cell: [2, 2], face: null, doing: "在二楼伸了个懒腰", acts: ["stretch_yawn", "stretch_a", "stretch_b"], stay: [8, 15] },
  // With the computer home's actions: a round of a game, a phone call, a little spell, and crouching by the cactus
  // (seq: played once in order on arriving, before the usual small things)
  { floor: 1, cell: [2, 2], face: null, doing: "在一楼客厅打会儿游戏", acts: ["game_short", "game_short2"], stay: [12, 20] },
  { floor: 1, cell: [2, 2], face: null, doing: "在一楼客厅打电话", acts: ["call_short", "call_short2"], stay: [10, 18] },
  { floor: 2, cell: [2, 2], face: null, doing: "在二楼偷偷练小魔法", acts: ["cast_a_spell"], stay: [8, 14] },
  { floor: 1, cell: [0, 1], face: 180, doing: "蹲下来摸摸一楼的小仙人掌", seq: ["crouch_down", "crouch_pet", "crouch_up"],
    acts: ["look_a", "wait"], stay: [10, 16] },
];
let lastPlace = null;

const MICRO = ["relax_shift", "relax_shift2", "look_a", "look_b", "wait", "stretch_a"];
const recent = [];
function fresh(list) {
  const have = list.filter((c) => her.has(c));
  if (!have.length) return "idle";
  const pool = have.filter((c) => !recent.includes(c));
  const c = pick(pool.length ? pool : have);
  recent.push(c);
  if (recent.length > 3) recent.shift();
  return c;
}

async function linger(ms, acts, mine, standing) {
  const end = performance.now() + ms;
  let list = acts;
  while (mine === plan && performance.now() < end) {
    if (standing) {
      const ok = await her.play(fresh(list || MICRO), { once: true, fade: 0.3 });
      if (mine !== plan) return;
      if (ok) her.play("idle", { fade: 0.35 });
      list = MICRO;
    }
    await wait(Math.max(0, Math.min(end - performance.now(), rand(5, 11) * 1000)));
  }
}

// Plays a few clips one after another (crouch down, pet, stand up); false once a newer plan takes over.
async function playSeq(seq, mine) {
  for (const c of seq) {
    if (mine !== plan || !her.has(c)) return false;
    await her.play(c, { once: true, fade: 0.25 });
  }
  if (mine === plan) her.play("idle", { fade: 0.35 });
  return mine === plan;
}

async function live() {
  for (;;) {
    if (focusActive) return;
    const mine = ++plan;
    const place = pick(PLACES.filter((p) => p !== lastPlace));
    lastPlace = place;
    standUp();
    doing("在屋里溜达");
    let there = false;
    if (place.seat) {
      there = await sitOn(place.seat, mine);
      if (there) doing(place.doing);
    } else if (await goToFloor(place.floor, mine)) {
      const path = route(place.floor, cellOf(her.root.position), place.cell);
      there = path && (await walkOnFloor(place.floor, path, mine));
      if (there) {
        doing(place.doing);
        const face = place.face === null ? towardCamera() : faceTo(place.face);
        const r0 = her.root.rotation.y;
        for (let t = 0; t < 1 && mine === plan; ) {
          await new Promise((r) => requestAnimationFrame(r));
          t = Math.min(1, t + clock.getDelta() / 0.45);
          her.root.rotation.y = r0 + Math.atan2(Math.sin(face - r0), Math.cos(face - r0)) * t;
        }
      }
    }
    if (mine !== plan) return;
    if (!there) her.play("idle");
    if (there && place.seq) await playSeq(place.seq, mine);
    if (mine !== plan) return;
    await linger(rand(...place.stay) * 1000, there && !place.seat ? place.acts : null, mine, !(there && place.seat));
    if (mine !== plan) return;
  }
}

// ---- Interactive Tapping: Pet, Souvenirs, 3D Decor, Furniture & Floor ----

const pointer = new THREE.Raycaster();
let hitBox = null;
let downPt = null;

renderer.domElement.addEventListener("pointerdown", (e) => {
  touched = performance.now();
  downPt = { x: e.clientX, y: e.clientY };
});

async function handleDecorOrFurnitureTap(kind) {
  app?.haptic?.("tap");
  if (kind === "aquarium") {
    renderFishDexUi();
    openSheet("fish-sheet");
    showToast("🐟 小家鱼缸：点击图鉴可切换围着她游 / 放进小家");
    return;
  }
  if (kind === "keepsake") {
    renderKeepsakesUi();
    openSheet("keepsake-sheet");
    if (!focusActive) sendHerToSit("chair", "在书桌前看看珍藏的小纪念品 🔖");
    return;
  }
  if (kind === "notebook") {
    openDeskBooks("notebook");
    if (!focusActive) sendHerToSit("chair", "在书桌前翻看她的小笔记 🗒️");
    return;
  }
  if (kind === "diary" || kind === "desk") {
    openDeskBooks(kind === "desk" ? "notebook" : "diary");
    if (!focusActive) sendHerToSit("chair", kind === "desk" ? "在书桌前翻开小本子 🗒️" : "在书桌前翻看今日手账 📖");
    return;
  }
  if (kind === "arcade_mini") {
    renderTrophyUi();
    openSheet("trophy-sheet");
    showToast("🕹️ 迷你街机：查看你的小游戏荣誉战绩");
    return;
  }
  if (kind === "star_projector") {
    const palettes = [
      { name: "星耀蓝紫", light: "#a78bfa", dome: "#9f87ff", em: "#7c62f5" },
      { name: "暖金银河", light: "#ffd384", dome: "#ffcf72", em: "#e8a035" },
      { name: "极光薄荷", light: "#7be8d8", dome: "#6ee0cf", em: "#29b5a6" },
    ];
    animRefs.starColorIdx = (animRefs.starColorIdx + 1) % palettes.length;
    const p = palettes[animRefs.starColorIdx];
    animRefs.starLight?.color.set(p.light);
    animRefs.starDomeMat?.color.set(p.dome);
    animRefs.starDomeMat?.emissive.set(p.em);
    showToast(`🌠 星空投影已切换为「${p.name}」`);
    return;
  }
  if (kind === "lamp2") {
    lamp2ManualOff = !lamp2ManualOff;
    applyTimeLighting();
    showToast(lamp2ManualOff ? "💡 关掉了二楼落地灯" : "💡 打开了二楼落地灯");
    return;
  }
  if (kind === "cat_tower") {
    animRefs.catBallVel += 5.5;
    her?.triggerEarTwitch?.();
    showToast("🐱 拨了拨猫爬架上的毛球！");
    if (!focusActive && her?.has("crouch_play")) {
      const mine = ++plan;
      standUp();
      doing("蹲下来逗逗猫爬架上的毛球");
      if (await playSeq(["crouch_down", "crouch_play", "crouch_up"], mine)) {
        await wait(1200);
        if (mine === plan) live();
      }
    }
    return;
  }
  if (kind === "record_player") {
    showToast("💿 黑胶唱机转动起来了 ♪");
    if (!focusActive && her) {
      const mine = ++plan;
      standUp();
      her.triggerHappyEyes(3200);
      doing("跟着黑胶唱片轻轻哼歌 ♪");
      const ok = await her.play(fresh(["sing_short", "sing_short2", "sing_short3", "sing_short4", "cheer_short"]), { once: true, fade: 0.25 });
      if (ok && mine === plan) her.play("idle");
      await wait(2400);
      if (mine === plan) live();
    }
    return;
  }
  if (kind === "window_plant") {
    showToast("🪴 多肉胖乎乎的，晒得正舒服~");
    return;
  }
  if (kind === "bed") {
    if (focusActive) { showToast("专注期间先别去床上躺哦~"); return; }
    showToast("🛏️ 她去二楼床边打个小盹~");
    const mine = ++plan;
    standUp();
    if (await sitOn("bed", mine)) {
      doing("在二楼床边犯困打盹 zZ");
      napping = true;
      await wait(26000);
      if (mine === plan && !focusActive) live();
    }
    return;
  }
  if (kind === "couch" || kind === "armchair" || kind === "chair") {
    if (focusActive) return;
    const lbl = kind === "couch" ? "在一楼沙发上舒舒服服窝着" : kind === "armchair" ? "在二楼阁楼椅上歇会儿" : "坐回书桌前啦";
    sendHerToSit(kind, lbl);
  }
}

renderer.domElement.addEventListener("pointerup", async (e) => {
  if (!her || !downPt) return;
  const moved = Math.hypot(e.clientX - downPt.x, e.clientY - downPt.y);
  downPt = null;
  if (moved > 10 || viewMode === "shell") return;

  touched = performance.now();
  const r = renderer.domElement.getBoundingClientRect();
  pointer.setFromCamera(
    new THREE.Vector2(((e.clientX - r.left) / r.width) * 2 - 1, -((e.clientY - r.top) / r.height) * 2 + 1),
    camera,
  );

  // 1. Souvenir gift boxes on 1F low table
  if (viewMode !== "f2" && giftSlots.some((g) => g.visible) && pointer.intersectObjects(giftHits, false).length) {
    renderGiftCard();
    openSheet("gift-card");
    return;
  }

  // 2. Her 3D body
  if (pointer.intersectObject(hitBox).length) {
    app?.haptic?.("tap");
    if (focusActive) {
      her.triggerHappyEyes(2200);
      showToast("嘘…正在陪你专注中，加油 ✨");
      return;
    }
    const mine = ++plan;
    standUp();
    her.root.rotation.y = towardCamera();
    her.triggerHappyEyes(2600);
    doing("看见你啦");
    const ok = await her.play(fresh(["greet_01", "heart_short", "laugh_short", "stretch_yawn", "wave_goodbye_02", "greet_04",
      "greet_short3", "bow"]), { once: true, fade: 0.25 });
    if (ok && mine === plan) {
      her.play("idle");
      await wait(2400);
    }
    if (mine === plan) live();
    return;
  }

  // 3. Interactive 3D decor & furniture (visible on active floor only)
  const activeHits = decorHits.filter((h) => {
    if (viewMode === "f1" && h.floor !== 1) return false;
    if (viewMode === "f2" && h.floor !== 2) return false;
    let cur = h.mesh;
    while (cur) {
      if (!cur.visible) return false;
      cur = cur.parent;
    }
    return true;
  });
  if (activeHits.length) {
    const meshes = activeHits.map((h) => h.mesh);
    const dHit = pointer.intersectObjects(meshes, false)[0];
    if (dHit) {
      const entry = activeHits.find((h) => h.mesh === dHit.object);
      if (entry) {
        await handleDecorOrFurnitureTap(entry.kind);
        return;
      }
    }
  }

  // 4. Floor walking
  if (focusActive) return;
  const targets = viewMode === "f1" ? floor1Hits : viewMode === "f2" ? floor2Hits : [...floor2Hits, ...floor1Hits];
  const hit = pointer.intersectObjects(targets, false)[0];
  if (!hit) return;
  const hitFloor = floor2Hits.includes(hit.object) ? 2 : 1;
  const p = hit.point.clone().sub(cube.position);
  const mine = ++plan;
  standUp();
  if (!(await goToFloor(hitFloor, mine))) return;
  const here = cellOf(her.root.position);
  const goal = nearestFree(hitFloor, p.x, p.z, here);
  const path = goal && route(hitFloor, here, goal);
  if (path && (await walkOnFloor(hitFloor, path, mine))) {
    doing(`走到${hitFloor}楼这里来啦`);
    her.root.rotation.y = towardCamera();
    await her.play(fresh(["look_a", "look_b"]), { once: true });
    if (mine === plan) her.play("idle");
    await wait(3500);
  }
  if (mine === plan) live();
});

// ---- responsive framing ----

function frame(resetCam = false) {
  const w = stage.clientWidth, h = stage.clientHeight;
  renderer.setSize(w, h);
  camera.aspect = w / h;
  camera.updateProjectionMatrix();
  if (resetCam) {
    const dist = w < h ? 11.4 : 9.4;
    camera.position.set(dist * 0.56, dist * 0.62 + 1.2, dist * 0.72);
    controls.target.copy(camGoalTarget);
    controls.update();
  }
}
window.addEventListener("resize", () => frame(false));
frame(true);
controls.addEventListener("change", () => {
  touched = performance.now();
  updateVisibility();
});

// ---- in-room chat & full persisted history drawer ----

const chatLog = $("chat-log");
const chatInput = $("chat-input");
const chatSend = $("chat-send");
let chatRows = [];
let chatTotalCount = 0;
let chatHasMore = false;
let chatSearchQuery = "";

function formatDayDiv(ms) {
  const d = new Date(ms || Date.now());
  const now = new Date();
  const sameYear = d.getFullYear() === now.getFullYear();
  const startOfDay = (x) => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
  const diffDays = Math.round((startOfDay(now) - startOfDay(d)) / 86400000);
  if (sameYear && diffDays === 0) return "今天";
  if (sameYear && diffDays === 1) return "昨天";
  return sameYear ? `${d.getMonth() + 1}月${d.getDate()}日` : `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日`;
}

function formatHm(ms) {
  if (!ms) return "";
  const d = new Date(ms);
  return `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
}

function buildMsgNode(role, text, { at = 0, appName = "", hadScreen = false } = {}) {
  if (role === "sys") {
    const div = document.createElement("div");
    div.className = "msg sys";
    div.textContent = text;
    return div;
  }
  const wrap = document.createElement("div");
  wrap.className = `msg-wrap ${role === "user" ? "user" : "her"}`;
  const bubble = document.createElement("div");
  bubble.className = `msg ${role === "user" ? "user" : "her"}`;
  bubble.textContent = text;
  wrap.append(bubble);
  const metaParts = [];
  if (at) metaParts.push(formatHm(at));
  if (hadScreen) metaParts.push("👁️ 看屏");
  if (appName && appName !== "桌面") metaParts.push(`📱 ${appName}`);
  if (metaParts.length) {
    const meta = document.createElement("div");
    meta.className = "msg-meta";
    meta.textContent = metaParts.join(" · ");
    wrap.append(meta);
  }
  return wrap;
}

function addBubble(kind, text, opts = {}) {
  const node = buildMsgNode(kind, text, { at: opts.at || Date.now(), appName: opts.appName || "", hadScreen: Boolean(opts.hadScreen) });
  chatLog.append(node);
  chatLog.scrollTop = chatLog.scrollHeight;
  return node;
}

function renderChatList({ keepScrollTop = false } = {}) {
  const prevScrollH = chatLog.scrollHeight;
  const prevTop = chatLog.scrollTop;
  chatLog.innerHTML = "";
  const pill = $("chat-count-pill");
  if (pill) pill.textContent = `${chatTotalCount || chatRows.length} 条`;

  if (!chatRows.length) {
    addBubble("sys", chatSearchQuery ? `没找到包含「${chatSearchQuery}」的对话记录` : "聊过的每一句话都会自动存下来，随时可以回来翻看~");
    return;
  }
  if (chatHasMore) {
    const moreBtn = document.createElement("button");
    moreBtn.type = "button";
    moreBtn.className = "chat-load-more";
    moreBtn.textContent = "↑ 加载更早的历史对话";
    moreBtn.onclick = () => loadHistory({ appendOlder: true });
    chatLog.append(moreBtn);
  }

  let lastDay = "";
  for (const r of chatRows) {
    const dayStr = r.at ? formatDayDiv(r.at) : "";
    if (dayStr && dayStr !== lastDay) {
      const div = document.createElement("div");
      div.className = "chat-day-div";
      div.textContent = dayStr;
      chatLog.append(div);
      lastDay = dayStr;
    }
    chatLog.append(
      buildMsgNode(r.role === "user" ? "user" : "her", r.text, {
        at: r.at,
        appName: r.appName,
        hadScreen: r.hadScreen,
      }),
    );
  }
  if (keepScrollTop) {
    chatLog.scrollTop = Math.max(0, chatLog.scrollHeight - prevScrollH + prevTop);
  } else {
    chatLog.scrollTop = chatLog.scrollHeight;
  }
}

function loadHistory({ appendOlder = false } = {}) {
  if (app?.getHistoryPaged) {
    try {
      const oldestId = appendOlder && chatRows.length ? Number(chatRows[0].id || 0) : 0;
      const res = JSON.parse(app.getHistoryPaged(50, oldestId, chatSearchQuery));
      chatTotalCount = Number(res.total || 0);
      chatHasMore = Boolean(res.hasMore);
      const incoming = Array.isArray(res.items) ? res.items : [];
      chatRows = appendOlder ? [...incoming, ...chatRows] : incoming;
      renderChatList({ keepScrollTop: appendOlder });
      return;
    } catch {}
  }
  if (app?.getHistory) {
    try {
      const rows = JSON.parse(app.getHistory());
      chatRows = Array.isArray(rows) ? rows : [];
      chatTotalCount = chatRows.length;
      chatHasMore = false;
      renderChatList({ keepScrollTop: false });
      return;
    } catch {}
  }
  renderChatList({ keepScrollTop: false });
}

$("chat-search-toggle")?.addEventListener("click", () => {
  const bar = $("chat-search-bar");
  if (!bar) return;
  const next = !bar.classList.contains("open");
  bar.classList.toggle("open", next);
  if (next) $("chat-search-input")?.focus();
  else {
    chatSearchQuery = "";
    if ($("chat-search-input")) $("chat-search-input").value = "";
    loadHistory({ appendOlder: false });
  }
});
$("chat-search-input")?.addEventListener("input", (e) => {
  chatSearchQuery = String(e.target.value || "").trim();
  loadHistory({ appendOlder: false });
});
$("chat-search-clear")?.addEventListener("click", () => {
  chatSearchQuery = "";
  if ($("chat-search-input")) $("chat-search-input").value = "";
  loadHistory({ appendOlder: false });
});
$("chat-clear-btn")?.addEventListener("click", () => {
  if (!chatRows.length) return;
  if (!window.confirm("确定清空所有已保存的历史对话记录吗？（记忆本里的长期记忆不会删除）")) return;
  app?.clearChatHistory?.();
  chatRows = [];
  chatTotalCount = 0;
  chatHasMore = false;
  renderChatList({ keepScrollTop: false });
});

$("chat-btn").onclick = () => {
  loadHistory({ appendOlder: false });
  openSheet("chat-drawer");
  setTimeout(() => chatInput.focus(), 220);
};

let pendingBubble = null;
$("chat-form").addEventListener("submit", (e) => {
  e.preventDefault();
  const text = chatInput.value.trim();
  if (!text) return;
  chatInput.value = "";
  addBubble("user", text);
  if (/很累|好累|累坏|好烦|烦死|难过|委屈|压力|焦虑|心情不好|崩溃|不开心|想哭|郁闷/.test(text)) {
    $("room-cstyle-bar")?.classList.add("open");
  }
  if (!app?.sendRoomChat) {
    addBubble("her", "（在手机 App 里才能调用模型聊天哦）");
    return;
  }
  chatSend.disabled = true;
  pendingBubble = addBubble("her", "正在想…");
  doing("正在回你的消息…");
  app.sendRoomChat(text);
});

$("chat-style-toggle")?.addEventListener("click", () => {
  $("room-cstyle-bar")?.classList.toggle("open");
});

$("room-cstyle-pills")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-st]");
  if (!b) return;
  const st = b.dataset.st;
  const rem = Boolean($("room-cstyle-rem")?.checked);
  for (const x of $("room-cstyle-pills").querySelectorAll("button")) {
    x.classList.toggle("on", x.dataset.st === st);
  }
  app?.setCompanionStyle?.(st, rem);
  showToast(`已切换本次陪伴方式：${b.textContent}${rem ? "（已记住）" : "（仅本次）"}`);
});

$("keepsake-btn")?.addEventListener("click", () => {
  renderKeepsakesUi();
  openSheet("keepsake-sheet");
});

$("fish-btn")?.addEventListener("click", () => {
  renderFishDexUi();
  openSheet("fish-sheet");
});

$("fish-go-btn")?.addEventListener("click", () => {
  if (app?.startDesktopFishing) {
    closeAllSheets();
    app.startDesktopFishing();
  } else {
    showToast("在手机 App 里点这里就能立刻去桌面高台钓鱼啦 🎣");
  }
});

$("fish-mode-btns")?.addEventListener("click", (e) => {
  const b = e.target.closest("button[data-fmode]");
  if (!b) return;
  const mode = b.dataset.fmode;
  if (app?.setFishRoomMode) {
    app.setFishRoomMode(mode);
  } else if (roomContext.fishDex) {
    roomContext.fishDex.roomMode = mode;
    syncRoomFish3D();
    renderFishDexUi();
  }
});

function renderFishDexUi() {
  const dex = roomContext.fishDex;
  const grid = $("fish-grid");
  if (!grid) return;
  const items = dex?.items || [];
  const discovered = dex?.discovered || 0;
  const totalSpecies = dex?.totalSpecies || items.length || 14;
  const totalCatches = dex?.totalCatches || 0;
  const mode = dex?.roomMode || "tank";

  if ($("fish-sheet-title")) $("fish-sheet-title").textContent = `🐟 钓鱼收集图鉴（${discovered} / ${totalSpecies}）`;
  if ($("fish-stats-text")) $("fish-stats-text").textContent = `已收集 ${discovered} / ${totalSpecies} 种 · 共钓到 ${totalCatches} 条`;
  for (const b of $("fish-mode-btns")?.querySelectorAll("button[data-fmode]") || []) {
    b.classList.toggle("on", b.dataset.fmode === mode);
  }

  grid.innerHTML = "";
  for (const f of items) {
    const card = document.createElement("div");
    card.className = "fish-card" + (f.caught ? "" : " locked");
    const rarCls = `rar-${f.rarity || "common"}`;
    card.innerHTML = `
      <div class="fish-head">
        <span class="fish-name">
          <span class="fish-dot" style="background:${f.caught ? f.colorPrimary : "#bbb"};"></span>
          <span>${f.caught ? `${f.emoji} ${f.name}` : "❓ 未知鱼种"}</span>
        </span>
        <span class="fish-rar ${rarCls}">${f.rarityZh || "常见"}</span>
      </div>
      <div class="fish-sub"></div>
    `;
    const sub = card.querySelector(".fish-sub");
    if (f.caught) {
      sub.textContent = `最大 ${Number(f.bestCm || 0).toFixed(1)}cm · 钓到 ${f.count} 次\n「${f.herQuote}」`;
      sub.style.whiteSpace = "pre-line";
      const acts = document.createElement("div");
      acts.className = "fish-acts";
      const orbBtn = document.createElement("button");
      orbBtn.type = "button";
      orbBtn.className = f.inOrbit ? "on" : "";
      orbBtn.textContent = f.inOrbit ? "✨ 伴游中" : "✨ 围着她";
      orbBtn.onclick = () => {
        if (app?.toggleOrbitFish) app.toggleOrbitFish(f.id);
        else {
          f.inOrbit = !f.inOrbit;
          roomContext.fishDex.orbitFish = items.filter((x) => x.inOrbit);
          syncRoomFish3D();
          renderFishDexUi();
        }
      };
      const rmBtn = document.createElement("button");
      rmBtn.type = "button";
      rmBtn.className = f.inRoom ? "on" : "";
      rmBtn.textContent = f.inRoom ? "🏠 在小家" : "🏠 放小家";
      rmBtn.onclick = () => {
        if (app?.toggleRoomFish) app.toggleRoomFish(f.id);
        else {
          f.inRoom = !f.inRoom;
          roomContext.fishDex.roomFish = items.filter((x) => x.inRoom);
          syncRoomFish3D();
          renderFishDexUi();
        }
      };
      acts.append(orbBtn, rmBtn);
      card.append(acts);
    } else {
      sub.textContent = `线索：${f.hint}`;
    }
    grid.append(card);
  }
}

function syncLiving3dProps() {
  const plans = roomContext.living?.plans || [];
  const keepsakes = roomContext.keepsakes || [];

  // 1. Colored Whale Bookmark (from either keepsake placement or living plan progress!)
  const bmKs = keepsakes.find((k) => k.kind === "bookmark");
  const bmPlan = plans.find((p) => p.id === "whale_bookmark");
  if (living3d.bookmark) {
    if (bmKs) {
      if (bmKs.placement === "stowed") {
        living3d.bookmark.visible = false;
      } else if (bmKs.placement === "in_book") {
        living3d.bookmark.visible = true;
        living3d.bookmark.position.set(1.92, 0.728, 0.60);
        living3d.bookmark.rotation.set(0, 0.24, 0);
      } else {
        living3d.bookmark.visible = true;
        living3d.bookmark.position.set(1.74, 0.715, 0.72);
        living3d.bookmark.rotation.set(0, -0.35, 0);
      }
      living3d.bookmarkMat.color.set(bmKs.colorHex || "#76b8ec");
      living3d.bookmarkRibbon.visible = true;
    } else if (bmPlan && bmPlan.started) {
      living3d.bookmark.visible = true;
      living3d.bookmark.position.set(1.74, 0.715, 0.72);
      living3d.bookmark.rotation.set(0, -0.35, 0);
      living3d.bookmarkMat.color.set(bmPlan.stage >= 1 ? (bmPlan.colorHex || "#76b8ec") : "#f7f1e3");
      living3d.bookmarkRibbon.visible = bmPlan.stage >= 2;
    } else {
      living3d.bookmark.visible = false;
    }
  }

  // 2. Blooming Window Flower Pot (grow_flower)
  const flPlan = plans.find((p) => p.id === "grow_flower");
  if (living3d.flower) {
    if (flPlan && flPlan.started) {
      living3d.flower.group.visible = true;
      living3d.flower.sprout.visible = flPlan.stage >= 1;
      living3d.flower.bud.visible = flPlan.stage === 2;
      living3d.flower.bloom.visible = flPlan.stage >= 3;
    } else {
      living3d.flower.group.visible = false;
    }
  }

  // 3. Little Gift Box (prep_gift)
  const gfPlan = plans.find((p) => p.id === "prep_gift");
  if (living3d.giftBox) {
    living3d.giftBox.visible = Boolean(gfPlan && gfPlan.started && gfPlan.stage >= 1);
  }

  // 4. Keepsake Frame, Chess Scroll & Focus Lamp on desk (respecting stowed placement!)
  if (living3d.frame) {
    living3d.frame.visible = keepsakes.some((k) => (k.kind === "project_frame" || k.kind === "first_meet") && k.placement !== "stowed");
  }
  if (living3d.chess) {
    living3d.chess.visible = keepsakes.some((k) => k.kind === "chess_board" && k.placement !== "stowed");
  }
  if (living3d.lamp) {
    living3d.lamp.visible = keepsakes.some((k) => k.kind === "focus_lamp" && k.placement !== "stowed");
  }
}

function renderKeepsakesUi() {
  const list = $("keepsake-list");
  if (!list) return;
  const keepsakes = roomContext.keepsakes || [];
  list.innerHTML = "";
  if (!keepsakes.length) {
    list.innerHTML = `<div style="text-align:center;padding:24px 12px;color:var(--soft);font-size:13px;line-height:1.7;">
      小屋里还没有收进纪念品。<br>给画好的鲸鱼书签取名字、赢下第一盘井字棋、一起专注一次，或完成一件惦记的事，都会在这里留下独一无二的纪念物件。
    </div>`;
    return;
  }
  for (const k of keepsakes) {
    const card = document.createElement("div");
    card.className = "ks-card";
    const placeZh = k.placement === "in_book" ? "夹在书里" : (k.placement === "stowed" ? "已收进盒子" : "摆在书桌上");
    card.innerHTML = `
      <div class="ks-top">
        <b></b>
        <span style="font-size:11px;padding:2px 8px;border-radius:999px;background:rgba(198,125,75,0.14);color:var(--who);font-weight:700;">${placeZh}</span>
      </div>
      <div class="ks-mem"></div>
    `;
    card.querySelector("b").textContent = k.title;
    card.querySelector(".ks-mem").textContent = k.textCleared
      ? "这件纪念品的私密文字已随关联笔记删除而永久清除，空白物件安静留在了小屋里。"
      : (k.memoryText || "真实一起经历过的小纪念。");

    const acts = document.createElement("div");
    acts.className = "ks-acts";
    const mkBtn = (label, active, fn) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = "ks-btn" + (active ? " on" : "");
      b.textContent = label;
      b.onclick = fn;
      acts.append(b);
    };
    mkBtn("摆在书桌上", k.placement === "desk", () => {
      app?.setKeepsakePlacement?.(k.id, "desk");
      k.placement = "desk";
      syncLiving3dProps();
      renderKeepsakesUi();
      showToast("摆回书桌上啦 ✨");
    });
    if (k.kind === "bookmark") {
      mkBtn("夹进小本子里", k.placement === "in_book", () => {
        app?.setKeepsakePlacement?.(k.id, "in_book");
        k.placement = "in_book";
        syncLiving3dProps();
        renderKeepsakesUi();
        showToast("轻轻夹进书桌上的小本子里啦 🔖");
      });
    }
    mkBtn(k.placement === "stowed" ? "已收起来（回忆不丢）" : "收进盒子里", k.placement === "stowed", () => {
      app?.setKeepsakePlacement?.(k.id, "stowed");
      k.placement = "stowed";
      syncLiving3dProps();
      renderKeepsakesUi();
      showToast("收好啦，回忆会一直留着，随时可以再拿出来");
    });
    if (k.linkedNoteId && !k.textCleared) {
      mkBtn("🗒️ 翻到当时约定", false, () => {
        closeAllSheets();
        openDeskBooks("notebook");
        deskNotebook.openNoteById(k.linkedNoteId);
      });
    }
    card.append(acts);
    list.append(card);
  }
}

// ---- Kotlin -> JS hooks ----

window.nookling = {
  setAwake: (yes) => loop.setAwake(Boolean(yes)),
  setMusic: (on) => {
    roomContext.isMusicPlaying = Boolean(on);
    touched = performance.now();
    if (roomContext.isMusicPlaying && !moving && !napping) {
      doing("听着你的歌跟着打节拍 ♪ ♫");
    }
  },
  setAccessories: (raw) => {
    const list = Array.isArray(raw)
      ? raw
      : String(raw || "").split(",").map((s) => s.trim()).filter(Boolean);
    her?.setAccessories?.(list);
  },
  setProfile: (name, visitorText, recentMemoryText) => {
    if (name) {
      $("name").textContent = name;
      $("chat-title").textContent = `和 ${name} 聊聊`;
      $("diary-title").textContent = `🗒️ ${name} 的小笔记与手账`;
      const ht = $("hero-summon-title");
      if (ht) ht.textContent = `喊${name}出来`;
    }
    const memPeek = $("mem-peek");
    if (recentMemoryText) {
      memPeek.textContent = `📝 ${recentMemoryText}`;
      memPeek.classList.add("show");
    } else {
      memPeek.classList.remove("show");
    }
    const tag = $("visit-tag");
    if (visitorText) {
      tag.textContent = visitorText;
      tag.classList.add("show");
      giftSlots[0].visible = true;
    } else {
      tag.classList.remove("show");
    }
  },
  setRoomContext: (jsonStr) => {
    try {
      const data = typeof jsonStr === "string" ? JSON.parse(jsonStr) : jsonStr;
      roomContext = { ...roomContext, ...data };
      // Sync hero summon portrait button & live status dot
      const heroImg = $("hero-summon-img");
      if (heroImg && data.characterModel) {
        heroImg.src = `./thumbs/${data.characterModel}.jpg`;
      }
      const outBtn = $("out");
      if (outBtn) outBtn.classList.toggle("live", Boolean(data.petRunning));
      const heroSub = $("hero-summon-sub");
      if (heroSub) heroSub.textContent = data.petRunning ? "立刻去探头 ✨" : "去桌面陪你";
      // Sync persisted Focus Lock countdown if active!
      if (typeof data.focusLockModeEnabled === "boolean" && $("sw-focus-lock")) {
        $("sw-focus-lock").checked = data.focusLockModeEnabled;
      }
      const lockEnd = Number(data.focusLockEndAt || 0);
      if (lockEnd > Date.now()) {
        attachFocusTimer(lockEnd, Number(data.focusLockDurationMin || 25), true);
      } else if (focusActive && focusLockedMode && lockEnd === 0) {
        stopFocusSession(false);
      }
      const gifts = roomContext.gifts || [];
      giftSlots.forEach((g, idx) => { g.visible = idx < gifts.length; });
      if (gifts.length && !$("visit-tag").classList.contains("show")) {
        const latest = gifts[0];
        $("visit-tag").textContent = `🎁 ${latest.gift}（点茶几礼盒查看）`;
        $("visit-tag").classList.add("show");
      }
      syncShopUi();
      renderDiaryUi();
      syncLiving3dProps();
      renderKeepsakesUi();
      syncRoomFish3D();
      renderFishDexUi();
      if (data.notebook) deskNotebook.setData(data.notebook);
      if (data.activeCompanionStyle && $("room-cstyle-pills")) {
        for (const x of $("room-cstyle-pills").querySelectorAll("button")) {
          x.classList.toggle("on", x.dataset.st === data.activeCompanionStyle);
        }
      }
      applyTimeLighting();
    } catch {}
  },
  onNotebookUpdated: (jsonStr) => {
    deskNotebook.setData(jsonStr);
  },
  onShopUpdated: (ok, msg, shopJsonStr) => {
    try {
      roomContext.shop = JSON.parse(shopJsonStr);
      syncShopUi();
    } catch {}
    showToast(msg || (ok ? "已更新小家装扮 ✨" : "操作失败"));
    if (ok && her) {
      her.triggerHappyEyes(2200);
      doing("哇，小家变更好看啦 ✨");
    }
  },
  onDiaryUpdated: (ok, msg, entriesJsonStr) => {
    const btn = $("diary-write-btn");
    if (btn) { btn.disabled = false; btn.textContent = "✨ 写今天"; }
    try {
      roomContext.diaries = JSON.parse(entriesJsonStr);
      renderDiaryUi();
    } catch {}
    showToast(msg || "手账已更新 📖");
    if (ok && her) {
      her.triggerHappyEyes(2400);
      doing("今天的手账写好啦 📖");
    }
  },
  onFocusReward: (minutes, reward, shopJsonStr) => {
    try {
      roomContext.shop = JSON.parse(shopJsonStr);
      syncShopUi();
    } catch {}
    showToast(`🍅 完成 ${minutes} 分钟专注陪伴！获得 +${reward}⭐ 星光币`, 3800);
  },
  onChatReply: (reply, isError) => {
    chatSend.disabled = false;
    if (pendingBubble) {
      pendingBubble.remove();
      pendingBubble = null;
    }
    if (isError) {
      addBubble("sys", reply);
    } else {
      for (const line of String(reply || "").split("\n").map((s) => s.trim()).filter(Boolean)) {
        addBubble("her", line);
      }
      chatTotalCount += 2;
      if ($("chat-count-pill")) $("chat-count-pill").textContent = `${chatTotalCount} 条`;
    }
    if (!isError && her) {
      touched = performance.now();
      her.triggerHappyEyes(2400);
      her.play("greet_01", { once: true }).then((ok) => { if (ok) her.play("idle"); });
      doing("刚回完你的消息");
    }
  },
};

$("out").onclick = () => (app ? app.letOut() : showToast("在手机 App 里才能开启屏幕陪伴"));
$("wardrobe-btn")?.addEventListener("click", () => (app?.wardrobe ? app.wardrobe() : showToast("在手机 App 里打开大屏穿搭间")));
$("memory-btn").onclick = () => app?.memory?.();
$("mem-peek").onclick = () => app?.memory?.();
$("visit-btn").onclick = () => app?.visit?.();
$("settings").onclick = () => app?.settings?.();

// ---- main animation loop & startup ----

let animClock = 0;
const loop = drawLoop((dt) => {
  animClock += dt;
  controls.target.lerp(camGoalTarget, Math.min(1, dt * 6));
  controls.update();

  // Animate interactive 3D decor!
  if (animRefs.diarySpark) {
    animRefs.diarySpark.position.y = 0.16 + Math.sin(animClock * 2.6) * 0.025;
    animRefs.diarySpark.rotation.y += dt * 1.4;
  }
  for (const fb of animRefs.fairyBulbs) {
    if (fb.mesh.parent?.visible) {
      const s = 0.85 + 0.25 * Math.sin(animClock * 2.4 + fb.phase);
      fb.mesh.scale.setScalar(s);
    }
  }
  if (animRefs.starOrbCluster?.parent?.visible) {
    animRefs.starOrbCluster.rotation.y += dt * 0.32;
    animRefs.starOrbCluster.position.y = 1.05 + Math.sin(animClock * 1.1) * 0.04;
  }
  if (animRefs.recordDisc?.parent?.visible) {
    animRefs.recordDisc.rotation.y -= dt * 2.1;
    for (const n of animRefs.recordNotes) {
      const u = (animClock * 0.55 + n.phase) % 1;
      n.mesh.position.y = 0.56 + u * 0.42;
      n.mesh.material.opacity = Math.sin(u * Math.PI) * 0.85;
    }
  }
  if (animRefs.catBall?.parent?.visible) {
    const targetAng = Math.sin(animClock * 1.8) * 0.08;
    animRefs.catBallVel += ((targetAng - animRefs.catBallAngle) * 28 - animRefs.catBallVel * 3.2) * Math.min(0.05, dt);
    animRefs.catBallAngle += animRefs.catBallVel * Math.min(0.05, dt);
    animRefs.catBall.rotation.z = animRefs.catBallAngle;
  }
  if (animRefs.arcadeScreenMat && animRefs.arcadeScreenMat.color) {
    const hue = (0.52 + Math.sin(animClock * 1.2) * 0.08 + 1) % 1;
    animRefs.arcadeScreenMat.color.setHSL(hue, 0.78, 0.72);
  }

  if (her) {
    const roomGroove = roomContext.isMusicPlaying && !moving && !napping ? 1.0 : 0.0;
    her.setOverlay({
      moveX: moving ? 0.45 : 0,
      moveY: 0,
      musicGroove: roomGroove,
      eyeMode: (napping || (roomContext.isLateNight && seated === "bed")) ? "sleepy" : (roomGroove > 0.5 && Math.sin(animClock * 1.5) > 0.35) ? "happy" : "auto",
      tailSpeed: moving ? 1.35 : roomContext.isMusicPlaying ? 1.9 : focusActive ? 0.65 : 0.95,
      tailAmp: roomContext.isMusicPlaying ? 1.45 : focusActive ? 0.7 : 0.95,
    });
    her.update(dt);
  }
  if (her && hitBox) {
    hitBox.position.copy(her.root.position).add(cube.position).setY(her.root.position.y + HEIGHT / 2);
  }
  for (let i = 0; i < giftSlots.length; i++) {
    if (giftSlots[i].visible) giftSlots[i].rotation.y += dt * (0.48 + i * 0.14);
  }
  // Animate 1F Glass Aquarium kelp, bubbles & swimming 3D fish + free-floating air fish!
  if (roomAquarium.visible) {
    for (const k of roomAquarium.userData.kelpBlades || []) {
      k.mesh.rotation.z = Math.sin(animClock * 1.9 + k.phase) * 0.14;
    }
    for (const b of roomAquarium.userData.bubbles || []) {
      b.mesh.position.y += dt * 0.16;
      b.mesh.position.x = b.baseX + Math.sin(animClock * 3.1 + b.phase) * 0.015;
      if (b.mesh.position.y > 0.84) b.mesh.position.y = 0.43;
    }
    const fg = roomAquarium.userData.fishGroup;
    for (const e of tankFishEntries) {
      const a = animClock * e.speed + e.phase;
      const na = a + Math.sign(e.speed) * 0.08;
      const x = Math.cos(a) * e.rx;
      const z = Math.sin(a * 1.35) * e.rz;
      const y = e.yOff + Math.sin(animClock * 1.4 + e.phase) * e.ry * 0.55;
      const nx = Math.cos(na) * e.rx;
      const nz = Math.sin(na * 1.35) * e.rz;
      const ny = e.yOff + Math.sin((animClock + 0.08) * 1.4 + e.phase) * e.ry * 0.55;
      e.mesh.position.set(x, y, z);
      e.mesh.lookAt(fg.localToWorld(new THREE.Vector3(nx, ny, nz)));
      animate3DFish(e.mesh, animClock, e.phase);
    }
  }
  if (floatFishEntries.length) {
    for (const e of floatFishEntries) {
      const a = animClock * e.speed + e.phase;
      const na = a + Math.sign(e.speed) * 0.08;
      const x = e.cx + Math.cos(a) * e.rx;
      const z = e.cz + Math.sin(a) * e.rz;
      const y = e.cy + Math.sin(animClock * 1.35 + e.phase) * e.bob;
      const nx = e.cx + Math.cos(na) * e.rx;
      const nz = e.cz + Math.sin(na) * e.rz;
      const ny = e.cy + Math.sin((animClock + 0.08) * 1.35 + e.phase) * e.bob;
      e.mesh.position.set(x, y, z);
      e.mesh.lookAt(roomFloatFishGroup.localToWorld(new THREE.Vector3(nx, ny, nz)));
      animate3DFish(e.mesh, animClock, e.phase);
    }
  }
  updateVisibility();
  renderer.render(scene, camera);
}, () => (moving || roomContext.isMusicPlaying || tankFishEntries.length > 0 || floatFishEntries.length > 0 || (roomContext.fishDex?.orbitFish?.length > 0) || performance.now() - touched < AWAKE_FOR || her?.current?.loop === THREE.LoopOnce ? FAST : SLOW));

function placeInitialLivingScene() {
  const placeOnSeat = (seatId, label) => {
    const seat = seatOf(seatId);
    curFloor = seat.floor;
    const h = her.sitHips || new THREE.Vector3(0, HEIGHT * 0.45, 0);
    const off = new THREE.Vector3(h.x, 0, h.z).applyAxisAngle(new THREE.Vector3(0, 1, 0), seat.face);
    her.root.position.set(seat.point.x - off.x, seat.point.y + 0.02 - h.y, seat.point.z - off.z);
    her.root.rotation.y = seat.face;
    seated = seatId;
    her.play("sit");
    doing(label);
  };

  if (roomContext.isMusicPlaying) {
    curFloor = 1;
    her.root.position.set(at(2), 0, at(2));
    her.root.rotation.y = towardCamera();
    her.play(her.has("sing_short") ? "sing_short" : "idle");
    doing("听着你的歌在客厅哼歌 ♪");
    return;
  }
  // Room priority: resume what she is currently working on at her desk BEFORE scheduling idle wandering!
  if (roomContext.activePlan && roomContext.activePlan.doingText) {
    placeOnSeat("chair", roomContext.activePlan.doingText);
    return;
  }
  if (roomContext.isLateNight) {
    placeOnSeat(Math.random() < 0.55 ? "bed" : "armchair", "夜深了，在二楼开着台灯窝着");
    return;
  }
  if (roomContext.recentEventKind === "game") {
    placeOnSeat("couch", "刚和你玩完小游戏，回沙发歇会儿 🎮");
    return;
  }
  if (roomContext.recentEventKind === "slide_ride") {
    placeOnSeat("couch", "刚在屏幕滑完滑梯回来歇会儿");
    return;
  }
  if (roomContext.recentEventKind === "blow_bubbles") {
    placeOnSeat("couch", "刚吹完泡泡回沙发坐会儿");
    return;
  }

  const pickScene = Math.random();
  if (pickScene < 0.28) {
    placeOnSeat("chair", "在一楼书桌前坐着发呆");
  } else if (pickScene < 0.54) {
    placeOnSeat("couch", "在一楼沙发上窝着");
  } else if (pickScene < 0.78) {
    placeOnSeat("armchair", "在二楼阁楼椅上晒太阳");
  } else {
    curFloor = 2;
    her.root.position.set(at(1), FLOOR_H, at(0));
    her.root.rotation.y = faceTo(180);
    her.play("idle");
    doing("在二楼翻看书架");
  }
}

// Optional demo query params for offline preview inspection (?demoDecor=1&demoTheme=starry_lavender&demoAtmo=sunset)
const qp = new URLSearchParams(location.search);
  const qpModel = qp.get("model");
  if (qpModel && $("hero-summon-img")) $("hero-summon-img").src = `./thumbs/${qpModel}.jpg`;
  if (qp.get("demoAtmo") && ATMO_THEMES[qp.get("demoAtmo")]) {
  atmoOverride = qp.get("demoAtmo");
}

applyTimeLighting();
await Promise.all(FURNITURE.map(place));
her = await Her.load({ shadows: true });
cube.add(her.root);
hitBox = new THREE.Mesh(
  new THREE.CylinderGeometry(0.34, 0.34, HEIGHT),
  new THREE.MeshBasicMaterial({ visible: false }),
);
scene.add(hitBox);
$("wait").hidden = true;

if (qp.get("demoDecor") === "1") {
  roomContext.shop.activeTheme = qp.get("demoTheme") || "starry_lavender";
  roomContext.shop.activeDecor = ["fairy_lights", "window_plant", "star_projector", "record_player", "arcade_mini", "cat_tower"];
  roomContext.shop.coins = 128;
  syncShopUi();
}
if (qp.get("demoNotebook") === "1") {
  roomContext.activePlan = { id: "whale_bookmark", title: "画鲸鱼书签", doingText: "在书桌前构思鲸鱼书签 🐋" };
  deskNotebook.setData({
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
  openDeskBooks("notebook");
}
if (qp.get("demoLiving") === "1") {
  roomContext.living = {
    plans: [
      { id: "whale_bookmark", emoji: "🐋", title: "画鲸鱼书签", started: true, stage: 2, totalStages: 4, stageTitle: "画完啦", stageSummary: "小鲸鱼书签画完晾干啦！还留着空白等你一起取名字", waitingForUser: true, done: false, supportsColor: true, color: "sky_blue", colorName: "浅蓝色", colorHex: "#76B8EC", customName: "" },
      { id: "grow_flower", emoji: "🌷", title: "窗台养花", started: true, stage: 3, totalStages: 4, stageTitle: "开出小花啦", stageSummary: "窗台的小花盛开啦！不管多久回来它都会一直好好开着", waitingForUser: false, done: true, supportsColor: false, color: "", colorName: "", colorHex: "", customName: "" },
      { id: "knit_scarf", emoji: "🧣", title: "织一条暖围巾", started: true, stage: 2, totalStages: 3, stageTitle: "织好戴上啦", stageSummary: "围巾织好啦！软软的围在脖子上特别暖和", waitingForUser: false, done: true, supportsColor: true, color: "caramel", colorName: "暖焦糖", colorHex: "#C97E48", customName: "" },
      { id: "prep_gift", emoji: "🎁", title: "准备小礼物", started: true, stage: 2, totalStages: 3, stageTitle: "摆在书桌上啦", stageSummary: "小礼物准备妥当摆在书桌边啦", waitingForUser: false, done: true, supportsColor: false, color: "", colorName: "", colorHex: "", customName: "" },
    ],
    scarfColorHex: "#C97E48",
  };
  roomContext.keepsakes = [
    { id: "ks_bm", sourceKey: "plan:whale_bookmark", kind: "bookmark", title: "鲸鱼书签「浪花」", customName: "浪花", memoryText: "画好的浅蓝色鲸鱼书签，我们一起给它取名叫「浪花」。", color: "sky_blue", colorHex: "#76B8EC", placement: "desk", textCleared: false },
    { id: "ks_fm", sourceKey: "milestone:first_meet", kind: "first_meet", title: "💌 初遇卡片", customName: "", memoryText: "12月12日，和小窝在两层小窝里第一次见面的纪念卡。", color: "", placement: "desk", textCleared: false },
    { id: "ks_ch", sourceKey: "milestone:first_ttt_win", kind: "chess_board", title: "⭕ 第一盘获胜的棋谱", customName: "", memoryText: "一起在手机屏幕上下的井字棋，珍藏下赢得第一盘的那张手绘棋谱。", color: "", placement: "desk", textCleared: false },
    { id: "ks_lp", sourceKey: "milestone:first_focus", kind: "focus_lamp", title: "🏮 一起专注过的台灯", customName: "", memoryText: "一起安静专注过的暖光小台灯（已陪你专注 3 次，共 75 分钟）。", color: "", placement: "desk", textCleared: false },
  ];
  roomContext.activePlan = { id: "whale_bookmark", title: "画鲸鱼书签", doingText: "在书桌前忙着「画鲸鱼书签」· 画完啦" };
  her.setAccessories(["scarf_knit:#C97E48", "beret_warm"]);
  syncLiving3dProps();
  renderKeepsakesUi();
  if (qp.get("openKeepsakes") === "1") openSheet("keepsake-sheet");
  if (qp.get("openPlans") === "1") {
    deskNotebook.setData({
      herName: "小窝",
      counts: { user: 1, her: 2, together: 0 },
      livingPlans: roomContext.living.plans,
      shares: [
        { id: "share_bm_color", kind: "bookmark_color", title: "🐋 鲸鱼书签挑个颜色", prompt: "我正在画鲸鱼书签呢，你觉得涂什么颜色更好看呀？", options: [{ id: "sky_blue", label: "浅蓝色", swatch: "#76B8EC" }, { id: "star_purple", label: "星空紫", swatch: "#9B7FE8" }, { id: "warm_coral", label: "暖珊瑚", swatch: "#EB8C72" }], answeredOption: "sky_blue" },
        { id: "share_hairpiece", kind: "try_hairpiece", title: "🎀 帮我挑一款发饰试戴", prompt: "我翻出两款头饰想试试看，你觉得戴哪一个更配呀？", options: [{ id: "beret_warm", label: "🥐 暖焦糖贝雷帽" }, { id: "crown_star", label: "👑 星星小王冠" }, { id: "none", label: "先保持现在这样" }], answeredOption: "" },
      ],
      notes: [
        { id: 2, page: "her", text: "浅蓝色鲸鱼书签画完啦！还留着名字等你一起取。", detail: "小鲸鱼书签画完晾干啦！（进度 3/4）", status: "active", source: "小屋计划", planId: "whale_bookmark", pendingInvite: false, whenLabel: "", askCount: 0, outcome: "", feeling: "", history: [], createdAt: Date.now() - 3600000, updatedAt: Date.now() },
      ],
    });
    openDeskBooks("notebook");
    document.querySelector(".nb-tabs button:nth-child(2)")?.click();
  }
}
if (qp.get("demoFish") === "1") {
  const sampleItems = [
    { id: "goldfish_orange", name: "橘子小金鱼", emoji: "🐠", rarity: "common", rarityZh: "常见", bodyShape: "goldfish", colorPrimary: "#FF8C42", colorSecondary: "#FFE0B2", glowColor: "", caught: true, count: 4, bestCm: 13.4, inOrbit: true, inRoom: true, herQuote: "圆鼓鼓的像一颗会游泳的小橘子！" },
    { id: "sakura_betta", name: "樱花飘纱斗鱼", emoji: "🌸", rarity: "uncommon", rarityZh: "稀罕", bodyShape: "goldfish", colorPrimary: "#FF9EB8", colorSecondary: "#FFF0F5", glowColor: "#FFB7CE", caught: true, count: 2, bestCm: 15.8, inOrbit: false, inRoom: true, herQuote: "尾巴像樱花花瓣一样飘起来啦~" },
    { id: "moon_jelly", name: "深夜月光水母", emoji: "🪼", rarity: "rare", rarityZh: "珍稀", bodyShape: "jellyfish", colorPrimary: "#B49BFF", colorSecondary: "#7AE5FF", glowColor: "#C4A8FF", caught: true, count: 2, bestCm: 14.2, inOrbit: true, inRoom: true, herQuote: "软绵绵透着月光，放进屋里半空飘着超治愈🌙" },
    { id: "cloud_whale_calf", name: "云朵小鲸苗", emoji: "🐋", rarity: "legendary", rarityZh: "传说", bodyShape: "whale_calf", colorPrimary: "#8EC8F8", colorSecondary: "#FFFFFF", glowColor: "#B8E1FF", caught: true, count: 1, bestCm: 26.8, inOrbit: true, inRoom: true, herQuote: "天哪！从高空云海里钓到一只迷你云朵小鲸鱼🐋✨" },
    { id: "starlight_koi", name: "星河锦鲤", emoji: "🌌", rarity: "legendary", rarityZh: "传说", bodyShape: "koi", colorPrimary: "#5A4AE3", colorSecondary: "#FFD86B", glowColor: "#9D8CFF", caught: true, count: 1, bestCm: 31.2, inOrbit: false, inRoom: true, herQuote: "哇——是背上落满星星的星河锦鲤！！" },
    { id: "note_angel", name: "音符神仙鱼", emoji: "🎵", rarity: "rare", rarityZh: "珍稀", bodyShape: "tropical", colorPrimary: "#F9D66B", colorSecondary: "#3B3146", glowColor: "#FFE082", caught: false, count: 0, bestCm: 0, inOrbit: false, inRoom: false, hint: "听歌的时候甩杆，它最容易被旋律吸引" },
  ];
  roomContext.fishDex = {
    discovered: 5,
    totalSpecies: 14,
    totalCatches: 10,
    roomMode: qp.get("fishMode") || "both",
    orbitFish: sampleItems.filter((x) => x.inOrbit),
    roomFish: sampleItems.filter((x) => x.inRoom),
    items: sampleItems,
  };
  syncRoomFish3D();
  renderFishDexUi();
  if (qp.get("openFish") === "1") openSheet("fish-sheet");
  if (qp.get("demoFloor") === "f1") {
    document.querySelector('#floors button[data-mode="f1"]')?.click();
  }
}
if (app?.ready) app.ready();
await wait(60);
placeInitialLivingScene();
applyTimeLighting();
updateVisibility();
renderer.render(scene, camera);

const hint = $("hint");
hint.classList.add("show");
setTimeout(() => hint.classList.remove("show"), 5200);

await wait(roomContext.activePlan ? 20000 : 9500);
if (plan === 0 && !focusActive) live();
