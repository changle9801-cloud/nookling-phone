// 9 Art-Style Shaders for Nookling Phone (shared across pet.html, room.html, and Settings 3D Preview):
//   1. figurine   — 🧸 立体手办 (smooth PBR vinyl figurine)
//   2. crayon     — 🖍️ 手绘蜡笔 (warm pastel wax-crayon + paper tooth + boiling rough outline)
//   3. cel        — 🎨 日系番剧 (crisp anime 2-step cel + warm SSS terminator + hair angel-ring + thin ink)
//   4. watercolor — 💧 水彩绘本 (soft wet-on-wet wash + pigment pooling edges + cold-press paper)
//   5. pixel      — 👾 复古像素 (4x4 Bayer dithering + 16-bit palette quantization + pixelated canvas)
//   6. pearl      — 🫧 珠光果冻 (Pop Mart secret-edition translucent jelly Fresnel + rainbow pearl sheen)
//   7. halftone   — 📰 漫画网点 (pop color manga + 45° Ben-Day halftone dot screen + bold comic ink)
//   8. felt       — 🧶 羊毛毡   (handmade needle-felt / stop-motion clay + plush velvet fuzz rim)
//   9. hologram   — 🌌 赛博全息 (full-color AI hologram + scanlines + neon cyan-violet Fresnel aura)
//
// Every single shader injects the exact same rest-space 3D eye-blink / happy (^ ^) / blush module
// so real-time eye expressions and hair-bang guards work identically across all 9 art styles!

import * as THREE from "three";

export const RENDER_STYLES = [
  { id: "figurine",   emoji: "🧸", name: "立体手办", short: "手办" },
  { id: "crayon",     emoji: "🖍️", name: "手绘蜡笔", short: "蜡笔" },
  { id: "cel",        emoji: "🎨", name: "日系番剧", short: "番剧" },
  { id: "watercolor", emoji: "💧", name: "水彩绘本", short: "水彩" },
  { id: "pixel",      emoji: "👾", name: "复古像素", short: "像素" },
  { id: "pearl",      emoji: "🫧", name: "珠光果冻", short: "珠光" },
  { id: "halftone",   emoji: "📰", name: "漫画网点", short: "漫画" },
  { id: "felt",       emoji: "🧶", name: "羊毛毡",   short: "毛毡" },
  { id: "hologram",   emoji: "🌌", name: "赛博全息", short: "全息" },
];

const VALID_STYLES = new Set(RENDER_STYLES.map((s) => s.id));

export function resolveRenderStyle(style = "") {
  const s = style || new URLSearchParams(window.location.search).get("style") || "figurine";
  return VALID_STYLES.has(s) ? s : "figurine";
}

export function getStyleMeta(id) {
  return RENDER_STYLES.find((s) => s.id === id) || RENDER_STYLES[0];
}

// Per-character harmonized ink & shadow palettes
const CHAR_PALETTES = {
  her_v2: {
    ink: new THREE.Color("#4b2c1d"),
    shadowTint: new THREE.Color("#a66d52"),
    outlineWidth: 0.0118,
  },
  gemini_cat: {
    ink: new THREE.Color("#3c294c"),
    shadowTint: new THREE.Color("#7f669f"),
    outlineWidth: 0.0118,
  },
  qwen_goth: {
    ink: new THREE.Color("#2d1f3a"),
    shadowTint: new THREE.Color("#6e5587"),
    outlineWidth: 0.0116,
  },
  deepseek_whale: {
    ink: new THREE.Color("#1c2b52"),
    shadowTint: new THREE.Color("#4d6aa8"),
    outlineWidth: 0.0118,
  },
  gpt_dragon: {
    ink: new THREE.Color("#363b28"),
    shadowTint: new THREE.Color("#748c6b"),
    outlineWidth: 0.0118,
  },
  // The computer home's figures: ink from each one's hair and eyes, shadow a step lighter in the same hue
  home_claude: {
    ink: new THREE.Color("#4b2c1d"),
    shadowTint: new THREE.Color("#a66d52"),
    outlineWidth: 0.0118,
  },
  home_codex: {
    ink: new THREE.Color("#1e2a33"),
    shadowTint: new THREE.Color("#5f7f8c"),
    outlineWidth: 0.0118,
  },
  home_codex_dragon: {
    ink: new THREE.Color("#3a2f55"),
    shadowTint: new THREE.Color("#8a7fb0"),
    outlineWidth: 0.0118,
  },
  home_grok: {
    ink: new THREE.Color("#3a2228"),
    shadowTint: new THREE.Color("#a07a80"),
    outlineWidth: 0.0118,
  },
  home_grok_blonde: {
    ink: new THREE.Color("#3b2440"),
    shadowTint: new THREE.Color("#a08070"),
    outlineWidth: 0.0118,
  },
  home_deepseek: {
    ink: new THREE.Color("#1f3355"),
    shadowTint: new THREE.Color("#6f8fbf"),
    outlineWidth: 0.0118,
  },
};

// Shared procedural multi-channel paper / stroke / fiber noise texture (computed once, cached in GPU)
let _paperTex = null;
function getPaperTexture() {
  if (_paperTex) return _paperTex;
  const size = 256;
  const canvas = Object.assign(document.createElement("canvas"), { width: size, height: size });
  const ctx = canvas.getContext("2d");
  const img = ctx.createImageData(size, size);
  const d = img.data;
  let seed = 0x51a7c3d9;
  const rnd = () => {
    seed = (seed + 0x6d2b79f5) | 0;
    let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  const grid = new Float32Array(size * size);
  for (let i = 0; i < grid.length; i++) grid[i] = rnd();
  const sample = (x, y) => grid[(((y % size) + size) % size) * size + (((x % size) + size) % size)];
  const smooth = (x, y, step) => {
    const ix = Math.floor(x / step) * step, iy = Math.floor(y / step) * step;
    const fx = (x - ix) / step, fy = (y - iy) / step;
    const a = sample(ix, iy), b = sample(ix + step, iy);
    const c = sample(ix, iy + step), e = sample(ix + step, iy + step);
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + e * fx) * fy;
  };
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      // R: cold-press paper / watercolor granulation tooth
      const tooth = smooth(x, y, 2) * 0.45 + smooth(x, y, 5) * 0.35 + smooth(x, y, 11) * 0.20;
      // G: diagonal ~48deg hand-drawn wax-crayon / felt weave strokes
      const u1 = Math.floor(x * 0.72 + y * 0.69);
      const v1 = Math.floor(-x * 0.69 + y * 0.72);
      const streak = smooth(u1, v1 * 0.22, 2) * 0.62 + smooth(x, y, 3) * 0.38;
      // B: fine organic wool/clay/stipple micro-grain
      const u2 = Math.floor(x * 0.68 - y * 0.73);
      const v2 = Math.floor(x * 0.73 + y * 0.68);
      const stipple = smooth(u2, v2 * 0.35, 2) * 0.55 + sample(x, y) * 0.45;
      const idx = (y * size + x) * 4;
      d[idx] = Math.round(THREE.MathUtils.clamp(tooth, 0, 1) * 255);
      d[idx + 1] = Math.round(THREE.MathUtils.clamp(streak, 0, 1) * 255);
      d[idx + 2] = Math.round(THREE.MathUtils.clamp(stipple, 0, 1) * 255);
      d[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);
  const tex = new THREE.CanvasTexture(canvas);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.minFilter = THREE.LinearFilter;
  tex.magFilter = THREE.LinearFilter;
  tex.needsUpdate = true;
  _paperTex = tex;
  return tex;
}

let _toonGrad = null;
function getToonGradient() {
  if (_toonGrad) return _toonGrad;
  const data = new Uint8Array([196, 196, 196, 255, 228, 228, 228, 255, 255, 255, 255, 255]);
  const tex = new THREE.DataTexture(data, 3, 1, THREE.RGBAFormat);
  tex.minFilter = THREE.NearestFilter;
  tex.magFilter = THREE.NearestFilter;
  tex.needsUpdate = true;
  _toonGrad = tex;
  return tex;
}

/** Position-welded smooth vertex normals so BackSide outlines NEVER crack along UV seams. */
function buildSmoothNormals(geometry) {
  const pos = geometry.attributes.position;
  const norm = geometry.attributes.normal;
  if (!pos || !norm) return null;
  const n = pos.count;
  const sums = new Map();
  const keys = new Array(n);
  for (let i = 0; i < n; i++) {
    const k = `${Math.round(pos.getX(i) * 2000)},${Math.round(pos.getY(i) * 2000)},${Math.round(pos.getZ(i) * 2000)}`;
    keys[i] = k;
    let s = sums.get(k);
    if (!s) {
      s = [0, 0, 0];
      sums.set(k, s);
    }
    s[0] += norm.getX(i);
    s[1] += norm.getY(i);
    s[2] += norm.getZ(i);
  }
  const out = new Float32Array(n * 3);
  for (let i = 0; i < n; i++) {
    const s = sums.get(keys[i]);
    const len = Math.hypot(s[0], s[1], s[2]) || 1;
    out[i * 3] = s[0] / len;
    out[i * 3 + 1] = s[1] / len;
    out[i * 3 + 2] = s[2] / len;
  }
  return new THREE.BufferAttribute(out, 3);
}

// ---- Fragment Shading Bodies per NPR Style ----
// Each snippet runs right before #include <opaque_fragment> with access to:
//   diffuseColor.rgb (linear albedo AFTER live eye blinking & blush!),
//   outgoingLight (lit view-space result from MeshToonMaterial / MeshStandardMaterial),
//   normal (view space), vViewPosition (view space, surface -> camera),
//   vStyleObjPos (rest-space model position, HEIGHT ~ 1.45),
//   uTime, uDpr, uPaperTex, uInkColor, uShadowTint.

const SURFACE_GLSL = {
  crayon: `{
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);

  float roomDim = clamp(lightRatio * 1.55, 0.34, 1.08);
  float cel = 0.78 + 0.13 * smoothstep(0.42, 0.56, lightRatio) + 0.11 * smoothstep(0.76, 0.90, lightRatio);
  float shadowAmt = 1.0 - smoothstep(0.45, 0.80, lightRatio);

  float cMax = max(albedo.r, max(albedo.g, albedo.b));
  float cMin = min(albedo.r, min(albedo.g, albedo.b));
  float chroma = cMax - cMin;
  vec3 vibAlbedo = mix(vec3(albedoLum), albedo, 1.14);
  vec3 col = vibAlbedo * cel * roomDim;
  col = mix(col, col * mix(vec3(1.0), uShadowTint * 1.38, 0.52), shadowAmt * 0.58);

  float boil = floor(uTime * 5.0);
  vec2 boilOff = vec2(fract(sin(boil * 12.9898) * 43758.545), fract(sin(boil * 78.233) * 24634.634)) * 0.17;
  vec2 paperUv = gl_FragCoord.xy / max(1.0, uDpr * 128.0) + boilOff;
  vec3 paper = texture2D(uPaperTex, paperUv).rgb;

  float faceDist = length((vStyleObjPos - vec3(0.0, 1.09, 0.17)) * vec3(1.25, 1.55, 0.85));
  float faceProtect = smoothstep(0.07, 0.17, faceDist);
  float waxMask = clamp(chroma * 1.35 + (1.0 - albedoLum) * 0.82, 0.06, 1.0) * (0.28 + 0.72 * faceProtect);

  float paperSpeck = smoothstep(0.54, 0.92, paper.r * 0.62 + paper.g * 0.38) * waxMask * 0.25;
  float strokeVar = (paper.g - 0.5) * (0.16 + 0.22 * shadowAmt) * waxMask;
  col = mix(col, vec3(0.98, 0.96, 0.99) * roomDim, paperSpeck);
  col *= (1.0 + strokeVar);

  float ndv = abs(dot(normalize(normal), normalize(vViewPosition)));
  float innerRim = smoothstep(0.36, 0.11, ndv) * (0.45 + 0.75 * paper.r) * (0.22 + 0.78 * faceProtect);
  col = mix(col, uInkColor * roomDim, innerRim * 0.44);

  outgoingLight = col;
}`,

  cel: `{
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);
  float roomDim = clamp(lightRatio * 1.62, 0.36, 1.08);

  vec3 N = normalize(normal);
  vec3 V = normalize(vViewPosition);
  float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);

  // Crisp anime 2-step cel terminator + warm subsurface scattering blush band right on the shadow edge!
  float lit = smoothstep(0.50, 0.555, lightRatio);
  float sssBand = exp(-pow((lightRatio - 0.525) * 14.5, 2.0));
  vec3 vibAlbedo = mix(vec3(albedoLum), albedo, 1.12);
  vec3 coolShadow = vibAlbedo * mix(vec3(0.76, 0.74, 0.86), uShadowTint * 1.24, 0.48);
  vec3 litCol = vibAlbedo * 1.04;
  vec3 col = mix(coolShadow, litCol, lit) * roomDim;
  // Subtle warm anime subsurface tint at the shadow edge (classic Genshin / anime look)
  col += vibAlbedo * vec3(0.26, 0.09, 0.05) * sssBand * 0.58 * roomDim;

  // Protect eye/face center while adding glossy anime hair angel-ring highlight on upper crown & bangs
  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.35, 1.65, 0.90));
  float faceProtect = smoothstep(0.08, 0.17, faceDist);
  float hairZone = smoothstep(0.96, 1.18, vStyleObjPos.y) * faceProtect;
  vec3 H = normalize(V + normalize(vec3(0.22, 0.68, 0.70)));
  float hairRing = smoothstep(0.84, 0.91, dot(N, H)) * lit * hairZone;
  float ribbonHi = smoothstep(0.93, 0.97, dot(N, H)) * lit * (1.0 - hairZone) * faceProtect;
  col = mix(col, vec3(1.0, 0.985, 0.96) * roomDim, hairRing * 0.42 + ribbonHi * 0.24);

  // Clean pastel anime rim light along grazing edges
  float rim = smoothstep(0.58, 0.80, 1.0 - ndv) * smoothstep(0.42, 0.72, lightRatio) * (0.35 + 0.65 * faceProtect);
  col += vec3(0.95, 0.96, 1.0) * rim * 0.26 * roomDim;

  outgoingLight = col;
}`,

  watercolor: `{
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);
  float roomDim = clamp(lightRatio * 1.55, 0.38, 1.06);

  vec3 N = normalize(normal);
  vec3 V = normalize(vViewPosition);
  float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);

  // Stationary cold-press cotton watercolor paper texture (multi-scale granulation)
  vec2 pUv1 = gl_FragCoord.xy / max(1.0, uDpr * 136.0);
  vec2 pUv2 = gl_FragCoord.xy / max(1.0, uDpr * 58.0) + vec2(0.31, 0.67);
  vec3 paper1 = texture2D(uPaperTex, pUv1).rgb;
  vec3 paper2 = texture2D(uPaperTex, pUv2).rgb;
  float gran = paper1.r * 0.62 + paper2.b * 0.38;

  // Airy pastel storybook wash (gently lifted white paper base + soft wet-on-wet shading)
  float washShade = 0.80 + 0.24 * smoothstep(0.24, 0.92, lightRatio + (gran - 0.5) * 0.14);
  vec3 softPastel = mix(albedo, vec3(0.99, 0.975, 0.95), 0.13);
  vec3 col = softPastel * washShade * roomDim;

  // Signature watercolor pigment pooling: darker + richer pigment settles along drying edges & contours!
  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.30, 1.60, 0.88));
  float faceProtect = smoothstep(0.075, 0.17, faceDist);
  float edgePool = smoothstep(0.46, 0.14, ndv);
  float washPool = exp(-pow((lightRatio - 0.52) * 6.5, 2.0)) * (0.55 + 0.45 * paper1.r);
  float poolAmt = clamp(edgePool * 0.62 + washPool * 0.40, 0.0, 1.0) * (0.25 + 0.75 * faceProtect);
  vec3 pooledCol = mix(col * mix(vec3(0.84), uShadowTint * 1.15, 0.55), col * col * 0.95 + col * 0.14, 0.55);
  col = mix(col, pooledCol, poolAmt * 0.66);

  // Warm cream cotton paper tooth showing delicately through pigment wash
  float paperLift = (gran - 0.5) * 0.16 * (0.28 + 0.72 * faceProtect);
  col = mix(col, vec3(0.995, 0.98, 0.95) * roomDim, clamp(paperLift, 0.0, 0.18));
  col *= (1.0 + (paper2.r - 0.5) * 0.08 * faceProtect);

  outgoingLight = col;
}`,

  pixel: `{
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);
  float roomDim = clamp(lightRatio * 1.60, 0.36, 1.08);

  // Branch-free 4x4 ordered Bayer dithering matrix in pixel-buffer fragment coords!
  vec2 px = mod(floor(gl_FragCoord.xy), 4.0);
  float b0 = mod(px.x, 2.0) * 2.0 + mod(px.y, 2.0);
  float b1 = floor(px.x * 0.5) * 2.0 + floor(px.y * 0.5);
  // Classic 4x4 Bayer threshold in [0..1) using float-safe threshold comparisons
  float m0 = (b0 < 0.5) ? 0.0 : (b0 < 1.5) ? 2.0 : (b0 < 2.5) ? 3.0 : 1.0;
  float m1 = (b1 < 0.5) ? 0.0 : (b1 < 1.5) ? 2.0 : (b1 < 2.5) ? 3.0 : 1.0;
  float bayer = (m0 * 4.0 + m1 + 0.5) / 16.0 - 0.5;

  // 3-band crisp 16-bit sprite shading with classic pixel dither on band boundaries
  float dLight = lightRatio + bayer * 0.22;
  float band = 0.72 + 0.16 * step(0.44, dLight) + 0.15 * step(0.76, dLight);
  float shadowBand = 1.0 - step(0.44, dLight);

  vec3 vibAlbedo = mix(vec3(albedoLum), albedo, 1.20);
  vec3 col = vibAlbedo * band * roomDim;
  col = mix(col, col * mix(vec3(0.86, 0.84, 0.96), uShadowTint * 1.25, 0.45), shadowBand * 0.48);

  // 16-bit retro palette quantization (gentle on face/eyes so expressions remain crystal crisp)
  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.30, 1.60, 0.90));
  float faceProtect = smoothstep(0.07, 0.15, faceDist);
  float levels = mix(14.0, 8.0, faceProtect);
  col = clamp(floor(col * levels + 0.5 + bayer * 0.65) / levels, 0.0, 1.0);

  outgoingLight = col;
}`,

  pearl: `{
  // Translucent Jelly + Rainbow Iridescent Pearl Vinyl (Pop Mart Secret Edition)
  vec3 albedo = diffuseColor.rgb;
  vec3 N = normalize(normal);
  vec3 V = normalize(vViewPosition);
  float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);
  float fresnel = pow(1.0 - ndv, 2.05);
  float softRim = pow(1.0 - ndv, 1.35);

  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.35, 1.65, 0.90));
  float faceProtect = smoothstep(0.075, 0.165, faceDist);

  // Soft milky candy base + translucent edge subsurface glow
  vec3 col = mix(outgoingLight, outgoingLight * 0.90 + albedo * 0.28, 0.45);
  vec3 jellyGlow = mix(albedo * 1.42 + vec3(0.14, 0.12, 0.16), vec3(1.0, 0.96, 1.0), 0.36);
  col = mix(col, jellyGlow, fresnel * (0.34 + 0.34 * faceProtect));

  // Thin-film iridescent pearl rainbow sheen (subtle shifting pastel opalescence)
  float phase = ndv * 1.35 + vStyleObjPos.y * 0.42 + sin(uTime * 0.65) * 0.08;
  vec3 irid = 0.55 + 0.45 * cos(6.28318 * (phase + vec3(0.00, 0.33, 0.67)));
  col += irid * softRim * (0.06 + 0.24 * faceProtect);

  // Crisp glazed candy clearcoat specular highlights (dual key + fill glints)
  vec3 H1 = normalize(V + normalize(vec3(0.32, 0.58, 0.75)));
  vec3 H2 = normalize(V + normalize(vec3(-0.45, 0.40, 0.65)));
  float spec1 = pow(max(dot(N, H1), 0.0), 46.0);
  float spec2 = pow(max(dot(N, H2), 0.0), 22.0);
  col += vec3(1.0, 0.99, 1.0) * (spec1 * 0.48 + spec2 * 0.14) * (0.28 + 0.72 * faceProtect);

  outgoingLight = col;
}`,

  halftone: `{
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);
  float roomDim = clamp(lightRatio * 1.58, 0.36, 1.08);

  vec3 N = normalize(normal);
  vec3 V = normalize(vViewPosition);
  float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);

  // Clean pop-comic vibrant print base
  vec3 vibAlbedo = mix(vec3(albedoLum), albedo, 1.18);
  float shadowAmt = 1.0 - smoothstep(0.36, 0.78, lightRatio);
  vec3 col = vibAlbedo * (0.86 + 0.18 * smoothstep(0.45, 0.65, lightRatio)) * roomDim;

  // Rotated 45-degree Ben-Day halftone dot screen in shadow zones (protected softly around eyes!)
  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.30, 1.60, 0.90));
  float faceProtect = smoothstep(0.075, 0.165, faceDist);
  vec2 sc = gl_FragCoord.xy / max(1.0, uDpr * 4.4);
  vec2 rotSc = vec2(sc.x * 0.7071 - sc.y * 0.7071, sc.x * 0.7071 + sc.y * 0.7071);
  float dCell = length(fract(rotSc) - 0.5);
  float dotRadius = clamp(shadowAmt * 0.50 * (0.25 + 0.75 * faceProtect), 0.0, 0.44);
  float dotMask = 1.0 - smoothstep(dotRadius - 0.07, dotRadius + 0.05, dCell);
  dotMask *= step(0.08, shadowAmt);

  vec3 dotInk = mix(uInkColor * 0.75, vibAlbedo * uShadowTint * 0.85, 0.35) * roomDim;
  col = mix(col, dotInk, dotMask * 0.78);

  // Crisp comic white highlight pop + graphic rim accent
  vec3 H = normalize(V + normalize(vec3(0.28, 0.62, 0.73)));
  float popHi = smoothstep(0.88, 0.93, dot(N, H)) * step(0.58, lightRatio) * faceProtect;
  float graphicRim = smoothstep(0.28, 0.12, ndv) * faceProtect;
  col = mix(col, vec3(1.0, 0.99, 0.97) * roomDim, popHi * 0.42);
  col = mix(col, uInkColor * roomDim, graphicRim * 0.38);

  outgoingLight = col;
}`,

  felt: `{
  // Handmade Needle-Felted Wool / Stop-Motion Clay Doll
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);
  float roomDim = clamp(lightRatio * 1.56, 0.38, 1.06);

  vec3 N = normalize(normal);
  vec3 V = normalize(vViewPosition);
  float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);

  // Cozy soft rounded diffuse falloff (zero plastic shine) + subtle 8fps stop-motion fiber shimmer
  float stopT = floor(uTime * 6.0);
  vec2 jitter = vec2(fract(sin(stopT * 17.13) * 9182.3), fract(sin(stopT * 31.7) * 5123.7)) * 0.03;
  vec2 woolUv = vStyleObjPos.xy * 5.8 + vStyleObjPos.zy * 2.7 + jitter;
  vec3 fiber = texture2D(uPaperTex, woolUv).rgb;
  vec3 fine = texture2D(uPaperTex, gl_FragCoord.xy / max(1.0, uDpr * 74.0)).rgb;

  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.30, 1.60, 0.88));
  float faceProtect = smoothstep(0.07, 0.16, faceDist);

  // Warm cozy wool shading with gentle woven fiber modulation
  float softShade = 0.72 + 0.32 * smoothstep(0.18, 0.92, lightRatio);
  vec3 warmAlbedo = mix(albedo, albedo * vec3(1.03, 1.00, 0.95), 0.35);
  vec3 col = warmAlbedo * softShade * roomDim;
  float weave = ((fiber.g * 0.52 + fine.b * 0.48) - 0.5) * (0.14 + 0.14 * (1.0 - lightRatio)) * (0.25 + 0.75 * faceProtect);
  col *= (1.0 + weave);

  // Signature plush velvet / fuzzy needle-felt rim halo (bright soft wool edge matching fabric color!)
  float fuzz = pow(1.0 - ndv, 1.90) * (0.68 + 0.64 * fine.r);
  vec3 fuzzCol = mix(warmAlbedo * 1.38 + vec3(0.16, 0.14, 0.12), vec3(1.0, 0.97, 0.93), 0.38) * roomDim;
  col = mix(col, fuzzCol, clamp(fuzz * (0.42 + 0.44 * faceProtect), 0.0, 0.82));

  outgoingLight = col;
}`,

  hologram: `{
  // Full-Color Cyber AI Hologram Sprite (keeps cute recognizable face & outfit colors + glowing neon holo FX!)
  vec3 albedo = diffuseColor.rgb;
  float albedoLum = dot(albedo, vec3(0.299, 0.587, 0.114));
  float outLum = dot(outgoingLight, vec3(0.299, 0.587, 0.114));
  float lightRatio = outLum / max(0.025, albedoLum);

  vec3 N = normalize(normal);
  vec3 V = normalize(vViewPosition);
  float ndv = clamp(abs(dot(N, V)), 0.0, 1.0);
  float fresnel = pow(1.0 - ndv, 2.05);

  float faceDist = length((vStyleObjPos - vec3(0.0, 1.06, 0.16)) * vec3(1.30, 1.60, 0.88));
  float faceProtect = smoothstep(0.07, 0.16, faceDist);

  // Crisp luminous self-lit cyber-crystal tint (bright & readable on both dark & light wallpapers)
  float lit = 0.82 + 0.24 * smoothstep(0.30, 0.85, lightRatio);
  vec3 holoBase = mix(albedo * lit, albedo * vec3(0.84, 1.05, 1.24) * lit, 0.34);

  // Animated horizontal holographic scanlines (delicate on face, clearer on outfit/hair)
  float scan = 0.5 + 0.5 * sin(gl_FragCoord.y / max(1.0, uDpr) * 1.55 - uTime * 5.2);
  float scanMod = mix(1.0, 0.89 + 0.16 * scan, 0.32 + 0.68 * faceProtect);
  vec3 col = holoBase * scanMod;

  // Sweeping vertical holographic projection scan wave every ~3.2s
  float sweepY = fract(uTime * 0.31) * 1.65 - 0.10;
  float sweepBand = exp(-pow((vStyleObjPos.y - sweepY) * 15.0, 2.0));

  // Dual-tone neon cyan <-> violet energy Fresnel rim + micro stardust sparkles
  vec3 neonTop = vec3(0.30, 0.94, 1.00);
  vec3 neonBot = vec3(0.82, 0.44, 1.00);
  vec3 neonCol = mix(neonBot, neonTop, clamp(vStyleObjPos.y / 1.45, 0.0, 1.0));

  vec2 starUv = gl_FragCoord.xy / max(1.0, uDpr * 46.0) + vec2(0.0, -uTime * 0.12);
  float sparkle = smoothstep(0.76, 0.95, texture2D(uPaperTex, starUv).b) * (0.25 + 0.75 * fresnel) * faceProtect;

  col += neonCol * (fresnel * (0.48 + 0.52 * faceProtect) * 0.92 + sweepBand * 0.32 + sparkle * 0.55);

  outgoingLight = col;
}`,
};

function makeStyledSurfaceMaterial(origMat, styleId, uniforms, eyeUniforms, injectEyeBlinkShader) {
  // Pearl uses PBR MeshStandardMaterial so metallic/glossy reflections feel like real vinyl candy!
  const isPbrBase = styleId === "pearl";
  const mat = isPbrBase
    ? new THREE.MeshStandardMaterial({
        map: origMat?.map || null,
        normalMap: origMat?.normalMap || null,
        color: origMat?.color ? origMat.color.clone() : new THREE.Color(0xffffff),
        roughness: 0.24,
        metalness: 0.08,
      })
    : new THREE.MeshToonMaterial({
        map: origMat?.map || null,
        color: origMat?.color ? origMat.color.clone() : new THREE.Color(0xffffff),
        gradientMap: getToonGradient(),
      });

  mat.customProgramCacheKey = () => `nookling_style_${styleId}_eyes_v1`;
  const bodyGlsl = SURFACE_GLSL[styleId] || SURFACE_GLSL.crayon;

  mat.onBeforeCompile = (shader) => {
    injectEyeBlinkShader(shader, eyeUniforms);
    shader.uniforms.uTime = uniforms.uTime;
    shader.uniforms.uDpr = uniforms.uDpr;
    shader.uniforms.uPaperTex = uniforms.uPaperTex;
    shader.uniforms.uInkColor = uniforms.uInkColor;
    shader.uniforms.uShadowTint = uniforms.uShadowTint;

    shader.vertexShader = shader.vertexShader
      .replace("#include <common>", "#include <common>\nvarying vec3 vStyleObjPos;")
      .replace("#include <begin_vertex>", "#include <begin_vertex>\nvStyleObjPos = position;");

    shader.fragmentShader = shader.fragmentShader
      .replace(
        "#include <common>",
        `#include <common>
uniform float uTime;
uniform float uDpr;
uniform sampler2D uPaperTex;
uniform vec3 uInkColor;
uniform vec3 uShadowTint;
varying vec3 vStyleObjPos;`,
      )
      .replace("#include <opaque_fragment>", `${bodyGlsl}\n#include <opaque_fragment>`);
  };
  return mat;
}

function makeOutlineMaterial(styleId, palette, uniforms) {
  // Outline specs per art style (null => no BackSide outline mesh!)
  const specs = {
    crayon:     { widthScale: 1.00, boil: true,  kind: "crayon" },
    cel:        { widthScale: 0.56, boil: false, kind: "solid" },
    watercolor: { widthScale: 0.46, boil: false, kind: "watercolor" },
    pixel:      { widthScale: 0.80, boil: false, kind: "solid" },
    halftone:   { widthScale: 1.02, boil: false, kind: "comic" },
    hologram:   { widthScale: 0.78, boil: false, kind: "hologram" },
  };
  const spec = specs[styleId];
  if (!spec) return null;

  const mat = new THREE.MeshBasicMaterial({
    color: palette.ink.clone(),
    side: THREE.BackSide,
    depthWrite: true,
  });
  mat.customProgramCacheKey = () => `nookling_outline_${styleId}_v1`;
  mat.onBeforeCompile = (shader) => {
    shader.uniforms.uTime = uniforms.uTime;
    shader.uniforms.uDpr = uniforms.uDpr;
    shader.uniforms.uPaperTex = uniforms.uPaperTex;
    shader.uniforms.uInkColor = uniforms.uInkColor;
    shader.uniforms.uOutlineWidth = { value: palette.outlineWidth * spec.widthScale };

    const vertPush = spec.boil
      ? `float boilV = floor(uTime * 5.0);
float wNoise = sin(position.x * 36.0 + position.y * 28.0 + boilV * 1.93)
             * cos(position.z * 32.0 - position.y * 38.0 + boilV * 1.41);
float thick = uOutlineWidth * (0.80 + 0.36 * wNoise);
transformed += aSmoothNormal * thick;`
      : `transformed += aSmoothNormal * uOutlineWidth;`;

    let fragBody = `outgoingLight = uInkColor;`;
    if (spec.kind === "crayon") {
      fragBody = `{
  float boilF = floor(uTime * 5.0);
  vec2 boilOff = vec2(fract(sin(boilF * 19.19) * 31415.9), fract(sin(boilF * 47.73) * 27182.8)) * 0.21;
  vec2 pUv = gl_FragCoord.xy / max(1.0, uDpr * 64.0) + boilOff;
  vec3 paper = texture2D(uPaperTex, pUv).rgb;
  float sil = abs(dot(normalize(vOutViewNorm), normalize(vOutViewPos)));
  float edgeNoise = paper.r * 0.62 + paper.b * 0.38;
  if (sil < 0.25 && edgeNoise < (0.25 - sil) * 1.95) discard;
  float waxShade = smoothstep(0.28, 0.86, paper.r * 0.55 + paper.g * 0.45);
  outgoingLight = mix(uInkColor * 0.84, uInkColor * 1.28 + vec3(0.04, 0.025, 0.05), waxShade);
}`;
    } else if (spec.kind === "watercolor") {
      fragBody = `{
  vec2 pUv = gl_FragCoord.xy / max(1.0, uDpr * 96.0);
  vec3 paper = texture2D(uPaperTex, pUv).rgb;
  outgoingLight = mix(uInkColor * 1.55 + vec3(0.18, 0.14, 0.12), uInkColor * 1.15 + vec3(0.10, 0.08, 0.07), paper.r);
}`;
    } else if (spec.kind === "comic") {
      fragBody = `{
  outgoingLight = uInkColor * 0.62;
}`;
    } else if (spec.kind === "hologram") {
      fragBody = `{
  float pulse = 0.78 + 0.22 * sin(uTime * 3.4 + vOutObjPos.y * 5.0);
  vec3 neonTop = vec3(0.28, 0.95, 1.00);
  vec3 neonBot = vec3(0.84, 0.42, 1.00);
  outgoingLight = mix(neonBot, neonTop, clamp(vOutObjPos.y / 1.45, 0.0, 1.0)) * pulse;
}`;
    }

    shader.vertexShader = shader.vertexShader
      .replace(
        "#include <common>",
        `#include <common>
attribute vec3 aSmoothNormal;
uniform float uTime;
uniform float uOutlineWidth;
varying vec3 vOutViewNorm;
varying vec3 vOutViewPos;
varying vec3 vOutObjPos;`,
      )
      .replace(
        "#include <begin_vertex>",
        `#include <begin_vertex>
vOutObjPos = position;
${vertPush}`,
      )
      .replace(
        "#include <project_vertex>",
        `#include <project_vertex>
#ifdef USE_SKINNING
  vOutViewNorm = normalize(transformedNormal);
#else
  vOutViewNorm = normalize(normalMatrix * aSmoothNormal);
#endif
vOutViewPos = -mvPosition.xyz;`,
      );

    shader.fragmentShader = shader.fragmentShader
      .replace(
        "#include <common>",
        `#include <common>
uniform float uTime;
uniform float uDpr;
uniform sampler2D uPaperTex;
uniform vec3 uInkColor;
varying vec3 vOutViewNorm;
varying vec3 vOutViewPos;
varying vec3 vOutObjPos;`,
      )
      .replace("#include <opaque_fragment>", `${fragBody}\n#include <opaque_fragment>`);
  };
  return mat;
}

function attachEyeBlinkToFigurineMaterial(origMat, eyeUniforms, injectEyeBlinkShader) {
  if (!origMat) return origMat;
  origMat.customProgramCacheKey = () => "nookling_figurine_eyes_v1";
  const prevCompile = origMat.onBeforeCompile;
  origMat.onBeforeCompile = (shader, renderer) => {
    if (prevCompile) prevCompile(shader, renderer);
    injectEyeBlinkShader(shader, eyeUniforms);
  };
  origMat.needsUpdate = true;
  return origMat;
}

/**
 * Applies any of the 9 art styles onto all character meshes, wiring live eye blinking + optional smooth outline.
 * Returns { uniforms } (non-null for animated styles) so Her.update(dt) can advance uTime cleanly.
 */
export function applyCharacterStyle(meshes, modelId, renderStyle, eyeUniforms, injectEyeBlinkShader) {
  const styleId = resolveRenderStyle(renderStyle);

  if (styleId === "figurine") {
    for (const m of meshes) {
      if (Array.isArray(m.material)) {
        m.material.forEach((mm) => attachEyeBlinkToFigurineMaterial(mm, eyeUniforms, injectEyeBlinkShader));
      } else {
        attachEyeBlinkToFigurineMaterial(m.material, eyeUniforms, injectEyeBlinkShader);
      }
    }
    return { uniforms: null };
  }

  const palette = CHAR_PALETTES[modelId] || CHAR_PALETTES.her_v2;
  const uniforms = {
    uTime: { value: 0 },
    uDpr: { value: Math.min(window.devicePixelRatio || 1, 2) },
    uPaperTex: { value: getPaperTexture() },
    uInkColor: { value: palette.ink.clone() },
    uShadowTint: { value: palette.shadowTint.clone() },
    uOutlineWidth: { value: palette.outlineWidth },
  };

  const outlineMat = makeOutlineMaterial(styleId, palette, uniforms);

  for (const m of meshes) {
    if (!m.geometry) continue;
    if (Array.isArray(m.material)) {
      m.material = m.material.map((mm) => makeStyledSurfaceMaterial(mm, styleId, uniforms, eyeUniforms, injectEyeBlinkShader));
    } else {
      m.material = makeStyledSurfaceMaterial(m.material, styleId, uniforms, eyeUniforms, injectEyeBlinkShader);
    }

    if (!outlineMat) continue;
    const smoothAttr = buildSmoothNormals(m.geometry);
    if (!smoothAttr) continue;
    const outGeo = m.geometry.clone();
    outGeo.setAttribute("aSmoothNormal", smoothAttr);
    let outMesh;
    if (m.isSkinnedMesh && m.skeleton) {
      outMesh = new THREE.SkinnedMesh(outGeo, outlineMat);
      outMesh.bind(m.skeleton, m.bindMatrix);
    } else {
      outMesh = new THREE.Mesh(outGeo, outlineMat);
    }
    outMesh.name = `${m.name}_style_outline`;
    outMesh.position.copy(m.position);
    outMesh.quaternion.copy(m.quaternion);
    outMesh.scale.copy(m.scale);
    outMesh.castShadow = false;
    outMesh.receiveShadow = false;
    outMesh.frustumCulled = false;
    m.parent?.add(outMesh);
  }

  return { uniforms };
}
