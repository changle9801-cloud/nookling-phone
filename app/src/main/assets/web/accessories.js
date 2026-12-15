// Procedural 3D bone-attached wearable accessories for all 5 chibi characters!
// Uses exact rest-pose inverse-matrix mounts (headMount & handMount) so coordinates are clean world-aligned:
//   headMount: origin = (0, eyeY, headCenterZ), +X = char-left, +Y = up, +Z = nose forward
//   handMount: origin = leftHand center,        +X = outward,   +Y = up, +Z = forward
// Automatically adapts material finish to the active render style (figurine, cel, crayon, hologram, felt, etc.).

import * as THREE from "three";

// Calibrated per-model head geometry metrics (measured directly from glTF meshes at HEIGHT = 1.45m)
export const HEAD_FIT = {
  her_v2:         { eyeY: 1.065, eyeSep: 0.092, faceZ: 0.154, headCenterZ: -0.022, crownY: 1.405, earX: 0.228, beretTilt: 0.15, beretX: 0.036 },
  gemini_cat:     { eyeY: 1.064, eyeSep: 0.080, faceZ: 0.160, headCenterZ: -0.005, crownY: 1.375, earX: 0.232, beretTilt: -0.14, beretX: -0.035 },
  qwen_goth:      { eyeY: 1.042, eyeSep: 0.093, faceZ: 0.114, headCenterZ: -0.036, crownY: 1.375, earX: 0.236, beretTilt: -0.13, beretX: -0.030 },
  deepseek_whale: { eyeY: 1.081, eyeSep: 0.087, faceZ: 0.155, headCenterZ: -0.015, crownY: 1.395, earX: 0.226, beretTilt: 0.15, beretX: 0.036 },
  gpt_dragon:     { eyeY: 1.036, eyeSep: 0.094, faceZ: 0.140, headCenterZ: -0.045, crownY: 1.365, earX: 0.232, beretTilt: 0.04, beretX: 0.0 },
  // The computer home's figures (rays through the scaled files, 2026-12-11). eyeX / yaw: a head that rests a little
  // off-centre or turned, so what she wears sits square on her face.
  home_claude:       { eyeY: 1.066, eyeSep: 0.091, faceZ: 0.200, headCenterZ: 0.012, crownY: 1.405, earX: 0.235, beretTilt: 0.15, beretX: 0.036 },
  home_codex:        { eyeY: 1.009, eyeSep: 0.098, faceZ: 0.172, headCenterZ: -0.034, crownY: 1.390, earX: 0.235, beretTilt: 0.15, beretX: 0.036 },
  home_codex_dragon: { eyeY: 1.030, eyeSep: 0.083, faceZ: 0.243, headCenterZ: 0.080, crownY: 1.310, earX: 0.200, beretTilt: 0.15, beretX: 0.036, eyeX: 0.006 },
  home_grok:         { eyeY: 1.044, eyeSep: 0.089, faceZ: 0.175, headCenterZ: -0.032, crownY: 1.410, earX: 0.235, beretTilt: -0.13, beretX: -0.030 },
  home_grok_blonde:  { eyeY: 1.047, eyeSep: 0.096, faceZ: 0.141, headCenterZ: -0.034, crownY: 1.400, earX: 0.235, beretTilt: 0.15, beretX: 0.036, eyeX: 0.0175, yaw: 0.10 },
  home_deepseek:     { eyeY: 1.028, eyeSep: 0.089, faceZ: 0.187, headCenterZ: -0.027, crownY: 1.430, earX: 0.272, beretTilt: 0.15, beretX: 0.036 },
};

export const ACCESSORY_SLOTS = {
  glasses_round: "face",
  sunglasses_cool: "face",
  headphones_cat: "head",
  beret_warm: "head",
  crown_star: "head",
  halo_angel: "head",
  boba_tea: "hand",
  wand_star: "hand",
  umbrella_pastel: "hand",
  scarf_knit: "neck",
};

export function accessoryBaseId(rawId = "") {
  const s = String(rawId || "").trim();
  const idx = s.indexOf(":");
  return idx >= 0 ? s.slice(0, idx) : s;
}

export function resolveAccessoriesParam(raw = "") {
  const str = typeof raw === "string" && raw !== ""
    ? raw
    : (new URLSearchParams(window.location.search).get("acc") || "");
  if (!str) return [];
  return str.split(",").map((s) => s.trim()).filter((s) => Boolean(ACCESSORY_SLOTS[accessoryBaseId(s)]));
}

function makeMat(hex, opts = {}, style = "figurine") {
  const isHolo = style === "hologram";
  const isFelt = style === "felt" || style === "crayon" || style === "watercolor";
  const isPearl = style === "pearl";
  const color = isHolo ? new THREE.Color("#7df6ff").lerp(new THREE.Color(hex), 0.35) : new THREE.Color(hex);
  const baseRough = opts.roughness ?? 0.42;
  const baseMetal = opts.metalness ?? 0.08;
  return new THREE.MeshStandardMaterial({
    color,
    roughness: isFelt ? Math.min(0.95, baseRough + 0.35) : isPearl ? Math.max(0.12, baseRough - 0.18) : baseRough,
    metalness: isFelt ? Math.min(0.15, baseMetal) : baseMetal,
    emissive: opts.emissive ? new THREE.Color(opts.emissive) : (isHolo ? new THREE.Color("#29d4ff") : new THREE.Color(0x000000)),
    emissiveIntensity: opts.emissiveIntensity ?? (isHolo ? 0.45 : 0),
    transparent: Boolean(opts.transparent || isHolo),
    opacity: isHolo ? Math.min(opts.opacity ?? 1, 0.78) : (opts.opacity ?? 1),
    side: opts.doubleSide ? THREE.DoubleSide : THREE.FrontSide,
    depthWrite: opts.depthWrite ?? !(opts.transparent && (opts.opacity ?? 1) < 0.65),
  });
}

function roundedRectShape(w, h, r) {
  const s = new THREE.Shape();
  const x = -w / 2, y = -h / 2;
  s.moveTo(x + r, y);
  s.lineTo(x + w - r, y);
  s.quadraticCurveTo(x + w, y, x + w, y + r);
  s.lineTo(x + w, y + h - r);
  s.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  s.lineTo(x + r, y + h);
  s.quadraticCurveTo(x, y + h, x, y + h - r);
  s.lineTo(x, y + r);
  s.quadraticCurveTo(x, y, x + r, y);
  return s;
}

function starShape(outerR, innerR, points = 5) {
  const s = new THREE.Shape();
  for (let i = 0; i < points * 2; i++) {
    const rad = i % 2 === 0 ? outerR : innerR;
    const ang = (i * Math.PI) / points + Math.PI / 2;
    const px = Math.cos(ang) * rad;
    const py = Math.sin(ang) * rad;
    if (i === 0) s.moveTo(px, py);
    else s.lineTo(px, py);
  }
  s.closePath();
  return s;
}

// ---- Individual High-Craft 3D Accessory Builders ----

function buildRoundGlasses(fit, style) {
  const g = new THREE.Group();
  const frontZ = (fit.faceZ - fit.headCenterZ) + 0.042;
  const sep = fit.eyeSep;
  const rad = sep * 0.66;
  const gold = makeMat("#e8be6b", { metalness: 0.78, roughness: 0.22 }, style);
  const glass = makeMat("#e8f8ff", { transparent: true, opacity: 0.24, roughness: 0.08, metalness: 0.1 }, style);
  const shine = makeMat("#ffffff", { transparent: true, opacity: 0.55, roughness: 0.1 }, style);

  for (const s of [-1, 1]) {
    const rim = new THREE.Mesh(new THREE.TorusGeometry(rad, 0.0068, 12, 32), gold);
    rim.position.set(s * sep, 0, frontZ);
    g.add(rim);

    const lens = new THREE.Mesh(new THREE.CircleGeometry(rad * 0.96, 24), glass);
    lens.position.set(s * sep, 0, frontZ - 0.001);
    g.add(lens);

    const gleam = new THREE.Mesh(new THREE.BoxGeometry(rad * 0.55, 0.006, 0.002), shine);
    gleam.position.set(s * sep - rad * 0.24, rad * 0.28, frontZ + 0.003);
    gleam.rotation.z = 0.68;
    g.add(gleam);

    // Temple arms curving back softly along temples
    const armLen = frontZ + 0.05;
    const arm = new THREE.Mesh(new THREE.CylinderGeometry(0.0042, 0.0042, armLen, 8), gold);
    arm.rotation.x = Math.PI / 2;
    arm.position.set(s * (sep + rad + 0.003), 0.004, frontZ - armLen * 0.5);
    g.add(arm);
  }

  // Arched nose bridge
  const bridgeSpan = Math.max(0.014, (sep - rad) * 2.0 + 0.008);
  const bridge = new THREE.Mesh(new THREE.TorusGeometry(bridgeSpan * 0.52, 0.0052, 10, 18, Math.PI), gold);
  bridge.position.set(0, 0.005, frontZ);
  g.add(bridge);

  return g;
}

function buildSunglasses(fit, style) {
  const g = new THREE.Group();
  const frontZ = (fit.faceZ - fit.headCenterZ) + 0.038;
  const sep = fit.eyeSep;
  const lensW = sep * 1.34;
  const lensH = sep * 0.96;
  const frameMat = makeMat("#2a1e1a", { roughness: 0.24, metalness: 0.18 }, style);
  const gold = makeMat("#eab962", { metalness: 0.78, roughness: 0.22 }, style);
  const lensMat = makeMat("#231c26", { roughness: 0.10, metalness: 0.35, transparent: true, opacity: 0.88 }, style);
  const gleamMat = makeMat("#fff4dc", { transparent: true, opacity: 0.52, roughness: 0.1 }, style);

  const frameGeo = new THREE.ExtrudeGeometry(roundedRectShape(lensW + 0.018, lensH + 0.018, 0.024), {
    depth: 0.012, bevelEnabled: true, bevelThickness: 0.004, bevelSize: 0.004, bevelSegments: 2,
  });
  frameGeo.center();
  const lensGeo = new THREE.ShapeGeometry(roundedRectShape(lensW, lensH, 0.018));

  for (const s of [-1, 1]) {
    const f = new THREE.Mesh(frameGeo, frameMat);
    f.position.set(s * sep, 0, frontZ);
    g.add(f);

    const l = new THREE.Mesh(lensGeo, lensMat);
    l.position.set(s * sep, 0, frontZ + 0.009);
    g.add(l);

    // Stylish diagonal reflection streaks
    const st1 = new THREE.Mesh(new THREE.BoxGeometry(lensW * 0.42, 0.008, 0.002), gleamMat);
    st1.position.set(s * sep - lensW * 0.16, lensH * 0.14, frontZ + 0.011);
    st1.rotation.z = 0.72;
    g.add(st1);

    const stud = new THREE.Mesh(new THREE.SphereGeometry(0.006, 8, 8), gold);
    stud.position.set(s * (sep + lensW * 0.5 + 0.004), lensH * 0.28, frontZ + 0.007);
    g.add(stud);

    const armLen = frontZ + 0.05;
    const arm = new THREE.Mesh(new THREE.BoxGeometry(0.008, 0.016, armLen), frameMat);
    arm.position.set(s * (sep + lensW * 0.5 + 0.007), lensH * 0.16, frontZ - armLen * 0.5);
    g.add(arm);
  }

  // Sleek top brow bar + nose bridge
  const brow = new THREE.Mesh(new THREE.BoxGeometry(sep * 2.0 + lensW * 0.65, 0.013, 0.012), frameMat);
  brow.position.set(0, lensH * 0.44, frontZ + 0.002);
  g.add(brow);
  const bridge = new THREE.Mesh(new THREE.BoxGeometry(sep * 0.9, 0.008, 0.010), gold);
  bridge.position.set(0, 0.008, frontZ + 0.004);
  g.add(bridge);

  return g;
}

function buildCatHeadphones(fit, style) {
  const g = new THREE.Group();
  const topY = (fit.crownY - fit.eyeY) + 0.038;
  const earX = fit.earX;
  const bandZ = -0.018;

  const shell = makeMat("#fff6ee", { roughness: 0.26, metalness: 0.14 }, style);
  const trim = makeMat("#e89a6b", { roughness: 0.28, metalness: 0.35 }, style);
  const pad = makeMat("#4a3a35", { roughness: 0.78, metalness: 0.0 }, style);
  const glow = makeMat("#ff8fc4", { emissive: "#ff69b4", emissiveIntensity: 0.85, roughness: 0.2 }, style);

  // Smooth elliptical headband arch built from a CatmullRom tube!
  const pts = [];
  for (let i = 0; i <= 20; i++) {
    const a = (i / 20) * Math.PI; // 0 (right ear) .. PI (left ear)
    const x = Math.cos(a) * (earX + 0.012);
    const y = 0.015 + Math.sin(a) * (topY - 0.005);
    pts.push(new THREE.Vector3(x, y, bandZ));
  }
  const curve = new THREE.CatmullRomCurve3(pts);
  const band = new THREE.Mesh(new THREE.TubeGeometry(curve, 28, 0.020, 10, false), shell);
  band.scale.set(1, 1, 1.45);
  g.add(band);

  // Ear cups on both sides
  for (const s of [-1, 1]) {
    const cup = new THREE.Group();
    cup.position.set(s * (earX + 0.018), 0.005, bandZ);

    const cushion = new THREE.Mesh(new THREE.TorusGeometry(0.062, 0.022, 12, 24), pad);
    cushion.rotation.y = Math.PI / 2;
    cushion.position.x = -s * 0.014;
    cup.add(cushion);

    const cap = new THREE.Mesh(new THREE.CylinderGeometry(0.064, 0.052, 0.036, 20), shell);
    cap.rotation.z = Math.PI / 2;
    cap.position.x = s * 0.008;
    cup.add(cap);

    const ledRing = new THREE.Mesh(new THREE.TorusGeometry(0.042, 0.006, 10, 24), glow);
    ledRing.rotation.y = Math.PI / 2;
    ledRing.position.x = s * 0.026;
    cup.add(ledRing);

    const centerDot = new THREE.Mesh(new THREE.CylinderGeometry(0.022, 0.022, 0.008, 16), trim);
    centerDot.rotation.z = Math.PI / 2;
    centerDot.position.x = s * 0.026;
    cup.add(centerDot);

    g.add(cup);
  }

  // Adorable cat-ear speakers perched on the headband!
  const earTri = new THREE.Shape();
  earTri.moveTo(-0.044, 0);
  earTri.quadraticCurveTo(-0.018, 0.088, 0, 0.095);
  earTri.quadraticCurveTo(0.018, 0.088, 0.044, 0);
  earTri.closePath();
  const earGeo = new THREE.ExtrudeGeometry(earTri, {
    depth: 0.024, bevelEnabled: true, bevelThickness: 0.008, bevelSize: 0.007, bevelSegments: 3,
  });
  earGeo.center();

  const innerTri = new THREE.Shape();
  innerTri.moveTo(-0.022, -0.012);
  innerTri.lineTo(0, 0.032);
  innerTri.lineTo(0.022, -0.012);
  innerTri.closePath();
  const innerGeo = new THREE.ShapeGeometry(innerTri);

  for (const s of [-1, 1]) {
    const ce = new THREE.Group();
    const ang = s > 0 ? Math.PI * 0.30 : Math.PI * 0.70;
    ce.position.set(Math.cos(ang) * (earX + 0.012), 0.015 + Math.sin(ang) * (topY - 0.005) + 0.036, bandZ);
    ce.rotation.z = -s * 0.42;
    const outer = new THREE.Mesh(earGeo, shell);
    const inner = new THREE.Mesh(innerGeo, glow);
    inner.position.set(0, -0.004, 0.021);
    ce.add(outer, inner);
    g.add(ce);
  }

  g.userData.glowMat = glow;
  return g;
}

function buildBeret(fit, style) {
  const g = new THREE.Group();
  const topY = (fit.crownY - fit.eyeY) - 0.068;
  const wool = makeMat("#b96a3e", { roughness: 0.84, metalness: 0.02 }, style);
  const rimMat = makeMat("#6d3b22", { roughness: 0.76, metalness: 0.04 }, style);
  const gold = makeMat("#f2c66d", { metalness: 0.72, roughness: 0.24 }, style);

  const hat = new THREE.Group();
  hat.position.set(fit.beretX, topY, -0.022);
  hat.rotation.set(-0.10, 0, fit.beretTilt);

  const puff = new THREE.Mesh(new THREE.SphereGeometry(0.195, 24, 16), wool);
  puff.scale.set(1.12, 0.42, 1.08);
  puff.position.y = 0.035;
  hat.add(puff);

  const band = new THREE.Mesh(new THREE.TorusGeometry(0.155, 0.016, 10, 28), rimMat);
  band.rotation.x = Math.PI / 2;
  band.position.y = -0.008;
  hat.add(band);

  const stem = new THREE.Mesh(new THREE.CylinderGeometry(0.008, 0.012, 0.042, 8), rimMat);
  stem.position.set(0, 0.125, -0.01);
  stem.rotation.z = 0.28;
  hat.add(stem);

  // Cute golden star brooch pinned to the front brim
  const starGeo = new THREE.ExtrudeGeometry(starShape(0.028, 0.013, 5), { depth: 0.006, bevelEnabled: false });
  starGeo.center();
  const pin = new THREE.Mesh(starGeo, gold);
  pin.position.set(-0.085, 0.028, 0.178);
  pin.rotation.set(-0.12, -0.45, 0.15);
  hat.add(pin);

  g.add(hat);
  return g;
}

function buildCrown(fit, style) {
  const g = new THREE.Group();
  const topY = (fit.crownY - fit.eyeY) - 0.015;
  const gold = makeMat("#f5c758", { metalness: 0.82, roughness: 0.20, emissive: "#523700", emissiveIntensity: 0.16 }, style);
  const ruby = makeMat("#ef476f", { metalness: 0.2, roughness: 0.12, emissive: "#9b173c", emissiveIntensity: 0.45 }, style);
  const gem2 = makeMat("#8a6cf6", { metalness: 0.2, roughness: 0.12, emissive: "#4c2eb8", emissiveIntensity: 0.42 }, style);
  const pearl = makeMat("#fff9ee", { metalness: 0.1, roughness: 0.18 }, style);

  const cr = new THREE.Group();
  cr.position.set(fit.beretX * 0.6, topY, 0.005);
  cr.rotation.set(0.08, 0, fit.beretTilt * 0.7);

  const base = new THREE.Mesh(new THREE.CylinderGeometry(0.095, 0.082, 0.042, 20, 1, true), gold);
  base.material.side = THREE.DoubleSide;
  base.position.y = 0.02;
  cr.add(base);

  const rim = new THREE.Mesh(new THREE.TorusGeometry(0.084, 0.011, 10, 24), gold);
  rim.rotation.x = Math.PI / 2;
  rim.position.y = 0.004;
  cr.add(rim);

  const spires = 5;
  for (let i = 0; i < spires; i++) {
    const a = (i / spires) * Math.PI * 2 + Math.PI / 2;
    const isFront = i === 0;
    const h = isFront ? 0.086 : 0.064;
    const cone = new THREE.Mesh(new THREE.ConeGeometry(0.026, h, 4), gold);
    cone.position.set(Math.cos(a) * 0.090, 0.036 + h * 0.45, Math.sin(a) * 0.090);
    cone.rotation.y = -a;
    cr.add(cone);

    const orb = new THREE.Mesh(new THREE.SphereGeometry(isFront ? 0.015 : 0.011, 10, 10), isFront ? ruby : pearl);
    orb.position.set(Math.cos(a) * 0.090, 0.038 + h * 0.96, Math.sin(a) * 0.090);
    cr.add(orb);

    const gem = new THREE.Mesh(new THREE.OctahedronGeometry(isFront ? 0.016 : 0.012, 0), i % 2 === 0 ? ruby : gem2);
    gem.position.set(Math.cos(a) * 0.095, 0.024, Math.sin(a) * 0.095);
    cr.add(gem);
  }

  g.add(cr);
  return g;
}

function buildAngelHalo(fit, style) {
  const g = new THREE.Group();
  const baseY = (fit.crownY - fit.eyeY) + 0.115;
  const goldGlow = makeMat("#ffe27a", {
    emissive: "#ffbf3c", emissiveIntensity: 0.92, roughness: 0.16, metalness: 0.55,
  }, style);
  const auraMat = makeMat("#fff4b8", {
    emissive: "#ffd55e", emissiveIntensity: 0.75, transparent: true, opacity: 0.34, roughness: 0.2,
  }, style);

  const haloGrp = new THREE.Group();
  haloGrp.position.set(0, baseY, -0.015);
  haloGrp.rotation.x = 0.08;

  const ring = new THREE.Mesh(new THREE.TorusGeometry(0.145, 0.014, 12, 36), goldGlow);
  ring.rotation.x = Math.PI / 2;
  haloGrp.add(ring);

  const aura = new THREE.Mesh(new THREE.TorusGeometry(0.145, 0.026, 10, 32), auraMat);
  aura.rotation.x = Math.PI / 2;
  haloGrp.add(aura);

  const starGeo = new THREE.OctahedronGeometry(0.018, 0);
  const s1 = new THREE.Mesh(starGeo, goldGlow);
  const s2 = new THREE.Mesh(starGeo, goldGlow);
  s1.position.set(0.185, 0.018, 0);
  s2.position.set(-0.185, -0.012, 0);
  const orbit = new THREE.Group();
  orbit.add(s1, s2);
  haloGrp.add(orbit);

  g.add(haloGrp);
  g.userData.haloGrp = haloGrp;
  g.userData.haloBaseY = baseY;
  g.userData.orbit = orbit;
  return g;
}

function buildBobaTea(style) {
  const g = new THREE.Group();
  // Held cleanly in left palm, auto-leveled upright so the milk tea never spills sideways!
  g.position.set(0.028, 0.016, 0.038);

  const cupMat = makeMat("#fff5e6", { transparent: true, opacity: 0.42, roughness: 0.12, metalness: 0.05 }, style);
  const teaMat = makeMat("#d99c66", { roughness: 0.35, metalness: 0.02 }, style);
  const syrupMat = makeMat("#5c331c", { roughness: 0.32, metalness: 0.04 }, style);
  const pearlMat = makeMat("#1f120d", { roughness: 0.22, metalness: 0.08 }, style);
  const strawMat = makeMat("#f06c8e", { roughness: 0.35 }, style);
  const lidMat = makeMat("#ffffff", { transparent: true, opacity: 0.50, roughness: 0.1 }, style);

  const cup = new THREE.Mesh(new THREE.CylinderGeometry(0.052, 0.036, 0.138, 18), cupMat);
  cup.position.y = 0.015;
  g.add(cup);

  const tea = new THREE.Mesh(new THREE.CylinderGeometry(0.048, 0.033, 0.112, 16), teaMat);
  tea.position.y = 0.008;
  g.add(tea);

  const swirl = new THREE.Mesh(new THREE.CylinderGeometry(0.039, 0.034, 0.034, 16), syrupMat);
  swirl.position.y = -0.032;
  g.add(swirl);

  const pearlGeo = new THREE.SphereGeometry(0.0095, 8, 8);
  for (let i = 0; i < 8; i++) {
    const a = (i / 8) * Math.PI * 2;
    const p = new THREE.Mesh(pearlGeo, pearlMat);
    p.position.set(Math.cos(a) * 0.026, -0.040 + (i % 2) * 0.014, Math.sin(a) * 0.026);
    g.add(p);
  }

  const dome = new THREE.Mesh(new THREE.SphereGeometry(0.052, 16, 10, 0, Math.PI * 2, 0, Math.PI * 0.5), lidMat);
  dome.position.y = 0.084;
  g.add(dome);

  const straw = new THREE.Mesh(new THREE.CylinderGeometry(0.008, 0.008, 0.155, 10), strawMat);
  straw.position.set(0.010, 0.118, 0.006);
  straw.rotation.z = -0.16;
  g.add(straw);

  g.userData.keepUpright = true;
  g.userData.uprightEuler = new THREE.Euler(0.08, 0, -0.06);
  return g;
}

function buildMagicWand(style) {
  const g = new THREE.Group();
  g.position.set(0.030, 0.018, 0.042);

  const staffMat = makeMat("#fff1dc", { roughness: 0.28, metalness: 0.25 }, style);
  const goldMat = makeMat("#f5c656", { roughness: 0.20, metalness: 0.80, emissive: "#6b4700", emissiveIntensity: 0.22 }, style);
  const gemMat = makeMat("#ff7eb6", { emissive: "#ff4e9c", emissiveIntensity: 0.72, roughness: 0.16 }, style);

  const staff = new THREE.Mesh(new THREE.CylinderGeometry(0.009, 0.007, 0.30, 10), staffMat);
  staff.position.y = 0.095;
  g.add(staff);

  const collar = new THREE.Mesh(new THREE.TorusGeometry(0.020, 0.007, 8, 16), gemMat);
  collar.rotation.x = Math.PI / 2;
  collar.position.y = 0.228;
  g.add(collar);

  const sGeo = new THREE.ExtrudeGeometry(starShape(0.072, 0.032, 5), {
    depth: 0.018, bevelEnabled: true, bevelThickness: 0.006, bevelSize: 0.006, bevelSegments: 2,
  });
  sGeo.center();
  const star = new THREE.Mesh(sGeo, goldMat);
  star.position.y = 0.295;
  g.add(star);

  const core = new THREE.Mesh(new THREE.OctahedronGeometry(0.022, 0), gemMat);
  core.position.set(0, 0.295, 0.014);
  g.add(core);

  const orb = new THREE.Group();
  orb.position.y = 0.295;
  const mini = new THREE.Mesh(new THREE.OctahedronGeometry(0.014, 0), goldMat);
  mini.position.set(0.095, 0.025, 0);
  orb.add(mini);
  g.add(orb);

  g.userData.orbit = orb;
  g.userData.keepUpright = true;
  g.userData.uprightEuler = new THREE.Euler(0.16, 0, -0.34);
  return g;
}

function buildUmbrella(style) {
  const g = new THREE.Group();
  // Held cleanly overhead from left hand (auto-leveled upright & tilted gently over her crown!)
  g.position.set(0.018, 0.015, -0.025);

  const wood = makeMat("#9c6239", { roughness: 0.58, metalness: 0.05 }, style);
  const metal = makeMat("#e8c57c", { roughness: 0.25, metalness: 0.75 }, style);
  const canopyMat = makeMat("#ffe3b3", {
    transparent: true, opacity: 0.78, roughness: 0.24, metalness: 0.04, doubleSide: true,
  }, style);
  const trimMat = makeMat("#f4976c", { roughness: 0.35 }, style);

  const shaft = new THREE.Mesh(new THREE.CylinderGeometry(0.008, 0.008, 1.09, 10), wood);
  shaft.position.y = 0.525;
  g.add(shaft);

  // Cute J-hook handle at bottom
  const hook = new THREE.Mesh(new THREE.TorusGeometry(0.026, 0.009, 8, 16, Math.PI), wood);
  hook.rotation.z = Math.PI;
  hook.position.set(-0.026, -0.02, 0);
  g.add(hook);

  // Translucent dome canopy elevated cleanly above hair/crown (rim at y=0.882, apex at y=1.066)
  const canopyR = 0.35;
  const canopyTheta = Math.PI * 0.40;
  const canopyScaleY = 0.76;
  const canopyY = 0.80;
  const rimY = canopyY + canopyR * Math.cos(canopyTheta) * canopyScaleY;
  const rimR = canopyR * Math.sin(canopyTheta);

  const canopy = new THREE.Mesh(
    new THREE.SphereGeometry(canopyR, 20, 12, 0, Math.PI * 2, 0, canopyTheta),
    canopyMat,
  );
  canopy.position.y = canopyY;
  canopy.scale.set(1.0, canopyScaleY, 1.0);
  g.add(canopy);

  // Trim ring seated flush on dome bottom rim
  const edge = new THREE.Mesh(new THREE.TorusGeometry(rimR, 0.0085, 8, 28), trimMat);
  edge.rotation.x = Math.PI / 2;
  edge.position.y = rimY;
  g.add(edge);

  // 8 golden stretcher ribs routed strictly underneath the dome (runner hub -> inner rim)
  const upAxis = new THREE.Vector3(0, 1, 0);
  const hubPt = new THREE.Vector3(0, rimY + 0.085, 0);
  const runner = new THREE.Mesh(new THREE.CylinderGeometry(0.015, 0.015, 0.024, 10), metal);
  runner.position.copy(hubPt);
  g.add(runner);
  for (let i = 0; i < 8; i++) {
    const a = (i / 8) * Math.PI * 2;
    const endPt = new THREE.Vector3(Math.cos(a) * (rimR - 0.008), rimY + 0.002, Math.sin(a) * (rimR - 0.008));
    const diff = endPt.clone().sub(hubPt);
    const rib = new THREE.Mesh(new THREE.CylinderGeometry(0.0032, 0.0032, diff.length(), 6), metal);
    rib.position.copy(hubPt).addScaledVector(diff, 0.5);
    rib.quaternion.setFromUnitVectors(upAxis, diff.normalize());
    g.add(rib);
  }

  const tip = new THREE.Mesh(new THREE.ConeGeometry(0.013, 0.048, 8), metal);
  tip.position.y = canopyY + canopyR * canopyScaleY + 0.022;
  g.add(tip);

  g.userData.keepUpright = true;
  g.userData.uprightEuler = new THREE.Euler(-0.08, 0, 0.10);
  return g;
}

/** Temporary 3D Magic Sweeping Broom summoned during the 🧹 Background Clean animation! */
export function buildMagicBroom(style = "figurine") {
  const g = new THREE.Group();
  g.position.set(0.055, 0.03, 0.11);

  const wood = makeMat("#a96b3b", { roughness: 0.56, metalness: 0.05 }, style);
  const straw = makeMat("#f2c96b", { roughness: 0.78, metalness: 0.02 }, style);
  const strawTip = makeMat("#d99c38", { roughness: 0.82, metalness: 0.02 }, style);
  const ribbon = makeMat("#45cfa6", { roughness: 0.34, metalness: 0.10, emissive: "#1a8a68", emissiveIntensity: 0.25 }, style);
  const gold = makeMat("#ffe072", { roughness: 0.20, metalness: 0.78, emissive: "#b88212", emissiveIntensity: 0.42 }, style);

  // Wooden broomstick extending up above hand and down toward feet
  const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.013, 0.015, 0.88, 10), wood);
  pole.position.y = 0.02;
  g.add(pole);

  // Glowing little golden star cap on top of the handle
  const sGeo = new THREE.ExtrudeGeometry(starShape(0.044, 0.020, 5), {
    depth: 0.012, bevelEnabled: true, bevelThickness: 0.004, bevelSize: 0.004, bevelSegments: 2,
  });
  sGeo.center();
  const finial = new THREE.Mesh(sGeo, gold);
  finial.position.y = 0.475;
  g.add(finial);

  // Mint-teal ribbon band & cute bow binding the broom bristles
  const band = new THREE.Mesh(new THREE.CylinderGeometry(0.030, 0.036, 0.052, 14), ribbon);
  band.position.y = -0.35;
  g.add(band);

  for (const s of [-1, 1]) {
    const loop = new THREE.Mesh(new THREE.TorusGeometry(0.024, 0.0085, 8, 14), ribbon);
    loop.position.set(s * 0.030, -0.345, 0.028);
    loop.rotation.y = s * 0.4;
    g.add(loop);
  }

  // Fluffy golden wheat-straw broom head fanning out downward
  const brush = new THREE.Mesh(new THREE.ConeGeometry(0.118, 0.25, 16), straw);
  brush.position.y = -0.475;
  g.add(brush);

  const rim = new THREE.Mesh(new THREE.TorusGeometry(0.108, 0.018, 8, 18), strawTip);
  rim.rotation.x = Math.PI / 2;
  rim.position.y = -0.585;
  g.add(rim);

  // Orbiting stardust gems around the broom head!
  const orb = new THREE.Group();
  orb.position.y = -0.45;
  for (let i = 0; i < 3; i++) {
    const a = (i / 3) * Math.PI * 2;
    const sp = new THREE.Mesh(new THREE.OctahedronGeometry(0.019, 0), i % 2 === 0 ? gold : ribbon);
    sp.position.set(Math.cos(a) * 0.165, Math.sin(a * 2) * 0.04, Math.sin(a) * 0.165);
    orb.add(sp);
  }
  g.add(orb);

  g.userData.orbit = orb;
  g.userData.keepUpright = true;
  g.userData.uprightEuler = new THREE.Euler(-0.22, 0, -0.28);
  return g;
}

/**
 * Procedural 3D props for the 6 Quiet Companion scenes (mounted in character root space while seated!).
 * Compact footprint keeps every prop crisp & 100% unclipped inside the floating pet window across all characters.
 */
export function buildQuietSceneProp(sceneId, style = "figurine") {
  const g = new THREE.Group();
  g.name = `QuietProp_${sceneId}`;

  if (sceneId === "reading") {
    // Open terracotta hardcover storybook facing HER eyes (-Z) and tilted gently upward so she reads the pages
    // while the viewer sees the cozy embossed hardcover, gold spine trim, top open page edges & turning page!
    const book = new THREE.Group();
    book.position.set(0, 0.62, 0.28);
    book.rotation.order = "YXZ";
    book.rotation.set(-0.62, Math.PI, 0);

    const coverMat = makeMat("#c67d4b", { roughness: 0.45 }, style);
    const coverTrimMat = makeMat("#a86336", { roughness: 0.52 }, style);
    const goldMat = makeMat("#e8be62", { roughness: 0.25, metalness: 0.45 }, style);
    const pageMat = makeMat("#fff8eb", { roughness: 0.78 }, style);
    const inkMat = makeMat("#7a6250", { roughness: 0.85 }, style);
    const ribbonMat = makeMat("#d95b5b", { roughness: 0.5 }, style);

    // Spine facing outward with decorative gold bookbinding bands
    const spine = new THREE.Mesh(new THREE.BoxGeometry(0.036, 0.245, 0.022), coverTrimMat);
    book.add(spine);
    for (const sy of [-0.075, 0.075]) {
      const spineTrim = new THREE.Mesh(new THREE.BoxGeometry(0.039, 0.018, 0.025), goldMat);
      spineTrim.position.y = sy;
      book.add(spineTrim);
    }

    // Left & right open covers + thick cream page blocks (pages on +Z_local = facing HER!)
    for (const side of [-1, 1]) {
      const wing = new THREE.Group();
      wing.position.x = side * 0.014;
      wing.rotation.y = side * -0.36;

      const cover = new THREE.Mesh(new THREE.BoxGeometry(0.195, 0.248, 0.012), coverMat);
      cover.position.set(side * 0.097, 0, -0.008);
      wing.add(cover);

      // Subtle gold corner/border inlay on outer cover (visible from viewer side!)
      const frame = new THREE.Mesh(new THREE.BoxGeometry(0.145, 0.195, 0.003), goldMat);
      frame.position.set(side * 0.097, 0, -0.0145);
      wing.add(frame);
      const innerPanel = new THREE.Mesh(new THREE.BoxGeometry(0.128, 0.178, 0.004), coverMat);
      innerPanel.position.set(side * 0.097, 0, -0.015);
      wing.add(innerPanel);
      if (side === 1) {
        // Tiny golden star emblem on the front cover
        const emblem = new THREE.Mesh(new THREE.OctahedronGeometry(0.022, 0), goldMat);
        emblem.scale.set(1, 1, 0.35);
        emblem.position.set(side * 0.097, 0.015, -0.018);
        wing.add(emblem);
      }

      const pages = new THREE.Mesh(new THREE.BoxGeometry(0.180, 0.230, 0.022), pageMat);
      pages.position.set(side * 0.093, 0, 0.008);
      wing.add(pages);

      // Tiny printed text lines on the open spread facing her
      for (let r = 0; r < 4; r++) {
        const line = new THREE.Mesh(new THREE.BoxGeometry(0.125 - (r === 3 ? 0.04 : 0), 0.009, 0.002), inkMat);
        line.position.set(side * 0.093, 0.068 - r * 0.042, 0.020);
        wing.add(line);
      }
      book.add(wing);
    }

    // Animated page-turning leaf hinged at the spine, sweeping cleanly across her open spread!
    const turnPivot = new THREE.Group();
    turnPivot.position.set(0, 0, 0.019);
    const turnLeaf = new THREE.Mesh(new THREE.BoxGeometry(0.174, 0.224, 0.004), pageMat);
    turnLeaf.position.set(0.089, 0, 0);
    turnPivot.add(turnLeaf);
    book.add(turnPivot);

    // Hanging crimson bookmark ribbon peeking from the bottom spine
    const ribbon = new THREE.Mesh(new THREE.BoxGeometry(0.016, 0.095, 0.004), ribbonMat);
    ribbon.position.set(0.005, -0.145, -0.006);
    ribbon.rotation.z = 0.08;
    book.add(ribbon);

    g.add(book);
    g.userData.bookGrp = book;
    g.userData.bookBaseY = book.position.y;
    g.userData.turnPivot = turnPivot;
    return g;
  }

  if (sceneId === "work_desk") {
    // Cozy miniature warm-oak lap/study desk + open mini laptop + glowing brass lamp + tiny cocoa mug!
    const woodMat = makeMat("#c8935c", { roughness: 0.56 }, style);
    const woodDark = makeMat("#9c6b3f", { roughness: 0.62 }, style);
    const silverMat = makeMat("#e6e2dc", { roughness: 0.28, metalness: 0.42 }, style);
    const screenMat = makeMat("#d8f0ff", {
      roughness: 0.22,
      emissive: "#8ecaff",
      emissiveIntensity: 0.68,
    }, style);
    const brassMat = makeMat("#e0b865", { roughness: 0.28, metalness: 0.52 }, style);
    const shadeMat = makeMat("#fff0cf", {
      roughness: 0.45,
      emissive: "#ffc978",
      emissiveIntensity: 0.78,
    }, style);
    const mugMat = makeMat("#e88a78", { roughness: 0.36 }, style);
    const cocoaMat = makeMat("#613b27", { roughness: 0.4 }, style);

    const deskY = 0.52;
    const deskZ = 0.30;
    const top = new THREE.Mesh(new THREE.BoxGeometry(0.68, 0.032, 0.30), woodMat);
    top.position.set(0, deskY, deskZ);
    g.add(top);

    const apron = new THREE.Mesh(new THREE.BoxGeometry(0.60, 0.036, 0.24), woodDark);
    apron.position.set(0, deskY - 0.028, deskZ);
    g.add(apron);

    // 4 cute rounded wooden legs resting cleanly at y = 0.01
    for (const sx of [-0.28, 0.28]) {
      for (const sz of [-0.10, 0.10]) {
        const leg = new THREE.Mesh(new THREE.CylinderGeometry(0.017, 0.014, deskY - 0.02, 10), woodDark);
        leg.position.set(sx, (deskY - 0.02) * 0.5 + 0.01, deskZ + sz);
        g.add(leg);
      }
    }

    // Miniature open laptop centered at x = 0.00 to match quiet_work's exact parallel keybed contact!
    const lap = new THREE.Group();
    lap.position.set(0.0, deskY + 0.020, deskZ + 0.005);
    const lapBase = new THREE.Mesh(new THREE.BoxGeometry(0.245, 0.012, 0.16), silverMat);
    lap.add(lapBase);
    const keyPad = new THREE.Mesh(new THREE.BoxGeometry(0.21, 0.004, 0.095), makeMat("#b9b4ad", { roughness: 0.6 }, style));
    keyPad.position.set(0, 0.007, 0.012);
    lap.add(keyPad);
    // Open lid angled toward her
    const lid = new THREE.Group();
    lid.position.set(0, 0.006, 0.075);
    lid.rotation.x = 0.34; // leans slightly away so she faces the screen
    const lidShell = new THREE.Mesh(new THREE.BoxGeometry(0.245, 0.155, 0.010), silverMat);
    lidShell.position.set(0, 0.078, 0);
    lid.add(lidShell);
    const scr = new THREE.Mesh(new THREE.BoxGeometry(0.218, 0.130, 0.004), screenMat);
    scr.position.set(0, 0.078, -0.0055);
    lid.add(scr);
    lap.add(lid);
    g.add(lap);

    // Miniature warm glowing study desk lamp on right edge
    const lamp = new THREE.Group();
    lamp.position.set(0.255, deskY + 0.016, deskZ - 0.015);
    const lBase = new THREE.Mesh(new THREE.CylinderGeometry(0.046, 0.052, 0.016, 14), brassMat);
    lBase.position.y = 0.008;
    lamp.add(lBase);
    const lStem = new THREE.Mesh(new THREE.CylinderGeometry(0.009, 0.009, 0.165, 10), brassMat);
    lStem.position.set(0.012, 0.092, 0);
    lStem.rotation.z = 0.14;
    lamp.add(lStem);
    const lShade = new THREE.Mesh(new THREE.ConeGeometry(0.056, 0.072, 14), shadeMat);
    lShade.position.set(-0.012, 0.172, 0);
    lShade.rotation.z = 0.36;
    lamp.add(lShade);
    g.add(lamp);

    // Cute tiny cocoa mug on left edge
    const mug = new THREE.Group();
    mug.position.set(-0.255, deskY + 0.016, deskZ - 0.01);
    const mugBody = new THREE.Mesh(new THREE.CylinderGeometry(0.030, 0.026, 0.058, 12), mugMat);
    mugBody.position.y = 0.029;
    mug.add(mugBody);
    const mugTop = new THREE.Mesh(new THREE.CylinderGeometry(0.025, 0.025, 0.006, 12), cocoaMat);
    mugTop.position.y = 0.056;
    mug.add(mugTop);
    const handle = new THREE.Mesh(new THREE.TorusGeometry(0.016, 0.005, 8, 12), mugMat);
    handle.position.set(-0.030, 0.030, 0);
    mug.add(handle);
    g.add(mug);

    g.userData.glowMat = shadeMat;
    g.userData.screenMat = screenMat;
    return g;
  }

  if (sceneId === "night_nap") {
    // Plump soft pastel peach-cream抱枕 plush pillow hugged warmly in front of her!
    const pillow = new THREE.Group();
    pillow.position.set(0, 0.58, 0.22);

    const bodyMat = makeMat("#ffe7d9", { roughness: 0.84 }, style);
    const trimMat = makeMat("#f5b7a5", { roughness: 0.72 }, style);
    const starMat = makeMat("#ffe27a", { roughness: 0.35, emissive: "#ffd25a", emissiveIntensity: 0.45 }, style);

    const cushion = new THREE.Mesh(new THREE.SphereGeometry(0.21, 18, 14), bodyMat);
    cushion.scale.set(1.10, 0.90, 0.58);
    pillow.add(cushion);

    // 4 cute rounded plush corner ears/tassels on the pillow
    for (const sx of [-1, 1]) {
      for (const sy of [-1, 1]) {
        const ear = new THREE.Mesh(new THREE.SphereGeometry(0.042, 10, 8), trimMat);
        ear.position.set(sx * 0.195, sy * 0.142, 0.01);
        pillow.add(ear);
      }
    }

    // Little golden crescent/star badge stitched on the front of the pillow
    const badge = new THREE.Mesh(new THREE.OctahedronGeometry(0.034, 0), starMat);
    badge.scale.set(1.0, 1.0, 0.42);
    badge.position.set(0, 0.01, 0.124);
    pillow.add(badge);

    g.add(pillow);
    g.userData.breathGrp = pillow;
    g.userData.breathBaseY = pillow.position.y;
    g.userData.glowMat = starMat;
    return g;
  }

  if (sceneId === "music_swing") {
    // Cozy pastel retro mini speaker beside her seated knee with pulsing pastel woofer + glowing LED!
    const spk = new THREE.Group();
    spk.position.set(-0.34, 0.13, 0.16);
    spk.rotation.y = 0.28;

    const shellMat = makeMat("#ffcdb8", { roughness: 0.44 }, style);
    const faceMat = makeMat("#fff6ec", { roughness: 0.55 }, style);
    const ringMat = makeMat("#e07c58", { roughness: 0.36 }, style);
    const ledMat = makeMat("#7ee6c4", { roughness: 0.2, emissive: "#55dba8", emissiveIntensity: 0.85 }, style);

    const box = new THREE.Mesh(new THREE.BoxGeometry(0.18, 0.16, 0.12), shellMat);
    spk.add(box);
    const face = new THREE.Mesh(new THREE.BoxGeometry(0.155, 0.135, 0.01), faceMat);
    face.position.z = 0.058;
    spk.add(face);
    const woofer = new THREE.Mesh(new THREE.TorusGeometry(0.042, 0.011, 10, 18), ringMat);
    woofer.position.set(-0.018, -0.008, 0.066);
    spk.add(woofer);
    const led = new THREE.Mesh(new THREE.SphereGeometry(0.012, 8, 8), ledMat);
    led.position.set(0.052, 0.044, 0.066);
    spk.add(led);

    g.add(spk);
    g.userData.pulseMesh = woofer;
    g.userData.glowMat = ledMat;
    return g;
  }

  if (sceneId === "watch_video") {
    // Cozy pastel floor cushion + adorable red-and-cream striped miniature popcorn tub beside her!
    const matMat = makeMat("#f3e4d0", { roughness: 0.85 }, style);
    const matTrim = makeMat("#e4b38b", { roughness: 0.78 }, style);
    const tubMat = makeMat("#e4695a", { roughness: 0.46 }, style);
    const stripeMat = makeMat("#fff7ea", { roughness: 0.52 }, style);
    const cornMat = makeMat("#ffe38f", { roughness: 0.65 }, style);

    const cushion = new THREE.Mesh(new THREE.CylinderGeometry(0.30, 0.32, 0.055, 18), matMat);
    cushion.position.set(0, 0.032, 0.02);
    g.add(cushion);
    const rim = new THREE.Mesh(new THREE.TorusGeometry(0.305, 0.014, 8, 22), matTrim);
    rim.rotation.x = Math.PI / 2;
    rim.position.set(0, 0.056, 0.02);
    g.add(rim);

    // Miniature popcorn bucket beside her right knee
    const bucket = new THREE.Group();
    bucket.position.set(0.32, 0.145, 0.24);
    bucket.rotation.y = -0.22;
    const cup = new THREE.Mesh(new THREE.CylinderGeometry(0.072, 0.054, 0.155, 12), tubMat);
    bucket.add(cup);
    for (let i = 0; i < 4; i++) {
      const a = (i / 4) * Math.PI * 2;
      const st = new THREE.Mesh(new THREE.BoxGeometry(0.024, 0.152, 0.012), stripeMat);
      st.position.set(Math.sin(a) * 0.061, 0, Math.cos(a) * 0.061);
      st.rotation.y = a;
      bucket.add(st);
    }
    // Fluffy golden popcorn heap on top
    const offs = [[0, 0.095, 0], [0.035, 0.084, 0.025], [-0.035, 0.086, 0.02], [0.02, 0.085, -0.032], [-0.025, 0.082, -0.028]];
    for (const [px, py, pz] of offs) {
      const puff = new THREE.Mesh(new THREE.SphereGeometry(0.031, 8, 8), cornMat);
      puff.position.set(px, py, pz);
      bucket.add(puff);
    }
    g.add(bucket);
    return g;
  }

  if (sceneId === "daydream") {
    // Soft serene daydream cloud-puffs & tiny warm star floating quietly beside her!
    const cloudMat = makeMat("#fffaf2", { roughness: 0.72, transparent: true, opacity: 0.90 }, style);
    const starMat = makeMat("#ffd970", { roughness: 0.25, emissive: "#ffcb4c", emissiveIntensity: 0.55 }, style);
    const matMat = makeMat("#e9f2ea", { roughness: 0.85 }, style);

    const seatPad = new THREE.Mesh(new THREE.CylinderGeometry(0.28, 0.30, 0.048, 18), matMat);
    seatPad.position.set(0, 0.028, 0.01);
    g.add(seatPad);

    const cloud = new THREE.Group();
    cloud.position.set(0.32, 0.94, 0.06);
    const puffs = [[0, 0, 0, 0.072], [-0.062, -0.014, 0.008, 0.054], [0.064, -0.012, 0.006, 0.056], [0.016, 0.034, -0.004, 0.050]];
    for (const [x, y, z, r] of puffs) {
      const p = new THREE.Mesh(new THREE.SphereGeometry(r, 12, 10), cloudMat);
      p.position.set(x, y, z);
      cloud.add(p);
    }
    const dot = new THREE.Mesh(new THREE.SphereGeometry(0.024, 10, 8), cloudMat);
    dot.position.set(-0.085, -0.095, 0.02);
    cloud.add(dot);
    const star = new THREE.Mesh(new THREE.OctahedronGeometry(0.024, 0), starMat);
    star.position.set(0.095, 0.058, 0.03);
    cloud.add(star);
    g.add(cloud);

    g.userData.cloudGrp = cloud;
    g.userData.cloudBaseY = cloud.position.y;
    g.userData.glowMat = starMat;
    return g;
  }

  return null;
}

/** Module 06 · Wearable 3D hand-knitted scarf around her neck (unlocked when her knit_scarf plan finishes!). */
function buildKnittedScarf(colorHex = "#f4e7d2", style = "figurine") {
  const g = new THREE.Group();
  const baseCol = new THREE.Color(colorHex || "#f4e7d2");
  const stripeCol = baseCol.clone().lerp(new THREE.Color("#ffffff"), 0.48);
  const fringeCol = baseCol.clone().lerp(new THREE.Color("#5a3b20"), 0.28);

  const yarnMat = makeMat(baseCol.getStyle(), { roughness: 0.88, metalness: 0.02 }, style);
  const stripeMat = makeMat(stripeCol.getStyle(), { roughness: 0.85, metalness: 0.02 }, style);
  const fringeMat = makeMat(fringeCol.getStyle(), { roughness: 0.90, metalness: 0.02 }, style);

  // Cozy chunky knit ring wrapping visibly outside cardigan collar/hairline
  const collar = new THREE.Mesh(new THREE.TorusGeometry(0.155, 0.044, 14, 28), yarnMat);
  collar.rotation.x = Math.PI / 2;
  collar.position.set(0, -0.015, 0.025);
  collar.scale.set(1.08, 1.04, 0.88);
  g.add(collar);

  // Ribbed knit stripe accents around front collar
  for (let i = 0; i < 7; i++) {
    const a = -0.35 + (i / 6) * (Math.PI + 0.7);
    const rib = new THREE.Mesh(new THREE.TorusGeometry(0.046, 0.008, 8, 14), stripeMat);
    rib.position.set(Math.cos(a) * 0.165, -0.015, 0.025 + Math.sin(a) * 0.155);
    rib.rotation.y = -a;
    g.add(rib);
  }

  // Soft knot resting at front-left collar
  const knot = new THREE.Mesh(new THREE.SphereGeometry(0.050, 12, 10), yarnMat);
  knot.scale.set(1.15, 0.85, 0.90);
  knot.position.set(0.072, -0.042, 0.172);
  g.add(knot);

  // Front draped tail hanging warmly over her left chest, well clear of outfit meshes
  const tail = new THREE.Mesh(new THREE.BoxGeometry(0.088, 0.23, 0.030), yarnMat);
  tail.position.set(0.082, -0.165, 0.185);
  tail.rotation.set(-0.22, 0.18, 0.10);
  g.add(tail);

  const tailStripe1 = new THREE.Mesh(new THREE.BoxGeometry(0.091, 0.026, 0.033), stripeMat);
  tailStripe1.position.set(0.087, -0.215, 0.197);
  tailStripe1.rotation.set(-0.22, 0.18, 0.10);
  g.add(tailStripe1);

  const tailStripe2 = new THREE.Mesh(new THREE.BoxGeometry(0.091, 0.020, 0.033), stripeMat);
  tailStripe2.position.set(0.091, -0.255, 0.206);
  tailStripe2.rotation.set(-0.22, 0.18, 0.10);
  g.add(tailStripe2);

  // Cute tiny tassels at bottom of scarf tail
  for (let i = -1; i <= 1; i++) {
    const tas = new THREE.Mesh(new THREE.CylinderGeometry(0.0065, 0.0045, 0.048, 6), fringeMat);
    tas.position.set(0.092 + i * 0.026, -0.295, 0.215);
    tas.rotation.z = 0.10;
    g.add(tas);
  }
  return g;
}

/** Module 09 · Soft quilted pastel lap blanket tucked gently over her knees while napping! */
export function buildNapBlanket(style = "figurine") {
  const g = new THREE.Group();
  const fabricMat = makeMat("#f7c8b8", { roughness: 0.90, metalness: 0.01, doubleSide: true }, style);
  const stripeMat = makeMat("#fff3e6", { roughness: 0.88, metalness: 0.01 }, style);
  const starMat = makeMat("#ffd86e", { roughness: 0.45, emissive: "#e8a432", emissiveIntensity: 0.24 }, style);

  // Cozy softly-curved lap drape hugging seated thighs/knees (tucked cleanly underneath her hug pillow!)
  const drape = new THREE.Mesh(
    new THREE.SphereGeometry(0.27, 20, 14, 0, Math.PI * 2, 0, Math.PI * 0.54),
    fabricMat,
  );
  drape.scale.set(1.04, 0.72, 1.12);
  drape.position.set(0, 0.08, 0.13);
  g.add(drape);

  // Soft folded cream quilt rim lying flat horizontally around the top blanket tuck
  const fold = new THREE.Mesh(new THREE.TorusGeometry(0.22, 0.022, 10, 24, Math.PI * 1.15), stripeMat);
  fold.rotation.set(Math.PI / 2 + 0.16, 0, -0.08);
  fold.position.set(0, 0.225, 0.13);
  g.add(fold);

  // Decorative quilted cream band across blanket middle
  const band = new THREE.Mesh(new THREE.TorusGeometry(0.268, 0.014, 8, 24, Math.PI * 0.96), stripeMat);
  band.rotation.set(Math.PI / 2 - 0.10, 0, 0.02);
  band.position.set(0, 0.15, 0.13);
  g.add(band);

  // Cute embroidered stars on the pastel blanket
  for (const [x, y, z] of [[-0.12, 0.20, 0.36], [0.11, 0.19, 0.37], [0.0, 0.13, 0.42]]) {
    const sp = new THREE.Mesh(new THREE.OctahedronGeometry(0.019, 0), starMat);
    sp.position.set(x, y, z);
    g.add(sp);
  }
  return g;
}

/**
 * Cozy bamboo-wood chibi 3D fishing rod calibrated to Codex's exact RightHand grip metrics:
 *  - Origin = grip point in hand
 *  - Extends along local +Y: butt at -0.114 m, tip at +0.736 m (total 0.850 m!)
 *  - Oriented per frame in character-root space from Codex's exact (pitch, lean) curves!
 */
export function buildFishingRod(style = "figurine") {
  const g = new THREE.Group();
  const corkMat = makeMat("#d8a46c", { roughness: 0.82, metalness: 0.02 }, style);
  const woodMat = makeMat("#b5733b", { roughness: 0.56, metalness: 0.05 }, style);
  const tipMat = makeMat("#e8bf7c", { roughness: 0.46, metalness: 0.08 }, style);
  const brassMat = makeMat("#f0c96e", { roughness: 0.24, metalness: 0.78 }, style);
  const tealMat = makeMat("#3eb89a", { roughness: 0.34, metalness: 0.25 }, style);
  const wrapMat = makeMat("#e56d54", { roughness: 0.48 }, style);

  const rod = new THREE.Group();

  // Cork grip: -0.114 m .. +0.06 m around grip origin (0)
  const grip = new THREE.Mesh(new THREE.CylinderGeometry(0.015, 0.017, 0.174, 10), corkMat);
  grip.position.y = -0.027;
  rod.add(grip);

  const buttCap = new THREE.Mesh(new THREE.SphereGeometry(0.018, 10, 8), brassMat);
  buttCap.position.y = -0.114;
  rod.add(buttCap);

  // Reel seat & cute mint-gold spinning reel at +0.085 m (where LeftHand rests during fish_reel!)
  const reelSeat = new THREE.Mesh(new THREE.CylinderGeometry(0.019, 0.019, 0.038, 10), brassMat);
  reelSeat.position.y = 0.085;
  rod.add(reelSeat);

  const reelDrum = new THREE.Mesh(new THREE.CylinderGeometry(0.032, 0.032, 0.028, 14), tealMat);
  reelDrum.rotation.z = Math.PI / 2;
  reelDrum.position.set(0, 0.095, -0.042);
  rod.add(reelDrum);

  const reelCore = new THREE.Mesh(new THREE.CylinderGeometry(0.016, 0.016, 0.034, 12), brassMat);
  reelCore.rotation.z = Math.PI / 2;
  reelCore.position.set(0, 0.095, -0.042);
  rod.add(reelCore);

  // Slender tapered fishing shaft from +0.06 m to +0.736 m (+0.850 m total length!)
  const shaftLower = new THREE.Mesh(new THREE.CylinderGeometry(0.0085, 0.013, 0.38, 8), woodMat);
  shaftLower.position.y = 0.25;
  rod.add(shaftLower);

  const shaftUpper = new THREE.Mesh(new THREE.CylinderGeometry(0.0045, 0.0085, 0.30, 8), tipMat);
  shaftUpper.position.y = 0.586;
  rod.add(shaftUpper);

  // Decorative coral wrap accents + miniature line guides
  for (const gy of [0.24, 0.44, 0.62]) {
    const wrap = new THREE.Mesh(new THREE.TorusGeometry(0.010, 0.003, 6, 12), wrapMat);
    wrap.position.y = gy;
    wrap.rotation.x = Math.PI / 2;
    rod.add(wrap);
    const guide = new THREE.Mesh(new THREE.TorusGeometry(0.009, 0.0024, 6, 12), brassMat);
    guide.position.set(0, gy, -0.012);
    rod.add(guide);
  }

  // Tiny coral tip bead + live world-space tipMarker at exact +0.736 m!
  const tipCap = new THREE.Mesh(new THREE.SphereGeometry(0.012, 10, 8), wrapMat);
  tipCap.position.y = 0.736;
  rod.add(tipCap);

  const tipMarker = new THREE.Object3D();
  tipMarker.position.set(0, 0.742, 0);
  rod.add(tipMarker);

  g.add(rod);
  g.userData.rodPivot = rod;
  g.userData.tipMarker = tipMarker;
  return g;
}

/**
 * High-craft procedural 3D Fish builder supporting all 8 charming silhouettes:
 *  "goldfish" | "tropical" | "koi" | "jellyfish" | "whale_calf" | "puffer" | "eel" | "dragon"
 * Faces +Z (nose at +Z, tail at -Z) so orbiters & aquarium swimmers steer cleanly with lookAt!
 */
export function build3DFishMesh(spec = {}, style = "figurine", scale = 1.0) {
  const g = new THREE.Group();
  const shape = spec.bodyShape || "goldfish";
  const c1 = spec.colorPrimary || "#ff8c42";
  const c2 = spec.colorSecondary || "#ffe0b2";
  const glow = spec.glowColor || "";

  const bodyMat = makeMat(c1, {
    roughness: 0.34,
    metalness: 0.06,
    emissive: glow || undefined,
    emissiveIntensity: glow ? 0.38 : 0,
  }, style);
  const finMat = makeMat(c2, {
    roughness: 0.30,
    transparent: true,
    opacity: 0.86,
    doubleSide: true,
    emissive: glow || undefined,
    emissiveIntensity: glow ? 0.28 : 0,
  }, style);
  const eyeWhite = makeMat("#ffffff", { roughness: 0.2 }, style);
  const eyePupil = makeMat("#1d1a26", { roughness: 0.15 }, style);

  const addEyes = (ex, ey, ez, r = 0.016) => {
    for (const s of [-1, 1]) {
      const ew = new THREE.Mesh(new THREE.SphereGeometry(r, 10, 8), eyeWhite);
      ew.position.set(s * ex, ey, ez);
      const ep = new THREE.Mesh(new THREE.SphereGeometry(r * 0.65, 8, 8), eyePupil);
      ep.position.set(s * (ex + r * 0.38), ey + r * 0.08, ez + r * 0.42);
      g.add(ew, ep);
    }
  };

  if (shape === "jellyfish") {
    const bellMat = makeMat(c1, {
      roughness: 0.22, transparent: true, opacity: 0.78, doubleSide: true,
      emissive: glow || c1, emissiveIntensity: 0.45,
    }, style);
    const bell = new THREE.Mesh(new THREE.SphereGeometry(0.085, 16, 12, 0, Math.PI * 2, 0, Math.PI * 0.62), bellMat);
    bell.scale.set(1.0, 0.86, 1.0);
    bell.position.y = 0.025;
    g.add(bell);
    const frill = new THREE.Mesh(new THREE.TorusGeometry(0.074, 0.012, 8, 20), finMat);
    frill.rotation.x = Math.PI / 2;
    frill.position.y = 0.005;
    g.add(frill);
    const tentPivot = new THREE.Group();
    for (let i = 0; i < 6; i++) {
      const a = (i / 6) * Math.PI * 2;
      const t = new THREE.Mesh(new THREE.CylinderGeometry(0.006, 0.0025, 0.12, 6), finMat);
      t.position.set(Math.cos(a) * 0.042, -0.055, Math.sin(a) * 0.042);
      tentPivot.add(t);
    }
    g.add(tentPivot);
    addEyes(0.032, 0.036, 0.064, 0.012);
    g.userData.jellyBell = bell;
    g.userData.tailPivot = tentPivot;
    g.userData.isJelly = true;
    g.scale.setScalar(scale);
    return g;
  }

  // Body + Side Fins + Wagging Tail Pivot for swimming fish
  let sx = 0.056, sy = 0.070, sz = 0.105;
  if (shape === "puffer") { sx = 0.082; sy = 0.082; sz = 0.088; }
  else if (shape === "tropical") { sx = 0.038; sy = 0.084; sz = 0.095; }
  else if (shape === "koi" || shape === "dragon") { sx = 0.046; sy = 0.054; sz = 0.145; }
  else if (shape === "eel") { sx = 0.036; sy = 0.040; sz = 0.165; }
  else if (shape === "whale_calf") { sx = 0.074; sy = 0.068; sz = 0.125; }

  const body = new THREE.Mesh(new THREE.SphereGeometry(1, 16, 12), bodyMat);
  body.scale.set(sx, sy, sz);
  g.add(body);

  // Cute accent stripe / belly patch
  if (shape === "whale_calf" || shape === "puffer") {
    const belly = new THREE.Mesh(new THREE.SphereGeometry(1, 14, 10), finMat);
    belly.scale.set(sx * 0.88, sy * 0.62, sz * 0.86);
    belly.position.set(0, -sy * 0.34, sz * 0.05);
    g.add(belly);
  } else if (shape === "koi" || shape === "tropical" || shape === "dragon") {
    const band = new THREE.Mesh(new THREE.SphereGeometry(1, 14, 10), finMat);
    band.scale.set(sx * 1.04, sy * 0.94, sz * 0.34);
    band.position.set(0, 0.004, sz * 0.16);
    g.add(band);
  }

  // Dorsal fin
  if (shape !== "whale_calf" && shape !== "puffer") {
    const dorsal = new THREE.Mesh(new THREE.ConeGeometry(sy * 0.42, sz * 0.72, 4), finMat);
    dorsal.rotation.x = -Math.PI * 0.32;
    dorsal.scale.set(0.28, 1, 1);
    dorsal.position.set(0, sy * 0.92, -sz * 0.06);
    g.add(dorsal);
  }

  // Side pectoral fins (flutter while swimming)
  const finL = new THREE.Mesh(new THREE.ConeGeometry(sy * 0.34, sx * 1.25, 4), finMat);
  finL.rotation.set(0.2, 0.3, -Math.PI * 0.44);
  finL.scale.set(0.32, 1, 1);
  finL.position.set(sx * 0.92, -sy * 0.12, sz * 0.15);
  const finR = finL.clone();
  finR.rotation.set(0.2, -0.3, Math.PI * 0.44);
  finR.position.x = -sx * 0.92;
  g.add(finL, finR);

  // Wagging tail group (whale_calf wags horizontally with flukes up/down; fish wag side-to-side!)
  const tailPivot = new THREE.Group();
  tailPivot.position.set(0, 0, -sz * 0.88);
  if (shape === "whale_calf") {
    const fluke = new THREE.Mesh(new THREE.BoxGeometry(sx * 1.55, 0.014, sz * 0.56), finMat);
    fluke.position.set(0, 0.012, -sz * 0.24);
    fluke.rotation.x = 0.28; // cute upturned whale tail!
    tailPivot.add(fluke);
  } else {
    const tailH = shape === "goldfish" ? sy * 1.65 : sy * 1.28;
    const tailLen = shape === "goldfish" || shape === "dragon" ? sz * 0.92 : sz * 0.62;
    const tTop = new THREE.Mesh(new THREE.ConeGeometry(tailH * 0.38, tailLen, 4), finMat);
    tTop.rotation.x = Math.PI * 0.44;
    tTop.scale.set(0.26, 1, 1);
    tTop.position.set(0, tailH * 0.14, -tailLen * 0.42);
    const tBot = new THREE.Mesh(new THREE.ConeGeometry(tailH * 0.34, tailLen * 0.9, 4), finMat);
    tBot.rotation.x = Math.PI * 0.58;
    tBot.scale.set(0.26, 1, 1);
    tBot.position.set(0, -tailH * 0.14, -tailLen * 0.40);
    tailPivot.add(tTop, tBot);
  }
  g.add(tailPivot);

  addEyes(sx * 0.72, sy * 0.22, sz * 0.52, Math.max(0.011, sy * 0.22));
  g.userData.tailPivot = tailPivot;
  g.userData.finL = finL;
  g.userData.finR = finR;
  g.userData.isWhale = shape === "whale_calf";
  g.scale.setScalar(scale);
  return g;
}

/** Smooth continuous swimming animation for 3D fish (tail wag, fin flutter, jellyfish pulse). */
export function animate3DFish(fishNode, elapsed, phase = 0) {
  if (!fishNode || !fishNode.visible) return;
  const ud = fishNode.userData;
  const t = elapsed * 6.2 + phase;
  if (ud.isJelly && ud.jellyBell) {
    const p = Math.sin(elapsed * 2.8 + phase);
    ud.jellyBell.scale.set(1 + p * 0.10, 0.86 - p * 0.10, 1 + p * 0.10);
    if (ud.tailPivot) ud.tailPivot.rotation.z = Math.sin(elapsed * 2.2 + phase) * 0.16;
    return;
  }
  if (ud.tailPivot) {
    if (ud.isWhale) ud.tailPivot.rotation.x = Math.sin(t * 0.75) * 0.34;
    else ud.tailPivot.rotation.y = Math.sin(t) * 0.42;
  }
  if (ud.finL && ud.finR) {
    const fl = Math.sin(t * 1.15) * 0.22;
    ud.finL.rotation.z = -Math.PI * 0.44 + fl;
    ud.finR.rotation.z = Math.PI * 0.44 - fl;
  }
}

/** Module Fishing · Crystal-clear 1F 3D Glass Aquarium for the Two-Story Room! */
export function buildRoomAquarium() {
  const g = new THREE.Group();
  const W = 0.86, H = 0.52, D = 0.46;

  const woodMat = new THREE.MeshStandardMaterial({ color: "#b67c4e", roughness: 0.62 });
  const sandMat = new THREE.MeshStandardMaterial({ color: "#f1dfc0", roughness: 0.92 });
  const glassMat = new THREE.MeshStandardMaterial({
    color: "#bceeff",
    transparent: true,
    opacity: 0.24,
    roughness: 0.08,
    metalness: 0.08,
    depthWrite: false,
    side: THREE.DoubleSide,
  });
  const waterMat = new THREE.MeshStandardMaterial({
    color: "#6ad3f5",
    transparent: true,
    opacity: 0.18,
    roughness: 0.14,
    emissive: "#2f9fd6",
    emissiveIntensity: 0.16,
    depthWrite: false,
  });
  const kelpMat = new THREE.MeshStandardMaterial({ color: "#4da86b", roughness: 0.68 });
  const rockMat = new THREE.MeshStandardMaterial({ color: "#a59b8e", roughness: 0.85 });
  const coralMat = new THREE.MeshStandardMaterial({ color: "#f28e7b", roughness: 0.58 });
  const bubbleMat = new THREE.MeshStandardMaterial({
    color: "#ffffff", transparent: true, opacity: 0.58, roughness: 0.08,
  });

  // Sturdy wooden stand & cabinet base
  const stand = new THREE.Mesh(new THREE.BoxGeometry(W + 0.06, 0.38, D + 0.06), woodMat);
  stand.position.y = 0.19;
  stand.castShadow = true;
  stand.receiveShadow = true;
  g.add(stand);

  // Soft sand bed inside tank bottom
  const sand = new THREE.Mesh(new THREE.BoxGeometry(W - 0.04, 0.045, D - 0.04), sandMat);
  sand.position.y = 0.405;
  g.add(sand);

  // Warm pebbles + swaying green kelp + mini coral
  const rock1 = new THREE.Mesh(new THREE.DodecahedronGeometry(0.065, 0), rockMat);
  rock1.scale.set(1.2, 0.65, 0.9);
  rock1.position.set(-0.22, 0.44, -0.08);
  const coral = new THREE.Mesh(new THREE.ConeGeometry(0.045, 0.11, 6), coralMat);
  coral.position.set(0.24, 0.47, -0.07);
  g.add(rock1, coral);

  const kelpBlades = [];
  for (const [kx, kz, kh] of [[-0.29, 0.06, 0.24], [-0.24, 0.09, 0.19], [0.27, 0.08, 0.22]]) {
    const kb = new THREE.Mesh(new THREE.CylinderGeometry(0.008, 0.014, kh, 6), kelpMat);
    kb.position.set(kx, 0.42 + kh * 0.5, kz);
    g.add(kb);
    kelpBlades.push({ mesh: kb, baseX: kx, phase: kx * 11 });
  }

  // Translucent water volume + outer glass enclosure + trim frame
  const water = new THREE.Mesh(new THREE.BoxGeometry(W - 0.03, H - 0.07, D - 0.03), waterMat);
  water.position.y = 0.38 + (H - 0.05) * 0.5;
  g.add(water);

  const glass = new THREE.Mesh(new THREE.BoxGeometry(W, H, D), glassMat);
  glass.position.y = 0.38 + H * 0.5;
  g.add(glass);

  const topRim = new THREE.Mesh(new THREE.BoxGeometry(W + 0.03, 0.024, D + 0.03), woodMat);
  topRim.position.y = 0.38 + H + 0.012;
  g.add(topRim);

  // Rising micro air-bubbles inside aquarium
  const bubbles = [];
  for (let i = 0; i < 6; i++) {
    const b = new THREE.Mesh(new THREE.SphereGeometry(0.012 + (i % 2) * 0.005, 8, 8), bubbleMat);
    const bx = -0.26 + (i / 5) * 0.52;
    const bz = (i % 2 === 0 ? -0.08 : 0.06);
    b.position.set(bx, 0.44 + (i * 0.07), bz);
    g.add(b);
    bubbles.push({ mesh: b, baseX: bx, phase: i * 1.1 });
  }

  // Dedicated child container for swimming 3D fish inside tank bounds
  const fishGroup = new THREE.Group();
  fishGroup.position.set(0, 0.38 + H * 0.52, 0);
  g.add(fishGroup);

  g.userData.hitbox = glass;
  g.userData.standHitbox = stand;
  g.userData.fishGroup = fishGroup;
  g.userData.tankBounds = { rx: W * 0.34, ry: H * 0.25, rz: D * 0.28 };
  g.userData.kelpBlades = kelpBlades;
  g.userData.bubbles = bubbles;
  return g;
}

export function buildAccessoryMesh(id, modelId = "her_v2", style = "figurine") {
  const fit = HEAD_FIT[modelId] || HEAD_FIT.her_v2;
  const baseId = accessoryBaseId(id);
  const arg = id.includes(":") ? id.slice(id.indexOf(":") + 1) : "";
  switch (baseId) {
    case "glasses_round": return buildRoundGlasses(fit, style);
    case "sunglasses_cool": return buildSunglasses(fit, style);
    case "headphones_cat": return buildCatHeadphones(fit, style);
    case "beret_warm": return buildBeret(fit, style);
    case "crown_star": return buildCrown(fit, style);
    case "halo_angel": return buildAngelHalo(fit, style);
    case "boba_tea": return buildBobaTea(style);
    case "wand_star": return buildMagicWand(style);
    case "umbrella_pastel": return buildUmbrella(style);
    case "scarf_knit": return buildKnittedScarf(arg || "#f4e7d2", style);
    default: return null;
  }
}

export function disposeGroup(grp) {
  if (!grp) return;
  const geos = new Set();
  const mats = new Set();
  grp.traverse((o) => {
    if (o.geometry) geos.add(o.geometry);
    if (o.material) {
      if (Array.isArray(o.material)) o.material.forEach((m) => mats.add(m));
      else mats.add(o.material);
    }
  });
  for (const g of geos) g.dispose?.();
  for (const m of mats) m.dispose?.();
}

const _qWorld = new THREE.Quaternion();
const _qParent = new THREE.Quaternion();
const _qRoot = new THREE.Quaternion();
const _qTilt = new THREE.Quaternion();
const _qDesired = new THREE.Quaternion();
const _defaultUpright = new THREE.Euler(0.04, 0, -0.06);

/** Per-frame living animation for halo bobbing, orbiting sparkles, LED glow & upright hand-prop leveling. */
export function animateAccessories(activeNodes, dt, elapsed, charRoot = null) {
  if (charRoot) charRoot.getWorldQuaternion(_qRoot);
  else _qRoot.identity();

  for (const node of activeNodes) {
    if (!node || !node.visible) continue;
    const ud = node.userData;
    if (ud.haloGrp) {
      ud.haloGrp.position.y = ud.haloBaseY + Math.sin(elapsed * 2.4) * 0.014;
      ud.haloGrp.rotation.z = Math.sin(elapsed * 1.5) * 0.05;
    }
    if (ud.orbit) {
      ud.orbit.rotation.y += dt * 1.85;
    }
    if (ud.glowMat) {
      ud.glowMat.emissiveIntensity = 0.68 + Math.sin(elapsed * 3.2) * 0.24;
    }
    if (ud.bookGrp) {
      ud.bookGrp.position.y = ud.bookBaseY + Math.sin(elapsed * 1.45) * 0.008;
    }
    if (ud.turnPivot) {
      // Sync single-direction page sweep directly to quiet_read's F102..F130 (3.40s..4.33s / 4.60s) right-hand flip!
      const tClip = typeof ud.clipTime === "number" && ud.clipTime >= 0 ? ud.clipTime : (elapsed % 4.6);
      if (tClip >= 3.45 && tClip <= 4.32) {
        const u = (tClip - 3.45) / (4.32 - 3.45);
        const ease = u * u * (3 - 2 * u);
        ud.turnPivot.visible = true;
        ud.turnPivot.rotation.y = -0.36 - ease * 2.42;
      } else {
        ud.turnPivot.visible = false;
        ud.turnPivot.rotation.y = -0.36;
      }
    }
    if (ud.breathGrp) {
      const b = Math.sin(elapsed * 1.35);
      ud.breathGrp.position.y = ud.breathBaseY + b * 0.014;
      const sc = 1 + b * 0.028;
      ud.breathGrp.scale.set(sc, 1 - b * 0.015, sc);
    }
    if (ud.cloudGrp) {
      ud.cloudGrp.position.y = ud.cloudBaseY + Math.sin(elapsed * 1.2) * 0.022;
      ud.cloudGrp.rotation.z = Math.sin(elapsed * 0.8) * 0.04;
    }
    if (ud.pulseMesh) {
      const p = 1 + Math.pow(Math.max(0, Math.sin(elapsed * 4.8)), 2) * 0.14;
      ud.pulseMesh.scale.setScalar(p);
    }
    if (ud.keepUpright && node.parent) {
      // Align hand props cleanly upright relative to the character's facing yaw so cups don't spill,
      // wands point jauntily upward-outward, and umbrellas hover centered over her head even when turning!
      node.parent.getWorldQuaternion(_qParent);
      _qTilt.setFromEuler(ud.uprightEuler || _defaultUpright);
      _qDesired.copy(_qRoot).multiply(_qTilt);
      _qWorld.copy(_qParent).invert().multiply(_qDesired);
      if (!ud._uprightInit) {
        node.quaternion.copy(_qWorld);
        ud._uprightInit = true;
      } else {
        node.quaternion.slerp(_qWorld, Math.min(1, dt * 14));
      }
    }
  }
}
