package com.aether.livewall.render

/** Procedural scenes in short-edge units. Each program shares the editor and touch transforms. */
object NatureShaders {
    private val NATURE = """
        const float TAU = 6.2831853;

        mat2 turn(float a) {
            float c = cos(a), s = sin(a);
            return mat2(c, s, -s, c);
        }

        float sq(float x) { return x * x; }

        float pixel() {
            return 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));
        }

        // Leave room for the gallery controls on a tall phone. Recenter on wide displays.
        float portrait() {
            return smoothstep(1.0, 2.0, uResolution.y / uResolution.x);
        }

        float inside(float distanceToEdge, float blur) {
            return 1.0 - smoothstep(-blur, blur, distanceToEdge);
        }

        // One particle per moving cell, with clearance at the edges for a soft halo. seed = whole number.
        float motes(vec2 p, float density, float speed, float size, float seed) {
            vec2 q = p * density - vec2(0.0, uTime * speed);
            vec2 cell = floor(q);
            vec2 random = cellRandom(cell + seed).xy;
            float h = random.x;
            vec2 center = 0.24 + 0.52 * random;
            // Beyond this the halo is too faint to see.
            float rise = q.y - cell.y - center.y;
            if (abs(rise) > 0.30) return 0.0;
            center.x += 0.09 * sin(uTime * 0.61 + h * 43.0);
            float d = length(vec2(q.x - cell.x - center.x, rise));
            float radius = size * (0.45 + 0.55 * h);
            float pulse = 0.56 + 0.44 * sin(h * 67.0 + uTime * (0.7 + h * 0.8));
            float core = inside(d - radius, max(radius * 0.6, pixel() * density));
            return (core + 0.15 * exp(-d * 22.0)) * pulse * h;
        }
    """.trimIndent()

    private val OUTPUT = """
        void main() {
            vec2 p = toCentered(vUv);
            vec3 col = scene(p, uTime, uParallax);
            col += 0.9 * applyTouchRipples(toScreenCentered(vUv));
            fragColor = vec4(finalizeColor(col, p), 1.0);
        }
    """.trimIndent()

    private fun shader(body: String) =
        AetherShaders.COMMON_HEADER + "\n" + NATURE + "\n" + body.trimIndent() + "\n" + OUTPUT

    internal val MIRROR_PINES_MAP = SceneMaps.map(512, 512, body = """
        // R: face of the full moon, its disc touching the borders. G: gullies of a mountain side, tileable.

        // Round pits with a bright rim, one per cell.
        float craters(vec2 uv, float count, float seed) {
            vec2 q = uv * count;
            vec2 cell = floor(q);
            float v = 0.0;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    vec2 c = cell + vec2(float(i), float(j));
                    vec3 r = cellRand(c, vec2(count), seed);
                    float d = length(q - c - r.xy) / (0.08 + 0.30 * r.z * r.z);
                    v += (0.8 * exp(-9.0 * (d - 1.0) * (d - 1.0)) - 0.6 * (1.0 - smoothstep(0.5, 1.0, d))) * (0.3 + 0.7 * r.z);
                }
            }
            return v;
        }

        // A lava plain at c with radius r.
        float plain(vec2 p, vec2 c, float r) {
            return 1.0 - smoothstep(0.55 * r, 1.25 * r, length(p - c));
        }

        float slopes(vec2 uv) {
            vec2 q = uv + 0.035 * vec2(tileFbm(uv, vec2(5.0), 5, 0.65, 40.0), tileFbm(uv, vec2(5.0), 5, 0.65, 50.0));
            return tileRidge(q, vec2(6.0, 4.0), 7, 0.66, 60.0);
        }

        void main() {
            vec2 p = vUv * 2.0 - 1.0;
            float r = min(length(p), 0.999);
            // Seen from the side the ground is squeezed towards the limb.
            vec2 ground = p * asin(r) / max(r, 0.01) * 0.30 + 0.5;
            vec2 bent = p + 0.13 * vec2(tileFbm(ground, vec2(7.0), 5, 0.6, 1.0), tileFbm(ground, vec2(7.0), 5, 0.6, 2.0));
            float seas = max(plain(bent, vec2(-0.32, 0.42), 0.30), plain(bent, vec2(-0.58, 0.05), 0.30));
            seas = max(seas, max(plain(bent, vec2(-0.36, -0.28), 0.22), 0.8 * plain(bent, vec2(-0.02, 0.10), 0.14)));
            seas = max(seas, max(plain(bent, vec2(0.18, 0.42), 0.21), plain(bent, vec2(0.36, 0.17), 0.21)));
            seas = max(seas, max(plain(bent, vec2(0.60, -0.02), 0.20), plain(bent, vec2(0.42, -0.18), 0.13)));
            seas = max(seas, plain(bent, vec2(0.71, 0.34), 0.13));
            seas *= 0.80 + 0.35 * tileFbm(ground, vec2(11.0), 5, 0.6, 5.0);
            float land = 0.80 + 0.10 * tileFbm(ground, vec2(19.0), 5, 0.65, 7.0)
                + 0.10 * craters(ground, 12.0, 11.0) + 0.09 * craters(ground, 27.0, 13.0) + 0.06 * craters(ground, 55.0, 17.0);
            float face = mix(land, 0.47 + 0.10 * tileFbm(ground, vec2(23.0), 4, 0.6, 9.0) + 0.05 * craters(ground, 31.0, 19.0), sat(seas));
            // Young craters throw bright rays across everything.
            for (int i = 0; i < 3; i++) {
                vec3 young = i == 0 ? vec3(-0.12, -0.70, 1.0) : i == 1 ? vec3(-0.33, 0.14, 0.42) : vec3(-0.62, 0.12, 0.30);
                vec2 to = bent * 0.35 + p * 0.65 - young.xy;
                float far = length(to) / young.z;
                float angle = atan(to.y, to.x + 1e-4) / TAU + 0.5;
                float rays = smoothstep(0.05, 0.55, tileFbm(vec2(angle, 0.3), vec2(13.0, 3.0), 3, 0.6, 21.0 + float(i)));
                face += young.z * (0.34 * exp(-far * 14.0) + 0.17 * rays * exp(-far * 2.4));
            }
            float rock = 0.5 + 1.3 * (slopes(vUv) - slopes(vUv + vec2(0.010, -0.010)));
            fragColor = vec4(sat(face * 0.85), sat(rock), 0.0, 1.0);
        }
    """)

    val MIRROR_PINES_FRAG = shader("""
        uniform highp sampler2D uBake;

        // A sawtooth of branch tips breaks up each tree silhouette.
        // soft = blur along the trunk; waves smear a reflection far more in height than in width.
        float pineLine(vec2 p, float span, float height, float seed, float soft) {
            float lane = p.x / span;
            float id = floor(lane);
            float h = height * (0.38 + 0.62 * hash21(vec2(id, seed)));
            float side = fract(lane) - 0.5 + 0.1 * sin(id * 17.0);
            float x = abs(side);
            float y = p.y / h;
            // Boughs hang, sit at uneven heights and do not match left and right.
            float bough = side < 0.0 ? 1.7 : 0.0;
            float branch = fract(y * 15.0 + x * 5.0 + 0.45 * sin(y * 19.0 + id * 5.0 + bough) + bough);
            float width = (1.0 - y) * (0.47 - 0.25 * branch - 0.07 * sin(y * 41.0 + id * 3.0 + bough * 2.0)) + 0.012;
            return inside((x - width) * span, pixel() + 0.15 * (soft - pixel())) * inside(p.y - h, soft);
        }

        vec3 scene(vec2 p, float t, vec2 par) {
            vec2 uv = p + par * 0.048 + vec2(0.0, mix(0.135, 0.058, portrait()));
            float depth = max(-uv.y, 0.0);
            vec2 q = vec2(uv.x, abs(uv.y));
            float wave = 0.0;
            // Height that one pixel takes in: on the lake the tilt of the waves sweeps it over the view.
            float soft = pixel();
            if (uv.y < 0.0) {
                // Project a second view of the sky onto the lake, displacing long, low waves that
                // crowd together towards the far shore.
                float near = 0.72 / (depth + 0.55);
                vec2 lake = vec2(uv.x * 8.0 * near, -118.1 * log(1.0 + depth * 1.818));
                float steep = 164.0 * near * pixel();
                wave = noise(lake + vec2(t * 0.43, t * 1.22)) - 0.5
                     + 0.55 * (noise(lake * 1.83 - vec2(t * 0.68, t * 1.4)) - 0.5) * (1.0 - smoothstep(0.25, 0.7, steep));
                float swing = 0.18 * smoothstep(0.0, 0.32, depth);
                q += vec2(0.22, 1.0) * wave * swing;
                soft += 0.55 * swing * steep;
            }

            vec2 sky = q - par * 0.034;
            vec2 m = sky - vec2(0.072, 0.385);
            float r = length(m);
            float edge = r - 0.163;
            float horizon = exp(-sky.y * 3.25);
            vec3 col = uBg * 0.62 + uSecondary * (0.028 + 0.16 * horizon);
            col += uPrimary * (0.28 * horizon + 0.18 * exp(-r * 4.5));
            col += uAccent * (0.24 * exp(-max(edge, 0.0) * 9.0) + 0.18 * exp(-abs(edge) * 52.0));
            if (uv.y >= 0.0) col += mix(uAccent, vec3(1.0), 0.55) * motes(sky, 15.0, 0.0, 0.016, 50.0) * 0.9;
            if (edge < soft) {
                float face = textureLod(uBake, m * 3.04 + 0.5, max(log2(soft * 1400.0), 0.0)).r;
                vec3 moon = mix(uAccent * uAccent, uAccent, smoothstep(-0.19, 0.12, m.y));
                moon *= 0.20 + 1.72 * face + 0.20 * exp(-abs(edge) * 92.0);
                col = mix(col, moon, inside(edge, soft));
            }
            float clouds = fbm4(sky * vec2(2.5, 16.0) + vec2(t * 0.034, 8.7));
            float mist = smoothstep(0.45, 0.79, clouds) * exp(-abs(sky.y - 0.32) * 3.5);
            col = mix(col, uSecondary * 0.12 + uPrimary * 0.18 + uAccent * 0.19, mist * 0.76);

            // A four-octave ridge has a known height envelope. Sample its
            // detailed silhouette only between the solid bank and open sky.
            float fog = exp(-q.y * 8.0) * (0.6 + 0.7 * clouds);
            vec3 land = mix(uSecondary, uPrimary, 0.40 + fog * 0.48);
            for (int i = 0; i < 4; ++i) {
                float k = float(i);
                float x = q.x + (k - 1.6) * par.x * 0.016;
                float slope = abs(x - 0.145 * sin(1.3 + k * 3.5));
                float base = 0.166 - 0.055 * k + slope * (0.32 - 0.048 * k);
                float amplitude = 0.29 - 0.062 * k;
                float tree = i < 2 ? 0.0 : (i == 2 ? 0.083 : 0.056 + 0.08 * smoothstep(0.2, 0.55, slope));
                if (q.y <= base + 0.44 * amplitude + tree + soft) {
                    float mask = 1.0;
                    if (q.y >= base - 0.5 * amplitude - soft) {
                        float n = fbm4(vec2(x * 4.2 + 1.7, 5.3 + k * 2.8));
                        float y = q.y - (base + (n - 0.5) * amplitude);
                        mask = inside(y, soft);
                        if (i >= 2 && y > -soft && y < tree + soft) {
                            mask = max(mask, pineLine(vec2(x, y), i == 2 ? 0.021 : 0.028, tree, 3.0 + k, soft));
                            mask = max(mask, pineLine(vec2(x + 0.12, y), 0.014, tree * 0.53, 9.0 + k, soft));
                        }
                    }
                    if (mask > 0.0) {
                        vec3 ridge = land * ((0.145 + fog * 0.44) * exp(-k * 0.64));
                        // Bare rock on the two far ranges, drowning in the haze of the valley.
                        if (i < 2) {
                            float rock = textureLod(uBake, vec2(x + 0.37 * k, q.y - 0.35 * slope) * (1.5 - 0.25 * k), max(log2(soft * 760.0), 0.0)).g;
                            ridge *= 1.0 + (rock - 0.5) * 1.5 * smoothstep(0.10, 0.30, q.y);
                        }
                        col = mix(col, ridge + uBg * 0.32, mask);
                    }
                }
            }
            col += uPrimary * 0.085 * exp(-q.y * 74.0);
            float shore = smoothstep(0.26, 0.50, abs(q.x + 0.02 + par.x * 0.035));
            if (shore > 0.0 && q.y < 0.44) {
                vec2 front = vec2(q.x + par.x * 0.035, q.y - 0.065 * shore);
                float silhouette = max(inside(front.y, soft),
                    pineLine(front, 0.079, 0.36 * shore, 9.1, soft));
                col = mix(col, uBg * 0.36, silhouette);
            }
            if (uv.y < 0.0) {
                float path = exp(-sq(m.x / (0.09 + 0.13 * depth)));
                float glint = smoothstep(0.22, 0.55, wave) * exp(-depth * 1.7);
                col *= (0.54 + wave * 0.35) * exp(-depth * 1.3);
                col += (uAccent * path * 1.55 + uPrimary * 0.105) * glint;
            }
            col += uAccent * motes(p + par * 0.10, 5.8, 0.083, 0.018, 4.0)
                 * exp(-abs(uv.y) * 3.2);
            return col;
        }
    """)

    val GLASSWING_FRAG = shader("""
        // Length of a wing in the direction a. arc runs from 0 on a vein to 1 halfway to the next one.
        float span(float a, float r, bool top, out float arc) {
            float radius;
            float sector;
            if (top) {
                float outline = 0.32 + 0.203 * smoothstep(-0.24, 0.67, a);
                float leading = 0.136 / max(sin(a - 0.42), 0.04);
                float blend = max(0.10 - abs(outline - leading), 0.0);
                radius = min(outline, leading) - 2.5 * sq(blend);
                radius = min(radius, 0.061 / max(sin(a - 0.78), 0.04));
                radius *= smoothstep(-0.38, -0.09, a) * (1.0 - smoothstep(0.94, 1.30, a));
                sector = a * 8.7 + 0.4 * sin(6.0 * r) + 0.34;
            } else {
                radius = (0.323 - 0.034 * sin(a * 3.0))
                    * smoothstep(-1.53, -1.14, a) * (1.0 - smoothstep(-0.24, 0.32, a));
                radius += 0.124 * exp(-sq((a + 1.04) * 17.0));
                sector = a * 7.5 + 0.7 * r;
            }
            arc = abs(fract(sector) - 0.5) * 2.0;
            return radius - sq(arc) * (top ? 0.009 : 0.019);
        }

        // The forewing and hindwing use separate fans of veins radiating from the thorax.
        // squeeze = how much narrower the folded wing looks on the screen.
        vec3 wing(vec3 back, vec2 q, bool top, float shine, float squeeze) {
            // Angular and radial limits include the soft outer halo.
            if (dot(q, q) > (top ? 0.300 : 0.256)) return back;
            if (top ? (q.y < -0.40 * q.x - 0.001) : (q.y > 0.34 * q.x + 0.001)) return back;
            float r = max(length(q), 0.0001);
            float a = atan(q.y, max(q.x, 0.0001)) + (top ? 0.0 : 0.5 * r * r);
            float arc;
            float radius = span(a, r, top, arc);
            float edge = r - radius;
            if (edge > 0.16 || radius <= 0.001) return back;
            // The outline runs almost radially in places. Its slope turns the difference into a distance on the screen.
            float unused;
            float turning = (span(a + 0.004, r, top, unused) - radius) / 0.004;
            vec2 slope = q * (top ? 1.0 : 1.0 - turning * r) - vec2(-q.y, q.x) * turning / r;
            float steep = max(length(slope * vec2(1.0 / squeeze, 1.0)) / r, 0.5);
            float halo = 0.054 * (1.0 - smoothstep(0.02, 0.08, edge));
            edge /= steep;
            if (edge > 0.040) return back;
            // The trim gets thinner than a pixel along such edges.
            float trim = 1.0 - smoothstep(2.0, 5.0, steep);
            float aa = pixel();
            float x = r / radius;
            float ripple = sin(16.0 * a + 7.0 * r);
            float glass = 0.5 + 0.5 * cos(6.9 * x - 2.2 * a + 0.48 * ripple + shine);
            vec3 hue = mix(uSecondary, uPrimary, glass);
            float luster = 0.48 + 0.43 * sin(7.8 * a + 11.0 * x + shine);
            float scales = noise(q * vec2(300.0, 340.0));
            vec3 pane = hue * (0.34 + luster * 0.76 + 0.19 * scales);
            pane *= 0.62 + 0.38 * arc;
            pane += uPrimary * 0.37 * exp(-sq(13.0 * (x - 0.63 + 0.07 * ripple)));

            // Dark outer border, fine cutwork, a row of pearl spots and scalloped gold trim.
            float border = smoothstep(0.68, 0.81, x + 0.045 * ripple + sq(arc) * 0.06);
            pane *= 1.0 - 0.93 * border;
            float vein = (1.0 - arc) * r * 0.066;
            float cell = abs(r - (top ? 0.157 : 0.102) + 0.009 * sq(arc) + 0.024 * sin(a * 4.0));
            vein = min(vein, cell);
            pane *= 1.0 - 0.95 * inside(vein - 0.0021, pixel());
            pane += uPrimary * 0.17 * exp(-abs(vein - 0.004) * 570.0);
            float dotDist = length(vec2((x - 0.855 - 0.04 * ripple) * 13.0, arc * 1.45));
            pane += uAccent * (0.56 + 0.52 * glass) * inside(dotDist - 0.43, 0.12) * trim;
            pane += uPrimary * (0.24 + 0.36 * luster) * exp(-sq(80.0 * (x - 0.955 + 0.014 * sq(arc)))) * trim;
            pane += uAccent * 0.62 * exp(-abs(edge + 0.0008) / (0.0014 + 0.55 * aa));
            pane *= smoothstep(0.0, 0.077, r);
            return mix(back, pane, inside(edge, aa)) + hue * halo * exp(-abs(edge) * 95.0);
        }

        vec3 scene(vec2 p, float t, vec2 par) {
            vec2 sky = p + 0.026 * par;
            float haze = fbm4(sky * 2.6 + vec2(4.0, t * 0.038));
            vec2 center = vec2(0.025 * sin(t * 0.48), 0.251 * portrait() + 0.042 * sin(t * 0.82));
            vec2 pos = p + 0.074 * par - center;
            float aura = exp(-dot(pos, pos) * 4.7);
            vec3 col = uBg * 0.61 + mix(uSecondary, uPrimary, haze) * (0.02 + 0.22 * aura) * haze;
            col += uSecondary * motes(sky, 3.6, 0.065, 0.116, 25.0) * 0.13;
            col += uPrimary * motes(sky, 7.0, 0.16, 0.027, 39.0) * 0.34;

            vec2 q = turn(-0.16 + 0.16 * sin(t * 0.43) + 0.18 * par.x) * pos;
            if (dot(q, q) < 0.36) {
                // Fold around the body axis with a delayed stroke at the tips.
                float flap = sin(t * 2.13 - abs(q.x) * 1.44) + 0.24 * sin(t * 4.26);
                float hinge = 0.49 + 0.40 * flap + sign(q.x) * (0.09 * sin(t * 0.72) + 0.24 * par.x);
                float squeeze = max(cos(hinge), 0.47);
                vec2 w = vec2(abs(q.x) / squeeze, q.y);
                w.y -= 0.094 * sin(hinge) * w.x;
                float shine = 2.2 * hinge + sin(0.88 * t) - q.x * 2.2;
                col = wing(col, w + vec2(0.0, 0.008), false, shine, squeeze);
                col = wing(col, w - vec2(0.0, 0.031), true, shine, squeeze);
                if (abs(q.x) < 0.084 + pixel()) {
                    float y = q.y + 0.028;
                    float body = length(vec2(q.x, y * 0.139)) - 0.014;
                    body = min(body, length(q - vec2(0.0, 0.055)) - 0.016);
                    float f = clamp((q.y - 0.058) / 0.155, 0.0, 1.0);
                    float feeler = length(vec2(abs(q.x) - (0.006 + f * (0.016 + 0.051 * f)),
                        q.y - 0.058 - f * 0.155)) - 0.0013;
                    body = min(body, min(feeler, length(vec2(abs(q.x) - 0.073, q.y - 0.213)) - 0.004));
                    vec3 velvet = uBg + uSecondary * (0.055 + 0.17 * smoothstep(0.002, 0.014, -body));
                    velvet += uAccent * exp(-abs(body) * 620.0) * 0.72;
                    col = mix(col, velvet, inside(body, pixel()));
                }
            }
            col += uAccent * motes(p + 0.12 * par, 6.4, 0.24, 0.013, 53.0) * 1.14;
            return col;
        }
    """)

    val EMBER_LOTUS_FRAG = shader("""
        vec3 scene(vec2 p, float t, vec2 par) {
            vec2 base = p - vec2(0.0, 0.273 * portrait());
            vec2 q = base + par * 0.061;
            q.y *= 1.07;
            float r = length(q);
            float a = atan(q.y, q.x + 0.000001);
            float bloom = 0.5 + 0.5 * sin(t * 0.58);
            vec2 silk = base + par * 0.022;
            silk.x += 0.19 * sin(4.0 * silk.y + 0.26 * t);
            float wisps = fbm4(silk * vec2(5.8, 1.85) - vec2(0.0, t * 0.064));
            vec3 col = uBg * 0.75 + uSecondary * sq(wisps) * 0.153;
            col += uPrimary * (0.12 + 0.18 * wisps) * exp(-r * r * 6.2);
            col += uAccent * motes(base + par * 0.022, 4.4, 0.15, 0.062, 163.0) * 0.19;

            // Staggered whorls open from the outside in. Each curved rib is a local polar axis.
            if (r < 0.60) {
                for (int i = 0; i < 6; ++i) {
                    float k = float(i);
                    float phase = t * 0.58 - k * 0.64;
                    float reach = (0.445 - 0.061 * k) * (1.0 + 0.11 * sin(phase));
                    // Each successive whorl is shorter, including at peak bloom.
                    if (r > reach + 0.045) break;
                    float x = r / reach;
                    float count = 12.0 - k;
                    float bend = 0.25 * sq(1.0 - x) + 0.11 * cos(phase) * x;
                    float angle = a + bend - 2.4 * k + 0.046 * t + 0.035 * sin(a * 3.0 - phase);
                    float v = fract(angle * count / TAU + 0.5) * 2.0 - 1.0;
                    float side = abs(v);
                    float edge = (x - 1.0 + (0.10 + 0.33 * side) * side) * reach;
                    float aa = pixel() * (1.0 + 1.9 * side);
                    float rim = exp(-abs(edge) / (0.0021 + aa * 0.4));
                    float fold = 0.5 + 0.5 * sin(3.5 * v - x * 4.4 + k);
                    float light = 0.7 + 0.3 * cos(a - 1.9 + v * 1.9 + par.x);
                    float veins = sin(53.0 * v + 5.0 * x + 1.7 * sin(v * 12.0)) * 0.5
                                + sin(28.0 * v - 3.0 * x) * 0.5;
                    float glint = exp(-sq((v + 0.24 * sin(phase + 3.0 * x)) * 16.0));
                    vec3 baseColor = mix(uSecondary, uPrimary, smoothstep(-0.1, 4.8, k + 0.8 * fold));
                    vec3 petal = mix(baseColor * 0.86, uPrimary, smoothstep(0.72, 1.04, x));
                    petal *= (0.35 + 0.72 * fold + 0.15 * veins) * light * (1.0 - 0.8 * side);
                    petal *= smoothstep(0.24, 0.95, x);
                    petal += mix(uPrimary, uAccent, k * 0.16) * glint * 0.22 * x;
                    petal += mix(baseColor, uAccent, 0.12 * k) * exp(-abs(edge) * 42.0) * 0.53;
                    petal += mix(uPrimary, uAccent, 0.2 + 0.15 * k) * rim * light * (0.4 + 0.96 * x);
                    // Shadow of this whorl on the one below.
                    col *= 1.0 - 0.68 * exp(-max(edge, 0.0) * 46.0);
                    col = mix(col, petal, inside(edge, aa)) + uPrimary * rim * 0.17;
                }
            }

            // Two rows of gently swaying, pollen-tipped filaments.
            if (r < 0.14) {
                vec2 heart = q + 0.013 * par;
                float d = length(heart);
                float theta = atan(heart.y, heart.x + 0.000001);
                for (int i = 0; i < 2; ++i) {
                    float k = float(i);
                    float n = 23.0 - k * 6.0;
                    float fan = (theta + k + 1.8 * d + 0.08 * sin(t + 4.0 * theta) - t * 0.08) * n / TAU;
                    float tip = 0.066 - k * 0.021 + 0.012 * sin(floor(fan) * TAU * 8.0 / n + t * 0.75);
                    float line = abs(fract(fan) - 0.5) * d * TAU / n;
                    float bead = length(vec2(line, d - tip));
                    col += uAccent * 0.47 * inside(line - 0.0011, pixel()) * inside(d - tip, pixel());
                    col += uAccent * 1.72 * exp(-sq(bead * 226.0));
                }
                col += mix(uAccent, vec3(1.0), 0.28) * (1.3 + bloom * 0.55) * exp(-sq(27.0 * d));
            }
            col += uAccent * motes(p + par * 0.105, 8.0, 0.19, 0.022, 58.0) * 0.87;
            return col;
        }
    """)

    internal val KOI_CURRENT_MAP = SceneMaps.map(512, 512, body = """
        // R and G: two nets of sunlight focused by ripples. B: broad patches of brighter water. A: mottled leaf.
        float net(vec2 uv, float count, float seed) {
            vec2 bent = uv + 0.030 * vec2(tileNoise(uv * 5.0, vec2(5.0), seed), tileNoise(uv * 5.0, vec2(5.0), seed + 3.0))
                + 0.010 * vec2(tileNoise(uv * 15.0, vec2(15.0), seed + 5.0), tileNoise(uv * 15.0, vec2(15.0), seed + 7.0));
            vec3 c = tileCells(bent, vec2(count), seed + 9.0);
            float gap = c.y - c.x;
            return 0.75 * exp(-gap * 15.0) + 0.42 * exp(-gap * 4.0);
        }

        void main() {
            float patches = 0.5 + 0.8 * tileFbm(vUv, vec2(3.0), 3, 0.45, 70.0);
            float leaf = 0.5 + 0.5 * tileFbm(vUv, vec2(6.0), 6, 0.62, 80.0);
            fragColor = vec4(sat(net(vUv, 7.0, 10.0)), sat(net(vUv, 8.0, 40.0)), sat(patches), sat(leaf));
        }
    """)

    val KOI_CURRENT_VERT = AetherShaders.vertex("""
        flat out vec4 vHeading;    // cosine and sine of each fish's place on the circle
        flat out vec4 vRing[3];    // rain rings: centre, radius, brightness

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float orbit = -0.31 * uTime - 0.15 * sin(0.6 * uTime);
            vec2 a = vec2(orbit, orbit + 0.18 * sin(uTime * 0.62));
            vHeading = vec4(cos(a.x), sin(a.x), -cos(a.y), -sin(a.y));
            for (int i = 0; i < 3; i++) {
                float tick = uTime * 0.18 + float(i) * 0.333;
                float age = fract(tick);
                // A sequence that spreads the drops evenly over the pond.
                float drop = floor(tick) * 3.0 + float(i);
                vec2 at = (fract(drop * vec2(0.7548777, 0.5698403)) - 0.5) * vec2(0.82, 1.32);
                vRing[i] = vec4(at, 0.31 * age, age * (1.0 - age) * (1.0 - age) * 1.56);
            }
        }
    """)

    val KOI_CURRENT_FRAG = shader("""
        uniform highp sampler2D uBake;

        flat in vec4 vHeading;
        flat in vec4 vRing[3];

        // A translucent fan with rays following the bend of the fin.
        vec3 fin(vec3 water, vec3 pigment, float across, float along) {
            float edge = abs(across) + 4.0 * sq(along - 0.5) - 1.0;
            float rays = 0.5 + 0.5 * cos(across * 18.0 / (0.30 + 0.75 * max(along, 0.0)));
            vec3 silk = mix(pigment, uAccent, 0.31 + 0.30 * rays);
            return mix(water, silk * (0.42 + 0.28 * rays), inside(edge, pixel() * 23.0) * 0.67);
        }

        vec3 koi(vec3 water, vec2 q, float t, float id) {
            // Unroll the swimming arc into distance from the nose and distance from the spine.
            const float orbit = 0.246;
            float angle = atan(q.y, q.x + 0.000001);
            float s = -angle * orbit;
            if (s < -0.012 || s > 0.62) return water;
            float beat = t * 2.8 - s * 13.0 + id * 2.6;
            float bend = (0.007 + 0.145 * s * s) * sin(beat);
            float x = length(q) - orbit - bend - 0.022 * sin(t * 0.72 - s * 5.0 + id);
            float ax = abs(x);
            if (ax > 0.19) return water;
            vec3 red = uPrimary * mix(uPrimary, vec3(1.0), 0.46);
            vec3 pearl = mix(uAccent, vec3(1.0), 0.42);
            vec3 silk = mix(red, pearl, 0.22 + id * 0.63);
            float aa = pixel();
            vec3 col = water;
            // Paired pectoral and pelvic fins open and close out of phase.
            float spread = 0.088 + 0.013 * sin(beat + sign(x) * 0.7);
            float u = (s - 0.085) / 0.155;
            col = fin(col, silk, (ax - 0.044 - u * spread) / 0.047, u);
            float v = (s - 0.23) / 0.105;
            col = fin(col, silk, (ax - 0.012 - v * 0.068) / 0.029, v);

            // The tail forks into two streaming lobes with a flexible, ribbed membrane.
            float z = (s - 0.35) / 0.237;
            if (z > 0.0) {
                float w = ax - (0.003 + z * 0.06);
                float d = abs(w) - (0.014 + 0.032 * sin(3.5 * z) - 0.014 * z);
                float rib = 0.5 + 0.5 * sin(x * 240.0 / (z + 0.34) + 2.0 * sin(beat));
                vec3 tail = mix(silk, pearl, 0.15 + 0.51 * z) * (0.56 + 0.25 * rib);
                col = mix(col, tail, inside(d, aa * 1.6) * (0.91 - 0.36 * z) * smoothstep(0.0, 0.054, z));
            }
            if (s > 0.405) return col;

            float taper = smoothstep(0.112, 0.41, s);
            float width = mix(0.075, 0.012, taper) * sqrt(max(0.0, 1.0 - sq(max(0.108 - s, 0.0) / 0.108)));
            float edge = max(ax - width, max(-s, s - 0.39));
            if (edge > aa * 2.0) return col;
            float side = x / max(0.001, width);
            float roundness = sqrt(max(0.0, 1.0 - sq(side)));
            vec2 skin = vec2(x, s);
            float spots = noise(skin * 24.0 + 5.9 * id) + 0.27 * noise(skin * 56.0 + 7.2 * id);
            float mask = smoothstep(0.465 + 0.30 * id, 0.545 + 0.30 * id, spots);
            mask = max(mask, inside(length(skin - vec2(0.0, 0.058)) - 0.038, 0.003));
            vec3 body = mix(pearl, red, mask);
            float ink = smoothstep(0.80, 0.89, noise(skin * 33.0 + 13.1 + id));
            body = mix(body, uBg + uSecondary * 0.06, ink);
            // Staggered rows of reflective scales, fading out at the gill plates.
            vec2 grid = vec2(x * 68.0, s * 79.0);
            grid.x += 0.5 * mod(floor(grid.y), 2.0);
            float scales = length(vec2(fract(grid.x) - 0.5, fract(grid.y) * 0.73));
            float flicker = exp(-sq((scales - 0.62) * 11.0)) * smoothstep(0.10, 0.14, s);
            body *= (0.26 + 0.66 * roundness + 0.12 * side) * (0.93 + 0.24 * flicker);
            body += pearl * (0.086 * exp(-sq((side - 0.29) * 4.0)) + flicker * 0.046);
            body *= 1.0 - 0.37 * exp(-abs(s - 0.115 + 0.041 * sq(side)) * 410.0);
            float eye = length(vec2(ax - 0.050, s - 0.055));
            body = mix(body, uAccent, inside(eye - 0.009, aa));
            body = mix(body, uBg, inside(eye - 0.0065, aa));
            body += vec3(0.86) * exp(-sq(420.0 * length(vec2(ax - 0.051, s - 0.053))));
            body += silk * 0.15 * exp(-abs(edge) * 215.0);
            return mix(col, body, inside(edge, aa) * (1.0 - smoothstep(0.363, 0.39, s)));
        }

        vec3 lily(vec3 water, vec2 p, float size, float angle) {
            if (dot(p, p) > 1.8 * size * size) return water;
            float c = cos(angle);
            float n = sin(angle);
            mat2 frame = mat2(c, n, -n, c);
            vec2 q = frame * p / size;
            float r = length(q);
            // The pad floats on the pond and shades the water below and to the right of it.
            vec2 low = frame * (p - vec2(0.10, -0.13) * size) / size;
            float shade = max(length(low) - 0.95, low.x * 0.21 - abs(low.y));
            water *= 0.38 + 0.62 * smoothstep(-0.10, 0.24, shade);
            if (r > 1.05) return water;

            float a = atan(q.y, q.x + 0.000001);
            float blur = pixel() / size;
            float grain = textureLod(uBake, p * 1.7 + size * 7.0, max(log2(pixel() * 870.0), 0.0)).a;
            // Main veins run to the rim and fork halfway.
            float along = 9.0 * a + 0.61 * r;
            float vein = abs(sin(along)) * r / 9.0;
            float fork = abs(abs(sin(along)) - 0.30 * smoothstep(0.45, 1.1, r) - 0.02) * r / 9.0;
            float edge = max(r - 0.974 - 0.018 * abs(sin(along)) + 0.018 * sin(a * 5.0), q.x * 0.21 - abs(q.y));
            float width = 0.0045 * (1.25 - r);
            float ridges = inside(vein - width, 0.006 + blur) + 0.5 * inside(fork - 0.6 * width, 0.005 + blur) * smoothstep(0.45, 0.6, r);
            // Lit from the upper left; the flesh dips between the veins and curls up at the rim.
            float slope = dot(p, vec2(-0.55, 0.83)) / size;
            float body = (0.105 + 0.055 * slope) * (0.55 + 0.9 * grain) * (0.80 + 0.35 * abs(sin(along))) + 0.055 * r * r;
            vec3 leaf = mix(uSecondary, uAccent, 0.066 + 0.15 * r) * (body + 0.125 * ridges);
            leaf += uAccent * (0.10 + 0.13 * max(slope, 0.0)) * exp(-abs(edge + 0.012) * 90.0);
            return mix(water, leaf, inside(edge, blur));
        }

        // Soft shadow of a fish on the bed of the pond.
        float shadow(vec2 q) {
            vec2 to = q - vec2(0.170, -0.196);
            float side = dot(to, vec2(0.656, -0.755));
            float along = dot(to, vec2(0.755, 0.656));
            return exp(-sq((side + along * along * 1.9 - 0.012) * 12.0) - sq(along * 5.2));
        }

        vec3 scene(vec2 p, float t, vec2 par) {
            vec2 pond = p + 0.034 * par - vec2(0.0, 0.268 * portrait());
            // Sunlight on the bed: where two drifting nets cross, their light adds up. Kept faint over the fish.
            vec2 sway = 0.022 * sin(pond.yx * 4.1 + vec2(0.49, 0.38) * t);
            vec4 near = texture(uBake, (pond + sway) * 0.72 + t * vec2(0.0130, 0.0070));
            vec4 far = texture(uBake, (pond.yx - sway) * 0.61 - t * vec2(0.0090, 0.0110));
            float light = near.b * far.b;
            float caustic = near.r * far.g * 1.9 + 0.13 * (near.r + far.g);
            float depth = exp(-dot(pond, pond) * 2.2);
            vec3 col = uBg * 0.55 + uSecondary * (0.026 + 0.11 * light + 0.089 * depth);
            col += uSecondary * (0.035 + light * 0.23) * caustic;
            vec2 fish = pond + 0.12 * sway + par * 0.022;
            fish.y *= 0.87;
            if (dot(fish, fish) < 0.30) {
                mat2 first = mat2(vHeading.x, vHeading.y, -vHeading.y, vHeading.x);
                mat2 second = mat2(vHeading.z, vHeading.w, -vHeading.w, vHeading.z);
                vec2 low = fish - vec2(0.030, -0.040);
                col *= (1.0 - 0.62 * shadow(first * low)) * (1.0 - 0.62 * shadow(second * low));
                if (dot(fish, fish) < 0.26) {
                    col = koi(col, first * fish, t, 0.0);
                    col = koi(col, second * fish, t, 1.0);
                }
            }
            col += mix(uSecondary, uAccent, 0.31) * (0.04 * light + 0.038 * caustic) * depth;
            vec2 surface = pond + par * 0.074;
            float drift = 0.07 * sin(0.4 * t);
            col = lily(col, surface - vec2(-0.428, 0.48), 0.20, 0.52 + drift);
            col = lily(col, surface - vec2(-0.205, 0.597), 0.094, 1.46 - drift);
            col = lily(col, surface - vec2(0.482, -0.44), 0.173, -2.22 - drift);
            col = lily(col, surface - vec2(0.295, -0.568), 0.091, -3.0 + drift);
            col = lily(col, surface - vec2(-0.48, -0.82), 0.157, -1.12 - drift);
            for (int i = 0; i < 3; ++i) {
                float d = length(surface - vRing[i].xy) - vRing[i].z;
                if (abs(d + 0.016) < 0.04) {
                    float rings = exp(-abs(d) * 370.0) + 0.49 * exp(-abs(d + 0.033) * 275.0);
                    col += mix(uSecondary, uAccent, 0.47) * rings * vRing[i].w;
                }
            }
            col += uAccent * motes(surface, 7.7, 0.049, 0.015, 8.0) * 0.59;
            return col;
        }
    """)

    val GLOWCAP_GROVE_FRAG = shader("""
        // Draw the underside first so the stem occludes the back half of the gills.
        vec3 cap(vec3 back, vec2 p, vec2 center, float radius, float tilt, float phase) {
            vec2 q = turn(tilt) * (p - center) / radius;
            float t = uTime * 0.85 + phase;
            float pulse = 0.91 + 0.12 * sin(t);
            float aa = pixel() / radius;
            float falloff = dot(q * vec2(0.83, 1.18), q * vec2(0.83, 1.18));
            vec3 glow = mix(uPrimary, uAccent, 0.24);
            vec3 col = back + glow * exp(-1.55 * falloff) * pulse * 0.39;
            if (abs(q.x) > 1.15 || q.y > 1.0 || q.y < -3.4) return col;

            q.y -= 0.034 * sin(7.0 * q.x + phase) + 0.014 * cos(16.0 * q.x + phase);
            float x = q.x;
            float y = q.y;
            float brim = length(vec2(x, y * 3.8));
            if (brim < 1.1) {
                float a = atan(y * 3.8, x + 0.000001);
                // Smaller caps have fewer gills, and where these get finer than the pixels they blend into one tone.
                float count = floor(22.0 + radius * 78.0);
                float fine = count * aa * length(vec2(x * 3.8, y * 3.8)) / max(brim * brim, 0.01);
                float rays = 0.5 + 0.5 * sin(a * count + 0.89 * sin(9.0 * a) + 1.5 * brim) * (1.0 - smoothstep(1.3, 2.9, fine));
                float ribs = mix(0.44, rays, smoothstep(0.07, 0.52, brim));
                vec3 gills = mix(uAccent, uPrimary, 0.7 * brim);
                gills *= (1.52 - 0.59 * brim + 0.73 * ribs) * pulse;
                gills += uAccent * 0.75 * exp(-sq((brim - 0.94) * 18.0));
                col = mix(col, gills, inside(brim - 1.0, aa * 2.3));
            }
            if (y < 0.13) {
                float h = max(-y, 0.0);
                float axis = h * (0.065 * sin(h * 2.5 + phase) + 0.047);
                float width = 0.11 + 0.037 * h + 0.082 * exp(-h * 4.1);
                float u = (x - axis) / width;
                float edge = abs(x - axis) - width;
                float fibers = 0.5 + 0.5 * sin(14.0 * u + 1.5 * sin(3.1 * u + 2.0 * h));
                float subsurface = 0.51 + 0.22 * u + 0.14 * fibers + 0.16 * sq(u);
                vec3 stalk = uBg + glow * subsurface * exp(-h * 1.54) * pulse;
                stalk += uAccent * 0.24 * exp(-abs(edge) * 98.0) * exp(-h);
                // The stem widens into the glowing gills without a visible rim.
                float joint = y - 0.055 * sqrt(max(0.0, 1.0 - u * u));
                col = mix(col, stalk, inside(edge, aa) * (1.0 - smoothstep(-0.12, 0.0, joint)));
            }
            if (y > -0.05) {
                float arc = 0.60 * sqrt(max(0.0, 1.0 - x * x)) * (1.0 - 0.24 * sq(x));
                float top = arc + 0.13 * exp(-sq(x * 2.1));
                float lower = 0.24 * sqrt(max(0.0, 1.0 - x * x));
                float edge = max(max(y - top, lower - y), abs(x) - 1.0);
                if (edge >= aa * 1.4) return col;
                float v = (y - lower) / max(top - lower, 0.01);
                vec2 skin = vec2(asin(clamp(x, -1.0, 1.0)), y + 0.21 * x * x);
                float freckles = noise(skin * 14.0 + phase);
                vec2 speckle = skin * vec2(6.5, 7.0) + phase;
                float spot = hash21(floor(speckle));
                vec2 jitter = 0.31 * vec2(hash21(floor(speckle) + 2.1) - 0.5, spot - 0.5);
                float dots = inside(length(fract(speckle) - 0.5 - jitter) - 0.26 * spot, aa * 7.0);
                float veins = 0.5 + 0.5 * sin(59.0 * skin.x - 5.0 * y + freckles);
                vec3 pigment = uPrimary * uPrimary * uPrimary;
                vec3 dome = pigment * (0.24 + 0.15 * veins + 0.10 * freckles) * (1.0 - 0.42 * x);
                dome += uPrimary * (0.07 + 0.19 * sin(3.1 * v)) * (0.69 - 0.34 * x);
                dome += uAccent * (0.78 * dots + 0.50 * exp(-abs(edge) * 48.0));
                dome += glow * 0.64 * exp(-abs(y - lower) * 13.0) * pulse;
                col = mix(col, dome, inside(edge, aa * 1.4));
            }
            return col;
        }

        // Tapered leaflets arranged along a bent fern stem.
        float fern(vec2 p, float lean, float scale, float phase) {
            vec2 q = turn(lean) * p / scale;
            float h = q.y;
            if (h < 0.0 || h > 1.0) return 0.0;
            q.x -= 0.38 * h * h + 0.019 * sin(phase + 3.0 * h + uTime) * h;
            float stem = abs(q.x) - mix(0.011, 0.002, h);
            float u = abs(q.x) / (0.20 - 0.16 * h);
            float row = fract(12.0 * (h - abs(q.x) * 0.70) + 0.14 * sign(q.x));
            // The last leaflets shrink to nothing at the tip.
            float grown = 1.0 - smoothstep(0.80, 0.98, h);
            float leaf = abs(row - 0.5) - 0.33 * grown * (1.0 - sq(2.0 * u - 1.0)) + 0.10 * (1.0 - grown);
            return inside(min(stem + 0.004 * (1.0 - grown), leaf * 0.077), pixel() / scale);
        }

        vec3 scene(vec2 p, float t, vec2 par) {
            p.y -= mix(-0.060, 0.088, portrait());
            vec2 forest = p + par * 0.021;
            float fog = fbm4(forest * 3.7 + vec2(t * 0.035, 1.8));
            vec2 q = p + par * 0.067;
            float bankLine = q.y + 0.258 + 0.37 * sq(q.x);
            // Use the bank's edge as an occluder. Above the moss envelope
            // there is no terrain. Below it the four mushrooms are hidden.
            float cover = 0.0;
            vec3 bank = uBg * 0.5;
            if (bankLine < 0.067) {
                float moss = fbm4(q * vec2(10.0, 16.0));
                // Tufts of two sizes; the upper sides catch the light.
                vec4 tuft = noise4(q * vec2(44.0, 52.0));
                vec4 leaflets = noise4(q * vec2(118.0, 132.0) + tuft.xy);
                float tips = 0.62 * tuft.x + 0.38 * leaflets.x;
                float ground = bankLine - 0.095 * (moss - 0.5) - 0.030 * (tips - 0.5);
                float gold = 0.5 + 0.5 * cos(21.0 * q.x + moss * 2.0);
                bank += mix(uSecondary, uPrimary, gold * 0.67) * sq(moss) * exp(-abs(ground) * 10.0) * (0.25 + 2.6 * tips * tips);
                cover = inside(ground, 0.005);
            }
            vec3 col = bank;
            if (cover < 1.0) {
                float shaft = forest.x - 0.36 * forest.y + 0.06 * sin(t * 0.26);
                float beams = noise(vec2(shaft * 11.0, 2.7)) + 0.28 * noise(vec2(shaft * 45.0, 0.61));
                float opening = exp(-2.8 * dot(forest - vec2(0.04, 0.35), forest - vec2(0.04, 0.35)));
                col = uBg * 0.47 + uSecondary * (0.016 + 0.45 * opening * fog * beams);
                col += uSecondary * motes(forest, 4.6, 0.044, 0.146, 1.0) * 0.21;
                col += uAccent * motes(forest, 8.5, 0.102, 0.029, 86.0) * 0.48;
                col = cap(col, q, vec2(-0.094, 0.289), 0.256, -0.11, 0.7);
                col = cap(col, q, vec2(0.206, 0.065), 0.168, 0.31, 2.4);
                col = cap(col, q, vec2(-0.308, -0.088), 0.115, -0.29, 5.2);
                col = cap(col, q, vec2(0.018, -0.142), 0.085, 0.35, 0.44);
                col = mix(col, bank, cover);
            }
            vec2 front = p + par * 0.104;
            float leaves = fern(front - vec2(-0.38, -0.39), 0.65, 0.48, 2.7);
            leaves = max(leaves, fern(vec2(-front.x, front.y) - vec2(-0.41, -0.48), -0.16, 0.53, 1.6));
            leaves = max(leaves, fern(front - vec2(-0.33, -0.47), -0.18, 0.31, 0.6));
            col = mix(col, uSecondary * (0.018 + fog * 0.083), leaves);
            front.x += 0.038 * sin(t * 0.61 + front.y * 3.5);
            col += uAccent * motes(front, 5.4, 0.23, 0.022, 47.0) * 1.32;
            return col;
        }
    """)
}
