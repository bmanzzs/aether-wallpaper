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

    internal val COMMON_HEADER = """
        #version 300 es
        precision highp float;

        in vec2 vUv;
        out vec4 fragColor;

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

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float noise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float fbm4(vec2 p) {
            float v = 0.0;
            float a = 0.5;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 4; i++) {
                v += a * noise(p);
                p = rot * p * 2.03 + vec2(17.1, 31.7);
                a *= 0.5;
            }
            return v;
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
                if (r.w <= 0.001) continue;
                float age = r.z;
                if (age < 0.0 || age > 2.2) continue;
                float life = 1.0 - age / 2.2;
                float d = length(p - r.xy);
                float radius = age * 0.52 + 0.025;
                // Outside the advancing ring both lobes and the center flash are subpixel.
                if (d > radius + 0.17 && d * 9.5 + age * 4.5 > 7.0) continue;
                float ring = exp(-pow(abs(d - radius) * 28.0, 1.6));
                float outer = exp(-pow(max(abs(d - radius * 0.82) * 34.0, 0.0), 1.7));
                float core = exp(-d * 9.5) * exp(-age * 4.5);
                vec3 c = mix(uPrimary, uAccent, smoothstep(0.0, 0.8, age));
                vec3 c2 = mix(uSecondary, uPrimary, 0.5);
                acc += (ring * c * 0.85 + outer * c2 * 0.42 + core * mix(uAccent, vec3(1.0), 0.5) * 0.65)
                    * life * life * r.w;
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
            // Triangular-like micro dither removes 8-bit OLED gradient banding
            float dither = (hash21(gl_FragCoord.xy + fract(uTime) * 13.37) - 0.5) * (1.2 / 255.0);
            col = clamp(col + dither, 0.0, 1.0);
            return col;
        }
    """.trimIndent()

    /**
     * Complex Flagship Example: Aether Sanctuary
     * Domain-warped bioluminescent nebula over true AMOLED obsidian, seamless eclipse prism core
     * with diamond-ring Fresnel corona, pseudo-3D orbital astrolabe rings with depth occlusion and
     * comet nodes, rising aurora curtain, layered starfield, and chromatic touch ripples.
     */
    val SANCTUARY_FRAG = COMMON_HEADER + "\n" + """
        float starLayer(vec2 uv, float density, float t, float seed) {
            vec2 gv = fract(uv * density) - 0.5;
            vec2 id = floor(uv * density) + seed;
            float n = hash21(id);
            if (n < 0.78) return 0.0;
            vec2 offset = vec2(hash21(id + 3.1), hash21(id + 7.7)) - 0.5;
            float d = length(gv - offset * 0.65);
            float twinkle = 0.55 + 0.45 * sin(t * (1.7 + fract(n * 17.0) * 2.5) + n * 40.0);
            float size = 0.016 + fract(n * 31.0) * 0.022;
            float s = exp(-d * 2.4 / size) * twinkle;
            // Delicate 4-point diffraction gleam on brightest stars
            if (n > 0.945) {
                vec2 q = abs(gv - offset * 0.65);
                s += (exp(-q.x * 78.0 - q.y * 11.0) + exp(-q.y * 78.0 - q.x * 11.0)) * 0.75 * twinkle;
            }
            return s;
        }

        // Pseudo-3D inclined orbital ring with occlusion flag and orbiting comet nodes.
        vec4 orbitRing(vec2 p, float rx, float ry, float tilt, float rotSpeed, float phase, float t, vec3 ringCol, vec3 nodeCol) {
            float cs = cos(tilt);
            float sn = sin(tilt);
            vec2 q = mat2(cs, -sn, sn, cs) * p;
            vec2 e = vec2(q.x / max(rx, 1e-4), q.y / max(ry, 1e-4));
            float r = length(e);
            // The scaled radial distance is a lower bound on the distance to either bead.
            // Once even the widest halo falls below an 8-bit step, skip all angular work.
            float depth = e.y / max(r, 1e-6);
            float scale = mix(rx, ry, abs(depth));
            if (abs(r - 1.0) * ry > 0.29) return vec4(0.0);
            float ang = atan(e.y, e.x);
            float dist = abs(r - 1.0) * scale;
            float wire = exp(-dist * 195.0) * 1.15;
            float halo = exp(-dist * 34.0) * 0.16;

            // Fine astrolabe tick dashes along the orbital path
            float dash = 0.62 + 0.38 * smoothstep(0.15, 0.85, sin(ang * 44.0 + t * 0.22));

            // Depth occlusion so rear arc ducks softly behind the eclipse core
            float frontFade = smoothstep(-0.30, 0.40, depth);
            float backFactor = mix(0.24, 1.0, frontFade);

            // Two luminous traveling comet beads along the orbit
            float a1 = mod(t * rotSpeed + phase, 6.2831853) - 3.1415926;
            float d1 = mod(a1 - ang + 9.424778, 6.2831853) - 3.1415926;
            float trail1 = (1.0 - smoothstep(0.0, 1.30, d1)) * step(0.0, d1) * exp(-dist * 76.0);
            float nodePos1 = length(q - vec2(cos(a1) * rx, sin(a1) * ry));
            float node1 = exp(-nodePos1 * 62.0) * 1.55 + exp(-nodePos1 * 18.0) * 0.30;

            float a2 = mod(-t * rotSpeed * 0.72 + phase + 2.7, 6.2831853) - 3.1415926;
            float d2 = mod(ang - a2 + 9.424778, 6.2831853) - 3.1415926;
            float trail2 = (1.0 - smoothstep(0.0, 0.95, d2)) * step(0.0, d2) * exp(-dist * 82.0);
            float nodePos2 = length(q - vec2(cos(a2) * rx, sin(a2) * ry));
            float node2 = exp(-nodePos2 * 70.0) * 1.2 + exp(-nodePos2 * 22.0) * 0.22;

            float intensity = (wire * dash + halo) * backFactor;
            vec3 c = ringCol * intensity;
            c += mix(ringCol, nodeCol, 0.65) * (trail1 * 0.90 + trail2 * 0.65) * backFactor;
            c += mix(nodeCol, vec3(1.0), 0.55) * (node1 + node2) * mix(0.32, 1.0, frontFade);

            return vec4(c, depth);
        }

        void main() {
            float t = uTime * 0.38;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;
            vec2 p = pBase + par * 0.35;

            // Core framed in the upper open third so Gallery UI & lock-screen clock frame cleanly.
            vec2 coreCenter = vec2(0.0, 0.29) - par * 0.18;
            vec2 pc = pBase - coreCenter;
            float dc = length(pc);

            // Rich true-obsidian AMOLED cosmic backdrop (deep blacks make jewels glow like glass)
            vec3 col = uBg * 0.85;
            float band = exp(-pow(max(abs(p.x * 0.62 - (p.y - 0.16) * 0.78), 0.0), 1.7) * 3.8);
            col += mix(uSecondary * 0.7, uPrimary * 0.35, 0.35) * band * 0.10;

            // Domain-warped FBM nebula sculpted into luminous wisps with dark cosmic troughs
            vec2 nebUv = (p - vec2(0.0, 0.14)) * 1.65 + par * 0.58 + vec2(t * 0.05, -t * 0.03);
            vec2 warp1 = vec2(
                fbm4(nebUv + vec2(1.7, 9.2) + t * 0.08),
                fbm4(nebUv + vec2(8.3, 2.8) - t * 0.06)
            );
            float n1 = fbm4(nebUv + warp1 * 1.75 + vec2(t * 0.04, t * 0.05));
            float n2 = fbm4(nebUv * 1.95 - warp1 * 1.35 - vec2(t * 0.07, -t * 0.04));

            float nebulaMask = pow(max(smoothstep(0.36, 0.90, n1), 0.0), 1.6) * exp(-dc * 0.76);
            float veinMask = pow(max(smoothstep(0.56, 0.92, n2), 0.0), 1.5) * smoothstep(0.38, 0.86, n1);
            vec3 nebCol = mix(uSecondary * 0.82, uPrimary * 0.95, smoothstep(0.32, 0.80, warp1.x));
            nebCol = mix(nebCol, uAccent * 1.05, veinMask * 0.65);
            col += nebCol * nebulaMask * 0.88;
            col += mix(uAccent, uPrimary, 0.3) * veinMask * exp(-dc * 0.9) * 0.38;

            // Distant ethereal aurora arc sweeping gracefully behind the lower half
            float aurWave = sin(p.x * 2.8 + t * 0.58 + warp1.y * 1.2) * 0.11
                + sin(p.x * 5.1 - t * 0.36) * 0.045;
            float aurY = p.y - (-0.22 + aurWave);
            float aurCore = exp(-abs(aurY) * 18.0);
            float aurVeil = exp(-max(aurY, 0.0) * 5.2) * smoothstep(-0.04, 0.03, aurY)
                + exp(-max(-aurY, 0.0) * 10.0) * smoothstep(-0.04, 0.03, -aurY) * 0.4;
            float aurRays = 0.55 + 0.45 * sin(p.x * 16.0 + t * 0.85 + n1 * 4.5);
            vec3 aurCol = mix(uPrimary, uSecondary, smoothstep(-0.55, 0.55, p.x));
            col += aurCol * (aurCore * 0.35 + aurVeil * 0.24) * aurRays;

            // Crisp twinkling multi-depth starfield
            float sFar = starLayer(pBase + par * 0.14 + vec2(t * 0.008, t * 0.004), 12.0, uTime, 1.0);
            float sMid = starLayer(pBase + par * 0.36 - vec2(t * 0.011, -t * 0.009), 7.0, uTime * 1.15, 19.3);
            float sNear = starLayer(pBase + par * 0.72 + vec2(-t * 0.015, t * 0.018), 4.0, uTime * 0.9, 43.7);
            col += mix(vec3(0.85, 0.92, 1.0), uPrimary, 0.25) * sFar * 0.65;
            col += mix(vec3(1.0), uAccent, 0.35) * sMid * 0.92;
            col += mix(uPrimary, uAccent, 0.55) * sNear * 0.62;

            // Delicate floating champagne & cyan bokeh motes
            vec2 moteUv = (pBase + par * 0.92) * 4.4;
            moteUv.y -= uTime * 0.09;
            vec2 mId = floor(moteUv);
            vec2 mGv = fract(moteUv) - 0.5;
            float mSeed = hash21(mId + 91.2);
            if (mSeed > 0.76) {
                vec2 mOff = vec2(
                    sin(uTime * 0.45 + mSeed * 25.0) * 0.22,
                    cos(uTime * 0.38 + mSeed * 19.0) * 0.18
                );
                float md = length(mGv - mOff);
                float mote = smoothstep(0.11, 0.0, md);
                mote *= mote;
                vec3 mc = mix(uAccent, uPrimary, fract(mSeed * 9.3));
                col += mc * mote * 0.42;
            }

            float coreR = 0.152;
            if (dc < 0.72) {
                float edgeFade = smoothstep(0.72, 0.48, dc);
                float wobble1 = sin(t * 0.26) * 0.09;
                float wobble2 = cos(t * 0.22) * 0.08;
                vec4 ring1 = orbitRing(pc, 0.34, 0.108 + wobble1 * 0.18, -0.44 + wobble1, 0.62, 0.4, uTime, uPrimary, uAccent);
                vec4 ring2 = orbitRing(pc, 0.27, 0.088 + wobble2 * 0.16, 0.52 + wobble2, -0.48, 2.1, uTime, uAccent, uPrimary);
                vec4 ring3 = orbitRing(pc, 0.42, 0.140, -0.14 + sin(t * 0.18) * 0.06, 0.28, 4.2, uTime, uSecondary, vec3(0.95, 0.96, 1.0));

                vec3 backRings = ring1.rgb * step(ring1.a, 0.0) + ring2.rgb * step(ring2.a, 0.0) + ring3.rgb * step(ring3.a, 0.0);
                vec3 frontRings = ring1.rgb * step(0.0, ring1.a) + ring2.rgb * step(0.0, ring2.a) + ring3.rgb * step(0.0, ring3.a);
                col += backRings * 0.9 * edgeFade;

                float breath = 1.0 + sin(uTime * 0.85) * 0.025;
                float rEdge = coreR * breath;
                vec2 dir = pc / max(dc, 1e-4);
                float rimNoise = fbm4(dir * 2.4 + vec2(cos(t * 0.45), sin(t * 0.45)) * 0.85);
                float outerAura = exp(-max(dc - rEdge, 0.0) * 6.8) * (0.45 + 0.55 * rimNoise) * edgeFade;
                float tightCorona = exp(-pow(max(abs(dc - rEdge) * 44.0, 0.0), 1.35));

                vec3 auraCol = mix(uPrimary, uSecondary, 0.5 + 0.5 * dir.x * 0.85 + 0.15 * sin(t));
                auraCol = mix(auraCol, uAccent, 0.28 + 0.42 * max(dir.y * 0.7 + dir.x * 0.5, 0.0));
                float outerRing = exp(-pow(max(abs(dc - (rEdge + 0.005)) * 58.0, 0.0), 1.45));
                float innerRing = exp(-pow(max(abs(dc - (rEdge - 0.004)) * 58.0, 0.0), 1.45));

                col += auraCol * outerAura * 0.44;
                col += uAccent * outerRing * 0.82 + uPrimary * innerRing * 0.95 + vec3(1.0, 0.98, 0.95) * tightCorona * 0.62;

                float gemAng = -2.35 + sin(t * 0.25) * 0.35;
                vec2 gemPos = vec2(cos(gemAng), sin(gemAng)) * rEdge;
                float gemDist = length(pc - gemPos);
                float gem = exp(-gemDist * 38.0) * 1.15 + exp(-gemDist * 11.0) * 0.26;
                col += mix(uAccent, vec3(1.0), 0.65) * gem;

                float flareY = exp(-abs(pc.y) * 90.0);
                float flareX = exp(-abs(pc.x) * 3.4);
                col += mix(uPrimary, uAccent, 0.35) * flareY * flareX * 0.42 * edgeFade;

                if (dc < rEdge + 0.006) {
                    float sphereMask = smoothstep(rEdge + 0.004, rEdge - 0.005, dc);
                    float rNorm = clamp(dc / max(rEdge, 1e-4), 0.0, 1.0);
                    float innerRim = pow(max(rNorm, 0.0), 3.6);
                    float innerSwirl = fbm4(pc * 14.0 + vec2(t * 0.25, -t * 0.18));
                    float glassSheen = exp(-length((pc - vec2(-0.055, 0.06)) / max(rEdge * 0.72, 1e-4)) * 2.8);
                    vec3 innerCol = uBg * 0.32
                        + uSecondary * innerSwirl * innerRim * 0.55
                        + auraCol * innerRim * 0.42
                        + mix(uPrimary, vec3(1.0), 0.5) * glassSheen * 0.14;
                    col = mix(col, innerCol, sphereMask * 0.96);
                }

                col += frontRings * edgeFade;
            }

            // Interactive prismatic touch ripples anchored accurately to screen finger coords
            col += applyTouchRipples(toScreenCentered(vUv)) * 0.95;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * Simple Example 1: Silk Aurora
     * Razor-clean, glowing iridescent silk curtains drifting across true velvet obsidian.
     */
    val AURORA_FRAG = COMMON_HEADER + "\n" + """
        float ribbon(vec2 p, float baseY, float amp, float freq, float speed, float t, float width, float phase, out float rays) {
            float wave = sin(p.x * freq + t * speed + phase) * amp
                + sin(p.x * freq * 1.9 - t * speed * 0.62 + phase * 1.7) * (amp * 0.32);
            float d = p.y - (baseY + wave);
            float crest = exp(-abs(d) / max(width * 0.10, 1e-4));
            float upperCurtain = exp(-max(d, 0.0) / max(width * 1.35, 1e-4)) * smoothstep(-0.015, 0.018, d);
            float lowerEdge = exp(-max(-d, 0.0) / max(width * 0.30, 1e-4)) * smoothstep(-0.015, 0.018, -d) * 0.5;
            rays = 0.55 + 0.45 * sin(p.x * 15.0 + t * speed * 1.4 + phase * 2.1 + sin(p.x * 6.0 - t * 0.4) * 1.8);
            return crest * 0.92 + (upperCurtain * 0.55 + lowerEdge * 0.35) * rays;
        }

        void main() {
            float t = uTime * 0.55;
            vec2 pBase = toCentered(vUv);
            vec2 p = pBase + uParallax * 0.07;

            // Deep true obsidian sky so AMOLED glow colors pop dramatically
            vec3 col = mix(uBg * 0.72, mix(uBg, uSecondary * 0.10, 0.35), smoothstep(-0.6, 0.9, vUv.y));

            float rays1, rays2, rays3;
            float r1 = ribbon(p, 0.34, 0.13, 2.35, 0.68, t, 0.17, 0.3, rays1);
            float r2 = ribbon(p, 0.05, 0.17, 1.90, -0.54, t, 0.21, 2.2, rays2);
            float r3 = ribbon(p, -0.26, 0.13, 2.65, 0.80, t, 0.15, 4.1, rays3);

            vec3 grad1 = mix(uPrimary, uAccent, 0.5 + 0.5 * sin(p.x * 1.8 + t * 0.4));
            vec3 grad2 = mix(uSecondary, uPrimary, 0.5 + 0.5 * cos(p.x * 1.6 - t * 0.35));
            vec3 grad3 = mix(uAccent, uSecondary, 0.5 + 0.5 * sin(p.x * 2.2 - t * 0.5));

            col += grad1 * r1 * 0.62;
            col += grad2 * r2 * 0.78;
            col += grad3 * r3 * 0.48;

            // Pinpoint diamond-crisp shimmer motes instead of fuzzy large circles
            vec2 su = (pBase + uParallax * 0.24) * 6.5;
            su.y -= uTime * 0.06;
            vec2 sid = floor(su);
            vec2 sgv = fract(su) - 0.5;
            float sn = hash21(sid + 13.7);
            if (sn > 0.78) {
                vec2 soff = vec2(sin(uTime * 0.5 + sn * 19.0), cos(uTime * 0.42 + sn * 29.0)) * 0.24;
                float sd = length(sgv - soff);
                float tw = 0.45 + 0.55 * sin(uTime * 1.9 + sn * 40.0);
                float spark = exp(-sd * 42.0) * 1.15 + exp(-sd * 14.0) * 0.22;
                col += mix(vec3(1.0), uPrimary, 0.4) * spark * tw * 0.68;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.90;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * Simple Example 2: Liquid Obsidian
     * Minimal architectural dark-glass / molten-mercury contour surface with razor Fresnel sheen.
     */
    val OBSIDIAN_FRAG = COMMON_HEADER + "\n" + """
        float heightField(vec2 p, float t) {
            float h = 0.0;
            h += sin(p.x * 2.8 + t * 0.60 + cos(p.y * 2.0 - t * 0.40)) * 0.42;
            h += cos(p.y * 3.3 - t * 0.48 + sin(p.x * 1.9 + t * 0.34)) * 0.34;
            h += sin((p.x + p.y) * 2.3 + t * 0.46) * 0.20;
            if (uRippleCount > 0) {
                for (int i = 0; i < 4; i++) {
                    if (i >= uRippleCount) break;
                    vec4 r = uRipples[i];
                    if (r.w <= 0.001) continue;
                    float age = r.z;
                    if (age < 0.0 || age > 2.2) continue;
                    float life = 1.0 - age / 2.2;
                    float d = length(p - r.xy);
                    float wave = sin((d - age * 0.48) * 32.0) * exp(-abs(d - age * 0.48) * 11.0);
                    h += wave * life * r.w * 0.38;
                }
            }
            return h;
        }

        void main() {
            float t = uTime * 0.66;
            vec2 pBase = toCentered(vUv);
            vec2 p = pBase + uParallax * 0.06;

            float eps = 0.010;
            float hC = heightField(p, t);
            float hX = heightField(p + vec2(eps, 0.0), t);
            float hY = heightField(p + vec2(0.0, eps), t);
            vec3 n = normalize(vec3((hC - hX) * 4.2, (hC - hY) * 4.2, 1.0));
            vec3 v = vec3(0.0, 0.0, 1.0);

            // Virtual studio lights subtly follow phone tilt & swipe parallax
            vec3 l1 = normalize(vec3(-0.62 + uParallax.x * 0.55, 0.72 + uParallax.y * 0.4, 0.55));
            vec3 l2 = normalize(vec3(0.70 - uParallax.x * 0.45, -0.58 + uParallax.y * 0.35, 0.48));
            vec3 half1 = normalize(l1 + v);
            vec3 half2 = normalize(l2 + v);

            float fresnel = pow(max(1.0 - max(dot(n, v), 0.0), 0.0), 3.4);
            float spec1 = pow(max(dot(n, half1), 0.0), 96.0);
            float spec2 = pow(max(dot(n, half2), 0.0), 64.0);
            float sheen = pow(max(dot(n, half1), 0.0), 16.0);
            float diff = max(dot(n, l1), 0.0) * 0.18 + max(dot(n, l2), 0.0) * 0.12;

            // Razor-crisp iridescent topographic contour lines
            float contourMinor = smoothstep(0.028, 0.004, abs(fract(hC * 3.4 + 0.5) - 0.5));
            float contourMajor = smoothstep(0.022, 0.003, abs(fract(hC * 1.15 + 0.5) - 0.5));

            vec3 col = uBg * 0.85 + uSecondary * diff * 0.28 + uSecondary * sheen * 0.12;
            col += mix(uSecondary, uPrimary, fresnel) * fresnel * 0.50;
            col += mix(uPrimary, vec3(1.0), 0.55) * spec1 * 1.15;
            col += mix(uAccent, uPrimary, 0.25) * spec2 * 0.72;
            col += mix(uPrimary, uAccent, smoothstep(-0.7, 0.7, hC)) * contourMinor * 0.30;
            col += mix(uAccent, vec3(1.0), 0.42) * contourMajor * 0.52;
            col += applyTouchRipples(toScreenCentered(vUv)) * 0.58;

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

    /**
     * Ultra-cheap linear blit used when shaders render at Smart (75%) or Eco (55%) FBO resolution.
     */
    val BLIT_FRAG = """
        #version 300 es
        precision mediump float;
        in vec2 vUv;
        out vec4 fragColor;
        uniform sampler2D uTex;
        void main() {
            fragColor = texture(uTex, vUv);
        }
    """.trimIndent()

    /**
     * Enlarges scenes with very fine detail: a Catmull-Rom filter in five linear reads. It keeps stars and
     * thin lines crisper than the plain blit does.
     */
    val SHARP_BLIT_FRAG = """
        #version 300 es
        precision highp float;
        in vec2 vUv;
        out vec4 fragColor;
        uniform sampler2D uTex;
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
            fragColor = vec4(sum.rgb / sum.a, 1.0);
        }
    """.trimIndent()
}
