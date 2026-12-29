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

        // 1 below lo, 0 above hi, smooth in between.
        float falling(float lo, float hi, float x) {
            return 1.0 - smoothstep(lo, hi, x);
        }

        float square(float x) {
            return x * x;
        }

        // pow() of a negative base is undefined, and rounding can push a unit cosine just past one.
        float grazing(float cosV, float power) {
            return pow(max(1.0 - cosV, 0.0), power);
        }

        // A random value for each whole number. It only handles whole numbers small enough to be exact: any
        // rounding would give a lattice point two values, and noise over time would jump there.
        float latticeValue(float i) {
            i = mod(i, 283.0);
            return mod((176.0 * i + 71.0) * i, 283.0) / 282.0;
        }

        // Smooth 1D value noise in [-1, 1] with its analytic slope.
        vec2 noise1d(float x) {
            float i = floor(x);
            float f = x - i;
            float a = latticeValue(i);
            float b = latticeValue(i + 1.0);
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

    // The lightning, shared by the soft pass and the scene.
    private val STORM_ARCS = """
        const float GLOBE_R = 0.405;
        const float TABLE_Y = -0.655;
        const float CORE_R = 0.125;
        // Eight streamers, then up to four touches.
        const int ARCS = 12;

        // Each streamer: where it meets the glass (xy), whether on the near side (z), and its brightness (w).
        flat in vec4 vArc[8];
        // How strongly the whole storm glows.
        flat in float vBreathe;

        // Touches, as streamers drawn to the finger: direction, length and strength.
        vec4 grab0 = vec4(0.0);
        vec4 grab1 = vec4(0.0);
        vec4 grab2 = vec4(0.0);
        vec4 grab3 = vec4(0.0);
        float pulled = 0.0;

        vec4 touch(vec4 rp, vec2 centre) {
            if (rp.w <= 0.001 || rp.z < 0.0 || rp.z > 2.2) return vec4(0.0);
            vec2 T = ((rp.xy - uOffset) / max(uZoom, 0.35) - centre) / GLOBE_R + vec2(1e-3, 2e-3);
            float tl = max(length(T), 1e-4);
            float w = rp.w * smoothstep(0.0, 0.07, rp.z) * exp(-rp.z * 1.15) * (1.0 - smoothstep(1.7, 2.2, rp.z));
            return vec4(T / tl, clamp(tl, 0.38, 0.97), w * exp(-max(tl - 1.0, 0.0) * 1.6));
        }

        void feelTouch(vec2 centre) {
            if (uRippleCount > 0) grab0 = touch(uRipples[0], centre);
            if (uRippleCount > 1) grab1 = touch(uRipples[1], centre);
            if (uRippleCount > 2) grab2 = touch(uRipples[2], centre);
            if (uRippleCount > 3) grab3 = touch(uRipples[3], centre);
            pulled = min(grab0.w + grab1.w + grab2.w + grab3.w, 1.0);
        }

        vec2 pull(vec2 D, vec4 grab) {
            vec2 dv = grab.xy * grab.z - D;
            return D + dv * min(grab.w * 0.8 * exp(-dot(dv, dv) * 1.3), 0.85);
        }

        // Where a streamer ends once the touches have pulled at it.
        vec2 arcEnd(vec2 D) {
            return pulled > 0.0 ? pull(pull(pull(pull(D, grab0), grab1), grab2), grab3) : D;
        }

        // Arc i: where it ends (xy), whether on the near side (z), its brightness (w).
        vec4 arcAt(int i) {
            if (i < 8) {
                vec4 arc = vArc[i];
                return vec4(arcEnd(arc.xy), arc.z, arc.w * (1.0 - 0.45 * pulled));
            }
            vec4 grab = i < 10 ? (i == 8 ? grab0 : grab1) : (i == 10 ? grab2 : grab3);
            return vec4(grab.xy * grab.z, 1.0, grab.w >= 0.004 ? grab.w * 1.7 : 0.0);
        }

        // Its seed, its own time, and how thick it is. Touches are wilder and thicker.
        vec3 arcKind(int i) {
            float fi = float(i);
            return i < 8 ? vec3(fi * 13.7, uTime, 1.0) : vec3(91.0 + (fi - 8.0) * 7.3, uTime * 1.25, 1.55);
        }

        struct Bolt {
            // How far along, 0 at the electrode to 1 at the glass.
            float s;
            // Distances to the trunk and its two tines, each in units of its own width.
            vec3 d;
            // How much of the tines there is.
            float fork;
            // Distance to the smoothed path.
            float wide;
        };

        // One streamer from the electrode along direction e to length L on the glass: a noise-driven curve
        // whose distance is corrected by its slope.
        Bolt bolt(vec2 q, vec2 e, float L, float seed, float t) {
            float along = dot(q, e);
            float across = dot(q, vec2(-e.y, e.x));
            float s = clamp(along / L, CORE_R * 0.8, 1.0);
            float over = along - s * L;
            float win = s * (1.0 - s);
            float dwin = 1.0 - 2.0 * s;
            // Slow wander plus the upward bow of rising hot gas.
            vec2 n1 = noise1d(s * 2.3 - t * 0.55 + seed);
            float lean = n1.x + 0.62 * e.x;
            float w = win * lean;
            float dw = dwin * lean + win * 2.30 * n1.y;
            vec2 n2 = noise1d(s * 7.0 - t * 1.45 + seed * 1.3 + 40.0);
            vec2 n3 = noise1d(s * 18.0 - t * 2.50 + seed * 2.1 + 80.0);
            float jag = win * (0.24 * n2.x + 0.075 * n3.x);
            float djag = dwin * (0.24 * n2.x + 0.075 * n3.x) + win * (1.68 * n2.y + 1.35 * n3.y);
            vec3 off = vec3(across - w - jag);
            vec3 slope = vec3(dw + djag);
            float forkS = max(s - 0.40 - 0.22 * hash11(seed + 5.1), 0.0);
            if (forkS > 0.0) {
                // Tines leave the trunk exactly where it forks, then find their own way.
                float part = smoothstep(0.0, 0.16, forkS);
                vec2 m1 = noise1d(s * 11.0 - t * 1.9 + seed + 31.7);
                vec2 m2 = noise1d(s * 11.0 - t * 1.9 + seed + 63.4);
                vec2 side = vec2(0.34, -0.34) + vec2(0.46, -0.46) * vec2(hash11(seed + 31.7), hash11(seed + 63.4));
                float edge = win * 0.24 + 0.035;
                off.yz = across - w - mix(vec2(jag), edge * vec2(m1.x, m2.x), part) - side * forkS;
                slope.yz = dw + mix(vec2(djag), edge * 11.0 * vec2(m1.y, m2.y), part) + side;
            }
            slope /= L;
            vec4 dist = vec4(off, across - w - 0.6 * jag);
            dist = sqrt(dist * dist / (1.0 + vec4(slope * slope, dw * dw / (L * L))) + over * over);
            return Bolt(s, dist.xyz * vec3(1.0, 1.6129, 1.6129), 0.62 * smoothstep(0.0, 0.06, forkS), dist.w);
        }

        // Streamers on the far side are dimmer and pass behind the electrode.
        float behind(float front, float r) {
            return front < 0.0 ? 0.42 * smoothstep(CORE_R, CORE_R + 0.04, r) : 1.0;
        }
    """.trimIndent()

    private fun composeStorm(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + STORM_ARCS + "\n" + body.trimIndent()

    val CAPTIVE_STORM_VERT = AetherShaders.vertex("""
        flat out vec4 vArc[8];
        flat out float vBreathe;

        float latticeValue(float i) {
            i = mod(i, 283.0);
            return mod((176.0 * i + 71.0) * i, 283.0) / 282.0;
        }

        float flicker(float x) {
            float f = fract(x);
            return mix(latticeValue(floor(x)), latticeValue(floor(x) + 1.0), f * f * (3.0 - 2.0 * f)) * 2.0 - 1.0;
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float t = uTime;
            vBreathe = 0.88 + 0.12 * flicker(t * 0.9);
            for (int i = 0; i < 8; i++) {
                float fi = float(i);
                // Spread around the clock face, leaving the stalk's sector to darkness.
                float a = 1.57079633 + (fi - 3.5) * 0.735 + 0.30 * sin(t * 0.19 + fi * 1.7) + 0.18 * sin(t * 0.43 + fi * 4.1) - uParallax.x * 0.10;
                float z = sin(t * 0.13 + fi * 2.05 + 0.6);
                vec2 D = vec2(cos(a), sin(a)) * (1.0 - 0.40 * z * z * (0.55 + 0.45 * sin(fi * 5.0))) + uParallax * vec2(0.16, 0.10) * z;
                float life = 0.16 + 0.84 * smoothstep(-0.75, 0.55, sin(t * 0.27 + fi * 2.7 + 1.0));
                vArc[i] = vec4(D, z + 0.25, life * (0.88 + 0.12 * flicker(t * 4.5 + fi * 19.0)));
            }
        }
    """)

    /**
     * RGB: the wide glow around the lightning.
     * A: which streamers may touch this block of 4x4 pixels, one bit each, then three bits for the touches.
     */
    internal val CAPTIVE_STORM_SOFT = SoftLayer(4, composeStorm("""
        float bits = 0.0;
        // Half a block, in globe radii.
        float reach = 0.0;

        vec3 glow(vec2 q, vec4 arc, vec3 kind, float bit) {
            float L = length(arc.xy);
            vec2 e = arc.xy / L;
            L = min(L, 0.985);
            Bolt b = bolt(q, e, L, kind.x, kind.y);
            float close = min(b.d.x, b.fork > 0.0 ? min(b.d.y, b.d.z) : 9.0);
            if (close < 0.066 * kind.z + reach * 2.6) bits += bit;
            float fall = max(1.0 - b.wide * 2.9, 0.0);
            float halo = min(0.020 / (b.wide + 0.020), 0.40) * fall * fall;
            // The streamer's foot spreads where it meets the glass.
            float foot = length(q - e * L);
            float ff = max(1.0 - foot * 2.2, 0.0);
            vec3 c = mix(uSecondary, uPrimary, smoothstep(0.35, 0.95, b.s)) * halo * 1.35;
            c += mix(uPrimary, mix(uAccent, vec3(1.0), 0.45), 0.30) * (exp(-foot * foot * 420.0) * 0.9 + ff * ff * ff * 0.22);
            return c * arc.w * behind(arc.z, length(q));
        }

        void main() {
            vec2 centre = vec2(0.0, 0.075 * portraitBias());
            vec2 p = toCentered(vUv) - centre;
            // The table mirrors what stands on it.
            p.y = p.y < TABLE_Y ? 2.0 * TABLE_Y - p.y : p.y;
            vec2 q = p / GLOBE_R;
            vec3 light = vec3(0.0);
            reach = 2.9 * pixelSize() / GLOBE_R;
            if (dot(q, q) < 1.15) {
                feelTouch(centre);
                float bit = 1.0;
                for (int i = 0; i < ARCS; i++) {
                    vec4 arc = arcAt(i);
                    // The last two touches share a bit: a 16-bit float holds no more.
                    if (i == 11 && bits >= bit) bit = 0.0;
                    if (arc.w > 0.0) light += glow(q, arc, arcKind(i), bit);
                    if (i < 10) bit += bit;
                }
            }
            fragColor = vec4(light, bits);
        }
    """))

    /**
     * Captive Storm
     * A plasma globe. Each streamer is a noise-driven curve from the electrode to the glass, so it
     * bows with convection, forks near the glass and hides behind the electrode. A touch pulls the
     * lightning to the finger. The lacquer foot mirrors the storm above it.
     */
    val CAPTIVE_STORM_FRAG = composeStorm("""
        uniform highp sampler2D uSoft;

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

        // A tall, soft lamp in direction L, mirrored along r.
        float lamp(vec3 r, vec3 L, float tight) {
            float up = r.y - L.y;
            vec2 off = r.xz - L.xz;
            return exp(-dot(off, off) * tight - up * up * tight * 0.35);
        }

        vec3 sharp(vec2 q, vec4 arc, vec3 kind, vec3 hot) {
            float L = length(arc.xy);
            Bolt b = bolt(q, arc.xy / L, min(L, 0.985), kind.x, kind.y);
            vec3 amp = vec3(1.0, b.fork, b.fork);
            vec3 g = b.d * b.d * (1736.0 / (kind.z * kind.z));
            float bead = 0.80 + 0.20 * noise1d(b.s * 6.0 - kind.y * 3.2 + kind.x).x;
            vec3 hue = mix(uSecondary, uPrimary, smoothstep(0.35, 0.95, b.s));
            vec3 c = (hot * dot(exp(-g * 16.0), amp) * 3.6 + mix(hue, hot, 0.20) * dot(exp(-g), amp)) * bead;
            // The heart of the halo, too narrow for the soft pass.
            c += hue * max(0.020 / (b.wide + 0.020) - 0.40, 0.0) * 1.20;
            return c * arc.w * behind(arc.z, length(q));
        }

        void main() {
            vec2 pBase = toCentered(vUv);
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

            // Room: the globe throws its colour onto the wall behind.
            vec3 col = uBg * (0.45 + 0.45 * smoothstep(-0.8, 0.9, p.y));
            float wall = exp(-max(r - 0.7, 0.0) * 1.35);
            col += (body * 0.13 + tip * 0.035) * (vBreathe * wall * wall + 0.12 * wall);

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
                vec3 M = (P + rr * toGlobe) / GLOBE_R;
                float miss = length(M);
                float disc = (1.0 - smoothstep(0.90, 1.04, miss)) * smoothstep(-0.02, 0.10, toGlobe);
                // The storm as the foot sees it, from below.
                vec2 to = (vec2(M.x, M.z) * GLOBE_R + centre - pBase) / (px * uResolution);
                vec3 storm = textureLod(uSoft, clamp(vUv + to, 0.0, 1.0), 0.0).rgb;
                float fresnel = 0.30 + 0.70 * grazing(n.z, 2.0);
                vec3 globe = (mix(body, tip, 0.32) * (0.10 + 0.55 * exp(-miss * miss * 3.4)) * vBreathe + storm * 1.25 + body * 0.30 * smoothstep(0.80, 0.98, miss)) * disc;
                float keyL = lamp(rr, vec3(-0.88 + par.x * 0.2, 0.30, -0.30), 9.0);
                float keyR = lamp(rr, vec3(0.90 + par.x * 0.2, 0.20, -0.38), 14.0);
                float rimLight = grazing(nz, 2.5);
                vec3 lacquer = uBg * 0.22 + globe * fresnel * 1.35 + mix(hot, body, 0.35) * (keyL * 0.46 + keyR * 0.18) + body * 0.26 * rimLight;
                vec3 brassTone = mix(vec3(1.0, 0.66, 0.30), uAccent, 0.18);
                vec3 brass = brassTone * (0.060 + 1.15 * keyL + 0.60 * keyR + 0.22 * smoothstep(-0.2, 0.9, rr.y)) + mix(brassTone, vec3(1.0), 0.25) * globe * 1.5 + body * 0.20 * rimLight;
                float shade = 0.30 + 0.70 * (1.0 - smoothstep(-0.44, -0.36, p.y));
                col = mix(col, mix(lacquer * shade, brass, ped.z), cov);
            }

            if (r < 1.02) {
                float inside = sat((1.0 - r) * GLOBE_R / px + 0.5);
                float nz = sqrt(max(1.0 - r * r, 0.0));
                // Faintly glowing gas, densest around the electrode.
                vec3 gas = body * (0.075 * nz + 0.42 * exp(-r * 4.6)) * vBreathe + tip * 0.05 * nz * r;

                // Ceramic stalk.
                float stalkW = 0.044 + 0.034 * (1.0 - smoothstep(-1.0, -0.55, q.y));
                float stalk = sat((stalkW - abs(q.x)) * GLOBE_R / px + 0.5) * step(q.y, -CORE_R * 0.6);
                float sn = q.x / stalkW;
                vec3 stalkCol = mix(body, tip, 0.35) * (0.05 + 0.60 * exp((q.y + CORE_R) * 4.2)) * (0.25 + 0.75 * sqrt(max(1.0 - sn * sn, 0.0)));
                vec3 inner = mix(uBg * 0.25 + gas, stalkCol, stalk);

                // Electrode: a dark mirror sheathed in light.
                if (r < CORE_R * 1.1) {
                    float cr = r / CORE_R;
                    float cz = sqrt(max(1.0 - cr * cr, 0.0));
                    vec3 ball = mix(body, tip, 0.40) * 0.10 + mix(tip, hot, 0.5) * (1.70 * grazing(cz, 1.8) + 0.04);
                    vec2 gl = q / CORE_R - vec2(-0.36, 0.42);
                    ball += hot * 0.75 * exp(-dot(gl, gl) * 11.0);
                    inner = mix(inner, ball * vBreathe, sat((CORE_R - r) * GLOBE_R / px + 0.5));
                }

                vec3 light = texture(uSoft, vUv).rgb;
                int near = int(texelFetch(uSoft, ivec2(vUv * vec2(textureSize(uSoft, 0))), 0).a + 0.5);
                if (near > 0) {
                    feelTouch(centre);
                    for (int i = 0; i < ARCS; i++) {
                        if (((near >> min(i, 10)) & 1) == 1) {
                            vec4 arc = arcAt(i);
                            if (arc.w > 0.0) light += sharp(q, arc, arcKind(i), hot);
                        }
                    }
                }
                inner += light * mix(0.45, 1.0, smoothstep(CORE_R * 0.75, CORE_R * 1.05, r));

                // Glass: both walls of the shell catch the storm at the rim.
                float side = 0.30 + 0.70 * square(sat(0.5 + 0.5 * dot(q, vec2(-0.62, 0.78)))) + 0.45 * square(square(sat(0.5 + 0.5 * dot(q, vec2(0.80, -0.60)))));
                float wallIn = (r - 0.968) / 0.0065;
                vec3 glass = mix(body, tip, 0.35) * (0.40 * grazing(nz, 3.5) + 1.05 * exp((r - 1.0) * 85.0) + 0.30 * exp(-wallIn * wallIn)) * side * vBreathe;
                // A tall softbox, fading downwards, and its echo off the far wall.
                vec3 R = vec3(2.0 * nz * q, 2.0 * nz * nz - 1.0);
                vec3 Lw = normalize(vec3(-0.70 + par.x * 0.15, 0.70 - par.y * 0.12, -0.05));
                float face = dot(R, Lw);
                if (face > 0.05) {
                    vec3 Lu = normalize(vec3(Lw.z, 0.0, -Lw.x));
                    vec2 wb = vec2(dot(R, Lu), dot(R, cross(Lw, Lu))) / face;
                    float box = (1.0 - smoothstep(0.20, 0.30, abs(wb.x))) * (1.0 - smoothstep(0.42, 0.64, abs(wb.y)));
                    glass += mix(hot, body, 0.30) * box * (0.05 + 0.42 * square(smoothstep(-0.75, 0.70, wb.y)));
                }
                vec2 echo = (vec2(R.x * 1.10 - 0.72 - par.x * 0.12, R.y * 1.10 + 0.66)) * vec2(5.0, 3.6);
                glass += mix(hot, body, 0.30) * exp(-dot(echo, echo)) * 0.09;
                inner += glass;
                col = mix(col, inner, inside);
            }

            // Table: a horizon glint, then a fading, slightly dimmer reflection.
            float edge = exp(-abs(pBase.y - centre.y - TABLE_Y) / 0.0025);
            col += mix(body, tip, 0.35) * edge * 0.10 * exp(-abs(p.x) * 3.0);
            col *= mix(1.0, 0.50 * exp(-below * 3.4), mirror);

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.12;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    // The sea, shared by the soft pass and the scene.
    private val TIDE_SEA = """
        const float BOTTLE_R = 0.365;
        const float BASE_Y = -0.640;
        const float FLOOR_Y = -0.598;
        const float SEA_Y = -0.140;
        const float EYE_D = 3.0;
        const float SHIP = 0.132;
        // Width of the square of sea in the soft pass's height map.
        const float SEA_SPAN = 0.76;

        // The ship: middle (xy), roll (z), and how bright its lantern burns (w).
        flat in vec4 vShip;
        // The whale's middle, and the way it swims (x and z).
        flat in vec3 vWhale;
        flat in vec2 vHeading;

        // Rings that one touch sends across the water: height in x, slope in yz.
        vec3 ring(vec4 rp, vec2 p) {
            vec2 c = p - vec2(clamp((rp.x - uOffset.x) / max(uZoom, 0.35), -0.30, 0.30), 0.0);
            float r = length(c) + 1e-4;
            float x = r - rp.z * 0.42;
            float live = step(0.0, rp.z) * step(rp.z, 2.2) * smoothstep(0.0, 0.12, rp.z);
            float env = rp.w * live * 0.020 * exp(-x * x * 160.0 - max(rp.z, 0.0) * 1.5);
            return env * vec3(cos(x * 42.0), -(42.0 * sin(x * 42.0) + 320.0 * x * cos(x * 42.0)) * c / r);
        }

        // Written out without a loop: an old driver crashes on two copies of it.
        vec3 rings(vec2 p) {
            vec3 s = vec3(0.0);
            if (uRippleCount > 0) s += ring(uRipples[0], p);
            if (uRippleCount > 1) s += ring(uRipples[1], p);
            if (uRippleCount > 2) s += ring(uRipples[2], p);
            if (uRippleCount > 3) s += ring(uRipples[3], p);
            return s;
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
            return s + rings(p);
        }

        // Where the ship rides, touches included.
        vec3 shipNow() {
            vec3 lift = rings(vec2(vShip.x, 0.0));
            return vec3(vShip.x, vShip.y + lift.x, vShip.z + 0.62 * lift.y);
        }

        vec2 lampOn(vec3 ship) {
            return ship.xy + transpose(rot2(ship.z)) * vec2(-1.06, 0.50) * SHIP;
        }
    """.trimIndent()

    private fun composeTide(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + NOISE_VOLUME + "\n" + TIDE_SEA + "\n" + body.trimIndent()

    val BOTTLED_TIDE_VERT = AetherShaders.vertex("""
        flat out vec4 vShip;
        flat out vec3 vWhale;
        flat out vec2 vHeading;

        float latticeValue(float i) {
            i = mod(i, 283.0);
            return mod((176.0 * i + 71.0) * i, 283.0) / 282.0;
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float t = uTime;
            // The ship rides the two longest waves only.
            float sx = 0.045 * sin(t * 0.13);
            float a1 = sx * 0.90 * 10.5 + t * 1.25;
            float e1 = exp(sin(a1) - 1.0);
            float g1 = e1 * cos(a1);
            vec2 q = vec2(sx, 0.0) + vec2(0.90, 0.44) * (g1 * 0.046 * 0.55);
            vec2 d2 = vec2(-0.7422, 0.6742);
            float a2 = dot(q, d2) * 16.59 + t * 1.55 + 2.1;
            float e2 = exp(sin(a2) - 1.0);
            float slope = -uParallax.x * 0.17 + 0.483 * g1 * 0.90 + 0.0253 * 16.59 * e2 * cos(a2) * d2.x;
            float height = -0.0445 - sx * uParallax.x * 0.17 + 0.046 * e1 + 0.0253 * e2;
            float f = fract(t * 3.1);
            float flame = mix(latticeValue(floor(t * 3.1)), latticeValue(floor(t * 3.1) + 1.0), f * f * (3.0 - 2.0 * f)) * 2.0 - 1.0;
            vShip = vec4(sx, -0.140 + height + 0.006, atan(slope * 0.62) + 0.03 * sin(t * 0.8), 0.88 + 0.12 * flame);
            // The whale circles below the keel.
            float oa = t * 0.170 + 3.75;
            oa += 0.36 * sin(2.0 * oa);
            vWhale = vec3(0.165 * cos(oa), -0.385 + 0.034 * sin(t * 0.21), -0.150 * sin(oa));
            vHeading = vec2(-sin(oa), -cos(oa));
        }
    """)

    /** R: wood grain along u. G: cork grain. B: dark pits in the cork. A: soft clouds for sand, mist and smears on the glass. */
    internal val BOTTLED_TIDE_MAP = SceneMaps.map(1024, 1024, body = """
        void main() {
            float grain = 0.6 * tileNoise(vUv * vec2(12.0, 136.0), vec2(12.0, 136.0), 3.0) + 0.4 * tileNoise(vUv * vec2(36.0, 360.0), vec2(36.0, 360.0), 5.0);
            float cork = tileNoise(vUv * vec2(54.0, 38.0), vec2(54.0, 38.0), 7.0) + 0.35 * tileNoise(vUv * vec2(118.0, 90.0), vec2(118.0, 90.0), 9.0);
            float pits = smoothstep(0.08, 0.34, tileNoise(vUv * vec2(28.0, 17.0), vec2(28.0, 17.0), 13.0));
            float clouds = tileNoise(vUv * vec2(6.0, 8.0), vec2(6.0, 8.0), 17.0);
            fragColor = vec4(sat(0.5 + 0.75 * grain), sat(0.5 + 0.6 * cork), pits, 0.5 + 0.5 * clouds);
        }
    """)

    /**
     * RGB: light scattered in the water along the view ray of each pixel.
     * A: something else altogether: the height of the swell, seen from above, over the whole texture.
     */
    internal val BOTTLED_TIDE_SOFT = SoftLayer(4, composeTide("""
        void main() {
            float t = uTime;
            vec3 light = vec3(0.0);
            vec2 p = toCentered(vUv) - vec2(0.0, 0.060 * portraitBias());
            vec3 ro = vec3(uParallax.x * 0.34, 0.47 + uParallax.y * 0.14, EYE_D);
            vec3 rd = vec3(p - ro.xy, -EYE_D);
            if (abs(p.x) < 0.45 && p.y < 0.02 && p.y > -0.75) {
                float a = dot(rd.xz, rd.xz);
                float b = dot(ro.xz, rd.xz);
                float c = dot(ro.xz, ro.xz) - BOTTLE_R * BOTTLE_R;
                vec3 F = ro + rd * ((-b - sqrt(max(b * b - a * c, 0.0))) / a);
                vec3 d = refract(normalize(rd), normalize(vec3(F.x, 0.0, F.z)), 0.76);
                float L = max(-2.0 * dot(F.xz, d.xz) / dot(d.xz, d.xz), 0.0);
                if (d.y < 0.0) L = min(L, max((FLOOR_Y - F.y) / d.y, 0.0));
                vec2 lampAt = lampOn(shipNow());
                float level = SEA_Y + sea(F.xz, t, 3).x;
                // With shafts falling from the swell.
                for (int i = 0; i < 4; i++) {
                    float s = L * (float(i) + 0.5) * 0.25;
                    vec3 P = F + d * s;
                    float dep = max(level - P.y, 0.0);
                    float shaft = noise3(vec3(P.x * 9.0 + dep * 3.4, P.z * 6.0 - dep, t * 0.26));
                    float li = exp(-dep * 4.6) * (0.16 + 2.7 * shaft * shaft * shaft);
                    float warm = exp(-length(P - vec3(lampAt, 0.03)) * 8.5);
                    light += (mix(uSecondary, uPrimary, exp(-dep * 5.5)) * li + uAccent * warm * 0.55 * vShip.w) * exp(-s * 1.5);
                }
            }
            fragColor = vec4(light, sea((vUv - 0.5) * SEA_SPAN, t, 5).x);
        }
    """))

    /**
     * Bottled Tide
     * A corked bottle with a working sea inside. The glass is a real cylinder: rays that enter
     * below the waterline see the lit depths and a circling whale, rays that enter above it are
     * marched onto the swell, and a tiny ship rides the slope behind the nearer crests. The sea
     * stays level when the phone tilts.
     */
    val BOTTLED_TIDE_FRAG = composeTide("""
        uniform highp sampler2D uSoft;
        uniform highp sampler2D uBake;

        const float WHALE = 0.140;

        // Height of the swell above still water, from the soft pass.
        float swellAt(vec2 xz) {
            return textureLod(uSoft, xz * (1.0 / SEA_SPAN) + 0.5, 0.0).a;
        }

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
                // Nothing of this mast reaches further.
                if (abs(u.x - mx - 0.03) < 0.36) {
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
                            float seam = 1.0 - 0.10 * falling(0.02, 0.10, abs(fract(bend * 1.5 + 0.5) - 0.5));
                            float glow = 0.42 + 0.40 * sin(PI * sat(v)) * (1.0 - 0.45 * bend) - 0.16 * smoothstep(0.75, 1.0, v);
                            o = mix(o, vec4((cloth * glow + lamp * lampLit * 1.05) * seam, 1.0), c);
                            float yard = max(abs(u.y - y1) - 0.012, abs(u.x - mx) - wide * 1.08);
                            o = mix(o, vec4(timber * (0.8 + 2.0 * lampLit), 1.0), sat(0.5 - yard * aw));
                        }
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
            float sheer = 0.125 + 0.095 * u.x * u.x + 0.165 * falling(-0.58, -0.50, u.x) + 0.050 * smoothstep(0.62, 0.70, u.x);
            float bow = 0.90 + 0.40 * u.y - 0.12 * falling(-0.3, 0.0, u.y);
            float hull = max(max(u.y - sheer, -0.32 - u.y), max(u.x - bow, -1.02 - 0.16 * u.y - u.x));
            float sprit = segment(u, vec2(0.92, 0.24), vec2(1.46, 0.50)) - 0.016;
            o = mix(o, vec4(timber * 1.2, 1.0), sat(0.5 - sprit * aw));
            float wale = falling(0.008, 0.022, abs(u.y - 0.055 - 0.07 * u.x * u.x));
            float plank = 0.85 + 0.15 * smoothstep(0.10, 0.30, abs(fract(u.y * 17.0) - 0.5));
            vec3 wood = timber * (0.62 + 0.9 * smoothstep(-0.12, 0.25, u.y)) * plank + cloth * wale * 0.20 + lamp * 0.30 * exp(-length(u - vec2(-1.0, 0.40)) * 3.4);
            vec2 port = vec2(fract((u.x + 0.44) / 0.21) - 0.5, (u.y + 0.030 - 0.06 * u.x * u.x) / 0.21);
            float lit = falling(0.11, 0.17, max(abs(port.x), abs(port.y))) * step(-0.44, u.x) * step(u.x, 0.61);
            vec2 cab = vec2(fract((u.x + 0.98) / 0.13) - 0.5, (u.y - 0.255) / 0.13);
            lit += 1.35 * falling(0.26, 0.34, max(abs(cab.x), abs(cab.y) * 0.85)) * step(-0.97, u.x) * step(u.x, -0.60);
            wood = mix(wood, lamp * 1.9, lit);
            o = mix(o, vec4(wood, 1.0), sat(0.5 - hull * aw));
            return o;
        }

        float whaleSdf(vec3 p, float t) {
            float wave = 0.15 * sin(t * 1.15 + p.x * 1.9) * falling(-1.0, 0.45, p.x);
            p.y -= wave;
            float xc = clamp(p.x, -0.96, 0.92);
            float u = 0.5 + 0.5 * xc;
            float r = 0.560 * pow(u, 0.86) * sqrt(1.0 - u) * (1.0 + 0.10 * smoothstep(0.6, 1.0, u));
            // The snout ends in a sphere that continues the outline.
            vec2 end = p.x < 0.92 ? vec2(xc, r) : vec2(0.839, 0.1435);
            float body = length(vec3(p.x - end.x, p.y * 1.10 + 0.05 * u, p.z)) - end.y;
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
            float left = smoothstep(-1.95, -1.80, a) * falling(-1.26, -1.12, a);
            left *= 1.0 - falling(0.040, 0.062, abs(a + 1.55));
            float right = smoothstep(1.90, 1.98, a) * falling(2.14, 2.26, a);
            return (left + 0.45 * right) * falling(0.70, 0.86, R.y);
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

            vec3 ship = shipNow();
            vec2 shipAt = ship.xy;
            vec2 su = rot2(ship.z) * (p - shipAt) / SHIP;
            vec2 lampAt = lampOn(ship);
            float flame = vShip.w;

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

            // Water hides the shelf behind it.
            float frontY = ro.y + rd.y * sF;
            bool hidden = disc > 0.004 && frontY < SEA_Y - 0.16 && frontY > BASE_Y + 0.01;
            if (rd.y < -0.01 && !hidden) {
                float sT = (BASE_Y - ro.y) / rd.y;
                vec3 T = ro + rd * sT;
                float board = smoothstep(-1.02, -0.99, T.z);
                float rT = length(T.xz);
                float gap = max(rT - BOTTLE_R, 0.0);
                // Blurred along the slant of the shelf, so the far grain stays calm.
                float reach = px * sT;
                float grain = textureGrad(uBake, T.xz * 0.25, vec2(reach * 0.25, 0.0), vec2(0.0, 0.25 * reach * sT * EYE_D / (ro.y - BASE_Y))).r;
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
                    float inSea = falling(SEA_Y - 0.10, SEA_Y + 0.16, yr) * smoothstep(BASE_Y, BASE_Y + 0.05, yr);
                    ux = smoothstep(0.0, 0.10 + 1.1 * max(yr - BASE_Y, 0.0), ux);
                    wood += mix(deep * 0.6, glowTeal, smoothstep(-0.50, SEA_Y, yr)) * inSea * ux * 0.13 * (0.5 + 0.5 * grain);
                }
                wood *= 1.0 - 0.80 * exp(-gap * 42.0) * (1.0 - smoothstep(0.0, 0.5, T.z) * 0.5);
                col = mix(col, wood, board);
            }

            // Bottle: straight body in 3D, shoulder and neck by profile.
            if (abs(p.x) < 0.42 && p.y < 0.56 && p.y > -0.80) {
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
                float glassTop = falling(0.479, 0.479 + px, p.y);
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
                    vec4 bark = textureLod(uBake, vec2(asin(clamp(cx, -1.0, 1.0)) / PI, p.y * 5.0), log2(max(px * 5120.0, 1.0)));
                    float pit = bark.g;
                    float speck = bark.b * (0.5 + 0.5 * pit);
                    vec3 tone = mix(vec3(0.50, 0.30, 0.16), lamp, 0.22);
                    float shade = 0.10 + 0.55 * falling(-0.75, 0.55, cx) * sqrt(max(1.0 - cx * cx, 0.0)) + 0.14 * smoothstep(0.75, 1.0, cx);
                    corkCol = tone * shade * (0.72 + 0.45 * pit) * (1.0 - 0.45 * speck);
                    corkCol += deep * 0.10 * falling(0.37, 0.45, p.y);
                    col = mix(col, corkCol, cork * step(0.479, p.y));
                }

                if (cover > 0.0) {
                    vec3 inner = col * 0.62 + deep * 0.030;
                    // Air above the swell, and wave light rippling on the glass overhead.
                    if (p.y > -0.40) {
                        float haze = exp(-max(p.y - SEA_Y, 0.0) * 5.2);
                        vec2 mp = p * vec2(0.83, 1.12);
                        float mist = 0.5 * (textureLod(uBake, mp + t * vec2(0.022, -0.006), 2.0).a + textureLod(uBake, mp * 1.27 + t * vec2(0.009, 0.004) + 0.37, 2.0).a);
                        inner += (deep * 0.20 + glowTeal * 0.060) * haze * (0.40 + 1.2 * mist);
                        if (p.y > -0.10) {
                            float play = caustic(vec2(p.x * 8.0 + 4.0, p.y * 14.0 - t * 0.10), t);
                            inner += (glowTeal * 0.8 + deep * 0.3) * play * 0.17 * smoothstep(-0.06, 0.12, p.y) * falling(0.14, 0.40, p.y);
                        }
                    }
                    float ux = clamp(p.x / rad, -1.0, 1.0);
                    float nz = sqrt(max(1.0 - ux * ux, 0.0));
                    float line = 0.0;
                    bool drowned = false;
                    float seaward = 1e5;
                    if (p.y < 0.115 && disc > 0.0) {
                        float level = SEA_Y + swellAt(F.xz);
                        drowned = F.y < level;
                        line = F.y - level;
                        if (abs(line) < 0.03) {
                            // Even thickness where the waterline runs steep.
                            vec2 slope = vec2(swellAt(F.xz + vec2(0.004, 0.0)), swellAt(F.xz + vec2(0.0, 0.004))) + SEA_Y - level;
                            line /= sqrt(1.0 + 0.4 * dot(slope, slope) * 62500.0);
                        }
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
                                float dune = textureLod(uBake, vec2(G.x * 1.5 + 0.25 * sin(G.z * 11.0), G.z * 3.25), 2.0).a;
                                float light = caustic(G.xz * 8.5, t);
                                behind = mix(deep * 0.55, lamp * 0.42, 0.50) * (0.16 + 0.34 * dune) + (glowTeal * 0.85 + vec3(0.10)) * light * 1.05 * (0.55 + 0.45 * dune);
                                behind *= 1.0 - 0.55 * smoothstep(0.75, 1.0, length(G.xz) / BOTTLE_R);
                            }
                            vec3 wf = vec3(vHeading.x, 0.0, vHeading.y);
                            vec3 ws = vec3(-wf.z, 0.0, wf.x);
                            float clear = L;
                            vec3 oc = F - vWhale;
                            // An ellipsoid around the whale, fins and flukes included.
                            const vec3 HULL = vec3(1.50, 0.62, 0.90) * WHALE;
                            vec3 oe = vec3(dot(oc, wf), oc.y, dot(oc, ws)) / HULL;
                            vec3 de = vec3(dot(d, wf), d.y, dot(d, ws)) / HULL;
                            float ha = dot(de, de);
                            float hb = dot(oe, de);
                            float hd = hb * hb - ha * (dot(oe, oe) - 1.0);
                            if (hd > 0.0) {
                                float reach = sqrt(hd) / ha;
                                float middle = -hb / ha;
                                float s = max(middle - reach, 0.0);
                                float far = min(middle + reach, L);
                                float gone = 1.0;
                                vec3 w = vec3(0.0);
                                for (int i = 0; i < 20; i++) {
                                    vec3 q = oc + d * s;
                                    w = vec3(dot(q, wf), q.y, dot(q, ws)) / WHALE;
                                    gone = whaleSdf(w, t);
                                    if (gone < 0.006 || s > far) break;
                                    // Never a tiny step, or rays along the belly would run out of them.
                                    s += max(gone, 0.02) * WHALE;
                                }
                                if (gone < 0.006 && s < far) {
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
                            // Light scattered along the way: only its nearer share in front of the whale.
                            vec3 scatter = texture(uSoft, vUv).rgb;
                            scatter *= L < clear ? (1.0 - exp(-1.5 * L)) / (1.0 - exp(-1.5 * clear)) * clear / max(L, 1e-3) : 1.0;
                            inner = behind * exp(-L * 2.3) + scatter * L * 0.82 + deep * 0.075 + glowTeal * 0.006;
                            // Motes in the water.
                            vec2 mg = vec2(p.x, p.y - t * 0.006) * 26.0;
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
                                    float ds = (s1 - s0) / 16.0;
                                    for (int i = 0; i <= 16; i++) {
                                        float s = s0 + ds * float(i);
                                        vec3 P = ro + rd * s;
                                        float g = P.y - SEA_Y - swellAt(P.xz);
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
                                        float sail = falling(0.45, 1.0, abs(m.x)) * smoothstep(0.15, 0.40, m.y) * falling(1.0, 1.75, m.y);
                                        float dark = falling(0.85, 1.05, abs(m.x)) * falling(0.12, 0.34, m.y);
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
                        inner += lamp * flame * (0.26 * exp(-ll * 13.0) + 0.07 * exp(-ll * 4.2));
                        if (ll < 0.10) inner += lamp * flame * (1.5 * exp(-ll * ll * 26000.0) + 0.60 * exp(-ll * 75.0));
                    }
                    // Meniscus: the sea pressed against the glass.
                    if (p.y < 0.115 && disc > 0.0) {
                        float m = abs(line + 0.0015);
                        inner += (glowTeal * 0.75 + vec3(0.18, 0.24, 0.24)) * falling(0.0010, 0.0048, m) * (0.45 + 0.55 * nz);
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
                    float wet = falling(-0.06, 0.02, p.y - SEA_Y);
                    float au = abs(ux);
                    float wallDark = smoothstep(0.925, 0.965, au) * (1.0 - smoothstep(0.965, 0.990, au));
                    float wallLite = smoothstep(0.972, 0.992, au);
                    inner *= 1.0 - 0.62 * wallDark;
                    vec3 rim = mix(deep * 0.75 + vec3(0.06, 0.09, 0.10), glowTeal * 0.60, wet);
                    inner += rim * (wallLite * 0.62 + 0.22 * (1.0 - nz) * square(1.0 - nz));
                    float lights = R.x * R.x > 0.55 * dot(R.xz, R.xz) ? windows(R) : 0.0;
                    float fade = mix(0.55, 1.0, smoothstep(-0.55, 0.25, p.y));
                    float pane = 0.55 + 0.45 * smoothstep(-0.35, 0.10, p.y) + 0.25 * textureLod(uBake, vec2(ux, p.y) * 0.5, 0.0).a - 0.12;
                    inner += mix(vec3(0.72, 0.90, 1.0), glowTeal, 0.18) * lights * 0.24 * fade * pane;
                    float crown = smoothstep(0.35, 1.0, k) * (1.0 - smoothstep(0.30, 0.31, p.y) * 0.4);
                    inner += (deep * 0.35 + vec3(0.05, 0.07, 0.08)) * crown * square(1.0 - nz);
                    if (abs(lip) < 1.0) inner += (deep * 0.30 + vec3(0.10, 0.13, 0.14)) * (0.35 + 0.65 * smoothstep(-0.2, 0.8, lip)) * (0.4 + 0.6 * nz);
                    col = mix(col, inner, cover);
                }
            }

            // Lantern light spilling through the glass into the room.
            col += lamp * 0.018 * flame * exp(-length(p - lampAt) * 3.0);
            col += applyTouchRipples(sp) * 0.12;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    // Shapes and gear train, shared by the shadows in the soft pass and the scene.
    private val TOURBILLON_SHAPES = """
        const vec2 TC = vec2(0.0, -0.010);
        const float WELL = 0.348;
        const float PITCH = 0.0224;

        // Train geometry: teeth, radii and arbors. Each wheel drives the next one's pinion.
        const float N1 = 78.0;
        const float N2 = 62.0;
        const float N3 = 48.0;
        const float NP = 12.0;
        const float R1 = N1 * PITCH / TAU;
        const float R2 = N2 * PITCH / TAU;
        const float R3 = N3 * PITCH / TAU;
        const float RP = NP * PITCH / TAU;
        const vec2 A = vec2(-0.232, -0.715);
        const vec2 B = A + (R1 + RP) * vec2(0.988771, 0.149438);
        const vec2 D = B + (R2 + RP) * vec2(0.764842, -0.644218);
        const float CAGE_BEND = 0.85;

        // Angles of the three wheels and the cage.
        flat in vec4 vTurn;
        // Balance swing (x) and its speed (y), place (z) and angle (w) of the escape wheel.
        flat in vec4 vBeat;
        // Direction of the light on the screen.
        flat in vec2 vLight;

        // A touch winds the barrel and the whole train surges with it.
        vec3 trainAngles() {
            float wind = 0.0;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                float age = max(uRipples[i].z * 3.2, 0.0);
                wind += uRipples[i].w * age * exp(-age);
            }
            return vTurn.xyz + 0.026 * min(wind, 0.7) * vec3(1.0, -N1 / NP, N1 * N2 / (NP * NP));
        }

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

        // Toothed wheel with filleted crossings: teeth outside the middle of the rim, crossings inside.
        vec3 wheel(vec2 p, float ang, float n, float R, float tooth, float spokes, float rim, float hub, float arm) {
            float l = max(length(p), 1e-4);
            vec2 u = p / l;
            vec2 v = vec2(-u.y, u.x);
            // Out of reach of the shadows the plain circle will do.
            if (l > R + tooth + 0.016) return vec3(l - R - tooth, u);
            float a = atan(p.y, p.x) - ang;
            if (spokes < 0.5 || l > R - 0.5 * rim) {
                float f = fract(a * n / TAU + 0.5) - 0.5;
                float k = sat((abs(f) - 0.150) / 0.170);
                float edge = R + tooth * (1.0 - 2.0 * k * k * (3.0 - 2.0 * k));
                float sl = 12.0 * tooth * k * (1.0 - k) * n / (0.170 * TAU * R) * (f > 0.0 ? 1.0 : -1.0);
                float inv = 1.0 / sqrt(1.0 + sl * sl);
                return vec3((l - edge) * inv, (u + v * sl) * inv);
            }
            float sa = TAU / spokes;
            float b = (fract(a / sa + 0.5) - 0.5) * sa;
            float q = l * sin(b);
            vec3 sp = vec3(abs(q) - arm * (1.30 - 0.50 * l / R), (v * cos(b) + u * sin(b)) * (q > 0.0 ? 1.0 : -1.0));
            return blendMin(blendMin(vec3(R - rim - l, -u), vec3(l - hub, u), 0.012), sp, 0.020);
        }

        // The flowing aperture in the three-quarter plate.
        vec3 aperture(vec2 p) {
            return blendMin(blendMin(discD(p - A, R1 + 0.030), discD(p - B, R2 + 0.016), 0.10), discD(p - D, R3 + 0.030), 0.10);
        }

        // Drop shadow helper: darkness under a shape whose distance is d at the light-shifted point.
        float shadow(float d, float soft) {
            return falling(-soft * 0.8, soft, d);
        }
    """.trimIndent()

    private fun composeTourbillon(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + TOURBILLON_SHAPES + "\n" + body.trimIndent()

    val MIDNIGHT_TOURBILLON_VERT = AetherShaders.vertex("""
        flat out vec4 vTurn;
        flat out vec4 vBeat;
        flat out vec2 vLight;

        const float PI = 3.14159265;
        const float TAU = 6.28318531;

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float t = uTime;
            // Each pinion's teeth meet the gaps of the wheel that drives it.
            float w1 = 0.034 * t;
            float w2 = 0.150 + PI - TAU / 12.0 * (0.5 - (0.150 - w1) * 78.0 / TAU);
            float w3 = -0.700 + PI - TAU / 12.0 * (0.5 - (-0.700 - w2) * 62.0 / TAU);
            float cage = -t * TAU / 60.0;
            vTurn = mod(vec4(w1, w2, w3, cage), TAU);
            // The escape wheel rolls around the fixed wheel.
            float place = cage + 2.55;
            vBeat = vec4(2.35 * sin(t * PI), abs(cos(t * PI)), mod(place, TAU), mod(place + PI - TAU / 9.0 * (0.5 - place * 36.0 / TAU), TAU));
            vLight = normalize(vec2(-0.56, 0.83) + uParallax * vec2(0.85, 0.65) + 0.13 * vec2(sin(t * 0.23), cos(t * 0.17)));
        }
    """)

    /** Tool marks. R: circular brushing across u. G: straight brushing across u. */
    internal val MIDNIGHT_TOURBILLON_MAP = SceneMaps.map(512, 512, body = """
        void main() {
            float ring = tileNoise(vUv * vec2(128.0, 4.0), vec2(128.0, 4.0), 3.0);
            float line = tileNoise(vUv * vec2(128.0, 8.0), vec2(128.0, 8.0), 5.0);
            fragColor = vec4(sat(0.5 + 0.6 * ring), sat(0.5 + 0.6 * line), 0.0, 1.0);
        }
    """)

    /**
     * Shadows. In the aperture: great wheel, fourth wheel, third wheel, plate.
     * In the well: fixed wheel, escape wheel, balance rim, cage. The seconds track covers the seam.
     */
    internal val MIDNIGHT_TOURBILLON_SOFT = SoftLayer(4, composeTourbillon("""
        void main() {
            vec2 par = uParallax;
            vec2 p = toCentered(vUv) - vec2(0.0, 0.055 * portraitBias());
            vec2 L = vLight;
            vec2 q = p - TC;
            float well = length(q);
            vec4 dark = vec4(0.0);
            if (well < 0.385) {
                vec2 sh = L * 0.016;
                dark.x = shadow(wheel(q + par * 0.030 + sh, 0.0, 36.0, 0.128, 0.0070, 3.0, 0.022, 0.034, 0.0080).x, 0.012);
                dark.y = shadow(length(q + par * 0.022 - 0.160 * vec2(cos(vBeat.z), sin(vBeat.z)) + sh) - 0.078, 0.014);
                dark.z = shadow(ringD(q + par * 0.012 + sh * 1.3, 0.2180, 0.0105).x, 0.013);
                vec2 qs = q - par * 0.012 + L * 0.026;
                float ls = max(length(qs), 1e-4);
                float ss = ls / 0.3;
                float third = TAU / 3.0;
                float side = (fract((atan(qs.y, qs.x) - vTurn.w - CAGE_BEND * ss * ss + 0.4) / third + 0.5) - 0.5) * third;
                float tilt = 2.0 * CAGE_BEND * ss * ss;
                dark.w = shadow(min(max(abs(ls * side) / sqrt(1.0 + tilt * tilt) - 0.0125, ls - 0.31), abs(ls - 0.308) - 0.0095), 0.014);
            } else if (p.y < -0.30) {
                vec2 sh = L * 0.017;
                vec3 w = trainAngles();
                vec2 pd = p + par * 0.030;
                dark.x = shadow(wheel(pd - A + sh, w.x, N1, R1, 0.0068, 6.0, 0.033, 0.060, 0.0125).x, 0.011);
                dark.y = shadow(wheel(pd - D + sh, w.z, N3, R3, 0.0068, 5.0, 0.026, 0.042, 0.0095).x, 0.011);
                dark.z = shadow(wheel(p + par * 0.018 - B + sh * 1.5, w.y, N2, R2, 0.0068, 5.0, 0.028, 0.050, 0.0110).x, 0.016);
                dark.w = smoothstep(-0.030, 0.012, aperture(p + L * 0.034).x);
            }
            fragColor = dark;
        }
    """))

    /**
     * Midnight Tourbillon
     * A watch movement in layers of analytic distance fields that carry their own gradients, so
     * every tooth, spoke and bridge gets a polished bevel for free. The train meshes tooth for gap,
     * the cage turns once a minute, the balance swings and its hairspring breathes with it.
     */
    val MIDNIGHT_TOURBILLON_FRAG = composeTourbillon("""
        uniform highp sampler2D uSoft;
        uniform highp sampler2D uBake;

        const float BRUSH = 0.55;

        // Circularly brushed metal with a polished chamfer. L is the light's screen direction;
        // brush is the strength of the turning marks (0 is a black polish).
        vec3 metal(vec3 g, vec2 q, vec3 tone, vec3 shine, float chamfer, float brush, vec2 L, float px) {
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
            if (brush > 0.0) face *= 1.0 + brush * (textureLod(uBake, vec2(l * 3.75, a2 * 0.75), log2(max(px * 1920.0, 1.0))).r - 0.5);
            float lit = dot(g.yz, L);
            float up = max(lit, 0.0);
            float dn = max(-lit, 0.0);
            vec3 cut = tone * (0.12 + 0.75 * up) + shine * (1.05 * up * up * up + 0.34 * dn * dn * dn * dn);
            float e = falling(chamfer * 0.60, chamfer, -g.x);
            return mix(tone * face * 1.12 + shine * face * face * 0.30, cut, e);
        }

        float cov(float d, float px) {
            return sat(0.5 - d / px);
        }

        // Puts a metal part on top, shading it only where it is.
        void lay(vec3 g, vec2 q, vec3 tone, vec3 shine, float chamfer, float brush, float gain, vec2 L, float px, inout vec3 col) {
            if (g.x < 0.5 * px) col = mix(col, metal(g, q, tone, shine, chamfer, brush, L, px) * gain, cov(g.x, px));
        }

        // Ruby bearing in a gold chaton.
        void jewel(vec2 q, float r, vec3 gold, vec3 shine, vec2 L, float px, inout vec3 col) {
            float l = length(q);
            if (l > r * 2.6) return;
            col *= 1.0 - 0.55 * shadow(length(q + L * r * 0.28) - r * 1.42, r * 0.5);
            vec3 seat = ringD(q, r * 1.18, r * 0.24);
            col = mix(col, metal(seat, q, gold, shine, r * 0.16, 0.0, L, px), cov(seat.x, px));
            vec2 k = q / r;
            float kk = dot(k, k);
            vec3 ruby = mix(vec3(0.62, 0.015, 0.075), vec3(1.0, 0.16, 0.22), sat(0.5 - 0.62 * dot(k, L)));
            ruby *= 0.42 + 0.75 * smoothstep(0.1, 1.0, sat(0.55 - 0.75 * dot(k, L)));
            ruby += shine * 0.95 * exp(-dot(k - L * 0.50, k - L * 0.50) * 22.0);
            ruby *= 1.0 - 0.88 * falling(0.22, 0.30, sqrt(kk));
            ruby += gold * 0.7 * falling(0.12, 0.17, sqrt(kk));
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
            float e = falling(r * 0.12, r * 0.24, -g.x);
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
            vec2 L = vLight;
            // Shadows of all the parts, see the soft pass.
            vec4 dark = texture(uSoft, vUv);

            vec3 col = vec3(0.0);
            vec2 pd = p + par * 0.030;
            vec2 pm = p + par * 0.018;

            // Three-quarter plate with one flowing aperture.
            vec3 ap = p.y < -0.30 ? aperture(p) : vec3(1.0, 0.0, 1.0);
            float well = length(p - TC);
            float inWell = WELL + 0.004;

            if (ap.x < 0.004 && well > inWell) {
                vec3 turn = trainAngles();
                vec2 qa = pd - A;
                vec2 qd = pd - D;
                vec2 qb = pm - B;
                vec3 third = wheel(qb, turn.y, N2, R2, 0.0068, 5.0, 0.028, 0.050, 0.0110);
                // Nothing below the third wheel shows through it.
                if (third.x > -px) {
                    vec3 great = wheel(qa, turn.x, N1, R1, 0.0068, 6.0, 0.033, 0.060, 0.0125);
                    vec3 fourth = wheel(qd, turn.z, N3, R3, 0.0068, 5.0, 0.026, 0.042, 0.0095);
                    if (min(great.x, fourth.x) > -px) {
                        // Perlage: overlapping polished spots on the base plate.
                        vec2 gq = rot2(0.42) * pd / 0.036;
                        vec2 cell = fract(gq);
                        vec2 best = cell - vec2(1.0, 1.0);
                        vec2 c = cell - vec2(0.0, 1.0);
                        if (dot(c, c) < 0.56) best = c;
                        c = cell - vec2(1.0, 0.0);
                        if (dot(c, c) < 0.56) best = c;
                        if (dot(cell, cell) < 0.56) best = cell;
                        float bl = length(best);
                        float bow = dot(best / max(bl, 1e-3), L);
                        bow *= bow;
                        col = mix(uBg, blue, 0.34) * (0.17 + 0.24 * bow + 0.16 * bow * bow * bow + 0.10 * smoothstep(0.55, 0.75, bl));
                        col += shine * 0.012 * bow * bow * bow;
                    }

                    // Great wheel and fourth wheel, deep in the movement.
                    col *= 1.0 - 0.72 * dark.x;
                    lay(great, qa, gold, shine, 0.0032, BRUSH, 0.90 * (1.0 - 0.50 * falling(0.0008, 0.0022, abs(length(qa) - R1 + 0.0135))), L, px, col);
                    col *= 1.0 - 0.72 * dark.y;
                    lay(fourth, qd, gold, shine, 0.0030, BRUSH, 0.90, L, px, col);
                    // Steel pinion on the third wheel's arbor.
                    vec2 qp = pd - B;
                    if (dot(qp, qp) < 0.0060) {
                        col *= 1.0 - 0.6 * shadow(length(qp + L * 0.0119) - RP, 0.012);
                        lay(wheel(qp, turn.y, NP, RP, 0.0068, 0.0, 0.0, 0.0, 0.0), qp, steel * 0.8, shine, 0.0030, 0.0, 1.0, L, px, col);
                    }
                    col *= 1.0 - 0.74 * dark.z;
                }
                lay(third, qb, gold, shine, 0.0032, BRUSH, 1.0 - 0.50 * falling(0.0008, 0.0022, abs(length(qb) - R2 + 0.0135)), L, px, col);
                vec2 qe = pm - D;
                if (dot(qe, qe) < 0.0060) {
                    col *= 1.0 - 0.6 * shadow(length(qe + L * 0.017) - RP, 0.014);
                    lay(wheel(qe, turn.z, NP, RP, 0.0068, 0.0, 0.0, 0.0, 0.0), qe, steel * 0.8, shine, 0.0030, 0.0, 1.0, L, px, col);
                }
                jewel(pm - A, 0.026, gold, shine, L, px, col);
                jewel(p - B, 0.021, gold, shine, L, px, col);
                jewel(p - D, 0.016, gold, shine, L, px, col);

                // Shadow the plate throws into the opening.
                col *= 1.0 - 0.78 * dark.w;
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
                float grain = textureLod(uBake, vec2(s * 0.265625, dot(p, vec2(-dir.y, dir.x)) * 0.875), log2(max(px * 1711.0, 1.0))).g;
                band *= 1.0 + 1.9 * BRUSH * (grain - 0.5);
                float seam = min(f, 1.0 - f) * 0.0795;
                band *= 1.0 - 0.45 * falling(0.0, 0.0032, f * 0.0795);
                float sheen = exp(-dot(p - vec2(-0.14, 0.16) - par * 0.25, p - vec2(-0.14, 0.16) - par * 0.25) * 1.9);
                float fall = 0.30 + 0.95 * sheen;
                vec3 top = mix(uBg * 1.5, blue * 0.50, 0.55) * band * fall;
                top += (blue * 0.5 + shine * 0.5) * 0.085 * falling(0.0008, 0.0030, abs(seam - 0.0012)) * step(0.5, f) * fall;
                if (ap.x < 0.024) {
                    float bev = falling(0.0135, 0.0150, ap.x);
                    float lit = dot(-ap.yz, L);
                    vec3 mirror = mix(blue, steel, 0.55) * (0.10 + 0.42 * max(lit, 0.0)) + shine * (0.85 * pow(max(lit, 0.0), 4.0) + 0.22 * pow(max(-lit, 0.0), 5.0));
                    mirror = mix(mirror, mix(blue, steel, 0.5) * (0.10 + 0.5 * square(max(-lit, 0.0))), falling(0.0, 0.0035, ap.x));
                    top = mix(top, mirror, bev);
                    top *= 1.0 - 0.45 * falling(0.0150, 0.024, ap.x) * (1.0 - bev);
                }
                col = mix(col, top, plate);
                // One chaton and six blued screws, far apart: only the one near this pixel counts.
                if (p.y < 0.525 && p.y > 0.39 && p.x < 0.0) {
                    jewel(p - vec2(-0.318, 0.462), 0.024, gold, shine, L, px, col);
                } else {
                    vec4 fix = p.x > 0.0 ? vec4(0.424, -0.470, 0.022, 2.7) : vec4(-0.436, -0.408, 0.022, 0.3);
                    if (p.y > 0.0) fix = p.x > 0.0 ? vec4(0.392, 0.420, 0.024, 0.6) : vec4(-0.420, 0.352, 0.0155, 2.1);
                    if (p.y > 0.525 && p.x < 0.0) fix = vec4(-0.250, 0.560, 0.0155, 1.2);
                    if (p.y < -0.90) fix = vec4(0.030, -1.072, 0.022, 1.7);
                    screw(p - fix.xy, fix.z, fix.w, blue, shine, L, px, col);
                }
            }

            // Seconds track around the tourbillon.
            if (well < 0.440) {
                vec2 q = p - TC;
                if (well > inWell - 0.02) {
                    float a = atan(q.x, q.y);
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
                    m *= 1.0 - 0.5 * falling(0.0, 0.004, tick);
                    m = mix(m, bar, cov(tick, px));
                    vec3 rimO = ringD(q, 0.4060, 0.0090);
                    vec3 rimI = ringD(q, 0.3530, 0.0040);
                    vec3 rims = rimO.x < rimI.x ? rimO : rimI;
                    m *= 1.0 - 0.55 * falling(0.0, 0.008, rims.x);
                    m = mix(m, metal(rims, q, gold, shine, rimO.x < rimI.x ? 0.0078 : 0.0036, 0.0, L, px), cov(rims.x, px));
                    col = mix(col, m, cov(trk.x, px));
                }
                if (well < inWell + px) {
                    float cage = vTurn.w;
                    float beat = vBeat.x;
                    float speed = vBeat.y;

                    // Upper cage: swept polished arms, a ring and a hub.
                    vec2 q4 = q - par * 0.012;
                    float l4 = max(length(q4), 1e-4);
                    vec2 u4 = q4 / l4;
                    vec2 v4 = vec2(-u4.y, u4.x);
                    float third = TAU / 3.0;
                    float sw = l4 / 0.3;
                    float a4 = atan(q4.y, q4.x) - cage - CAGE_BEND * sw * sw + 0.4;
                    float b4 = (fract(a4 / third + 0.5) - 0.5) * third;
                    float tilt = 2.0 * CAGE_BEND * sw * sw;
                    float inv = 1.0 / sqrt(1.0 + tilt * tilt);
                    float wide = mix(0.0175, 0.0100, sat(l4 / 0.30)) + 0.010 * exp(-square((l4 - 0.298) / 0.030));
                    float side = l4 * b4 * inv;
                    vec3 armU = vec3(max(abs(side) - wide, l4 - 0.310), (v4 - u4 * tilt) * inv * (side > 0.0 ? 1.0 : -1.0));
                    vec3 cageD = blendMin(armU, ringD(q4, 0.3080, 0.0095), 0.016);
                    cageD = blendMin(cageD, discD(q4, 0.040), 0.018);

                    vec3 c = vec3(0.0);
                    // Nothing below the cage shows through it.
                    if (cageD.x > -px) {
                        // The well: dark, softly engine-turned.
                        vec2 qw = q + par * 0.040;
                        float lw = length(qw);
                        float aw = atan(qw.y, qw.x);
                        float turned = square(0.5 + 0.5 * sin(aw * 48.0 + 5.0 * sin(lw * 60.0)));
                        c = mix(uBg, blue * 0.55, 0.60) * (0.24 + 0.62 * turned * exp(-lw * 2.2));
                        c += blue * 0.20 * exp(-lw * 6.0);
                        c *= falling(WELL - 0.07, WELL + 0.02, length(q + L * 0.042));

                        // Fixed wheel and the escape wheel that rolls around it.
                        vec2 q1 = q + par * 0.030;
                        c *= 1.0 - 0.6 * dark.x;
                        lay(wheel(q1, 0.0, 36.0, 0.128, 0.0070, 3.0, 0.022, 0.034, 0.0080), q1, gold * 0.75, shine, 0.0028, BRUSH, 0.72, L, px, c);

                        vec2 qe = q + par * 0.022 - 0.160 * vec2(cos(vBeat.z), sin(vBeat.z));
                        if (dot(qe, qe) < 0.0125) {
                            float le = max(length(qe), 1e-4);
                            float ae = atan(qe.y, qe.x) - vBeat.w;
                            // Hooked club teeth.
                            float k = fract(ae * 15.0 / TAU);
                            float edge = 0.071 + 0.021 * smoothstep(0.0, 0.62, k) * falling(0.74, 0.90, k);
                            vec3 body = vec3((le - edge) * 0.62, qe / le);
                            float sa = TAU / 5.0;
                            float b = (fract(ae / sa + 0.5) - 0.5) * sa;
                            body.x = max(body.x, min(min(0.058 - le, le - 0.020), abs(le * sin(b)) - 0.0052));
                            c *= 1.0 - 0.6 * dark.y;
                            lay(body, qe, gold, shine, 0.0028, 0.0, 1.0, L, px, c);
                            jewel(qe, 0.0095, gold, shine, L, px, c);
                        }

                        // Balance: rim, arms and timing screws, softened by their own speed.
                        c *= 1.0 - 0.62 * dark.z;
                        vec2 q3 = q + par * 0.012;
                        float l3 = max(length(q3), 1e-4);
                        if (l3 < 0.262) {
                            vec2 u3 = q3 / l3;
                            float aw3 = atan(q3.y, q3.x) - cage;
                            float a3 = aw3 - beat;
                            float blur = px + speed * 0.052 * l3;
                            float half1 = PI * 0.5;
                            float ab = (fract(a3 / half1 + 0.5) - 0.5) * half1;
                            float arm = max(abs(l3 * sin(ab)) - mix(0.0085, 0.0058, l3 / 0.21), l3 - 0.214);
                            float armC = sat(0.5 - arm / blur);
                            if (armC > 0.0) {
                                vec3 armN = vec3(arm, (vec2(-u3.y, u3.x) * cos(ab) + u3 * sin(ab)) * (ab > 0.0 ? 1.0 : -1.0));
                                c = mix(c, metal(armN, q3, gold, shine, 0.0036, 0.0, L, px), armC * (1.0 - 0.35 * speed));
                            }
                            float gleam = abs(dot(u3, L));
                            if (l3 > 0.205) {
                                float st = PI / 8.0;
                                float bs = (fract(a3 / st + 0.5) - 0.5) * st;
                                vec2 sq = vec2(l3 * cos(bs) - 0.2345, l3 * sin(bs));
                                float stud = max(abs(sq.x) - 0.0085, abs(sq.y) - 0.0068);
                                c = mix(c, gold * (0.30 + 0.9 * gleam * gleam * gleam) + shine * 0.25 * falling(0.0, 0.003, abs(sq.y + 0.002)), sat(0.5 - stud / blur) * (1.0 - 0.45 * speed));
                                lay(ringD(q3, 0.2180, 0.0105), q3, gold, shine, 0.0046, BRUSH, 1.0, L, px, c);
                            }

                            // Breathing hairspring: the inner end turns with the balance, the outer is pinned.
                            float s0 = 0.030;
                            float s1 = 0.128;
                            if (l3 > s0 - 0.004 && l3 < s1 + 0.004) {
                                float k = (l3 - s0) / (s1 - s0);
                                float coil = 0.0128;
                                float ph = (l3 - s0) / coil - (aw3 - beat * (1.0 - k)) / TAU;
                                float d = abs(fract(ph) - 0.5) * coil;
                                d = 0.5 * coil - d - 0.0015;
                                float ends = smoothstep(s0 - 0.002, s0 + 0.002, l3) * falling(s1 - 0.002, s1 + 0.002, l3);
                                float gl = square(square(gleam)) * gleam;
                                c *= 1.0 - 0.30 * ends;
                                c = mix(c, blue * (0.62 + 1.5 * gl) + shine * 0.55 * gl * gl, cov(d, px) * ends);
                            }
                        }
                        c *= 1.0 - 0.62 * dark.w;
                    }
                    lay(cageD, q4, steel * 0.80, shine, 0.0068, 0.0, 1.0, L, px, c);
                    // A blued screw where each arm meets the ring: only the nearest arm matters.
                    if (l4 > 0.25) {
                        float arm = floor((a4 + CAGE_BEND * (sw * sw - 0.990025)) / third + 0.5);
                        float aa = cage + CAGE_BEND * 0.990025 - 0.4 + third * arm;
                        screw(q4 - 0.2985 * vec2(cos(aa), sin(aa)), 0.0125, aa + 0.9, blue, shine, L, px, c);
                    }
                    jewel(q4, 0.0185, gold, shine, L, px, c);

                    // Sapphire dome: two faint arcs of window light.
                    float dome = smoothstep(0.0, 1.0, dot(q / WELL, L));
                    float arc = exp(-square((length(q / WELL - L * 0.10) - 0.86) / 0.035)) * square(dome);
                    c += shine * arc * 0.055 + blue * 0.05 * square(well * well * well / (WELL * WELL * WELL));
                    col = mix(col, c, cov(well - inWell, px));
                }
                // Blued seconds pointer, carried by the cage over the track.
                vec2 qh = q - par * 0.012;
                float ha = vTurn.w + CAGE_BEND - 0.4;
                vec2 hd = vec2(cos(ha), sin(ha));
                vec2 tip = vec2(dot(qh, hd), dot(qh, vec2(-hd.y, hd.x)));
                if (tip.x > 0.28) {
                    float hand = max(abs(tip.y) - 0.0070 * sat((0.3830 - tip.x) / 0.054), max(0.3120 - tip.x, tip.x - 0.3790));
                    vec2 ts = tip + vec2(dot(L, hd), dot(L, vec2(-hd.y, hd.x))) * 0.012;
                    col *= 1.0 - 0.45 * falling(-0.003, 0.004, max(abs(ts.y) - 0.0070 * sat((0.3830 - ts.x) / 0.054), max(0.3120 - ts.x, ts.x - 0.3790)));
                    col = mix(col, blue * (0.8 + 0.8 * step(0.0, tip.y)) + shine * 0.22 * step(0.0, tip.y), cov(hand, px));
                }
            }

            col += applyTouchRipples(sp) * 0.16;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    // The cluster, shared by the coarse pass and the scene.
    private val BISMUTH_CLUSTER = """
        const float TABLE_Y = -0.545;
        const float EYE_D = 2.7;
        const float SIZE = 1.06;
        // Height of a terrace against its width.
        const float RISE = 0.93;

        // The crystal's own frame: right and back of the room, the eye and the eye's mirror image below the shelf.
        flat in vec3 vRight;
        flat in vec3 vBack;
        flat in vec3 vEye;
        flat in vec3 vEyeBelow;
        // Where the eye stands in the room.
        flat in vec3 vStand;

        // Centre of each cube, then its number of terraces plus its half width.
        vec4 cubeAt(int i) {
            if (i < 4) {
                if (i < 2) return i == 0 ? vec4(0.0, 0.0, 0.0, 10.232) : vec4(-0.190, 0.108, 0.176, 7.132);
                return i == 2 ? vec4(0.196, 0.150, 0.206, 6.094) : vec4(0.176, -0.226, 0.060, 5.086);
            }
            if (i < 6) return i == 4 ? vec4(0.092, 0.164, -0.214, 7.116) : vec4(-0.052, -0.236, 0.226, 4.058);
            return i == 6 ? vec4(0.240, 0.006, -0.158, 4.050) : vec4(-0.222, -0.158, -0.176, 5.074);
        }

        // The view ray through q in the crystal's frame. up = -1.0 for its mirror image. No part is ever zero.
        vec3 rayThrough(vec2 q, float up) {
            return ((vRight * (q.x - vStand.x) - vBack * EYE_D) + vec3(0.57735027 * up * (q.y - vStand.y))) * SIZE + 1e-6;
        }
    """.trimIndent()

    private fun composeBismuth(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + BISMUTH_CLUSTER + "\n" + body.trimIndent()

    val BISMUTH_BLOOM_VERT = AetherShaders.vertex("""
        flat out vec3 vRight;
        flat out vec3 vBack;
        flat out vec3 vEye;
        flat out vec3 vEyeBelow;
        flat out vec3 vStand;

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float yaw = uTime * 0.115 + 0.62;
            // The frame that stands the cube on its corner, turned by the yaw.
            vec3 rx = vec3(0.70710678, -0.70710678, 0.0);
            vec3 rz = vec3(-0.40824829, -0.40824829, 0.81649658);
            vRight = cos(yaw) * rx + sin(yaw) * rz;
            vBack = cos(yaw) * rz - sin(yaw) * rx;
            vStand = vec3(uParallax.x * 0.42, 0.34 + uParallax.y * 0.26, 0.020 + 0.012 * sin(uTime * 0.5));
            vec3 flatPart = vRight * vStand.x + vBack * 2.7;
            vEye = (flatPart + vec3(0.57735027 * (vStand.y - vStand.z))) * 1.06;
            vEyeBelow = (flatPart + vec3(0.57735027 * (-1.090 - vStand.y - vStand.z))) * 1.06;
        }
    """)

    /** Growth marks on the faces. R, G: gentle waves. B: broad drift of the film's thickness. A: fine lines along u. */
    internal val BISMUTH_BLOOM_MAP = SceneMaps.map(512, 512, body = """
        void main() {
            float a = tileNoise(vUv * 8.0, vec2(8.0), 3.0);
            float b = tileNoise(vUv * 8.0, vec2(8.0), 11.0);
            float wide = tileNoise(vUv * 3.0, vec2(3.0), 23.0);
            float lines = tileNoise(vUv * vec2(6.0, 160.0), vec2(6.0, 160.0), 31.0) + 0.6 * tileNoise(vUv * vec2(4.0, 61.0), vec2(4.0, 61.0), 37.0);
            fragColor = vec4(vec3(a, b, wide) * 0.5 + 0.5, sat(0.5 + 0.42 * lines));
        }
    """)

    /** For every block of 4x4 pixels: which cubes its rays may meet, straight and in the mirror. */
    internal val BISMUTH_BLOOM_SOFT = SoftLayer(4, composeBismuth("""
        // Up to six cubes, nearest first, three to a number: how many, then three bits for each.
        vec2 seen(vec3 o, vec3 d, float wide) {
            vec3 inv = 1.0 / d;
            // No ray of the block gets further than this.
            float deepest = 1e3;
            for (int i = 0; i < 8; i++) {
                vec4 cube = cubeAt(i);
                float R = fract(cube.w);
                vec3 mid = (cube.xyz - o) * inv;
                vec3 ext = abs(inv) * max(R - wide, 0.0);
                vec3 t1 = mid - ext;
                vec3 t2 = mid + ext;
                float near = max(max(t1.x, t1.y), t1.z);
                if (near < min(min(t2.x, t2.y), t2.z)) {
                    // The block lies inside this cube's outline. Its stairs stay above a smooth pyramid.
                    vec3 face = step(near, t1);
                    vec3 left = R + wide + sign(d) * (cube.xyz - o - d * near);
                    left += face * 9.0;
                    float slow = 1.0 / dot(face, abs(d));
                    vec3 fall = left / (1.0 + RISE * abs(d) * slow);
                    float depth = RISE * (min(min(fall.x, fall.y), fall.z) + 1.25 * R / floor(cube.w));
                    deepest = min(deepest, near + (depth + wide * 2.0) * slow);
                }
            }
            vec2 list = vec2(0.0);
            vec2 count = vec2(0.0);
            float after = -1.0;
            for (int k = 0; k < 6; k++) {
                float next = deepest;
                float which = -1.0;
                for (int i = 0; i < 8; i++) {
                    vec4 cube = cubeAt(i);
                    vec3 mid = (cube.xyz - o) * inv;
                    vec3 ext = abs(inv) * (fract(cube.w) + wide);
                    vec3 t1 = mid - ext;
                    vec3 t2 = mid + ext;
                    float near = max(max(t1.x, t1.y), t1.z);
                    if (near < min(min(t2.x, t2.y), t2.z) && near < next && near > after) {
                        next = near;
                        which = float(i);
                    }
                }
                if (which < 0.0) break;
                after = next;
                if (k < 3) {
                    list.x += which * exp2(3.0 * count.x);
                    count.x += 1.0;
                } else {
                    list.y += which * exp2(3.0 * count.y);
                    count.y += 1.0;
                }
            }
            return list + count * 512.0;
        }

        void main() {
            vec2 p = toCentered(vUv) - vec2(0.0, 0.050 * portraitBias());
            float wide = pixelSize() * 4.4;
            fragColor = vec4(seen(vEye, rayThrough(p, 1.0), wide), seen(vEyeBelow, rayThrough(p, -1.0), wide));
        }
    """))

    /**
     * Bismuth Bloom
     * A levitating cluster of hopper crystals that never stops growing. Every face is an exact
     * staircase, so the step a view ray lands on is worked out directly. Terraces are born molten
     * in the heart, rise outward one side after another, and cool into oxide colours that slide
     * with the viewing angle.
     */
    val BISMUTH_BLOOM_FRAG = composeBismuth("""
        uniform highp sampler2D uSoft;
        uniform highp sampler2D uBake;

        struct Hit {
            float t;
            vec3 at;
            vec3 n;
            float age;
            float edge;
            float crease;
            float depth;
            vec2 q;
            // Which flat surface this is: 100 for each cube and face, 5 for each step, then which side of it.
            float part;
        };

        float least(vec4 v) {
            vec2 m = min(v.xy, v.zw);
            return min(m.x, m.y);
        }

        // One cube whose six faces are endlessly rising square staircases.
        void hopper(vec3 o, vec3 d, vec3 inv, int index, float t, inout Hit h) {
            vec4 cube = cubeAt(index);
            float R = fract(cube.w);
            float levels = floor(cube.w);
            vec3 oc = o - cube.xyz;
            vec3 mid = -oc * inv;
            vec3 ext = abs(inv) * R;
            vec3 t1 = mid - ext;
            vec3 t2 = mid + ext;
            float tn = max(max(t1.x, t1.y), t1.z);
            if (tn > min(min(t2.x, t2.y), t2.z) || tn > h.t) return;

            vec3 q = oc + d * tn;
            bool ix = t1.x >= t1.y && t1.x >= t1.z;
            bool iy = !ix && t1.y >= t1.z;
            vec2 a = ix ? q.yz : (iy ? q.zx : q.xy);
            vec2 b = ix ? d.yz : (iy ? d.zx : d.xy);
            float w = ix ? d.x : (iy ? d.y : d.z);
            // Depth to distance along the ray.
            float slow = ix ? abs(inv.x) : (iy ? abs(inv.y) : abs(inv.z));
            b *= slow;
            float fid = float(index) * 7.0 + (ix ? 1.0 : (iy ? 2.0 : 3.0)) + (w > 0.0 ? 3.0 : 0.0);

            float p = R / levels;
            float s = p * RISE;
            float phi = fract(t * 0.17 + hash11(fid) * 5.0);
            // Four growth fronts take turns, so each frame advances as a spiral.
            vec2 turn = 0.150 * p * vec2(sin(TAU * phi), cos(TAU * phi));
            // Room to the four sides, and how it changes on the way down.
            vec4 plain = vec4(R - a, R + a);
            vec4 room = plain + vec4(turn, -turn);
            vec4 c = vec4(-b, b);

            float depth = 0.0;
            float age = 0.0;
            float edge = 1.0;
            float crease = 1.0;
            float side = 0.0;
            float stair = 1.0;
            float gap = (1.0 - phi) * p - least(room);
            if (gap > 0.0) {
                // The outer rim.
                edge = min(gap, least(plain));
            } else {
                // The last step the ray clears on every side. Sides it moves away from faster than the stairs
                // close in never stop it.
                vec2 u = abs(b) * s;
                vec2 slack = max(p - u, 1e-3 * p);
                vec2 share = 1.0 / (slack * (p + u));
                vec4 shut = step(c, vec4(0.0));
                vec4 toward = room * (slack * share).xyxy;
                // Not before the second step: the rim is behind it.
                vec4 away = mix(max((room - u.xyxy) * ((p + u) * share).xyxy, 1.001 - phi), vec4(1e3), step(0.999 * p, u).xyxy);
                vec4 clears = mix(away, toward, shut);
                stair = min(floor(max(least(clears) + phi, 0.0)), levels) + 1.0;
                float n = stair - phi;
                float top = s * max(n - 1.0, 0.0);
                vec4 left = room + c * top - n * p;
                gap = -least(left);
                depth = top;
                age = max(n - 1.0, 0.0);
                crease = p - gap;
                if (stair > levels + 0.5) {
                    age = levels;
                } else if (gap > 0.0) {
                    edge = gap;
                } else {
                    // The wall ahead on each axis.
                    vec2 e = mix(left.zw, left.xy, step(0.0, b)) / max(abs(b), 1e-4);
                    edge = min(min(e.x, e.y), s);
                    depth = top + edge;
                    age = n - 0.5;
                    crease = max(s * n - depth, 0.0);
                    side = e.x < e.y ? 1.0 : 2.0;
                }
            }
            float tHit = tn + depth * slow;
            if (tHit > h.t) return;
            float m = side < 0.5 ? w : (side < 1.5 ? b.x : b.y);
            // Axis across this surface, counted from the axis the face looks along.
            int axis = (ix ? 0 : (iy ? 1 : 2)) + int(side);
            axis = axis > 2 ? axis - 3 : axis;
            vec3 n3 = (m > 0.0 ? -1.0 : 1.0) * (axis == 0 ? vec3(1.0, 0.0, 0.0) : (axis == 1 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0)));
            h = Hit(tHit, o + d * tHit, n3, age, edge, crease, depth, a + b * depth,
                fid * 100.0 + stair * 5.0 + side + (side > 0.5 && m > 0.0 ? 2.0 : 0.0));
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
            vec2 z = R.zx * inversesqrt(max(dot(R.xz, R.xz), 1e-6));
            // Three and five panels around: cosines of three and five times the angle.
            vec2 z2 = vec2(z.x * z.x - z.y * z.y, 2.0 * z.x * z.y);
            vec2 z3 = vec2(z2.x * z.x - z2.y * z.y, z2.x * z.y + z2.y * z.x);
            vec2 z5 = vec2(z3.x * z2.x - z3.y * z2.y, z3.x * z2.y + z3.y * z2.x);
            float three = z3.x * 0.4536 - z3.y * 0.8912;
            float five = z5.x * 0.9211 + z5.y * 0.3894;
            float above = smoothstep(0.30, 0.86, R.y);
            float panel = smoothstep(0.42, 0.78, 0.5 + 0.5 * three) * smoothstep(-0.62, -0.15, R.y) * (1.0 - smoothstep(0.55, 0.86, R.y));
            float slot = smoothstep(0.82, 0.97, 0.5 + 0.5 * five) * (1.0 - smoothstep(-0.55, -0.15, R.y));
            return 0.045 + 0.92 * above + 0.86 * panel + 0.46 * slot + 0.06 * (0.5 - 0.5 * R.y);
        }

        // Squared distance from P to the nearest cube other than its own.
        float neighbour(vec3 P, float own) {
            vec4 ex = max(abs(P.x - vec4(0.0, -0.190, 0.196, 0.176)) - vec4(0.232, 0.132, 0.094, 0.086), 0.0);
            vec4 ey = max(abs(P.y - vec4(0.0, 0.108, 0.150, -0.226)) - vec4(0.232, 0.132, 0.094, 0.086), 0.0);
            vec4 ez = max(abs(P.z - vec4(0.0, 0.176, 0.206, 0.060)) - vec4(0.232, 0.132, 0.094, 0.086), 0.0);
            float d = least(ex * ex + ey * ey + ez * ez + step(abs(vec4(0.0, 1.0, 2.0, 3.0) - own), vec4(0.5)));
            ex = max(abs(P.x - vec4(0.092, -0.052, 0.240, -0.222)) - vec4(0.116, 0.058, 0.050, 0.074), 0.0);
            ey = max(abs(P.y - vec4(0.164, -0.236, 0.006, -0.158)) - vec4(0.116, 0.058, 0.050, 0.074), 0.0);
            ez = max(abs(P.z - vec4(-0.214, 0.226, -0.158, -0.176)) - vec4(0.116, 0.058, 0.050, 0.074), 0.0);
            return min(d, least(ex * ex + ey * ey + ez * ez + step(abs(vec4(4.0, 5.0, 6.0, 7.0) - own), vec4(0.5))));
        }

        vec3 crystal(Hit h, vec3 o, float heat, float px, float t) {
            vec3 P = h.at;
            vec3 dir = normalize(P - o);
            float id = floor(h.part * 0.01);
            float riser = step(0.5, mod(h.part, 5.0));
            float own = floor((id - 0.5) / 7.0);
            vec4 cube = cubeAt(int(own));
            float levels = floor(cube.w);
            float scale = fract(cube.w) / levels;
            float cosV = max(-dot(h.n, dir), 0.0);
            float seed = hash11(id + 2.0);
            float lod = log2(max(px * 830.0 / max(cosV, 0.2), 1.0));
            vec4 waves = textureLod(uBake, h.q * 1.62 + seed * vec2(7.3, 3.1), lod);
            float wide = (waves.b - 0.5) * 1.6;
            // Growth lines run along the steps: across the nearer pair of sides, or down a riser.
            vec2 away = abs(h.q);
            vec2 grain = riser > 0.5 ? vec2(h.q.x + h.q.y, h.depth) : (away.x > away.y ? h.q.yx : h.q);
            float lines = textureLod(uBake, grain * 1.62 + seed * vec2(3.7, 5.9), lod).a - 0.5;
            vec3 nn = h.n + 0.110 * vec3(waves.r - 0.5, waves.g - 0.5, 0.5 - waves.r);
            // Nearby panels: shifting the ray by its origin makes reflections slide over the steps.
            vec3 r = reflect(dir, nn) + P * 1.45;
            vec3 R = vec3(dot(vRight, r), 0.57735027 * (r.x + r.y + r.z), dot(vBack, r));
            R.xy += uParallax * vec2(0.40, 0.26);
            float env = studio(normalize(R)) * (1.0 + 0.9 * lines);
            float cool = 1.0 - h.age / levels;
            float ph = 0.60 * cool + 0.52 * wide + 0.22 * (1.0 - cosV) + 0.050 * riser + 0.42 * (seed - 0.42) + 0.10 * lines;
            ph += uParallax.x * 0.16 + uParallax.y * 0.10 + 0.05 * sin(t * 0.11 + id) + 1.0;
            vec3 film = oxide(ph);
            float ao = 0.30 + 0.70 * smoothstep(0.0, scale * 0.90, h.crease);
            ao *= 0.55 + 0.45 * exp(-h.depth * 5.0);
            // Neighbours shade each other where they grow together.
            ao *= 1.0 - 0.62 * exp(-neighbour(P, own) * 1100.0);
            vec3 c = film * (0.030 + 1.22 * env) * ao * (1.0 - 0.14 * riser);
            c += (film * 0.40 + 0.60) * env * env * env * 0.38 * ao;
            c += mix(film, vec3(1.0), 0.4) * grazing(cosV, 4.0) * 0.20 * env;
            // Polished lips catch the light on every step.
            float lipW = max(scale * 0.075, px * 1.1);
            float lip = 1.0 - smoothstep(lipW * 0.35, lipW, h.edge);
            c = mix(c, (film * 0.80 + vec3(0.34)) * (0.16 + 1.05 * env) * (0.5 + 0.5 * ao), lip * 0.70);
            // Molten heart, and the glow it throws up the stairs.
            float back = levels - h.age;
            float ember = 1.0 - smoothstep(0.0, 1.6, back);
            vec3 fire = mix(uPrimary * vec3(1.0, 0.35, 0.25), uAccent * uAccent * vec3(1.25, 1.05, 0.9), 0.55 + 0.45 * ember);
            float flick = 0.86 + 0.14 * sin(t * 0.9 + id * 2.0);
            c += fire * (0.95 * exp(-back * 0.72) + 1.25 * ember * ember) * flick;
            if (heat > 0.0) {
                float ring = back - heat * 9.0;
                c += fire * exp(-ring * ring * 0.55) * 1.2 * smoothstep(0.0, 0.05, heat) * exp(-heat * 1.25);
            }
            return c;
        }

        float line(float width, float x) {
            return 1.0 - smoothstep(0.0, width, x);
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            float px = pixelSize();
            vec2 p = pBase - vec2(0.0, 0.050 * portraitBias());
            vec4 seen = texelFetch(uSoft, ivec2(vUv * vec2(textureSize(uSoft, 0))), 0);

            // Room.
            vec2 g = p - vec2(0.0, 0.02);
            float halo = exp(-dot(g, g) * 3.2);
            vec3 col = uBg * (0.55 + 0.45 * smoothstep(-0.8, 0.9, p.y));
            vec3 aura = mix(mix(uSecondary, uPrimary, 0.5 + 0.5 * sin(t * 0.13)), uPrimary, 0.3);
            col += aura * aura * 0.150 * halo + aura * 0.030 * halo;

            // Black glass shelf.
            float down = p.y - vStand.y;
            float board = 0.0;
            if (down < -0.01) {
                float reach = (TABLE_Y - vStand.y) / down;
                vec2 T = vec2(vStand.x + (p.x - vStand.x) * reach, EYE_D - EYE_D * reach);
                board = smoothstep(-1.25, -0.95, T.y);
                if (board > 0.0) {
                    float rT = length(T);
                    vec3 shelf = uBg * 0.30 + aura * 0.060 * exp(-rT * rT * 4.0);
                    // The levitation plinth: engraved rings, one of them alight.
                    float foot = px * (1.6 + 2.0 * abs(T.y));
                    float ringA = abs(rT - 0.255);
                    vec3 spark = mix(uAccent, uPrimary, 0.35);
                    float glow = (0.80 + 0.20 * sin(t * 0.9)) * (0.95 * line(0.0022 + foot, ringA) + 0.11 * exp(-ringA * 34.0) + 0.05 * exp(-ringA * 9.0));
                    glow += 0.14 * line(0.0012 + foot, abs(rT - 0.305)) + 0.10 * line(0.0012 + foot, abs(rT - 0.170));
                    float ticks = 1.0 - smoothstep(0.008 - foot * 0.5, 0.008 + foot * 0.5, abs(rT - 0.286));
                    if (ticks > 0.0) {
                        float az = atan(T.x, T.y);
                        glow += 0.13 * ticks * line(0.0012 + foot, abs(fract(az * 36.0 / TAU + 0.5) - 0.5) * TAU / 36.0 * rT);
                    }
                    col = mix(col, shelf + spark * glow, board);
                }
            }

            if (seen.x + seen.z * board > 0.0) {
                float heat = 0.0;
                for (int i = 0; i < 4; i++) {
                    if (i >= uRippleCount) break;
                    if (uRipples[i].w > 0.3 && uRipples[i].z > 0.0 && uRipples[i].z < 2.2) heat = max(heat, uRipples[i].z);
                }
                // Four rays per pixel, crisp on every step. Where all miss, one looks at the mirror image instead.
                // The first two flat surfaces they land on are lit, each with its share of the rays.
                Hit one;
                Hit two;
                vec2 share = vec2(0.0);
                bool above = seen.x > 0.0;
                int end = seen.z * board > 0.0 ? 5 : 4;
                for (int k = above ? 0 : 4; k < end; k++) {
                    if (k == 4) {
                        if (share.x > 0.0) break;
                        above = false;
                    }
                    float fk = float(k);
                    vec2 q = p + (above ? vec2(fract(fk * 0.5 + 0.125 + 0.25 * step(1.5, fk)), 0.125 + 0.25 * fk) - 0.5 : vec2(0.0)) * px;
                    vec3 o = above ? vEye : vEyeBelow;
                    vec3 d = rayThrough(q, above ? 1.0 : -1.0);
                    vec3 inv = 1.0 / d;
                    ivec2 list = ivec2((above ? seen.xy : seen.zw) + 0.5);
                    int count = (list.x >> 9) + (list.y >> 9);
                    int cubes = (list.x & 511) | ((list.y & 511) << 9);
                    Hit h;
                    h.t = 1e5;
                    for (int i = 0; i < count; i++) {
                        hopper(o, d, inv, cubes & 7, t, h);
                        cubes >>= 3;
                    }
                    if (h.t < 1e4) {
                        if (share.x < 0.5) {
                            one = h;
                            share.x = 1.0;
                        } else if (h.part == one.part) {
                            share.x += 1.0;
                        } else {
                            if (share.y < 0.5) two = h;
                            share.y += 1.0;
                        }
                    }
                }
                vec3 sum = vec3(0.0);
                for (int j = 0; j < 2; j++) {
                    float part = j == 0 ? share.x : share.y;
                    if (part < 0.5) break;
                    vec3 c = crystal(one, above ? vEye : vEyeBelow, heat, px, t);
                    if (!above) c *= exp(-(vStand.z + 0.57735027 * (one.at.x + one.at.y + one.at.z) / SIZE - TABLE_Y) * 2.6);
                    sum += c * part;
                    one = two;
                }
                col = above ? mix(col, sum / max(share.x + share.y, 1.0), (share.x + share.y) * 0.25) : col + sum * 0.52 * board;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.10;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    // The liquid's shape, shared by the coarse pass and the scene.
    private val SPIRE_SHAPE = """
        const float FOOT_Y = -0.560;
        const float TIP_Y = 0.460;
        const float HEIGHT = 1.020;
        const float TURN = 0.085;
        const float GAP = 0.043;
        const float EYE_D = 2.7;
        const float SKIRT_H = 0.170;
        const float SKIRT_R = 0.135;

        flat in vec3 vEye;
        // How far the screw has turned (x) and the spikes have climbed (y), in cycles, the phase of the surge (z)
        // and the sway of the lamps (w).
        flat in vec4 vTurn;

        // The strongest live touch acts as a magnet held beside the spire: height x, strength y.
        vec2 gPull = vec2(0.0);

        void feelTouch() {
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 rp = uRipples[i];
                if (rp.w > 0.001 && rp.z >= 0.0 && rp.z <= 2.2) {
                    float w = rp.w * smoothstep(0.0, 0.16, rp.z) * exp(-rp.z * 1.3) * (1.0 - smoothstep(1.7, 2.2, rp.z));
                    if (w > gPull.y) gPull = vec2((rp.y - uOffset.y) / max(uZoom, 0.35) - 0.050 * portraitBias(), w);
                }
            }
        }

        struct Skin {
            // Offsets from the nearest spike's axis in cells: along the thread, across it.
            float q;
            float v;
            // Height on the unbent screw, where spikes point straight out.
            float y;
            // How far down the spire, 0 to 1: at this point, and at the thread it belongs to.
            float k;
            float kc;
            // Height of the spike and of the ridge it stands on.
            float spike;
            float ridge;
            float rho;
        };

        Skin skinAt(vec3 p) {
            Skin a;
            a.rho = length(p.xz);
            a.k = (TIP_Y - p.y) / HEIGHT;
            float k4 = a.k * a.k;
            k4 *= k4;
            // Spikes lean upward, most at the tip.
            a.y = p.y - (0.95 - 0.73 * a.k) * (a.rho - 0.012 - 0.044 * a.k - 0.128 * k4);
            a.v = fract(a.y / TURN - atan(p.z, p.x) * (1.0 / TAU) - vTurn.x) - 0.5;
            float thread = a.y - a.v * TURN;
            a.kc = sat((TIP_Y - thread) / HEIGHT);
            k4 = a.kc * a.kc;
            k4 *= k4;
            // Spikes sit at even steps of the thread's own length.
            float run = a.kc * (0.018 + 0.014 * a.kc + 0.0256 * k4);
            a.q = fract(-run * (HEIGHT * TAU / (TURN * GAP)) - vTurn.y) - 0.5;
            // Slow surges of the field travel up the thread, and both ends melt into the liquid.
            float surge = 0.5 + 0.5 * sin(thread * 6.2 + vTurn.z);
            float field = 0.34 + 0.74 * surge * surge;
            if (gPull.y > 0.0) field += gPull.y * 0.9 * exp(-(thread - gPull.x) * (thread - gPull.x) * 26.0);
            float fade = smoothstep(0.0, 0.12, TIP_Y - a.y) * smoothstep(0.0, 0.08, thread - FOOT_Y);
            a.spike = (0.036 + 0.056 * a.kc) * field * fade;
            a.ridge = (0.008 + 0.016 * a.kc) * fade;
            return a;
        }

        float coreRadius(float y) {
            float k = clamp((TIP_Y - y) / HEIGHT, 0.0, 1.3);
            float k2 = k * k;
            return 0.026 * sqrt(k) + 0.028 * k + 0.128 * k2 * k2;
        }

        // Free space around p. x = a safe step, y = distance to the skin straight inward (negative inside).
        vec2 clearance(vec3 p) {
            Skin a = skinAt(p);
            float v2 = a.v * a.v;
            float c = 1.0 - 4.0 * v2;
            float up = a.rho - coreRadius(a.y) - a.ridge * c * c + max(p.y - TIP_Y, 0.0);
            float level = max(p.y - FOOT_Y, 0.0);
            float below = 1.0;
            if (level < SKIRT_H) {
                // The liquid climbs out of its pool in a curve that is steepest at the spire.
                float w = 1.0 - sqrt(sat(up / SKIRT_R));
                if (w > 0.0) below = max(level - SKIRT_H * w * w, 0.0);
                float u = 1.0 - sqrt(level / SKIRT_H);
                up -= SKIRT_R * u * u;
            }
            float e = sqrt(4.0 * a.q * a.q + 7.0 * v2 + 0.0035);
            float s = max(1.0 - e, 0.0);
            float gap = up - a.spike * s * s * (0.70 + 0.30 * s);
            // Sideways to the flank of the nearest spike, at this height above the skin between them.
            float x = sqrt(sat(up / max(a.spike, 1e-4)));
            float beside = max(min(e, 2.65 - 2.65 * abs(a.v)) - 1.0 + x * (1.195 - 0.195 * x), 0.0) * 0.0215 + max(up - a.spike, 0.0);
            // A slope is closer than either way to it, but never less than this.
            float d = max(gap, 0.0);
            float near = min(min(d, beside), 0.3535 * (d + beside));
            near = min(min(near, below), 0.3535 * (near + below));
            return vec2(near * (0.72 + 0.31 * a.k), gap);
        }
    """.trimIndent()

    private fun composeSpire(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + CABINET_HELPERS + "\n" + NOISE_VOLUME + "\n" + SPIRE_SHAPE + "\n" + body.trimIndent()

    val LODESTONE_SPIRE_VERT = AetherShaders.vertex("""
        flat out vec3 vEye;
        flat out vec4 vTurn;

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            vEye = vec3(uParallax.x * 0.40, 0.36 + uParallax.y * 0.24, 2.7);
            vTurn = vec4(fract(uTime * vec2(0.16 / 6.28318530, 0.42)),
                mod(1.6 * sin(uTime * 0.21) - uTime * 0.85, 6.28318530), 0.05 * sin(uTime * 0.11));
        }
    """)

    /**
     * RGB: the studio the liquid mirrors, as seen in a chrome ball: left lamps, right lamps, white lights.
     * A: iron filings, strung along u, with a different string in each of 64 rows.
     */
    internal val LODESTONE_SPIRE_MAP = SceneMaps.map(512, 512, body = """
        float box(float x, float halfWidth, float soft) {
            return 1.0 - smoothstep(halfWidth - soft, halfWidth + soft, abs(x));
        }

        void main() {
            vec2 m = (vUv * 2.0 - 1.0);
            m /= max(length(m) * 1.002, 1.0);
            float nz = sqrt(max(1.0 - dot(m, m), 1e-5));
            vec3 R = vec3(2.0 * nz * m, 2.0 * nz * nz - 1.0);
            float az = atan(R.x, R.z);
            float level = smoothstep(-0.75, -0.35, R.y) * (1.0 - smoothstep(0.60, 0.96, R.y));
            // Tall softboxes, brightest in the middle, each in a wide glow.
            vec4 q = vec4(az + 1.22, az + 2.02, az - 1.22, az - 2.02);
            vec4 wide = exp(-q * q * vec4(30.0, 16.0, 30.0, 16.0)) * 1.7;
            float grade = 0.80 + 0.35 * exp(-(R.y - 0.15) * (R.y - 0.15) * 5.0);
            vec4 core = vec4(box(q.x, 0.070, 0.022), box(q.y, 0.112, 0.022), box(q.z, 0.070, 0.022), box(q.w, 0.112, 0.022)) * grade;
            vec4 lamp = (wide + core * vec4(6.0, 4.0, 6.0, 4.0)) * level;
            float window = box(az + 0.45, 0.170, 0.030) * box(R.y - 0.27, 0.36, 0.05) * (0.55 + 0.45 * smoothstep(-0.2, 0.6, R.y));
            float ring = box(R.y - 0.850, 0.026, 0.024);
            float above = smoothstep(0.55, 0.95, R.y);
            float white = above * above * 0.55 + window * 5.0 + ring * 1.7 + (core.x + core.z) * level * 1.6;

            float row = floor(vUv.y * 64.0);
            float dash = tileNoise(vec2(vUv.x * 128.0, row * 3.0), vec2(128.0, 192.0), 5.0);
            float grain = tileNoise(vec2(vUv.x * 256.0, row * 3.0), vec2(256.0, 192.0), 7.0);
            float filings = smoothstep(-0.10, 0.20, dash + 0.40 * grain) * (0.90 + 0.9 * grain);
            fragColor = vec4(vec3(lamp.x + lamp.y, lamp.z + lamp.w, white) / 8.0, sat(filings));
        }
    """)

    /** For every block of 4x4 pixels: how far its rays can go before they may meet the liquid, and the haze. */
    internal val LODESTONE_SPIRE_SOFT = SoftLayer(4, composeSpire("""
        // Follows a cone that holds all rays of the block. Returns where it comes close to the liquid, or 9.
        float coneStart(vec3 o, vec3 d, float s, float end, float wide, float spread) {
            for (int i = 0; i < 48; i++) {
                if (s > end) return 9.0;
                float room = clearance(o + d * s).x;
                float r = wide + spread * s;
                if (room < r * 1.2) return s;
                s += sqrt(room * room - r * r);
            }
            return s;
        }

        void main() {
            feelTouch();
            float t = uTime;
            vec2 p = toCentered(vUv) - vec2(0.0, 0.050 * portraitBias());
            vec3 dir = normalize(vec3(p - vEye.xy, -EYE_D));
            float spread = pixelSize() * 3.1 / EYE_D;
            vec2 start = vec2(9.0);

            // Outside this outline there is nothing to look for.
            float k = (TIP_Y + 0.10 - p.y) / HEIGHT;
            float outline = 0.045 + 0.13 * k + 0.13 * k * k * k * k + 0.12 * abs(vEye.x) + 0.08 * gPull.y;
            float pool = dir.y < -1e-3 ? (FOOT_Y - vEye.y) / dir.y : 9.0;
            float a = dot(dir.xz, dir.xz);
            float b = dot(vEye.xz, dir.xz);
            float reach = 0.365 + 0.080 * gPull.y;
            float disc = b * b - a * (dot(vEye.xz, vEye.xz) - reach * reach);
            if (k > 0.05 && k < 1.35 && abs(p.x) < outline && disc > 0.0) {
                float first = (-b - sqrt(disc)) / a;
                float last = min((-b + sqrt(disc)) / a, pool);
                if (dir.y > 1e-3) last = min(last, (TIP_Y - vEye.y) / dir.y + 0.02);
                if (dir.y < -1e-3) first = max(first, (TIP_Y - vEye.y) / dir.y - 0.02);
                start.x = coneStart(vEye, dir, first, last, 0.0, spread);
            }
            if (pool < 9.0) {
                vec3 T = vEye + dir * pool;
                float r = length(T.xz);
                // The liquid thins out to nothing here, too thin for the cone to notice.
                if (r < 0.330) start.x = min(start.x, pool - 0.03);
                // The same search for the picture of the spire in the pool. Ripples widen the cone.
                if (r < 0.450) start.y = coneStart(T, vec3(dir.x, -dir.y, dir.z), 0.0, 0.9, spread * pool, spread + 0.08 * exp(-r * 4.2));
            }

            vec3 drift = vec3(t * 0.02, -t * 0.035, t * 0.05);
            float smoke = noise3(vec3(p * 2.4 + drift.xy, drift.z)) * 0.60;
            vec2 bent = p + 0.10 * smoke;
            smoke += noise3(vec3(bent * 5.3 - vec2(t * 0.03, t * 0.05), 7.0 + t * 0.06)) * 0.30 + noise3(vec3(bent * 11.0 + drift.xy, 19.0 - t * 0.07)) * 0.10;
            // Relative to the eye's distance, where 16 bits are still fine enough.
            fragColor = vec4(start - 2.7, smoke, 1.0);
        }
    """))

    /**
     * Lodestone Spire
     * Ferrofluid climbing a hidden iron screw. The thread is measured by arc length, so spikes keep
     * an even spacing while they march uphill, swell as the field passes and melt back into the
     * liquid. Everything you see of it is reflection, and edges are blended by exact coverage.
     */
    val LODESTONE_SPIRE_FRAG = composeSpire("""
        uniform highp sampler2D uSoft;
        uniform highp sampler2D uBake;

        // The studio in direction R. blur = how many texels of the chrome ball one pixel covers.
        vec3 studio(vec3 R, float blur) {
            vec3 lights = textureLod(uBake, R.xy * inversesqrt(8.0 * max(1.0 + R.z, 1e-3)) + 0.5, log2(max(blur, 1.0))).rgb * 8.0;
            vec3 two = mix(uPrimary, uSecondary, smoothstep(-0.4, 0.4, R.x));
            vec3 deep = two * sqrt(two);
            // The lit haze behind, and the bright pool below.
            float rear = 1.0 - smoothstep(-0.90, 0.0, R.z);
            float down = 1.0 - smoothstep(-0.9, -0.1, R.y);
            return uPrimary * lights.r + uSecondary * lights.g + mix(uAccent, vec3(1.0), 0.4) * lights.b
                + deep * (rear * 0.62 * smoothstep(-0.7, 0.2, R.y) + down * 0.30) + two * 0.13;
        }

        // Goes on from a safe start to the liquid. Returns the distance, or -1 for a miss. brush = the closest
        // miss on the way: how close, and where.
        float march(vec3 o, vec3 d, float s, float end, float px, out vec2 brush) {
            brush = vec2(1.0, s);
            // Past this point the ray only gets away from the spire.
            float a = dot(d.xz, d.xz);
            float mid = -dot(o.xz, d.xz) / a;
            float leave = mid + (0.12 + 1.1 * abs(d.y)) * length(o.xz + d.xz * mid);
            // No spike reaches further out than this.
            float reach = 0.060 + 0.070 * gPull.y;
            float s0 = s - 2.0;
            float s1 = s - 1.0;
            float d0 = 2.0;
            float d1 = 1.0;
            float lastGap = 1.0;
            // The first point found below the skin: x = distance, y = depth.
            vec2 under = vec2(0.0);
            for (int i = 0; i < 16; i++) {
                if (s > end) return -1.0;
                vec2 room = clearance(o + d * s);
                float next;
                if (room.y < 0.0) {
                    // Stepped through the skin: close in on it from both sides.
                    next = mix(s1, s, lastGap / (lastGap - room.y));
                    if (under.y < 0.0) return next;
                    under = vec2(s, room.y);
                } else {
                    if (under.y < 0.0) return mix(s, under.x, room.y / (room.y - under.y));
                    if (room.x < px * 0.1) return s;
                    if (i > 1 && room.x > d1 && d1 <= d0 && d1 < brush.x) {
                        // Three samples around the closest point give its place.
                        float in1 = (d0 - d1) / (s1 - s0);
                        float out1 = (room.x - d1) / (s - s1);
                        brush = vec2(d1, 0.5 * (s0 + s1) + 0.5 * (s - s0) * in1 / max(in1 + out1, 1e-6));
                    }
                    if (s > leave && room.y > reach) return -1.0;
                    // Close to the skin: go where the last step says it is met.
                    float ahead = room.x * 1.5;
                    if (ahead < px * 9.0) ahead = clamp(room.x * (s - s1) / max(d1 - room.x, 1e-6), ahead, px * 9.0);
                    next = s + ahead;
                    s0 = s1;
                    d0 = d1;
                    s1 = s;
                    d1 = room.x;
                    lastGap = room.y;
                }
                s = next;
            }
            return -1.0;
        }

        // Mirror-black liquid at P, seen along d. off = how far P lies off the skin.
        vec3 mirrorBlack(vec3 P, vec3 d, float px, out float off) {
            Skin a = skinAt(P);
            float rho = max(a.rho, 1e-4);
            float k = clamp((TIP_Y - a.y) / HEIGHT, 1e-3, 1.3);
            float k3 = k * k * k;
            float root = sqrt(k);

            // Slopes of every part of the shape, by formula.
            float e = sqrt(4.0 * a.q * a.q + 7.0 * a.v * a.v + 0.0035);
            float s = max(1.0 - e, 0.0);
            float lift = s * s * (0.70 + 0.30 * s);
            float slope = a.spike * s * (1.40 + 0.90 * s);
            float qe = 4.0 * a.q / e;
            float ve = 7.0 * a.v / e;
            float c = 1.0 - 4.0 * a.v * a.v;
            float byV = -slope * ve - 16.0 * a.ridge * c * a.v;
            float kc3 = a.kc * a.kc * a.kc;
            float cells = (0.018 + 0.028 * a.kc + 0.128 * kc3 * a.kc) / GAP;
            float bumps = a.ridge * c * c + a.spike * lift;
            float tip = clamp((TIP_Y - a.y) / 0.12, 0.02, 1.0);
            float byY = (0.013 / root + 0.028 + 0.512 * k3) / HEIGHT - byV / TURN + bumps * 6.0 * (1.0 - tip) / (tip * (3.0 - 2.0 * tip) * 0.12);
            float byAngle = byV / TAU + slope * qe * cells;
            float lean = 0.95 - 0.73 * a.k;
            float bent = 1.0 - 0.716 * (a.rho - 0.012 - 0.044 * a.k - 0.128 * a.k * a.k * a.k * a.k)
                - lean * (0.044 + 0.512 * a.k * a.k * a.k) / HEIGHT;
            float w = max(P.y - FOOT_Y, 1e-5) / SKIRT_H;
            float rise = a.rho - 0.026 * root - 0.028 * k - 0.128 * k3 * k - bumps;
            float skirt = max(1.0 - sqrt(w), 0.0);
            vec3 grad = vec3(P.x, 0.0, P.z) / rho * (1.0 - byY * lean) + vec3(-P.z, 0.0, P.x) * (byAngle / (rho * rho));
            grad.y = byY * bent + (rise < SKIRT_R ? skirt * inversesqrt(w) * SKIRT_R / SKIRT_H : 0.0);
            float len = max(length(grad), 1e-4);
            vec3 n = grad / len;
            off = (rise - SKIRT_R * skirt * skirt) / len;
            // An edge that turns away from the eye mirrors whatever is straight behind it.
            n = normalize(n - d * max(dot(n, d), 0.0));
            float cosV = max(-dot(n, d), 0.0);

            // Curvature: how far one pixel smears its reflection.
            float g2 = a.spike * (s > 0.0 ? 1.40 + 1.80 * s : 0.0);
            float qx = cells / rho;
            float along = qx * qx;
            float across = 1.0 / (TURN * TURN);
            float bend = (slope / e * ((4.0 - qe * qe) * along + (7.0 - ve * ve) * across) + 16.0 * a.ridge * abs(c - 8.0 * a.v * a.v) * across) / len
                + g2 * (qe * qe * along + ve * ve * across) / (len * len * len) + 1.0 / rho;
            vec3 R = reflect(d, n) + vec3(P.x * 0.55, P.y * 0.22, 0.0);
            R.xy += uParallax * vec2(0.30, 0.20);

            float foot = 1.0 - smoothstep(FOOT_Y, FOOT_Y + 0.060, P.y);
            // A pixel on a thin spike sees it from many angles, so its rim shines less.
            float f = 0.120 + 0.880 * grazing(sqrt(min(cosV * cosV + 0.75 * bend * px, 1.0)), 5.0) + 0.22 * foot;
            float ao = 0.42 + 0.58 * smoothstep(0.0, 0.45, lift);
            ao *= 0.50 + 0.50 * smoothstep(FOOT_Y, FOOT_Y + 0.22, P.y);
            ao = mix(ao, 0.34, foot);
            vec3 light = studio(normalize(R), bend * px * mix(80.0, 300.0, lift * lift)) * f * ao * 1.25;
            // Oily sheen where the film thins at the tips.
            light += mix(uPrimary, uSecondary, 0.5 + 0.5 * sin(P.y * 24.0 + cosV * 5.0)) * 0.055 * lift * cosV;
            return light;
        }

        // The skirt dissolves into the pool over its last few thousandths.
        float aboveFoot(float y) {
            return smoothstep(FOOT_Y + 0.001, FOOT_Y + 0.012, y);
        }

        // What the ray meets, with an edge that only just missed the pixel laid over it by coverage.
        vec3 spire(vec3 behind, vec3 o, vec3 d, vec3 P, vec2 brush, float px, float solid) {
            float off;
            vec3 col = behind;
            if (solid > 0.0) col = mix(col, mirrorBlack(P, d, px, off), solid);
            if (brush.x < px * 3.0) {
                vec3 E = o + d * brush.y;
                vec3 edge = mirrorBlack(E, d, px, off);
                col = mix(col, edge, sat(1.0 - off / px) * aboveFoot(E.y));
            }
            return col;
        }

        // One highlight around the rim of the dish.
        float glint(float angle, float tight) {
            return pow(sat(0.5 + 0.5 * cos(angle)), tight);
        }

        void main() {
            feelTouch();
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            float px = pixelSize();
            vec2 p = pBase - vec2(0.0, 0.050 * portraitBias());
            vec3 dir = normalize(vec3(p - vEye.xy, -EYE_D));
            vec4 start = texelFetch(uSoft, ivec2(vUv * vec2(textureSize(uSoft, 0))), 0);

            float pool = dir.y < -1e-3 ? (FOOT_Y - vEye.y) / dir.y : 1e3;
            float s = -1.0;
            vec2 brush = vec2(1.0, 0.0);
            if (start.x < 3.0) s = march(vEye, dir, start.x + 2.698, min(pool, 3.4), px, brush);
            vec3 P = vEye + dir * s;
            float skin = s > 0.0 ? aboveFoot(P.y) : 0.0;

            vec3 col = vec3(0.0);
            vec3 T = vEye + dir * pool;
            float board = pool < 1e3 ? smoothstep(-1.15, -0.85, T.z) : 0.0;
            vec3 lampMix = mix(uPrimary, uSecondary, smoothstep(-0.42, 0.42, p.x + vTurn.w));
            if (skin < 1.0 && board < 1.0) {
                // Backlit haze: one coloured lamp on each side, and one hides directly behind the spire.
                vec2 g = vec2(p.x * 1.25, p.y + 0.10);
                float glow = exp(-dot(g, g) * 2.4);
                vec3 deepMix = lampMix * sqrt(lampMix);
                col = uBg * 0.7 + deepMix * glow * (0.13 + 0.42 * texture(uSoft, vUv).b) + lampMix * 0.020 * glow;
                col += (deepMix * 0.75 + lampMix * 0.25) * 0.32 * exp(-(p.x * p.x * 8.0 + (p.y + 0.02) * (p.y + 0.02) * 4.6));

                // Iron filings tracing the spire's dipole field.
                vec2 u = p - vec2(0.0, -0.06);
                float r2 = dot(u, u) + 1e-4;
                float ax = max(abs(u.x), 1e-3);
                float lc = log(r2 * r2 * r2 / (ax * ax * ax * ax)) * 1.25;
                vec2 gl = 2.5 * vec2(3.0 * abs(u.x) / r2 - 2.0 / ax, 3.0 * u.y / r2);
                float lane = floor(lc);
                float dl = abs(lc - lane - 0.5) * inversesqrt(max(dot(gl, gl), 1e-6));
                float wide = px * 1.2 + 0.0012;
                if (dl < wide) {
                    // 160 texels to a radian; the strings drift slowly along their lines.
                    float along = atan(u.y, ax) * 0.3125 - fract(t * 0.00171875);
                    float grit = textureLod(uBake, vec2(along, (lane * 23.0 + 0.5) / 64.0), clamp(0.5 * log2(px * px * 25600.0 / r2), 0.0, 3.0)).a;
                    float filing = (1.0 - smoothstep(0.0, wide, dl)) * grit;
                    col += (lampMix * 0.55 + uAccent * 0.45) * filing * 0.42 * exp(-r2 * 2.2) * smoothstep(0.02, 0.12, ax);
                }
            }
            if (skin < 1.0 && board > 0.0) {
                float r = length(T.xz);
                // Ripples run out from the foot of the spire.
                float wave = sin(r * 74.0 - t * 2.1) * 0.036 * exp(-r * 4.2);
                vec3 n = normalize(vec3(-T.x / max(r, 0.05) * wave, 1.0, -T.z / max(r, 0.05) * wave));
                vec3 R = reflect(dir, n);
                float hx = T.x + R.x * 1.1;
                vec3 lamps = mix(uPrimary, uSecondary, smoothstep(-0.42, 0.42, hx));
                vec3 room = lamps * sqrt(lamps) * 0.85 * exp(-hx * hx * 3.0) + lamps * 0.05;
                vec3 floorC = uBg * 0.45 + room * 0.16 * exp(-r * 1.3);
                floorC *= 0.35 + 0.65 * smoothstep(0.44, 0.60, r);
                float dish = sat((0.440 - r) / (px * 2.0) + 0.5);
                if (dish > 0.0) {
                    vec3 seen = room;
                    if (start.y < 3.0 || skin > 0.0) {
                        vec3 o = (skin > 0.0 ? P : T) + R * 0.006 + vec3(0.0, 0.0015, 0.0);
                        vec2 brush2;
                        float s2 = march(o, R, skin > 0.0 ? 0.0 : max(start.y + 2.690, 0.0), 0.9, px * 1.3, brush2);
                        float off;
                        if (s2 > 0.0) seen = mix(seen, mirrorBlack(o + R * s2, R, px * 1.3, off), 0.9);
                    }
                    float f = 0.06 + 0.94 * grazing(max(-dot(n, dir), 0.0), 5.0);
                    vec3 ink = uBg * 0.25 + seen * (0.30 + f);
                    floorC = mix(floorC, ink * (0.40 + 0.60 * smoothstep(0.28, 0.38, r)), dish);
                }
                // Polished rim of the dish.
                float rim = abs(r - 0.440);
                if (rim < 0.0046 + px * 1.5) {
                    float az = atan(T.x, T.z);
                    float sway = uParallax.x * 0.7;
                    float shine = 0.050 + 1.25 * glint(az + 1.05 - sway, 22.0) + 1.05 * glint(az - 1.30 - sway, 26.0)
                        + 0.45 * glint(az - 2.7, 12.0) + 0.30 * glint(az + 0.10, 60.0);
                    vec3 rimC = mix(lampMix, uAccent, 0.45) * shine;
                    floorC = mix(floorC, rimC, 1.0 - smoothstep(0.0030, 0.0046 + px * 1.5, rim));
                }
                col = mix(col, floorC, board);
            }
            col = spire(col, vEye, dir, P, brush, px, skin);

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.12;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
