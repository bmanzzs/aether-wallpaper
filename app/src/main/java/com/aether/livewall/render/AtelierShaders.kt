package com.aether.livewall.render

/**
 * The Kinetic Atelier: three silent kinetic sculptures, each in a material that has no
 * business moving the way it does. Built for OpenGL ES 3.0 on [AetherShaders.COMMON_HEADER],
 * so every palette, offset, zoom, parallax, ripple, intensity, dim and vignette control works.
 *
 * 1. Paper Bellows: a finite sheet of Miura-ori folded paper, ray-traced under a desk lamp.
 *    Its rigid-origami kinematics are exact, so as it breathes the whole sheet contracts in
 *    both directions at once.
 * 2. Silk Spindle: two families of perfectly straight threads strung between brass hoops; as the
 *    hoops counter-rotate the lattice splits into two nested ruled hyperboloids and back again.
 * 3. Brass Choir: a ray-traced field of polished brass beads on hairline wires. Each bead only
 *    rises and falls, yet together they sing swells, spirals, crossing tides and unison.
 */
object AtelierShaders {

    private val ATELIER_HELPERS = """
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

        // Period-2 triangle wave in [0, 1]: 0 at even v, 1 at odd v.
        float tri(float v) {
            return abs(mod(v + 1.0, 2.0) - 1.0);
        }
    """.trimIndent()

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + ATELIER_HELPERS + "\n" + body.trimIndent()

    /**
     * 1. Paper Bellows
     * Exact Miura-ori kinematics: parallelogram facets with a 65 degree sector angle stay rigid
     * while the fold elevation breathes, so the finite sheet gathers toward its centre in both
     * directions (negative Poisson ratio) and spreads out again. Rays walk the planar facets
     * exactly (clipped to the sheet's footprint), creases are rounded by box-filtering the facet
     * slopes over a ray-differential pixel footprint, shadows walk the ridge and kink events of
     * the lamp ray with a soft penumbra, shadowed facets glow with light leaking through the paper,
     * and the cut edge nearest the camera opens onto the lit pleat tunnels beneath the sheet.
     */
    val PAPER_BELLOWS_FRAG = compose("""
        const float MIURA_COS_GAMMA = 0.4226183;
        const float CELL = 0.097;
        const float SHEET_U = 6.0;
        const float SHEET_V = 10.0;
        const float OPEN_AREA = 0.7693;
        const mat2 SHEET_ROT = mat2(0.98877, -0.14944, 0.14944, 0.98877);

        // Folded cell for fold elevation psi: x = pleat half-width W, y = pleat height H,
        // z = in-plane zigzag offset D, w = zigzag half-period M. Facet edges keep unit length.
        vec4 miuraDims(float psi) {
            float w = cos(psi);
            float h = sin(psi);
            float d = MIURA_COS_GAMMA / max(w, 0.05);
            float m = sqrt(max(1.0 - d * d, 0.002));
            return vec4(w, h, d, m);
        }

        // Sheet coordinates of a table point: u counts pleat half-widths across the sheet,
        // v zigzag half-periods along it. Ridges sit on odd u, valleys on even u.
        vec2 sheetUV(vec2 wp, vec4 m, float cell) {
            vec2 q = (SHEET_ROT * wp) / cell;
            float v = q.y / m.w;
            return vec2((q.x - m.z * (tri(v) - 0.5)) / m.x, v);
        }

        // Height of the folded sheet above the table; zero off the sheet, where the table shows.
        float paperHeight(vec2 wp, vec4 m, float cell, float amp) {
            vec2 s = sheetUV(wp, m, cell);
            return amp * tri(s.x) * step(abs(s.x), SHEET_U) * step(abs(s.y), SHEET_V);
        }

        // Exact soft shadow across the folded sheet. Along the lamp ray the gap between ray and
        // paper is piecewise linear, so its minimum sits on a ridge crossing or a zigzag kink:
        // walk those events in order instead of sampling, which keeps every shadow edge smooth.
        float sheetShadow(vec3 P, vec3 L, vec4 m, float cell, float amp, float hMax) {
            vec2 q0 = (SHEET_ROT * P.xy) / cell;
            vec2 qd = (SHEET_ROT * L.xy) / cell;
            float v0 = q0.y / m.w;
            float vd = qd.y / m.w;
            float tMax = (hMax - P.z) / max(L.z, 0.02);
            // Most desk rays never intersect the paper's footprint.
            vec2 qEnd = q0 + qd * tMax;
            vec2 extent = vec2(SHEET_U * m.x + 0.5 * m.z, SHEET_V * m.w);
            if (any(greaterThan(min(q0, qEnd), extent)) || any(lessThan(max(q0, qEnd), -extent))) return 1.0;
            float sh = 1.0;
            float t = 0.0;
            for (int i = 0; i < 10; i++) {
                if (t >= tMax || sh <= 0.0) break;
                float v = v0 + vd * t;
                float slopeSign = mod(v + (vd >= 0.0 ? 1e-4 : -1e-4), 2.0) < 1.0 ? 1.0 : -1.0;
                float u = (q0.x + qd.x * t - m.z * (tri(v) - 0.5)) / m.x;
                float ud = (qd.x - m.z * slopeSign * vd) / m.x;
                float tv = abs(vd) > 1e-6 ? ((vd > 0.0 ? floor(v) + 1.0 : ceil(v) - 1.0) - v) / vd : 1e6;
                float uTarget;
                if (ud > 0.0) {
                    uTarget = 2.0 * floor((u + 1.0) * 0.5) + 1.0;
                    if (uTarget <= u + 1e-5) uTarget += 2.0;
                } else {
                    uTarget = 2.0 * ceil((u - 1.0) * 0.5) - 1.0;
                    if (uTarget >= u - 1e-5) uTarget -= 2.0;
                }
                float tu = abs(ud) > 1e-6 ? (uTarget - u) / ud : 1e6;
                t += min(min(tv, tu), tMax - t) + 1e-5;
                vec3 ps = P + L * t;
                float gap = ps.z - paperHeight(ps.xy, m, cell, amp);
                if (t > 2e-5) sh = min(sh, clamp(0.5 + 6.0 * gap / t, 0.0, 1.0));
            }
            return sh * sh * (3.0 - 2.0 * sh);
        }

        // Exact first hit on the folded sheet. Every facet is a plane, so inside one the hit is
        // solved directly; otherwise the ray steps to that facet's border and carries on. Only
        // facets turned toward the eye can be hit, so skimmed crests never leave phantom slivers.
        // Returns (t, slope sign across u, slope sign across v); t < 0 means it reached the desk.
        vec3 sheetHit(vec3 ro, vec3 rd, float tStart, float tEnd, vec4 m, float cell, float amp) {
            vec2 q0 = (SHEET_ROT * ro.xy) / cell;
            vec2 qd = (SHEET_ROT * rd.xy) / cell;
            float vd = qd.y / m.w;
            float vNudge = vd >= 0.0 ? 1e-5 : -1e-5;
            float t = tStart;
            vec3 last = vec3(-1.0, 1.0, 1.0);
            for (int i = 0; i < 16; i++) {
                vec2 q = q0 + qd * t;
                float v = q.y / m.w;
                float sv = mod(v + vNudge + 1.0, 2.0) < 1.0 ? -1.0 : 1.0;
                float u = (q.x - m.z * (tri(v) - 0.5)) / m.x;
                float ud = (qd.x - m.z * sv * vd) / m.x;
                float uN = u + (ud >= 0.0 ? 1e-5 : -1e-5);
                float su = mod(uN + 1.0, 2.0) < 1.0 ? -1.0 : 1.0;
                bool inside = abs(uN) < SHEET_U && abs(v + vNudge) < SHEET_V;
                float gap = ro.z + rd.z * t - (inside ? amp * tri(u) : 0.0);
                float rate = rd.z - (inside ? amp * su * ud : 0.0);
                float tv = abs(vd) > 1e-7 ? ((vd > 0.0 ? floor(v) + 1.0 : ceil(v) - 1.0) - v) / vd : 1e9;
                float tu = abs(ud) > 1e-7 ? ((ud > 0.0 ? floor(u) + 1.0 : ceil(u) - 1.0) - u) / ud : 1e9;
                float tb = min(tv, tu);
                if (rate < 0.0 && gap <= -rate * tb) {
                    if (!inside) return vec3(-1.0, 1.0, 1.0);
                    return vec3(t + max(gap, 0.0) / -rate, su, sv);
                }
                last = vec3(t, su, sv);
                t += tb + 1e-5;
                if (t >= tEnd) return vec3(-1.0, 1.0, 1.0);
            }
            // Out of steps while grazing the far folds: settle where the walk stopped.
            return last;
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            vec2 par = uParallax;
            float px = pixelSize();
            float lift = 0.04 * portraitBias();
            vec2 uv = pBase + vec2(0.0, lift);

            // One slow breath every 28 s, eased so the sheet rests folded and rests open.
            float breath = 0.5 + 0.5 * cos((t + 1.0) * TAU / 28.0);
            breath = breath * breath * (3.0 - 2.0 * breath);
            vec4 m = miuraDims(mix(0.50, 0.98, breath));
            // Rigid kinematics up to one gentle overall scale, so the folded sheet keeps presence.
            float cell = CELL * pow(OPEN_AREA / (m.x * m.w), 0.25);

            // Camera looks down onto the desk; tilt orbits it a little.
            float camEl = 0.82 + par.y * 0.10;
            float camAz = par.x * 0.22 + 0.035 * sin(t * 0.05);
            vec3 target = vec3(0.0, 0.06, 0.0);
            float dist = 1.95;
            vec3 ro = target + dist * vec3(sin(camAz) * cos(camEl), -cos(camAz) * cos(camEl), sin(camEl));
            vec3 fwd = normalize(target - ro);
            vec3 right = normalize(cross(fwd, vec3(0.0, 0.0, 1.0)));
            vec3 up = cross(right, fwd);
            float focal = 1.55;
            vec3 rd = normalize(fwd * focal + right * uv.x + up * uv.y);
            rd.z = min(rd.z, -0.002);

            // Pressing the sheet sends a ring of deeper folds across it.
            vec2 tableP = ro.xy + rd.xy * (-ro.z / rd.z);
            float press = 0.0;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 r = uRipples[i];
                float age = r.z;
                if (r.w <= 0.001 || age < 0.0 || age > 2.2) continue;
                vec2 tuv = (r.xy - uOffset) / max(uZoom, 0.35) + vec2(0.0, lift);
                vec3 trd = normalize(fwd * focal + right * tuv.x + up * tuv.y);
                vec2 touchP = ro.xy + trd.xy * (-ro.z / min(trd.z, -0.002));
                float front = length(tableP - touchP) - age * 0.50;
                press += sin(front * 24.0) * exp(-abs(front) * 6.0) * (1.0 - age / 2.2) * r.w * 0.45;
            }
            press = clamp(press, -0.6, 0.8);

            float amp = cell * m.y * (1.0 + press);
            // The lid sits a hair above the crests, with headroom for imprecise mobile division.
            float hMax = amp * 1.004 + 1e-4;
            float tTop = (hMax - ro.z) / rd.z;
            float tBot = -ro.z / rd.z;

            // Clip the walk to the sheet's footprint: a box in folded sheet space.
            vec2 qo = (SHEET_ROT * ro.xy) / cell;
            vec2 qd = (SHEET_ROT * rd.xy) / cell;
            vec2 halfBox = vec2(SHEET_U * m.x + 0.5 * m.z, SHEET_V * m.w);
            vec2 inv = 1.0 / vec2(abs(qd.x) > 1e-6 ? qd.x : 1e-6, abs(qd.y) > 1e-6 ? qd.y : 1e-6);
            vec2 tA = (-halfBox - qo) * inv;
            vec2 tB = (halfBox - qo) * inv;
            vec2 tNear = min(tA, tB);
            vec2 tFar = max(tA, tB);
            float tSide = max(tNear.x, tNear.y);
            float tEnter = max(tTop, tSide);
            float tExit = min(tBot, min(tFar.x, tFar.y));

            float tHit = tBot;
            float edgeFace = 0.0;
            vec2 hitSlope = vec2(1.0);
            if (tEnter < tExit) {
                float tc = tEnter + 1e-4;
                vec3 pc = ro + rd * tc;
                float gap = pc.z - paperHeight(pc.xy, m, cell, amp);
                if (tSide > tTop && gap < 0.0) {
                    // Entered through the cut edge beneath the paper: we look into the pleats.
                    // A ray through the lid can never start inside the paper, so only side entries
                    // qualify; rounding near a crest can no longer pepper the ridges with tunnels.
                    tHit = tc;
                    edgeFace = 1.0;
                } else {
                    vec3 hit = sheetHit(ro, rd, tc, tExit, m, cell, amp);
                    if (hit.x > 0.0) {
                        tHit = hit.x;
                        hitSlope = hit.yz;
                    }
                }
            }
            vec3 P = ro + rd * tHit;
            // Settle paper hits exactly onto their facet, so the shadow walk can trust events right
            // at the crest and no lit sliver trails a ridge.
            if (edgeFace < 0.5 && tHit < tBot) P.z = paperHeight(P.xy, m, cell, amp);

            // Facet frame at the hit. Pixel footprints come from exact ray differentials on the
            // facet plane rather than fwidth: mobile GPUs take coarse 2x2 derivatives, which would
            // stitch the creases with alternating widths.
            vec2 s = sheetUV(P.xy, m, cell);
            float u = s.x;
            float v = s.y;
            float pw = tHit * px / focal;
            // Signed distance to the sheet outline in world units, positive on the paper.
            float dEdge = min((SHEET_U - abs(u)) * m.x, (SHEET_V - abs(v)) * m.w) * cell;
            float onPaper = smoothstep(-0.7, 0.7, dEdge / max(pw, 1e-5));

            // Warm desk lamp low on the left, raking across the pleats; tilt swings it round the
            // sheet on a fixed radius, so the light sweeps the folds without flaring.
            float lampAz = 2.82 - par.x * 0.35 + 0.08 * sin(t * 0.041);
            vec3 lampP = vec3(1.12 * cos(lampAz), 1.12 * sin(lampAz), 0.50 + par.y * 0.10 + 0.04 * sin(t * 0.029));
            vec3 Lv = lampP - P;
            float lampD = length(Lv);
            vec3 L = Lv / lampD;
            float cone = smoothstep(0.62, 0.95, dot(-L, normalize(vec3(0.10, 0.0, 0.0) - lampP)));
            float fall = 2.0 / (1.0 + lampD * lampD * 0.9);
            vec3 lampCol = mix(uPrimary, vec3(1.0, 0.95, 0.88), 0.35);
            vec3 key = lampCol * fall * (0.10 + 0.90 * cone);

            float shadow = sheetShadow(P, L, m, cell, amp, hMax);

            vec3 amb = uBg * 1.1 + vec3(0.040, 0.038, 0.036);
            vec3 tableCol = vec3(0.0);
            if (onPaper < 1.0 && edgeFace < 0.5) {
                // Dark desk with a faint grain, lit by the same lamp and carrying the sheet's shadow.
                float grain = noise(P.xy * vec2(2.5, 30.0) + 3.0) * 0.6 + noise(P.xy * 9.0) * 0.4;
                vec3 tableAlb = uBg * 0.8 + vec3(0.075, 0.060, 0.050) * (0.8 + 0.4 * grain);
                tableCol = tableAlb * (key * max(L.z, 0.0) * shadow * 1.4 + amb * 1.2);
                if (onPaper <= 0.0) {
                    tableCol = mix(tableCol, uBg * 0.30, smoothstep(2.9, 5.0, tHit));
                    tableCol += applyTouchRipples(sp) * 0.15;
                    fragColor = vec4(finalizeColor(tableCol, pBase), 1.0);
                    return;
                }
            }

            float su0 = hitSlope.x;
            float sv0 = hitSlope.y;
            vec2 g0 = (vec2(su0 / m.x, -su0 * sv0 * m.z / (m.x * m.w)) * (m.y * (1.0 + press))) * SHEET_ROT;
            vec3 n0 = normalize(vec3(-g0, 1.0));
            float rayLen = length(fwd * focal + right * uv.x + up * uv.y);
            vec3 dRx = (right - rd * dot(rd, right)) * (px / rayLen);
            vec3 dRy = (up - rd * dot(rd, up)) * (px / rayLen);
            float rn = min(dot(rd, n0), -0.12);
            vec3 dPx = tHit * (dRx - rd * (dot(dRx, n0) / rn));
            vec3 dPy = tHit * (dRy - rd * (dot(dRy, n0) / rn));
            vec2 dqx = (SHEET_ROT * dPx.xy) / cell;
            vec2 dqy = (SHEET_ROT * dPy.xy) / cell;
            float dvx = dqx.y / m.w;
            float dvy = dqy.y / m.w;
            float dux = (dqx.x - m.z * sv0 * dvx) / m.x;
            float duy = (dqy.x - m.z * sv0 * dvy) / m.x;
            float fu = min(abs(dux) + abs(duy), 3.0 * pw / (m.x * cell));
            float fv = min(abs(dvx) + abs(dvy), 3.0 * pw / (m.w * cell));
            // Rounded creases: facet slopes box-filtered over the pixel footprint.
            float wu = max(fu * 1.3, 0.07);
            float wv = max(fv * 1.3, 0.07);
            float s1 = (tri(u + 0.5 * wu) - tri(u - 0.5 * wu)) / wu;
            float s2 = (tri(v + 0.5 * wv) - tri(v - 0.5 * wv)) / wv;
            vec2 g = (vec2(s1 / m.x, -s1 * s2 * m.z / (m.x * m.w)) * (m.y * (1.0 + press))) * SHEET_ROT;
            vec3 n = normalize(vec3(-g, 1.0));
            vec3 nOpp = normalize(vec3(g, 1.0));

            vec3 V = -rd;
            float ndl = dot(n, L);
            float diff = max(ndl, 0.0);
            float zN = clamp(P.z / max(amp, 1e-4), 0.0, 1.0);
            float ao = mix(0.36, 1.0, sqrt(zN));
            float bounce = max(dot(nOpp, L), 0.0) * (1.0 - zN) * (1.0 - diff) * 0.28;
            // Washi fibres live in unfolded paper coordinates, so they ride the folds; backlit
            // facets show them most.
            vec2 sheetUv = vec2(u, v);
            float fibre = noise(sheetUv * 3.1) * 0.5 + noise(sheetUv * vec2(13.0, 11.0) + 7.0) * 0.3
                + noise(sheetUv * vec2(41.0, 4.0) + 3.0) * 0.2;
            float trans = max(-ndl, 0.0) * 0.22 * (0.70 + 0.60 * fibre);
            float sheen = pow(max(dot(n, normalize(L + V)), 0.0), 20.0) * 0.05;
            float fillN = clamp(dot(n, normalize(vec3(0.70, -0.45, 0.55))) * 0.5 + 0.5, 0.0, 1.0);

            vec3 paper = mix(vec3(0.94, 0.92, 0.88), uAccent, 0.15) * (0.95 + 0.06 * fibre);
            vec3 fillCol = mix(vec3(dot(uSecondary, vec3(0.3333))), uSecondary, 0.75) * 0.10;
            vec3 paperCol = paper * (key * (diff * shadow + bounce + trans) + fillCol * fillN * ao + amb * ao);
            paperCol += key * sheen * shadow;

            // The cut edge: lamp light glows through the paper into the pleat tunnels.
            float canopy = max(amp * tri(u), 1e-4);
            float depthFrac = clamp(P.z / canopy, 0.0, 1.0);
            vec3 tunnelCol = paper * (key * 0.10 * (0.25 + 0.75 * depthFrac) * (0.8 + 0.4 * fibre) + amb * 0.5);

            vec3 col = mix(tableCol, paperCol, onPaper);
            col = mix(col, tunnelCol, edgeFace);
            // Atmospheric falloff into the dark far side of the desk.
            col = mix(col, uBg * 0.30, smoothstep(2.9, 5.0, tHit));

            col += applyTouchRipples(sp) * 0.15;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 2. Silk Spindle
     * Each thread family is an exact ray/quadric hit on its ruled hyperboloid; the thread index
     * comes from inverting the ruling, so every thread stays a perfectly straight line. Threads
     * are box-filtered with screen derivatives and lit with a Kajiya-Kay sheen, every twelfth
     * thread is gilded, the brass hoops are thin tori found by closest approach to the ray, and
     * the floor carries the lattice's own shadow, crisp near the base and soft farther up.
     */
    val SILK_SPINDLE_FRAG = compose("""
        const float THREADS = 84.0;
        const float RING_R = 0.60;
        const float HALF_H = 1.12;
        const float FLOOR_Y = -1.17;
        const float TUBE = 0.012;

        // Ray vs ruled hyperboloid joining (RING_R, +h, 0) to (RING_R cos tw, -h, RING_R sin tw).
        // Returns the two ray distances (near, far); negative when missing.
        vec2 spindleHits(vec3 ro, vec3 rd, float tw) {
            float dx = RING_R * cos(tw) - RING_R;
            float dz = RING_R * sin(tw);
            float e = dx * dx + dz * dz;
            float s0 = (HALF_H - ro.y) / (2.0 * HALF_H);
            float s1 = -rd.y / (2.0 * HALF_H);
            float a2 = rd.x * rd.x + rd.z * rd.z - e * s1 * s1;
            float a1 = 2.0 * (ro.x * rd.x + ro.z * rd.z) - (2.0 * RING_R * dx * s1 + 2.0 * e * s0 * s1);
            float a0 = ro.x * ro.x + ro.z * ro.z - (RING_R * RING_R + 2.0 * RING_R * dx * s0 + e * s0 * s0);
            float disc = a1 * a1 - 4.0 * a2 * a0;
            if (disc <= 0.0) return vec2(-1.0);
            float sq = sqrt(disc);
            float qq = -0.5 * (a1 + (a1 >= 0.0 ? sq : -sq));
            float t1 = qq / a2;
            float t2 = a0 / qq;
            return vec2(min(t1, t2), max(t1, t2));
        }

        float spindleBeta(float s, float tw) {
            return atan(s * RING_R * sin(tw), RING_R + s * (RING_R * cos(tw) - RING_R));
        }

        // Box-filtered coverage of unit-spaced threads of half-width w at parameter v.
        float threadCoverage(float v, float fw, float w) {
            float d = abs(fract(v + 0.5) - 0.5);
            float lo = max(d - 0.5 * fw, -w);
            float hi = min(d + 0.5 * fw, w);
            float c = max(hi - lo, 0.0) / max(fw, 1e-4);
            return mix(c, 2.0 * w, smoothstep(0.45, 1.1, fw));
        }

        // Warm-to-cool sweep around the hoop; every twelfth thread is gilded.
        vec3 threadTint(float idx, float family) {
            float g = fract(idx / THREADS + family * 0.5);
            float sweep = 0.5 + 0.5 * cos(g * TAU);
            vec3 c = mix(uSecondary, uPrimary, smoothstep(0.12, 0.88, sweep));
            float gild = smoothstep(0.965, 1.0, 0.5 + 0.5 * cos(idx * TAU / 12.0));
            c = mix(c, uAccent, gild * 0.75);
            float l = dot(c, vec3(0.299, 0.587, 0.114));
            return max(mix(vec3(l), c, 1.3), 0.0);
        }

        // Thin brass hoop of radius RING_R at height y: x = coverage, y = brightness. Starts where
        // the ray meets the hoop plane, then refines to the ray's closest approach to the circle,
        // so grazing views stay exact.
        vec2 hoop(vec3 ro, vec3 rd, float y, float fpk, vec3 L) {
            float dy = abs(rd.y) > 1e-4 ? rd.y : 1e-4;
            float tp = max((y - ro.y) / dy, 0.0);
            vec2 e = normalize(ro.xz + rd.xz * tp + vec2(1e-5, 0.0));
            vec3 C = vec3(e.x * RING_R, y, e.y * RING_R);
            float tc = dot(C - ro, rd);
            e = normalize(ro.xz + rd.xz * tc + vec2(1e-5, 0.0));
            C = vec3(e.x * RING_R, y, e.y * RING_R);
            tc = dot(C - ro, rd);
            vec3 off = ro + rd * tc - C;
            float d = length(off);
            float fp = max(tc, 0.0) * fpk;
            float a = (1.0 - smoothstep(max(TUBE - fp, 0.0), TUBE + fp, d)) * step(0.0, tc);
            vec3 n = normalize(off - rd * sqrt(max(TUBE * TUBE - d * d, 0.0)) + vec3(0.0, 1e-6, 0.0));
            vec3 r = reflect(rd, n);
            float diff = 0.25 + 0.75 * max(dot(n, L), 0.0);
            float spec = pow(max(dot(r, L), 0.0), 24.0);
            float rim = pow(max(1.0 - abs(dot(n, rd)), 0.0), 3.0);
            return vec2(a, diff * 0.50 + spec * 1.7 + rim * 0.20);
        }

        // The lattice's shadow on the floor: follow the floor point toward the key light through
        // both thread families and both hoops. Threads near the floor cast crisp lines, far ones blur.
        float floorShadow(vec3 F, vec3 L, float twA, float twB, float rotTop) {
            float sh = 1.0;
            for (int fam = 0; fam < 2; fam++) {
                float tw = fam == 0 ? twA : twB;
                vec2 hh = spindleHits(F, L, tw);
                for (int k = 0; k < 2; k++) {
                    float th = k == 0 ? hh.x : hh.y;
                    vec3 P = F + L * th;
                    float s = (HALF_H - P.y) / (2.0 * HALF_H);
                    if (th <= 0.0 || s < 0.0 || s > 1.0) continue;
                    float v = (atan(P.z, P.x) - spindleBeta(s, tw) - rotTop) * THREADS / TAU;
                    float blur = 0.05 + th * 0.22;
                    float line = 1.0 - smoothstep(0.0, 0.08 + blur, abs(fract(v + 0.5) - 0.5));
                    sh *= 1.0 - mix(0.10, 0.50 * line, exp(-th * 1.2));
                }
            }
            for (int k = 0; k < 2; k++) {
                float y = k == 0 ? HALF_H : -HALF_H;
                vec3 X = F + L * ((y - F.y) / L.y);
                float ring = 1.0 - smoothstep(TUBE, TUBE + 0.02 + (y - F.y) * 0.05, abs(length(X.xz) - RING_R));
                sh *= 1.0 - 0.55 * ring;
            }
            return sh;
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            vec2 par = uParallax;
            float px = pixelSize();
            vec2 uv = pBase + vec2(0.0, 0.06 * portraitBias());

            // Camera orbits on tilt; a slow pitch drift keeps the hoops breathing as ellipses.
            float yaw = par.x * 0.50;
            float pitch = 0.22 + par.y * 0.16 + 0.025 * sin(t * 0.07);
            vec3 tgt = vec3(0.0, -0.12, 0.0);
            float dist = 3.55;
            vec3 ro = tgt + dist * vec3(sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch));
            vec3 fwd = normalize(tgt - ro);
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), fwd));
            vec3 up = cross(fwd, right);
            float focal = 2.05;
            vec3 rd = normalize(fwd * focal + right * uv.x + up * uv.y);
            float fpk = px / focal;

            // Hoops: steady rotation plus a slow counter-twist that splits the lattice in two.
            float spin = t * 0.055;
            float split = 0.42 * sin(t * TAU / 34.0);
            float twA = 2.20 - split;
            float twB = -(2.20 + split);
            float rotTop = spin + 0.5 * split;

            vec3 L = normalize(vec3(-0.55, 0.70, -0.45));
            vec3 V = -rd;

            // Studio void with a soft pool behind the sculpture.
            float pool = exp(-length((uv - vec2(0.03, 0.12)) * vec2(1.10, 0.60)) * 1.7);
            vec3 bgCol = uBg * (0.55 + 0.45 * smoothstep(-0.25, 0.45, rd.y));
            bgCol += mix(uSecondary, uPrimary, 0.30) * pool * 0.075;
            vec3 col = bgCol;

            // Floor: a spot pool carrying the lattice's shadow, fading into the void.
            if (rd.y < -1e-3) {
                float tf = (FLOOR_Y - ro.y) / rd.y;
                vec3 F = ro + rd * tf;
                vec2 spotC = F.xz - vec2(0.35, 0.30);
                float spot = exp(-dot(spotC, spotC) * 0.55);
                float sh = floorShadow(F, L, twA, twB, rotTop);
                vec3 floorCol = uBg * 0.70 + mix(uPrimary, uAccent, 0.55) * 0.16 * spot * sh;
                col = mix(floorCol, bgCol, smoothstep(4.0, 9.5, tf));
            }

            // Pluck: touches ripple the threads sideways.
            float pluck = 0.0;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 r = uRipples[i];
                float age = r.z;
                if (r.w <= 0.001 || age < 0.0 || age > 2.2) continue;
                float d = length(sp - r.xy);
                pluck += sin(d * 34.0 - age * 15.0) * exp(-d * 4.5) * exp(-age * 1.9) * r.w * 0.9;
            }

            vec2 hA = spindleHits(ro, rd, twA);
            vec2 hB = spindleHits(ro, rd, twB);

            // Evaluate all four layers in uniform flow so derivatives stay valid.
            vec3 layerCol[4];
            float layerA[4];
            for (int k = 0; k < 4; k++) {
                float fam = (k == 0 || k == 2) ? 0.0 : 1.0;
                float th = (k == 0) ? hA.y : (k == 1) ? hB.y : (k == 2) ? hA.x : hB.x;
                float tw = fam < 0.5 ? twA : twB;
                vec3 P = ro + rd * max(th, 0.0);
                float s = (HALF_H - P.y) / (2.0 * HALF_H);
                float beta = spindleBeta(s, tw);
                float psiA = atan(P.z, P.x);
                float psiB = psiA < 0.0 ? psiA + TAU : psiA;
                float base = -beta - rotTop;
                float v = (psiA + base) * THREADS / TAU + pluck;
                float vAlt = (psiB + base) * THREADS / TAU + pluck;
                float fw = min(fwidth(v), fwidth(vAlt));
                float rr = max(length(P.xz), 0.05);
                float w = 0.0036 / (TAU * rr / THREADS);
                float cov = threadCoverage(v, fw, min(w, 0.45));
                float valid = step(0.0, th) * step(0.0, s) * step(s, 1.0);

                // Derivatives above require uniform flow. Skip the thread material
                // after coverage is known, so empty space incurs no lighting cost.
                layerCol[k] = vec3(0.0);
                if (valid * cov > 0.0) {
                    float idx = floor(v + 0.5);
                    float angTop = (idx * TAU / THREADS) + rotTop;
                    vec3 pTop = vec3(RING_R * cos(angTop), HALF_H, RING_R * sin(angTop));
                    vec3 pBot = vec3(RING_R * cos(angTop + tw), -HALF_H, RING_R * sin(angTop + tw));
                    vec3 T = normalize(pBot - pTop);
                    float tl = dot(T, L);
                    float diffT = sqrt(max(1.0 - tl * tl, 0.0));
                    float th2 = dot(T, normalize(L + V));
                    float specT = pow(sqrt(max(1.0 - th2 * th2, 0.0)), 64.0);
                    vec3 tint = threadTint(idx, fam);
                    float depthDim = (k < 2) ? 0.45 : 1.0;
                    vec3 c = (tint * (0.06 + 0.78 * diffT) + mix(tint, vec3(1.0), 0.18) * specT * 0.65) * depthDim;
                    layerCol[k] = c;
                }
                layerA[k] = cov * valid;
            }
            col = mix(col, layerCol[0], clamp(layerA[0], 0.0, 1.0));
            col = mix(col, layerCol[1], clamp(layerA[1], 0.0, 1.0));

            vec3 brass = mix(uAccent, vec3(1.0, 0.86, 0.60), 0.35);
            vec2 hTop = hoop(ro, rd, HALF_H, fpk, L);
            vec2 hBot = hoop(ro, rd, -HALF_H, fpk, L);
            col = mix(col, brass * hTop.y, hTop.x);
            col = mix(col, brass * hBot.y, hBot.x);

            col = mix(col, layerCol[2], clamp(layerA[2], 0.0, 1.0));
            col = mix(col, layerCol[3], clamp(layerA[3], 0.0, 1.0));

            col += applyTouchRipples(sp) * 0.30;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 3. Brass Choir
     * Rows are walked front to back with one exact ray/sphere test each, composited with
     * analytic edge coverage. Every bead only rises and falls on its wire; a 96 second loop
     * cross-fades four movements (a radial swell, a two-armed spiral, crossing tides and a
     * unison breath) so the field always reads as one calm, legible surface. Touches drop a
     * ring wave into the field.
     */
    val BRASS_CHOIR_FRAG = compose("""
        const float NX = 13.0;
        const float NZ = 19.0;
        const float SPACING = 0.17;
        const float BEAD_R = 0.056;
        const float AMP = 0.17;
        const float FLOOR_Y = -0.90;
        const float LOOP = 96.0;

        vec4 gW;
        vec4 gTouch[4];

        // Height of the bead hanging at p (relative to the field centre).
        float choir(vec2 p, float t) {
            float r = length(p * vec2(1.0, 0.8));
            float h = 0.0;
            if (gW.x > 0.001) h += gW.x * cos(6.5 * r - 1.2 * t) * (0.6 + 0.4 * exp(-r));
            if (gW.y > 0.001) h += gW.y * cos(5.0 * r - 2.0 * atan(p.y, p.x + 1e-5) - 0.9 * t);
            if (gW.z > 0.001) h += gW.z * 0.62 * (cos(dot(p, vec2(2.6, 1.1)) - 0.8 * t) + cos(dot(p, vec2(-1.4, 2.5)) + 0.6 * t));
            if (gW.w > 0.001) h += gW.w * (0.85 * sin(0.55 * t) + 0.15 * cos(3.0 * r - 0.7 * t));
            h *= AMP;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 tp = gTouch[i];
                float front = length(p - tp.xy) - tp.z * 1.3;
                h += AMP * 0.9 * tp.w * sin(front * 14.0) * exp(-abs(front) * 4.0);
            }
            return h;
        }

        // Dark gallery seen in the brass: a warm dome overhead, a round softbox (the key), a slim
        // strip light to the right, a dim horizon band and the lamplit floor below.
        vec3 studioEnv(vec3 r, vec3 L) {
            float upw = r.y;
            vec3 warm = mix(uPrimary, uAccent, 0.5);
            vec3 c = uBg * 0.5 + warm * 0.55 * smoothstep(0.0, 0.95, upw);
            float box = smoothstep(0.90, 0.955, dot(r, L));
            float strip = smoothstep(0.20, 0.35, upw) * (1.0 - smoothstep(0.03, 0.07, abs(r.x - 0.55)));
            c += mix(uAccent, vec3(1.0), 0.35) * box * 1.8 + uAccent * strip * 0.6;
            c += uSecondary * 0.25 * exp(-abs(upw + 0.02) * 8.0);
            c += warm * 0.35 * (1.0 - smoothstep(-0.7, -0.05, upw));
            return c;
        }

        vec3 shadeBrass(vec3 n, vec3 rd, vec3 L, float glint) {
            vec3 f0 = mix(uPrimary, vec3(1.0, 0.92, 0.78), 0.18);
            vec3 r = reflect(rd, n);
            float ct = clamp(dot(n, -rd), 0.0, 1.0);
            vec3 fr = f0 + (1.0 - f0) * pow(1.0 - ct, 5.0);
            vec3 c = studioEnv(r, L) * fr;
            c += pow(max(dot(r, L), 0.0), 220.0) * mix(uAccent, vec3(1.0), 0.6) * 4.0 * glint;
            return c;
        }

        void main() {
            float t = uTime;
            vec2 pBase = toCentered(vUv);
            vec2 sp = toScreenCentered(vUv);
            vec2 par = uParallax;
            float px = pixelSize();
            float lift = 0.02 * portraitBias();
            vec2 uv = pBase + vec2(0.0, lift);

            // Four movements, a quarter of the loop each, cross-fading into one another.
            float ph = fract(t / LOOP) * 4.0;
            vec4 dk = abs(mod(vec4(ph) - vec4(0.5, 1.5, 2.5, 3.5) + 2.0, 4.0) - 2.0);
            vec4 w = 1.0 - smoothstep(vec4(0.35), vec4(0.85), dk);
            gW = w / max(dot(w, vec4(1.0)), 1e-3);

            float zc = (NZ - 1.0) * SPACING * 0.5;
            float yaw = -par.x * 0.30 + 0.05 * sin(t * 0.047);
            float pitch = 0.52 + par.y * 0.12;
            vec3 target = vec3(0.0, -0.06, zc - 0.20);
            float dist = 2.45;
            vec3 ro = target + dist * vec3(sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch));
            vec3 fwd = normalize(target - ro);
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), fwd));
            vec3 up = cross(fwd, right);
            float focal = 1.6;
            vec3 rd = normalize(fwd * focal + right * uv.x + up * uv.y);
            float pixAng = px / focal;

            // Two opposing tides have the largest possible amplitude, 2 * 0.62.
            float maxLift = AMP * 1.24;

            // Touches land on the bead plane and drop a ring wave into the field.
            for (int i = 0; i < 4; i++) {
                gTouch[i] = vec4(0.0);
                vec4 r = uRipples[i];
                if (i < uRippleCount && r.w > 0.001 && r.z >= 0.0 && r.z <= 2.2) {
                    vec2 tuv = (r.xy - uOffset) / max(uZoom, 0.35) + vec2(0.0, lift);
                    vec3 trd = normalize(fwd * focal + right * tuv.x + up * tuv.y);
                    vec3 hp = ro + trd * (-ro.y / min(trd.y, -0.02));
                    float wave = r.w * exp(-r.z * 1.3);
                    gTouch[i] = vec4(hp.x, hp.z - zc, r.z, wave);
                    maxLift += AMP * 0.9 * wave;
                }
            }

            vec3 L = normalize(vec3(-0.25, 0.92, 0.30));

            // Gallery floor with a warm pool and the beads' soft shadows riding the wave.
            vec3 col = uBg * 0.45;
            if (rd.y < -1e-3) {
                float tf = (FLOOR_Y - ro.y) / rd.y;
                vec3 F = ro + rd * tf;
                vec2 fc = F.xz - vec2(0.0, zc);
                float pool = exp(-dot(fc * vec2(0.50, 0.36), fc * vec2(0.50, 0.36)) * 2.0);
                vec3 bp = F + L * (-FLOOR_Y / L.y);
                float hb = choir(bp.xz - vec2(0.0, zc), t);
                bp = F + L * ((hb - FLOOR_Y) / L.y);
                vec2 g = vec2(bp.x / SPACING + (NX - 1.0) * 0.5, bp.z / SPACING);
                vec2 gi = clamp(floor(g + 0.5), vec2(0.0), vec2(NX - 1.0, NZ - 1.0));
                float dotS = 1.0 - smoothstep(0.10, 0.50, length(g - gi));
                vec2 outside = max(max(-g, g - vec2(NX - 1.0, NZ - 1.0)), 0.0);
                float inField = 1.0 - smoothstep(0.0, 0.8, length(outside));
                float shade = 1.0 - inField * (0.14 + 0.22 * dotS);
                vec3 floorCol = (uBg * 0.65 + mix(uPrimary, uAccent, 0.35) * pool * 0.20) * shade;
                col = mix(floorCol, col, smoothstep(5.0, 9.0, tf));
            }

            vec3 acc = vec3(0.0);
            float alpha = 0.0;
            vec3 wireCol = mix(uAccent, vec3(0.85), 0.4) * 0.40;
            for (int jj = 0; jj < 19; jj++) {
                float j = float(jj);
                float zj = j * SPACING;
                float tz = (zj - ro.z) / rd.z;
                vec3 X = ro + rd * tz;
                float i = floor(X.x / SPACING + (NX - 1.0) * 0.5 + 0.5);
                float bx = (i - (NX - 1.0) * 0.5) * SPACING;
                float fpw = tz * pixAng;
                float dw = abs(X.x - bx);
                bool nearWire = dw < fpw + 0.0007;
                // Project the sphere plus its anti-aliasing footprint onto this
                // row's Z plane, before evaluating any wave or touch harmonics.
                float span = (BEAD_R + fpw + 0.001) / max(rd.z - pixAng, 1e-4);
                // Plain branches only: some GLSL compilers lose the pixel after a continue in here.
                bool inside = tz > 0.0 && i >= 0.0 && i <= NX - 1.0;
                if (inside && X.y < -maxLift - span) break;
                if (inside && (X.y <= maxLift + span || nearWire)) {
                    float hb = choir(vec2(bx, zj - zc), t);
                    vec3 c = vec3(bx, hb, zj);
                    float haze = smoothstep(2.8, 5.8, tz) * 0.85;

                    // Hairline suspension wire, fading into the dark above.
                    float above = X.y - hb;
                    if (nearWire && above > BEAD_R * 0.6) {
                        float wa = clamp(0.0014 / fpw, 0.0, 0.18) * (1.0 - smoothstep(0.0, fpw, dw - 0.0007));
                        wa *= exp(-above * 3.5) * (1.0 - haze);
                        acc += (1.0 - alpha) * wa * wireCol;
                        alpha += (1.0 - alpha) * wa;
                    }

                    if (abs(above) <= span) {
                        vec3 oc = c - ro;
                        float b = dot(oc, rd);
                        float d2 = max(dot(oc, oc) - b * b, 0.0);
                        float dd = sqrt(d2);
                        float fp = b * pixAng * 0.9;
                        if (dd < BEAD_R + fp) {
                            float a = 1.0 - smoothstep(BEAD_R - fp, BEAD_R + fp, dd);
                            vec3 n;
                            if (dd < BEAD_R) {
                                float th = b - sqrt(BEAD_R * BEAD_R - d2);
                                n = (ro + rd * th - c) / BEAD_R;
                            } else {
                                n = normalize(ro + rd * b - c);
                            }
                            float glint = smoothstep(1.5, 5.0, BEAD_R / max(fp, 1e-5));
                            // Gallery spot: the centre of the choir is lit, its edges sink into shadow.
                            vec2 sc2 = (c.xz - vec2(0.0, zc - 0.15)) * vec2(0.85, 0.55);
                            float spot = mix(0.30, 1.0, exp(-dot(sc2, sc2) * 1.6));
                            vec3 sc = mix(shadeBrass(n, rd, L, glint) * spot, uBg * 0.35, haze);
                            acc += (1.0 - alpha) * a * sc;
                            alpha += (1.0 - alpha) * a;
                            if (alpha > 0.985) break;
                        }
                    }
                }
            }
            col = acc + (1.0 - alpha) * col;

            col += applyTouchRipples(sp) * 0.20;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
