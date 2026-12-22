package com.aether.livewall.render

/**
 * The Cabinet of Wonders: five impossible curiosities from a collector's shelf, each one alive.
 * Built for OpenGL ES 3.0 on [AetherShaders.COMMON_HEADER], so every palette, offset, zoom,
 * parallax, ripple, intensity, dim and vignette control works.
 */
object CabinetShaders {

    private val CABINET_HELPERS = """
        const float PI = 3.14159265;
        const float TAU = 6.28318530;

        mat2 rot2(float a) {
            float c = cos(a);
            float s = sin(a);
            return mat2(c, -s, s, c);
        }

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

        // One rendered pixel in centred short-edge units (follows zoom and the FBO quality scale).
        float pixelSize() {
            return 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));
        }

        float portraitBias() {
            return smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
        }

        float sat(float x) {
            return clamp(x, 0.0, 1.0);
        }

        float square(float x) {
            return x * x;
        }

        // pow() of a negative base is undefined, and rounding can push a unit cosine just past one.
        float grazing(float cosV, float power) {
            return pow(max(1.0 - cosV, 0.0), power);
        }

        // Smooth 1D value noise in [-1, 1] with its analytic slope.
        vec2 noise1d(float x) {
            float i = floor(x);
            float f = x - i;
            float a = hash11(i);
            float b = hash11(i + 1.0);
            float u = f * f * (3.0 - 2.0 * f);
            return vec2(mix(a, b, u) * 2.0 - 1.0, (b - a) * 12.0 * f * (1.0 - f));
        }
    """.trimIndent()

    // Smooth value noise from the renderer's shared 64-cubed lattice: one fetch per call.
    private val NOISE_VOLUME = """
        uniform highp sampler3D uVoyageNoise;

        float noise3(vec3 p) {
            vec3 i = floor(p);
            vec3 f = p - i;
            vec3 u = f * f * (3.0 - 2.0 * f);
            return textureLod(uVoyageNoise, (i + u + 0.5) * (1.0 / 64.0), 0.0).r;
        }
    """.trimIndent()

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + body.trimIndent()

    private fun composeWithNoise(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + NOISE_VOLUME + "\n" + body.trimIndent()

    /**
     * Captive Storm
     * A plasma globe. Each streamer is a noise-driven curve from the electrode to the glass, shaded
     * by its slope-corrected distance, so it bows with convection, forks near the glass and hides
     * behind the electrode. A touch pulls the lightning to the finger.
     */
    val CAPTIVE_STORM_FRAG = compose("""
        const float GLOBE_R = 0.405;
        const float TABLE_Y = -0.655;
        const float CORE_R = 0.125;
        const int STREAMERS = 8;

        // Pedestal radius (x) and slope (y) at height y; z marks brass (1) or lacquer (0).
        vec3 pedestal(float y) {
            if (y > -0.360) return vec3(-1.0, 0.0, 0.0);
            if (y > -0.390) {
                float k = (y + 0.375) / 0.015;
                float b = sqrt(max(1.0 - k * k, 0.0));
                return vec3(0.180 + 0.014 * b, -0.9 * k / max(b, 0.25), 1.0);
            }
            if (y > -0.505) {
                float k = (y + 0.390) / -0.115;
                return vec3(0.174 - 0.034 * sin(k * PI), 0.93 * cos(k * PI), 0.0);
            }
            if (y > -0.521) {
                float k = (y + 0.513) / 0.008;
                float b = sqrt(max(1.0 - k * k, 0.0));
                return vec3(0.176 + 0.009 * b, -0.9 * k / max(b, 0.25), 1.0);
            }
            if (y > -0.628) {
                float k = (y + 0.521) / -0.107;
                float e = k * k * (3.0 - 2.0 * k);
                return vec3(0.176 + 0.094 * e, -5.2 * k * (1.0 - k), 0.0);
            }
            float k = (y + 0.6415) / 0.0135;
            float b = sqrt(max(1.0 - k * k, 0.0));
            return vec3(0.274 + 0.012 * b, -0.9 * k / max(b, 0.25), 1.0);
        }

        // One streamer from the electrode along screen direction e to projected length L on the
        // glass (front > 0 is the near side). Returns added light.
        vec3 streamer(vec2 q, vec2 e, float L, float front, float seed, float t, float girth, vec3 body, vec3 tip, vec3 hot) {
            float along = dot(q, e);
            float across = dot(q, vec2(-e.y, e.x));
            float s = clamp(along / L, CORE_R * 0.8, 1.0);
            float over = along - s * L;
            float win = s * (1.0 - s);
            float dwin = 1.0 - 2.0 * s;

            // Slow wander plus the upward bow of rising hot gas.
            vec2 n1 = noise1d(s * 2.3 - t * 0.55 + seed);
            float lean = 1.00 * n1.x + 0.62 * e.x;
            float w = win * lean;
            float dw = dwin * lean + win * 2.30 * n1.y;
            float forkAt = 0.40 + 0.22 * hash11(seed + 5.1);
            float forkS = max(s - forkAt, 0.0);
            if (abs(across - w) > 0.40 + 0.72 * forkS || abs(over) > 0.36) return vec3(0.0);

            vec2 n2 = noise1d(s * 7.0 - t * 1.45 + seed * 1.3 + 40.0);
            vec2 n3 = noise1d(s * 18.0 - t * 2.50 + seed * 2.1 + 80.0);
            float jag = win * (0.24 * n2.x + 0.075 * n3.x);
            float djag = dwin * (0.24 * n2.x + 0.075 * n3.x) + win * (1.68 * n2.y + 1.35 * n3.y);
            float part = smoothstep(0.0, 0.16, forkS);
            float bead = 0.80 + 0.20 * noise1d(s * 6.0 - t * 3.2 + seed).x;

            // The wide halo follows only the slow path, so its falloff stays smooth.
            float sl = dw / L;
            float dh = length(vec2((across - w - 0.6 * jag) / sqrt(1.0 + sl * sl), over));
            float fall = max(1.0 - dh * 2.9, 0.0);
            float halo = (0.020 / (dh + 0.020)) * fall * fall;
            float core = 0.0;
            float glow = 0.0;
            for (int k = 0; k < 3; k++) {
                float off = w + jag;
                float slope = dw + djag;
                float amp = 1.0;
                float wide = girth;
                if (k > 0) {
                    // Tines leave the trunk exactly where it forks, then find their own way.
                    if (forkS <= 0.0) break;
                    float sk = seed + 31.7 * float(k);
                    float side = (k == 1 ? 1.0 : -1.0) * (0.34 + 0.46 * hash11(sk));
                    vec2 m = noise1d(s * 11.0 - t * 1.9 + sk);
                    float edge = win * 0.24 + 0.035;
                    off = w + mix(jag, edge * m.x, part) + side * forkS;
                    slope = dw + mix(djag, edge * 11.0 * m.y, part) + side;
                    amp = 0.62 * smoothstep(0.0, 0.06, forkS);
                    wide = girth * 0.62;
                }
                slope /= L;
                float d = length(vec2((across - off) / sqrt(1.0 + slope * slope), over));
                float c = d / (0.0060 * wide);
                float g = d / (0.0240 * wide);
                core += amp * exp(-c * c);
                glow += amp * exp(-g * g);
            }
            // The streamer's foot spreads where it meets the glass.
            float foot = length(q - e * L);
            float ff = max(1.0 - foot * 2.2, 0.0);
            vec3 hue = mix(body, tip, smoothstep(0.35, 0.95, s));
            vec3 c = hot * core * 3.6 * bead + mix(hue, hot, 0.20) * glow * 1.0 * bead + hue * halo * 1.35;
            c += mix(tip, hot, 0.30) * (exp(-foot * foot * 420.0) * 0.9 + ff * ff * ff * 0.22);
            float behind = mix(0.42 * smoothstep(CORE_R, CORE_R + 0.04, length(q)), 1.0, step(0.0, front));
            return c * behind;
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            vec2 par = uParallax;
            float px = pixelSize();
            vec2 centre = vec2(0.0, 0.075 * portraitBias());
            vec2 p = pBase - centre;

            // A black lacquer table mirrors the whole scene for free: fold the lower screen up.
            float below = max(TABLE_Y - p.y, 0.0);
            float mirror = step(p.y, TABLE_Y);
            p.y = mirror > 0.5 ? 2.0 * TABLE_Y - p.y : p.y;

            vec3 body = uSecondary;
            vec3 tip = uPrimary;
            vec3 hot = mix(uAccent, vec3(1.0), 0.45);

            vec2 q = p / GLOBE_R;
            float r = length(q);
            float breathe = 0.88 + 0.12 * noise1d(t * 0.9).x;

            // Room: the globe throws its colour onto the wall behind.
            vec3 col = uBg * (0.45 + 0.45 * smoothstep(-0.8, 0.9, p.y));
            float wall = exp(-max(r - 0.7, 0.0) * 1.35);
            col += (body * 0.13 + tip * 0.035) * (breathe * wall * wall + 0.12 * wall);

            // Pedestal: black lacquer and brass, both mirroring the globe above.
            vec3 ped = pedestal(p.y);
            if (ped.x > 0.0 && abs(p.x) < ped.x + px) {
                float cov = sat((ped.x - abs(p.x)) / px + 0.5);
                float nx = clamp(p.x / ped.x, -1.0, 1.0);
                float nz = sqrt(max(1.0 - nx * nx, 0.0));
                vec3 n = normalize(vec3(nx, -ped.y, nz + 0.03));
                vec3 rr = reflect(vec3(0.0, 0.0, -1.0), n);
                vec3 P = vec3(p, nz * ped.x);
                float toGlobe = dot(-P, rr);
                float miss = length(P + rr * toGlobe) / GLOBE_R;
                float seen = smoothstep(-0.02, 0.10, toGlobe);
                float disc = smoothstep(1.04, 0.96, miss) * seen;
                vec3 globe = mix(body, tip, 0.32) * (0.12 + 1.05 * exp(-miss * miss * 3.4)) * disc;
                float keyL = smoothstep(0.80, 1.0, dot(rr, normalize(vec3(-0.88 + par.x * 0.2, 0.34, -0.30))));
                float keyR = smoothstep(0.86, 1.0, dot(rr, normalize(vec3(0.90 + par.x * 0.2, 0.22, -0.38))));
                float rimLight = grazing(nz, 2.5);
                vec3 lacquer = uBg * 0.22 + globe * 0.62 * breathe + mix(hot, body, 0.35) * (keyL * 0.42 + keyR * 0.16) + body * 0.26 * rimLight;
                vec3 brassTone = mix(vec3(1.0, 0.66, 0.30), uAccent, 0.18);
                vec3 brass = brassTone * (0.075 + 1.10 * keyL + 0.55 * keyR + 0.20 * smoothstep(-0.2, 0.9, rr.y)) + mix(brassTone, vec3(1.0), 0.25) * globe * 1.7 * breathe + body * 0.20 * rimLight;
                float shade = 0.30 + 0.70 * smoothstep(-0.36, -0.44, p.y);
                col = mix(col, mix(lacquer, brass, ped.z) * mix(shade, 1.0, ped.z), cov);
            }

            if (r < 1.02) {
                float inside = sat((1.0 - r) * GLOBE_R / px + 0.5);
                float nz = sqrt(max(1.0 - r * r, 0.0));
                // Faintly glowing gas, densest around the electrode.
                vec3 gas = body * (0.075 * nz + 0.42 * exp(-r * 4.6)) * breathe + tip * 0.05 * nz * r;

                // Ceramic stalk.
                float stalkW = 0.044 + 0.034 * smoothstep(-0.55, -1.0, q.y);
                float stalk = sat((stalkW - abs(q.x)) * GLOBE_R / px + 0.5) * step(q.y, -CORE_R * 0.6);
                float sn = q.x / stalkW;
                vec3 stalkCol = mix(body, tip, 0.35) * (0.05 + 0.60 * exp((q.y + CORE_R) * 4.2)) * (0.25 + 0.75 * sqrt(max(1.0 - sn * sn, 0.0)));
                vec3 inner = mix(uBg * 0.25 + gas, stalkCol, stalk);

                // Electrode: a dark mirror sheathed in light.
                float cr = r / CORE_R;
                float cz = sqrt(max(1.0 - cr * cr, 0.0));
                vec3 ball = mix(body, tip, 0.40) * 0.10 + mix(tip, hot, 0.5) * (1.70 * grazing(cz, 1.8) + 0.04);
                vec2 gl = q / CORE_R - vec2(-0.36, 0.42);
                ball += hot * 0.75 * exp(-dot(gl, gl) * 11.0);
                inner = mix(inner, ball * breathe, sat((CORE_R - r) * GLOBE_R / px + 0.5));

                // Touches pull the storm toward the finger.
                vec4 grab[4];
                float pulled = 0.0;
                for (int i = 0; i < 4; i++) {
                    grab[i] = vec4(0.0);
                    vec4 rp = uRipples[i];
                    if (i < uRippleCount && rp.w > 0.001 && rp.z >= 0.0 && rp.z <= 2.2) {
                        vec2 T = ((rp.xy - uOffset) / max(uZoom, 0.35) - centre) / GLOBE_R + vec2(1e-3, 2e-3);
                        float tl = length(T);
                        float w = rp.w * smoothstep(0.0, 0.07, rp.z) * exp(-rp.z * 1.15) * (1.0 - smoothstep(1.7, 2.2, rp.z));
                        w *= exp(-max(tl - 1.0, 0.0) * 1.6);
                        grab[i] = vec4(T / tl, clamp(tl, 0.38, 0.97), w);
                        pulled += w;
                    }
                }
                pulled = min(pulled, 1.0);

                vec3 light = vec3(0.0);
                for (int i = 0; i < STREAMERS; i++) {
                    float fi = float(i);
                    // Spread around the clock face, leaving the stalk's sector to darkness.
                    float a = PI * 0.5 + (fi - 3.5) * 0.735 + 0.30 * sin(t * 0.19 + fi * 1.7) + 0.18 * sin(t * 0.43 + fi * 4.1) - par.x * 0.10;
                    float z = sin(t * 0.13 + fi * 2.05 + 0.6);
                    vec2 D = vec2(cos(a), sin(a)) * (1.0 - 0.40 * z * z * (0.55 + 0.45 * sin(fi * 5.0)));
                    D += par * vec2(0.16, 0.10) * z;
                    for (int j = 0; j < 4; j++) {
                        if (grab[j].w >= 0.004) {
                            vec2 dv = grab[j].xy * grab[j].z - D;
                            D += dv * min(grab[j].w * 0.8 * exp(-dot(dv, dv) * 1.3), 0.85);
                        }
                    }
                    float L = length(D);
                    float life = 0.16 + 0.84 * smoothstep(-0.75, 0.55, sin(t * 0.27 + fi * 2.7 + 1.0));
                    float flick = 0.88 + 0.12 * noise1d(t * 4.5 + fi * 19.0).x;
                    light += streamer(q, D / L, min(L, 0.985), z + 0.25, fi * 13.7, t, 1.0, body, tip, hot) * (life * flick * (1.0 - 0.45 * pulled));
                }
                for (int j = 0; j < 4; j++) {
                    if (grab[j].w >= 0.004) {
                        light += streamer(q, grab[j].xy, grab[j].z, 1.0, 91.0 + float(j) * 7.3, t * 1.25, 1.55, body, tip, hot) * grab[j].w * 1.7;
                    }
                }
                inner += light * mix(0.45, 1.0, smoothstep(CORE_R * 0.75, CORE_R * 1.05, r));

                // Glass: a rim that catches the storm, a tall softbox and its echo off the far wall.
                vec3 n = vec3(q, nz);
                vec3 R = vec3(2.0 * nz * n.xy, 2.0 * nz * nz - 1.0);
                float fr = grazing(nz, 3.5);
                float side = 0.30 + 0.70 * square(sat(0.5 + 0.5 * dot(q, vec2(-0.62, 0.78)))) + 0.45 * square(square(sat(0.5 + 0.5 * dot(q, vec2(0.80, -0.60)))));
                vec3 glass = mix(body, tip, 0.35) * (0.42 * fr + 0.55 * smoothstep(0.965, 0.995, r)) * side * breathe;
                vec3 Lw = normalize(vec3(-0.70 + par.x * 0.15, 0.70 - par.y * 0.12, -0.05));
                vec3 Lu = normalize(cross(vec3(0.0, 1.0, 0.0), Lw));
                vec3 Lv = cross(Lw, Lu);
                float face = dot(R, Lw);
                vec2 wb = vec2(dot(R, Lu), dot(R, Lv)) / max(face, 0.05);
                float box = smoothstep(0.30, 0.24, abs(wb.x)) * smoothstep(0.62, 0.50, abs(wb.y)) * step(0.05, face);
                float grade = 0.35 + 0.65 * smoothstep(-0.6, 0.6, wb.y);
                vec3 Re = vec3(2.0 * nz * q * 1.10, 2.0 * nz * nz - 1.0);
                vec2 echo = vec2(Re.x - 0.72 - par.x * 0.12, Re.y + 0.66);
                float box2 = exp(-dot(echo * vec2(5.0, 3.6), echo * vec2(5.0, 3.6)));
                glass += mix(hot, body, 0.30) * (box * grade * 0.30 + box2 * 0.09);
                inner += glass;
                col = mix(col, inner, inside);
            }

            // Table: a horizon glint, then a fading, slightly dimmer reflection.
            float edge = exp(-abs(pBase.y - centre.y - TABLE_Y) / 0.0025);
            col += mix(body, tip, 0.35) * edge * 0.10 * exp(-abs(p.x) * 3.0);
            col *= mix(1.0, 0.50 * exp(-below * 3.4), mirror);

            col += applyTouchRipples(sp) * 0.12;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Bottled Tide
     * A corked bottle with a working sea inside. The glass is a real cylinder: rays that enter
     * below the waterline see the lit depths and a circling whale, rays that enter above it are
     * marched onto the swell, and a tiny ship rides the slope behind the nearer crests. The sea
     * stays level when the phone tilts.
     */
    val BOTTLED_TIDE_FRAG = composeWithNoise("""
        const float BOTTLE_R = 0.365;
        const float BASE_Y = -0.640;
        const float FLOOR_Y = -0.598;
        const float SEA_Y = -0.140;
        const float EYE_D = 3.0;
        const float SHIP = 0.132;
        const float WHALE = 0.140;

        // A web of focused light: far from every point of three tumbling lattices.
        float caustic(vec2 p, float t) {
            const mat3 tumble = mat3(0.36, -0.80, 0.48, 0.48, 0.60, 0.64, -0.80, 0.0, 0.60);
            p += 0.17 * sin(p.yx * 1.6 + t * vec2(0.37, 0.43));
            vec3 k = vec3(p, t * 0.17);
            float m = 1.0;
            for (int i = 0; i < 3; i++) {
                k = tumble * k * 1.12 + 0.37;
                vec3 f = fract(k) - 0.5;
                m = min(m, dot(f, f));
            }
            m *= 2.45;
            return m * m * m;
        }

        // Crest-sharpened swell: height in x, slope in yz.
        vec3 sea(vec2 p, float t, int octaves) {
            vec2 d = vec2(0.90, 0.44);
            float f = 10.5;
            float a = 0.046;
            float w = 1.25;
            vec3 s = vec3(-0.0445, -uParallax.x * 0.17, uParallax.y * 0.10);
            s.x += dot(p, s.yz);
            vec2 q = p;
            for (int i = 0; i < 6; i++) {
                if (i >= octaves) break;
                float ph = dot(q, d) * f + t * w + float(i) * 2.1;
                float e = exp(sin(ph) - 1.0);
                float g = e * cos(ph);
                s.x += a * e;
                s.yz += a * f * g * d;
                q += d * (g * a * 0.55);
                d = vec2(d.x * -0.37 - d.y * 0.93, d.x * 0.93 + d.y * -0.37);
                f *= 1.58;
                a *= 0.55;
                w *= 1.24;
            }
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 rp = uRipples[i];
                if (rp.w > 0.001 && rp.z >= 0.0 && rp.z <= 2.2) {
                    vec2 c = p - vec2(clamp((rp.x - uOffset.x) / max(uZoom, 0.35), -0.30, 0.30), 0.0);
                    float r = length(c) + 1e-4;
                    float x = r - rp.z * 0.42;
                    float env = rp.w * 0.020 * exp(-x * x * 160.0 - rp.z * 1.5) * smoothstep(0.0, 0.12, rp.z);
                    s.x += env * cos(x * 42.0);
                    s.yz -= env * (42.0 * sin(x * 42.0) + 320.0 * x * cos(x * 42.0)) * c / r;
                }
            }
            return s;
        }

        float segment(vec2 p, vec2 a, vec2 b) {
            vec2 pa = p - a;
            vec2 ba = b - a;
            return length(pa - ba * sat(dot(pa, ba) / dot(ba, ba)));
        }

        // A little brig, drawn in the plane through the bottle's axis. Premultiplied colour, alpha.
        vec4 brig(vec2 u, float w, float t, vec3 cloth, vec3 timber, vec3 lamp) {
            vec4 o = vec4(0.0);
            if (abs(u.x) > 1.7 || u.y < -0.45 || u.y > 1.85) return o;
            float aw = 1.0 / w;
            float lampLit = exp(-length(u - vec2(-0.98, 0.52)) * 1.35);

            // Rigging, then masts and yards.
            float line = min(min(segment(u, vec2(-0.02, 1.66), vec2(0.86, 0.30)), segment(u, vec2(-0.02, 1.62), vec2(-0.98, 0.36))),
                min(segment(u, vec2(0.56, 1.42), vec2(1.44, 0.50)), segment(u, vec2(-0.56, 1.36), vec2(-1.04, 0.38))));
            o = mix(o, vec4(timber * 0.8, 1.0), 0.55 * sat(0.5 + (0.007 - line) * aw));
            for (int m = 0; m < 3; m++) {
                float fm = float(m);
                float mx = -0.56 + 0.56 * fm;
                float mh = m == 1 ? 1.16 : (m == 0 ? 0.95 : 1.0);
                float mast = max(abs(u.x - mx) - 0.017, max(u.y - 1.45 * mh, 0.05 - u.y));
                o = mix(o, vec4(timber * (1.0 + 1.6 * lampLit), 1.0), sat(0.5 - mast * aw));
                for (int k = 0; k < 3; k++) {
                    float fk = float(k);
                    float y0 = (0.335 + 0.405 * fk - 0.028 * fk * fk) * mh;
                    float y1 = y0 + (0.365 - 0.055 * fk) * mh;
                    float hw = 0.272 - 0.050 * fk;
                    float v = (u.y - y0) / (y1 - y0);
                    if (v >= -0.1 && v <= 1.1) {
                        float x = u.x - mx - 0.062 * sin(PI * sat(v)) - 0.012 * sin(t * 1.3 + fm * 1.9 + fk);
                        float wide = hw * (1.0 - 0.15 * v);
                        float foot = y0 + 0.060 * (1.0 - (x * x) / (hw * hw));
                        float d = max(abs(x) - wide, max(foot - u.y, u.y - y1));
                        float c = sat(0.5 - d * aw);
                        float bend = x / wide;
                        float seam = 1.0 - 0.10 * smoothstep(0.10, 0.02, abs(fract(bend * 1.5 + 0.5) - 0.5));
                        float glow = 0.42 + 0.40 * sin(PI * sat(v)) * (1.0 - 0.45 * bend) - 0.16 * smoothstep(0.75, 1.0, v);
                        o = mix(o, vec4((cloth * glow + lamp * lampLit * 1.05) * seam, 1.0), c);
                        float yard = max(abs(u.y - y1) - 0.012, abs(u.x - mx) - wide * 1.08);
                        o = mix(o, vec4(timber * (0.8 + 2.0 * lampLit), 1.0), sat(0.5 - yard * aw));
                    }
                }
            }
            // Jibs on the forestay, a pennant at the main.
            vec2 j = u - vec2(0.98 + 0.02 * sin(t * 1.1), 0.0);
            for (int k = 0; k < 2; k++) {
                float fk = float(k);
                vec2 g = j - vec2(-0.105 + 0.235 * fk, 0.055 - 0.015 * fk);
                float size = 1.0 - 0.16 * fk;
                float luff = dot(g, vec2(0.735, 0.678)) - 0.335 * size;
                float leech = -g.x - 0.145 * size - 0.075 * sin(sat((g.y - 0.25) / 0.6) * PI);
                float jib = max(max(luff, 0.29 + 0.16 * g.x - g.y), leech);
                o = mix(o, vec4(cloth * (0.70 - 0.9 * g.x + 0.12 * fk) * (0.80 + 0.35 * g.y), 1.0), sat(0.5 - jib * aw));
            }
            float fx = (u.x + 0.01) / -0.40;
            float fy = u.y - 1.72 - 0.035 * sin(fx * 7.0 - t * 5.5) * fx;
            float flagD = max(abs(fy) - 0.040 * (1.0 - fx * 0.75), max(-fx, fx - 1.0) * 0.40);
            o = mix(o, vec4(lamp * 0.62, 1.0), sat(0.5 - flagD * aw));

            // Hull with a raised stern, a pale wale and lit cabins.
            float sheer = 0.125 + 0.095 * u.x * u.x + 0.165 * smoothstep(-0.50, -0.58, u.x) + 0.050 * smoothstep(0.62, 0.70, u.x);
            float bow = 0.90 + 0.40 * u.y - 0.12 * smoothstep(0.0, -0.3, u.y);
            float hull = max(max(u.y - sheer, -0.32 - u.y), max(u.x - bow, -1.02 - 0.16 * u.y - u.x));
            float sprit = segment(u, vec2(0.92, 0.24), vec2(1.46, 0.50)) - 0.016;
            o = mix(o, vec4(timber * 1.2, 1.0), sat(0.5 - sprit * aw));
            float wale = smoothstep(0.022, 0.008, abs(u.y - 0.055 - 0.07 * u.x * u.x));
            float plank = 0.85 + 0.15 * smoothstep(0.10, 0.30, abs(fract(u.y * 17.0) - 0.5));
            vec3 wood = timber * (0.62 + 0.9 * smoothstep(-0.12, 0.25, u.y)) * plank + cloth * wale * 0.20 + lamp * 0.30 * exp(-length(u - vec2(-1.0, 0.40)) * 3.4);
            vec2 port = vec2(fract((u.x + 0.44) / 0.21) - 0.5, (u.y + 0.030 - 0.06 * u.x * u.x) / 0.21);
            float lit = smoothstep(0.17, 0.11, max(abs(port.x), abs(port.y))) * step(-0.44, u.x) * step(u.x, 0.61);
            vec2 cab = vec2(fract((u.x + 0.98) / 0.13) - 0.5, (u.y - 0.255) / 0.13);
            lit += 1.35 * smoothstep(0.34, 0.26, max(abs(cab.x), abs(cab.y) * 0.85)) * step(-0.97, u.x) * step(u.x, -0.60);
            wood = mix(wood, lamp * 1.9, lit);
            o = mix(o, vec4(wood, 1.0), sat(0.5 - hull * aw));
            return o;
        }

        float whaleSdf(vec3 p, float t) {
            float wave = 0.15 * sin(t * 1.15 + p.x * 1.9) * smoothstep(0.45, -1.0, p.x);
            p.y -= wave;
            float xc = clamp(p.x, -0.96, 0.998);
            float u = 0.5 + 0.5 * xc;
            float r = 0.560 * pow(u, 0.86) * sqrt(1.0 - u) * (1.0 + 0.10 * smoothstep(0.6, 1.0, u));
            float body = length(vec3(p.x - xc, p.y * 1.10 + 0.05 * u, p.z)) - r;
            float az = abs(p.z);
            float fluke = max(abs(p.y) - 0.022, length(vec2((p.x + 1.05 + az * 0.42) * 2.1, p.z)) - 0.36) * 0.75;
            vec3 a = vec3(p.x - 0.36, p.y + 0.11, az - 0.14);
            vec3 w = vec3(-0.55, -0.34 + 0.12 * sin(t * 0.7), 0.76);
            float h = clamp(dot(a, w) / dot(w, w), 0.0, 0.62);
            float fin = length(a - w * h) - mix(0.075, 0.018, h / 0.62);
            float d = min(fluke, fin);
            float k = sat(0.5 + 0.5 * (d - body) / 0.07);
            d = mix(d, body, k) - 0.07 * k * (1.0 - k);
            return d * 0.72;
        }

        // Window light on glass, by reflected direction.
        float windows(vec3 R) {
            float a = atan(R.x, R.z);
            float left = smoothstep(-1.95, -1.80, a) * smoothstep(-1.12, -1.26, a);
            left *= 1.0 - smoothstep(0.062, 0.040, abs(a + 1.55));
            float right = smoothstep(1.90, 1.98, a) * smoothstep(2.26, 2.14, a);
            return (left + 0.45 * right) * smoothstep(0.86, 0.70, R.y);
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            float px = pixelSize();
            vec2 p = pBase - vec2(0.0, 0.060 * portraitBias());
            vec3 ro = vec3(uParallax.x * 0.34, 0.47 + uParallax.y * 0.14, EYE_D);
            vec3 rd = vec3(p - ro.xy, -EYE_D);

            vec3 glowTeal = uPrimary;
            vec3 deep = uSecondary;
            vec3 lamp = uAccent;

            // The ship rides a smoothed swell.
            float sx = 0.045 * sin(t * 0.13);
            vec3 ride = sea(vec2(sx, 0.0), t, 2);
            float roll = atan(ride.y * 0.62) + 0.03 * sin(t * 0.8);
            vec2 shipAt = vec2(sx, SEA_Y + ride.x + 0.006);
            vec2 su = rot2(roll) * (p - shipAt) / SHIP;
            vec2 lampAt = shipAt + transpose(rot2(roll)) * vec2(-1.06, 0.50) * SHIP;
            float flame = 0.88 + 0.12 * noise1d(t * 3.1).x;

            // Room, wall glow and shelf.
            vec3 col = uBg * (0.55 + 0.45 * smoothstep(-0.9, 0.8, p.y));
            vec2 gp = (p - vec2(0.0, -0.22)) * vec2(1.05, 0.85);
            float wall = exp(-dot(gp, gp) * 2.3);
            col += deep * 0.36 * wall + glowTeal * 0.05 * wall * wall;

            float a = dot(rd.xz, rd.xz);
            float b = dot(ro.xz, rd.xz);
            float c = dot(ro.xz, ro.xz) - BOTTLE_R * BOTTLE_R;
            float disc = b * b - a * c;
            float sq = sqrt(max(disc, 0.0));
            float sF = (-b - sq) / a;
            float sB = (-b + sq) / a;

            if (rd.y < -0.01) {
                float sT = (BASE_Y - ro.y) / rd.y;
                vec3 T = ro + rd * sT;
                float board = smoothstep(-1.02, -0.99, T.z);
                float rT = length(T.xz);
                float gap = max(rT - BOTTLE_R, 0.0);
                float grain = noise3(vec3(T.x * 3.0, T.z * 34.0, 5.0)) * 0.6 + noise3(vec3(T.x * 9.0, T.z * 90.0, 9.0)) * 0.4;
                vec3 wood = mix(uBg * 1.3, lamp * 0.045, 0.55) * (0.45 + 0.75 * grain) * exp(-rT * 0.7);
                float near = exp(-gap * 5.4);
                float veins = near > 0.02 ? caustic(T.xz * vec2(7.2, 6.0) * (1.0 - 0.30 * sat(gap * 1.4)) + 3.0, t) : 0.0;
                float front = 0.30 + 0.70 * smoothstep(-0.25, 0.45, T.z);
                wood += glowTeal * near * front * (0.035 + 1.05 * veins * (0.45 + 0.55 * grain));
                wood += deep * near * 0.17;
                // Polished shelf: the lit water column mirrored below the bottle.
                if (disc > 0.0 && sF > sT) {
                    float yr = BASE_Y - rd.y * (sF - sT);
                    float ux = 1.0 - abs(p.x) / BOTTLE_R;
                    float inSea = smoothstep(SEA_Y + 0.16, SEA_Y - 0.10, yr) * smoothstep(BASE_Y, BASE_Y + 0.05, yr);
                    ux = smoothstep(0.0, 0.10 + 1.1 * (yr - BASE_Y), ux);
                    wood += mix(deep * 0.6, glowTeal, smoothstep(-0.50, SEA_Y, yr)) * inSea * ux * 0.13 * (0.5 + 0.5 * grain);
                }
                wood *= 1.0 - 0.80 * exp(-gap * 42.0) * (1.0 - smoothstep(0.0, 0.5, T.z) * 0.5);
                col = mix(col, wood, board);
            }

            // Bottle: straight body in 3D, shoulder and neck by profile.
            float sideX = p.x > 0.0 ? 1.0 : -1.0;
            float bent = (sideX * BOTTLE_R - ro.x) / EYE_D;
            float bodyR = BOTTLE_R * sqrt(1.0 + bent * bent);
            float k = sat((p.y - 0.100) / 0.205);
            float s3 = k * k * (3.0 - 2.0 * k);
            float neckR = 0.092;
            float rad = mix(bodyR, neckR, s3);
            float slope = (neckR - BOTTLE_R) * 6.0 * k * (1.0 - k) / 0.205;
            float lip = (p.y - 0.462) / 0.017;
            if (abs(lip) < 1.0) {
                float bulge = sqrt(1.0 - lip * lip);
                rad = max(rad, 0.098 + 0.016 * bulge);
                slope = -0.9 * lip / max(bulge, 0.3);
            }
            float glassTop = smoothstep(0.479 + px, 0.479, p.y);
            float cover = sat((rad - abs(p.x)) / px * (1.0 / sqrt(1.0 + slope * slope * 0.6)) + 0.5) * glassTop;
            vec3 F = ro + rd * sF;
            if (p.y < 0.0) cover *= disc > 0.0 ? sat((F.y - BASE_Y) / px + 0.5) : 0.0;

            // Cork, half in the neck.
            float corkR = 0.079 + 0.010 * smoothstep(0.36, 0.55, p.y);
            float corkTop = 0.548 - 0.010 * (p.x * p.x) / (corkR * corkR);
            float cork = sat((corkR - abs(p.x)) / px + 0.5) * sat((corkTop - p.y) / px + 0.5) * sat((p.y - 0.372) / px + 0.5);
            vec3 corkCol = vec3(0.0);
            if (cork > 0.0) {
                float cx = p.x / corkR;
                float pit = noise3(vec3(asin(clamp(cx, -1.0, 1.0)) * 17.0, p.y * 190.0, 3.0));
                float speck = smoothstep(0.62, 0.78, noise3(vec3(asin(clamp(cx, -1.0, 1.0)) * 9.0, p.y * 84.0, 14.0))) * (0.5 + 0.5 * pit);
                vec3 tone = mix(vec3(0.50, 0.30, 0.16), lamp, 0.22);
                float shade = 0.10 + 0.55 * smoothstep(0.55, -0.75, cx) * sqrt(max(1.0 - cx * cx, 0.0)) + 0.14 * smoothstep(0.75, 1.0, cx);
                corkCol = tone * shade * (0.72 + 0.45 * pit) * (1.0 - 0.45 * speck);
                corkCol += deep * 0.10 * smoothstep(0.45, 0.37, p.y);
                col = mix(col, corkCol, cork * step(0.479, p.y));
            }

            if (cover > 0.0) {
                vec3 inner = col * 0.62 + deep * 0.030;
                // Air above the swell, and wave light rippling on the glass overhead.
                float haze = exp(-max(p.y - SEA_Y, 0.0) * 5.2);
                float mist = noise3(vec3(p.x * 5.0 + t * 0.10, p.y * 9.0 - t * 0.03, t * 0.08));
                inner += (deep * 0.20 + glowTeal * 0.060) * haze * (0.40 + 1.2 * mist);
                if (p.y > -0.10) {
                    float play = caustic(vec2(p.x * 8.0 + 4.0, p.y * 14.0 - t * 0.10), t);
                    inner += (glowTeal * 0.8 + deep * 0.3) * play * 0.17 * smoothstep(-0.06, 0.12, p.y) * smoothstep(0.40, 0.14, p.y);
                }
                float ux = clamp(p.x / rad, -1.0, 1.0);
                float nz = sqrt(max(1.0 - ux * ux, 0.0));
                float line = 0.0;
                bool drowned = false;
                float seaward = 1e5;
                if (p.y < 0.115 && disc > 0.0) {
                    vec3 front = sea(F.xz, t, 5);
                    float level = SEA_Y + front.x;
                    drowned = F.y < level;
                    line = (F.y - level) / sqrt(1.0 + 0.4 * dot(front.yz, front.yz));
                    vec3 dir = normalize(rd);
                    if (drowned) {
                        vec3 n = vec3(F.x, 0.0, F.z) / BOTTLE_R;
                        vec3 d = refract(dir, n, 0.76);
                        float L = -2.0 * dot(F.xz, d.xz) / dot(d.xz, d.xz);
                        float Lf = d.y < 0.0 ? (FLOOR_Y - F.y) / d.y : 1e3;
                        bool ground = Lf > 0.0 && Lf < L;
                        L = max(min(L, Lf), 0.0);
                        vec3 behind = deep * 0.10;
                        if (ground) {
                            vec3 G = F + d * L;
                            float dune = noise3(vec3(G.x * 9.0 + 1.5 * sin(G.z * 11.0), G.z * 26.0, 2.0));
                            float light = caustic(G.xz * 8.5, t);
                            behind = mix(deep * 0.55, lamp * 0.42, 0.50) * (0.16 + 0.34 * dune) + (glowTeal * 0.85 + vec3(0.10)) * light * 1.05 * (0.55 + 0.45 * dune);
                            behind *= 1.0 - 0.55 * smoothstep(0.75, 1.0, length(G.xz) / BOTTLE_R);
                        }
                        // The whale circles below the keel.
                        float oa = t * 0.170 + 3.75;
                        oa += 0.36 * sin(2.0 * oa);
                        vec3 wc = vec3(0.165 * cos(oa), -0.385 + 0.034 * sin(t * 0.21), -0.150 * sin(oa));
                        vec3 wf = vec3(-sin(oa), 0.0, -cos(oa));
                        vec3 ws = vec3(-wf.z, 0.0, wf.x);
                        vec3 oc = F - wc;
                        float hb = dot(oc, d);
                        float hd = hb * hb - dot(oc, oc) + 0.0400;
                        if (hd > 0.0) {
                            float reach = sqrt(hd);
                            float s = max(-hb - reach, 0.0);
                            float far = min(-hb + reach, L);
                            float gone = 1.0;
                            vec3 w = vec3(0.0);
                            for (int i = 0; i < 20; i++) {
                                vec3 q = oc + d * s;
                                w = vec3(dot(q, wf), q.y, dot(q, ws)) / WHALE;
                                gone = whaleSdf(w, t);
                                if (gone < 0.012 || s > far) break;
                                s += gone * WHALE;
                            }
                            if (gone < 0.020 && s < far) {
                                vec2 e = vec2(0.02, 0.0);
                                vec3 wn = normalize(vec3(whaleSdf(w + e.xyy, t), whaleSdf(w + e.yxy, t), whaleSdf(w + e.yyx, t)) - gone);
                                vec3 P = F + d * s;
                                vec3 view = vec3(dot(d, wf), d.y, dot(d, ws));
                                float up = 0.5 + 0.5 * wn.y;
                                float net = caustic(P.xz * 13.0 + P.y * 4.0, t);
                                float edge = grazing(max(-dot(wn, view), 0.0), 2.5);
                                float groove = 0.80 + 0.20 * smoothstep(0.15, 0.45, abs(fract(w.z * 14.0) - 0.5)) ;
                                vec3 skin = mix(deep * 0.55 + glowTeal * 0.16, uBg * 0.6 + deep * 0.12, smoothstep(0.25, 0.60, up));
                                skin *= mix(groove, 1.0, smoothstep(-0.25, 0.05, wn.y));
                                behind = skin + (glowTeal * 0.9 + vec3(0.15)) * up * up * up * (0.05 + 0.75 * net) + glowTeal * edge * 0.20;
                                L = s;
                            }
                        }
                        // Light scattered along the way, with shafts falling from the swell.
                        vec3 scatter = vec3(0.0);
                        for (int i = 0; i < 4; i++) {
                            float s = L * (float(i) + 0.5) * 0.25;
                            vec3 P = F + d * s;
                            float dep = max(level - P.y, 0.0);
                            float shaft = noise3(vec3(P.x * 9.0 + dep * 3.4, P.z * 6.0 - dep, t * 0.26));
                            float li = exp(-dep * 4.6) * (0.16 + 2.7 * shaft * shaft * shaft);
                            float warm = exp(-length(P - vec3(lampAt, 0.03)) * 8.5);
                            scatter += (mix(deep, glowTeal, exp(-dep * 5.5)) * li + lamp * warm * 0.55 * flame) * exp(-s * 1.5);
                        }
                        inner = behind * exp(-L * 2.3) + scatter * L * 0.82 + deep * 0.075 + glowTeal * 0.006;
                        // Motes in the water.
                        vec2 mg = vec2(p.x * 1.0, p.y - t * 0.006) * 26.0;
                        vec2 mi = floor(mg);
                        float mh = hash21(mi);
                        vec2 mo = mg - mi - 0.5 - 0.32 * vec2(sin(t * 0.5 + mh * 40.0), cos(t * 0.4 + mh * 70.0));
                        inner += glowTeal * step(0.72, mh) * exp(-dot(mo, mo) * 260.0) * (0.5 + 0.5 * sin(t * 1.3 + mh * 90.0)) * 0.8;
                    } else {
                        if (rd.y < -0.01) {
                            float top = SEA_Y + 0.066 + abs(uParallax.x) * 0.062 + abs(uParallax.y) * 0.03;
                            float bottom = SEA_Y - 0.048 - abs(uParallax.x) * 0.062 - abs(uParallax.y) * 0.03;
                            float s0 = max(sF, (top - ro.y) / rd.y);
                            float s1 = min(sB, (bottom - ro.y) / rd.y);
                            float prev = s0;
                            float fPrev = 1.0;
                            float hit = -1.0;
                            if (s1 > s0) {
                                float ds = (s1 - s0) / 12.0;
                                for (int i = 0; i <= 12; i++) {
                                    float s = s0 + ds * float(i);
                                    vec3 P = ro + rd * s;
                                    float g = P.y - SEA_Y - sea(P.xz, t, 4).x;
                                    if (g < 0.0) {
                                        hit = i == 0 ? s : mix(prev, s, fPrev / (fPrev - g));
                                        break;
                                    }
                                    prev = s;
                                    fPrev = g;
                                }
                            }
                            if (hit > 0.0) {
                                seaward = hit;
                                vec3 W = ro + rd * hit;
                                vec3 h = sea(W.xz, t, 6);
                                vec3 n = normalize(vec3(-h.y, 1.0, -h.z));
                                vec3 R = reflect(dir, n);
                                R.y = abs(R.y);
                                float cosV = max(-dot(n, dir), 0.0);
                                float fres = 0.03 + 0.97 * grazing(cosV, 5.0);
                                float crest = smoothstep(-0.030, 0.050, h.x);
                                vec3 water = deep * (0.16 + 0.30 * crest) + glowTeal * (0.035 + 0.50 * crest * crest * crest);
                                vec3 sky = mix(glowTeal * 0.26 + deep * 0.45, deep * 0.10, smoothstep(0.0, 0.55, R.y)) + vec3(0.75, 0.92, 1.0) * 0.55 * smoothstep(0.72, 0.98, R.y);
                                // Ship and lamp mirrored in the swell in front of the hull.
                                if (W.z > 0.0 && R.z < -0.05) {
                                    float s = -W.z / R.z;
                                    vec2 m = (W.xy + R.xy * s - shipAt) / SHIP;
                                    float sail = smoothstep(1.0, 0.45, abs(m.x)) * smoothstep(0.15, 0.40, m.y) * smoothstep(1.75, 1.0, m.y);
                                    float dark = smoothstep(1.05, 0.85, abs(m.x)) * smoothstep(0.34, 0.12, m.y);
                                    sky = mix(sky, uBg, dark * 0.85);
                                    sky += mix(vec3(0.70, 0.86, 0.90), lamp, 0.45) * sail * 0.34;
                                }
                                water = mix(water, sky, fres);
                                vec3 Lp = vec3(lampAt, 0.03) - W;
                                float ld = length(Lp);
                                Lp /= ld;
                                float spec = pow(max(dot(R, Lp), 0.0), 40.0);
                                water += lamp * flame * (spec * 2.4 + max(dot(n, Lp), 0.0) * 0.16) / (1.0 + ld * ld * 130.0);
                                vec3 key = normalize(vec3(-0.62, 0.70, 0.36));
                                water += vec3(0.80, 0.95, 1.0) * pow(max(dot(R, key), 0.0), 90.0) * 0.85;
                                float froth = noise3(vec3(W.xz * 42.0, t * 0.55)) * noise3(vec3(W.xz * 19.0 + 5.0, t * 0.35));
                                water += (glowTeal * 0.8 + vec3(0.20, 0.26, 0.26)) * smoothstep(0.22, 0.46, froth * (0.35 + 1.05 * crest)) * smoothstep(0.35, 0.95, crest) * 0.95;
                                float rim = BOTTLE_R - length(W.xz);
                                water += glowTeal * 0.34 * exp(-rim * 60.0);
                                inner = water;
                            }
                        }
                        if (seaward > 1.0) {
                            vec4 hullPix = brig(su, px / SHIP, t, mix(vec3(0.74, 0.84, 0.86), glowTeal, 0.16) * 0.50, mix(vec3(0.16, 0.085, 0.045), deep, 0.18) * 0.75, lamp * flame);
                            inner = mix(inner, hullPix.rgb, hullPix.a);
                        }
                    }
                }
                // Stern lantern, its halo and the light it leaves in the mist.
                vec2 lq = p - lampAt;
                float ll = length(lq);
                if (!drowned) {
                    inner += lamp * flame * (1.5 * exp(-ll * ll * 26000.0) + 0.60 * exp(-ll * 75.0) + 0.26 * exp(-ll * 13.0) + 0.07 * exp(-ll * 4.2));
                }
                // Meniscus: the sea pressed against the glass.
                if (p.y < 0.115 && disc > 0.0) {
                    float m = abs(line + 0.0015);
                    inner += (glowTeal * 0.75 + vec3(0.18, 0.24, 0.24)) * smoothstep(0.0048, 0.0010, m) * (0.45 + 0.55 * nz);
                    inner += glowTeal * 0.22 * exp(-max(-line, 0.0) * 46.0) * step(line, 0.0);
                    // Heavy glass foot, lit from inside.
                    float foot = (F.y - BASE_Y) / (FLOOR_Y - BASE_Y);
                    if (foot < 1.0 && foot > -0.5) {
                        float band = 0.12 + 0.60 * exp(-abs(foot - 0.88) * 9.0) + 0.36 * exp(-abs(foot - 0.22) * 8.0);
                        float swim = 0.72 + 0.55 * noise3(vec3(ux * 5.0, foot * 1.2, t * 0.22));
                        inner = mix(deep * 0.5, glowTeal, 0.42) * band * swim * (0.35 + 0.65 * nz) + glowTeal * 0.55 * smoothstep(0.90, 0.99, abs(ux)) * band;
                    }
                }

                // Cork seen through the neck.
                inner = mix(inner, corkCol * 0.80, cork * step(p.y, 0.479));

                // The glass itself: thick edges, window light, a cool rim.
                vec3 n = normalize(vec3(ux, -slope, nz + 0.02));
                vec3 R = reflect(vec3(0.0, 0.0, -1.0), n);
                float wet = smoothstep(0.02, -0.06, p.y - SEA_Y);
                float au = abs(ux);
                float wallDark = smoothstep(0.925, 0.965, au) * (1.0 - smoothstep(0.965, 0.990, au));
                float wallLite = smoothstep(0.972, 0.992, au);
                inner *= 1.0 - 0.62 * wallDark;
                vec3 rim = mix(deep * 0.75 + vec3(0.06, 0.09, 0.10), glowTeal * 0.60, wet);
                inner += rim * (wallLite * 0.62 + 0.22 * grazing(nz, 3.0));
                float lights = windows(R);
                float fade = mix(0.55, 1.0, smoothstep(-0.55, 0.25, p.y));
                float pane = 0.55 + 0.45 * smoothstep(-0.35, 0.10, p.y) + 0.25 * noise3(vec3(ux * 3.0, p.y * 4.0, 1.0)) - 0.12;
                inner += mix(vec3(0.72, 0.90, 1.0), glowTeal, 0.18) * lights * 0.24 * fade * pane;
                float crown = smoothstep(0.35, 1.0, k) * (1.0 - smoothstep(0.30, 0.31, p.y) * 0.4);
                inner += (deep * 0.35 + vec3(0.05, 0.07, 0.08)) * crown * square(1.0 - nz);
                if (abs(lip) < 1.0) inner += (deep * 0.30 + vec3(0.10, 0.13, 0.14)) * (0.35 + 0.65 * smoothstep(-0.2, 0.8, lip)) * (0.4 + 0.6 * nz);
                col = mix(col, inner, cover);
            }

            // Lantern light spilling through the glass into the room.
            col += lamp * 0.018 * flame * exp(-length(p - lampAt) * 3.0);
            col += applyTouchRipples(sp) * 0.12;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Midnight Tourbillon
     * A watch movement in layers of analytic distance fields that carry their own gradients, so
     * every tooth, spoke and bridge gets a polished bevel for free. The train meshes tooth for gap,
     * the cage turns once a minute, the balance swings and its hairspring breathes with it.
     */
    val MIDNIGHT_TOURBILLON_FRAG = composeWithNoise("""
        const vec2 TC = vec2(0.0, -0.010);
        const float WELL = 0.348;
        const float PITCH = 0.0224;

        // Every shape is (signed distance, outward gradient).
        vec3 discD(vec2 p, float r) {
            float l = max(length(p), 1e-4);
            return vec3(l - r, p / l);
        }

        vec3 ringD(vec2 p, float r, float w) {
            float l = max(length(p), 1e-4);
            return vec3(abs(l - r) - w, p / l * (l > r ? 1.0 : -1.0));
        }

        vec3 blendMin(vec3 a, vec3 b, float k) {
            float h = sat(0.5 + 0.5 * (b.x - a.x) / k);
            vec3 m = mix(b, a, h);
            m.x -= k * h * (1.0 - h);
            return m;
        }

        // Toothed wheel with filleted crossings.
        vec3 wheel(vec2 p, float ang, float n, float R, float tooth, float spokes, float rim, float hub, float arm) {
            float l = max(length(p), 1e-4);
            vec2 u = p / l;
            vec2 v = vec2(-u.y, u.x);
            float a = atan(p.y, p.x) - ang;
            float f = fract(a * n / TAU + 0.5) - 0.5;
            float k = sat((abs(f) - 0.150) / 0.170);
            float edge = R + tooth * (1.0 - 2.0 * k * k * (3.0 - 2.0 * k));
            float sl = 12.0 * tooth * k * (1.0 - k) * n / (0.170 * TAU * R) * (f > 0.0 ? 1.0 : -1.0);
            float inv = 1.0 / sqrt(1.0 + sl * sl);
            vec3 d = vec3((l - edge) * inv, (u + v * sl) * inv);
            if (spokes > 0.5) {
                float sa = TAU / spokes;
                float b = (fract(a / sa + 0.5) - 0.5) * sa;
                float q = l * sin(b);
                vec3 sp = vec3(abs(q) - arm * (1.30 - 0.50 * l / R), (v * cos(b) + u * sin(b)) * (q > 0.0 ? 1.0 : -1.0));
                vec3 cut = blendMin(blendMin(vec3(R - rim - l, -u), vec3(l - hub, u), 0.012), sp, 0.020);
                if (cut.x > d.x) d = cut;
            }
            return d;
        }

        // Circularly brushed metal with a polished chamfer. L is the light's screen direction;
        // brush is the strength of the turning marks (0 is a black polish).
        vec3 metal(vec3 g, vec2 q, vec3 tone, vec3 shine, float chamfer, float brush, vec2 L) {
            float l = max(length(q), 1e-4);
            vec2 u = q / l;
            float along = abs(dot(u, L));
            float side = abs(u.x * L.y - u.y * L.x);
            float a2 = along * along;
            float a6 = a2 * a2 * a2;
            float c4 = side * side;
            c4 *= c4;
            float c16 = c4 * c4;
            c16 *= c16;
            float face = 0.150 + 0.80 * a6 + 0.30 * c16;
            if (brush > 0.0) face *= 1.0 + brush * (noise3(vec3(l * 480.0, a2 * 3.0, 3.0)) - 0.5);
            float lit = dot(g.yz, L);
            float up = max(lit, 0.0);
            float dn = max(-lit, 0.0);
            vec3 cut = tone * (0.12 + 0.75 * up) + shine * (1.05 * up * up * up + 0.34 * dn * dn * dn * dn);
            float e = smoothstep(chamfer, chamfer * 0.60, -g.x);
            return mix(tone * face * 1.12 + shine * face * face * 0.30, cut, e);
        }

        float cov(float d, float px) {
            return sat(0.5 - d / px);
        }

        // Drop shadow helper: darkness under a shape whose distance is d at the light-shifted point.
        float shadow(float d, float soft) {
            return smoothstep(soft, -soft * 0.8, d);
        }

        // Ruby bearing in a gold chaton.
        void jewel(vec2 q, float r, vec3 gold, vec3 shine, vec2 L, float px, inout vec3 col) {
            float l = length(q);
            if (l > r * 2.6) return;
            col *= 1.0 - 0.55 * shadow(length(q + L * r * 0.28) - r * 1.42, r * 0.5);
            vec3 seat = ringD(q, r * 1.18, r * 0.24);
            col = mix(col, metal(seat, q, gold, shine, r * 0.16, 0.0, L), cov(seat.x, px));
            vec2 k = q / r;
            float kk = dot(k, k);
            vec3 ruby = mix(vec3(0.62, 0.015, 0.075), vec3(1.0, 0.16, 0.22), sat(0.5 - 0.62 * dot(k, L)));
            ruby *= 0.42 + 0.75 * smoothstep(0.1, 1.0, sat(0.55 - 0.75 * dot(k, L)));
            ruby += shine * 0.95 * exp(-dot(k - L * 0.50, k - L * 0.50) * 22.0);
            ruby *= 1.0 - 0.88 * smoothstep(0.30, 0.22, sqrt(kk));
            ruby += gold * 0.7 * smoothstep(0.17, 0.12, sqrt(kk));
            col = mix(col, ruby, cov((sqrt(kk) - 1.0) * r, px));
        }

        // Mirror-polished blued screw with a slot.
        void screw(vec2 q, float r, float turn, vec3 blue, vec3 shine, vec2 L, float px, inout vec3 col) {
            float l = length(q);
            if (l > r * 2.0) return;
            col *= 1.0 - 0.60 * shadow(length(q + L * r * 0.22) - r * 1.10, r * 0.4);
            vec3 g = discD(q, r);
            float band = abs(dot(q / max(l, 1e-4), L));
            vec3 c = blue * (0.22 + 1.5 * pow(band, 10.0)) + shine * 0.30 * pow(band, 26.0);
            float lit = dot(g.yz, L);
            float e = smoothstep(r * 0.24, r * 0.12, -g.x);
            c = mix(c, blue * (0.45 + 0.9 * max(lit, 0.0)) + shine * (0.75 * pow(max(lit, 0.0), 3.0) + 0.15 * pow(max(-lit, 0.0), 3.0)), e);
            vec2 s = rot2(turn) * q;
            float slot = abs(s.y) - r * 0.125;
            c = mix(c, uBg * 0.4, cov(slot, px));
            c += blue * 0.9 * cov(abs(abs(s.y) - r * 0.150) - r * 0.030, px) * step(0.0, s.y * L.y);
            col = mix(col, c, cov(g.x, px));
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            float px = pixelSize();
            vec2 par = uParallax;
            vec2 p = pBase - vec2(0.0, 0.055 * portraitBias());

            vec3 gold = pow(uPrimary, vec3(1.7)) * 1.22;
            vec3 blue = uSecondary;
            vec3 shine = mix(uAccent, vec3(1.0), 0.35);
            vec3 steel = mix(uAccent, vec3(0.60, 0.71, 0.96), 0.66);
            float brush = 0.42 * smoothstep(0.0034, 0.0014, px);
            vec2 L = normalize(vec2(-0.56, 0.83) + par * vec2(0.85, 0.65) + 0.13 * vec2(sin(t * 0.23), cos(t * 0.17)));

            // Train geometry: each wheel drives the next one's pinion.
            float wind = 0.0;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                float age = uRipples[i].z * 3.2;
                if (age > 0.0) wind += uRipples[i].w * age * exp(-age);
            }
            // A touch winds the barrel and the whole train surges with it.
            float w1 = 0.034 * t + 0.026 * min(wind, 0.7);
            vec2 A = vec2(-0.232, -0.715);
            float n1 = 78.0;
            float r1 = n1 * PITCH / TAU;
            float np = 12.0;
            float rp = np * PITCH / TAU;
            float f1 = 0.150;
            vec2 B = A + (r1 + rp) * vec2(cos(f1), sin(f1));
            float u1 = (f1 - w1) * n1 / TAU;
            float w2 = f1 + PI - TAU / np * (0.5 - u1);
            float n2 = 62.0;
            float r2 = n2 * PITCH / TAU;
            float f2 = -0.700;
            vec2 D = B + (r2 + rp) * vec2(cos(f2), sin(f2));
            float u2 = (f2 - w2) * n2 / TAU;
            float w3 = f2 + PI - TAU / np * (0.5 - u2);
            float n3 = 48.0;
            float r3 = n3 * PITCH / TAU;

            vec3 col = vec3(0.0);
            vec2 pd = p + par * 0.030;
            vec2 pm = p + par * 0.018;

            // Three-quarter plate with one flowing aperture.
            vec3 ap = blendMin(blendMin(discD(p - A, r1 + 0.030), discD(p - B, r2 + 0.016), 0.10), discD(p - D, r3 + 0.030), 0.10);
            float well = length(p - TC);
            float inWell = WELL + 0.004;

            if (ap.x < 0.004 && well > inWell) {
                // Perlage: overlapping polished spots on the base plate.
                vec2 gq = rot2(0.42) * pd / 0.036;
                vec2 gi = floor(gq);
                vec2 best = gq - gi;
                for (int j = 1; j >= 0; j--) {
                    for (int i = 1; i >= 0; i--) {
                        vec2 c = gq - gi - vec2(float(i), float(j));
                        if (dot(c, c) < 0.56) best = c;
                    }
                }
                float bl = length(best);
                float bow = dot(best / max(bl, 1e-3), L);
                bow *= bow;
                vec3 base = mix(uBg, blue, 0.34) * (0.17 + 0.24 * bow + 0.16 * bow * bow * bow + 0.10 * smoothstep(0.55, 0.75, bl));
                base += shine * 0.012 * bow * bow * bow;
                col = base;
                vec2 sh = L * 0.017;

                // Great wheel (deep), fourth wheel (deep), then the third wheel riding above.
                vec2 qa = pd - A;
                if (dot(qa, qa) < 0.110) {
                    col *= 1.0 - 0.72 * shadow(wheel(qa + sh, w1, n1, r1, 0.0068, 6.0, 0.033, 0.060, 0.0125).x, 0.011);
                    vec3 g = wheel(qa, w1, n1, r1, 0.0068, 6.0, 0.033, 0.060, 0.0125);
                    vec3 m = metal(g, qa, gold, shine, 0.0032, brush, L);
                    m *= 1.0 - 0.50 * smoothstep(0.0022, 0.0008, abs(length(qa) - r1 + 0.0135));
                    col = mix(col, m * 0.90, cov(g.x, px));
                }
                vec2 qd = pd - D;
                if (dot(qd, qd) < 0.046) {
                    col *= 1.0 - 0.72 * shadow(wheel(qd + sh, w3, n3, r3, 0.0068, 5.0, 0.026, 0.042, 0.0095).x, 0.011);
                    vec3 g = wheel(qd, w3, n3, r3, 0.0068, 5.0, 0.026, 0.042, 0.0095);
                    col = mix(col, metal(g, qd, gold, shine, 0.0030, brush, L) * 0.90, cov(g.x, px));
                }
                // Steel pinions: one on each driven arbor.
                vec2 qp = pd - B;
                if (dot(qp, qp) < 0.0060) {
                    vec3 g = wheel(qp, w2, np, rp, 0.0068, 0.0, 0.0, 0.0, 0.0);
                    col *= 1.0 - 0.6 * shadow(length(qp + sh * 0.7) - rp, 0.012);
                    col = mix(col, metal(g, qp, steel * 0.8, shine, 0.0030, 0.0, L), cov(g.x, px));
                }
                vec2 qb = pm - B;
                if (dot(qb, qb) < 0.068) {
                    col *= 1.0 - 0.74 * shadow(wheel(qb + sh * 1.5, w2, n2, r2, 0.0068, 5.0, 0.028, 0.050, 0.0110).x, 0.016);
                    vec3 g = wheel(qb, w2, n2, r2, 0.0068, 5.0, 0.028, 0.050, 0.0110);
                    vec3 m = metal(g, qb, gold, shine, 0.0032, brush, L);
                    m *= 1.0 - 0.50 * smoothstep(0.0022, 0.0008, abs(length(qb) - r2 + 0.0135));
                    col = mix(col, m, cov(g.x, px));
                }
                vec2 qe = pm - D;
                if (dot(qe, qe) < 0.0060) {
                    col *= 1.0 - 0.6 * shadow(length(qe + sh) - rp, 0.014);
                    vec3 g = wheel(qe, w3, np, rp, 0.0068, 0.0, 0.0, 0.0, 0.0);
                    col = mix(col, metal(g, qe, steel * 0.8, shine, 0.0030, 0.0, L), cov(g.x, px));
                }
                jewel(pm - A, 0.026, gold, shine, L, px, col);
                jewel(p - B, 0.021, gold, shine, L, px, col);
                jewel(p - D, 0.016, gold, shine, L, px, col);

                // Shadow the plate throws into the opening.
                vec3 as = blendMin(blendMin(discD(p + L * 0.034 - A, r1 + 0.030), discD(p + L * 0.034 - B, r2 + 0.016), 0.10), discD(p + L * 0.034 - D, r3 + 0.030), 0.10);
                col *= 1.0 - 0.78 * smoothstep(-0.030, 0.012, as.x);
                col *= 1.0 - 0.5 * smoothstep(-0.016, 0.0, ap.x);
            }

            // Plate: midnight stripes, a mirror chamfer, light sliding with the tilt.
            float plate = cov(-ap.x, px) * step(inWell, well);
            if (plate > 0.0) {
                vec2 dir = vec2(0.927, 0.375);
                float s = dot(p, dir) / 0.0795;
                float f = fract(s);
                float glide = dot(par, vec2(0.42, 0.26)) + 0.07 * sin(t * 0.11);
                float ramp = f + glide;
                float band = 0.36 + 0.46 * ramp * ramp * (1.0 - 0.35 * ramp) + 0.16 * (1.0 - f) * sat(0.5 - glide);
                float grain = noise3(vec3(s * 34.0, dot(p, vec2(-dir.y, dir.x)) * 7.0, 2.0));
                band *= 1.0 + 1.1 * brush * (grain - 0.5);
                float seam = min(f, 1.0 - f) * 0.0795;
                band *= 1.0 - 0.45 * smoothstep(0.0032, 0.0, f * 0.0795);
                float sheen = exp(-dot(p - vec2(-0.14, 0.16) - par * 0.25, p - vec2(-0.14, 0.16) - par * 0.25) * 1.9);
                float fall = 0.30 + 0.95 * sheen;
                vec3 top = mix(uBg * 1.5, blue * 0.50, 0.55) * band * fall;
                top += (blue * 0.5 + shine * 0.5) * 0.085 * smoothstep(0.0030, 0.0008, abs(seam - 0.0012)) * step(0.5, f) * fall;
                float bev = smoothstep(0.0150, 0.0135, ap.x);
                float lit = dot(-ap.yz, L);
                vec3 mirror = mix(blue, steel, 0.55) * (0.10 + 0.42 * max(lit, 0.0)) + shine * (0.85 * pow(max(lit, 0.0), 4.0) + 0.22 * pow(max(-lit, 0.0), 5.0));
                mirror = mix(mirror, mix(blue, steel, 0.5) * (0.10 + 0.5 * square(max(-lit, 0.0))), smoothstep(0.0035, 0.0, ap.x));
                top = mix(top, mirror, bev);
                top *= 1.0 - 0.45 * smoothstep(0.024, 0.0150, ap.x) * (1.0 - bev);
                col = mix(col, top, plate);
                // Gold chatons and blued screws on the plate.
                jewel(p - vec2(-0.318, 0.462), 0.024, gold, shine, L, px, col);
                screw(p - vec2(0.392, 0.420), 0.024, 0.6, blue, shine, L, px, col);
                screw(p - vec2(-0.420, 0.352), 0.0155, 2.1, blue, shine, L, px, col);
                screw(p - vec2(-0.250, 0.560), 0.0155, 1.2, blue, shine, L, px, col);
                screw(p - vec2(0.424, -0.470), 0.022, 2.7, blue, shine, L, px, col);
                screw(p - vec2(-0.436, -0.408), 0.022, 0.3, blue, shine, L, px, col);
                screw(p - vec2(0.030, -1.072), 0.022, 1.7, blue, shine, L, px, col);
            }

            // Seconds track around the tourbillon.
            if (well < 0.440) {
                vec2 q = p - TC;
                float a = atan(q.x, q.y);
                if (well > inWell - 0.02) {
                    vec3 trk = ringD(q, 0.3820, 0.0330);
                    col *= 1.0 - 0.65 * shadow(ringD(q + L * 0.012, 0.3820, 0.0330).x, 0.016) * step(trk.x, 1.0);
                    float al = abs(dot(q / well, L));
                    float a8 = al * al;
                    a8 *= a8;
                    a8 *= a8;
                    vec3 m = mix(uBg, blue * 0.55, 0.62) * (0.30 + 1.05 * a8 * al) + shine * 0.05 * a8 * a8;
                    float mt = (fract(a * 60.0 / TAU + 0.5) - 0.5) * TAU / 60.0 * well;
                    float five = step(abs(fract(a * 12.0 / TAU + 0.5) - 0.5), 0.10);
                    vec2 mk = vec2(abs(mt) - mix(0.0011, 0.0036, five), abs(well - 0.3770) - mix(0.0065, 0.0125, five));
                    float tick = max(mk.x, mk.y);
                    vec3 bar = mix(gold * 0.9, shine, 0.30) * (0.55 + 0.75 * al) + shine * 0.5 * smoothstep(0.0, 0.0026, mt * (L.x * q.y - L.y * q.x > 0.0 ? 1.0 : -1.0)) * five;
                    m *= 1.0 - 0.5 * smoothstep(0.004, 0.0, tick);
                    m = mix(m, bar, cov(tick, px));
                    vec3 rimO = ringD(q, 0.4060, 0.0090);
                    vec3 rimI = ringD(q, 0.3530, 0.0040);
                    vec3 rims = rimO.x < rimI.x ? rimO : rimI;
                    m *= 1.0 - 0.55 * smoothstep(0.008, 0.0, rims.x);
                    m = mix(m, metal(rims, q, gold, shine, rimO.x < rimI.x ? 0.0078 : 0.0036, 0.0, L), cov(rims.x, px));
                    col = mix(col, m, cov(trk.x, px));
                }
                if (well < inWell + px) {
                    // The well: dark, softly engine-turned.
                    vec2 qw = q + par * 0.040;
                    float lw = length(qw);
                    float aw = atan(qw.y, qw.x);
                    float turn = 0.5 + 0.5 * sin(aw * 48.0 + 5.0 * sin(lw * 60.0));
                    turn *= turn;
                    vec3 c = mix(uBg, blue * 0.55, 0.60) * (0.24 + 0.62 * turn * exp(-lw * 2.2));
                    c += blue * 0.20 * exp(-lw * 6.0);
                    c *= smoothstep(WELL + 0.02, WELL - 0.07, length(q + L * 0.042));

                    float cage = -t * TAU / 60.0;
                    float beat = 2.35 * sin(t * PI);
                    float speed = abs(cos(t * PI));
                    vec2 sh = L * 0.016;

                    // Fixed wheel and the escape wheel that rolls around it.
                    vec2 q1 = q + par * 0.030;
                    float nf = 36.0;
                    float rf = 0.128;
                    float ne = 9.0;
                    float re = rf * ne / nf;
                    vec3 g = wheel(q1, 0.0, nf, rf, 0.0070, 3.0, 0.022, 0.034, 0.0080);
                    c *= 1.0 - 0.6 * shadow(wheel(q1 + sh, 0.0, nf, rf, 0.0070, 3.0, 0.022, 0.034, 0.0080).x, 0.012);
                    c = mix(c, metal(g, q1, gold * 0.75, shine, 0.0028, brush, L) * 0.72, cov(g.x, px));

                    vec2 q2 = q + par * 0.022;
                    float ea = cage + 2.55;
                    vec2 ec = (rf + re) * vec2(cos(ea), sin(ea));
                    float roll = ea + PI - TAU / ne * (0.5 - ea * nf / TAU);
                    vec2 qe = q2 - ec;
                    if (dot(qe, qe) < 0.0125) {
                        float le = max(length(qe), 1e-4);
                        float ae = atan(qe.y, qe.x) - roll;
                        // Hooked club teeth.
                        float k = fract(ae * 15.0 / TAU);
                        float edge = 0.071 + 0.021 * smoothstep(0.0, 0.62, k) * (1.0 - smoothstep(0.74, 0.90, k));
                        vec3 body = vec3((le - edge) * 0.62, qe / le);
                        float sa = TAU / 5.0;
                        float b = (fract(ae / sa + 0.5) - 0.5) * sa;
                        float cut = min(min(0.058 - le, le - 0.020), abs(le * sin(b)) - 0.0052);
                        body.x = max(body.x, cut);
                        c *= 1.0 - 0.6 * shadow(length(qe + sh) - 0.078, 0.014);
                        c = mix(c, metal(body, qe, gold, shine, 0.0028, 0.0, L), cov(body.x, px));
                        jewel(qe, 0.0095, gold, shine, L, px, c);
                    }

                    // Balance: rim, arms and timing screws, softened by their own speed.
                    vec2 q3 = q + par * 0.012;
                    float l3 = max(length(q3), 1e-4);
                    vec2 u3 = q3 / l3;
                    float a3 = atan(q3.y, q3.x) - cage - beat;
                    float blur = px + speed * 0.052 * l3;
                    vec3 rimD = ringD(q3, 0.2180, 0.0105);
                    c *= 1.0 - 0.62 * shadow(ringD(q3 + sh * 1.3, 0.2180, 0.0105).x, 0.013);
                    float half1 = PI * 0.5;
                    float ab = (fract(a3 / half1 + 0.5) - 0.5) * half1;
                    float arm = max(abs(l3 * sin(ab)) - mix(0.0085, 0.0058, l3 / 0.21), l3 - 0.214);
                    float armC = sat(0.5 - arm / blur);
                    vec3 armN = vec3(arm, (vec2(-u3.y, u3.x) * cos(ab) + u3 * sin(ab)) * (ab > 0.0 ? 1.0 : -1.0));
                    c = mix(c, metal(armN, q3, gold, shine, 0.0036, 0.0, L), armC * (1.0 - 0.35 * speed));
                    float st = PI / 8.0;
                    float bs = (fract(a3 / st + 0.5) - 0.5) * st;
                    vec2 sq = vec2(l3 * cos(bs) - 0.2345, l3 * sin(bs));
                    float stud = max(abs(sq.x) - 0.0085, abs(sq.y) - 0.0068);
                    c = mix(c, gold * (0.30 + 0.9 * pow(abs(dot(u3, L)), 3.0)) + shine * 0.25 * smoothstep(0.003, 0.0, abs(sq.y + 0.002)), sat(0.5 - stud / blur) * (1.0 - 0.45 * speed));
                    c = mix(c, metal(rimD, q3, gold, shine, 0.0046, brush, L), cov(rimD.x, px));

                    // Breathing hairspring: the inner end turns with the balance, the outer is pinned.
                    float s0 = 0.030;
                    float s1 = 0.128;
                    if (l3 > s0 - 0.004 && l3 < s1 + 0.004) {
                        float k = (l3 - s0) / (s1 - s0);
                        float coil = 0.0128;
                        float aw3 = atan(q3.y, q3.x) - cage;
                        float ph = (l3 - s0) / coil - (aw3 - beat * (1.0 - k)) / TAU;
                        float d = abs(fract(ph) - 0.5) * coil;
                        d = 0.5 * coil - d - 0.0015;
                        float ends = smoothstep(s0 - 0.002, s0 + 0.002, l3) * smoothstep(s1 + 0.002, s1 - 0.002, l3);
                        float gl = pow(abs(dot(u3, L)), 5.0);
                        c *= 1.0 - 0.30 * ends;
                        c = mix(c, blue * (0.62 + 1.5 * gl) + shine * 0.55 * gl * gl, cov(d, px) * ends);
                    }

                    // Upper cage: swept polished arms, a ring, blued screws and the seconds pointer.
                    vec2 q4 = q - par * 0.012;
                    float l4 = max(length(q4), 1e-4);
                    vec2 u4 = q4 / l4;
                    vec2 v4 = vec2(-u4.y, u4.x);
                    float third = TAU / 3.0;
                    float bend = 0.85;
                    float sw = l4 / 0.3;
                    float a4 = atan(q4.y, q4.x) - cage - bend * sw * sw + 0.4;
                    float b4 = (fract(a4 / third + 0.5) - 0.5) * third;
                    float tilt = 2.0 * bend * sw * sw;
                    float inv = 1.0 / sqrt(1.0 + tilt * tilt);
                    float wide = mix(0.0175, 0.0100, sat(l4 / 0.30)) + 0.010 * exp(-square((l4 - 0.298) / 0.030));
                    float side = l4 * b4 * inv;
                    vec3 armU = vec3(max(abs(side) - wide, l4 - 0.310), (v4 - u4 * tilt) * inv * (side > 0.0 ? 1.0 : -1.0));
                    vec3 cageD = blendMin(armU, ringD(q4, 0.3080, 0.0095), 0.016);
                    cageD = blendMin(cageD, discD(q4, 0.040), 0.018);
                    // Shadow of the cage on everything below.
                    vec2 qs = q4 + L * 0.026;
                    float ls = max(length(qs), 1e-4);
                    float ss = ls / 0.3;
                    float bs4 = (fract((atan(qs.y, qs.x) - cage - bend * ss * ss + 0.4) / third + 0.5) - 0.5) * third;
                    float ts = 2.0 * bend * ss * ss;
                    float under = min(max(abs(ls * bs4) / sqrt(1.0 + ts * ts) - 0.0125, ls - 0.31), abs(ls - 0.308) - 0.0095);
                    c *= 1.0 - 0.62 * shadow(under, 0.014);
                    vec3 cg = metal(cageD, q4, steel * 0.80, shine, 0.0068, 0.0, L);
                    c = mix(c, cg, cov(cageD.x, px));
                    for (int i = 0; i < 3; i++) {
                        float aa = cage + bend * (0.2985 / 0.3) * (0.2985 / 0.3) - 0.4 + third * float(i);
                        screw(q4 - 0.2985 * vec2(cos(aa), sin(aa)), 0.0125, aa * 1.7 + float(i), blue, shine, L, px, c);
                    }
                    jewel(q4, 0.0185, gold, shine, L, px, c);

                    // Sapphire dome: two faint arcs of window light.
                    float dome = smoothstep(0.0, 1.0, dot(q / WELL, L));
                    float arc = exp(-square((length(q / WELL - L * 0.10) - 0.86) / 0.035)) * square(dome);
                    c += shine * arc * 0.055 + blue * 0.05 * pow(well / WELL, 6.0);
                    col = mix(col, c, cov(well - inWell, px));
                }
                // Blued seconds pointer, carried by the cage over the track.
                vec2 qh = q - par * 0.012;
                float ha = -t * TAU / 60.0 + 0.85 - 0.4;
                vec2 hd = vec2(cos(ha), sin(ha));
                vec2 tip = vec2(dot(qh, hd), dot(qh, vec2(-hd.y, hd.x)));
                if (tip.x > 0.28) {
                    float hand = max(abs(tip.y) - 0.0070 * sat((0.3830 - tip.x) / 0.054), max(0.3120 - tip.x, tip.x - 0.3790));
                    vec2 ts = tip + vec2(dot(L, hd), dot(L, vec2(-hd.y, hd.x))) * 0.012;
                    col *= 1.0 - 0.45 * smoothstep(0.004, -0.003, max(abs(ts.y) - 0.0070 * sat((0.3830 - ts.x) / 0.054), max(0.3120 - ts.x, ts.x - 0.3790)));
                    col = mix(col, blue * (0.8 + 0.8 * step(0.0, tip.y)) + shine * 0.22 * step(0.0, tip.y), cov(hand, px));
                }
            }

            col += applyTouchRipples(sp) * 0.16;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Bismuth Bloom
     * A levitating cluster of hopper crystals that never stops growing. Every face is an exact
     * staircase, so the view ray steps from riser to riser instead of marching. Terraces are born
     * molten in the heart, rise outward one side after another, and cool into oxide colours that
     * slide with the viewing angle.
     */
    val BISMUTH_BLOOM_FRAG = composeWithNoise("""
        const float TABLE_Y = -0.545;
        const float EYE_D = 2.7;
        const float RISE = 0.93;
        const int SAMPLES = 4;

        struct Hit {
            float t;
            vec3 n;
            float age;
            float levels;
            float edge;
            float crease;
            float riser;
            float depth;
            float scale;
            vec2 q;
            float id;
        };

        // One cube whose six faces are endlessly rising square staircases.
        void hopper(vec3 o, vec3 d, vec4 cube, float levels, float id, float t, inout Hit h) {
            float R = cube.w;
            vec3 oc = o - cube.xyz;
            vec3 inv = 1.0 / d;
            vec3 mid = -oc * inv;
            vec3 ext = abs(inv) * R;
            vec3 t1 = mid - ext;
            vec3 t2 = mid + ext;
            float tn = max(max(t1.x, t1.y), t1.z);
            float tf = min(min(t2.x, t2.y), t2.z);
            if (tn > tf || tn > h.t) return;

            vec3 q = oc + d * tn;
            bool ix = t1.x >= t1.y && t1.x >= t1.z;
            bool iy = !ix && t1.y >= t1.z;
            vec2 a = ix ? q.yz : (iy ? q.zx : q.xy);
            vec2 b = ix ? d.yz : (iy ? d.zx : d.xy);
            float w = ix ? d.x : (iy ? d.y : d.z);
            float rate = abs(w);
            b /= rate;
            float fid = id * 7.0 + (ix ? 1.0 : (iy ? 2.0 : 3.0)) + (w > 0.0 ? 3.0 : 0.0);

            float p = R / levels;
            float s = p * RISE;
            float phi = fract(t * 0.17 + hash11(fid) * 5.0);
            // Four growth fronts take turns, so each frame advances as a spiral.
            vec4 lag = 0.150 * p * sin(TAU * (phi + vec4(0.0, 0.25, 0.50, 0.75)));
            float top = 0.0;
            float depth = 0.0;
            float side = 0.0;
            float age = levels;
            float edge = 1.0;
            float crease = 1.0;
            float riser = 0.0;
            vec2 hi0 = vec2(R);
            vec2 lo0 = vec2(-R);
            for (int i = 1; i < 14; i++) {
                float n = float(i) - phi;
                vec2 P = a + b * top;
                if (float(i) > levels + 0.5) {
                    depth = top;
                    age = levels;
                    crease = min(min(hi0.x - P.x, P.x - lo0.x), min(hi0.y - P.y, P.y - lo0.y));
                    break;
                }
                vec2 hi = vec2(R - n * p) + lag.xy;
                vec2 lo = vec2(n * p - R) - lag.zw;
                vec2 over = max(P - hi, lo - P);
                float gap = max(over.x, over.y);
                if (gap > 0.0) {
                    depth = top;
                    age = max(n - 1.0, 0.0);
                    edge = gap;
                    crease = min(min(hi0.x - P.x, P.x - lo0.x), min(hi0.y - P.y, P.y - lo0.y));
                    if (i == 1) {
                        edge = min(edge, crease);
                        crease = 1.0;
                    }
                    break;
                }
                float floorD = s * n;
                vec2 wall = mix(lo, hi, step(0.0, b));
                vec2 e = (wall - a) / b;
                float em = min(e.x, e.y);
                if (em < floorD) {
                    depth = em;
                    side = e.x < e.y ? 1.0 : 2.0;
                    age = n - 0.5;
                    edge = em - top;
                    crease = floorD - em;
                    riser = 1.0;
                    break;
                }
                top = floorD;
                hi0 = hi;
                lo0 = lo;
            }
            float tHit = tn + depth / rate;
            if (tHit > h.t) return;
            vec3 n3 = vec3(0.0);
            if (side < 0.5) {
                float m = w > 0.0 ? -1.0 : 1.0;
                n3 = ix ? vec3(m, 0.0, 0.0) : (iy ? vec3(0.0, m, 0.0) : vec3(0.0, 0.0, m));
            } else if (side < 1.5) {
                float m = b.x > 0.0 ? -1.0 : 1.0;
                n3 = ix ? vec3(0.0, m, 0.0) : (iy ? vec3(0.0, 0.0, m) : vec3(m, 0.0, 0.0));
            } else {
                float m = b.y > 0.0 ? -1.0 : 1.0;
                n3 = ix ? vec3(0.0, 0.0, m) : (iy ? vec3(m, 0.0, 0.0) : vec3(0.0, m, 0.0));
            }
            h = Hit(tHit, n3, age, levels, edge, crease, riser, depth, p, a + b * depth, fid);
        }

        Hit cluster(vec3 o, vec3 d, float t) {
            Hit h = Hit(1e5, vec3(0.0), 0.0, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0, vec2(0.0), 0.0);
            hopper(o, d, vec4(0.0, 0.0, 0.0, 0.232), 10.0, 0.0, t, h);
            hopper(o, d, vec4(-0.190, 0.108, 0.176, 0.132), 7.0, 1.0, t, h);
            hopper(o, d, vec4(0.196, 0.150, 0.206, 0.094), 6.0, 2.0, t, h);
            hopper(o, d, vec4(0.176, -0.226, 0.060, 0.086), 5.0, 3.0, t, h);
            hopper(o, d, vec4(0.092, 0.164, -0.214, 0.116), 7.0, 4.0, t, h);
            hopper(o, d, vec4(-0.052, -0.236, 0.226, 0.058), 4.0, 5.0, t, h);
            hopper(o, d, vec4(0.240, 0.006, -0.158, 0.050), 4.0, 6.0, t, h);
            hopper(o, d, vec4(-0.222, -0.158, -0.176, 0.074), 5.0, 7.0, t, h);
            return h;
        }

        // Oxide film: thickness runs hot metal, bloom, cool rim, and stays vivid in between.
        vec3 oxide(float ph) {
            float k = fract(ph) * 3.0;
            float f = fract(k);
            f = f * f * (3.0 - 2.0 * f);
            vec3 c = k < 1.0 ? mix(uAccent, uPrimary, f) : (k < 2.0 ? mix(uPrimary, uSecondary, f) : mix(uSecondary, uAccent, f));
            float grey = dot(c, vec3(0.30, 0.50, 0.20));
            c = max(mix(vec3(grey), c, 1.12 + 3.6 * f * (1.0 - f)), 0.0);
            return c * (0.35 + 0.65 * c) * 1.18;
        }

        // Light panels around the specimen, by direction.
        float studio(vec3 R) {
            float az = atan(R.x, R.z);
            float above = smoothstep(0.30, 0.86, R.y);
            float panel = smoothstep(0.42, 0.78, 0.5 + 0.5 * cos(az * 3.0 + 1.1)) * smoothstep(-0.62, -0.15, R.y) * smoothstep(0.86, 0.55, R.y);
            float slot = smoothstep(0.82, 0.97, 0.5 + 0.5 * cos(az * 5.0 - 0.4)) * smoothstep(-0.15, -0.55, R.y);
            return 0.045 + 0.92 * above + 0.86 * panel + 0.46 * slot + 0.06 * (0.5 - 0.5 * R.y);
        }

        vec3 crystal(Hit h, vec3 o, vec3 d, mat3 toWorld, float heat, float px, float t) {
            float wob = noise3(vec3(h.q * 13.0, h.id * 3.7));
            float wob2 = noise3(vec3(h.q * 13.0 + 31.0, h.id * 3.7));
            float wide = noise3(vec3(h.q * 4.5 + 9.0, h.id * 5.3));
            vec3 nn = normalize(h.n + 0.11 * (vec3(wob, wob2, 1.0 - wob) - 0.5));
            vec3 dir = normalize(d);
            float cosV = max(-dot(h.n, dir), 0.0);
            // Nearby panels: shifting the ray by its origin makes reflections slide over the steps.
            vec3 R = toWorld * normalize(reflect(dir, nn) + (o + d * h.t) * 1.45);
            R.xy += uParallax * vec2(0.34, 0.22);
            float env = studio(normalize(R));
            float cool = 1.0 - h.age / h.levels;
            float ph = 0.60 * cool + 0.52 * (wide - 0.5) + 0.22 * (1.0 - cosV) + 0.050 * h.riser + 0.42 * (hash11(h.id + 2.0) - 0.42);
            ph += uParallax.x * 0.16 + uParallax.y * 0.10 + 0.05 * sin(t * 0.11 + h.id) + 1.0;
            vec3 film = oxide(ph);
            float ao = 0.30 + 0.70 * smoothstep(0.0, h.scale * 0.90, h.crease);
            ao *= 0.55 + 0.45 * exp(-h.depth * 5.0);
            vec3 c = film * (0.030 + 1.22 * env) * ao * (h.riser > 0.5 ? 0.86 : 1.0);
            c += (film * 0.55 + 0.45) * env * env * env * 0.24 * ao;
            c += mix(film, vec3(1.0), 0.4) * grazing(cosV, 4.0) * 0.20 * env;
            // Polished lips catch the light on every step.
            float lipW = max(h.scale * 0.075, px * 1.1);
            float lip = smoothstep(lipW, lipW * 0.35, h.edge);
            c = mix(c, (film * 0.80 + vec3(0.34)) * (0.16 + 1.05 * env) * (0.5 + 0.5 * ao), lip * 0.70);
            // Molten heart, and the glow it throws up the stairs.
            float back = h.levels - h.age;
            float ember = smoothstep(1.6, 0.0, back);
            vec3 fire = mix(uPrimary * vec3(1.0, 0.35, 0.25), uAccent * uAccent * vec3(1.25, 1.05, 0.9), 0.55 + 0.45 * ember);
            float flick = 0.86 + 0.14 * sin(t * 0.9 + h.id * 2.0);
            c += fire * (0.95 * exp(-back * 0.72) + 1.25 * ember * ember) * flick;
            if (heat > 0.0) {
                float ring = back - heat * 9.0;
                c += fire * exp(-ring * ring * 0.55) * 1.2 * smoothstep(0.0, 0.05, heat) * exp(-heat * 1.25);
            }
            return c;
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            float px = pixelSize();
            vec2 p = pBase - vec2(0.0, 0.050 * portraitBias());

            float heat = 0.0;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                if (uRipples[i].w > 0.3 && uRipples[i].z > 0.0 && uRipples[i].z < 2.2) heat = max(heat, uRipples[i].z);
            }

            vec3 ro = vec3(uParallax.x * 0.42, 0.34 + uParallax.y * 0.26, EYE_D);
            vec3 centre = vec3(0.0, 0.020 + 0.012 * sin(t * 0.5), 0.0);
            float yaw = t * 0.115 + 0.62;
            float cy = cos(yaw);
            float sy = sin(yaw);
            // Rows of the frame that stands the cube on its corner.
            vec3 rx = vec3(0.70710678, -0.70710678, 0.0);
            vec3 ry = vec3(0.57735027);
            vec3 rz = vec3(-0.40824829, -0.40824829, 0.81649658);
            vec3 wx = cy * rx + sy * rz;
            vec3 wz = -sy * rx + cy * rz;
            mat3 toLocal = mat3(wx, ry, wz);
            mat3 toWorld = transpose(toLocal);
            const float SIZE = 1.06;

            // Room.
            vec2 g = p - vec2(0.0, 0.02);
            float halo = exp(-dot(g, g) * 3.2);
            vec3 col = uBg * (0.55 + 0.45 * smoothstep(-0.8, 0.9, p.y));
            vec3 aura = mix(mix(uSecondary, uPrimary, 0.5 + 0.5 * sin(t * 0.13)), uPrimary, 0.3);
            col += aura * aura * 0.150 * halo + aura * 0.030 * halo;

            vec3 sum = vec3(0.0);
            for (int k = 0; k < SAMPLES; k++) {
                // Rotated grid: crisp edges on every step.
                float fk = float(k);
                vec2 q = p + (vec2(fract(fk * 0.5 + 0.125 + 0.25 * step(1.5, fk)), 0.125 + 0.25 * fk) - 0.5) * px;
                vec3 rd = vec3(q - ro.xy, -EYE_D);
                vec3 c = col;
                vec3 o = ro - centre;
                float b = dot(o, rd) / dot(rd, rd);
                vec3 near = o - rd * b;
                float miss = dot(near, near);
                Hit h;
                h.t = 1e5;
                if (miss < 0.262) {
                    vec3 d = toLocal * rd * SIZE + 1e-6;
                    vec3 ol = toLocal * o * SIZE;
                    h = cluster(ol, d, t);
                    if (h.t < 1e4) c = crystal(h, ol, d, toWorld, heat, px, t);
                }
                if (h.t > 1e4 && rd.y < -0.01) {
                    // Black glass shelf with a true mirrored second look at the cluster.
                    float s = (TABLE_Y - ro.y) / rd.y;
                    vec3 T = ro + rd * s;
                    float board = smoothstep(-1.25, -0.95, T.z);
                    vec3 shelf = uBg * 0.30;
                    float rT = length(T.xz);
                    float pool = exp(-rT * rT * 4.0);
                    shelf += aura * 0.060 * pool;
                    // The levitation plinth: engraved rings, one of them alight.
                    float foot = px * (1.6 + 2.0 * abs(T.z));
                    float pulse = 0.80 + 0.20 * sin(t * 0.9);
                    float ringA = abs(rT - 0.255);
                    float ringB = abs(rT - 0.305);
                    float ringC = abs(rT - 0.170);
                    vec3 spark = mix(uAccent, uPrimary, 0.35);
                    shelf += spark * pulse * (0.95 * smoothstep(0.0022 + foot, 0.0, ringA) + 0.11 * exp(-ringA * 34.0) + 0.05 * exp(-ringA * 9.0));
                    shelf += spark * 0.14 * smoothstep(0.0012 + foot, 0.0, ringB) + spark * 0.10 * smoothstep(0.0012 + foot, 0.0, ringC);
                    float az = atan(T.x, T.z);
                    float notch = abs(fract(az * 36.0 / TAU + 0.5) - 0.5) * TAU / 36.0 * rT;
                    shelf += spark * 0.13 * smoothstep(0.0012 + foot, 0.0, notch) * step(abs(rT - 0.286), 0.008);
                    vec3 rm = vec3(rd.x, -rd.y, rd.z);
                    vec3 om = T - centre;
                    float bm = dot(om, rm) / dot(rm, rm);
                    vec3 nm = om - rm * bm;
                    if (dot(nm, nm) < 0.262 && bm < 0.0 && k < 2) {
                        vec3 d = toLocal * rm * SIZE + 1e-6;
                        vec3 ol = toLocal * om * SIZE;
                        Hit r = cluster(ol, d, t);
                        if (r.t < 1e4) {
                            float high = T.y + rm.y * r.t - TABLE_Y;
                            shelf += crystal(r, ol, d, toWorld, heat, px * 2.0, t) * 0.95 * exp(-high * 2.6);
                        }
                    }
                    c = mix(c, shelf, board);
                }
                sum += c;
            }
            col = sum / float(SAMPLES);

            col += applyTouchRipples(sp) * 0.10;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Lodestone Spire
     * Ferrofluid climbing a hidden iron screw. The thread is measured by arc length, so spikes keep
     * an even spacing while they march uphill, swell as the field passes and melt back into the
     * liquid. Everything you see of it is reflection, and edges are blended by exact coverage.
     */
    val LODESTONE_SPIRE_FRAG = composeWithNoise("""
        const float FOOT_Y = -0.560;
        const float TIP_Y = 0.460;
        const float TURN = 0.085;
        const float GAP = 0.043;
        const float EYE_D = 2.7;
        const float STRIDE = 0.55;

        float coreRadius(float y) {
            float k = clamp((TIP_Y - y) / (TIP_Y - FOOT_Y), 0.0, 1.3);
            return 0.026 * sqrt(k) + 0.028 * k + 0.128 * k * k * k * k;
        }

        // Where the climbing liquid meets its own pool.
        float meniscus(float y) {
            float u = 1.0 - sqrt(sat((y - FOOT_Y) / 0.170));
            return 0.135 * u * u;
        }

        // Field strength: slow surges that travel up the thread (phase in pull.w), plus any touch.
        float field(float y, vec4 pull) {
            float surge = 0.5 + 0.5 * sin(y * 6.2 + pull.w);
            float reach = y - pull.y;
            return 0.34 + 0.74 * surge * surge + pull.z * 0.9 * exp(-reach * reach * 26.0);
        }

        // Distance to the liquid along the radius. aux = (height up the spike, offset from its axis).
        float liquid(vec3 p, float spin, vec4 pull, out vec2 aux) {
            float rho = length(p.xz);
            float core = coreRadius(p.y);
            float y = p.y - mix(0.95, 0.22, sat((TIP_Y - p.y) / (TIP_Y - FOOT_Y))) * max(rho - core, 0.0);
            core = coreRadius(y);
            float th = atan(p.z, p.x) + spin;
            float h = y / TURN - th / TAU;
            float n = floor(h);
            float v = h - n - 0.5;
            float yc = (n + 0.5 + th / TAU) * TURN;
            float fall = TIP_Y - yc;
            float k = sat(fall / (TIP_Y - FOOT_Y));
            float run = k * (0.018 + 0.014 * k + 0.0256 * k * k * k * k);
            float arc = -run * (TIP_Y - FOOT_Y) * TAU / (TURN * GAP) - uTime * 0.42;
            float q = fract(arc) - 0.5;
            float ends = smoothstep(0.02, 0.14, fall) * smoothstep(FOOT_Y + 0.01, FOOT_Y + 0.09, yc);
            float tall = (0.036 + 0.056 * k) * field(yc, pull) * ends;
            float e = sqrt(4.0 * q * q + v * v * 7.0 + 0.0035);
            float s = max(1.0 - e, 0.0);
            float c = 1.0 - 4.0 * v * v;
            float ridge = (0.008 + 0.016 * k) * c * c * smoothstep(0.0, 0.10, fall) * smoothstep(FOOT_Y - 0.01, FOOT_Y + 0.07, yc);
            float spike = tall * s * s * (0.70 + 0.30 * s);
            aux = vec2(spike / max(tall, 1e-3), q);
            return rho - core - meniscus(p.y) - (ridge + spike) * smoothstep(0.0, 0.07, TIP_Y - y);
        }

        // The studio the liquid mirrors: tall coloured lamps, a ring light overhead, one window.
        // blur is the angle a pixel covers after the bounce, so small highlights never sparkle.
        vec3 studio(vec3 R, float blur) {
            float az = atan(R.x, R.z);
            float level = smoothstep(-0.75, -0.35, R.y) * smoothstep(0.96, 0.60, R.y);
            vec4 q = vec4(az + 1.22, az + 2.02, az - 1.22, az - 2.02);
            float melt = 1.0 / (1.0 + 30.0 * blur * blur);
            vec4 wide = exp(-q * q * vec4(30.0, 16.0, 30.0, 16.0) * melt) * sqrt(melt);
            vec4 half4 = vec4(0.070, 0.112, 0.070, 0.112);
            float soft = 0.016 + blur;
            vec4 core = smoothstep(half4 + soft, half4 - soft, abs(q)) * min(half4 / soft, vec4(1.0));
            vec4 lamp = (wide * 1.7 + core * vec4(6.4, 4.2, 6.4, 4.2)) * level;
            // Window: two panes and a mullion.
            float pane = smoothstep(0.088 + soft, 0.088 - soft, abs(abs(az + 0.45) - 0.122)) * min(0.088 / soft, 1.0);
            pane *= smoothstep(0.380 + soft, 0.380 - soft, abs(R.y - 0.27));
            float ring = smoothstep(0.030 + soft, 0.030 - soft, abs(R.y - 0.850)) * min(0.030 / soft, 1.0);
            vec3 white = mix(uAccent, vec3(1.0), 0.4);
            float above = smoothstep(0.55, 0.95, R.y);
            vec3 c = uPrimary * (lamp.x + lamp.y) + uSecondary * (lamp.z + lamp.w);
            c += white * (above * above * 0.55 + pane * 6.0 + ring * 3.0 + (core.x + core.z) * level * 1.6);
            float rear = smoothstep(0.0, -0.90, R.z);
            vec3 two = mix(uPrimary, uSecondary, smoothstep(-0.4, 0.4, R.x));
            c += two * sqrt(two) * rear * 0.62 * smoothstep(-0.7, 0.2, R.y);
            return c + two * 0.13;
        }

        // Marches the tower. Returns distance or -1; near = the closest miss on the way and where it was.
        float march(vec3 o, vec3 d, float spin, vec4 pull, int steps, out vec3 hit, out vec2 near) {
            near = vec2(1.0, 0.0);
            hit = o;
            float reach = 0.365 + 0.080 * pull.z;
            float a = dot(d.xz, d.xz);
            float b = dot(o.xz, d.xz);
            float disc = b * b - a * (dot(o.xz, o.xz) - reach * reach);
            if (disc <= 0.0) return -1.0;
            float sq = sqrt(disc);
            float s = max((-b - sq) / a, 0.0);
            float end = (-b + sq) / a;
            float margin = 0.122 + 0.080 * pull.z;
            float last = 1.0;
            float lastS = s;
            float lastQ = 0.0;
            float skin = 1.0;
            for (int i = 0; i < 64; i++) {
                if (i >= steps || s > end) break;
                hit = o + d * s;
                float shell = length(hit.xz) - coreRadius(hit.y - 0.05) - meniscus(hit.y) - margin;
                // Plain branches only: some GLSL compilers lose the ray after a continue in here.
                if (hit.y > TIP_Y - 0.002) {
                    if (d.y >= 0.0) break;
                    s += max((TIP_Y - 0.003 - hit.y) / d.y, 0.002);
                } else if (hit.y < FOOT_Y && d.y < 0.0) {
                    break;
                } else if (shell > 0.012) {
                    s += shell * 0.92;
                    last = 1.0;
                } else {
                    vec2 aux;
                    float g = liquid(hit, spin, pull, aux);
                    // A stride can hop clean over a thin spike, so look again where it crossed the axis.
                    if (g > 0.0008 && last < 0.5 && aux.y * lastQ < 0.0 && abs(aux.y - lastQ) < 0.5) {
                        float mid = mix(lastS, s, lastQ / (lastQ - aux.y));
                        vec2 skip;
                        float gm = liquid(o + d * mid, spin, pull, skip);
                        if (gm < g) {
                            g = gm;
                            s = mid;
                            aux.y = 0.0;
                        }
                    }
                    skin = g;
                    if (g < 0.0008) break;
                    if (g > last && last * 0.5 < near.x) near = vec2(last * 0.5, lastS);
                    last = g;
                    lastS = s;
                    lastQ = aux.y;
                    s += clamp(g * STRIDE, 0.0014, 0.05);
                }
            }
            if (skin >= 0.0008) return -1.0;
            // Stepped through the skin: close in on it from both sides.
            if (skin < 0.0 && last < 0.5) {
                float under = s;
                for (int i = 0; i < 3; i++) {
                    s = mix(lastS, under, clamp(last / (last - skin), 0.1, 0.9));
                    vec2 aux;
                    float g = liquid(o + d * s, spin, pull, aux);
                    if (g < 0.0) {
                        under = s;
                        skin = g;
                    } else {
                        lastS = s;
                        last = g;
                    }
                }
                s = mix(lastS, under, last / max(last - skin, 1e-6));
            }
            hit = o + d * s;
            return s;
        }

        // Mirror-black liquid. gap returns how far P sits off the skin.
        vec3 mirrorBlack(vec3 P, vec3 d, float spin, vec4 pull, float px, out float gap) {
            float h = clamp(px * 0.8, 0.0009, 0.0024);
            vec2 e = vec2(1.0, -1.0);
            vec2 aux;
            vec2 skip;
            float g0 = liquid(P, spin, pull, aux);
            float lift = aux.x;
            float ga = liquid(P + e.xyy * h, spin, pull, skip);
            float gb = liquid(P + e.yyx * h, spin, pull, skip);
            float gc = liquid(P + e.yxy * h, spin, pull, skip);
            float gd = liquid(P + e.xxx * h, spin, pull, skip);
            vec3 grad = e.xyy * ga + e.yyx * gb + e.yxy * gc + e.xxx * gd;
            float len = max(length(grad), 1e-6);
            vec3 n = grad / len;
            // An edge that turns away from the eye mirrors whatever is straight behind it.
            n = normalize(n - d * max(dot(n, d), 0.0));
            gap = g0 * 4.0 * h / len;
            // The same taps give the curvature: how far one pixel smears its reflection.
            float bend = abs(ga + gb + gc + gd - 4.0 * g0) * 2.0 / (len * h);
            float cosV = max(-dot(n, d), 0.0);
            vec3 R = reflect(d, n) + vec3(P.x * 0.55, P.y * 0.22, 0.0);
            R.xy += uParallax * vec2(0.30, 0.20);
            float foot = smoothstep(FOOT_Y + 0.060, FOOT_Y, P.y);
            float f = 0.120 + 0.880 * grazing(cosV, 5.0) + 0.22 * foot;
            float ao = 0.42 + 0.58 * smoothstep(0.0, 0.45, lift);
            ao *= 0.50 + 0.50 * smoothstep(FOOT_Y, FOOT_Y + 0.22, P.y);
            ao = mix(ao, 0.34, foot);
            vec3 c = studio(normalize(R), clamp(bend * px / max(cosV, 0.25), 0.0, 0.5)) * f * ao * 1.25;
            // Oily sheen where the film thins at the tips.
            c += mix(uPrimary, uSecondary, 0.5 + 0.5 * sin(P.y * 24.0 + cosV * 5.0)) * 0.055 * lift * cosV;
            return c;
        }

        // One highlight around the rim of the dish.
        float glint(float angle, float tight) {
            return pow(sat(0.5 + 0.5 * cos(angle)), tight);
        }

        // Lays an edge that only just missed the pixel over what lies behind it, by coverage.
        vec3 graze(vec3 behind, vec3 o, vec3 d, vec2 near, float spin, vec4 pull, float px) {
            if (near.x > px * 1.5) return behind;
            float gap;
            vec3 c = mirrorBlack(o + d * near.y, d, spin, pull, px, gap);
            return mix(behind, c, smoothstep(px, 0.0, gap));
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            float px = pixelSize();
            vec2 rise = vec2(0.0, 0.050 * portraitBias());
            vec2 p = pBase - rise;
            vec3 ro = vec3(uParallax.x * 0.40, 0.36 + uParallax.y * 0.24, EYE_D);
            vec3 dir = normalize(vec3(p - ro.xy, -EYE_D));
            float spin = t * 0.16;

            // The strongest live touch acts as a magnet held beside the spire.
            vec4 pull = vec4(0.0, 0.0, 0.0, 1.6 * sin(t * 0.21) - t * 0.85);
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 rp = uRipples[i];
                if (rp.w > 0.001 && rp.z >= 0.0 && rp.z <= 2.2) {
                    float w = rp.w * smoothstep(0.0, 0.16, rp.z) * exp(-rp.z * 1.3) * (1.0 - smoothstep(1.7, 2.2, rp.z));
                    if (w > pull.z) pull.xyz = vec3((rp.xy - uOffset) / max(uZoom, 0.35) - rise, w);
                }
            }

            // Backlit haze: one coloured lamp on each side.
            float side = smoothstep(-0.42, 0.42, p.x + 0.05 * sin(t * 0.11));
            vec2 g = vec2(p.x * 1.25, p.y + 0.10);
            float glow = exp(-dot(g, g) * 2.4);
            float smoke = noise3(vec3(p * 2.4 + vec2(t * 0.02, -t * 0.035), t * 0.05)) * 0.6 + noise3(vec3(p * 5.3 - vec2(t * 0.03, t * 0.05), 7.0 + t * 0.06)) * 0.4;
            vec3 lampMix = mix(uPrimary, uSecondary, side);
            vec3 deepMix = lampMix * sqrt(lampMix);
            vec3 col = uBg * 0.7 + deepMix * glow * (0.13 + 0.42 * smoke) + lampMix * 0.020 * glow;
            // A lamp hides directly behind the spire.
            col += (deepMix * 0.75 + lampMix * 0.25) * 0.32 * exp(-(p.x * p.x * 8.0 + (p.y + 0.02) * (p.y + 0.02) * 4.6));

            // Iron filings tracing the spire's dipole field.
            vec2 u = p - vec2(0.0, -0.06);
            float r2 = dot(u, u) + 1e-4;
            float ax = max(abs(u.x), 1e-3);
            float lc = (1.5 * log(r2) - 2.0 * log(ax)) * 2.5;
            vec2 gl = 2.5 * vec2(3.0 * abs(u.x) / r2 - 2.0 / ax, 3.0 * u.y / r2);
            float lane = floor(lc);
            float dl = abs(lc - lane - 0.5) / max(length(gl), 1e-3);
            float th = atan(u.y, ax);
            float grit = noise3(vec3(th * 40.0 - t * 0.22, lane * 3.7, 2.0));
            float filing = smoothstep(px * 1.2 + 0.0012, 0.0, dl) * smoothstep(0.32, 0.72, grit);
            col += (lampMix * 0.55 + uAccent * 0.45) * filing * 0.42 * exp(-r2 * 2.2) * smoothstep(0.02, 0.12, ax);

            vec3 P;
            vec2 near;
            float s = march(ro, dir, spin, pull, 64, P, near);
            float pool = dir.y < -1e-3 ? (FOOT_Y - ro.y) / dir.y : 1e3;
            if (s > pool) s = -1.0;
            // The skirt dissolves into the pool over its last few thousandths.
            float skin = s > 0.0 ? smoothstep(FOOT_Y + 0.001, FOOT_Y + 0.012, P.y) : 0.0;
            if (skin < 1.0 && pool < 1e3) {
                vec3 T = ro + dir * pool;
                float r = length(T.xz);
                float board = smoothstep(-1.15, -0.85, T.z);
                float dish = smoothstep(0.442, 0.438, r);
                // Ripples run out from the foot of the spire.
                float wave = sin(r * 74.0 - t * 2.1) * 0.050 * exp(-r * 4.2);
                vec3 n = normalize(vec3(-T.x / max(r, 0.05) * wave, 1.0, -T.z / max(r, 0.05) * wave));
                vec3 R = reflect(dir, n);
                float hx = T.x + R.x * 1.1;
                vec3 lamps = mix(uPrimary, uSecondary, smoothstep(-0.42, 0.42, hx));
                vec3 room = lamps * sqrt(lamps) * 0.85 * exp(-hx * hx * 3.0) + lamps * 0.05;
                vec3 seen = room;
                if (dish > 0.0) {
                    vec3 Q;
                    vec2 near2;
                    float gap;
                    vec3 o2 = (skin > 0.0 ? P : T) + R * 0.006 + vec3(0.0, 0.0015, 0.0);
                    float s2 = march(o2, R, spin, pull, 40, Q, near2);
                    if (s2 > 0.0) seen = mirrorBlack(Q, R, spin, pull, px * 1.5, gap) * 0.9;
                    seen = graze(seen, o2, R, near2, spin, pull, px * 1.2);
                }
                float f = 0.06 + 0.94 * grazing(max(-dot(n, dir), 0.0), 5.0);
                vec3 ink = uBg * 0.25 + seen * (0.30 + f);
                ink *= 0.40 + 0.60 * smoothstep(0.28, 0.38, r);
                vec3 table = uBg * 0.45 + room * 0.16 * exp(-r * 1.3);
                table *= 0.35 + 0.65 * smoothstep(0.44, 0.60, r);
                vec3 floorC = mix(table, ink, dish);
                // Polished rim of the dish.
                float rim = abs(r - 0.440);
                float az = atan(T.x, T.z);
                float sway = uParallax.x * 0.7;
                float shine = 0.050 + 1.25 * glint(az + 1.05 - sway, 22.0) + 1.05 * glint(az - 1.30 - sway, 26.0)
                    + 0.45 * glint(az - 2.7, 12.0) + 0.30 * glint(az + 0.10, 60.0);
                vec3 rimC = mix(lampMix, uAccent, 0.45) * shine;
                floorC = mix(floorC, rimC, smoothstep(0.0046 + px * 1.5, 0.0030, rim));
                col = mix(col, floorC, board);
            }
            if (skin > 0.0) {
                float gap;
                col = mix(col, mirrorBlack(P, dir, spin, pull, px, gap), skin);
            }
            col = graze(col, ro, dir, near, spin, pull, px);

            col += applyTouchRipples(sp) * 0.12;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
