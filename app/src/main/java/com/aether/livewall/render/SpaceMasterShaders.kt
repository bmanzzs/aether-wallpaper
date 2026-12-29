package com.aether.livewall.render

/**
 * Second-generation sci-fi space shaders for OpenGL ES 3.0:
 * 1. Carina Cliffs: star-forming nebula cliffs and a leaning dust pillar lit by a young star
 *    cluster, with mist rising from their edges, light shafts & 6-point JWST stars.
 * 2. Sovereign Rift: ray-traced brutalist megastructure canyon
 *    flythrough with armor hulls, lit window decks, crimson plasma conduits, and shuttles.
 *
 * Each shader builds on [AetherShaders.COMMON_HEADER] so every palette, X/Y offset, zoom,
 * parallax, ripple, intensity, dim, and vignette control works uniformly.
 */
object SpaceMasterShaders {

    private val SPACE_HELPERS = """
        const float TAU = 6.28318530;

        // A star of radius size at distance d2 (squared). It never gets thinner than a pixel, only fainter.
        float starShape(float d2, float size, float pixel) {
            float wide = max(size, 0.75 * pixel);
            float x = d2 / (wide * wide);
            return (exp(-x) + 0.10 / (1.0 + x * 0.25) * max(1.0 - x * 0.006, 0.0)) * size * size / (wide * wide);
        }

        // Far stars, at most one per cell.
        vec3 farStars(vec2 q, float cells, float keep, float pixel) {
            q *= cells;
            vec2 cell = floor(q);
            vec4 r = cellRandom(cell);
            if (r.x > keep) return vec3(0.0);
            vec2 d = (q - cell - 0.5 - 0.6 * (r.yz - 0.5)) / cells;
            float mag = 1.0 - r.x / keep;
            float glint = 0.75 + 0.25 * sin(uTime * (1.3 + 2.2 * r.y) + 47.0 * r.z);
            vec3 tint = mix(vec3(0.70, 0.86, 1.0), vec3(1.0, 0.82, 0.62), r.w);
            return tint * (0.12 + 1.5 * mag * mag * mag) * glint * starShape(dot(d, d), 0.0009 + 0.0011 * mag, pixel);
        }
    """.trimIndent()

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + SPACE_HELPERS + "\n" + body.trimIndent()

    /**
     * 1. Carina Cliffs: Sculpted Star-Forming Nebula Spires
     * A leaning pillar of dust and a cliff behind it, worn away by the light of a young star cluster:
     * lit folds, mist rising from the edges, soft light shafts and 6-point JWST stars.
     * The gas of both cliffs is worked out once and kept in a map; the sky is soft and drawn small.
     */
    internal val CARINA_CLIFFS_MAP = SceneMaps.map(1024, 1024, clampV = true, body = """
        // The gas of both cliffs in the coordinates of the scene. Red and green = near cliffs, blue and alpha = far ones:
        // how much light the gas sends to the eye (as a square root), and how deep inside its edge a point lies.
        // Repeats every 2 units sideways.
        const vec2 STAR = vec2(0.14, 0.54);
        const int NEAR = 0;
        const int FAR = 1;

        float wave(vec2 q, float cells, float seed) {
            return tileNoise(q * cells, vec2(2.0 * cells, 64.0), seed);
        }

        float bell(float x) {
            return exp(-x * x);
        }

        // Billows with soft creases between them, about 0 to 1
        float billow(vec2 q, float cells, int octaves, float gain, float seed) {
            float v = 0.0;
            float a = 1.0;
            float sum = 0.0;
            for (int i = 0; i < octaves; i++) {
                float n = wave(q, cells, seed + float(i) * 7.0) * 1.9;
                v += a * (sqrt(n * n + 0.012) - 0.06);
                sum += a;
                a *= gain;
                cells *= 2.0;
                q += vec2(0.137, 0.271);
            }
            return v / sum;
        }

        // Upper edge of the near cliffs, the far ones and the ranges of hills in front of them
        float outline(float x, float y, int range) {
            float tilt = x * (1.0 - smoothstep(0.62, 1.0, abs(x)));
            if (range == NEAR) {
                float lean = x + 0.14 - 0.13 * clamp(y + 0.15, -0.4, 0.8);
                lean *= lean < 0.0 ? 4.2 : 6.5;
                return -0.16 - 0.26 * tilt + 0.14 * bell((x - 0.38) * 3.6) + 0.34 * bell((x - 0.35 + 0.06 * y) * 4.6)
                    + 0.62 * exp(-1.25 * abs(lean) * sqrt(abs(lean) + 0.02));
            }
            if (range == FAR) return -0.02 + 0.40 * tilt + 0.16 * bell((x - 0.30) * 4.5) + 0.20 * bell((x - 0.08) * 6.8);
            float k = float(range) - 2.0;
            return -0.24 - 0.21 * k + (0.13 - 0.02 * k) * sin(PI * (x * (1.0 + mod(k, 2.0)) + 0.55 + k * 0.62));
        }

        // x = depth inside the edge, y = height of the surface toward the eye
        vec2 cliffs(vec2 q, float seed, int range) {
            vec2 bend = vec2(wave(q, 3.0, seed), wave(q + 0.4, 3.0, seed + 3.0));
            float large = billow(q + 0.09 * bend, 4.0, 3, 0.5, seed + 20.0);
            vec2 r = q + 0.06 * bend + vec2(0.06, -0.05) * large;
            float folds = billow(r, 10.0, 5, 0.62, seed + 40.0);
            float top = outline(q.x, q.y, range);
            float steep = (outline(q.x + 0.01, q.y, range) - top) / 0.01;
            float depth = (top - q.y) / sqrt(1.0 + steep * steep * bell((top - q.y) * 4.0));
            depth += bend.x * 0.06 + (large - 0.35) * 0.14 + (folds - 0.35) * 0.12;
            if (range == NEAR) {
                float globule = 0.062 - length((q - vec2(-0.005, 0.355)) * vec2(1.0, 1.35)) + (folds - 0.35) * 0.09;
                float speck = 0.034 - length((q - vec2(0.14, 0.21)) * vec2(1.3, 1.0)) + (folds - 0.35) * 0.06;
                depth = max(depth, max(globule, speck));
            }
            float height = 0.09 * (1.0 - exp(-max(depth, 0.0) * 9.0)) + 0.15 * large + 0.10 * folds;
            return vec2(depth, height);
        }

        // x = light, y = depth inside the edge
        vec2 lit(vec2 q, float seed, int range) {
            vec2 toStar = STAR - q;
            toStar /= max(length(toStar), 0.05);
            vec2 here = cliffs(q, seed, range);
            if (here.x < -0.04) return vec2(0.0, here.x);
            float d = max(here.x, 0.0);
            float fine = (here.y - cliffs(q + toStar * 0.007, seed, range).y) / 0.007;
            float broad = (here.y - cliffs(q + toStar * 0.035, seed, range).y) / 0.035;
            float large = (here.y - cliffs(q + toStar * 0.110, seed, range).y) / 0.110;
            float slope = 0.24 * fine + 0.42 * broad + 0.85 * large;
            float facing = 0.5 + 0.5 * slope / sqrt(1.0 + slope * slope);
            // Light sinks into the gas near its edge, and creases stay dark.
            float glow = 0.13 + 0.87 * exp(-d * 4.2);
            float light = glow * (0.10 + 1.05 * facing * facing) * (0.30 + 1.3 * here.y / 0.3);
            light += exp(-d * 45.0) * 0.30 * facing;
            return vec2(light * 0.8, here.x);
        }

        void main() {
            vec2 q = vec2(vUv.x * 2.0 - 1.0, vUv.y * 1.85 - 1.25);
            vec2 a = lit(q, 69.0, NEAR);
            vec2 b = lit(q, 73.0, FAR);
            // Ranges of lower hills in front, each darker than the one behind it, with mist between them
            for (int i = 0; i < 4; i++) {
                float k = float(i);
                vec2 hill = lit(q, 115.0 + 60.0 * k, i + 2);
                float inFront = smoothstep(-0.010, 0.035, hill.y);
                float strength = 0.55 / (1.0 + 0.9 * k);
                a.x += 0.07 * strength * exp(min(hill.y, 0.0) * 9.0);
                a.x = mix(a.x, hill.x * strength, inFront * smoothstep(0.0, 0.12, a.y));
            }
            // The depth keeps its finest steps at the edge.
            vec2 depth = 0.5 + 0.5 * vec2(a.y, b.y) / (0.05 + abs(vec2(a.y, b.y)));
            fragColor = vec4(sqrt(clamp(a.x, 0.0, 1.0)), depth.x, sqrt(clamp(b.x, 0.0, 1.0)), depth.y);
        }
    """)

    internal val CARINA_CLIFFS_SOFT = SoftLayer(2, compose("""
        in vec2 vScene;

        // The sky behind the cliffs: glowing gas around the star cluster and shafts of light from it
        void main() {
            float t = uTime * 0.55;
            vec2 p = vScene + uParallax * 0.0034;
            vec2 d = p - vec2(0.14, 0.54);
            float dist = length(d);
            vec2 dir = d / max(dist, 0.01);
            float close = exp(-dist * 1.85);
            float wide = exp(-dist * 0.95);

            vec4 gas = fbm4x4(p * 2.7 + vec2(t * 0.018, -t * 0.012));
            vec4 veil = fbm4x4(p * vec2(4.6, 5.4) + (gas.xy - 0.47) * 2.4 - vec2(0.0, t * 0.025));
            float wisps = 1.0 - abs(veil.x * 2.0 - 0.94) * 2.2;
            wisps = max(wisps, 0.0) * wisps;

            vec3 col = uBg * 0.42;
            col += uPrimary * (0.30 * close + 0.36 * gas.z * gas.z * wide + 0.30 * wisps * veil.y * close);
            col += mix(uPrimary, uAccent, 0.48) * smoothstep(0.42, 0.78, veil.z) * close * 0.16;
            col += uSecondary * smoothstep(0.45, 0.80, gas.w) * wide * 0.10;

            // Shafts: noise around the star instead of over an angle, so it closes without a seam
            float shaft = 0.6 * noise(dir * 5.2 + vec2(0.030, 0.021) * t) + 0.4 * noise(dir * 13.0 + 40.0 - vec2(0.027, 0.038) * t);
            shaft = smoothstep(0.35, 0.95, shaft);
            col += mix(uPrimary, uAccent, 0.50) * shaft * shaft * exp(-dist * 1.35) * smoothstep(0.0, 0.16, dist) * 0.55;
            fragColor = vec4(col, 1.0);
        }
    """))

    val CARINA_CLIFFS_VERT = AetherShaders.vertex("""
        out vec2 vScene;        // place in the scene, short edge = 1
        flat out vec2 vPixel;   // size of a pixel there, and the level of the map that fits it

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float zoom = max(uZoom, 0.35);
            float portrait = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vScene = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / zoom - vec2(0.0, mix(0.04, 0.14, portrait));
            float pixel = 1.0 / (shortEdge * zoom);
            vPixel = vec2(pixel, max(log2(pixel * 512.0), 0.0));
        }
    """)

    val CARINA_CLIFFS_FRAG = compose("""
        uniform highp sampler2D uBake;
        uniform mediump sampler2D uSoft;
        in vec2 vScene;
        flat in vec2 vPixel;

        // A bright star the way the Webb telescope shows it: six long needles and a short crossing pair
        vec3 webbStar(vec2 d, float size, float phase, vec3 tint) {
            float r2 = dot(d, d) / (size * size);
            if (r2 > 9.0) return vec3(0.0);
            const vec4 AX = vec4(0.9872, 0.6315, -0.3557, -0.1593);
            const vec4 AY = vec4(-0.1593, 0.7754, 0.9346, -0.9872);
            vec4 along = abs(d.x * AX + d.y * AY) / (size * vec4(3.0, 3.0, 3.0, 0.9));
            vec4 across = abs(d.y * AX - d.x * AY);
            along = max(1.0 - along, 0.0);
            float wide = max(size * 0.012, vPixel.x * 0.9);
            vec4 needle = max(1.0 - across / (wide * (1.0 + along * along)), 0.0);
            float needles = dot(needle, along * along * along) * min(size * 0.012 / wide, 1.0);
            float r = sqrt(r2);
            float core = exp(-r * 30.0) * 2.4 + exp(-r * 6.5) * 0.42;
            float glint = 0.92 + 0.08 * sin(uTime * 2.2 + phase);
            return (vec3(1.0, 0.99, 0.97) * core + mix(vec3(1.0, 0.99, 0.96), tint, min(r * 0.45, 1.0)) * needles * 0.9) * glint;
        }

        // Light and depth of a cliff at a place of the scene. depth: 0 = edge, 1 = deep inside, -1 = far outside
        vec2 gasAt(vec4 map, bool isNear) {
            return isNear ? vec2(map.r * map.r, map.g * 2.0 - 1.0) : vec2(map.b * map.b, map.a * 2.0 - 1.0);
        }

        // Dust from its dark to its bright side
        vec3 dust(float light) {
            vec3 deep = uSecondary * mix(vec3(1.0), uSecondary, 0.6);
            vec3 col = uBg * 0.30 + deep * light * 1.30;
            col = mix(col, mix(uSecondary, uAccent, 0.52) * light * 1.15, smoothstep(0.06, 0.55, light));
            return mix(col, mix(uSecondary, uAccent, 0.88) * light * 1.15, smoothstep(0.50, 1.0, light));
        }

        void main() {
            float t = uTime * 0.55;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.12;
            vec2 toStar = vec2(0.14, 0.54) - vScene;
            float close = exp(-length(toStar) * 1.85);

            // The gas swells slowly: the map is read through a warp that drifts.
            vec2 q = vScene + par * 0.135;
            vec4 swell = noise4(q * 2.3 - vec2(0.035, 0.050) * t);
            vec4 grain = noise4(q * mat2(29.0, 17.0, -17.0, 29.0));
            vec2 at = q + (swell.xy - 0.5) * 0.035 + (grain.xy - 0.5) * 0.0035;
            vec2 near = gasAt(textureLod(uBake, vec2(at.x * 0.5 + 0.5, (at.y + 1.25) / 1.85), vPixel.y), true);
            float soft = 0.02 + vPixel.x * 14.0;
            float cover = smoothstep(-soft, soft, near.y + (grain.z - 0.5) * 0.05);

            vec3 col = vec3(0.0);
            if (cover < 1.0) {
                col = texture(uSoft, vUv).rgb;
                vec2 sky = vScene + par * 0.028;
                vec3 stars = farStars(sky, 13.0, 0.25, vPixel.x) * 1.2 + farStars(sky + vec2(0.31, -0.19), 24.0, 0.17, vPixel.x) * 0.9
                    + farStars(sky - vec2(0.17, 0.29), 42.0, 0.12, vPixel.x) * 0.6;
                col += stars;

                vec2 qf = vScene + par * 0.072;
                vec2 fat = qf + (swell.zw - 0.5) * 0.030 + (grain.yz - 0.5) * 0.0035;
                vec2 far = gasAt(textureLod(uBake, vec2(fat.x * 0.5 + 0.5, (fat.y + 1.25) / 1.85), vPixel.y), false);
                float farCover = smoothstep(-soft, soft, far.y);
                vec3 haze = mix(uPrimary, uAccent, 0.25) * (0.05 + 0.20 * close);
                col = mix(col, dust(far.x * far.x * (1.0 + 0.7 * grain.w)) * 0.80 + haze, farCover * 0.94);

                // Gas boiling off the edges, lit from behind
                float steam = noise(vec2(q.x * 11.0 + swell.x * 3.0, q.y * 6.0 - t * 0.30)) * 0.65 + 0.35 * noise(vec2(q.x * 23.0, q.y * 11.0 - t * 0.45) + swell.zw * 4.0);
                float farMist = 1.0 + min(far.y, 0.0);
                float nearMist = 1.0 + min(near.y, 0.0);
                col += mix(uPrimary, uAccent, 0.38) * steam * (farMist * farMist * (1.0 - farCover) * 0.22 + nearMist * nearMist * 0.95) * (0.35 + close);
            }

            if (cover > 0.0) {
                vec4 fine = noise4(at * mat2(71.0, 53.0, -53.0, 71.0) + grain.xy * 1.6);
                vec3 gas = dust(near.x * (0.55 + 0.42 * grain.w + 0.55 * fine.r) + 0.010);
                // Light shines through the thin edge.
                float edge = 1.0 - max(near.y, 0.0);
                edge *= edge;
                gas += mix(mix(uPrimary, uAccent, 0.75), vec3(1.0), 0.25) * edge * edge * edge * (0.10 + 0.75 * close) * (0.5 + fine.g);
                // Newborn stars glow through the dust.
                vec2 k1 = q - vec2(-0.14, 0.34);
                vec2 k2 = q - vec2(0.32, 0.09);
                gas += mix(uSecondary, uAccent, 0.7) * (0.30 * exp(-dot(k1, k1) * 130.0) + 0.24 * exp(-dot(k2, k2) * 90.0));
                col = mix(col, gas, cover);
            }

            vec2 starP = vScene + par * 0.05;
            col += webbStar(starP - vec2(0.14, 0.54), 0.115, 0.4, uPrimary) * 1.15;
            col += webbStar(starP - vec2(-0.24, 0.72), 0.072, 2.1, uAccent) * 0.92;
            col += webbStar(starP - vec2(0.33, 0.41), 0.058, 4.3, uPrimary) * 0.82;
            col += webbStar(starP - vec2(-0.02, 0.82), 0.045, 5.4, uAccent) * 0.70;
            col += webbStar(starP - vec2(-0.34, 0.44), 0.040, 1.2, uPrimary) * 0.60;

            // Lit dust drifting up in front
            col += mix(uPrimary, uAccent, 0.5) * farStars(vScene + par * 0.20 - vec2(0.0, t * 0.022), 6.8, 0.08, vPixel.x) * 0.5;

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.90;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 2. Sovereign Rift: Ray-traced 3D Brutalist Megastructure Canyon
     * Flight down a trench between stepped armored monoliths with buttresses, docking balconies and
     * sky-bridges, micro-window decks, twin crimson plasma conduits, searchlights, gliding shuttles and
     * a cratered crescent moon. Every wall is an exact box hit whose edges are smoothed by their share of a pixel.
     */
    internal val SOVEREIGN_RIFT_MAP = SceneMaps.map(1024, 1024, body = """
        // Armor for the canyon, 1.6 units of wall per repeat. R: tone of the plates. G: slope upward, 0.5 is flat.
        // A: lit windows. B holds something else: a picture of the moon, lit from the upper right.

        vec3 rand3(vec3 cell, uint seed) {
            return vec3(pcg3(uvec3(ivec3(cell) + 512) + seed * 1031u) >> 8u) * (1.0 / 16777216.0);
        }

        // Height of the plates in x, their tone in y. Squares split into smaller ones at random.
        vec2 plates(vec2 uv) {
            float cells = 4.0;
            vec2 id = floor(uv * cells);
            vec3 r = cellRand(id, vec2(cells), 3.0);
            for (int i = 0; i < 3; i++) {
                if (r.x > 0.62 - 0.12 * float(i)) break;
                cells *= 2.0;
                id = floor(uv * cells);
                r = cellRand(id, vec2(cells), 5.0 + float(i));
            }
            vec2 f = fract(uv * cells);
            vec2 e = min(f, 1.0 - f) / cells * 1024.0;      // texels to the edge
            float edge = min(e.x, e.y);
            float h = smoothstep(1.0, 4.0, edge) * (0.6 + 0.8 * r.y);
            float tone = 0.55 + 0.45 * r.z;
            // Vents, recessed hatches and bolts on some of them
            float kind = fract(r.x * 37.0 + r.y * 11.0);
            float inner = smoothstep(9.0, 11.0, edge);
            if (kind < 0.20 && cells < 16.0) {
                float slats = abs(fract(uv.y * 64.0) - 0.5) * 2.0;
                h -= inner * smoothstep(0.35, 0.75, slats) * 0.9;
                tone *= 1.0 - 0.55 * inner * smoothstep(0.35, 0.75, slats);
            } else if (kind < 0.42) {
                h -= inner * 0.8;
                tone *= 1.0 - 0.22 * inner;
            } else if (kind < 0.60) {
                float d = length(vec2(e.x, e.y) - 12.0);
                h += (1.0 - smoothstep(2.0, 4.0, d)) * 0.5;
            }
            return vec2(h, tone * (0.35 + 0.65 * smoothstep(0.5, 3.0, edge)));
        }

        float hullHeight(vec2 uv) {
            return plates(uv).x + 0.10 * tileFbm(uv, vec2(32.0), 3, 0.6, 71.0);
        }

        // Lit windows: twelve columns, 24 rows in decks of three.
        float windows(vec2 uv) {
            vec2 grid = vec2(12.0, 24.0);
            vec2 id = floor(uv * grid);
            vec2 f = fract(uv * grid);
            float deck = cellRand(floor(id / vec2(6.0, 3.0)), vec2(2.0, 8.0), 21.0).x;
            vec3 r = cellRand(id, grid, 22.0);
            if (deck < 0.46 || r.x < 0.62) return 0.0;
            vec2 e = (0.5 - vec2(0.18, 0.28) - abs(f - 0.5)) * 1024.0 / grid;
            float pane = smoothstep(-1.0, 1.5, min(e.x, e.y));
            // Ceiling lights: brighter at the top of the pane
            return pane * (0.45 + 0.55 * r.y) * (0.70 + 0.45 * f.y);
        }

        float cornerSlope(vec3 cell, vec3 g, vec3 f, uint seed) {
            return dot(rand3(cell + g, seed) * 2.0 - 1.0, f - g);
        }

        float solidNoise(vec3 p, uint seed) {
            vec3 i = floor(p);
            vec3 f = p - i;
            vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            vec2 e = vec2(0.0, 1.0);
            return mix(
                mix(mix(cornerSlope(i, e.xxx, f, seed), cornerSlope(i, e.yxx, f, seed), u.x),
                    mix(cornerSlope(i, e.xyx, f, seed), cornerSlope(i, e.yyx, f, seed), u.x), u.y),
                mix(mix(cornerSlope(i, e.xxy, f, seed), cornerSlope(i, e.yxy, f, seed), u.x),
                    mix(cornerSlope(i, e.xyy, f, seed), cornerSlope(i, e.yyy, f, seed), u.x), u.y), u.z);
        }

        // Bowls with raised rims, a few in every cell of space.
        float craters(vec3 p, float scale, uint seed) {
            p *= scale;
            vec3 cell = floor(p);
            float h = 0.0;
            for (int i = 0; i < 27; i++) {
                vec3 g = cell + vec3(float(i % 3), float((i / 3) % 3), float(i / 9)) - 1.0;
                vec3 r = rand3(g, seed);
                float size = 0.10 + 0.50 * r.x * r.y * r.y;
                float d = length(p - g - r.zxy) / size;
                if (d < 1.6) {
                    float bowl = min(max(d * d, 0.30) - 1.0, 0.0) * 0.40;
                    float rim = exp(-18.0 * (d - 1.0) * (d - 1.0)) * 0.16;
                    h += size * (bowl + rim) * (1.0 - smoothstep(1.2, 1.6, d));
                }
            }
            return h / scale;
        }

        float moonHeight(vec3 n) {
            float h = 0.030 * solidNoise(n * 3.0, 51u) + 0.016 * solidNoise(n * 7.0, 52u) + 0.008 * solidNoise(n * 17.0, 53u)
                + 0.004 * solidNoise(n * 41.0, 54u);
            return h + 0.55 * craters(n, 2.6, 61u) + 0.55 * craters(n, 6.0, 62u) + 0.55 * craters(n, 14.0, 63u) + 0.5 * craters(n, 32.0, 64u);
        }

        float moon(vec2 p) {
            float r2 = dot(p, p);
            vec3 n = vec3(p, sqrt(max(1.0 - r2, 0.0)));
            n = normalize(n);
            vec3 side = normalize(vec3(n.z, 0.0, -n.x));
            vec3 other = cross(n, side);
            const float STEP = 0.004;
            float h = moonHeight(n);
            vec3 slope = side * (moonHeight(normalize(n + side * STEP)) - h) + other * (moonHeight(normalize(n + other * STEP)) - h);
            vec3 facing = normalize(n - slope / STEP * 1.3);
            const vec3 SUN = vec3(0.8099, 0.5542, -0.1918);
            float lit = max(dot(facing, SUN), 0.0) * smoothstep(-0.10, 0.12, dot(n, SUN));
            // Dark plains
            float seas = smoothstep(-0.10, 0.25, solidNoise(n * 1.6, 81u) + 0.4 * solidNoise(n * 3.7, 82u));
            return sqrt(clamp(lit * (1.0 - 0.45 * seas) * 1.15, 0.0, 1.0));
        }

        void main() {
            vec2 p = plates(vUv);
            float e = 1.5 / uResolution.y;
            float slope = (hullHeight(vUv + vec2(0.0, e)) - hullHeight(vUv - vec2(0.0, e))) * 0.45;
            // Grime runs down the walls.
            float grime = 0.5 + 0.5 * tileFbm(vUv, vec2(24.0, 2.0), 4, 0.6, 31.0);
            float stain = 0.5 + 0.5 * tileFbm(vUv, vec2(3.0), 5, 0.55, 32.0);
            float tone = p.y * mix(0.72, 1.0, grime) * mix(0.70, 1.05, stain);
            fragColor = vec4(tone, 0.5 + 0.5 * clamp(slope, -1.0, 1.0), moon((vUv * 2.0 - 1.0) / 0.96), min(windows(vUv), 1.0));
        }
    """)

    val SOVEREIGN_RIFT_VERT = AetherShaders.vertex("""
        out vec3 vRay;              // view ray, 1.34 long in the middle of the screen
        out vec2 vView;             // screen position
        flat out vec4 vEye;         // xyz = camera, w = size of a pixel at distance 1
        flat out vec3 vRight;       // how much vRay changes from one pixel to the next
        flat out vec3 vUp;
        flat out vec4 vBeams;       // directions of the two searchlights
        flat out vec4 vLeaving;     // where two courier shuttles are on screen
        flat out vec4 vComing;      // and two more
        flat out vec4 vShuttleZ;    // how far away each one is

        vec2 shuttleAt(float k, float ahead, float t, vec3 eye, vec3 fwd, vec3 right, vec3 up) {
            float lane = 0.52 * cos(k * 2.4 + 0.6) + 0.12 * sin(t * 0.45 + k * 2.1);
            vec3 craft = vec3(lane - eye.x, -0.70 + 0.54 * k + 0.07 * cos(t * 0.6 + k) - eye.y, ahead);
            return 1.34 * vec2(dot(craft, right), dot(craft, up)) / dot(craft, fwd);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float zoom = max(uZoom, 0.35);
            float portrait = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vView = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / zoom - vec2(0.0, mix(0.04, 0.17, portrait));

            float t = uTime * 0.52;
            vec2 par = uParallax * 0.14;
            vec3 eye = vec3(par.x * 2.3 + 0.07 * sin(t * 0.35), 0.24 + par.y * 1.45 + 0.04 * cos(t * 0.28), t * 1.35);
            vec3 fwd = normalize(vec3(-par.x * 1.05, -0.05 - par.y * 0.55, 4.3));
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), fwd));
            vec3 up = cross(fwd, right);
            float pixel = 1.0 / (shortEdge * zoom);
            vRay = fwd * 1.34 + right * vView.x + up * vView.y;
            vEye = vec4(eye, pixel / 1.34);
            vRight = right * pixel;
            vUp = up * pixel;

            float sway = sin(t * 0.36) * 0.22;
            vBeams = vec4(cos(0.42 + sway), sin(0.42 + sway), cos(0.38 + sway * 0.7), -sin(0.38 + sway * 0.7));

            // Two courier shuttles fly ahead of the camera, two come toward it.
            const vec4 K = vec4(0.0, 1.0, 2.0, 3.0);
            const vec4 WAY = vec4(1.0, 1.0, -1.0, -1.0);
            vShuttleZ = mod(K * 6.9 + WAY * t * (2.6 + 0.9 * K) - eye.z, 26.0) + 3.4;
            vLeaving = vec4(shuttleAt(0.0, vShuttleZ.x, t, eye, fwd, right, up), shuttleAt(1.0, vShuttleZ.y, t, eye, fwd, right, up));
            vComing = vec4(shuttleAt(2.0, vShuttleZ.z, t, eye, fwd, right, up), shuttleAt(3.0, vShuttleZ.w, t, eye, fwd, right, up));
        }
    """)

    val SOVEREIGN_RIFT_FRAG = compose("""
        uniform highp sampler2D uBake;
        in vec3 vRay;
        in vec2 vView;
        flat in vec4 vEye;
        flat in vec3 vRight;
        flat in vec3 vUp;
        flat in vec4 vBeams;
        flat in vec4 vLeaving;
        flat in vec4 vComing;
        flat in vec4 vShuttleZ;

        const float BAY = 3.2;
        const float FARTHEST = 34.0;
        const float DECK_Y = -2.24;

        // A surface on the ray. cover = its share of the pixel, enters and leaves = where the ray crosses the planes
        // of the box along each axis.
        struct Hit {
            float t;
            float cover;
            vec3 enters;
            vec3 leaves;
        };

        Hit near;
        float beyond;   // only what lies farther away than this counts
        vec3 invRay;
        vec3 perPixel;  // from a distance along an axis to pixels, at distance 1
        vec3 sideways;  // how fast the ray moves along each axis

        void hitBox(vec3 toCenter, vec3 halfSize) {
            vec3 mid = toCenter * invRay;
            vec3 reach = abs(invRay) * halfSize;
            vec3 a = mid - reach;
            vec3 b = mid + reach;
            float enter = max(max(a.x, a.y), a.z);
            float leave = min(min(b.x, b.y), b.z);
            // A ray that misses by less than half a pixel still counts for the smoothing of the edge.
            if (enter <= beyond || enter >= near.t || leave < enter * 0.98) return;
            vec3 exits = 1.0 - step(vec3(leave * 1.00001), b);
            float cover = min(0.5 + (leave - enter) * dot(exits, perPixel) / enter, 1.0);
            if (cover > 0.0) near = Hit(enter, cover, a, b);
        }

        // One bay of the canyon wall on the side the ray goes to. The ray is mirrored so that this side is at positive x.
        void hitBay(vec3 ro, float cz, float side) {
            vec4 r = cellRandom(vec2(cz, side));
            float z = (cz + 0.5) * BAY - ro.z;
            float wall = 1.48 + 0.30 * r.x;
            float ribDepth = 0.24 + 0.28 * r.y;
            float ribTop = 1.35 + 1.45 * r.x;
            float ledgeOut = 0.26 + 0.22 * r.z;
            hitBox(vec3(wall + 1.5 - ro.x, -0.65 - ro.y, z), vec3(1.5, 1.85, 1.62));
            hitBox(vec3(wall - ribDepth * 0.48 - ro.x, ribTop * 0.5 - 1.15 - ro.y, z), vec3(ribDepth * 0.5, ribTop * 0.5 + 1.15, 0.28 + 0.30 * r.z));
            hitBox(vec3(wall - ledgeOut * 0.42 - ro.x, 1.35 * r.y - 0.45 - ro.y, z + (r.x - 0.5) * 0.65),
                vec3(ledgeOut * 0.5, 0.11 + 0.06 * r.x, 0.68 + 0.35 * r.z));
            // The set back upper story and a sky-bridge over every third bay hide above the camera.
            if (invRay.y < 0.0) return;
            hitBox(vec3(wall + 1.84 + 0.22 * r.y - ro.x, 1.95 - ro.y, z), vec3(1.5, 1.55, 1.62));
            if (mod(cz, 3.0) < 0.5) {
                float bridge = 2.08 + 0.36 * cellRandom(vec2(cz, 7.0)).x;
                hitBox(vec3(-ro.x, bridge - ro.y, z), vec3(2.9, 0.16, 0.40));
                hitBox(vec3(0.66 - ro.x, bridge - 0.26 - ro.y, z), vec3(0.09, 0.22, 0.16));
            }
        }

        // Conduit covers on the deck: a row of slabs with a gap every 1.6 units
        void hitRail(vec3 ro, vec3 rd, float x) {
            vec2 a = (vec2(x - 0.14, -1.92) - ro.xy) * invRay.xy;
            vec2 b = (vec2(x + 0.14, DECK_Y) - ro.xy) * invRay.xy;
            float enter = max(a.x, a.y);
            if (enter > min(b.x, b.y) * 1.01 + 0.01) return;
            float z = (floor((ro.z + rd.z * enter) / 1.6) + 0.5) * 1.6 - ro.z;
            hitBox(vec3(x - ro.x, -2.08 - ro.y, z), vec3(0.14, 0.16, 0.72));
            hitBox(vec3(x - ro.x, -2.08 - ro.y, z + 1.6), vec3(0.14, 0.16, 0.72));
        }

        // The nearest surface beyond a distance
        Hit trace(vec3 ro, vec3 rd, float from) {
            float side = rd.x >= 0.0 ? 1.0 : -1.0;
            ro.x *= side;
            rd.x = max(abs(rd.x), 1e-5);
            rd.y = abs(rd.y) < 1e-5 ? 1e-5 : rd.y;
            invRay = 1.0 / rd;
            sideways = abs(rd);
            perPixel = sideways * sqrt(max(1.0 - rd * rd, 0.0)) / vEye.w;
            beyond = from;
            near = Hit(1e3, 1.0, vec3(0.0), vec3(0.0));
            if (rd.y < 0.0) {
                float deck = (DECK_Y - ro.y) * invRay.y;
                near = Hit(deck, 1.0, vec3(-1e3, deck, -1e3), vec3(1e4, 1e3, 1e4));
                hitBox(vec3(-ro.x, -2.14 - ro.y, 20.0), vec3(0.16, 0.10, 40.0));
                hitRail(ro, rd, 0.42);
                if (ro.x < -0.28) hitRail(ro, rd, -0.42);
            }

            // Skip the empty aisle: nothing on the walls reaches inside x = 0.96, no bridge hangs below y = 1.59.
            float first = (0.96 - ro.x) * invRay.x;
            float last = FARTHEST;
            if (rd.y > 0.0) {
                first = min(first, (1.59 - ro.y) * invRay.y);
                last = min(last, (3.51 - ro.y) * invRay.y);
            }
            float cz = floor((ro.z + rd.z * max(first, from) - 0.021) / BAY);
            for (int i = 0; i < 12; i++) {
                if ((cz * BAY - 0.021 - ro.z) * invRay.z > min(last, near.t)) break;
                hitBay(ro, cz, side);
                cz += 1.0;
            }
            return near;
        }

        vec3 shade(Hit h, vec3 rd, vec3 sky, float mist) {
            vec3 pos = vEye.xyz + rd * h.t;
            float side = pos.x >= 0.0 ? 1.0 : -1.0;

            // The face the ray came through, blended with the next one where their edge crosses the pixel
            vec3 axis = step(vec3(h.t), h.enters);
            if (axis.y > 0.5) axis = vec3(0.0, 1.0, 0.0);
            vec3 rest = h.enters - axis * 1e5;
            float second = max(max(rest.x, rest.y), rest.z);
            vec3 next = step(vec3(second), rest);
            float share = min(0.5 + (h.t - second) * dot(next, perPixel) / h.t, 1.0);
            vec3 n = normalize(mix(next, axis, share) * vec3(-sign(rd.x), -sign(rd.y), -1.0));
            float leave = min(min(h.leaves.x, h.leaves.y), h.leaves.z);
            float edge = min((leave - h.t) * dot(1.0 - step(vec3(leave * 1.00001), h.leaves), sideways), (h.t - second) * dot(next, sideways));

            // Where the pixel lies on the armor, and how far the next pixels to the right and above lie from it
            float s = h.t / length(vRay);
            float facing = dot(axis, vRay);
            facing = abs(facing) < 1e-4 ? 1e-4 : facing;
            vec3 dx = s * (vRight - vRay * dot(axis, vRight) / facing);
            vec3 dy = s * (vUp - vRay * dot(axis, vUp) / facing);
            vec2 wall = axis.x > 0.5 ? pos.zy : (axis.y > 0.5 ? pos.zx : pos.xy);
            vec2 wallDx = axis.x > 0.5 ? dx.zy : (axis.y > 0.5 ? dx.zx : dx.xy);
            vec2 wallDy = axis.x > 0.5 ? dy.zy : (axis.y > 0.5 ? dy.zx : dy.xy);
            vec2 tile = floor(wall / 1.6);
            vec4 mixUp = cellRandom(tile + side * axis.x * 19.0 + axis.y * 71.0);
            vec4 armor = textureGrad(uBake, wall / 1.6 + floor(mixUp.xy * 4.0) * 0.25, wallDx / 1.6, wallDy / 1.6);

            float cz = floor(pos.z / BAY);
            float lz = pos.z - (cz + 0.5) * BAY;
            vec4 r = cellRandom(vec2(cz, side));
            float ax = abs(pos.x);

            // Corners and undersides get less light.
            float wallX = 1.48 + 0.30 * r.x;
            float open = 0.30 + 0.70 * smoothstep(0.0, 1.1, axis.y > 0.5 ? wallX - ax : pos.y - DECK_Y);
            float ribGap = abs(lz) - (0.28 + 0.30 * r.z);
            vec2 ledge = vec2(pos.y - (1.35 * r.y - 0.45), lz + (r.x - 0.5) * 0.65);
            if (axis.x > 0.5 && ax > wallX - 0.02) {
                open *= 1.0 - 0.55 * exp(-max(ribGap, 0.0) * 5.0) * smoothstep(0.0, 0.3, 1.35 + 1.45 * r.x - pos.y);
                vec2 beside = max(abs(ledge) - vec2(0.11 + 0.06 * r.x, 0.68 + 0.35 * r.z), 0.0);
                beside.x *= ledge.x < 0.0 ? 0.45 : 1.6;
                open *= 1.0 - 0.60 * exp(-length(beside) * 5.5);
            }

            // Cold starlight from the upper right, metal edges, light scattered up from the chasm
            const vec3 KEY = vec3(0.5103, 0.7960, -0.3266);
            float key = max(dot(n, KEY) + (armor.g - 0.5) * 1.2, 0.0) * mix(0.45, 1.0, smoothstep(-2.0, 1.5, pos.y));
            float gloss = max(dot(n, normalize(KEY - rd)), 0.0);
            gloss *= gloss;
            gloss *= gloss;
            gloss *= gloss;
            gloss = gloss * gloss * gloss * 0.9 * armor.r;
            float graze = 1.0 - max(dot(n, -rd), 0.0);
            graze = graze * graze * graze * 0.42;
            float width = max(0.007, vEye.w * h.t);
            float bevel = (1.0 - smoothstep(0.3 * width, 1.3 * width, edge)) * 0.007 / width;
            float upBounce = max(-n.y, 0.0) * 0.28 + max(dot(n, vec3(0.0, -0.35, -0.92)), 0.0) * 0.18;

            vec3 hull = mix(uBg * 0.80, uPrimary * 0.30, 0.38) * (0.25 + 1.15 * armor.r);
            vec3 col = hull * (0.24 + 1.15 * key) * open
                + mix(uPrimary, uAccent, 0.60) * ((gloss + graze * (0.35 + 0.9 * armor.r)) * open + bevel * (0.06 + 0.20 * max(n.y + 0.3, 0.0)))
                + uPrimary * 0.20 * upBounce;

            vec3 plasma = mix(uSecondary, uAccent, 0.24) * (1.39 + 0.46 * sin(pos.z * 0.95 - uTime * 1.768));
            if (axis.x > 0.5) {
                // Windows, one lit hangar slit in some bays, and a slow warning beacon
                float far = exp(-h.t * 0.065);
                if (armor.a > 0.004 && pos.y > -1.80 && pos.y < 2.25) {
                    float warm = step(0.70, cellRandom(floor(wall * vec2(7.5, 15.0)) + 53.0).x);
                    col += mix(uAccent, uPrimary, warm) * armor.a * far * 1.7;
                }
                if (r.w > 0.65) {
                    float soft = 0.005 + vEye.w * h.t;
                    float bay = (1.0 - smoothstep(0.045 - soft, 0.045 + soft, abs(pos.y - (r.w - 0.65) * 2.6 + 0.15)))
                        * (1.0 - smoothstep(0.37 - soft, 0.37 + soft, abs(lz)));
                    col += mix(uPrimary, uAccent, 0.65) * bay * (0.35 + 0.75 * smoothstep(0.1, 0.25, abs(fract(pos.z * 6.0) - 0.5))) * far;
                }
                float blink = smoothstep(0.55, 1.0, sin(uTime * 2.5 + r.z * TAU));
                col += uSecondary * exp(-length(vec2(lz / BAY, pos.y - 1.18)) * 30.0) * blink * 1.25;

                // Crimson plasma in the lower wall channel, and its glow on the armor around it
                float gap = abs(pos.y + 1.18);
                if (gap < 1.6) {
                    float dash = 0.45 + 0.55 * smoothstep(0.15, 0.28, fract(pos.z * 0.625));
                    col += plasma * exp(-gap * 28.0) * dash + uSecondary * exp(-gap * 2.8) * 0.22 * open * (0.6 + 0.7 * armor.r);
                }
            }

            if (pos.y < -1.75) {
                // The twin conduits along the deck
                float gap = abs(ax - 0.28);
                float low = 1.0 - smoothstep(-2.24, -1.75, pos.y);
                col += plasma * exp(-gap * 28.0) * low * 1.1
                    + uSecondary * exp(-gap * 3.2) * low * 0.28 * open * (0.6 + 0.7 * armor.r);
                // The polished deck mirrors the bright end of the canyon.
                col += mix(uPrimary, uAccent, 0.28) * max(n.y, 0.0) * mist * armor.r * 0.45;
            }

            // Mist, thicker toward the glowing end of the chasm
            vec3 fog = mix(uBg * 0.75 + uPrimary * 0.16, mix(uPrimary, uAccent, 0.30) * 0.50, mist);
            col = mix(col, fog, min(1.0 - exp(-h.t * h.t * 0.0020), 0.96));
            return mix(col, sky, smoothstep(12.0, FARTHEST, h.t));
        }

        vec3 openSky(vec3 rd) {
            vec3 sky = uBg * 0.45 + uPrimary * 0.12 * (1.0 - smoothstep(-0.15, 0.45, rd.y));
            float pixel = vEye.w;
            if (rd.y > 0.0) sky += (farStars(rd.xy, 24.0, 0.22, pixel) * 1.1 + farStars(rd.xy + 0.27, 42.0, 0.13, pixel) * 0.7) * smoothstep(0.0, 0.22, rd.y);

            const float MOON = 0.155;
            vec2 m = (rd.xy - vec2(0.07, 0.27) + uParallax * vec2(0.007, 0.0056)) / MOON;
            float r = length(m);
            if (r < 2.4) {
                float sunward = smoothstep(-0.9, 0.8, dot(m, vec2(0.8, 0.6)));
                float halo = exp(-max(r - 1.0, 0.0) * 5.0) * (1.0 - smoothstep(1.5, 2.4, r));
                sky += mix(uPrimary, uAccent, 0.55) * halo * sunward * 0.34;
                float disc = clamp((1.0 - r) * MOON / pixel + 0.5, 0.0, 1.0);
                if (disc > 0.0) {
                    float lit = textureLod(uBake, 0.5 + 0.48 * m, max(log2(pixel / MOON * 491.0), 0.0)).b;
                    vec3 moon = uBg * 0.25 + mix(uPrimary, uAccent, 0.62) * lit * lit * 1.15;
                    sky = mix(sky, moon, disc);
                }
            }
            return sky;
        }

        // Soft beam of a searchlight that stands at the origin and points along dir
        float searchlight(vec2 p, vec2 dir, float narrow, float fade) {
            float along = dot(p, dir);
            float across = dot(p, vec2(dir.y, -dir.x));
            return exp(-abs(across) * narrow / max(0.35 + along, 0.25) - max(along, 0.0) * fade) * smoothstep(-0.2, 0.55, along);
        }

        // Courier shuttle at distance z: engine light, a soft halo and a thin trail, trailLength units long in space
        vec3 shuttle(vec2 place, float z, float trailLength, float reach, vec3 tint) {
            vec2 d = vView - place;
            float size = 0.0030 + 0.018 / z;
            if (z > reach || dot(d, d) > 0.04) return vec3(0.0);
            vec2 vanishing = vec2(vRight.z, vUp.z) / vEye.w;
            vec2 trail = (place - vanishing) * trailLength / (z - trailLength);
            float k = clamp(dot(d, trail) / max(dot(trail, trail), 1e-8), 0.0, 1.0);
            float gap = length(d - trail * k) / size;
            if (gap > 5.0) return vec3(0.0);
            float show = smoothstep(3.4, 6.0, z) * (1.0 - smoothstep(20.0, 28.0, z)) * (1.0 - gap * 0.2);
            float r = length(d) / size;
            return (vec3(1.6) * exp(-3.3 * r * r) + tint * (0.45 * exp(-1.3 * r) + 0.5 * exp(-gap * 4.0) * (1.0 - k))) * show;
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            vec3 rd = normalize(vRay);
            Hit front = trace(vEye.xyz, rd, 0.0);

            // Glowing mist at the end of the canyon
            float mist = exp(-length(vec2(rd.x * 2.4, (rd.y + 0.06) * 2.2)) * 3.8);
            float beacon = exp(-abs(rd.x) * 38.0) * smoothstep(-0.24, -0.02, rd.y) * (1.0 - smoothstep(-0.02, 0.14, rd.y));
            vec3 glow = mix(uPrimary, uAccent, 0.28) * mist * 0.58 + mix(uSecondary, uAccent, 0.55) * beacon * 0.62;

            float reach = min(front.t, FARTHEST);
            vec3 sky = glow + uBg * 0.45;
            if (front.t > 12.0 || front.cover < 1.0) sky = glow + openSky(rd);
            vec3 col = sky;
            if (front.t < FARTHEST) {
                // Where an edge covers only a part of the pixel, what is behind it shows as well.
                if (front.cover < 1.0) {
                    Hit behind = trace(vEye.xyz, rd, front.t);
                    if (behind.t < FARTHEST) col = shade(behind, rd, sky, mist);
                }
                col = mix(col, shade(front, rd, sky, mist), front.cover);
            }

            // Searchlights sweeping slowly through the mist
            float beams = searchlight(vView - vec2(-0.34, 0.12), vec2(vBeams.y, vBeams.x), 18.0, 1.9) * 0.15
                + searchlight(vView - vec2(0.36, -0.04), vec2(vBeams.w, vBeams.z), 20.0, 2.2) * 0.11;
            col += mix(uPrimary, uAccent, 0.58) * beams * smoothstep(2.0, 14.0, reach);

            vec3 leaving = mix(uSecondary, uAccent, 0.30);
            vec3 coming = mix(uPrimary, uAccent, 0.72);
            col += shuttle(vLeaving.xy, vShuttleZ.x, 1.1, reach, leaving) + shuttle(vLeaving.zw, vShuttleZ.y, 1.1, reach, leaving)
                + shuttle(vComing.xy, vShuttleZ.z, -1.1, reach, coming) + shuttle(vComing.zw, vShuttleZ.w, -1.1, reach, coming);

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
