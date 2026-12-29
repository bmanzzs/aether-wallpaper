package com.aether.livewall.render

object AetherShaders {

    val FULLSCREEN_VERT = """
        #version 300 es
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    private val UNIFORMS = """
        uniform vec2 uResolution;
        uniform float uTime;
        uniform vec2 uParallax;
        uniform vec2 uOffset;
        uniform float uZoom;
        uniform float uIntensity;
        uniform float uDim;
        uniform float uVignette;
        uniform vec3 uBg;
        uniform vec3 uPrimary;
        uniform vec3 uSecondary;
        uniform vec3 uAccent;
        uniform vec4 uRipples[4];
        uniform int uRippleCount;
    """.trimIndent()

    private val VERTEX_HEADER = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
    """.trimIndent()

    private val FRAGMENT_HEADER = """
        #version 300 es
        precision highp float;
        in vec2 vUv;
        out vec4 fragColor;
    """.trimIndent()

    private val FUNCTIONS = """
        uniform float uDither;
        uniform mediump sampler2D uNoiseTile;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        // Four random numbers for a whole cell. They repeat every 256 cells.
        vec4 cellRandom(vec2 cell) {
            highp ivec2 id = ivec2(cell);
            return texelFetch(uNoiseTile, id & 255, 0);
        }

        // Four unrelated smooth noises. One filtered read replaces four hashes for each of them, and cells
        // always meet exactly, which rounding in the hashes does not guarantee.
        vec4 noise4(vec2 p) {
            vec2 i = floor(p);
            vec2 f = p - i;
            return textureLod(uNoiseTile, (i + f * f * (3.0 - 2.0 * f) + 0.5) / 256.0, 0.0);
        }

        float noise(vec2 p) {
            return noise4(p).r;
        }

        // Four unrelated fractal noises for the price of one.
        vec4 fbm4x4(vec2 p) {
            vec4 v = vec4(0.0);
            float a = 0.5;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 4; i++) {
                v += a * noise4(p);
                p = rot * p * 2.03 + vec2(17.1, 31.7);
                a *= 0.5;
            }
            return v;
        }

        float fbm4(vec2 p) {
            return fbm4x4(p).r;
        }

        vec3 acesFilm(vec3 x) {
            float a = 2.51;
            float b = 0.03;
            float c = 2.43;
            float d = 0.59;
            float e = 0.14;
            return clamp((x * (a * x + b)) / max(x * (c * x + d) + e, vec3(1e-4)), 0.0, 1.0);
        }

        vec2 toScreenCentered(vec2 uv) {
            float scale = max(min(uResolution.x, uResolution.y), 1.0);
            return (uv - 0.5) * uResolution / scale;
        }

        vec2 toCentered(vec2 uv) {
            return (toScreenCentered(uv) - uOffset) / max(uZoom, 0.35);
        }

        vec3 applyTouchRipples(vec2 p) {
            if (uRippleCount == 0) return vec3(0.0);
            vec3 acc = vec3(0.0);
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 r = uRipples[i];
                float age = r.z;
                float life = 1.0 - age / 2.2;
                float d = length(p - r.xy);
                float radius = age * 0.52 + 0.025;
                // Outside the advancing ring both lobes and the center flash are subpixel.
                if (d < radius + 0.17 || d * 9.5 + age * 4.5 < 7.0) {
                    float ring = exp(-pow(abs(d - radius) * 28.0, 1.6));
                    float outer = exp(-pow(abs(d - radius * 0.82) * 34.0, 1.7));
                    float core = exp(-d * 9.5 - age * 4.5);
                    vec3 c = mix(uPrimary, uAccent, smoothstep(0.0, 0.8, age));
                    vec3 c2 = mix(uSecondary, uPrimary, 0.5);
                    acc += (ring * c * 0.85 + outer * c2 * 0.42 + core * mix(uAccent, vec3(1.0), 0.5) * 0.65)
                        * life * life * r.w;
                }
            }
            return acc;
        }

        vec3 finalizeColor(vec3 col, vec2 p) {
            col *= max(uIntensity, 0.15);
            // Vignette preserves crisp icon/clock framing while keeping AMOLED edges rich.
            float r2 = dot(vUv - 0.5, vUv - 0.5);
            float vig = 1.0 - smoothstep(0.18, 0.82, r2) * uVignette * 0.85;
            col *= vig;
            col = acesFilm(max(col, vec3(0.0)));
            // Subtle dim layer for home screen readability
            col *= (1.0 - clamp(uDim, 0.0, 0.72));
            // Only when drawn straight to the 8-bit screen: a touch of noise hides steps in soft gradients.
            // Scenes drawn smaller keep 10 bits, and the last pass adds the noise at full resolution.
            if (uDither > 0.0) col += (hash21(gl_FragCoord.xy + fract(uTime) * 13.37) - 0.5) * uDither;
            col = clamp(col, 0.0, 1.0);
            return col;
        }
    """.trimIndent()

    /** What every scene starts with. */
    internal val COMMON_HEADER = FRAGMENT_HEADER + "\n" + UNIFORMS + "\n\n" + FUNCTIONS

    /**
     * Some scenes work out their camera and light once per frame here, instead of once per pixel, and hand
     * the results over as `flat out` values.
     */
    internal fun vertex(body: String): String =
        VERTEX_HEADER + "\n" + UNIFORMS + "\n" + body.trimIndent()

    /**
     * Aether Sanctuary: a total eclipse with a streaming corona and a gem of light on its rim. Three
     * graduated astrolabe rings with comet beads pass in front of and behind the glass core, over a glowing
     * nebula, an aurora curtain and stars in three depths.
     */
    internal val SANCTUARY_MAP = SceneMaps.map(1024, 1024, body = """
        // R: billowing gas, G: fine bright filaments in it, B: slow broad clouds that bend the other two.
        // A: streamers of the corona. There u runs once around the core and v outward from its rim.
        void main() {
            vec2 uv = vUv + 0.045 * vec2(tileFbm(vUv, vec2(4.0), 5, 0.50, 3.0), tileFbm(vUv, vec2(4.0), 5, 0.50, 5.0));
            for (int i = 0; i < 8; i++) {
                uv += tileCurl(uv, vec2(5.0), 7.0) * 0.016;
            }
            float gas = 0.5 + 0.55 * tileFbm(uv, vec2(4.0), 8, 0.55, 1.0);
            float thread = tileRidge(uv, vec2(5.0), 7, 0.58, 80.0);
            float broad = 0.5 + 0.6 * tileFbm(vUv, vec2(3.0), 3, 0.45, 120.0);

            // Rays bend a little on their way out and get broader, as they follow a magnetic field.
            vec2 ray = vec2(vUv.x + 0.010 * tileNoise(vUv * vec2(9.0, 2.0), vec2(9.0, 2.0), 160.0), vUv.y);
            float helmet = 0.5 + 0.8 * tileFbm(ray, vec2(7.0, 1.0), 2, 0.5, 170.0);
            float fine = tileRidge(ray, vec2(26.0, 1.0), 4, 0.70, 190.0);
            float hair = 0.5 + 0.5 * tileFbm(ray, vec2(90.0, 2.0), 3, 0.7, 210.0);
            fragColor = vec4(sat(gas), sat(thread * 1.15), sat(broad), sat(helmet * (0.35 + 0.75 * fine + 0.35 * hair)));
        }
    """)

    val SANCTUARY_VERT = vertex("""
        // Three rings: cos and sin of the tilt, half axes. Two beads on each: place, height (above 0 is nearer
        // than the core), angle along the ring. Core: radius, place of the gem on its rim.
        flat out vec4 vRingA;
        flat out vec4 vRingB;
        flat out vec4 vRingC;
        flat out vec4 vBeadA1;
        flat out vec4 vBeadA2;
        flat out vec4 vBeadB1;
        flat out vec4 vBeadB2;
        flat out vec4 vBeadC1;
        flat out vec4 vBeadC2;
        flat out vec3 vCore;

        vec4 ring(float width, float height, float tilt) {
            return vec4(cos(tilt), sin(tilt), width, height);
        }

        vec4 bead(vec4 ring, float angle) {
            angle = mod(angle, 6.2831853);
            vec2 q = vec2(cos(angle), sin(angle)) * ring.zw;
            return vec4(ring.x * q.x - ring.y * q.y, ring.y * q.x + ring.x * q.y, sin(angle), angle);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float t = uTime * 0.38;
            float swayA = sin(t * 0.26) * 0.09;
            float swayB = cos(t * 0.22) * 0.08;
            vRingA = ring(0.34, 0.108 + swayA * 0.18, -0.44 + swayA);
            vRingB = ring(0.27, 0.088 + swayB * 0.16, 0.52 + swayB);
            vRingC = ring(0.42, 0.140, -0.14 + sin(t * 0.18) * 0.06);
            vBeadA1 = bead(vRingA, uTime * 0.62 + 0.4);
            vBeadA2 = bead(vRingA, uTime * -0.4464 + 3.1);
            vBeadB1 = bead(vRingB, uTime * -0.48 + 2.1);
            vBeadB2 = bead(vRingB, uTime * 0.3456 + 4.8);
            vBeadC1 = bead(vRingC, uTime * 0.28 + 4.2);
            vBeadC2 = bead(vRingC, uTime * -0.2016 + 6.9);
            float radius = 0.152 * (1.0 + sin(uTime * 0.85) * 0.025);
            float gem = -2.35 + sin(t * 0.25) * 0.35;
            vCore = vec3(radius, vec2(cos(gem), sin(gem)) * radius);
        }
    """)

    val SANCTUARY_FRAG = COMMON_HEADER + "\n" + """
        uniform highp sampler2D uBake;
        flat in vec4 vRingA;
        flat in vec4 vRingB;
        flat in vec4 vRingC;
        flat in vec4 vBeadA1;
        flat in vec4 vBeadA2;
        flat in vec4 vBeadB1;
        flat in vec4 vBeadB2;
        flat in vec4 vBeadC1;
        flat in vec4 vBeadC2;
        flat in vec3 vCore;

        const float TAU = 6.28318530;

        // At most one star per cell. The brightest get a fine cross.
        float stars(vec2 p, float density, vec2 seed, float pixel) {
            vec2 g = p * density;
            vec2 cell = floor(g);
            vec4 rnd = cellRandom(cell + seed);
            if (rnd.w > 0.24) return 0.0;
            vec2 d = abs(g - cell - 0.5 - (rnd.xy - 0.5) * 0.5) / density;
            // A star never gets smaller than a pixel, only fainter.
            float ideal = 0.0009 + 0.0009 * rnd.z * rnd.z;
            float size = max(ideal, 0.62 * pixel);
            float r2 = dot(d, d) / (size * size);
            float light = 1.9 * exp(-0.5 * r2) + 0.10 * exp(-0.03 * r2);
            vec2 arm = max(1.0 - d * density * 4.0, 0.0);
            arm *= arm * arm;
            light += smoothstep(0.55, 0.95, rnd.z) * 0.55 * (arm.x * exp(-d.y / size) + arm.y * exp(-d.x / size));
            return light * (ideal / size) * (0.25 + 0.75 * rnd.z) * (0.72 + 0.28 * sin(uTime * (1.2 + 1.8 * rnd.y) + rnd.x * TAU));
        }

        // A small light on a ring. The part in front of the core and the part behind it are kept apart.
        void bead(vec2 pc, vec4 at, vec3 tint, inout vec3 behind, inout vec3 before) {
            vec2 d = pc - at.xy;
            float d2 = dot(d, d);
            float near = smoothstep(-0.30, 0.30, at.z);
            float size = mix(0.75, 1.1, near);
            float glow = 1.0 / (1.0 + d2 * 2600.0 / (size * size));
            vec3 light = tint * (glow * glow * 0.75 + max(glow - 0.02, 0.0) * 0.14) + vec3(1.7) * exp(-d2 * 42000.0 / (size * size));
            light *= mix(0.45, 1.0, near);
            behind += light * (1.0 - near);
            before += light * near;
        }

        // One tilted ring: a fine bright wire with a graduated scale on its inside, and the tails of its beads.
        void orbit(vec2 pc, vec4 ring, vec4 first, vec4 second, float way, vec3 tint, vec3 beadTint, float pixel, inout vec3 behind, inout vec3 before) {
            vec2 e = vec2(ring.x * pc.x + ring.y * pc.y, ring.x * pc.y - ring.y * pc.x) / ring.zw;
            float r = max(length(e), 1e-3);
            float off = (r - 1.0) * r / max(length(e / ring.zw), 1e-3);
            float far = abs(off);
            if (far > 0.13) return;
            float height = e.y / r;
            float near = smoothstep(-0.30, 0.40, height);
            float width = max(0.0015, 0.70 * pixel);
            float rim = 1.0 - far / 0.13;
            vec3 light = tint * (1.25 * exp(-far * far / (width * width)) + (0.26 * exp(-far * 70.0) + 0.045 * rim) * rim);
            if (far < 0.05) {
                float angle = atan(e.y, e.x);
                // Marks of the scale: as wide as a pixel, wherever they are on the ring.
                float along = length(vec2(ring.z * e.y, ring.w * e.x)) / r;
                float mark = angle * (72.0 / TAU) + uTime * 0.056;
                float side = abs(fract(mark) - 0.5) * (TAU / 72.0) * along / width;
                float scale = smoothstep(-0.0095, -0.0075, off) * (1.0 - smoothstep(-0.0030, -0.0015, off));
                light += tint * 0.36 * scale * exp(-side * side);
                vec2 lag = mod(vec2(first.w - angle, angle - second.w) * way, TAU);
                vec2 tail = (1.0 - smoothstep(vec2(0.0), vec2(1.5, 1.1), lag)) * smoothstep(0.0, 0.03, lag);
                tail *= tail;
                light += mix(tint, beadTint, 0.65) * (tail.x * 1.3 + tail.y) * (exp(-far * 260.0) + 0.25 * exp(-far * 80.0)) * rim;
            }
            light *= mix(0.24, 1.0, near);
            if (height > 0.0) before += light;
            else behind += light;
        }

        void main() {
            float t = uTime * 0.38;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;
            vec2 p = pBase + par * 0.35;
            float pixel = 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));

            // The core sits in the upper third, clear of the clock and the icons.
            vec2 pc = pBase - vec2(0.0, 0.29) + par * 0.18;
            float dc = length(pc);
            float rim = vCore.x;

            // Gas: two layers drift apart, and the first one bends the second.
            vec2 cloudUv = (p - vec2(0.0, 0.14)) * 0.56 + par * 0.20;
            vec4 low = texture(uBake, cloudUv * 0.55 + vec2(0.0021, -0.0012) * uTime);
            vec4 high = texture(uBake, mat2(0.80, -0.60, 0.60, 0.80) * cloudUv + vec2(0.0016, 0.0029) * uTime + (low.bg - 0.5) * 0.16);
            float gas = smoothstep(0.62, 1.22, high.r + low.b * 0.62);
            float lit = exp(-dc * 0.76);
            float thread = high.g * high.g * smoothstep(0.62, 1.05, high.r + low.b * 0.5);
            vec3 gasCol = mix(uSecondary * 0.82, uPrimary * 0.95, smoothstep(0.34, 0.66, low.r));

            vec3 col = uBg * 0.85;
            float band = p.x * 0.62 - (p.y - 0.16) * 0.78;
            col += mix(uSecondary * 0.7, uPrimary * 0.35, 0.35) * 0.10 / (1.0 + band * band * 7.0);
            col += gasCol * gas * lit * 0.26;
            col += mix(gasCol, uAccent, 0.55) * thread * lit * 0.13;

            // Aurora behind the lower half: a bright hem with rays above it.
            float hem = p.y + 0.22 - sin(p.x * 2.8 + t * 0.58 + low.b * 1.2) * 0.11 - sin(p.x * 5.1 - t * 0.36) * 0.045;
            if (hem > -0.45) {
                float along = p.x + hem * 0.10 * p.x;
                vec4 fold = noise4(vec2(along * 6.0 + t * 0.35, 3.5 + t * 0.10));
                vec4 rays = noise4(vec2(along * 34.0 + fold.r * 9.0 - t * 0.5, 40.5 + hem * 1.5 + t * 0.21));
                float ray = (0.40 + 0.85 * fold.g) * (0.70 + 0.35 * rays.r + 0.20 * rays.g);
                float above = max(hem, 0.0);
                float below = max(-hem, 0.0);
                float veil = (0.75 * exp(-below * 30.0) + 0.25 * exp(-below * 9.0)) * (1.0 - exp(-above * 50.0) * 0.25)
                    * (0.75 * exp(-above * (6.6 - 2.4 * fold.b)) + 0.40 * exp(-above * 16.0));
                col += mix(uPrimary, uSecondary, smoothstep(-0.55, 0.55, p.x)) * veil * ray * 0.42;
            }

            // Thick gas hides the stars behind it.
            vec3 sky = mix(vec3(0.85, 0.92, 1.0), uPrimary, 0.25) * stars(pBase + par * 0.14 + t * vec2(0.008, 0.004), 12.0, vec2(31.0, 5.0), pixel);
            sky += mix(vec3(1.0), uAccent, 0.35) * stars(pBase + par * 0.36 + t * vec2(-0.011, 0.009), 7.0, vec2(140.0, 71.0), pixel);
            sky += mix(uPrimary, uAccent, 0.55) * stars(pBase + par * 0.72 + t * vec2(-0.015, 0.018), 4.0, vec2(66.0, 190.0), pixel);
            col += sky * (1.0 - 0.75 * gas);

            if (dc < 0.72) {
                float fade = 1.0 - smoothstep(0.48, 0.72, dc);
                vec3 behind = vec3(0.0);
                vec3 before = vec3(0.0);
                vec3 white = vec3(0.95, 0.96, 1.0);
                orbit(pc, vRingA, vBeadA1, vBeadA2, 1.0, uPrimary, uAccent, pixel, behind, before);
                orbit(pc, vRingB, vBeadB1, vBeadB2, -1.0, uAccent, uPrimary, pixel, behind, before);
                orbit(pc, vRingC, vBeadC1, vBeadC2, 1.0, uSecondary, white, pixel, behind, before);
                bead(pc, vBeadA1, uAccent, behind, before);
                bead(pc, vBeadA2, uAccent, behind, before);
                bead(pc, vBeadB1, uPrimary, behind, before);
                bead(pc, vBeadB2, uPrimary, behind, before);
                bead(pc, vBeadC1, white, behind, before);
                bead(pc, vBeadC2, white, behind, before);

                vec2 dir = pc / max(dc, 1e-4);
                vec3 auraCol = mix(uPrimary, uSecondary, 0.5 + 0.42 * dir.x + 0.15 * sin(t));
                auraCol = mix(auraCol, uAccent, 0.28 + 0.42 * max(dir.y * 0.7 + dir.x * 0.5, 0.0));

                // Corona: two sheets of streamers turn against each other very slowly.
                float out1 = max(dc - rim, 0.0);
                float turn = atan(pc.y, pc.x) / TAU;
                float lod = max(log2(1024.0 / TAU * pixel / max(dc, 0.05)), 0.0);
                float streamer = textureLod(uBake, vec2(turn + uTime * 0.0011, 0.02 + out1 * 1.3), lod).a
                    * textureLod(uBake, vec2(turn - uTime * 0.0009 + 0.37, 0.05 + out1 * 0.9), lod).a;
                float corona = exp(-out1 * 7.0) * (0.16 + 1.4 * streamer) + exp(-out1 * 30.0) * (1.5 + 1.4 * streamer);
                col += (mix(auraCol, vec3(1.0, 0.98, 0.95), 0.45 * exp(-out1 * 9.0)) * corona * 0.95 + behind) * fade;
                float edge = (dc - rim) / 0.0042;
                col += mix(uAccent + uPrimary, vec3(2.0), 0.35) * 0.85 * exp(-edge * edge);

                float flare = exp(-abs(pc.y) * 170.0) * 0.40 + exp(-abs(pc.y) * 40.0) * 0.10;
                col += mix(uPrimary, uAccent, 0.35) * flare * exp(-abs(pc.x) * 3.4) * fade;

                float cover = 1.0 - smoothstep(rim - 1.2 * pixel, rim + 1.2 * pixel, dc);
                if (cover > 0.0) {
                    // A dark glass ball: light creeps in along the edge, and the gas shows in it upside down.
                    float s = min(dc / rim, 1.0);
                    float z = sqrt(1.0 - s * s);
                    vec3 inside = textureLod(uBake, vec2(0.3, 0.7) - pc / (0.35 + z) * 0.9 + vec2(0.004, -0.003) * uTime, 0.0).rgb;
                    float edgeLight = s * s;
                    edgeLight *= edgeLight;
                    vec2 sheen = (pc - vec2(-0.055, 0.06)) / rim;
                    vec3 ball = uBg * 0.32 + (uSecondary * inside.r * 0.55 + auraCol * 0.36) * edgeLight
                        + mix(uPrimary, vec3(1.0), 0.5) * 0.12 * exp(-4.0 * dot(sheen, sheen))
                        + mix(uSecondary, uPrimary, inside.b) * inside.g * inside.g * 0.10;
                    col = mix(col, ball, cover);
                }

                // The gem: the last bead of light on the rim.
                vec2 spark = abs(pc - vCore.yz);
                float gem = dot(spark, spark);
                col += mix(uAccent, vec3(1.0), 0.65) * (1.4 * exp(-gem * 9000.0) + 0.30 / (1.0 + gem * 1400.0)
                    + 0.5 * (exp(-spark.y * 420.0 - spark.x * 24.0) + exp(-spark.x * 420.0 - spark.y * 24.0))) * fade;
                col += before * fade;
            }

            // Motes of light out of focus, rising slowly.
            vec2 rising = (pBase + par * 0.92) * 4.4;
            rising.y -= uTime * 0.09;
            vec2 cell = floor(rising);
            vec4 rnd = cellRandom(cell + vec2(91.0, 12.0));
            if (rnd.w > 0.76) {
                vec2 off = rising - cell - 0.5 - vec2(sin(uTime * 0.45 + rnd.x * TAU) * 0.22, cos(uTime * 0.38 + rnd.y * TAU) * 0.18);
                float size = 0.035 + 0.055 * rnd.z;
                float d = length(off) / size;
                float disc = 1.0 - smoothstep(0.55, 1.0, d);
                col += mix(uAccent, uPrimary, rnd.x) * disc * mix(0.34, 0.10, rnd.z);
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.95;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * Silk Aurora: three glowing curtains with fine upright rays drift across an almost black sky, behind a
     * few rising sparks.
     */
    val AURORA_FRAG = COMMON_HEADER + "\n" + """
        // One curtain: a bright hem, rays that fade upwards and a short glow below. fine is its ray structure.
        float ribbon(vec2 p, float baseY, float amp, float freq, float speed, float t, float width, float phase, float bend, float fine) {
            float wave = sin(p.x * freq + t * speed + phase) * amp
                + sin(p.x * freq * 1.9 - t * speed * 0.62 + phase * 1.7) * (amp * 0.32);
            float d = p.y - (baseY + wave);
            if (d < -1.5 * width) return 0.0;
            float above = clamp((d + 0.012) * 37.0, 0.0, 1.0);
            float crest = exp(-abs(d) / (width * 0.10));
            float veil = exp(-abs(d) / (width * (d > 0.0 ? 1.35 : 0.30)));
            float rays = 0.55 + 0.45 * sin(p.x * 15.0 + t * speed * 1.4 + phase * 2.1 + bend);
            return crest * (0.80 + 0.24 * fine) + veil * mix(0.175, 0.55, above) * rays * (0.62 + 0.76 * fine);
        }

        void main() {
            float t = uTime * 0.55;
            vec2 pBase = toCentered(vUv);
            vec2 p = pBase + uParallax * 0.07;

            // The dark sky stays almost black, so the curtains glow.
            vec3 col = mix(uBg * 0.72, mix(uBg, uSecondary * 0.10, 0.35), smoothstep(-0.6, 0.9, vUv.y));

            // No curtain hangs lower than this.
            if (p.y > -0.68) {
                // Rays are much finer than the folds: long upwards, narrow sideways, drifting along the curtain.
                vec4 fine = 0.62 * noise4(vec2(p.x * 24.0 + t * 0.22, p.y * 1.1 - t * 0.06)) + 0.38 * noise4(vec2(p.x * 61.0 - t * 0.35, p.y * 2.3 + 40.0));

                float bend = sin(p.x * 6.0 - t * 0.4) * 1.8;
                float r1 = ribbon(p, 0.34, 0.13, 2.35, 0.68, t, 0.17, 0.3, bend, fine.r);
                float r2 = ribbon(p, 0.05, 0.17, 1.90, -0.54, t, 0.21, 2.2, bend, fine.g);
                float r3 = ribbon(p, -0.26, 0.13, 2.65, 0.80, t, 0.15, 4.1, bend, fine.b);

                col += mix(uPrimary, uAccent, 0.5 + 0.5 * sin(p.x * 1.8 + t * 0.4)) * r1 * 0.62;
                col += mix(uSecondary, uPrimary, 0.5 + 0.5 * cos(p.x * 1.6 - t * 0.35)) * r2 * 0.78;
                col += mix(uAccent, uSecondary, 0.5 + 0.5 * sin(p.x * 2.2 - t * 0.5)) * r3 * 0.48;
            }

            // Tiny sparks rising in front.
            vec2 rising = (pBase + uParallax * 0.24) * 6.5;
            rising.y -= uTime * 0.06;
            vec2 cell = floor(rising);
            vec4 rnd = cellRandom(cell + vec2(13.0, 7.0));
            if (rnd.w > 0.78) {
                vec2 off = rising - cell - 0.5 - vec2(sin(uTime * 0.5 + rnd.x * 19.0), cos(uTime * 0.42 + rnd.y * 29.0)) * 0.24;
                float d = length(off);
                float glow = exp(-d * 42.0) * 1.15 + exp(-d * 14.0) * 0.22 * (1.0 - smoothstep(0.15, 0.25, d));
                col += mix(vec3(1.0), uPrimary, 0.4) * glow * (0.5 + 0.5 * sin(uTime * 1.9 + rnd.z * 40.0)) * 0.68;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.90;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * Liquid Obsidian: slow swells on black glass, drawn as inlaid metal contour lines, with the soft light of
     * two studio lamps sliding over them. A touch sends a ring through the lines.
     */
    val OBSIDIAN_FRAG = COMMON_HEADER + "\n" + """
        // Height of the liquid (x) and its slope (yz).
        vec3 surface(vec2 p, vec2 touch, float t) {
            float a = p.x * 2.8 + t * 0.60 + cos(p.y * 2.0 - t * 0.40);
            float b = p.y * 3.3 - t * 0.48 + sin(p.x * 1.9 + t * 0.34);
            float c = (p.x + p.y) * 2.3 + t * 0.46;
            float da = cos(a) * 0.42;
            float db = -sin(b) * 0.34;
            vec3 h = vec3(sin(a) * 0.42 + cos(b) * 0.34 + sin(c) * 0.20,
                da * 2.8 + db * cos(p.x * 1.9 + t * 0.34) * 1.9 + cos(c) * 0.46,
                da * -2.0 * sin(p.y * 2.0 - t * 0.40) + db * 3.3 + cos(c) * 0.46);
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 r = uRipples[i];
                if (r.w > 0.001 && r.z >= 0.0 && r.z <= 2.2) {
                    vec2 to = touch - r.xy;
                    float d = length(to);
                    float front = d - r.z * 0.48;
                    float size = exp(-abs(front) * 11.0) * (1.0 - r.z / 2.2) * r.w * 0.38;
                    float wave = sin(front * 32.0);
                    h += vec3(wave, to / max(d, 1e-3) * (cos(front * 32.0) * 32.0 - sign(front) * 11.0 * wave)) * size;
                }
            }
            return h;
        }

        // A line where the height passes every whole number, equally wide wherever it runs.
        float contour(float level, float slope, float width, float pixel) {
            float away = abs(fract(level + 0.5) - 0.5) / max(slope, 1e-3);
            float share = min(width / pixel, 1.0);
            width = max(width, pixel);
            return (1.0 - smoothstep(width * 0.5, width * 0.5 + 1.2 * pixel, away)) * share;
        }

        void main() {
            float t = uTime * 0.66;
            vec2 pBase = toCentered(vUv);
            vec2 screen = toScreenCentered(vUv);
            float pixel = 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));

            vec3 h = surface(pBase + uParallax * 0.06, screen, t);
            vec3 n = normalize(vec3(-h.yz * 0.26, 1.0));

            // Two studio lights follow the tilt of the phone a little.
            vec3 half1 = normalize(normalize(vec3(-0.62 + uParallax.x * 0.55, 0.72 + uParallax.y * 0.4, 0.55)) + vec3(0.0, 0.0, 1.0));
            vec3 half2 = normalize(normalize(vec3(0.70 - uParallax.x * 0.45, -0.58 + uParallax.y * 0.35, 0.48)) + vec3(0.0, 0.0, 1.0));
            float near1 = max(dot(n, half1), 0.0);
            float near2 = max(dot(n, half2), 0.0);
            float sheen1 = exp(-26.0 * (1.0 - near1));
            float sheen2 = exp(-34.0 * (1.0 - near2));
            float glint1 = exp(-260.0 * (1.0 - near1));

            vec3 col = uBg * 0.85;
            col += uSecondary * (0.040 + sheen1 * 0.20 + sheen2 * 0.14) + mix(uPrimary, vec3(1.0), 0.40) * glint1 * 0.12;

            // Inlaid metal lines catch the same light.
            float slope = length(h.yz);
            float light = 0.62 + 0.75 * sheen1 + 0.35 * sheen2;
            col += mix(uPrimary, uAccent, smoothstep(-0.7, 0.7, h.x)) * contour(h.x * 3.4, slope * 3.4, 0.0036, pixel) * 0.42 * light;
            col += mix(uAccent, vec3(1.0), 0.42) * contour(h.x * 1.15, slope * 1.15, 0.0078, pixel) * 0.60 * light;

            col += applyTouchRipples(screen) * 0.58;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * External video texture shader (hardware-decoded MP4/WebM/MOV/MKV via SurfaceTexture).
     */
    val VIDEO_FRAG = """
        #version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float;

        in vec2 vUv;
        out vec4 fragColor;

        uniform samplerExternalOES uTex;
        uniform mat4 uTexMatrix;
        uniform vec2 uResolution;
        uniform vec2 uMediaSize;
        uniform int uScaleMode; // 0 = fill, 1 = fit
        uniform vec2 uCropOffset;
        uniform float uZoom;
        uniform vec2 uParallax;
        uniform float uParallaxStrength;
        uniform float uTime;
        uniform float uDim;
        uniform float uVignette;
        uniform vec3 uPrimary;
        uniform vec3 uSecondary;
        uniform vec3 uAccent;
        uniform vec4 uRipples[4];
        uniform int uRippleCount;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        vec2 mapMediaUv(vec2 uv) {
            float screenAspect = uResolution.x / max(uResolution.y, 1.0);
            float mediaAspect = uMediaSize.x / max(uMediaSize.y, 1.0);
            vec2 scale = vec2(1.0);
            if (uScaleMode == 0) {
                // Center-crop fill screen
                if (mediaAspect > screenAspect) {
                    scale.x = screenAspect / mediaAspect;
                } else {
                    scale.y = mediaAspect / screenAspect;
                }
                // Zoom slightly to give swipe/tilt parallax clean headroom without black borders
                float zoom = (1.0 + uParallaxStrength * 0.055) * max(uZoom, 0.5);
                scale /= zoom;
                vec2 shifted = (uv - 0.5) * scale + uCropOffset;
                vec2 maxPad = (1.0 - scale) * 0.45;
                shifted += clamp(uParallax * uParallaxStrength * 0.035, -maxPad, maxPad);
                return clamp(shifted, 0.0, 1.0);
            } else {
                // Fit whole frame inside screen
                vec2 outUv = uv - 0.5;
                if (mediaAspect > screenAspect) {
                    outUv.y *= mediaAspect / screenAspect;
                } else {
                    outUv.x *= screenAspect / mediaAspect;
                }
                return outUv + 0.5;
            }
        }

        void main() {
            vec2 mUv = mapMediaUv(vUv);
            bool outside = (mUv.x < 0.0 || mUv.x > 1.0 || mUv.y < 0.0 || mUv.y > 1.0);
            vec3 col = vec3(0.02, 0.025, 0.045);
            if (!outside) {
                vec2 texCoord = (uTexMatrix * vec4(mUv, 0.0, 1.0)).xy;
                col = texture(uTex, texCoord).rgb;
            }

            float scale = max(min(uResolution.x, uResolution.y), 1.0);
            vec2 p = (vUv - 0.5) * uResolution / scale;

            // Optional interactive ripples over video wallpaper
            if (uRippleCount > 0) {
                for (int i = 0; i < 4; i++) {
                    if (i >= uRippleCount) break;
                    vec4 r = uRipples[i];
                    if (r.w <= 0.001) continue;
                    float age = r.z;
                    if (age < 0.0 || age > 2.0) continue;
                    float life = 1.0 - age / 2.0;
                    float d = length(p - r.xy);
                    float ring = exp(-pow(max(abs(d - (age * 0.5 + 0.02)) * 30.0, 0.0), 1.6));
                    col += mix(uPrimary, uAccent, smoothstep(0.0, 0.9, age)) * ring * life * life * r.w * 0.55;
                }
            }

            float r2 = dot(vUv - 0.5, vUv - 0.5);
            col *= 1.0 - smoothstep(0.2, 0.85, r2) * uVignette * 0.78;
            col *= (1.0 - clamp(uDim, 0.0, 0.72));
            float dither = (hash21(gl_FragCoord.xy + fract(uTime) * 7.1) - 0.5) * (0.9 / 255.0);
            fragColor = vec4(clamp(col + dither, 0.0, 1.0), 1.0);
        }
    """.trimIndent()

    /**
     * 2D image / animated GIF / living Ken-Burns photo shader.
     */
    val IMAGE_FRAG = """
        #version 300 es
        precision highp float;

        in vec2 vUv;
        out vec4 fragColor;

        uniform sampler2D uTex;
        uniform vec2 uResolution;
        uniform vec2 uMediaSize;
        uniform int uScaleMode;
        uniform int uAnimatePhoto; // 1 = breathing Ken Burns + ambient floating motes
        uniform vec2 uCropOffset;
        uniform float uZoom;
        uniform vec2 uParallax;
        uniform float uParallaxStrength;
        uniform float uTime;
        uniform float uDim;
        uniform float uVignette;
        uniform float uIntensity;
        uniform vec3 uPrimary;
        uniform vec3 uAccent;
        uniform vec4 uRipples[4];
        uniform int uRippleCount;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        void main() {
            float screenAspect = uResolution.x / max(uResolution.y, 1.0);
            float mediaAspect = uMediaSize.x / max(uMediaSize.y, 1.0);
            vec2 mUv;
            if (uScaleMode == 0) {
                vec2 scale = vec2(1.0);
                if (mediaAspect > screenAspect) {
                    scale.x = screenAspect / mediaAspect;
                } else {
                    scale.y = mediaAspect / screenAspect;
                }
                float breathe = (uAnimatePhoto == 1) ? (1.035 + 0.03 * sin(uTime * 0.24)) : 1.0;
                float zoom = (breathe + uParallaxStrength * 0.05) * max(uZoom, 0.5);
                scale /= zoom;
                vec2 drift = (uAnimatePhoto == 1)
                    ? vec2(sin(uTime * 0.16) * 0.012, cos(uTime * 0.13) * 0.010)
                    : vec2(0.0);
                mUv = (vUv - 0.5) * scale + uCropOffset + drift;
                vec2 maxPad = (1.0 - scale) * 0.45;
                mUv += clamp(uParallax * uParallaxStrength * 0.035, -maxPad, maxPad);
                mUv = clamp(mUv, 0.0, 1.0);
            } else {
                vec2 outUv = vUv - 0.5;
                if (mediaAspect > screenAspect) {
                    outUv.y *= mediaAspect / screenAspect;
                } else {
                    outUv.x *= screenAspect / mediaAspect;
                }
                mUv = outUv + 0.5;
            }

            // Note: Android bitmaps have origin at top-left, flip Y for GL texture sampling
            vec3 col = vec3(0.02, 0.025, 0.045);
            if (mUv.x >= 0.0 && mUv.x <= 1.0 && mUv.y >= 0.0 && mUv.y <= 1.0) {
                col = texture(uTex, vec2(mUv.x, 1.0 - mUv.y)).rgb;
            }

            float scale = max(min(uResolution.x, uResolution.y), 1.0);
            vec2 p = (vUv - 0.5) * uResolution / scale;

            // Gentle drifting bokeh motes when animating a still photo
            if (uAnimatePhoto == 1) {
                vec2 mu = (p + uParallax * 0.25) * 3.8;
                mu.y -= uTime * 0.07;
                vec2 mid = floor(mu);
                vec2 mgv = fract(mu) - 0.5;
                float seed = hash21(mid + 41.2);
                if (seed > 0.72) {
                    vec2 off = vec2(sin(uTime * 0.5 + seed * 17.0), cos(uTime * 0.4 + seed * 23.0)) * 0.22;
                    float md = length(mgv - off);
                    float mote = smoothstep(0.16, 0.0, md);
                    col += mix(uPrimary, uAccent, fract(seed * 7.0)) * mote * mote * 0.28 * uIntensity;
                }
            }

            if (uRippleCount > 0) {
                for (int i = 0; i < 4; i++) {
                    if (i >= uRippleCount) break;
                    vec4 r = uRipples[i];
                    if (r.w <= 0.001) continue;
                    float age = r.z;
                    if (age < 0.0 || age > 2.0) continue;
                    float life = 1.0 - age / 2.0;
                    float d = length(p - r.xy);
                    float ring = exp(-pow(max(abs(d - (age * 0.5 + 0.02)) * 30.0, 0.0), 1.6));
                    col += mix(uPrimary, uAccent, smoothstep(0.0, 0.9, age)) * ring * life * life * r.w * 0.58;
                }
            }

            float r2 = dot(vUv - 0.5, vUv - 0.5);
            col *= 1.0 - smoothstep(0.2, 0.85, r2) * uVignette * 0.78;
            col *= (1.0 - clamp(uDim, 0.0, 0.72));
            fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        }
    """.trimIndent()

    // Half a step of noise that changes with every frame hides the steps of an 8-bit screen.
    private val PRESENT_HEADER = FRAGMENT_HEADER + "\n" + """
        uniform mediump sampler2D uTex;
        uniform float uPhase;

        vec4 dithered(vec3 col) {
            float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy + uPhase, vec2(0.06711056, 0.00583715))));
            return vec4(col + (n - 0.5) / 255.0, 1.0);
        }
    """.trimIndent() + "\n"

    /** Last pass: enlarges a scene that is all soft shapes. */
    val PRESENT_FRAG = PRESENT_HEADER + """
        void main() {
            fragColor = dithered(texture(uTex, vUv).rgb);
        }
    """.trimIndent()

    /**
     * Last pass for scenes with fine detail: a Catmull-Rom filter in five linear reads. It keeps stars and
     * thin lines crisper than the plain one does.
     */
    val PRESENT_SHARP_FRAG = PRESENT_HEADER + """
        void main() {
            vec2 size = vec2(textureSize(uTex, 0));
            vec2 at = vUv * size;
            vec2 middle = floor(at - 0.5) + 0.5;
            vec2 f = at - middle;
            // Weights of the four texels in a row. The middle two share one read between them.
            vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
            vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
            vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
            vec2 w3 = f * f * (-0.5 + 0.5 * f);
            vec2 w12 = w1 + w2;
            vec2 p0 = (middle - 1.0) / size;
            vec2 p12 = (middle + w2 / w12) / size;
            vec2 p3 = (middle + 2.0) / size;
            // The four corners hardly count and are left out.
            vec4 sum = vec4(texture(uTex, p12).rgb, 1.0) * (w12.x * w12.y);
            sum += vec4(texture(uTex, vec2(p0.x, p12.y)).rgb, 1.0) * (w0.x * w12.y);
            sum += vec4(texture(uTex, vec2(p3.x, p12.y)).rgb, 1.0) * (w3.x * w12.y);
            sum += vec4(texture(uTex, vec2(p12.x, p0.y)).rgb, 1.0) * (w12.x * w0.y);
            sum += vec4(texture(uTex, vec2(p12.x, p3.y)).rgb, 1.0) * (w12.x * w3.y);
            fragColor = dithered(sum.rgb / sum.a);
        }
    """.trimIndent()
}
