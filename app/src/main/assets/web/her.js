// Her: a .glb with a Mixamo skeleton, 1.45 m tall, shared actions, and mathematically clean procedural bone
// overlays (always undone before mixer.update so rotations NEVER accumulate).
// Supports head look-at, side-edge spinal lean, and directional left/right/up/down dangling drag physics!

import * as THREE from "three";
import { GLTFLoader } from "./vendor/GLTFLoader.js";
import { RENDER_STYLES, resolveRenderStyle, getStyleMeta, applyCharacterStyle } from "./shaders.js";
import {
  HEAD_FIT, ACCESSORY_SLOTS, accessoryBaseId, resolveAccessoriesParam,
  buildAccessoryMesh, buildMagicBroom, buildNapBlanket, buildQuietSceneProp,
  buildFishingRod, build3DFishMesh, animate3DFish, disposeGroup, animateAccessories,
} from "./accessories.js";

export { RENDER_STYLES, resolveRenderStyle, getStyleMeta, resolveAccessoriesParam };

export const HEIGHT = 1.45; // metres, beside KayKit furniture
export const MODELS = {
  her_v2: "models/her/her_v2.glb", // New Claude (warm orange knit-cardigan girl), Mixamo rest-matched
  gemini_cat: "models/her/gemini_cat.glb", // Starry blue-purple Gemini catgirl, Mixamo rest-matched
  qwen_goth: "models/her/qwen_goth.glb", // Gothic twin-tails Qwen girl, Mixamo rest-matched
  deepseek_whale: "models/her/deepseek_whale.glb", // Deep-blue whale-tail sailor DeepSeek girl, Mixamo rest-matched
  gpt_dragon: "models/her/gpt_dragon.glb", // Mint-cream workshop dragon GPT girl, Mixamo rest-matched
  // The computer home's six figures (Tripo, Mixamo skeleton), scaled to 1.45 m in mesh space by tools/fit_figure.py
  home_claude: "models/her/home_claude.glb",
  home_codex: "models/her/home_codex.glb",
  home_codex_dragon: "models/her/home_codex_dragon.glb",
  home_grok: "models/her/home_grok.glb",
  home_grok_blonde: "models/her/home_grok_blonde.glb",
  home_deepseek: "models/her/home_deepseek.glb",
};
export const MODEL = MODELS.her_v2;
export function resolveModelId(id = "") {
  const key = id || new URLSearchParams(window.location.search).get("model") || "her_v2";
  return MODELS[key] ? key : "her_v2";
}
export function resolveModelUrl(id = "") {
  return MODELS[resolveModelId(id)] || MODEL;
}

// Millimeter-calibrated 3D rest-space eye coordinates (glTF +X left, +Y up, +Z front, HEIGHT = 1.45 m)
const EYE_CONFIGS = {
  her_v2: {
    cx: 0.0926, cy: 1.0651, rx: 0.0621, ry: 0.0486, zMin: 0.1540,
    skinColor: new THREE.Color().setRGB(254 / 255, 223 / 255, 208 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(34 / 255, 9 / 255, 9 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(252 / 255, 194 / 255, 179 / 255, THREE.SRGBColorSpace),
    blushY: 1.0166,
    hairGuardKind: 2.0, // warm orange bangs
  },
  gemini_cat: {
    cx: 0.079, cy: 1.064, rx: 0.053, ry: 0.036, zMin: 0.105,
    skinColor: new THREE.Color().setRGB(0.992, 0.892, 0.842, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(0.25, 0.16, 0.27, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(0.99, 0.54, 0.66, THREE.SRGBColorSpace),
    blushY: 1.020,
    hairGuardKind: 1.0, // lavender/blue bangs
  },
  qwen_goth: {
    cx: 0.0932, cy: 1.0420, rx: 0.0680, ry: 0.0440, zMin: 0.0725,
    skinColor: new THREE.Color().setRGB(253 / 255, 226 / 255, 219 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(18 / 255, 14 / 255, 24 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(253 / 255, 180 / 255, 192 / 255, THREE.SRGBColorSpace),
    blushY: 0.9920,
    hairGuardKind: 3.0, // creamy platinum-blonde bangs
  },
  deepseek_whale: {
    cx: 0.08708, cy: 1.08121, rx: 0.05461, ry: 0.04704, zMin: 0.09400,
    skinColor: new THREE.Color().setRGB(254 / 255, 236 / 255, 226 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(33 / 255, 23 / 255, 53 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(249 / 255, 191 / 255, 187 / 255, THREE.SRGBColorSpace),
    blushY: 1.03298,
    hairGuardKind: 4.0, // deep cobalt-blue bangs
  },
  gpt_dragon: {
    cx: 0.09405, cy: 1.03550, rx: 0.05880, ry: 0.05300, zMin: 0.09900,
    skinColor: new THREE.Color().setRGB(253 / 255, 229 / 255, 221 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(49 / 255, 18 / 255, 15 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(252 / 255, 183 / 255, 178 / 255, THREE.SRGBColorSpace),
    blushY: 0.99125,
    hairGuardKind: 3.0, // creamy ivory bangs
  },
  // The computer home's six figures, read off front views of the scaled files (2026-12-11, scratch probe page):
  // the ellipse is the whole drawn eye with its lash wing, times about 1.2, as for her_v2; zMin is the face's front
  // surface at the eye less 3.5 cm. mx: where the two eyes are centred left-right, for a head that rests turned.
  home_claude: {
    cx: 0.0906, cy: 1.066, rx: 0.058, ry: 0.041, zMin: 0.180,
    skinColor: new THREE.Color().setRGB(247 / 255, 218 / 255, 200 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(52 / 255, 26 / 255, 18 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(247 / 255, 179 / 255, 162 / 255, THREE.SRGBColorSpace),
    blushY: 1.020,
    hairGuardKind: 2.0, // orange bangs, like her_v2
  },
  home_codex: {
    cx: 0.098, cy: 1.009, rx: 0.056, ry: 0.041, zMin: 0.152,
    skinColor: new THREE.Color().setRGB(252 / 255, 218 / 255, 198 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(33 / 255, 22 / 255, 20 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(252 / 255, 179 / 255, 160 / 255, THREE.SRGBColorSpace),
    blushY: 0.963,
    hairGuardKind: 5.0, // near-black bangs falling past the inner corners
  },
  home_codex_dragon: {
    cx: 0.083, cy: 1.030, rx: 0.055, ry: 0.043, zMin: 0.223, mx: 0.006,
    skinColor: new THREE.Color().setRGB(251 / 255, 226 / 255, 221 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(56 / 255, 40 / 255, 82 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(251 / 255, 185 / 255, 179 / 255, THREE.SRGBColorSpace),
    blushY: 0.984,
    hairGuardKind: 6.0, // pale lavender bangs
  },
  home_grok: {
    cx: 0.089, cy: 1.044, rx: 0.055, ry: 0.040, zMin: 0.155,
    skinColor: new THREE.Color().setRGB(244 / 255, 215 / 255, 203 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(47 / 255, 29 / 255, 29 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(244 / 255, 176 / 255, 164 / 255, THREE.SRGBColorSpace),
    blushY: 0.998,
    hairGuardKind: 0.0, // silver bangs stay above the lashes
  },
  home_grok_blonde: {
    cx: 0.0955, cy: 1.047, rx: 0.070, ry: 0.042, zMin: 0.112, mx: 0.0175,
    skinColor: new THREE.Color().setRGB(251 / 255, 224 / 255, 218 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(62 / 255, 33 / 255, 57 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(251 / 255, 184 / 255, 177 / 255, THREE.SRGBColorSpace),
    blushY: 1.001,
    hairGuardKind: 3.0, // creamy blonde bangs
  },
  home_deepseek: {
    cx: 0.089, cy: 1.028, rx: 0.058, ry: 0.040, zMin: 0.1665,
    skinColor: new THREE.Color().setRGB(246 / 255, 217 / 255, 210 / 255, THREE.SRGBColorSpace),
    lashColor: new THREE.Color().setRGB(36 / 255, 38 / 255, 61 / 255, THREE.SRGBColorSpace),
    blushColor: new THREE.Color().setRGB(246 / 255, 178 / 255, 170 / 255, THREE.SRGBColorSpace),
    blushY: 0.982,
    hairGuardKind: 6.0, // pale ice-blue bangs
  },
};

function makeEyeUniforms(modelId) {
  const cfg = EYE_CONFIGS[modelId] || EYE_CONFIGS.her_v2;
  return {
    uBlink: { value: 0.0 },      // 0 = open, 0.48 = sleepy half-lid, 1 = fully closed
    uHappyEyes: { value: 0.0 },  // 0 = calm curved blink (◡ ◡), 1 = joyful smile eyes (^ ^)
    uBlush: { value: 0.0 },      // 0..1 extra rosy cheek blush
    uEyeCenter: { value: new THREE.Vector2(cfg.cx, cfg.cy) },
    uEyeMidX: { value: cfg.mx || 0 },
    uEyeRadius: { value: new THREE.Vector2(cfg.rx, cfg.ry) },
    uEyeZMin: { value: cfg.zMin },
    uSkinColor: { value: cfg.skinColor.clone() },
    uLashColor: { value: cfg.lashColor.clone() },
    uBlushColor: { value: cfg.blushColor.clone() },
    uBlushY: { value: cfg.blushY },
    uHairGuard: { value: cfg.hairGuardKind },
  };
}

/**
 * Injects real-time eyelid blinking, sleepy half-lid, happy (^ ^) smiling eyes & cheek blush
 * directly in rest-pose 3D head coordinates (100% locked to face during any animation, works
 * identically in both figurine PBR and hand-drawn crayon styles with zero UV-seam issues).
 */
function injectEyeBlinkShader(shader, eyeUniforms) {
  Object.assign(shader.uniforms, eyeUniforms);
  shader.vertexShader = shader.vertexShader
    .replace("#include <common>", "#include <common>\nvarying vec3 vEyeObjPos;")
    .replace("#include <begin_vertex>", "#include <begin_vertex>\nvEyeObjPos = position;");

  shader.fragmentShader = shader.fragmentShader
    .replace(
      "#include <common>",
      `#include <common>
uniform float uBlink;
uniform float uHappyEyes;
uniform float uBlush;
uniform vec2 uEyeCenter;
uniform float uEyeMidX;
uniform vec2 uEyeRadius;
uniform float uEyeZMin;
uniform vec3 uSkinColor;
uniform vec3 uLashColor;
uniform vec3 uBlushColor;
uniform float uBlushY;
uniform float uHairGuard;
varying vec3 vEyeObjPos;`,
    )
    .replace(
      "#include <map_fragment>",
      `#include <map_fragment>
if (vEyeObjPos.z > uEyeZMin && abs(vEyeObjPos.x - uEyeMidX) < 0.195 && vEyeObjPos.y > 0.92 && vEyeObjPos.y < 1.165) {
  float ax = abs(vEyeObjPos.x - uEyeMidX);
  float ex = (ax - uEyeCenter.x) / uEyeRadius.x;
  float ey = (vEyeObjPos.y - uEyeCenter.y) / uEyeRadius.y;

  // Protect bangs strands overlapping upper inner eye corner (and Claude's outer orange side-locks) so hair stays crisp in front of eyelids
  bool isBang = false;
  bool inHairZone = (ey > 0.15) || (uHairGuard >= 1.5 && uHairGuard < 2.5 && ex > 0.42);
  if (inHairZone) {
    float bangLum = dot(diffuseColor.rgb, vec3(0.299, 0.587, 0.114));
    if (uHairGuard < 0.5) {
      // 0.0: no bangs reach the eyes (home_grok)
      isBang = false;
    } else if (uHairGuard < 1.5) {
      // 1.0: Lavender-blue bangs on gemini_cat
      isBang = (diffuseColor.b > diffuseColor.r + 0.045) && (bangLum > 0.24);
    } else if (uHairGuard < 2.5) {
      // 2.0: Warm orange bangs on claude (her_v2)
      isBang = (diffuseColor.r > 0.36) && (diffuseColor.r > diffuseColor.b * 2.3) && (diffuseColor.g < 0.38);
    } else if (uHairGuard < 3.5) {
      // 3.0: Creamy platinum-blonde / ivory bangs on qwen_goth & gpt_dragon (warmer g-b than rosy skin)
      isBang = (ey > 0.26) && (bangLum > 0.56) && ((diffuseColor.g - diffuseColor.b) > 0.085);
    } else if (uHairGuard < 4.5) {
      // 4.0: Deep cobalt-blue bangs on deepseek_whale
      isBang = (ey > 0.20) && (diffuseColor.b > diffuseColor.r + 0.14) && (diffuseColor.b > 0.18) && (diffuseColor.g < 0.34);
    } else if (uHairGuard < 5.5) {
      // 5.0: Near-black strands past the inner corners (home_codex); only on the inner side, where the drawn lash isn't
      isBang = (ex < -0.35) && (bangLum < 0.06);
    } else {
      // 6.0: Pale tinted bangs, lavender or ice blue (home_codex_dragon, home_deepseek): light and clearly bluer than
      // skin, which the darker iris never is
      isBang = (ey > 0.20) && (bangLum > 0.45) && (diffuseColor.b > diffuseColor.r + 0.10);
    }
  }

  float blinkAmt = clamp(uBlink, 0.0, 1.0);
  float happyAmt = clamp(uHappyEyes, 0.0, 1.0);

  if (!isBang && (blinkAmt > 0.01 || happyAmt > 0.01)) {
    float eDist = length(vec2(ex * 0.94, ey * 0.96));
    float eyeMask = 1.0 - smoothstep(0.84, 1.06, eDist);
    // Horizontal lash span taper (tapers smoothly at inner & outer eye corners)
    float spanMask = 1.0 - smoothstep(0.74, 0.98, abs(ex));

    // Normal blink sweeps upper eyelid cleanly from top (+1.08) down to curved resting lash (◡ ◡),
    // while a gentle lower eyelid meets it during the final 30% of closure so ZERO iris peeks below!
    float calmClosedY = -0.36 + 0.25 * (ex * ex);
    float calmLidY = mix(1.08, calmClosedY, blinkAmt);
    float lidCurve = mix(0.08 * (1.0 - ex * ex), 0.0, blinkAmt);
    float normLidY = calmLidY + lidCurve;
    float lowerMeet = smoothstep(0.68, 0.96, blinkAmt);
    float lowerLidY = mix(-1.12, calmClosedY + 0.04, lowerMeet);

    // Happy smiling eye (^ ^): arches playfully upward in the middle!
    float happyArcY = 0.18 - 0.58 * (ex * ex);
    float happyBlend = happyAmt * smoothstep(0.25, 0.85, max(blinkAmt, happyAmt));

    float activeLidY = mix(normLidY, happyArcY, happyBlend);
    // Cover above upper eyelid + below rising lower eyelid (or entire eye socket for happy ^ ^ smile!)
    float upperCover = smoothstep(activeLidY - 0.08, activeLidY + 0.09, ey);
    float lowerCover = (1.0 - smoothstep(lowerLidY - 0.08, lowerLidY + 0.08, ey)) * lowerMeet;
    float lidCover = max(max(upperCover, lowerCover), happyBlend);

    // Subtle warm upper-lid crease shadow just above the moving lash
    float crease = smoothstep(0.24, 0.04, abs(ey - (activeLidY + 0.20))) * spanMask * 0.12 * (1.0 - happyBlend);
    vec3 lidSkin = mix(uSkinColor, uSkinColor * vec3(0.92, 0.85, 0.84), crease);

    // Crisp anime curved lash line along activeLidY (slightly thicker in center, gently tapered at tips)
    float lashHalfThick = mix(0.145, 0.165, happyBlend) * (0.55 + 0.55 * spanMask);
    float lashLine = (1.0 - smoothstep(lashHalfThick * 0.55, lashHalfThick, abs(ey - activeLidY))) * spanMask;
    // Fade lash visibility softly as blink begins from 0
    float lashVis = smoothstep(0.04, 0.22, max(blinkAmt, happyBlend));

    float coverAlpha = eyeMask * lidCover * smoothstep(0.02, 0.15, max(blinkAmt, happyBlend));
    diffuseColor.rgb = mix(diffuseColor.rgb, lidSkin, coverAlpha);
    diffuseColor.rgb = mix(diffuseColor.rgb, uLashColor, eyeMask * lashLine * lashVis);
  }

  // Optional soft rosy cheek blush (appears gently during happy ^ ^ smile or shy mood)
  float blushStrength = clamp(max(uBlush, uHappyEyes * 0.68), 0.0, 1.0);
  if (!isBang && blushStrength > 0.01) {
    vec2 bPos = vec2((ax - (uEyeCenter.x + 0.008)) / 0.042, (vEyeObjPos.y - uBlushY) / 0.020);
    float bMask = (1.0 - smoothstep(0.25, 1.0, length(bPos))) * blushStrength * 0.28;
    diffuseColor.rgb = mix(diffuseColor.rgb, uBlushColor, bMask);
  }
}`,
    );
}

export const ACTIONS = [
  "models/her/actions.glb",
  "models/her/actions_more.glb",
  "models/her/actions_lively.glb",
  // The rest of the computer home's actions (tools/pick_clips.py from its batches): bowing, crying, calling,
  // gaming, digging, casting a spell…, and crouching to pet, feed and play with something on the ground.
  "models/her/actions_home.glb",
  "models/her/actions_crouch.glb",
  // Made for the new model by Codex in Blender (art_tmp/her_v2/anims): clinging to the screen edge while dragged
  // (_l: the other way), popping up from the bottom edge, knocking on the glass, gripping a side edge (_r: right).
  "models/her/v2/cling_drag.glb",
  "models/her/v2/cling_drag_l.glb",
  "models/her/v2/pop_out.glb",
  "models/her/v2/knock_screen.glb",
  "models/her/v2/edge_peek.glb",
  "models/her/v2/edge_peek_r.glb",
  "models/her/v2/slide.glb",
  "models/her/v2/slide_l.glb",
  "models/her/v2/stretch_yawn.glb",
  "models/her/v2/island_hang.glb",
  // Brand-new Codex Q-version core loops & expressive reactions (override old generic Mixamo clips!)
  "models/her/v2/chibi_core.glb",
  "models/her/v2/chibi_expr.glb",
  "models/her/v2/quiet_companion.glb",
  "models/her/v2/fishing.glb",
];

// Short pieces cut out of the long clips (name: [clip, from s, to s]). A 12–18 s clip played whole as a reaction
// makes her slow to answer; these start where the clip is nearly still and end once the gesture has settled
// (picked from each clip's motion over time, tools: scratchpad clipenergy.py, 2026-12-04).
export const CUTS = {
  relax_shift: ["standing_relax", 3.5, 8.0],
  relax_shift2: ["standing_relax", 13.0, 17.0],
  look_a: ["look_around", 0, 4.0],
  look_b: ["look_around", 6.5, 10.5],
  cheer_short: ["cheer", 4.0, 7.5],
  cheer_jump: ["cheer", 8.5, 12.1],
  sing_short: ["sing_01", 2.0, 6.0],
  sing_short2: ["sing_02", 1.0, 5.0],
  stretch_a: ["warm_up", 0.5, 3.5],
  stretch_b: ["warm_up", 5.0, 9.0],
  stretch_c: ["warm_up", 9.5, 13.5],
  clap_short: ["clap", 0, 3.5],
  laugh_short: ["laugh_01", 0, 3.5],
  laugh_short2: ["laugh_02", 0, 4.0],
  heart_short: ["heart_pose", 0, 3.5],
  complain_short: ["complain_01", 0, 4.5],
  // From the computer home's long clips (motion per half second, 2026-12-11): where each gets going and settles
  sing_short3: ["sing_03", 3.0, 7.5],
  sing_short4: ["sing_04", 3.0, 7.5],
  call_short: ["make_a_call_02", 0, 5.0],
  call_short2: ["make_a_call_01", 0, 5.0],
  game_short: ["play_video_game", 1.0, 5.5],
  game_short2: ["play_video_game", 12.0, 15.5],
  greet_short3: ["greet_03", 3.0, 7.5],
  complain_short2: ["complain_02", 0, 4.5],
  cry_short: ["cry", 0, 4.5],
};

// Only true resting poses may loop; every expressive action clip plays cleanly ONCE so nothing snaps/loops awkwardly!
const LOOPABLE_CLIPS = new Set([
  "idle", "walk", "sit", "crouch_idle",
  "cling_drag", "cling_drag_l", "edge_peek", "edge_peek_r",
  "slide", "slide_l", "island_hang",
  "quiet_read", "quiet_daydream", "quiet_music", "quiet_watch", "quiet_work", "quiet_nap",
  "fish_idle", "fish_reel",
]);

const loader = new GLTFLoader();
const isHips = (o) => /Hips$/.test(o.name);

const _clipCache = new Map();
async function clipsFrom(url) {
  if (_clipCache.has(url)) return _clipCache.get(url);
  const p = (async () => {
    try {
      const g = await loader.loadAsync(url);
      let hips = null;
      g.scene.traverse((o) => { if (!hips && isHips(o)) hips = o; });
      for (const clip of g.animations) clip.restHips = hips ? hips.position.y : 1;
      return g.animations;
    } catch {
      return [];
    }
  })();
  _clipCache.set(url, p);
  return p;
}

const KEEP_HIP_OFFSET_CLIPS = new Set([
  "edge_peek", "edge_peek_r", "cling_drag", "cling_drag_l",
  "slide", "slide_l", "island_hang", "pop_out",
]);

// Some clips (the v2 set) only key Index1-3 / Thumb1-2. On a body with full finger chains, derive the
// missing Middle/Ring/Pinky and Thumb3 tracks from the index (thumb) curl, applied on each finger's own rest pose.
const FINGER_COPIES = [
  ["Index", "Middle", [1, 2, 3]],
  ["Index", "Ring", [1, 2, 3]],
  ["Index", "Pinky", [1, 2, 3]],
];
function fillFingerTracks(tracks, restQ) {
  if (!restQ) return tracks;
  const byName = new Map(tracks.map((t) => [t.name, t]));
  const out = [...tracks];
  const qa = new THREE.Quaternion(), qr = new THREE.Quaternion(), qd = new THREE.Quaternion();
  const c = new THREE.Quaternion(), cInv = new THREE.Quaternion();
  const derive = (srcName, dstName, srcBone, dstBone) => {
    const src = byName.get(srcName);
    const rsEntry = restQ.get(srcBone), rdEntry = restQ.get(dstBone);
    if (!src || !rsEntry || !rdEntry || byName.has(dstName)) return;
    const rs = rsEntry.local || rsEntry;
    const rd = rdEntry.local || rdEntry;
    const ws = rsEntry.world;
    const wd = rdEntry.world;
    // Basis-conjugate into destination bone's rest frame (C = W_dst^-1 * W_src) so fingers with different
    // bone-roll angles (e.g. RightRing +70° / RightPinky +92° vs RightIndex) curl cleanly toward the palm
    // instead of twisting sideways!
    const useBasis = Boolean(ws && wd);
    if (useBasis) {
      c.copy(wd).invert().multiply(ws).normalize();
      cInv.copy(c).invert();
    }
    const v = new Float32Array(src.values.length);
    const rsInv = rs.clone().invert();
    for (let i = 0; i < v.length; i += 4) {
      qa.fromArray(src.values, i);
      qd.copy(rsInv).multiply(qa); // local delta of the source finger from its rest
      if (useBasis) qd.premultiply(c).multiply(cInv);
      qr.copy(rd).multiply(qd).normalize();
      qr.toArray(v, i);
    }
    const t = new THREE.QuaternionKeyframeTrack(dstName, Array.from(src.times), Array.from(v));
    out.push(t);
    byName.set(dstName, t);
  };
  for (const t of tracks) {
    const m = /^(.*)(Left|Right)Hand(Index|Thumb)(\d)\.quaternion$/.exec(t.name);
    if (!m) continue;
    const [, pre, side, finger, n] = m;
    const bone = (f, i) => `${pre}${side}Hand${f}${i}`;
    if (finger === "Index") {
      for (const [, dst, idx] of FINGER_COPIES) {
        if (idx.includes(+n)) derive(t.name, `${bone(dst, n)}.quaternion`, bone("Index", n), bone(dst, n));
      }
    } else if (n === "2") {
      derive(t.name, `${bone("Thumb", 3)}.quaternion`, bone("Thumb", 2), bone("Thumb", 3));
    }
  }
  return out;
}

function fit(clip, hipsName, restHips, restQ = null) {
  const k = restHips / clip.restHips;
  const keepOffset = KEEP_HIP_OFFSET_CLIPS.has(clip.name);
  const tracks = clip.tracks.flatMap((t) => {
    const [bone, prop] = t.name.split(".");
    if (prop === "quaternion") return [t];
    if (prop !== "position" || bone !== hipsName) return [];
    const c = t.clone(), v = c.values, n = c.times.length, span = c.times[n - 1] - c.times[0];
    const x0 = v[0], z0 = v[2];
    if (n > 1 && span > 0) {
      const dx = v[3 * (n - 1)] - x0, dz = v[3 * (n - 1) + 2] - z0;
      for (let i = 0; i < n; i++) {
        const f = (c.times[i] - c.times[0]) / span;
        v[3 * i] -= dx * f;
        v[3 * i + 2] -= dz * f;
      }
    }
    if (!keepOffset) {
      // Recenter starting horizontal offset & softly damp extreme lateral/forward excursions so standing clips never slice out of frame!
      const maxHoriz = 0.11 / Math.max(0.01, k);
      for (let i = 0; i < n; i++) {
        const rx = v[3 * i] - x0;
        const rz = v[3 * i + 2] - z0;
        v[3 * i] = Math.max(-maxHoriz, Math.min(maxHoriz, rx * 0.65));
        v[3 * i + 2] = Math.max(-maxHoriz, Math.min(maxHoriz, rz * 0.65));
      }
    }
    for (let i = 0; i < v.length; i++) v[i] *= k;
    return [c];
  });
  return new THREE.AnimationClip(clip.name, clip.duration, fillFingerTracks(tracks, restQ));
}

const _e = new THREE.Euler();
const _tq = new THREE.Quaternion();

// Shared 100% vector-drawn glowing pastel musical note textures (zero font dependency on any Android ROM!)
let _noteTextures = null;
function drawSingleNote(g, fill, glow) {
  g.save();
  g.lineCap = "round";
  g.lineJoin = "round";
  // White outer halo stroke
  const drawShape = () => {
    g.beginPath();
    g.ellipse(46, 86, 17, 13, -0.32, 0, Math.PI * 2);
    g.moveTo(60, 82);
    g.lineTo(60, 24);
    g.bezierCurveTo(76, 28, 92, 36, 88, 56);
    g.bezierCurveTo(83, 44, 72, 40, 60, 42);
  };
  g.shadowColor = glow;
  g.shadowBlur = 16;
  g.strokeStyle = "#fffdf8";
  g.lineWidth = 14;
  drawShape();
  g.stroke();
  g.shadowBlur = 0;
  g.fillStyle = fill;
  g.strokeStyle = fill;
  g.lineWidth = 8.5;
  g.beginPath();
  g.ellipse(46, 86, 17, 13, -0.32, 0, Math.PI * 2);
  g.fill();
  g.beginPath();
  g.moveTo(60, 82);
  g.lineTo(60, 24);
  g.stroke();
  g.beginPath();
  g.moveTo(57, 21);
  g.bezierCurveTo(78, 26, 94, 38, 88, 59);
  g.bezierCurveTo(82, 46, 72, 40, 57, 41);
  g.closePath();
  g.fill();
  g.restore();
}

function drawDoubleNote(g, fill, glow) {
  g.save();
  g.lineCap = "round";
  g.lineJoin = "round";
  // White glow outline first
  g.shadowColor = glow;
  g.shadowBlur = 16;
  g.strokeStyle = "#fffdf8";
  g.lineWidth = 14;
  g.beginPath();
  g.ellipse(33, 88, 14, 11, -0.32, 0, Math.PI * 2);
  g.moveTo(45, 84); g.lineTo(45, 31); g.lineTo(92, 21); g.lineTo(92, 74);
  g.moveTo(94, 78);
  g.ellipse(80, 78, 14, 11, -0.32, 0, Math.PI * 2);
  g.stroke();
  g.shadowBlur = 0;
  g.fillStyle = fill;
  g.strokeStyle = fill;
  // Two stems
  g.lineWidth = 8;
  g.beginPath();
  g.moveTo(45, 84); g.lineTo(45, 30);
  g.moveTo(92, 74); g.lineTo(92, 20);
  g.stroke();
  // Thick tilted top beam
  g.lineWidth = 12;
  g.beginPath();
  g.moveTo(43, 30); g.lineTo(94, 20);
  g.stroke();
  // Two tilted noteheads
  g.beginPath();
  g.ellipse(33, 88, 14.5, 11, -0.32, 0, Math.PI * 2);
  g.fill();
  g.beginPath();
  g.ellipse(80, 78, 14.5, 11, -0.32, 0, Math.PI * 2);
  g.fill();
  g.restore();
}

function getMusicNoteTextures() {
  if (_noteTextures) return _noteTextures;
  const specs = [
    { kind: "double", fill: "#ff6d9a", glow: "rgba(255,109,154,0.75)" },
    { kind: "single", fill: "#ffad33", glow: "rgba(255,173,51,0.75)" },
    { kind: "double", fill: "#5caeff", glow: "rgba(92,174,255,0.75)" },
    { kind: "single", fill: "#b280ff", glow: "rgba(178,128,255,0.75)" },
  ];
  _noteTextures = specs.map(({ kind, fill, glow }) => {
    const c = Object.assign(document.createElement("canvas"), { width: 128, height: 128 });
    const g = c.getContext("2d");
    g.clearRect(0, 0, 128, 128);
    if (kind === "double") drawDoubleNote(g, fill, glow);
    else drawSingleNote(g, fill, glow);
    const tex = new THREE.CanvasTexture(c);
    tex.colorSpace = THREE.SRGBColorSpace;
    tex.needsUpdate = true;
    return tex;
  });
  return _noteTextures;
}

export class Her {
  static async load({ shadows = false, model = "", style = "", accessories = null } = {}) {
    const modelId = resolveModelId(model);
    const renderStyle = resolveRenderStyle(style);
    const accList = Array.isArray(accessories) ? accessories : resolveAccessoriesParam();
    const url = MODELS[modelId] || MODEL;
    const loadBody = loader.loadAsync(url).catch((err) => {
      if (url === MODEL) throw err;
      return loader.loadAsync(MODEL);
    });
    const [g, ...batches] = await Promise.all([loadBody, ...ACTIONS.map(clipsFrom)]);
    return new Her(g.scene, batches.flat(), shadows, { modelId, renderStyle, accessories: accList });
  }

  constructor(body, clips, shadows, { modelId = "her_v2", renderStyle = "figurine", accessories = [] } = {}) {
    this.root = new THREE.Group();
    this.body = body;
    this.modelId = modelId;
    this.renderStyle = renderStyle;
    this.bones = {};
    this.tailBones = [];
    this.hairBones = {};
    this.ahogeBone = null;
    this.earBones = {};
    this._styleUniforms = null;
    this._eyeUniforms = makeEyeUniforms(modelId);
    const tailMap = {};
    const meshes = [];
    body.traverse((o) => {
      if (o.isMesh) {
        o.castShadow = shadows;
        o.frustumCulled = false;
        meshes.push(o);
      }
      if (isHips(o) && !this.hips) this.hips = o;
      if (/Head$/.test(o.name) && !this.headBone) this.headBone = o;
      if (/Neck$/.test(o.name)) this.bones.neck = o;
      if (/Spine$/.test(o.name)) this.bones.spine = o;
      if (/Spine1$/.test(o.name)) this.bones.spine1 = o;
      if (/Spine2$/.test(o.name)) this.bones.spine2 = o;
      if (/LeftArm$/.test(o.name)) this.bones.leftArm = o;
      if (/RightArm$/.test(o.name)) this.bones.rightArm = o;
      if (/LeftForeArm$/.test(o.name)) this.bones.leftForeArm = o;
      if (/RightForeArm$/.test(o.name)) this.bones.rightForeArm = o;
      if (/LeftHand$/.test(o.name)) this.bones.leftHand = o;
      if (/RightHand$/.test(o.name)) this.bones.rightHand = o;
      if (/LeftUpLeg$/.test(o.name)) this.bones.leftUpLeg = o;
      if (/RightUpLeg$/.test(o.name)) this.bones.rightUpLeg = o;
      if (/LeftLeg$/.test(o.name)) this.bones.leftLeg = o;
      if (/RightLeg$/.test(o.name)) this.bones.rightLeg = o;
      if (/^Tail[1-4]$/.test(o.name)) tailMap[o.name] = o;
      if (/^Hair[LRB][12]$/.test(o.name)) this.hairBones[o.name] = o;
      if (o.name === "Ahoge") this.ahogeBone = o;
      if (o.name === "EarL") this.earBones.L = o;
      if (o.name === "EarR") this.earBones.R = o;
    });
    for (const k of ["Tail1", "Tail2", "Tail3", "Tail4"]) {
      if (tailMap[k]) this.tailBones.push(tailMap[k]);
    }
    this._tailTime = Math.random() * 10;
    this._lifeTime = Math.random() * 10;
    // Secondary spring-pendulum physics for flowing wavy hair & bouncy ahoge
    this._hairSpring = { x: 0, z: 0, vx: 0, vz: 0 };
    this._ahogeSpring = { x: 0, z: 0, vx: 0, vz: 0 };
    this._prevHead = { yaw: 0, pitch: 0, roll: 0 };
    // Natural rhythmic eye-blink + happy/sleepy expression state
    this._blinkState = {
      timer: 1.2 + Math.random() * 2.4,
      phase: -1, // <0 waiting, >=0 active blink elapsed sec
      doubleLeft: 0,
      closedVal: 0,
      happyVal: 0,
      blushVal: 0,
      sleepyVal: 0,
      manualBlink: -1, // >=0 overrides auto blink (used for deterministic previews)
      happyBoostUntil: 0,
      shyHideUntil: 0,
    };
    this._earTwitch = { timer: 3.5 + Math.random() * 4.5, phase: -1, side: 1 };

    const size = new THREE.Box3().setFromObject(body).getSize(new THREE.Vector3());
    body.scale.setScalar(HEIGHT / (size.y || 1));
    const styled = applyCharacterStyle(meshes, modelId, renderStyle, this._eyeUniforms, injectEyeBlinkShader);
    this._styleUniforms = styled.uniforms;
    this.body = body;
    this.root.add(body);
    this._setupAccessoryMounts();
    this._accessoryNodes = new Map();
    this._handPropsVisible = true;
    this._cleanBroom = null;
    this._cleanBroomActive = false;
    this._napBlanket = null;
    this._napBlanketVisible = false;
    this._quietScene = "";
    this._quietProp = null;
    this._quietPropScene = "";
    this._quietPropGroup = new THREE.Group();
    this._quietPropGroup.name = "NooklingQuietProps";
    this.root.add(this._quietPropGroup);
    this._fishingRod = null;
    this._fishingPhase = "";
    this._caughtFish = null;
    this._orbitFishGroup = new THREE.Group();
    this._orbitFishGroup.name = "NooklingOrbitFish";
    this.root.add(this._orbitFishGroup);
    this._orbitFishEntries = [];
    this._musicNotesGroup = new THREE.Group();
    this._musicNotesGroup.name = "NooklingMusicNotes";
    this.root.add(this._musicNotesGroup);
    this._musicNotes = [];
    this._musicNoteSpawnAcc = 0.25;
    this._musicNoteSide = 1;
    this.setAccessories(accessories);
    this.mixer = new THREE.AnimationMixer(body);
    this.actions = {};
    const fitted = {};
    // Rest local & world rotations of full finger chains (only bodies that have Middle/Ring/Pinky bones get derived tracks)
    body.updateMatrixWorld(true);
    let fingerRest = null;
    body.traverse((o) => {
      if (o.isBone && /Hand(Index|Middle|Ring|Pinky|Thumb)\d$/.test(o.name)) {
        if (!fingerRest) fingerRest = new Map();
        fingerRest.set(o.name, {
          local: o.quaternion.clone(),
          world: o.getWorldQuaternion(new THREE.Quaternion()),
        });
      }
    });
    if (fingerRest && ![...fingerRest.keys()].some((n) => /HandMiddle1$/.test(n))) fingerRest = null;
    // Forearm twist helpers (rig v4 bodies): a bone at the wrist that no clip animates. update() turns it by half of the
    // hand's twist about the forearm, so a turned wrist spreads over two skin bands instead of wringing one.
    this._twists = [];
    body.traverse((o) => {
      if (!o.isBone || !/(Left|Right)ForeArmTwist$/.test(o.name) || !o.parent) return;
      const hand = o.parent.children.find((c) => c.isBone && /(Left|Right)Hand$/.test(c.name));
      if (!hand || hand.position.lengthSq() < 1e-10) return;
      this._twists.push({ bone: o, hand, axis: hand.position.clone().normalize(), restInv: hand.quaternion.clone().invert(), ang: 0, cur: 0 });
    });
    for (const clip of clips) {
      fitted[clip.name] = fit(clip, this.hips.name, this.hips.position.y, fingerRest);
      this.actions[clip.name] = this.mixer.clipAction(fitted[clip.name]);
    }
    for (const [name, [from, a, b]] of Object.entries(CUTS)) {
      const whole = fitted[from];
      if (!whole || this.actions[name]) continue;
      const piece = THREE.AnimationUtils.subclip(whole, name, Math.round(a * 30), Math.round(Math.min(b, whole.duration) * 30), 30);
      if (piece.duration > 0.3) this.actions[name] = this.mixer.clipAction(piece);
    }
    this.current = null;
    this.onceDone = null;
    this.mixer.addEventListener("finished", (e) => {
      if (e.action !== this.current) return;
      const done = this.onceDone;
      this.onceDone = null;
      done?.(true);
    });
    this.sitHips = this.measure("sit");

    // Procedural bone overlay state (always undone before mixer.update so zero drift/accumulation)
    this.overlay = {
      headYaw: 0, headPitch: 0, headRoll: 0,
      spineLean: 0, spinePitch: 0, spineYaw: 0, armGrip: "",
      dangle: 0, // 0..1 while grabbed in mid-air
      dragDir: 0, // -1 (dragging left) .. +1 (dragging right)
      kickPhase: 0, // gentle kicking phase while dangling
      tiltBalance: 0, // -1 (phone tilted left) .. +1 (phone tilted right) balance arms/stance
      tiltWall: 0, // 0..1 bracing against downhill screen border while phone is tilted
      skateDir: 0, // -1 (gliding left) .. +1 (gliding right) ice-skating direction
      skateAmt: 0, // 0..1 ice-skating glide pose blend
      skatePhase: 0, // gentle buoyant skate rhythm phase
      musicGroove: 0, // 0..1 rhythmic whole-body beat dance + floating 3D musical notes
      broomSweep: 0, // 0..1 energetic left-right magic broom sweeping animation
      quietScene: "", // "" | "reading" | "daydream" | "music_swing" | "watch_video" | "work_desk" | "night_nap"
      glassInteract: "", // "" | "palm_press" | "high_five" | "hold_hand" | "lean" | "gaze"
      glassPulse: 0, // 0..1 palm contact warmth pulse
      tailSpeed: 1.0, // optional mood/activity multiplier for articulated cat tail
      tailAmp: 1.0,
      moveX: 0, // -1..+1 horizontal movement / wind inertia for flowing hair
      moveY: 0, // -1..+1 vertical impulse (jump/land/fall) for hair & ahoge bounce
      eyeMode: "auto", // "auto" | "happy" | "alert" | "sleepy" | "closed" | "shy"
    };
    this._ov = {
      headYaw: 0, headPitch: 0, headRoll: 0,
      spineLean: 0, spinePitch: 0, spineYaw: 0, gripL: 0, gripR: 0,
      dangle: 0, dragDir: 0,
      tiltBalance: 0, tiltWall: 0,
      skateDir: 0, skateAmt: 0,
      musicGroove: 0,
      broomSweep: 0,
      quietBlend: 0,
      glassBlend: 0,
    };
    this._applied = new Map();
  }

  _setupAccessoryMounts() {
    this.headMount = null;
    this.handMount = null;
    this.rightHandMount = null;
    this.neckMount = null;
    this.root.updateMatrixWorld(true);
    const fit = HEAD_FIT[this.modelId] || HEAD_FIT.her_v2;
    if (this.headBone) {
      const inv = this.headBone.matrixWorld.clone().invert();
      const target = new THREE.Matrix4().makeTranslation(fit.eyeX || 0, fit.eyeY, fit.headCenterZ);
      if (fit.yaw) target.multiply(new THREE.Matrix4().makeRotationY(fit.yaw));
      const local = inv.multiply(target);
      this.headMount = new THREE.Group();
      this.headMount.name = "NooklingHeadMount";
      local.decompose(this.headMount.position, this.headMount.quaternion, this.headMount.scale);
      this.headBone.add(this.headMount);
    }
    const neckAnchor = this.bones.neck || this.bones.spine2 || this.headBone;
    if (neckAnchor) {
      const wp = new THREE.Vector3();
      neckAnchor.getWorldPosition(wp);
      const inv = neckAnchor.matrixWorld.clone().invert();
      const collarY = Math.max(wp.y + 0.055, fit.eyeY - 0.195);
      const target = new THREE.Matrix4().makeTranslation(0, collarY, fit.headCenterZ + 0.014);
      const local = inv.multiply(target);
      this.neckMount = new THREE.Group();
      this.neckMount.name = "NooklingNeckMount";
      local.decompose(this.neckMount.position, this.neckMount.quaternion, this.neckMount.scale);
      neckAnchor.add(this.neckMount);
    }
    const lh = this.bones.leftHand || this.bones.rightHand;
    if (lh) {
      const wp = new THREE.Vector3();
      lh.getWorldPosition(wp);
      const inv = lh.matrixWorld.clone().invert();
      const target = new THREE.Matrix4().makeTranslation(wp.x, wp.y, wp.z);
      const local = inv.multiply(target);
      this.handMount = new THREE.Group();
      this.handMount.name = "NooklingHandMount";
      local.decompose(this.handMount.position, this.handMount.quaternion, this.handMount.scale);
      lh.add(this.handMount);
    }
    const rh = this.bones.rightHand || this.bones.leftHand;
    if (rh) {
      const wp = new THREE.Vector3();
      rh.getWorldPosition(wp);
      const inv = rh.matrixWorld.clone().invert();
      const target = new THREE.Matrix4().makeTranslation(wp.x, wp.y, wp.z);
      const local = inv.multiply(target);
      this.rightHandMount = new THREE.Group();
      this.rightHandMount.name = "NooklingRightHandMount";
      local.decompose(this.rightHandMount.position, this.rightHandMount.quaternion, this.rightHandMount.scale);
      rh.add(this.rightHandMount);
    }
  }

  setAccessories(ids = []) {
    const clean = (Array.isArray(ids) ? ids : []).filter((id) => Boolean(ACCESSORY_SLOTS[accessoryBaseId(id)]));
    // Keep at most one accessory per slot (head / face / hand / neck)
    const bySlot = new Map();
    for (const id of clean) bySlot.set(ACCESSORY_SLOTS[accessoryBaseId(id)], id);
    const wanted = new Set(bySlot.values());

    // Remove unequipped meshes cleanly
    for (const [id, node] of this._accessoryNodes.entries()) {
      if (!wanted.has(id)) {
        node.removeFromParent();
        disposeGroup(node);
        this._accessoryNodes.delete(id);
      }
    }
    // Build & attach newly equipped meshes
    for (const id of wanted) {
      if (this._accessoryNodes.has(id)) continue;
      const slot = ACCESSORY_SLOTS[accessoryBaseId(id)];
      const mount = slot === "hand" ? this.handMount : (slot === "neck" ? this.neckMount : this.headMount);
      if (!mount) continue;
      const mesh = buildAccessoryMesh(id, this.modelId, this.renderStyle);
      if (!mesh) continue;
      if (slot === "hand") mesh.visible = this._handPropsVisible && !this._cleanBroomActive && !this._quietScene;
      mount.add(mesh);
      this._accessoryNodes.set(id, mesh);
    }
  }

  /** Shows or hides the cozy lap blanket when tucked in during a nap (Module 09). */
  setNapBlanketVisible(yes) {
    const next = Boolean(yes);
    this._napBlanketVisible = next;
    if (next && !this._napBlanket && this._quietPropGroup) {
      this._napBlanket = buildNapBlanket(this.renderStyle);
      this._quietPropGroup.add(this._napBlanket);
    }
    if (this._napBlanket) {
      this._napBlanket.visible = next;
    }
  }

  setHandPropsVisible(yes) {
    const next = Boolean(yes);
    if (next === this._handPropsVisible) return;
    this._handPropsVisible = next;
    for (const [id, node] of this._accessoryNodes.entries()) {
      if (ACCESSORY_SLOTS[id] === "hand") node.visible = next && !this._cleanBroomActive && !this._quietScene;
    }
  }

  /** Shows or hides the temporary 3D magic broom during the 🧹 Background Clean sweep animation. */
  setCleanBroomVisible(yes) {
    const next = Boolean(yes);
    this._cleanBroomActive = next;
    if (next && !this._cleanBroom && this.handMount) {
      this._cleanBroom = buildMagicBroom(this.renderStyle);
      this.handMount.add(this._cleanBroom);
    }
    if (this._cleanBroom) {
      this._cleanBroom.visible = next;
      if (next) this._cleanBroom.userData._uprightInit = false;
    }
    for (const [id, node] of this._accessoryNodes.entries()) {
      if (ACCESSORY_SLOTS[id] === "hand") node.visible = this._handPropsVisible && !next && !this._quietScene;
    }
  }

  /** Mounts or swaps the 3D prop for Quiet Companion scenes ("" hides prop & restores handheld accessories). */
  setQuietScene(sceneId = "") {
    const next = typeof sceneId === "string" ? sceneId.trim() : "";
    this._quietScene = next;
    if (this._quietPropScene !== next) {
      if (this._quietProp) {
        this._quietProp.removeFromParent();
        disposeGroup(this._quietProp);
        this._quietProp = null;
      }
      this._quietPropScene = next;
      if (next && this._quietPropGroup) {
        const built = buildQuietSceneProp(next, this.renderStyle);
        if (built) {
          this._quietPropGroup.add(built);
          this._quietProp = built;
        }
      }
    }
    if (this._quietProp) {
      this._quietProp.visible = Boolean(next);
    }
    for (const [id, node] of this._accessoryNodes.entries()) {
      if (ACCESSORY_SLOTS[accessoryBaseId(id)] === "hand") {
        node.visible = this._handPropsVisible && !this._cleanBroomActive && !this._quietScene && !this._fishingPhase;
      }
    }
  }

  /** Shows/hides the 3D fishing rod (RightHand) and sparkling caught fish (LeftHand) during high-ledge fishing. */
  setFishingState(phase = "", fishSpec = null) {
    const next = typeof phase === "string" ? phase.trim() : "";
    this._fishingPhase = next;
    const rodOn = Boolean(next);
    if (rodOn && !this._fishingRod && this._quietPropGroup) {
      this._fishingRod = buildFishingRod(this.renderStyle);
      // Mounted in character-root space so we position it at exact RightHand grip & orient along Codex's exact (pitch, lean) curves!
      this._quietPropGroup.add(this._fishingRod);
    }
    if (this._fishingRod) {
      this._fishingRod.visible = rodOn;
    }

    // Show sparkling 3D caught fish right above her LeftHand palm during "catch" showcase (exact Codex local grip)!
    if (this._caughtFish) {
      this._caughtFish.removeFromParent();
      disposeGroup(this._caughtFish);
      this._caughtFish = null;
    }
    if (next === "catch" && fishSpec && this._quietPropGroup) {
      const mesh = build3DFishMesh(fishSpec, this.renderStyle, 1.15);
      mesh.rotation.y = Math.PI * 0.45;
      this._quietPropGroup.add(mesh);
      this._caughtFish = mesh;
    }

    for (const [id, node] of this._accessoryNodes.entries()) {
      if (ACCESSORY_SLOTS[accessoryBaseId(id)] === "hand") {
        node.visible = this._handPropsVisible && !this._cleanBroomActive && !this._quietScene && !rodOn;
      }
    }
  }

  /** Returns live world coordinates of her 3D fishing rod tip (for FishingOverlay silk line!). */
  getFishingRodTipWorld() {
    if (this._fishingRod && this._fishingRod.visible && this._fishingRod.userData.tipMarker) {
      this.root.updateMatrixWorld(true);
      return this._fishingRod.userData.tipMarker.getWorldPosition(new THREE.Vector3());
    }
    const v = this.head();
    return v.add(new THREE.Vector3(-0.32, 0.16, 0.35));
  }

  /** Sets 0..3 caught 3D fish that swim gracefully in glowing orbits around her body! */
  setOrbitFish(speciesList = []) {
    for (const entry of this._orbitFishEntries) {
      entry.mesh.removeFromParent();
      disposeGroup(entry.mesh);
    }
    this._orbitFishEntries = [];
    const list = Array.isArray(speciesList) ? speciesList.slice(0, 3) : [];
    for (let i = 0; i < list.length; i++) {
      const sp = list[i];
      if (!sp || !sp.id) continue;
      const mesh = build3DFishMesh(sp, this.renderStyle, 0.80);
      this._orbitFishGroup.add(mesh);
      this._orbitFishEntries.push({
        mesh,
        radius: 0.37 + i * 0.062,
        baseY: 0.56 + i * 0.25,
        speed: (0.72 + i * 0.16) * (i % 2 === 0 ? 1 : -1),
        phase: (i / Math.max(1, list.length)) * Math.PI * 2 + 0.5,
        bobAmp: 0.068 + i * 0.018,
      });
    }
  }

  has(name) {
    return Boolean(this.actions[name]);
  }

  setOverlay(patch) {
    Object.assign(this.overlay, patch);
  }

  triggerBlink() {
    this._blinkState.phase = 0;
  }

  triggerHappyEyes(ms = 2400) {
    this._blinkState.happyBoostUntil = performance.now() + ms;
    this.triggerEarTwitch();
  }

  triggerShyHide(ms = 2400) {
    this._blinkState.shyHideUntil = performance.now() + ms;
    this.triggerEarTwitch();
  }

  triggerEarTwitch(side = Math.random() < 0.5 ? 1 : -1) {
    this._earTwitch.phase = 0;
    this._earTwitch.side = side;
    // Also give ahoge a cute little bounce impulse!
    this._ahogeSpring.vz += side * 1.4;
    this._ahogeSpring.vx -= 0.7;
  }

  /** Direct eye state override for previews/debug (blink 0..1, happy 0..1, blush 0..1). */
  setEyePreview(blink = -1, happy = 0, blush = 0) {
    this._blinkState.manualBlink = blink;
    if (blink >= 0) {
      this._eyeUniforms.uBlink.value = blink;
      this._eyeUniforms.uHappyEyes.value = happy;
      this._eyeUniforms.uBlush.value = blush;
    }
  }

  play(name, { once = !LOOPABLE_CLIPS.has(name), fade = 0.28 } = {}) {
    const chosen = this.actions[name] ? name : "idle";
    const next = this.actions[chosen];
    if (!next) return Promise.resolve(false);
    const shouldOnce = once || !LOOPABLE_CLIPS.has(chosen);
    const loop = shouldOnce ? THREE.LoopOnce : THREE.LoopRepeat;
    if (next === this.current && next.loop === loop && next.isRunning() && !shouldOnce) {
      return Promise.resolve(true);
    }
    next.setLoop(loop, shouldOnce ? 1 : Infinity);
    next.clampWhenFinished = shouldOnce;
    if (this.current && this.current !== next) this.current.fadeOut(fade);
    next.reset().setEffectiveWeight(1).fadeIn(fade).play();
    this.current = next;
    const cut = this.onceDone;
    this.onceDone = null;
    cut?.(false);
    if (!shouldOnce) return Promise.resolve(true);
    return new Promise((resolve) => { this.onceDone = resolve; });
  }

  get playing() {
    return this.current?.getClip().name || "";
  }

  update(dt) {
    if (this._styleUniforms) {
      this._styleUniforms.uTime.value = (this._styleUniforms.uTime.value + dt) % 600.0;
    }
    // 1. Undo last frame's additive bone offsets BEFORE mixer.update
    for (const [bone, prevQ] of this._applied) {
      bone.quaternion.multiply(prevQ.invert()).normalize();
    }
    this._applied.clear();

    // 2. Advance skeletal clip
    this.mixer.update(dt);

    // 3. Apply strictly clamped procedural overlays ONCE for this frame
    const k = Math.min(1, dt * 10);
    const kFast = Math.min(1, dt * 13);
    const t = this.overlay;
    const c = this._ov;
    const clamp = THREE.MathUtils.clamp;
    c.headYaw += (clamp(t.headYaw || 0, -0.50, 0.50) - c.headYaw) * k;
    c.headPitch += (clamp(t.headPitch || 0, -0.52, 0.48) - c.headPitch) * kFast;
    c.headRoll += (clamp(t.headRoll || 0, -0.28, 0.28) - c.headRoll) * k;
    c.spineLean += (clamp(t.spineLean || 0, -0.45, 0.45) - c.spineLean) * k;
    c.spinePitch += (clamp(t.spinePitch || 0, -0.32, 0.30) - c.spinePitch) * kFast;
    c.spineYaw += (clamp(t.spineYaw || 0, -0.32, 0.32) - c.spineYaw) * k;
    c.gripL += ((t.armGrip === "left" ? 1 : 0) - c.gripL) * k;
    c.gripR += ((t.armGrip === "right" ? 1 : 0) - c.gripR) * k;
    c.dangle += (clamp(t.dangle || 0, 0, 1) - c.dangle) * k;
    c.dragDir += (clamp(t.dragDir || 0, -1, 1) - c.dragDir) * k;
    c.tiltBalance += (clamp(t.tiltBalance || 0, -1, 1) - c.tiltBalance) * k;
    c.tiltWall += (clamp(t.tiltWall || 0, 0, 1) - c.tiltWall) * k;
    c.skateDir += (clamp(t.skateDir || 0, -1, 1) - c.skateDir) * kFast;
    c.skateAmt += (clamp(t.skateAmt || 0, 0, 1) - c.skateAmt) * kFast;
    c.musicGroove += (clamp(t.musicGroove || 0, 0, 1) - c.musicGroove) * Math.min(1, dt * 6.5);
    c.broomSweep += (clamp(t.broomSweep || 0, 0, 1) - c.broomSweep) * Math.min(1, dt * 10);
    const qScene = t.quietScene || "";
    c.quietBlend += ((qScene ? 1 : 0) - c.quietBlend) * Math.min(1, dt * 7);
    const gInt = t.glassInteract || "";
    c.glassBlend += ((gInt ? 1 : 0) - c.glassBlend) * Math.min(1, dt * 9);

    const addRot = (bone, rx, ry, rz) => {
      if (!bone || (Math.abs(rx) + Math.abs(ry) + Math.abs(rz) < 0.0005)) return;
      _e.set(rx, ry, rz, "YXZ");
      const q = new THREE.Quaternion().setFromEuler(_e);
      bone.quaternion.multiply(q).normalize();
      const prev = this._applied.get(bone);
      if (prev) prev.multiply(q).normalize();
      else this._applied.set(bone, q);
    };

    // Advance internal life clock before computing rhythmic limb overlays
    this._lifeTime += dt;

    // Rhythmic ~116 BPM music groove beat terms (visible, bouncy & charming on all 5 characters!)
    const mg = c.musicGroove;
    const beatAng = this._lifeTime * 6.08; // ~116 BPM downbeat cycle
    const downbeat = Math.pow(Math.max(0, Math.sin(beatAng)), 1.55);
    const beatSway = Math.sin(beatAng * 0.5); // alternates left/right every beat
    const grooveHeadRoll = mg * beatSway * 0.17;
    const grooveHeadPitch = mg * (downbeat * 0.20 - 0.05);
    const grooveHeadYaw = mg * beatSway * 0.11;
    const grooveSpineLean = mg * beatSway * 0.12;
    const grooveSpinePitch = -mg * downbeat * 0.09;
    const grooveSpineYaw = mg * beatSway * 0.10;

    // Energetic rhythmic magic-broom sweeping cadence (~1.8 sweeps/sec!)
    const bsAmt = c.broomSweep;
    const sweepWave = Math.sin(this._lifeTime * 11.4);
    const sweepHeadYaw = bsAmt * sweepWave * 0.24;
    const sweepHeadRoll = bsAmt * sweepWave * 0.14;
    const sweepHeadPitch = bsAmt * (0.10 + Math.abs(sweepWave) * 0.06);
    const sweepSpineLean = bsAmt * sweepWave * 0.13;
    const sweepSpineYaw = bsAmt * sweepWave * 0.28;
    const sweepSpinePitch = -bsAmt * (0.16 + Math.abs(sweepWave) * 0.05);

    // Exact Mixamo (-90 deg Y Hips) bone-space mapping verified on her_v2 & gemini_cat:
    //   Local +X = World +Z (forward)  -> +rx rolls/leans crown screen-LEFT (-X), lifts LeftArm/LeftLeg screen-RIGHT (+X)
    //   Local +Y = World +Y (up/down)  -> +ry yaws nose screen-RIGHT (+X)
    //   Local +Z = World -X (scr-left) -> +rz pitches nose UP (+Y) / arches spine BACK / bends knees BACK / swings limbs BACK

    // Spinal lean (side-to-side), yaw (open shoulders), and pitch (+arch back when looking up, -bow forward when looking down/skating)
    const totalLean = clamp(c.spineLean + grooveSpineLean + sweepSpineLean + c.dragDir * 0.28 * c.dangle, -0.45, 0.45);
    const totalSpinePitch = clamp(c.spinePitch + grooveSpinePitch + sweepSpinePitch, -0.34, 0.30);
    const totalSpineYaw = clamp(c.spineYaw + grooveSpineYaw + sweepSpineYaw, -0.36, 0.36);
    if (Math.abs(totalLean) + Math.abs(totalSpinePitch) + Math.abs(totalSpineYaw) > 0.001) {
      addRot(this.bones.spine, totalLean * 0.28, totalSpineYaw * 0.25, totalSpinePitch * 0.28);
      addRot(this.bones.spine1, totalLean * 0.36, totalSpineYaw * 0.35, totalSpinePitch * 0.36);
      addRot(this.bones.spine2, totalLean * 0.36, totalSpineYaw * 0.40, totalSpinePitch * 0.36);
    }

    // Head & neck look-up/down (-headPitch -> +rz = look UP, -rz = look DOWN), yaw (+ry = right), roll (+rx = tilt left)
    const finalHeadRoll = clamp(c.headRoll + grooveHeadRoll + sweepHeadRoll, -0.34, 0.34);
    const finalHeadYaw = clamp(c.headYaw + grooveHeadYaw + sweepHeadYaw, -0.54, 0.54);
    const finalHeadPitch = clamp(c.headPitch + grooveHeadPitch + sweepHeadPitch, -0.52, 0.50);
    addRot(this.bones.neck, finalHeadRoll * 0.35, finalHeadYaw * 0.40, -finalHeadPitch * 0.38);
    addRot(this.headBone, finalHeadRoll * 0.65, finalHeadYaw * 0.60, -finalHeadPitch * 0.62);

    // Full-body limb overlays (mutually exclusive priority: dangle > ice-skating > phone-tilt balance > edge grip)
    if (c.dangle > 0.01) {
      const d = c.dangle;
      const dir = c.dragDir; // negative = moving left, positive = moving right
      const kick = Math.sin(t.kickPhase || 0) * 0.24 * d;
      const trail = -dir * 0.36 * d; // legs trail opposite to horizontal motion (+rx moves legs screen-right, -rx screen-left)

      // Legs dangle & gently kick alternately, trailing behind left/right drag direction
      addRot(this.bones.leftUpLeg, trail + 0.10 * d, 0, -0.16 * d + kick);
      addRot(this.bones.rightUpLeg, trail - 0.10 * d, 0, -0.16 * d - kick);
      addRot(this.bones.leftLeg, 0, 0, 0.36 * d + Math.max(0, kick) * 0.65);
      addRot(this.bones.rightLeg, 0, 0, 0.36 * d + Math.max(0, -kick) * 0.65);

      // Arms lift outward for balance, swinging asymmetrically left vs right
      addRot(this.bones.leftArm, (0.68 - dir * 0.22) * d, 0, -0.26 * d);
      addRot(this.bones.rightArm, (-0.68 - dir * 0.22) * d, 0, -0.26 * d);
      addRot(this.bones.leftForeArm, 0, 0, -0.34 * d);
      addRot(this.bones.rightForeArm, 0, 0, -0.34 * d);
    } else if (c.skateAmt > 0.01) {
      // Graceful ice-skating one-foot glide pose (distinct symmetric mirror for gliding left vs right!)
      const s = c.skateAmt;
      const rightW = clamp(c.skateDir, 0, 1) * s;
      const leftW = clamp(-c.skateDir, 0, 1) * s;
      const wave = Math.sin(t.skatePhase || 0) * 0.09;

      // Arms open wide like a figure skater (clear wingspan silhouette in both directions!)
      if (rightW > 0.005) {
        addRot(this.bones.leftArm, (1.18 + wave) * rightW, 0, -0.22 * rightW);
        addRot(this.bones.leftForeArm, 0, 0, -0.20 * rightW);
        addRot(this.bones.rightArm, -(1.22 - wave) * rightW, 0, 0.28 * rightW);
        addRot(this.bones.rightForeArm, 0, 0, -0.16 * rightW);
        // Lead left leg bends gently on the "ice"; trailing right leg sweeps gracefully back & out!
        addRot(this.bones.leftUpLeg, 0.08 * rightW, 0, -0.24 * rightW);
        addRot(this.bones.leftLeg, 0, 0, 0.44 * rightW);
        addRot(this.bones.rightUpLeg, -0.36 * rightW, 0, 0.72 * rightW);
        addRot(this.bones.rightLeg, 0, 0, 0.42 * rightW);
      }
      if (leftW > 0.005) {
        addRot(this.bones.rightArm, -(1.18 + wave) * leftW, 0, -0.22 * leftW);
        addRot(this.bones.rightForeArm, 0, 0, -0.20 * leftW);
        addRot(this.bones.leftArm, (1.26 - wave) * leftW, 0, 0.28 * leftW);
        addRot(this.bones.leftForeArm, 0, 0, -0.16 * leftW);
        // Lead right leg bends gently on the "ice"; trailing left leg sweeps gracefully back & out!
        addRot(this.bones.rightUpLeg, -0.08 * leftW, 0, -0.24 * leftW);
        addRot(this.bones.rightLeg, 0, 0, 0.40 * leftW);
        addRot(this.bones.leftUpLeg, 0.36 * leftW, 0, 0.78 * leftW);
        addRot(this.bones.leftLeg, 0, 0, 0.56 * leftW);
      }
    } else if (Math.abs(c.tiltBalance) > 0.02) {
      // Tightrope arms-out balance & downhill wall-brace pose while phone is tilted!
      const tb = c.tiltBalance; // -1 tilted left .. +1 tilted right
      const mag = Math.abs(tb);
      const wall = c.tiltWall;
      const flap = Math.sin(this._lifeTime * (7.2 + mag * 4.5)) * 0.18 * mag * (1 - wall * 0.65);

      // Level arms against the tilted torso (downhill arm lifts higher relative to ribcage so both arms stay wide & balanced!)
      const leftIsDownhill = tb > 0;
      const leftOut = (leftIsDownhill ? (1.42 + wall * 0.28) : 0.92) * mag + flap;
      const rightOut = (!leftIsDownhill ? (1.42 + wall * 0.28) : 0.92) * mag - flap;
      addRot(this.bones.leftArm, leftOut, 0, -0.14 * mag);
      addRot(this.bones.rightArm, -rightOut, 0, -0.14 * mag);
      addRot(this.bones.leftForeArm, 0, 0, -0.20 * mag - (leftIsDownhill ? wall * 0.24 : 0));
      addRot(this.bones.rightForeArm, 0, 0, -0.20 * mag - (!leftIsDownhill ? wall * 0.24 : 0));

      // Wide braced stance with uphill leg lifting slightly as she fights the slope!
      const upL = tb < 0 ? mag : 0;
      const upR = tb > 0 ? mag : 0;
      addRot(this.bones.leftUpLeg, 0.16 * mag + upL * 0.24, 0, -0.14 * mag + upL * 0.12);
      addRot(this.bones.rightUpLeg, -0.16 * mag - upR * 0.24, 0, -0.14 * mag + upR * 0.12);
      addRot(this.bones.leftLeg, 0, 0, 0.28 * mag + upL * 0.24);
      addRot(this.bones.rightLeg, 0, 0, 0.28 * mag + upR * 0.24);
    } else {
      // Edge-gripping arm pose fallback when peeking from left or right screen edge without native clip
      if (c.gripL > 0.01) {
        addRot(this.bones.rightArm, -0.55 * c.gripL, 0.2 * c.gripL, -0.45 * c.gripL);
        addRot(this.bones.rightForeArm, 0, 0, -0.45 * c.gripL);
      }
      if (c.gripR > 0.01) {
        addRot(this.bones.leftArm, 0.55 * c.gripR, -0.2 * c.gripR, -0.45 * c.gripR);
        addRot(this.bones.leftForeArm, 0, 0, -0.45 * c.gripR);
      } else if (bsAmt > 0.02 && c.gripL <= 0.01) {
        // Two-handed energetic magic broom sweeping swing!
        addRot(this.bones.leftArm, (0.36 - sweepWave * 0.42) * bsAmt, sweepWave * 0.22 * bsAmt, -0.62 * bsAmt);
        addRot(this.bones.leftForeArm, 0, 0, -0.46 * bsAmt);
        addRot(this.bones.rightArm, -(0.36 + sweepWave * 0.36) * bsAmt, sweepWave * 0.22 * bsAmt, -0.58 * bsAmt);
        addRot(this.bones.rightForeArm, 0, 0, -0.48 * bsAmt);
        // Springy rhythmic step-stance knees
        addRot(this.bones.leftUpLeg, 0.08 * bsAmt, 0, -0.10 * Math.abs(sweepWave) * bsAmt);
        addRot(this.bones.rightUpLeg, -0.08 * bsAmt, 0, -0.10 * Math.abs(sweepWave) * bsAmt);
        addRot(this.bones.leftLeg, 0, 0, 0.20 * Math.abs(sweepWave) * bsAmt);
        addRot(this.bones.rightLeg, 0, 0, 0.20 * Math.abs(sweepWave) * bsAmt);
      } else if (c.glassBlend > 0.02 && gInt) {
        // Module 09 · Across-the-Glass tactile interaction poses (palm press, high-five, hand-hold, lean, calm gaze)
        const gb = c.glassBlend;
        const pulse = clamp(t.glassPulse || 0, 0, 1);
        const gentleSway = Math.sin(this._lifeTime * 2.6) * 0.04;
        if (gInt === "palm_press") {
          // Right palm pressed gently forward against the glass at chest/shoulder height!
          addRot(this.bones.rightArm, -0.58 * gb, 0.28 * gb, -1.52 * gb);
          addRot(this.bones.rightForeArm, 0, 0.20 * gb, -0.46 * gb);
          addRot(this.bones.rightHand, 0, 0, 0.48 * gb);
          addRot(this.bones.spine2, 0.05 * gb, -0.08 * gb, -0.06 * gb);
          addRot(this.headBone, (0.09 + gentleSway) * gb, -0.04 * gb, (0.04 + pulse * 0.04) * gb);
        } else if (gInt === "high_five") {
          // Right hand raised cheerfully up beside cheek for a lively high-five!
          const lift = Math.sin(this._lifeTime * 5.2) * 0.05;
          addRot(this.bones.rightArm, (-0.98 + lift) * gb, 0.24 * gb, -1.78 * gb);
          addRot(this.bones.rightForeArm, 0, 0.14 * gb, -0.40 * gb);
          addRot(this.bones.rightHand, 0, 0, 0.38 * gb);
          addRot(this.headBone, -0.09 * gb, 0.06 * gb, 0.09 * gb);
        } else if (gInt === "hold_hand") {
          addRot(this.bones.rightArm, -0.18 * gb, 0.08 * gb, -0.72 * gb);
          addRot(this.bones.rightForeArm, 0, 0.12 * gb, -0.34 * gb);
          addRot(this.bones.spine2, (0.06 + gentleSway) * gb, 0, -0.04 * gb);
          addRot(this.headBone, (0.12 + gentleSway) * gb, 0, 0.03 * gb);
        } else if (gInt === "lean") {
          addRot(this.bones.spine1, 0.14 * gb, 0, -0.04 * gb);
          addRot(this.bones.spine2, 0.14 * gb, 0, -0.04 * gb);
          addRot(this.headBone, 0.20 * gb, -0.06 * gb, -0.04 * gb);
        } else if (gInt === "gaze") {
          addRot(this.headBone, gentleSway * 0.6 * gb, 0, 0.04 * gb);
        }
      } else if (mg > 0.02 && c.gripL <= 0.01 && this.playing !== "island_hang") {
        // Joyful beat-tapping arms + subtle bouncy knees so her whole body grooves to music!
        const bopL = (0.24 + Math.max(0, beatSway) * 0.22 + downbeat * 0.14) * mg;
        const bopR = (0.24 + Math.max(0, -beatSway) * 0.22 + downbeat * 0.14) * mg;
        addRot(this.bones.leftArm, bopL * 0.55, 0, -bopL * 0.62);
        addRot(this.bones.leftForeArm, 0, 0, -(0.34 + downbeat * 0.26) * mg);
        addRot(this.bones.rightArm, -bopR * 0.55, 0, -bopR * 0.62);
        addRot(this.bones.rightForeArm, 0, 0, -(0.34 + downbeat * 0.26) * mg);
        // Gentle knee flex synchronized with the downbeat
        addRot(this.bones.leftUpLeg, 0, 0, -0.09 * downbeat * mg);
        addRot(this.bones.rightUpLeg, 0, 0, -0.09 * downbeat * mg);
        addRot(this.bones.leftLeg, 0, 0, 0.18 * downbeat * mg);
        addRot(this.bones.rightLeg, 0, 0, 0.18 * downbeat * mg);
      }
    }

    // Subtle body bounce vertically on every beat or broom sweep
    if (this.body) {
      const targetBodyY = bsAmt > 0.01
        ? -0.022 * Math.abs(sweepWave) * bsAmt
        : (mg > 0.01 ? -0.024 * downbeat * mg : 0);
      this.body.position.y += (targetBodyY - this.body.position.y) * Math.min(1, dt * 16);
    }

    // Gentle living wave on articulated cat tail (Tail1..Tail4, if present on current model!)
    if (this.tailBones.length) {
      const spd = clamp(t.tailSpeed ?? 1.0, 0.3, 2.8) * (c.dangle > 0.1 ? 1.9 : 1.0);
      const ampScale = clamp(t.tailAmp ?? 1.0, 0.25, 2.0) * (c.dangle > 0.1 ? 1.35 : 1.0);
      this._tailTime += dt * 2.1 * spd;
      const basePhase = this._tailTime;
      for (let i = 0; i < this.tailBones.length; i++) {
        const segScale = i === 0 ? 0.55 : i === 1 ? 0.85 : 1.0;
        const wz = Math.sin(basePhase - i * 0.72) * 0.11 * segScale * ampScale;
        const wx = Math.cos(basePhase * 0.78 - i * 0.55) * 0.055 * segScale * ampScale;
        addRot(this.tailBones[i], wx, 0, wz);
      }
    }

    // Spring-damper flowing hair, bouncy ahoge & cat ear twitches!
    const safeDt = Math.max(0.004, Math.min(0.05, dt));
    const headYawVel = clamp((c.headYaw - this._prevHead.yaw) / safeDt, -5, 5);
    const headPitchVel = clamp((c.headPitch - this._prevHead.pitch) / safeDt, -5, 5);
    const headRollVel = clamp((c.headRoll - this._prevHead.roll) / safeDt, -5, 5);
    this._prevHead.yaw = c.headYaw;
    this._prevHead.pitch = c.headPitch;
    this._prevHead.roll = c.headRoll;

    const extX = clamp((t.moveX || 0) + c.dragDir * c.dangle * 1.15, -1.4, 1.4);
    const extY = clamp(t.moveY || 0, -1.4, 1.4);
    const hs = this._hairSpring;
    const targetHz = clamp(-extX * 0.16 - headYawVel * 0.045 - headRollVel * 0.06, -0.26, 0.26);
    const targetHx = clamp(-extY * 0.14 - headPitchVel * 0.04 + c.dangle * 0.08, -0.22, 0.24);
    hs.vz += ((targetHz - hs.z) * 34 - hs.vz * 6.2) * safeDt;
    hs.vx += ((targetHx - hs.x) * 34 - hs.vx * 6.2) * safeDt;
    hs.z = clamp(hs.z + hs.vz * safeDt, -0.28, 0.28);
    hs.x = clamp(hs.x + hs.vx * safeDt, -0.24, 0.26);

    const lt = this._lifeTime;
    const breeze1 = Math.sin(lt * 1.35) * 0.036 + Math.sin(lt * 2.7 + 0.9) * 0.015;
    const breeze2 = Math.sin(lt * 1.28 + 1.4) * 0.038 + Math.cos(lt * 2.4 + 0.3) * 0.016;
    const breezeB = Math.sin(lt * 1.15 + 2.5) * 0.032 + Math.sin(lt * 2.1) * 0.014;

    if (this.hairBones.HairL1) addRot(this.hairBones.HairL1, hs.x * 0.55 + Math.abs(breeze1) * 0.35, 0, hs.z * 0.65 + breeze1);
    if (this.hairBones.HairL2) addRot(this.hairBones.HairL2, hs.x * 0.85 + Math.sin(lt * 1.9 + 0.5) * 0.03, 0, hs.z * 0.95 + breeze1 * 1.35);
    if (this.hairBones.HairR1) addRot(this.hairBones.HairR1, hs.x * 0.55 + Math.abs(breeze2) * 0.35, 0, hs.z * 0.65 - breeze2 * 0.85);
    if (this.hairBones.HairR2) addRot(this.hairBones.HairR2, hs.x * 0.85 + Math.sin(lt * 1.85 + 1.8) * 0.03, 0, hs.z * 0.95 - breeze2 * 1.25);
    if (this.hairBones.HairB1) addRot(this.hairBones.HairB1, hs.x * 0.70 + 0.025 + Math.sin(lt * 1.25) * 0.035, 0, hs.z * 0.60 + breezeB);
    if (this.hairBones.HairB2) addRot(this.hairBones.HairB2, hs.x * 0.95 + 0.03 + Math.sin(lt * 1.55 + 0.9) * 0.048, 0, hs.z * 0.85 + breezeB * 1.3);

    // Bouncy curved Ahoge (cowlick on top of crown)
    if (this.ahogeBone) {
      const as = this._ahogeSpring;
      const tAz = clamp(-extX * 0.14 - headRollVel * 0.07 + Math.sin(lt * 1.9) * 0.05, -0.22, 0.22);
      const tAx = clamp(-extY * 0.16 - headPitchVel * 0.07 + Math.cos(lt * 1.45) * 0.04, -0.20, 0.20);
      as.vz += ((tAz - as.z) * 58 - as.vz * 5.8) * safeDt;
      as.vx += ((tAx - as.x) * 58 - as.vx * 5.8) * safeDt;
      as.z = clamp(as.z + as.vz * safeDt, -0.22, 0.22);
      as.x = clamp(as.x + as.vx * safeDt, -0.20, 0.20);
      addRot(this.ahogeBone, as.x, 0, as.z);
    }

    // Subtle natural cat-ear twitches (gemini_cat only!)
    if (this.earBones.L || this.earBones.R) {
      const et = this._earTwitch;
      let flickL = Math.sin(lt * 0.9) * 0.018;
      let flickR = -Math.sin(lt * 0.9 + 0.7) * 0.018;
      if (et.phase >= 0) {
        et.phase += dt;
        if (et.phase >= 0.30) {
          et.phase = -1;
        } else {
          const u = et.phase / 0.30;
          const bump = Math.sin(u * Math.PI) * Math.sin(u * Math.PI * 2.0) * 0.15;
          if (et.side >= 0) flickL -= bump;
          else flickR += bump;
        }
      } else {
        et.timer -= dt;
        if (et.timer <= 0) {
          et.timer = 4.5 + Math.random() * 6.0;
          et.phase = 0;
          et.side = Math.random() < 0.5 ? 1 : -1;
        }
      }
      // Droop cat ears softly when sleepy, closed, or stretching/yawning!
      const stretchTimeEar = this.playing === "stretch_yawn" && this.current ? this.current.time : -1;
      const isStretchDroop = stretchTimeEar > 0.80 && stretchTimeEar < 3.65;
      const earDroop = t.eyeMode === "sleepy" || t.eyeMode === "closed" || isStretchDroop ? 0.095 : 0;
      addRot(this.earBones.L, 0, 0, flickL - earDroop);
      addRot(this.earBones.R, 0, 0, flickR + earDroop);
    }

    // Real-time eye blinking, sleepy half-lid, happy (^ ^) smiling eyes & cheek blush!
    const bs = this._blinkState;
    if (bs.manualBlink < 0) {
      const nowMs = performance.now();
      const clipName = this.playing;
      // Auto-sync cute eyes with expressive clips (choreographed to stretch_yawn F24..F112)!
      const stretchT = clipName === "stretch_yawn" && this.current ? this.current.time : -1;
      const isStretchDrowsy = stretchT > 0.65 && stretchT < 3.92;
      const isStretchClosed = stretchT > 1.15 && stretchT < 3.48;
      const isStretchBlush = stretchT > 1.35 && stretchT < 3.45;
      const isHappyClip = clipName === "laugh_01" || clipName === "laugh_02" || clipName === "laugh_short" ||
        clipName === "laugh_short2" || clipName === "cheer" || clipName === "cheer_short" ||
        clipName === "heart_pose" || clipName === "heart_short" || clipName === "slide" || clipName === "slide_l";

      const isShyHide = nowMs < bs.shyHideUntil;
      const wantHappy = (!isShyHide && t.eyeMode !== "alert" && (t.eyeMode === "happy" || isHappyClip || nowMs < bs.happyBoostUntil)) ? 1 : 0;
      const wantClosed = (isShyHide || t.eyeMode === "closed" || isStretchClosed) ? 1 : 0;
      const wantSleepy = (!isShyHide && (t.eyeMode === "sleepy" || isStretchDrowsy)) ? 1 : 0;
      const wantBlush = (isShyHide || t.eyeMode === "shy") ? 1.0 : wantHappy ? 0.72 : isStretchBlush ? 0.42 : 0;

      const ek = Math.min(1, dt * 9);
      bs.closedVal += (wantClosed - bs.closedVal) * ek;
      bs.happyVal += (wantHappy - bs.happyVal) * ek;
      bs.sleepyVal += (wantSleepy - bs.sleepyVal) * ek;
      bs.blushVal += (wantBlush - bs.blushVal) * Math.min(1, dt * 5);

      let autoBlink = 0;
      if (bs.phase >= 0) {
        bs.phase += dt;
        const closeT = wantSleepy ? 0.16 : 0.095;
        const holdT = wantSleepy ? 0.08 : 0.04;
        const openT = wantSleepy ? 0.22 : 0.14;
        const total = closeT + holdT + openT;
        if (bs.phase < closeT) {
          autoBlink = bs.phase / closeT;
        } else if (bs.phase < closeT + holdT) {
          autoBlink = 1.0;
        } else if (bs.phase < total) {
          autoBlink = 1.0 - (bs.phase - closeT - holdT) / openT;
        } else {
          bs.phase = -1;
          if (bs.doubleLeft > 0) {
            bs.doubleLeft -= 1;
            bs.timer = 0.14;
          } else {
            bs.timer = (wantSleepy ? 1.9 : 2.6) + Math.random() * (wantSleepy ? 2.4 : 3.4);
          }
        }
      } else {
        bs.timer -= dt;
        if (bs.timer <= 0) {
          bs.phase = 0;
          bs.doubleLeft = Math.random() < 0.22 ? 1 : 0;
        }
      }

      const baseLid = Math.max(bs.closedVal, bs.sleepyVal * 0.46, bs.happyVal);
      const finalBlink = clamp(Math.max(baseLid, autoBlink), 0, 1);
      this._eyeUniforms.uBlink.value = finalBlink;
      this._eyeUniforms.uHappyEyes.value = bs.happyVal;
      this._eyeUniforms.uBlush.value = bs.blushVal;
    }
    this.driveTwists(dt);
    const activeAccList = [];
    if (this._accessoryNodes && this._accessoryNodes.size) {
      for (const n of this._accessoryNodes.values()) activeAccList.push(n);
    }
    if (this._cleanBroom && this._cleanBroom.visible) {
      this._cleanBroom.userData.uprightEuler.set(-0.22, 0, -0.24 + sweepWave * 0.56 * bsAmt);
      activeAccList.push(this._cleanBroom);
    }
    if (this._quietProp && this._quietProp.visible) {
      if (this.playing === "quiet_read" && this.current) {
        this._quietProp.userData.clipTime = this.current.time;
      } else {
        this._quietProp.userData.clipTime = -1;
      }
      activeAccList.push(this._quietProp);
    }
    if (this._fishingRod && this._fishingRod.visible) {
      // Exact Codex (gpt-6.3-astra) character-space rod axis curves: (frame, pitchDeg, leanDeg)
      const ROD_CURVES = {
        fish_cast: [[0,23,-16],[4,16,-17],[9,69,-28.3],[12,119,-27.7],[15,127,-27],[18,86,-28.3],[22,25,-27.7],[26,9,-26],[34,32,-24.3],[42,25,-26],[48,27,-26]],
        fish_idle: [[0,27,-26],[56,17.3,-26.6],[64,28.2,-26.7],[76,17.2,-26.6],[85,26.3,-26.5],[120,27,-26]],
        fish_reel: [[0,23,-16],[3,18.9,-14],[14,57,-36],[16,55,-35],[24,16,-14],[27,17,-14],[38,62,-38],[40,61,-37],[48,23,-16]],
        fish_catch: [[0,23,-16],[5,16,-12],[12,66,-33],[16,83,-37],[20,67,-46],[27,41,-48],[33,37,-46],[41,45,-45],[48,39,-47],[55,27,-35],[61,24,-27],[66,27,-26]],
      };
      const clipName = this.playing;
      const curve = ROD_CURVES[clipName] || ROD_CURVES.fish_idle;
      const f = this.current ? (this.current.time * 30.0) : 0;
      let pDeg = curve[0][1], lDeg = curve[0][2];
      for (let i = 0; i < curve.length - 1; i++) {
        const a = curve[i], b = curve[i + 1];
        if (f >= a[0] && f <= b[0]) {
          const u = (b[0] - a[0]) > 0.001 ? (f - a[0]) / (b[0] - a[0]) : 0;
          const s = u * u * (3 - 2 * u);
          pDeg = a[1] + (b[1] - a[1]) * s;
          lDeg = a[2] + (b[2] - a[2]) * s;
          break;
        }
        if (f > b[0]) { pDeg = b[1]; lDeg = b[2]; }
      }
      if (this._fishingPhase === "bite") {
        pDeg -= 9 + Math.sin(this._lifeTime * 24) * 5;
      }
      // Position rod origin at exact RightHand grip point in meter-scale world space (safe across cm & m rigs!)
      this.root.updateMatrixWorld(true);
      const rh = this.bones.rightHand;
      if (rh) {
        const rhQ = rh.getWorldQuaternion(new THREE.Quaternion());
        const gripWorld = rh.getWorldPosition(new THREE.Vector3())
          .add(new THREE.Vector3(0.00035, 0.07127, -0.01429).applyQuaternion(rhQ));
        this._fishingRod.position.copy(this._quietPropGroup.worldToLocal(gripWorld));
      }
      const pRad = THREE.MathUtils.degToRad(pDeg);
      const lRad = THREE.MathUtils.degToRad(lDeg);
      const axis = new THREE.Vector3(Math.sin(lRad), Math.cos(lRad) * Math.sin(pRad), Math.cos(lRad) * Math.cos(pRad)).normalize();
      this._fishingRod.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), axis);
    }
    if (this._caughtFish) {
      const cf = this.playing === "fish_catch" && this.current ? (this.current.time * 30.0) : 34;
      const showFish = this._fishingPhase === "catch" && (this.playing !== "fish_catch" || cf >= 18);
      this._caughtFish.visible = showFish;
      if (showFish && this.bones.leftHand) {
        this.root.updateMatrixWorld(true);
        const lh = this.bones.leftHand;
        const lhQ = lh.getWorldQuaternion(new THREE.Quaternion());
        const lhWorld = lh.getWorldPosition(new THREE.Vector3())
          .add(new THREE.Vector3(0.00031, 0.07604, -0.01289).applyQuaternion(lhQ));
        const localPos = this._quietPropGroup.worldToLocal(lhWorld);
        this._caughtFish.position.set(localPos.x + 0.095, localPos.y + 0.045, localPos.z + 0.065);
        animate3DFish(this._caughtFish, this._lifeTime, 0);
      }
    }
    if (this._orbitFishEntries && this._orbitFishEntries.length) {
      for (const e of this._orbitFishEntries) {
        const ang = this._lifeTime * e.speed + e.phase;
        const nextAng = ang + Math.sign(e.speed) * 0.08;
        const x = Math.cos(ang) * e.radius;
        const z = Math.sin(ang) * (e.radius * 0.82);
        const y = e.baseY + Math.sin(this._lifeTime * 1.65 + e.phase) * e.bobAmp;
        const nx = Math.cos(nextAng) * e.radius;
        const nz = Math.sin(nextAng) * (e.radius * 0.82);
        const ny = e.baseY + Math.sin((this._lifeTime + 0.08) * 1.65 + e.phase) * e.bobAmp;
        e.mesh.position.set(x, y, z);
        e.mesh.lookAt(
          this._orbitFishGroup.localToWorld(new THREE.Vector3(nx, ny, nz)),
        );
        animate3DFish(e.mesh, this._lifeTime, e.phase);
      }
    }
    if (activeAccList.length) {
      this.root.updateMatrixWorld(true);
      animateAccessories(activeAccList, dt, this._lifeTime, this.root);
    }
    const noteGroove = qScene === "music_swing" ? Math.max(mg, 0.54 * c.quietBlend) : mg;
    this._updateMusicNotes(dt, noteGroove);
  }

  // Set each forearm twist helper to half of its hand's twist (relative to rest) about the forearm axis.
  // Runs at the end of update(dt). Call it with no dt after posing bones by hand: it then snaps and keeps no history.
  driveTwists(dt) {
    for (const t of this._twists) {
      _tq.copy(t.hand.quaternion).multiply(t.restInv);
      const a = t.axis;
      let ang = 2 * Math.atan2(_tq.x * a.x + _tq.y * a.y + _tq.z * a.z, _tq.w);
      if (ang > Math.PI) ang -= 2 * Math.PI;
      else if (ang < -Math.PI) ang += 2 * Math.PI;
      if (!(dt > 0)) {
        t.ang = t.cur = ang;
      } else {
        // Palm-up poses sit right on the +-180 degree seam (beckon crosses it four times): stay on the side we were on,
        // up to 225 degrees, instead of flipping the helper by half a turn.
        let u = ang;
        if (ang - t.ang > Math.PI) u -= 2 * Math.PI;
        else if (ang - t.ang < -Math.PI) u += 2 * Math.PI;
        if (Math.abs(u) > 1.25 * Math.PI) u = ang;
        t.ang = u;
        // Only a seam flip or a hard cut between clips is faster than this; those become a short slide, not a pop.
        const step = 40 * dt;
        t.cur += THREE.MathUtils.clamp(u - t.cur, -step, step);
      }
      t.bone.quaternion.setFromAxisAngle(a, t.cur * 0.5);
    }
  }

  _updateMusicNotes(dt, groove) {
    if (!this._musicNotesGroup) return;
    if (groove > 0.22) {
      this._musicNoteSpawnAcc += dt;
      if (this._musicNoteSpawnAcc >= 0.42 && this._musicNotes.length < 7) {
        this._musicNoteSpawnAcc = 0;
        const textures = getMusicNoteTextures();
        const tex = textures[Math.floor(Math.random() * textures.length)];
        const mat = new THREE.SpriteMaterial({
          map: tex,
          transparent: true,
          opacity: 0,
          depthWrite: false,
          depthTest: false,
        });
        const sp = new THREE.Sprite(mat);
        sp.renderOrder = 14;
        this._musicNoteSide = -this._musicNoteSide;
        const baseX = this._musicNoteSide * (0.20 + Math.random() * 0.16);
        const startY = HEIGHT * 0.86 + Math.random() * 0.12;
        const startZ = 0.10 + Math.random() * 0.08;
        sp.position.set(baseX, startY, startZ);
        sp.scale.setScalar(0.01);
        this._musicNotesGroup.add(sp);
        this._musicNotes.push({
          sprite: sp,
          mat,
          age: 0,
          life: 1.75 + Math.random() * 0.50,
          baseX,
          startY,
          vy: 0.22 + Math.random() * 0.07,
          phase: Math.random() * Math.PI * 2,
          sway: 0.06 + Math.random() * 0.035,
          maxSize: 0.24 + Math.random() * 0.06,
        });
      }
    } else {
      this._musicNoteSpawnAcc = 0.40;
    }

    for (let i = this._musicNotes.length - 1; i >= 0; i--) {
      const n = this._musicNotes[i];
      n.age += dt;
      const u = n.age / n.life;
      if (u >= 1) {
        this._musicNotesGroup.remove(n.sprite);
        n.mat.dispose();
        this._musicNotes.splice(i, 1);
        continue;
      }
      const fadeIn = Math.min(1, u * 4.5);
      const fadeOut = Math.min(1, (1 - u) * 2.6);
      const alpha = fadeIn * fadeOut;
      n.mat.opacity = alpha * 0.96;
      const sz = n.maxSize * (0.45 + 0.55 * fadeIn) * (1 + Math.sin(n.age * 6.08) * 0.08);
      n.sprite.scale.set(sz, sz, 1);
      n.sprite.position.x = n.baseX + Math.sin(n.age * 3.1 + n.phase) * n.sway;
      n.sprite.position.y = n.startY + n.age * n.vy;
    }
  }

  head() {
    const v = new THREE.Vector3();
    if (this.headBone) this.headBone.getWorldPosition(v);
    else this.root.getWorldPosition(v).add(new THREE.Vector3(0, HEIGHT * 0.88, 0));
    return v;
  }

  mouth() {
    const v = this.head();
    const fwd = new THREE.Vector3(0, -0.04, 0.14);
    if (this.headBone) {
      const q = new THREE.Quaternion();
      this.headBone.getWorldQuaternion(q);
      fwd.applyQuaternion(q);
    }
    return v.add(fwd);
  }

  measure(name) {
    const a = this.actions[name];
    if (!a) return null;
    const parent = this.root.parent;
    this.root.removeFromParent();
    const keep = [this.root.position.clone(), this.root.rotation.y];
    this.root.position.set(0, 0, 0);
    this.root.rotation.y = 0;
    a.reset().play();
    this.mixer.update(0);
    this.root.updateMatrixWorld(true);
    const at = this.hips.getWorldPosition(new THREE.Vector3());
    a.stop();
    this.mixer.update(0);
    this.root.position.copy(keep[0]);
    this.root.rotation.y = keep[1];
    parent?.add(this.root);
    return at;
  }
}

export function blobShadow(radius = 0.36, strength = 0.28) {
  const c = Object.assign(document.createElement("canvas"), { width: 64, height: 64 });
  const g = c.getContext("2d"), r = g.createRadialGradient(32, 32, 2, 32, 32, 32);
  r.addColorStop(0, `rgba(0,0,0,${strength})`);
  r.addColorStop(1, "rgba(0,0,0,0)");
  g.fillStyle = r;
  g.fillRect(0, 0, 64, 64);
  const m = new THREE.Mesh(
    new THREE.PlaneGeometry(radius * 2, radius * 2),
    new THREE.MeshBasicMaterial({ map: new THREE.CanvasTexture(c), transparent: true, depthWrite: false }),
  );
  m.rotation.x = -Math.PI / 2;
  m.position.y = 0.005;
  m.renderOrder = -1;
  return m;
}

// Draws at most fps() frames a second. The cap is counted from the last frame drawn: counting from the rAF
// timestamp (the start of the display frame) let slow frames through back to back, ~40 a second instead of 22.
export function drawLoop(step, fps) {
  let awake = !document.hidden, last = performance.now(), waiting = 0, run = 0;
  function next(r, delay) {
    if (delay > 4) waiting = setTimeout(() => requestAnimationFrame((t) => frame(t, r)), delay);
    else requestAnimationFrame((t) => frame(t, r));
  }
  function frame(now, r) {
    if (!awake || r !== run) return;
    const gap = 1000 / Math.max(1, fps());
    const since = now - last;
    if (since < gap - 6) { // too soon: wait out the rest
      next(r, gap - since - 8);
      return;
    }
    const dt = Math.min(0.1, since / 1000);
    last = now;
    step(dt);
    next(r, gap - (performance.now() - now) - 8);
  }
  next(run, 0);
  const setAwake = (yes) => {
    if (yes === awake) return;
    awake = yes;
    clearTimeout(waiting);
    if (yes) {
      run += 1;
      last = performance.now();
      next(run, 0);
    }
  };
  document.addEventListener("visibilitychange", () => setAwake(!document.hidden));
  return { setAwake };
}

export const app = window.nooklingAndroid || null;
