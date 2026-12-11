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
};

export function resolveAccessoriesParam(raw = "") {
  const str = typeof raw === "string" && raw !== ""
    ? raw
    : (new URLSearchParams(window.location.search).get("acc") || "");
  if (!str) return [];
  return str.split(",").map((s) => s.trim()).filter((s) => Boolean(ACCESSORY_SLOTS[s]));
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

export function buildAccessoryMesh(id, modelId = "her_v2", style = "figurine") {
  const fit = HEAD_FIT[modelId] || HEAD_FIT.her_v2;
  switch (id) {
    case "glasses_round": return buildRoundGlasses(fit, style);
    case "sunglasses_cool": return buildSunglasses(fit, style);
    case "headphones_cat": return buildCatHeadphones(fit, style);
    case "beret_warm": return buildBeret(fit, style);
    case "crown_star": return buildCrown(fit, style);
    case "halo_angel": return buildAngelHalo(fit, style);
    case "boba_tea": return buildBobaTea(style);
    case "wand_star": return buildMagicWand(style);
    case "umbrella_pastel": return buildUmbrella(style);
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
