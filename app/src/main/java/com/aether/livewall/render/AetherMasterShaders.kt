package com.aether.livewall.render

/**
 * Five gallery-grade procedural OpenGL ES 3.0 shaders crafted for QHD+ AMOLED displays.
 * Each reuses [AetherShaders.COMMON_HEADER] helpers (FBM noise, ACES tone mapping, parallax,
 * touch shockwave ripples, OLED dithering) so every palette and slider works across engines.
 */
object AetherMasterShaders {

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + body.trimIndent()

    /**
     * 1. Gargantua: Relativistic Black Hole
     * Gravitationally lensed accretion disk bending over AND beneath the shadow sphere,
     * asymmetric Doppler beaming, razor photon ring, spiral plasma streaks, and lensed star arcs.
     */
    internal val GARGANTUA_MAP = SceneMaps.map(1024, 1024, body = """
        // R: fine threads of gas in the disk, G: its broad clouds. u runs once around the disk, v outward (log).
        // B and A: coarse and fine half of 1 / distance on the paths of light around the hole.
        // There u is the angle travelled (0 to a full turn), v how far from the middle the path is aimed.

        const float CRITICAL = 2.598076;
        const float FAR = 24.0;

        // Follows one path of light and returns 1 / distance where it ends. The hole's horizon has the radius 1.
        float inverseDistance(float aim, float turned) {
            float h = turned / 96.0;
            float u = 0.0;
            float w = 1.0 / aim;
            for (int i = 0; i < 96; i++) {
                // Runge-Kutta steps for u'' = 1.5 u^2 - u.
                float a = u * (1.5 * u - 1.0);
                float u2 = u + 0.5 * h * w;
                float w2 = w + 0.5 * h * a;
                float a2 = u2 * (1.5 * u2 - 1.0);
                float u3 = u + 0.5 * h * w2;
                float w3 = w + 0.5 * h * a2;
                float a3 = u3 * (1.5 * u3 - 1.0);
                float u4 = u + h * w3;
                float w4 = w + h * a3;
                u += h / 6.0 * (w + 2.0 * w2 + 2.0 * w3 + w4);
                w += h / 6.0 * (a + 2.0 * a2 + 2.0 * a3 + u4 * (1.5 * u4 - 1.0));
                if (u >= 1.0) return 1.0;
                if (u <= 0.0) return 0.0;
            }
            return u;
        }

        // Noise drawn out along a loose spiral: after one turn it meets itself, turns cells further out.
        float swirl(vec2 uv, float around, float outward, float turns, int octaves, float gain, float seed) {
            float v = 0.0;
            float a = 1.0;
            float n = 0.0;
            for (int i = 0; i < octaves; i++) {
                v += a * tileNoise(vec2(uv.x * around, uv.y * outward - uv.x * turns), vec2(around, turns), seed + float(i) * 11.0);
                n += a;
                a *= gain;
                around *= 2.0;
                outward *= 2.0;
                turns *= 2.0;
            }
            return v / n * 1.6;
        }

        void main() {
            vec2 uv = vUv;
            uv.y += 0.016 * swirl(vUv, 4.0, 9.0, 3.0, 3, 0.5, 200.0);
            float threads = 0.5 + 0.40 * swirl(uv, 2.0, 22.0, 3.0, 5, 0.80, 1.0) + 0.45 * swirl(uv, 4.0, 47.0, 9.0, 4, 0.80, 301.0);
            float clouds = 0.5 + 0.80 * swirl(uv, 3.0, 7.0, 4.0, 5, 0.55, 90.0);

            vec2 at = (gl_FragCoord.xy - 0.5) / (uResolution - 1.0);
            float s = 2.0 * at.y - 1.0;
            float aim = CRITICAL + s * abs(s) * (s < 0.0 ? CRITICAL : FAR - CRITICAL);
            float u = floor(inverseDistance(max(aim, 1e-3), at.x * TAU) * 65535.0 + 0.5);
            float coarse = floor(u / 256.0);
            fragColor = vec4(sat(threads), sat(clouds), coarse / 255.0, (u - 256.0 * coarse) / 255.0);
        }
    """)

    val GARGANTUA_VERT = AetherShaders.vertex("""
        flat out vec4 vView;   // cos and sin of the roll, sin and cos of the height over the disk
        flat out vec2 vCenter;

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            vec2 lean = uParallax * 0.12;
            float roll = -0.24 + lean.x * 0.08;
            float height = 0.118 - lean.y * 0.40;
            vView = vec4(cos(roll), sin(roll), sin(height), cos(height));
            vCenter = vec2(0.0, 0.33) - lean * 0.2;
        }
    """)

    val GARGANTUA_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        uniform highp sampler2D uBake;
        flat in vec4 vView;
        flat in vec2 vCenter;

        const float TAU = 6.28318530;
        const float SIZE = 0.0608;          // radius of the horizon on screen; lengths around the hole are in such radii
        const float CRITICAL = 2.598076;    // light aimed closer than this falls into the hole
        const float FAR = 24.0;

        // At most one star per cell, most of them faint. The brightest get a fine cross.
        vec3 stars(vec2 p, float pixel) {
            const float DENSITY = 12.0;
            vec2 g = p * DENSITY;
            vec2 cell = floor(g);
            vec4 rnd = cellRandom(cell + vec2(131.0, 9.0));
            vec2 d = abs(g - cell - 0.5 - (rnd.xy - 0.5) * 0.5) / DENSITY;
            if (rnd.w > 0.40 || min(d.x, d.y) > 0.009 || max(d.x, d.y) > 0.0208) return vec3(0.0);
            float bright = rnd.z * rnd.z;
            bright = 0.06 + bright * bright;
            // A star never gets smaller than a pixel, only fainter.
            float ideal = 0.0011 + 0.0009 * bright;
            float size = max(ideal, 0.62 * pixel);
            bright *= ideal / size;
            float r2 = dot(d, d) / (size * size);
            vec2 arm = 1.0 - d / 0.0208;
            arm *= arm * arm;
            float light = 2.4 * exp(-0.5 * r2) + 0.16 * exp(-0.03 * r2)
                + smoothstep(0.35, 0.90, rnd.z * rnd.z * rnd.z) * 0.6 * (arm.y * exp(-d.x / size) + arm.x * exp(-d.y / size));
            light *= bright * (0.82 + 0.18 * sin(uTime * (1.0 + 2.0 * rnd.y) + rnd.x * TAU));
            return mix(vec3(0.80, 0.90, 1.0), mix(vec3(1.0), uAccent, 0.8), fract(rnd.w * 41.0)) * light;
        }

        // 1 / distance from the hole where light aimed with row has turned by the given angle.
        float inverseDistance(float row, float turned) {
            vec2 halves = textureLod(uBake, vec2(turned / TAU, row) * (1023.0 / 1024.0) + 0.5 / 1024.0, 0.0).ba;
            return dot(halves, vec2(65280.0, 255.0) / 65535.0);
        }

        // Light and opacity of the disk where a path of light crosses it.
        vec4 disk(float inv, float turn, float across, vec3 cool, vec3 gold, vec3 hot) {
            float r = 1.0 / max(inv, 0.02);
            float v = (log(r) - 0.560) / 2.620;
            // The threads run around the disk, so only their width matters for the level of detail.
            float lod = log2(max(length(vec2(dFdx(v), dFdy(v))) * 1024.0, 1.0));
            if (inv < 0.045 || inv > 0.57) return vec4(0.0);

            // The gas turns in rings, each at its own steady speed, and neighbours are blended.
            float ring = v * 15.0;
            float inner = floor(ring);
            float blend = ring - inner;
            blend = blend * blend * (3.0 - 2.0 * blend);
            float speed = 0.50 * exp(-inner * (2.620 / 15.0));
            vec2 shift = uTime * vec2(speed, speed * 0.8397) + fract(inner * 0.618 + vec2(0.0, 0.618));
            vec2 gas = mix(textureLod(uBake, vec2(turn + shift.x, v), lod).rg, textureLod(uBake, vec2(turn + shift.y, v), lod).rg, blend);

            float edge = smoothstep(1.75, 3.0, r) * (1.0 - smoothstep(0.30, 0.95, v + 0.7 * (0.5 - gas.g)));
            float density = edge * exp(2.0 * (gas.r - 0.5) + 1.8 * (gas.g - 0.5));
            // Gas that comes towards us is brighter and hotter.
            float g = sqrt(max(1.0 - 1.5 * inv, 0.0)) / (1.0 + sqrt(0.5 * inv * inv * inv) * across);
            float light = density * mix(g, g * g, 0.5) * 4.0 * exp(-0.31 * r);
            vec3 col = mix(cool, gold, smoothstep(0.0, 0.75, light));
            col = mix(col, hot, smoothstep(0.35, 1.4, light));
            return vec4(col * light, 1.0 - exp(-3.0 * light));
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            vec2 lean = uParallax * 0.12;
            float pixel = 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));
            vec2 pc = pBase - vCenter;
            vec2 q = mat2(vView.x, -vView.y, vView.y, vView.x) * pc / SIZE;
            float aim = length(q);
            vec3 hot = mix(uAccent, vec3(1.0, 0.95, 0.86), 0.3);
            vec3 gold = uPrimary * mix(vec3(1.0), uPrimary, 0.25);
            vec3 cool = mix(uSecondary, uPrimary, 0.35);

            // The hole pushes the pictures of the stars behind it outwards.
            vec2 sky = pc * (1.0 - 0.022 / max(dot(pc, pc), 0.02));
            vec3 col = uBg * 0.55 + stars(sky + lean * 0.08, pixel);
            col *= smoothstep(CRITICAL + 0.05, CRITICAL + 0.8, aim);

            // Nothing of the disk shows further up or down than this.
            if (abs(q.y - 1.6) < 8.2) {
                float d = aim - CRITICAL;
                float row = 0.5 + 0.5 * (d < 0.0 ? -sqrt(-d / CRITICAL) : sqrt(min(d / (FAR - CRITICAL), 1.0)));
                // The light turns by this much before it meets the plane of the disk, and half a turn more for the second time.
                float turned = atan(aim * vView.z, -q.y * vView.w);
                float turn = atan(-q.y, q.x * vView.z) / TAU;
                float across = q.x * vView.w;
                vec4 under = aim < 7.0 ? disk(inverseDistance(row, turned + 0.5 * TAU), turn + 0.5, across, cool, gold, hot) : vec4(0.0);
                vec4 front = disk(inverseDistance(row, turned), turn, across, cool, gold, hot);
                col = col * (1.0 - under.a) + under.rgb;
                float width = max(0.030, 0.8 * pixel / SIZE);
                float ring = (d - 0.045) / width;
                col += hot * 1.1 * exp(-ring * ring) * (1.0 - 0.09 * across);
                col = col * (1.0 - front.a) + front.rgb;
            }
            // Glare of the hot inner disk in the lens.
            float beyond = max(aim - 2.9, 0.0);
            col += cool * (0.34 * exp(-0.42 * beyond) + 0.05 * exp(-0.9 * abs(q.y + 0.3) - 0.08 * aim)) * smoothstep(CRITICAL, 3.4, aim);

            // Embers drifting past, close to us.
            vec2 drift = (pc + lean * 0.35) * 4.8;
            drift.x -= uTime * 0.05;
            vec2 cell = floor(drift);
            vec4 rnd = cellRandom(cell + vec2(40.0, 200.0));
            if (rnd.w > 0.82 && aim > 3.2) {
                vec2 off = drift - cell - 0.5 - (rnd.xy - 0.5) * 0.5;
                float far2 = dot(off, off);
                col += mix(gold, hot, rnd.z) * (0.5 * exp(-far2 * 1800.0) + 0.10 * exp(-far2 * 260.0));
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * 2. Astral Medusa: Bioluminescent Deep-Sea Glass Jellyfish
     * A pulsing see-through bell with glowing canals, a scalloped rim and an iridescent edge, three ruffled
     * arms and four fine tentacles trailing behind its strokes, light from the surface and rising bubbles.
     */
    val MEDUSA_VERT = AetherShaders.vertex("""
        flat out vec4 vBody;    // middle of the bell, cos and sin of its tilt
        flat out vec4 vShape;   // half width, height of the dome, half height of the open rim, squeeze

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            vec2 par = uParallax * 0.12;
            float t = uTime * 0.72;
            float swim = t * 1.35;
            float pulse = sin(swim) * 0.5 + sin(swim * 2.0 - 0.6) * 0.15;
            float tilt = sin(t * 0.26 - 0.5) * 0.12 - par.x * 0.1;
            vBody = vec4(vec2(sin(t * 0.26) * 0.045, 0.38 + sin(swim - 0.7) * 0.032) - par * 0.22, cos(tilt), sin(tilt));
            vShape = vec4(0.245 * (1.0 + pulse * 0.09), 0.235 * (1.0 - pulse * 0.06), 0.044 * (1.0 + pulse * 0.25), pulse);
        }
    """)

    val MEDUSA_FRAG = compose("""
        flat in vec4 vBody;
        flat in vec4 vShape;

        const float TAU = 6.28318530;
        const float RIM = -0.060;   // height of the open rim of the bell

        // Seven arms: the three in the middle are ruffled ribbons, the others fine threads. They trail behind
        // the strokes of the bell.
        vec3 arms(vec2 pj, float t, float swim, float pull, float pixel) {
            float below = -pj.y - 0.035;
            if (below < 0.0 || below > 0.86 || abs(pj.x - pull * below) > 0.31 + 0.10 * below) return vec3(0.0);
            vec3 light = vec3(0.0);
            float slow = below * 3.8 - t * 0.9;
            for (int i = 0; i < 7; i++) {
                float id = float(i) - 3.0;
                float side = abs(id);
                float span = 0.86 - side * 0.06;
                float reach = below / span;
                if (reach < 1.0) {
                    float sway = sin(below * (7.5 + side * 0.9) - swim * 1.45 + id * 1.15) * (0.022 + below * 0.068)
                        + sin(slow + id * 0.7) * 0.028 * reach;
                    float x = abs(pj.x - id * 0.0583 * (1.0 + vShape.w * 0.08) - sway - pull * below);
                    if (x < 0.11) {
                        float left = 1.0 - reach;
                        float beat = 0.5 + 0.5 * sin(below * 18.0 - swim * 2.4 + id * 1.9);
                        beat *= beat;
                        beat *= beat * beat;
                        float shape;
                        float haze = 0.030;
                        if (side < 1.5) {
                            // A ribbon that keeps turning: wide where we see its face, a line where we see its edge.
                            float twist = sin(below * 23.0 - swim * 0.8 + id * 2.1);
                            float ruffle = sin(below * 87.0 + id * 3.0 - swim * 0.5) * 0.0022;
                            float wide = (0.0045 + 0.0165 * twist * twist + ruffle) * (0.30 + 0.70 * left);
                            float inside = 1.0 - smoothstep(wide - 1.5 * pixel, wide + pixel, x);
                            float r = x / wide;
                            shape = inside * (0.30 + 0.60 * r * r * r * r + 0.26 * (1.0 - twist * twist));
                            haze = 0.045;
                        } else {
                            float r = x / max(mix(0.0034, 0.0016, reach), 0.9 * pixel);
                            shape = 0.95 / (1.0 + r * r * r * r) + 0.24 / (1.0 + r * r * 0.12);
                        }
                        float g = x / haze;
                        float glow = 1.0 / (1.0 + g * g);
                        vec3 tint = mix(uPrimary, uSecondary, 0.35 + 0.167 * side);
                        tint = mix(tint, uAccent, beat * 0.75 + left * 0.18);
                        light += tint * (shape * (0.9 + 1.3 * beat) + glow * glow * (0.30 + 0.46 * beat)) * left * (0.45 + 0.55 * left) * min(below * 25.0, 1.0);
                    }
                }
            }
            return light;
        }

        void main() {
            float t = uTime * 0.72;
            float swim = t * 1.35;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.12;
            float pixel = 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));

            // Deep water, with light from the surface slanting down.
            vec3 col = mix(uBg * 0.45, mix(uBg, uSecondary * 0.22, 0.48), smoothstep(-0.85, 0.95, vUv.y));
            float depth = smoothstep(-0.3, 1.0, pBase.y);
            if (depth > 0.0) {
                float slant = pBase.x + par.x * 0.35 + (pBase.y - 0.8) * 0.22;
                float ray = 0.5 + 0.5 * sin(slant * 9.5 + sin(t * 0.35 + slant * 2.0) * 0.8);
                float fine = 0.5 + 0.5 * sin(slant * 41.0 - t * 0.31);
                ray *= ray;
                col += mix(uPrimary, uSecondary, 0.4) * ray * ray * (0.75 + 0.35 * fine) * depth * 0.095;
            }

            vec2 pj = pBase - vBody.xy;
            pj = vec2(vBody.z * pj.x + vBody.w * pj.y, vBody.z * pj.y - vBody.w * pj.x);
            vec3 trailing = arms(pj, t, swim, par.x * 0.18, pixel);

            // The bell is a dome over an open rim, seen a little from below.
            vec2 e = vec2(pj.x / vShape.x, (pj.y - RIM) / (pj.y > RIM ? vShape.y : vShape.z));
            float q = length(e);
            vec3 skin = mix(uSecondary, uPrimary, smoothstep(-0.08, 0.16, pj.y));
            float outside = max(length(vec2(e.x, (pj.y - RIM - 0.02) / vShape.y)) - 0.96, 0.0);
            col += skin * 0.42 / (1.0 + outside * outside * 8.0 + outside * 2.4) * (1.0 - smoothstep(0.5, 2.4, outside));
            col += trailing * 0.92;
            if (outside < 0.55) {
                float around = 1.0 - smoothstep(0.08, 0.55, outside);
                float steep = length(vec2(e.x / vShape.x, e.y / (e.y > 0.0 ? vShape.y : vShape.z)));
                float depthIn = (1.0 - q) / max(steep / max(q, 1e-3), 1.0);
                float root = pj.y - RIM + 0.045;
                col += mix(skin, vec3(0.85, 0.95, 1.0), 0.45) * (0.34 / (1.0 + root * root * (root > 0.0 ? 900.0 : 130.0))) * (1.0 - smoothstep(0.55, 1.15, abs(e.x))) * around;
                if (q < 1.10) {
                    float wall = sqrt(max(1.0 - min(e.y > 0.0 ? e.y : 0.0, 0.999) * e.y, 1e-3));
                    float a = clamp(e.x / wall, -1.0, 1.0);
                    float front = sqrt(1.0 - a * a);
                    float round = atan(a, front + 1e-4);
                    // The rim is cut into sixteen flaps on the side we see.
                    float flap = abs(fract(round * 5.0929582) - 0.5) * 2.0;
                    float edge = depthIn + (e.y < 0.0 ? 0.009 * (1.0 - flap * flap) * front - 0.004 : -0.004 * (1.0 - min(e.y * 8.0, 1.0)));
                    float inside = smoothstep(-pixel, 1.5 * pixel, edge);

                    float facing = sqrt(max(1.0 - q * q, 0.0));
                    float thin = 1.0 - facing;
                    thin *= thin;
                    vec4 grain = noise4(vec2(round * 7.0, e.y * 9.0) + 20.0);

                    // Canals run from the top to the rim and carry pulses of light.
                    float canal = (0.5 - 0.5 * flap) * (0.35 + 0.65 * wall) / 0.075;
                    canal = (1.0 / (1.0 + canal * canal)) * (1.0 - smoothstep(0.70, 0.98, e.y));
                    float wave = 0.5 + 0.5 * sin((1.0 - e.y) * 5.5 - swim * 2.0);

                    // The far side of the rim, seen through the bell.
                    float behind = (pj.y - RIM - vShape.z * sqrt(max(1.0 - e.x * e.x, 0.0))) / 0.0042;
                    float ring = exp(-behind * behind);
                    float hollow = 1.0 - smoothstep(-2.4, 0.8, behind);

                    // Four horseshoes glow around the stomach.
                    vec2 organ = vec2(pj.x, (pj.y - 0.045) * 2.1);
                    float r2 = dot(organ, organ) + 1e-5;
                    float shoe = (sqrt(r2) - 0.092 * sqrt(abs(2.0 * organ.x * organ.y) / r2) - 0.006 * grain.g) / 0.0130;
                    float belly = length((pj - vec2(0.0, 0.035)) * vec2(1.4, 1.8));
                    float throb = 0.85 + 0.25 * sin(swim);

                    vec3 body = skin * (0.10 + 0.10 * grain.r + 0.62 * thin + 0.34 * canal * (0.35 + 0.65 * wave));
                    body += mix(uAccent, vec3(1.0), 0.30) * throb * ((0.17 * exp(-shoe * shoe) + 0.17 - 0.17 * smoothstep(-1.5, 1.2, shoe)) * min(r2 * 700.0, 1.0) + 0.50 * exp(-belly * 11.0));
                    body += mix(uPrimary, uAccent, 0.5) * ring * 0.26;
                    body *= 1.0 - 0.35 * hollow;
                    vec2 shine = (pj - vec2(-0.085, 0.105)) * vec2(0.80, 1.7) + vec2(0.0, pj.x + 0.085) * -0.75;
                    body += vec3(0.92, 0.98, 1.0) * 0.55 * exp(-dot(shine, shine) * 900.0);
                    col = mix(col, body, inside * mix(0.62, 0.90, thin));

                    // Light caught in the thin outer edge, in changing colours.
                    float line = edge / 0.0030;
                    vec3 film = mix(uPrimary, uAccent, 0.5 + 0.5 * sin(round * 2.0 + e.y * 3.0 + t));
                    col += mix(film, vec3(1.0), 0.35) * 0.85 * exp(-line * line) * (0.55 + 0.45 * max(e.y, 0.0) + 0.35 * (e.y < 0.0 ? front : 0.0));
                }

                // The whole edge shines into the water, and more softly into the bell.
                float away = abs(depthIn);
                if (e.y < 0.0 && q > 1.0) {
                    away = length(max(vec2(abs(pj.x) - vShape.x, RIM - pj.y - vShape.z * sqrt(max(1.0 - e.x * e.x, 0.0))), 0.0));
                }
                float shining = (exp(-away * 62.0) * 0.62 + exp(-away * 20.0) * 0.16) * around;
                col += mix(mix(uPrimary, uAccent, smoothstep(-0.10, 0.14, pj.y)), vec3(1.0), 0.32) * shining;
            }

            // Bubbles on their way up: a thin bright edge and a small highlight.
            vec2 rising = (pBase + par * 0.55) * 5.6;
            rising.y -= uTime * 0.14;
            vec2 cell = floor(rising);
            vec4 rnd = cellRandom(cell + vec2(31.0, 4.0));
            if (rnd.w > 0.78) {
                vec2 off = rising - cell - 0.5 - vec2(sin(uTime * 0.8 + rnd.x * TAU) * 0.2, cos(uTime * 0.6 + rnd.y * TAU) * 0.18);
                float size = 0.030 + 0.055 * rnd.z;
                vec2 b = off / size;
                float r = length(b);
                float soft = pixel * 5.6 / size;
                float ball = 1.0 - smoothstep(1.0 - soft, 1.0 + soft, r);
                vec2 spot = b - vec2(-0.38, 0.42);
                col += mix(uPrimary, uAccent, rnd.x) * (ball * (0.05 + 0.60 * r * r * r * r * r * r) + 0.10 / (1.0 + r * r * r * r))
                    + ball * vec3(0.9, 0.97, 1.0) * 0.6 * exp(-dot(spot, spot) * 22.0);
            }

            // Specks of plankton drifting in the light.
            vec2 drift = (pBase + par * 0.30) * 13.0 + vec2(uTime * 0.05, -uTime * 0.09);
            cell = floor(drift);
            rnd = cellRandom(cell + vec2(150.0, 77.0));
            if (rnd.w > 0.72) {
                vec2 off = (drift - cell - 0.5 - (rnd.xy - 0.5) * 0.8) / 13.0;
                float size = max(0.0012, 0.7 * pixel);
                col += mix(uPrimary, vec3(1.0), 0.3) * 0.30 * rnd.z * exp(-dot(off, off) / (size * size)) * (0.6 + 0.4 * sin(uTime * 0.7 + rnd.x * TAU));
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.92;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 3. Shattered Prism: Ray-traced 3D Crystal Monolith
     * A tall faceted crystal and three shards in orbit. Light is mirrored on the facets, bent, thrown back and
     * forth inside and split into colours on its way out, around a glowing core and between soft beams.
     */
    val PRISM_VERT = AetherShaders.vertex("""
        // For each crystal: its middle as seen from the eye and half its thickness between two opposite
        // facets, and the turn into its own frame as a quaternion.
        flat out vec4 vPlace0;
        flat out vec4 vPlace1;
        flat out vec4 vPlace2;
        flat out vec4 vPlace3;
        flat out vec4 vTurn0;
        flat out vec4 vTurn1;
        flat out vec4 vTurn2;
        flat out vec4 vTurn3;
        flat out vec3 vKey;
        flat out vec3 vFill;

        vec4 both(vec4 a, vec4 b) {
            return vec4(a.w * b.xyz + b.w * a.xyz + cross(a.xyz, b.xyz), a.w * b.w - dot(a.xyz, b.xyz));
        }

        vec4 turnY(float a) {
            return vec4(0.0, -sin(0.5 * a), 0.0, cos(0.5 * a));
        }

        void shard(float id, float t, vec3 eye, out vec4 place, out vec4 turn) {
            float a = t * (0.48 + id * 0.11) + id * 2.094395;
            float far = 0.44 + sin(t * 0.55 + id * 1.7) * 0.04;
            place = vec4(vec3(cos(a) * far, sin(a * 1.3 + id) * 0.17, sin(a) * far * 0.50) - eye, (0.056 + id * 0.010) * 0.57735);
            float roll = 0.5 * (t * 0.75 - id);
            turn = both(vec4(sin(roll), 0.0, 0.0, cos(roll)), turnY(t * 1.1 + id));
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float t = uTime * 0.72;
            vec3 eye = vec3(uParallax * 0.14 * vec2(0.22, 0.18), 2.05);
            vPlace0 = vec4(vec3(0.0, sin(t * 0.85) * 0.038, 0.0) - eye, 0.33 / 1.8252);
            float lean = 0.5 * (sin(t * 0.28) * 0.14 + uParallax.y * 0.35);
            vTurn0 = both(vec4(0.0, 0.0, sin(lean), cos(lean)), turnY(t * 0.36 + uParallax.x * 0.75));
            shard(0.0, t, eye, vPlace1, vTurn1);
            shard(1.0, t, eye, vPlace2, vTurn2);
            shard(2.0, t, eye, vPlace3, vTurn3);
            vKey = normalize(vec3(-0.72 + uParallax.x * 0.55, 0.82 + uParallax.y * 0.4, 0.82));
            vFill = normalize(vec3(0.85 - uParallax.x * 0.45, -0.45, 0.65));
        }
    """)

    val PRISM_FRAG = compose("""
        flat in vec4 vPlace0;
        flat in vec4 vPlace1;
        flat in vec4 vPlace2;
        flat in vec4 vPlace3;
        flat in vec4 vTurn0;
        flat in vec4 vTurn1;
        flat in vec4 vTurn2;
        flat in vec4 vTurn3;
        flat in vec3 vKey;
        flat in vec3 vFill;

        // Axis lengths that give every facet of the tall crystal and of the regular shards a unit normal.
        const vec3 TALL = vec3(0.64650, 0.40543, 0.64650);
        const vec3 EVEN = vec3(0.57735);

        vec3 turned(vec4 q, vec3 v) {
            return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);
        }

        // An octahedron lies between four pairs of parallel planes. This is the height over their middles.
        vec4 facetPairs(vec3 p) {
            return p.x + vec4(p.y, p.y, -p.y, -p.y) + vec4(p.z, -p.z, p.z, -p.z);
        }

        // The normal of the facet that is marked with its sign.
        vec3 facetNormal(vec4 m, vec3 axes) {
            return axes * vec3(m.x + m.y + m.z + m.w, m.x + m.y - m.z - m.w, m.x - m.y + m.z - m.w);
        }

        vec4 notZero(vec4 v) {
            return mix(v, vec4(1e-6), lessThan(abs(v), vec4(1e-6)));
        }

        // hit: distance, share of the pixel that is covered, number of the crystal.
        void meet(vec3 rd, vec4 place, vec4 turn, vec3 axes, float bound, float id, float pixel, inout vec3 hit) {
            float b = dot(place.xyz, rd);
            if (dot(place.xyz, place.xyz) - b * b > bound * bound) return;
            vec3 d = turned(turn, rd);
            vec3 flatO = turned(turn, -place.xyz) * axes;
            vec3 flatD = d * axes;
            // Stretched like this, the crystal fits into a ball.
            vec3 off = cross(flatO, flatD);
            if (dot(off, off) > 1.05 * place.w * place.w * dot(flatD, flatD)) return;
            vec4 f = facetPairs(flatO);
            vec4 v = notZero(facetPairs(flatD));
            vec4 way = sign(v);
            vec4 lo = (-way * place.w - f) / v;
            vec4 hi = (way * place.w - f) / v;
            float enter = max(max(lo.x, lo.y), max(lo.z, lo.w));
            float leave = min(min(hi.x, hi.y), min(hi.z, hi.w));
            // How far the pixel is inside the outline, from the two facets that meet there.
            vec3 front = facetNormal(-way * step(enter, lo), axes);
            vec3 back = facetNormal(way * step(hi, vec4(leave)), axes);
            float vb = dot(back, d);
            float ratio = vb / min(dot(front, d), -1e-4);
            float slope = sqrt(max(1.0 - 2.0 * ratio * dot(front, back) + ratio * ratio, 1e-6));
            float cover = clamp(0.5 + vb * (leave - enter) / (enter * slope * pixel), 0.0, 1.0);
            if (cover > 0.0 && enter < hit.x) hit = vec3(enter, cover, id);
        }

        // The room around the crystals: dim coloured walls, a tall white window with bars, a round lamp and a tube.
        // spread pulls the colours of white light apart, as glass does.
        vec3 room(vec3 d, float spread) {
            vec3 walls = smoothstep(vec3(0.20, 0.25, 0.45), vec3(1.0), vec3(dot(d, vec3(0.83, 0.12, -0.54)), dot(d, vec3(-0.76, 0.10, -0.64)), dot(d, vec3(0.30, -0.82, -0.49))));
            walls *= walls;
            vec3 apart = spread * vec3(-1.0, 0.0, 1.0);
            vec3 tube = 1.0 - smoothstep(0.015, 0.075, abs(d.x * 0.6 + d.y * 0.8 - 0.42 + apart * 0.030));
            vec3 window = smoothstep(0.78, 1.0, dot(d, vKey) + apart * 0.035);
            vec3 bars = smoothstep(-0.5, 0.4, cos((d.x * 0.752 + d.z * 0.660) * 17.0 + apart * 0.55));
            float up = 0.5 + 0.5 * d.y;
            return uBg * 0.4 + uSecondary * (0.03 + 0.62 * walls.x) + uPrimary * (0.07 * up * up + 0.66 * walls.y) + uAccent * 0.46 * walls.z
                + window * (0.22 + 0.78 * bars) * 2.3 + mix(uPrimary, vec3(1.0), 0.35) * 1.4 * smoothstep(0.86, 0.95, dot(d, vFill))
                + mix(uAccent, vec3(1.0), 0.6) * tube * 1.3 * clamp(-3.0 * d.z, 0.0, 1.0);
        }

        // Follows the light through one crystal: mirrored on the front, bent, thrown back and forth inside,
        // split into colours where it leaves.
        vec3 crystal(vec3 rd, vec4 place, vec4 turn, vec3 axes, float enter, float pixel, float heart) {
            const float INDEX = 1.62;
            float h = place.w;
            vec4 back = vec4(-turn.xyz, turn.w);
            vec3 d = turned(turn, rd);
            vec3 p = turned(turn, -place.xyz) + d * enter;
            vec4 f = facetPairs(p * axes);
            vec4 v = facetPairs(d * axes);
            // Which facet was hit: the one closest to its plane that faces the eye.
            vec4 gap = abs(f + sign(v) * h);
            float least = min(min(gap.x, gap.y), min(gap.z, gap.w));
            vec4 mark = step(gap, vec4(least));
            vec3 n = normalize(facetNormal(-sign(v) * mark, axes));
            float fine = enter * pixel;

            float facing = clamp(-dot(n, d), 0.0, 1.0);
            float grazing = 1.0 - facing;
            float mirror = 0.056 + 0.944 * grazing * grazing * grazing * grazing * grazing;
            vec3 col = room(turned(back, reflect(d, n)), 0.0) * mirror;

            // The ground edge around the facet catches the light of the window.
            vec4 side = h - abs(f) + mark * 9.0;
            float edge = min(min(side.x, side.y), min(side.z, side.w));
            vec3 bevel = normalize(facetNormal(-sign(v) * mark + sign(f) * step(side, vec4(edge)), axes));
            float glint = max(dot(turned(back, bevel), normalize(vKey - rd)), 0.0);
            float line = 1.0 - smoothstep(0.0008, 0.0008 + 1.5 * fine, edge);
            vec3 lineCol = mix(mix(uPrimary, uAccent, glint), vec3(1.0), 0.45) * (0.22 + 1.1 * glint * glint * glint * glint);

            vec3 tint = mix(vec3(1.0), mix(uPrimary, uSecondary, 0.5), 0.35);
            vec3 left = vec3(1.0 - mirror) * tint;
            d = refract(d, n, 1.0 / INDEX);
            for (int i = 0; i < 3; i++) {
                f = facetPairs(p * axes);
                v = notZero(facetPairs(d * axes));
                vec4 far = (sign(v) * h - f) / v;
                float path = max(min(min(far.x, far.y), min(far.z, far.w)), 0.0);
                mark = step(far, vec4(path));

                // The light in the heart of the crystal, seen again in every facet.
                float along = clamp(-dot(p, d), 0.0, path);
                vec3 miss = p + d * along;
                float near2 = dot(miss, miss) / (h * h);
                col += left * mix(uAccent, vec3(1.0), 0.6) * heart * (0.62 / (1.0 + near2 * 22.0) + 0.03);

                p += d * path;
                n = -normalize(facetNormal(sign(v) * mark, axes));
                left *= 1.0 - (1.0 - tint) * min(0.27 * path / h, 0.8);
                side = h - abs(facetPairs(p * axes)) + mark * 9.0;
                edge = min(min(side.x, side.y), min(side.z, side.w));
                col += left * mix(uPrimary, vec3(1.0), 0.5) * 0.30 * (1.0 - smoothstep(0.0006, 0.0006 + 2.0 * fine, edge));

                vec3 leaving = refract(d, n, INDEX);
                if (dot(leaving, leaving) > 0.0 || i == 2) {
                    if (dot(leaving, leaving) < 0.5) leaving = d;
                    float cosine = clamp(dot(leaving, -n), 0.0, 1.0);
                    float kept = 1.0 - cosine;
                    kept = 0.056 + 0.944 * kept * kept * kept * kept * kept;
                    col += left * room(turned(back, leaving), 1.0) * (1.0 - kept);
                    left *= kept;
                }
                if (max(left.r, max(left.g, left.b)) < 0.02) break;
                d = reflect(d, n);
            }
            return mix(col, lineCol, line * 0.85);
        }

        // Three beams at once: a bright middle and a wide faint glow.
        vec3 beams(vec3 x) {
            x *= x;
            return 0.40 / (1.0 + x * 7.0) + 0.60 / (1.0 + x * (0.9 + 0.35 * x));
        }

        void main() {
            float t = uTime * 0.72;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;
            float pixel = 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));

            // The crystal hangs in the upper third, below the clock and above the icons.
            vec2 screenP = pBase - vec2(0.0, 0.34);
            float far = length(screenP);
            vec3 rd = vec3(screenP, -1.72);
            float inverse = inversesqrt(dot(rd, rd));
            rd *= inverse;

            // Beams that leave the crystal, with a little dust drifting through them.
            vec4 haze = noise4(pBase * 4.3 + vec2(t * 0.05, -t * 0.035));
            float fade = exp(-far * 1.4);
            vec3 col = uBg * 0.55;
            col += mix(uSecondary, uPrimary, 0.5 + 0.5 * sin(screenP.x * 2.5 + t * 0.4)) * fade * fade * (0.40 + 0.18 * haze.g);
            vec3 beam = beams(vec3(screenP.x * 0.56 + screenP.y * 0.83 + sin(t * 0.35) * 0.05, screenP.x * 0.78 - screenP.y * 0.62 - 0.04, screenP.y) * vec3(10.5, 13.0, 32.0));
            col += (uPrimary * beam.x * 0.40 + uAccent * beam.y * 0.28 + mix(uSecondary, vec3(1.0), 0.35) * beam.z * 0.30) * fade * (0.70 + 0.60 * haze.r);

            vec3 hit = vec3(9.0, 0.0, 0.0);
            float angle = pixel * inverse;
            if (far < 0.57) {
                meet(rd, vPlace0, vTurn0, TALL, 0.455, 0.0, angle, hit);
                meet(rd, vPlace1, vTurn1, EVEN, 0.062, 1.0, angle, hit);
                meet(rd, vPlace2, vTurn2, EVEN, 0.072, 2.0, angle, hit);
                meet(rd, vPlace3, vTurn3, EVEN, 0.082, 3.0, angle, hit);
            }
            if (hit.y > 0.0) {
                vec3 body;
                if (hit.z < 0.5) body = crystal(rd, vPlace0, vTurn0, TALL, hit.x, angle, 1.0);
                else if (hit.z < 1.5) body = crystal(rd, vPlace1, vTurn1, EVEN, hit.x, angle, 0.25);
                else if (hit.z < 2.5) body = crystal(rd, vPlace2, vTurn2, EVEN, hit.x, angle, 0.25);
                else body = crystal(rd, vPlace3, vTurn3, EVEN, hit.x, angle, 0.25);
                col = mix(col, body, hit.y);
            }

            // Dust close to us, rising slowly.
            vec2 rising = (pBase + par * 0.55) * 6.5;
            rising.y -= uTime * 0.06;
            vec2 cell = floor(rising);
            vec4 rnd = cellRandom(cell + vec2(11.0, 7.0));
            if (rnd.w > 0.80) {
                float d = length(rising - cell - 0.5 - (rnd.xy - 0.5) * 0.6) / 6.5;
                float size = max(0.0014, 0.7 * pixel);
                float light = exp(-0.5 * d * d / (size * size)) * 1.4 + 0.22 * exp(-d * 190.0);
                col += mix(uAccent, uPrimary, rnd.x) * light * (0.5 + 0.5 * sin(uTime * 1.8 + rnd.z * 6.2831853));
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.95;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 4. Neon Rain: Rainy Window Glass Refracting Soft City Bokeh
     * Atmospheric cozy cyber-noir: glowing out-of-focus neon city bokeh orbs viewed through
     * dark steamed glass with animated sliding raindrops that refract the city lights!
     */
    internal val NEON_RAIN_SOFT = SoftLayer(4, compose("""
        // The city behind the glass is out of focus everywhere, so a sixteenth of the pixels is enough.

        // One street light far out of focus: an even disc with a slightly brighter rim.
        vec3 lamp(vec2 uv, vec2 place, float size, float id, vec3 tint) {
            float t = uTime * 0.62;
            vec2 drift = vec2(sin(t * 0.18 + id) * 0.016, cos(t * 0.14 + id * 1.4) * 0.014);
            float d = length(uv - place - drift) / size;
            float disc = 1.0 - smoothstep(0.84, 1.03, d);
            float rim = (d - 0.90) * 12.0;
            float haze = 1.0 / (1.0 + d * d * d * d);
            float pulse = 0.72 + 0.28 * sin(t * (0.45 + fract(id * 0.7) * 0.7) + id * 2.1);
            return tint * (disc * (0.36 - 0.15 * d * d) + 0.09 * exp(-rim * rim) + 0.035 * haze) * pulse;
        }

        void main() {
            vec2 uv = toCentered(vUv) + uParallax * 0.049;
            float t = uTime * 0.62;

            vec3 light = mix(uBg * 0.55, mix(uBg, uSecondary * 0.22, 0.55), smoothstep(-0.25, 0.85, uv.y));
            light += mix(uPrimary, uSecondary, 0.55) * exp(-abs(uv.y - 0.14) * 3.2) * 0.20;

            // The lights again in the wet street, drawn out towards us and broken up by the ripples.
            float street = 1.0 - smoothstep(-0.55, 0.30, uv.y);
            if (street > 0.0) {
                float depth = 1.0 / (0.55 - uv.y);
                float ripple = noise(vec2(uv.x * 5.0, depth * 26.0 + t * 0.55)) + 0.5 * noise(vec2(uv.x * 11.0 + 7.0, depth * 61.0 + t * 0.90));
                float x = uv.x + (ripple - 0.75) * 0.05;
                vec3 lane = mix(uPrimary, uAccent, 0.45) * exp(-(x - 0.17) * (x - 0.17) * 60.0)
                    + uPrimary * 0.7 * exp(-(x + 0.18) * (x + 0.18) * 160.0) + uSecondary * 0.8 * exp(-(x - 0.46) * (x - 0.46) * 90.0);
                light += lane * street * (0.05 + 0.13 * ripple);
            }

            light += lamp(uv, vec2(-0.543, 0.548), 0.198, 0.0, uPrimary);
            light += lamp(uv, vec2(-0.464, 0.088), 0.144, 1.0, uAccent);
            light += lamp(uv, vec2(0.181, 0.072), 0.137, 2.0, uSecondary);
            light += lamp(uv, vec2(-0.480, 0.243), 0.130, 3.0, uPrimary);
            light += lamp(uv, vec2(-0.217, 0.342), 0.153, 4.0, uAccent);
            light += lamp(uv, vec2(0.055, 0.683), 0.110, 5.0, uSecondary);
            light += lamp(uv, vec2(-0.311, 0.377), 0.157, 6.0, uPrimary);
            light += lamp(uv, vec2(0.220, 0.573), 0.145, 7.0, uAccent);
            light += lamp(uv, vec2(-0.176, -0.253), 0.100, 8.0, uPrimary);
            light += lamp(uv, vec2(0.300, 0.246), 0.138, 9.0, uAccent);
            light += lamp(uv, vec2(0.515, -0.345), 0.194, 10.0, uSecondary);
            light += lamp(uv, vec2(-0.316, 0.612), 0.071, 11.0, uPrimary);
            light += lamp(uv, vec2(0.495, 0.328), 0.093, 12.0, uAccent);
            light += lamp(uv, vec2(0.269, 0.134), 0.128, 13.0, uSecondary);
            light += lamp(uv, vec2(0.518, 0.782), 0.160, 14.0, uPrimary);
            light += lamp(uv, vec2(0.463, -0.014), 0.145, 15.0, uSecondary);
            light += lamp(uv, vec2(0.100, 0.386), 0.169, 16.0, uPrimary);
            light += lamp(uv, vec2(0.535, 0.534), 0.098, 17.0, uAccent);
            fragColor = vec4(light, 1.0);
        }
    """))

    val NEON_RAIN_FRAG = compose("""
        uniform mediump sampler2D uSoft;

        const float TAU = 6.28318530;

        // Of all drops the pixel could belong to, the nearest is kept: place in the drop (its rim is at length 1),
        // radius on screen, distance from its middle in such radii.
        void keep(vec2 q, float radius, inout vec4 drop) {
            float d = length(q);
            if (d < drop.w) drop = vec4(q, radius, d);
        }

        // Fine drops that sit still.
        void resting(vec2 uv, float scale, float size, float share, vec2 seed, inout vec4 drop) {
            vec2 g = uv * scale;
            vec2 cell = floor(g);
            vec4 rnd = cellRandom(cell + seed);
            if (rnd.w > share) return;
            float radius = size * (0.40 + 0.60 * rnd.z * rnd.z);
            vec2 q = (g - cell - 0.5 - (rnd.xy - 0.5) * 0.52) / (scale * radius);
            q += 0.16 * vec2(q.y, -q.x * q.x) * (rnd.y - 0.3);
            keep(q, radius, drop);
        }

        // Where a drop runs down the glass, in cells from the middle of its column.
        float track(float y, float start, float phase) {
            return start + sin(y * 19.0 + phase) * 0.045 + sin(y * 43.0 + phase * 2.0) * 0.012;
        }

        // Drops that stick, slip and leave a line of small ones behind.
        void sliding(vec2 uv, float t, float scale, vec2 seed, inout vec4 drop) {
            vec2 cells = vec2(scale * 1.25, scale * 0.62);
            vec2 g = uv * cells + vec2(0.0, t);
            vec2 cell = floor(g);
            vec2 at = g - cell - 0.5;
            vec4 rnd = cellRandom(cell + seed);
            float start = (rnd.x - 0.5) * 0.60;
            if (abs(at.x - start) > 0.26) return;
            float phase = rnd.y * TAU;
            float move = t + rnd.x * TAU;
            float y = -sin(move + sin(move + sin(move) * 0.45)) * 0.38;
            float radius = 0.115 / cells.x * (0.72 + 0.36 * rnd.z);

            float x = track(uv.y + (y - at.y) / cells.y, start, phase);
            vec2 q = vec2(at.x - x, at.y - y) / (cells * radius);
            // Drawn out at the top, round at the bottom.
            float up = max(q.y, 0.0);
            q = vec2(q.x * (1.0 + 0.12 * up), q.y * (q.y > 0.0 ? 0.66 : 0.92));
            keep(q, radius, drop);

            // The small ones stay where they are on the glass and dry up.
            float row = uv.y * cells.y * 7.0;
            float id = floor(row);
            float along = at.y + (id + 0.5 - row) / 7.0;
            float behind = along - y;
            float left = smoothstep(0.10, 0.16, behind) * (1.0 - smoothstep(0.16, 0.62, behind)) * (1.0 - smoothstep(0.30, 0.46, along));
            if (left > 0.05) {
                float odd = fract(id * 0.618 + rnd.w);
                float small = radius * left * (0.22 + 0.26 * odd);
                float middle = track((id + 0.5) / (cells.y * 7.0), start, phase) + (fract(id * 0.382 + rnd.z) - 0.5) * 0.05;
                keep(vec2((at.x - middle) / cells.x, (row - id - 0.5) / (cells.y * 7.0)) / small, small, drop);
            }
        }

        void main() {
            float t = uTime * 0.62;
            vec2 pBase = toCentered(vUv);
            float zoom = max(uZoom, 0.35);
            float side = min(uResolution.x, uResolution.y);
            float pixel = 1.0 / (side * zoom);

            vec4 drop = vec4(0.0, 0.0, 1.0, 9.0);
            resting(pBase, 34.0, 0.0042, 0.34, vec2(77.0, 140.0), drop);
            resting(pBase, 15.0, 0.0105, 0.30, vec2(21.0, 8.0), drop);
            sliding(pBase + vec2(1.72, 0.5), t * 0.85 * 0.16, 7.0, vec2(190.0, 33.0), drop);
            sliding(pBase + vec2(0.31, 0.0), t * 0.24, 4.4, vec2(5.0, 101.0), drop);

            vec3 col = texture(uSoft, vUv).rgb * 0.85;
            float soft = 1.2 * pixel / drop.z;
            float cover = 1.0 - smoothstep(1.0 - soft, 1.0 + 0.4 * soft, drop.w);
            // Each drop darkens the glass just around it.
            col *= 1.0 - 0.38 * exp(-3.0 * max(drop.w - 1.0, 0.0));
            if (cover > 0.0) {
                // A drop is a small strong lens: it shows the street upside down, dark towards its rim.
                vec2 q = drop.xy;
                float r2 = min(dot(q, q), 1.0);
                vec2 look = q * (0.55 + 0.45 * r2) * (drop.z * 13.0 + 0.02);
                vec3 inside = textureLod(uSoft, vUv - look * zoom * side / uResolution, 0.0).rgb;
                inside *= 1.75 * (1.0 - 0.80 * r2 * r2);
                vec2 shine = q - vec2(-0.34, 0.40);
                vec3 pearl = mix(uPrimary, vec3(1.0), 0.72);
                inside += pearl * (0.75 * exp(-26.0 * dot(shine, shine)) + 0.045 * (1.0 - r2));
                // Light gathers at the lower rim.
                float low = max(dot(q, vec2(0.42, -0.90)), 0.0);
                inside += mix(pearl, uAccent, 0.35) * 0.30 * low * low * low * (1.0 - smoothstep(0.80, 1.0, r2));
                col = mix(col, inside, cover);
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.9;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 5. Gilded Kintsugi: Sculpted Dark Volcanic Obsidian Veined with Molten Gold
     * Luxury horology / dark marble aesthetic: cracked organic basalt reliefs illuminated by
     * traveling molten-gold veins, PBR specular sheen following phone tilt, and subtle rising embers.
     */
    internal val KINTSUGI_MAP = SceneMaps.map(1024, 1024, body = """
        // A slab of black stone, broken and mended with gold. R: distance to the edge of the gold, G and B: slope of the
        // surface, A: hairline cracks and gold dust. The tile holds 5 x 6 shards.

        const vec2 SHARDS = vec2(5.0, 6.0);

        // x = distance to the nearest crack, rounded where cracks meet as a liquid would, y = random number of the shard.
        vec2 shards(vec2 p, vec2 period, float seed, float sharp) {
            vec2 i = floor(p);
            vec2 f = p - i;
            vec2 toNear = vec2(8.0);
            vec2 near = vec2(0.0);
            float id = 0.0;
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 g = vec2(float(x), float(y));
                    vec3 rnd = cellRand(i + g, period, seed);
                    vec2 r = g + 0.12 + 0.76 * rnd.xy - f;
                    if (dot(r, r) < dot(toNear, toNear)) {
                        toNear = r;
                        near = g;
                        id = rnd.z;
                    }
                }
            }
            float sum = 0.0;
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    vec2 g = near + vec2(float(x), float(y));
                    vec2 r = g + 0.12 + 0.76 * cellRand(i + g, period, seed).xy - f;
                    vec2 way = r - toNear;
                    if (dot(way, way) > 1e-4) sum += exp(-sharp * dot(0.5 * (toNear + r), normalize(way)));
                }
            }
            return vec2(-log(sum) / sharp, id);
        }

        vec2 bend(vec2 uv) {
            vec2 p = uv * SHARDS;
            return p + 0.26 * vec2(tileNoise(p, SHARDS, 31.0), tileNoise(p, SHARDS, 32.0))
                + 0.070 * vec2(tileNoise(p * 3.0, SHARDS * 3.0, 33.0), tileNoise(p * 3.0, SHARDS * 3.0, 34.0))
                + 0.022 * vec2(tileNoise(p * 9.0, SHARDS * 9.0, 35.0), tileNoise(p * 9.0, SHARDS * 9.0, 36.0));
        }

        // x = height of the stone, y = height of the gold, z = distance to the edge of the gold, all in shards. w = random number of the shard.
        vec4 slab(vec2 uv) {
            vec2 s = shards(bend(uv), SHARDS, 5.0, 30.0);
            float width = 0.024 + 0.014 * tileNoise(uv * SHARDS * 2.0, SHARDS * 2.0, 41.0) + 0.006 * tileNoise(uv * SHARDS * 13.0, SHARDS * 13.0, 42.0);
            float edge = s.x - width;

            // Old lava: broad swells, shallow flakes and a fine skin. The rim of every shard is worn round.
            float swell = 0.16 * tileFbm(uv, SHARDS, 3, 0.5, 51.0);
            float flakes = tileCells(uv + 0.012 * tileNoise(uv * SHARDS * 5.0, SHARDS * 5.0, 58.0), SHARDS * 4.0, 52.0).x;
            float stone = swell + 0.012 * flakes + 0.0045 * tileFbm(uv, SHARDS * 18.0, 3, 0.6, 55.0);
            stone -= 0.030 * exp(-max(edge, 0.0) / 0.030);

            // The bead of gold goes on falling a little beyond its edge, so that its rim has the right slope.
            float across = clamp(s.x / width, 0.0, 1.6);
            float bead = 0.014 * (1.0 - across * across * across) + 0.0020 * tileFbm(uv, SHARDS * 12.0, 3, 0.7, 61.0) * max(1.0 - across * across, 0.0);
            return vec4(stone, bead, edge, s.y);
        }

        // Fine cracks run through some of the shards.
        float hairlines(vec2 uv) {
            float d = shards(bend(uv) * 2.0 + 0.37, SHARDS * 2.0, 71.0, 80.0).x;
            return exp(-d * d / 0.00013) * smoothstep(-0.05, 0.35, tileNoise(uv * SHARDS, SHARDS, 73.0));
        }

        void main() {
            vec2 dx = vec2(1.0 / 1024.0, 0.0);
            vec4 here = slab(vUv);
            vec4 right = slab(vUv + dx.xy);
            vec4 up = slab(vUv + dx.yx);
            float hair = hairlines(vUv);
            vec2 perStep = SHARDS / 1024.0;
            vec2 stone = (vec2(right.x, up.x) - here.x + 0.004 * (vec2(hairlines(vUv + dx.xy), hairlines(vUv + dx.yx)) - hair)) / perStep;
            vec2 gold = (vec2(right.y, up.y) - here.y) / perStep;
            // No two shards were set at quite the same angle.
            stone += 0.24 * (fract(here.w * vec2(13.0, 37.0)) - 0.5);
            vec2 slope = mix(gold, stone, smoothstep(0.004, 0.011, here.z));
            vec2 n = -slope / sqrt(1.0 + dot(slope, slope));

            vec3 grain = tileCells(vUv, SHARDS * 38.0, 81.0);
            float dust = exp(-grain.x * grain.x / 0.045) * step(1.0 - 0.28 * exp(-max(here.z, 0.0) / 0.035), grain.z) * smoothstep(0.010, 0.022, here.z);
            fragColor = vec4(sat((here.z + 0.04) / 0.30), 0.5 + 0.5 * n, sat(max(hair, dust)));
        }
    """)

    val KINTSUGI_VERT = AetherShaders.vertex("""
        flat out vec3 vHalfway;   // slope of the surface that mirrors the lamp

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            vec3 lamp = normalize(vec3(-0.55 + uParallax.x * 0.72, 0.65 + uParallax.y * 0.55, 0.62));
            vHalfway = normalize(lamp + vec3(0.0, 0.0, 1.0));
        }
    """)

    val KINTSUGI_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        uniform highp sampler2D uBake;
        flat in vec3 vHalfway;

        const float TAU = 6.28318530;

        void main() {
            vec2 pBase = toCentered(vUv);
            vec2 p = pBase + uParallax * 0.08;
            float pixel = 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));

            vec4 slab = texture(uBake, p * 2.7 / vec2(5.0, 6.0));
            float edge = (slab.r * 0.30 - 0.04) / 2.7;
            vec3 n = vec3(slab.gb * 2.0 - 1.0, 0.0);
            n.z = sqrt(max(1.0 - dot(n.xy, n.xy), 0.05));
            vec3 hot = mix(uAccent, vec3(1.0, 0.97, 0.88), 0.35);

            // Polished stone mirrors a large soft window and, on its flakes, the lamp.
            vec2 mirrored = n.xy * 1.7 + p * 0.55 - vec2(-0.30, 0.42) - uParallax * 0.35;
            float glint = max(dot(n, vHalfway), 0.0);
            vec3 col = uBg * 0.7 + mix(uSecondary, vec3(1.0), 0.45) * (0.060 * exp(-3.2 * dot(mirrored, mirrored)) + 0.10 * pow(glint, 60.0));
            col *= smoothstep(-0.002, 0.012, edge);

            // A slow wave of heat runs through the gold and lights the stone beside it.
            float sweep = 0.5 + 0.5 * sin(p.x * 3.6 + p.y * 2.8 - uTime * 0.777);
            sweep *= sweep;
            sweep *= sweep;
            col += mix(uPrimary, uAccent, 0.3) * exp(-max(edge, 0.0) * 42.0) * (0.015 + 0.20 * sweep);

            float cover = max(slab.a * 0.85, 1.0 - smoothstep(-0.7 * pixel, 0.7 * pixel, edge));
            if (cover > 0.004) {
                // Grains of gold powder catch the light one by one.
                n = normalize(n + vec3(noise4(mat2(0.80, -0.60, 0.60, 0.80) * p * 330.0).xy - 0.5, 0.0) * 0.17);
                float shine = max(dot(n, vHalfway), 0.0);
                float mirror = smoothstep(0.68, 1.0, shine);
                float fill = max(dot(n, vec3(0.55, -0.62, 0.35)), 0.0);
                vec3 metal = mix(uSecondary * uPrimary, uPrimary * mix(vec3(1.0), uPrimary, 0.75), smoothstep(0.0, 0.6, mirror));
                vec3 gold = metal * (0.08 + 1.35 * mirror * mirror + 0.30 * fill * fill) + hot * pow(shine, 70.0) * 0.9;
                gold = gold * (1.0 + 1.1 * sweep) + mix(uPrimary, hot, 0.4) * sweep * 0.30;
                col = mix(col, gold, cover);
            }

            // Sparks rise from the heat.
            vec2 rise = (pBase + uParallax * 0.35) * 6.0;
            rise.y -= uTime * 0.12;
            vec2 cell = floor(rise);
            vec4 rnd = cellRandom(cell + vec2(17.0, 90.0));
            if (rnd.x > 0.84) {
                vec2 off = rise - cell - 0.5 - vec2(sin(uTime * 0.7 + rnd.y * TAU) * 0.22, cos(uTime * 0.5 + rnd.z * TAU) * 0.18);
                float r2 = dot(off, off);
                col += mix(uPrimary, hot, rnd.w) * (1.1 * exp(-r2 * 4200.0) + 0.10 * exp(-r2 * 420.0)) * (0.35 + 0.65 * rnd.w);
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()
}
