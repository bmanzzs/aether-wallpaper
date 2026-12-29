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
     * exactly (clipped to the sheet's footprint) and remember a crest they pass by less than a pixel,
     * which is shaded too and blended in, so every fold has a clean edge. Creases are rounded by
     * box-filtering the facet slopes, shadows walk the ridge and kink events of the lamp ray with a
     * soft penumbra, shadowed facets glow with light leaking through the paper, and the cut edge
     * nearest the camera opens onto the lit pleat tunnels beneath the sheet. Washi fibres and the
     * grain of the desk come from a map.
     */
    internal val PAPER_BELLOWS_MAP = SceneMaps.map(1024, 1024, body = """
        // R: fibres and cloudy thickness of washi paper. G: slope of its surface along x, 0.5 = level.
        // B: figure of the wooden desk, grain along x. A: its pores, 1 = none.

        // One layer of curved fibres, one per cell. x = how much fibre lies here, y = its slope along x.
        vec2 fibres(vec2 uv, float count, float width, float seed) {
            vec2 p = uv * count;
            vec2 cell = floor(p);
            vec2 sum = vec2(0.0);
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    vec2 c = cell + vec2(float(i), float(j));
                    vec3 a = cellRand(c, vec2(count), seed);
                    vec3 b = cellRand(c, vec2(count), seed + 50.0);
                    float angle = a.z * PI;
                    vec2 axis = vec2(cos(angle), sin(angle));
                    vec2 q = p - c - a.xy;
                    float along = dot(q, axis);
                    float side = dot(q, vec2(-axis.y, axis.x)) - (b.x - 0.5) * 1.3 * along * along;
                    float ends = 1.0 - smoothstep(0.35, 0.85, abs(along));
                    float w = width * count * (0.6 + 0.8 * b.y);
                    float f = exp(-side * side / (w * w)) * ends * (0.35 + 0.65 * b.z);
                    sum += f * vec2(1.0, side / w * axis.y);
                }
            }
            return sum;
        }

        void main() {
            vec2 f = fibres(vUv, 11.0, 0.0011, 1.0) + 0.8 * fibres(vUv, 17.0, 0.0009, 5.0)
                + 0.7 * fibres(vUv, 26.0, 0.0008, 9.0) + 0.5 * fibres(vUv, 41.0, 0.0007, 13.0);
            float cloud = tileFbm(vUv, vec2(22.0), 5, 0.62, 30.0);
            float tooth = tileNoiseD(vUv * 230.0, vec2(230.0), 60.0).y;

            // Quarter-sawn timber: rings cut almost lengthwise, streaks and short dark pores.
            float bend = tileFbm(vUv, vec2(2.0, 5.0), 4, 0.5, 70.0);
            float rings = 0.5 + 0.5 * sin(TAU * (vUv.y * 13.0 + 2.2 * bend));
            float streaks = tileFbm(vUv + vec2(0.0, 0.03 * bend), vec2(3.0, 90.0), 4, 0.6, 80.0);
            float wood = 0.45 + 0.28 * (rings - 0.5) + 0.42 * streaks;
            float pores = smoothstep(0.30, 0.62, tileNoise(vUv * vec2(26.0, 330.0), vec2(26.0, 330.0), 90.0));
            fragColor = vec4(sat(0.30 + 0.22 * cloud + 0.42 * f.x), sat(0.5 + 0.40 * f.y + 0.06 * tooth), sat(wood), 1.0 - 0.7 * pores);
        }
    """)

    val PAPER_BELLOWS_VERT = AetherShaders.vertex("""
        flat out vec3 vEye;
        flat out vec3 vAhead;    // view axis times focal length
        flat out vec3 vRight;
        flat out vec3 vUp;
        flat out vec4 vFold;     // folded cell: pleat half-width, pleat height, zigzag offset, zigzag half-period
        flat out vec2 vSize;     // edge length of a facet and height of the crests on the desk
        flat out vec3 vLamp;
        flat out vec3 vBeam;     // the way the lamp points
        flat out vec3 vLight;    // its colour

        const float TAU = 6.28318530;
        const float FOCAL = 1.55;
        const float MIURA_COS_GAMMA = 0.4226183;
        const float CELL = 0.097;
        const float OPEN_AREA = 0.7693;

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            // One slow breath every 28 s, eased so the sheet rests folded and rests open.
            float breath = 0.5 + 0.5 * cos((uTime + 1.0) * TAU / 28.0);
            breath = breath * breath * (3.0 - 2.0 * breath);
            float elevation = mix(0.50, 0.98, breath);
            // Facet edges keep unit length.
            float width = cos(elevation);
            float offset = MIURA_COS_GAMMA / width;
            vFold = vec4(width, sin(elevation), offset, sqrt(1.0 - offset * offset));
            // Rigid kinematics up to one gentle overall scale, so the folded sheet keeps presence.
            float cell = CELL * pow(OPEN_AREA / (vFold.x * vFold.w), 0.25);
            vSize = vec2(cell, cell * vFold.y);

            // Camera looks down onto the desk; tilt orbits it a little.
            float camEl = 0.82 + uParallax.y * 0.10;
            float camAz = uParallax.x * 0.22 + 0.035 * sin(uTime * 0.05);
            vec3 back = vec3(sin(camAz) * cos(camEl), -cos(camAz) * cos(camEl), sin(camEl));
            vEye = vec3(0.0, 0.06, 0.0) + 1.95 * back;
            vAhead = -FOCAL * back;
            vRight = vec3(cos(camAz), sin(camAz), 0.0);
            vUp = cross(vRight, -back);

            // Warm desk lamp low on the left, raking across the pleats; tilt swings it round the
            // sheet on a fixed radius, so the light sweeps the folds without flaring.
            float lampAz = 2.82 - uParallax.x * 0.35 + 0.08 * sin(uTime * 0.041);
            vLamp = vec3(1.12 * cos(lampAz), 1.12 * sin(lampAz), 0.50 + uParallax.y * 0.10 + 0.04 * sin(uTime * 0.029));
            vBeam = normalize(vec3(0.10, 0.0, 0.0) - vLamp);
            vLight = mix(uPrimary, vec3(1.0, 0.95, 0.88), 0.35);
        }
    """)

    val PAPER_BELLOWS_FRAG = compose("""
        uniform highp sampler2D uBake;

        flat in vec3 vEye;
        flat in vec3 vAhead;
        flat in vec3 vRight;
        flat in vec3 vUp;
        flat in vec4 vFold;
        flat in vec2 vSize;
        flat in vec3 vLamp;
        flat in vec3 vBeam;
        flat in vec3 vLight;

        const float FOCAL = 1.55;
        const float SHEET_U = 6.0;
        const float SHEET_V = 10.0;
        const mat2 SHEET_ROT = mat2(0.98877, -0.14944, 0.14944, 0.98877);

        // Sheet coordinates of a table point: u counts pleat half-widths across the sheet,
        // v zigzag half-periods along it. Ridges sit on odd u, valleys on even u.
        vec2 sheetUV(vec2 wp) {
            vec2 q = (SHEET_ROT * wp) / vSize.x;
            float v = q.y / vFold.w;
            return vec2((q.x - vFold.z * (tri(v) - 0.5)) / vFold.x, v);
        }

        // Height of the folded sheet above the table; zero off the sheet, where the table shows.
        float paperHeight(vec2 wp, float amp) {
            vec2 s = sheetUV(wp);
            return abs(s.x) < SHEET_U && abs(s.y) < SHEET_V ? amp * tri(s.x) : 0.0;
        }

        // Exact soft shadow across the folded sheet. Along the lamp ray the gap between ray and
        // paper is piecewise linear, so its minimum sits on a ridge crossing or a zigzag kink:
        // walk those events in order instead of sampling, which keeps every shadow edge smooth.
        float sheetShadow(vec3 P, vec3 L, float amp) {
            vec2 q0 = (SHEET_ROT * P.xy) / vSize.x;
            vec2 qd = (SHEET_ROT * L.xy) / vSize.x;
            float v0 = q0.y / vFold.w;
            float vd = qd.y / vFold.w;
            float tMax = (amp * 1.004 + 1e-4 - P.z) / max(L.z, 0.02);
            // Most desk rays never intersect the paper's footprint.
            vec2 qEnd = q0 + qd * tMax;
            vec2 extent = vec2(SHEET_U * vFold.x + 0.5 * vFold.z, SHEET_V * vFold.w);
            if (any(greaterThan(min(q0, qEnd), extent)) || any(lessThan(max(q0, qEnd), -extent))) return 1.0;
            float sh = 1.0;
            float t = 0.0;
            for (int i = 0; i < 10; i++) {
                if (t >= tMax || sh <= 0.0) break;
                float v = v0 + vd * t;
                float slopeSign = mod(v + (vd >= 0.0 ? 1e-4 : -1e-4), 2.0) < 1.0 ? 1.0 : -1.0;
                float u = (q0.x + qd.x * t - vFold.z * (tri(v) - 0.5)) / vFold.x;
                float ud = (qd.x - vFold.z * slopeSign * vd) / vFold.x;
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
                float gap = ps.z - paperHeight(ps.xy, amp);
                if (t > 2e-5) sh = min(sh, clamp(0.5 + 6.0 * gap / t, 0.0, 1.0));
            }
            return sh * sh * (3.0 - 2.0 * sh);
        }

        // Exact first hit on the folded sheet. Every facet is a plane, so inside one the hit is
        // solved directly; otherwise the ray steps to that facet's border and carries on. Only
        // facets turned toward the eye can be hit, so skimmed crests never leave phantom slivers.
        // Returns (t, slope sign across u, slope sign across v); t < 0 means it reached the desk.
        // crest is the same for the first border the ray passes over by less than a pixel, with the
        // share of the pixel that lies on it in w. pixel = size of a pixel at t = 1.
        vec3 sheetHit(vec3 ro, vec3 rd, float tStart, float tEnd, float amp, float pixel, out vec4 crest) {
            vec2 q0 = (SHEET_ROT * ro.xy) / vSize.x;
            vec2 qd = (SHEET_ROT * rd.xy) / vSize.x;
            float vd = qd.y / vFold.w;
            float vNudge = vd >= 0.0 ? 1e-5 : -1e-5;
            float t = tStart;
            bool overKink = false;
            bool onSheet = false;
            vec3 last = vec3(-1.0, 1.0, 1.0);
            crest = vec4(0.0);
            for (int i = 0; i < 16; i++) {
                vec2 q = q0 + qd * t;
                float v = q.y / vFold.w;
                float sv = mod(v + vNudge + 1.0, 2.0) < 1.0 ? -1.0 : 1.0;
                float u = (q.x - vFold.z * (tri(v) - 0.5)) / vFold.x;
                float ud = (qd.x - vFold.z * sv * vd) / vFold.x;
                float uN = u + (ud >= 0.0 ? 1e-5 : -1e-5);
                float su = mod(uN + 1.0, 2.0) < 1.0 ? -1.0 : 1.0;
                bool inside = abs(uN) < SHEET_U && abs(v + vNudge) < SHEET_V;
                float paper = amp * tri(u);
                float gap = ro.z + rd.z * t - (inside ? paper : 0.0);
                float rate = rd.z - (inside ? amp * su * ud : 0.0);

                // The paper has just turned away beneath the ray, or nearly so: how far off is that border?
                float over = ro.z + rd.z * t - paper;
                if (onSheet && crest.w <= 0.0 && (rate > -0.2 || !inside) && over < 4.0 * pixel * t) {
                    vec2 border = overKink ? vec2(vFold.x, 0.0) : vec2(vFold.z * last.z, vFold.w);
                    vec3 square = cross(rd, vec3(border * SHEET_ROT, overKink ? amp / vSize.x * last.y : 0.0));
                    float miss = max(over, 0.0) * abs(square.z) * inversesqrt(dot(square, square));
                    crest = vec4(t, last.yz, max(1.0 - miss / (pixel * t), 0.0));
                }

                float tv = abs(vd) > 1e-7 ? ((vd > 0.0 ? floor(v) + 1.0 : ceil(v) - 1.0) - v) / vd : 1e9;
                float tu = abs(ud) > 1e-7 ? ((ud > 0.0 ? floor(u) + 1.0 : ceil(u) - 1.0) - u) / ud : 1e9;
                float tb = min(tv, tu);
                if (rate < 0.0 && gap <= -rate * tb) {
                    if (!inside) return vec3(-1.0, 1.0, 1.0);
                    return vec3(t + max(gap, 0.0) / -rate, su, sv);
                }
                last = vec3(t, su, sv);
                onSheet = inside;
                overKink = tv < tu;
                t += tb + 1e-5;
                if (t >= tEnd) return vec3(-1.0, 1.0, 1.0);
            }
            // Out of steps while grazing the far folds: settle where the walk stopped.
            return last;
        }

        // Light of the desk lamp at P; L is the way to it.
        vec3 lampAt(vec3 P, out vec3 L) {
            L = vLamp - P;
            float d2 = dot(L, L);
            L *= inversesqrt(d2);
            float cone = smoothstep(0.62, 0.95, dot(-L, vBeam));
            return vLight * (2.0 / (1.0 + d2 * 0.9) * (0.10 + 0.90 * cone));
        }

        vec3 ambient() {
            return uBg * 1.1 + vec3(0.040, 0.038, 0.036);
        }

        // Dark wooden desk, lit by the same lamp and carrying the sheet's shadow.
        vec3 shadeDesk(vec3 P, float pixel, float amp) {
            vec3 L;
            vec3 key = lampAt(P, L);
            vec4 wood = textureLod(uBake, P.xy * vec2(0.42, 0.70), max(log2(pixel * 720.0), 0.0));
            vec3 albedo = (uBg * 0.8 + vec3(0.075, 0.060, 0.050)) * (0.45 + 1.15 * wood.b) * wood.a;
            float gloss = max(dot(normalize(L - normalize(P - vEye)), vec3(0.0, 0.0, 1.0)), 0.0);
            gloss *= gloss;
            gloss *= gloss;
            gloss *= gloss;
            float shadow = sheetShadow(P, L, amp);
            return albedo * (key * L.z * shadow * 1.4 + ambient() * 1.2) + key * shadow * gloss * gloss * 0.035 * (0.5 + wood.b);
        }

        // Paper at P on the facet with the slope signs sides.
        vec3 shadePaper(vec3 P, vec3 rd, vec2 sides, float pixel, float amp) {
            vec2 s = sheetUV(P.xy);
            float steep = amp / vSize.x;
            vec2 perFold = vec2(1.0 / vFold.x, -vFold.z / (vFold.x * vFold.w)) * steep;
            vec3 facet = normalize(vec3(-(sides.x * perFold * vec2(1.0, sides.y) * SHEET_ROT), 1.0));

            // Rounded creases: facet slopes box-filtered over the pixel's footprint.
            float reach = pixel / (vSize.x * max(-dot(rd, facet), 0.33));
            vec2 w = max(1.3 * reach / vFold.xw, vec2(0.07));
            float s1 = (tri(s.x + 0.5 * w.x) - tri(s.x - 0.5 * w.x)) / w.x;
            float s2 = (tri(s.y + 0.5 * w.y) - tri(s.y - 0.5 * w.y)) / w.y;
            vec2 g = (s1 * perFold * vec2(1.0, s2)) * SHEET_ROT;
            vec3 n = normalize(vec3(-g, 1.0));

            vec3 L;
            vec3 key = lampAt(P, L);
            float diff = max(dot(n, L), 0.0);
            // The lamp reaches a little way round a rounded crest.
            float shadow = diff > 0.0 ? sheetShadow(P + vec3(0.0, 0.0, 0.035 * amp), L, amp) : 0.0;

            // Washi fibres live in unfolded paper coordinates, so they ride the folds; backlit
            // facets show them most, raking light shows their relief.
            vec4 washi = textureLod(uBake, s / 16.0, max(log2(reach * 64.0 / vFold.x), 0.0));
            float relief = (washi.g - 0.5) * (dot(L.xy, SHEET_ROT[0]) < 0.0 ? 1.0 : -1.0);
            float zN = clamp(P.z / amp, 0.0, 1.0);
            float ao = mix(0.36, 1.0, sqrt(zN));
            float bounce = max(dot(normalize(vec3(g, 1.0)), L), 0.0) * (1.0 - zN) * (1.0 - diff) * 0.28;
            float trans = max(-dot(facet, L), 0.0) * 0.22 * (1.35 - 0.85 * washi.r);
            // Light that wandered between the lit pleats before it got here.
            float wander = 0.035 * (0.35 + 0.65 * zN);
            float sheen = pow(max(dot(n, normalize(L - rd)), 0.0), 20.0) * 0.05;
            float fillN = clamp(dot(n, vec3(0.70186, -0.45120, 0.55146)) * 0.5 + 0.5, 0.0, 1.0);

            vec3 paper = mix(vec3(0.94, 0.92, 0.88), uAccent, 0.15) * (0.955 + 0.07 * washi.r);
            vec3 fill = mix(vec3(dot(uSecondary, vec3(0.3333))), uSecondary, 0.75) * 0.10;
            float direct = diff * shadow * (1.0 + 0.55 * relief);
            return paper * (key * (direct + bounce + trans + wander) + fill * fillN * ao + ambient() * ao) + key * sheen * shadow;
        }

        // The cut edge: lamp light glows through the paper into the pleat tunnels.
        vec3 shadeTunnel(vec3 P, float amp) {
            vec3 L;
            vec3 key = lampAt(P, L);
            float canopy = max(amp * tri(sheetUV(P.xy).x), 1e-4);
            float depthFrac = clamp(P.z / canopy, 0.0, 1.0);
            vec3 paper = mix(vec3(0.94, 0.92, 0.88), uAccent, 0.15) * 0.98;
            return paper * (key * 0.10 * (0.25 + 0.75 * depthFrac) + ambient() * 0.5);
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            float px = pixelSize();
            float lift = 0.04 * portraitBias();
            vec2 uv = pBase + vec2(0.0, lift);
            vec3 ro = vEye;
            vec3 rd = normalize(vAhead + vRight * uv.x + vUp * uv.y);
            rd.z = min(rd.z, -0.002);
            float pixel = px / FOCAL;

            // Pressing the sheet sends a ring of deeper folds across it.
            vec3 touch = vec3(0.0);
            float press = 0.0;
            if (uRippleCount > 0) {
                touch = applyTouchRipples(toScreenCentered(vUv)) * 0.15;
                vec2 tableP = ro.xy + rd.xy * (-ro.z / rd.z);
                for (int i = 0; i < 4; i++) {
                    if (i >= uRippleCount) break;
                    vec4 r = uRipples[i];
                    float age = clamp(r.z, 0.0, 2.2);
                    vec2 tuv = (r.xy - uOffset) / max(uZoom, 0.35) + vec2(0.0, lift);
                    vec3 trd = vAhead + vRight * tuv.x + vUp * tuv.y;
                    vec2 touchP = ro.xy + trd.xy * (-ro.z / min(trd.z, -0.002));
                    float front = length(tableP - touchP) - age * 0.50;
                    press += sin(front * 24.0) * exp(-abs(front) * 6.0) * (1.0 - age / 2.2) * r.w * 0.45;
                }
                press = clamp(press, -0.6, 0.8);
            }

            float amp = vSize.y * (1.0 + press);
            float tBot = -ro.z / rd.z;
            // The lid leaves a crest's outermost pixel below it.
            float tTop = (amp + 5.0 * pixel * tBot - ro.z) / rd.z;

            // Clip the walk to the sheet's footprint: a box in folded sheet space.
            vec2 qo = (SHEET_ROT * ro.xy) / vSize.x;
            vec2 qd = (SHEET_ROT * rd.xy) / vSize.x;
            vec2 halfBox = vec2(SHEET_U * vFold.x + 0.5 * vFold.z, SHEET_V * vFold.w);
            vec2 inv = 1.0 / vec2(abs(qd.x) > 1e-6 ? qd.x : 1e-6, abs(qd.y) > 1e-6 ? qd.y : 1e-6);
            vec2 tA = (-halfBox - qo) * inv;
            vec2 tB = (halfBox - qo) * inv;
            vec2 tNear = min(tA, tB);
            vec2 tFar = max(tA, tB);
            float tSide = max(tNear.x, tNear.y);
            float tEnter = max(tTop, tSide);
            float tExit = min(tBot, min(tFar.x, tFar.y) + 1e-3);

            vec3 hit = vec3(-1.0, 1.0, 1.0);
            vec4 crest = vec4(0.0);
            bool tunnel = false;
            if (tEnter < tExit) {
                float tc = tEnter + 1e-4;
                vec3 pc = ro + rd * tc;
                // Entered through the cut edge beneath the paper: we look into the pleats.
                tunnel = tSide > tTop && pc.z < paperHeight(pc.xy, amp);
                if (tunnel) hit.x = tc;
                else hit = sheetHit(ro, rd, tc, tExit, amp, pixel, crest);
            }

            float far = hit.x > 0.0 ? hit.x : tBot;
            vec3 P = ro + rd * far;
            vec3 col = vec3(0.0);
            if (tunnel) {
                col = shadeTunnel(P, amp);
            } else if (crest.w < 1.0) {
                // The two sides of the sheet lie on the desk; there paper and desk share the pixel.
                vec2 s = sheetUV(P.xy);
                float edge = (SHEET_U - abs(s.x)) * vFold.x * vSize.x / (pixel * far);
                float onPaper = abs(s.y) < SHEET_V ? smoothstep(-0.7, 0.7, edge) : 0.0;
                if (hit.x > 0.0) onPaper = max(onPaper, 0.001);
                if (onPaper < 1.0) col = shadeDesk(vec3(P.xy, 0.0), pixel * far, amp);
                if (onPaper > 0.0) {
                    // Settle exactly onto the facet, so the shadow walk can trust events right at the
                    // crest and no lit sliver trails a ridge.
                    P.z = paperHeight(P.xy, amp);
                    col = mix(col, shadePaper(P, rd, hit.yz, pixel * far, amp), onPaper);
                }
            }
            if (crest.w > 0.0) {
                vec3 Q = ro + rd * (crest.x - 2e-5);
                Q.z = paperHeight(Q.xy, amp);
                col = mix(col, shadePaper(Q, rd, crest.yz, pixel * crest.x, amp), crest.w);
            }

            // Atmospheric falloff into the dark far side of the desk.
            col = mix(col, uBg * 0.30, smoothstep(2.9, 5.0, far));
            fragColor = vec4(finalizeColor(col + touch, pBase), 1.0);
        }
    """)

    /**
     * 2. Silk Spindle
     * Every thread is a straight line in space. The pixel solves where its ray crosses the surface each
     * lattice lies on, takes the thread next to that point and works out the exact distance to it, so
     * threads are true round cords that never break into dots, and one thinner than a pixel only gets
     * fainter. Front and back, inner and outer lattice are ordered by depth. Every twelfth thread is
     * gilded, the threads are wound around two brass hoops, and the floor carries the shadow of the
     * lattice, solved the same way along the light: thread by thread near the base, one soft veil far up.
     */
    val SILK_SPINDLE_VERT = AetherShaders.vertex("""
        flat out vec4 vEye;      // camera
        flat out vec4 vAhead;    // view axis times focal length
        flat out vec4 vRight;
        flat out vec4 vUp;
        flat out vec4 vShapeA;   // slope of the threads, radius at the waist, 1 / length per height, angle of thread 0
        flat out vec4 vShapeB;
        flat out vec4 vHue;      // direction of thread 0 in A and in B
        flat out vec4 vEnds;     // angle at which thread 0 is wound on: A and B at the top hoop, A and B at the bottom
        flat out vec3 vCool;     // the three dyes of the silk
        flat out vec3 vWarm;
        flat out vec3 vGold;

        const float TAU = 6.28318530;
        const float RING_R = 0.60;
        const float HALF_H = 1.12;

        vec4 lattice(float halfTwist, float turn) {
            float slope = RING_R / HALF_H * sin(halfTwist);
            return vec4(slope, RING_R * cos(halfTwist), inversesqrt(1.0 + slope * slope), turn);
        }

        vec3 dye(vec3 c) {
            return max(mix(vec3(dot(c, vec3(0.299, 0.587, 0.114))), c, 1.3), 0.0);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            // Camera orbits on tilt; a slow pitch drift keeps the hoops breathing as ellipses.
            float yaw = uParallax.x * 0.50;
            float pitch = 0.22 + uParallax.y * 0.16 + 0.025 * sin(uTime * 0.07);
            vec3 back = vec3(sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch));
            vec3 right = normalize(cross(back, vec3(0.0, 1.0, 0.0)));
            vEye = vec4(vec3(0.0, -0.12, 0.0) + 3.55 * back, 0.0);
            vAhead = vec4(-2.05 * back, 0.0);
            vRight = vec4(right, 0.0);
            vUp = vec4(cross(right, back), 0.0);

            // Hoops: steady rotation plus a slow counter-twist that splits the lattice in two.
            float spin = mod(uTime * 0.055, TAU);
            float split = 0.21 * sin(uTime * TAU / 34.0);
            vShapeA = lattice(1.10 - split, spin + 1.10);
            vShapeB = lattice(-1.10 - split, spin - 1.10);
            vHue = vec4(cos(vShapeA.w), sin(vShapeA.w), cos(vShapeB.w), sin(vShapeB.w));
            // At the top the two threads that share a place lie side by side.
            vEnds = spin + vec4(split + 0.006, split - 0.006, 2.20 - split, -2.20 - split);
            vCool = dye(uSecondary);
            vWarm = dye(uPrimary);
            vGold = dye(uAccent);
        }
    """)

    val SILK_SPINDLE_FRAG = compose("""
        flat in vec4 vEye;
        flat in vec4 vAhead;
        flat in vec4 vRight;
        flat in vec4 vUp;
        flat in vec4 vShapeA;
        flat in vec4 vShapeB;
        flat in vec4 vHue;
        flat in vec4 vEnds;
        flat in vec3 vCool;
        flat in vec3 vWarm;
        flat in vec3 vGold;

        const float THREADS = 84.0;
        const float STEP = TAU / THREADS;
        const float RING_R = 0.60;
        const float HALF_H = 1.12;
        const float FLOOR_Y = -1.17;
        const float TUBE = 0.012;
        const float THREAD_R = 0.0033;
        const vec3 LAMP = vec3(-0.55138, 0.70175, -0.45113);

        // Angle of a unit vector, good to a fiftieth of a thread.
        float angleOf(vec2 v) {
            float z = v.y / (1.0 + abs(v.x));
            float q = z * z;
            float a = 2.0 * z * (0.9992150 + q * (-0.3211819 + q * (0.1462766 - 0.0389929 * q)));
            return v.x < 0.0 ? (v.y < 0.0 ? -PI : PI) - a : a;
        }

        // Where a ray crosses one lattice. Line number i of a lattice passes beside the ray at a distance
        // that is a plain sine of its angle: x cos + y sin + z. It is zero at two angles, one on the near
        // and one on the far side. Outside the outline it never is; then both are the angle that comes closest.
        // Returns the directions of the two angles (near in xy, far in zw). bend holds what it takes to
        // measure from there to a line: the sine's curvature, its slope and the distance left over.
        vec4 crossings(vec3 from, vec3 ray, vec4 shape, out vec3 bend) {
            vec3 m = from.yzx * ray.xyz - from.xyz * ray.yzx;
            vec2 ab = vec2(shape.x * m.x + shape.y * ray.z, -shape.x * m.y - shape.y * ray.x);
            float c = shape.x * shape.y * ray.y - m.z;
            float a2 = dot(ab, ab);
            float a = sqrt(a2);
            bend.x = clamp(c, -a, a);
            bend.y = sqrt(max(a2 - bend.x * bend.x, 0.0));
            bend.z = c - bend.x;
            vec2 middle = -bend.x / a2 * ab;
            vec2 aside = bend.y / a2 * vec2(ab.y, -ab.x);
            return vec4(middle + aside, middle - aside);
        }

        // Warm-to-cool sweep around the hoop; gold = share of a gilded thread.
        vec3 threadTint(float gold, float sweep) {
            return mix(mix(vCool, vWarm, smoothstep(0.12, 0.88, sweep)), vGold, 0.75 * gold);
        }

        // Every twelfth thread is gilded.
        vec2 gilded(vec2 index) {
            return step(mod(index + 0.5, 12.0), vec2(1.0));
        }

        // Silk has a soft body and a sheen where the thread runs square to mid, half-way between eye and lamp.
        vec3 silk(vec3 tint, float lit, float alongMid) {
            float sheen = 1.0 - alongMid * alongMid;
            sheen *= sheen;
            sheen *= sheen;
            sheen *= sheen;
            sheen *= sheen;
            return (tint * 0.94 + (0.12 * tint + 0.12) * sheen * sheen) * lit;
        }

        // One side of one lattice where the ray crosses it (side 1 near, -1 far): colour and coverage.
        // e is the direction of that place from the spindle's axis.
        vec4 threads(vec3 ray, vec3 mid, vec4 shape, vec2 hue, vec2 e, vec3 bend, float side, float shift, float px, out float depth) {
            // The ray in the plane square to the threads here: out from the axis, and across them.
            vec3 across = vec3(-e.y, shape.x, e.x) * shape.z;
            vec2 d = vec2(dot(ray.xz, e), dot(ray, across));
            vec2 o = vec2(dot(vEye.xz, e) - shape.y, dot(vEye.xyz, across));
            float inv = inversesqrt(dot(d, d));
            d *= inv;
            depth = -dot(d, o) * inv;
            float pixel = depth * px;

            // The threads on either side of the ray and how far from it they run.
            float x = (angleOf(e) - shape.w) / STEP + shift;
            float index = floor(x);
            vec2 turn = (vec2(index, index + 1.0) - x) * STEP;
            vec2 off = (turn * (0.5 * bend.x * turn + side * bend.y) + bend.z) * (shape.z * inv);
            vec2 away = abs(off);
            vec2 cover = max(min(away + 0.5 * pixel, THREAD_R) - max(away - 0.5 * pixel, -THREAD_R), 0.0) / pixel;
            // Where they overlap, the closer one shows.
            float first = clamp(0.5 + 0.5 * (away.y - away.x) / pixel, 0.0, 1.0);
            cover *= vec2(first, 1.0 - first);
            float all = cover.x + cover.y;
            float ends = clamp((HALF_H - abs(vEye.y + depth * ray.y)) / pixel + 0.5, 0.0, 1.0);
            if (all * ends <= 0.0) return vec4(0.0);
            cover /= all;

            // Light on round cords.
            vec2 lamp = vec2(dot(LAMP.xz, e), dot(LAMP, across));
            vec2 bulge = clamp(off / THREAD_R, -1.0, 1.0);
            vec2 facing = bulge * (d.x * lamp.y - d.y * lamp.x) - sqrt(1.0 - bulge * bulge) * dot(d, lamp);
            float lit = dot(cover, 0.38 + 0.62 * max(facing, 0.0));
            float alongMid = (shape.x * (e.y * mid.x - e.x * mid.z) + mid.y) * shape.z;
            vec3 tint = threadTint(dot(cover, gilded(vec2(index, index + 1.0))), 0.5 + 0.5 * dot(e, hue));
            return vec4(silk(tint, lit, alongMid) * mix(1.0, 0.45, smoothstep(-0.6, 0.6, d.x)), all * ends);
        }

        // One brass hoop, wound with the threads that start there. Returns colour and coverage.
        vec4 hoop(vec3 ray, vec3 rd, vec3 mid, bool top, float px, out float depth) {
            vec3 from = vEye.xyz - vec3(0.0, top ? HALF_H : -HALF_H, 0.0);
            depth = 1e3;
            // The ray passes over the circle twice. Go on only if it is near the hoop's height there.
            float a = dot(ray.xz, ray.xz);
            float b = dot(from.xz, ray.xz);
            float chord = sqrt(max(b * b - a * (dot(from.xz, from.xz) - RING_R * RING_R), 0.0));
            vec2 t = vec2(-b - chord, -b + chord) / a;
            vec2 height = from.y + ray.y * t;
            if (min(abs(height.x), abs(height.y)) > 0.06) return vec4(0.0);
            // Closest approach to the near and to the far side: exact for a straight tube, then two
            // Newton steps for the bend, which matter at the ends where the ray runs along the tube.
            float steep = chord * chord / (RING_R * RING_R);
            t = (steep * t - from.y * ray.y) / (steep + ray.y * ray.y + 1e-6);
            vec2 miss;
            for (int i = 0; i < 3; i++) {
                vec2 x = from.x + ray.x * t;
                vec2 z = from.z + ray.z * t;
                vec2 r = sqrt(x * x + z * z);
                height = from.y + ray.y * t;
                miss = r - RING_R;
                if (i == 2) break;
                vec2 climb = (ray.x * x + ray.z * z) / r;
                vec2 slope = climb * climb + ray.y * ray.y + 1e-6;
                t -= (miss * climb + height * ray.y) / max(slope + miss * (a - climb * climb) / r, 0.4 * slope);
            }
            vec2 d = sqrt(miss * miss + height * height);
            bool front = d.x < max(d.y, TUBE);
            depth = front ? t.x : t.y;
            float pixel = depth * px;
            float cover = clamp((TUBE - min(d.x, d.y)) / pixel + 0.5, 0.0, 1.0);
            if (cover <= 0.0) return vec4(0.0);

            // From there back to the surface.
            vec3 off = from + ray * depth;
            vec2 e = normalize(off.xz);
            off.xz -= e * RING_R;
            vec3 tangent = vec3(-e.y, 0.0, e.x);
            vec3 inward = rd - tangent * dot(rd, tangent);
            float sine = max(length(inward), 0.05);
            float into = sqrt(max(TUBE * TUBE - dot(off, off), 0.0)) / sine;
            vec3 n = normalize(off - inward * into);
            depth -= into * dot(rd, ray) / dot(ray, ray);
            e = normalize(from.xz + ray.xz * depth);

            // Polished brass in a dark studio: the lamp's box, a dim ceiling, a dark horizon and the lit floor.
            vec3 brass = mix(uAccent, vec3(1.0, 0.86, 0.60), 0.35);
            vec3 mirror = reflect(rd, n);
            float box = smoothstep(0.84, 0.96, dot(mirror, LAMP));
            vec3 c = brass * (0.05 + 0.44 * smoothstep(-0.05, 1.0, mirror.y) + 0.18 * max(dot(n, LAMP), 0.0))
                + brass * (0.75 * brass + 0.25 * uPrimary) * 0.15 * smoothstep(0.10, 0.70, -mirror.y)
                + mix(brass, vec3(1.0), 0.45) * 1.25 * box;

            // The threads are wound around it.
            vec2 x = (angleOf(e) - (top ? vEnds.xy : vEnds.zw)) / STEP;
            vec2 index = floor(x + 0.5);
            vec2 arc = (x - index) * STEP * RING_R;
            bool isB = abs(arc.y) < abs(arc.x);
            float side = isB ? arc.y : arc.x;
            float along = pixel / sine;
            float wound = max(min(abs(side) + 0.5 * along, THREAD_R) - max(abs(side) - 0.5 * along, -THREAD_R), 0.0) / along;
            c *= 0.55 + 0.45 * smoothstep(0.0, 0.009, abs(side) - THREAD_R);
            if (wound > 0.0) {
                vec3 cord = normalize(n + tangent * clamp(side / THREAD_R, -1.0, 1.0));
                vec2 gold = gilded(index);
                vec3 tint = isB ? threadTint(gold.y, 0.5 - 0.5 * cos(index.y * STEP)) : threadTint(gold.x, 0.5 + 0.5 * cos(index.x * STEP));
                c = mix(c, silk(tint, 0.38 + 0.62 * max(dot(cord, LAMP), 0.0), dot(cross(n, tangent), mid)), wound);
            }
            return vec4(c, cover);
        }

        // Share of the lamp's light that one lattice lets through to a point of the floor. stepX and stepY
        // lead to the neighbouring pixels. The lamp has a size: far up, the half-shadows of neighbouring
        // threads run into each other and leave an even veil.
        float latticeLight(vec3 at, vec2 stepX, vec2 stepY, vec4 shape) {
            vec3 bend;
            vec4 hits = crossings(at, LAMP, shape, bend);
            if (abs(bend.z) > 0.03) return 1.0;
            // Close to the outline neighbouring threads crowd together.
            float gap = STEP * sqrt(bend.y * bend.y + 0.25 * STEP * STEP * bend.x * bend.x);
            float light = 1.0;
            for (int i = 0; i < 2; i++) {
                vec2 e = i == 0 ? hits.xy : hits.zw;
                vec3 across = vec3(-e.y, shape.x, e.x) * shape.z;
                vec2 d = vec2(dot(LAMP.xz, e), dot(LAMP, across));
                vec2 o = vec2(dot(at.xz, e) - shape.y, dot(at, across));
                float inv2 = 1.0 / dot(d, d);
                float away = -dot(d, o) * inv2;
                float y = at.y + away * LAMP.y;
                if (away > 0.0 && abs(y) < HALF_H) {
                    float scale = gap * shape.z * sqrt(inv2);
                    float blur = (0.0022 + 0.007 * away) / scale;
                    vec2 slope = vec2(-shape.x * LAMP.y * e.x - LAMP.z, LAMP.x - shape.x * LAMP.y * e.y);
                    float pixel = 0.3 * (abs(dot(slope, stepX)) + abs(dot(slope, stepY))) / gap;
                    float width = sqrt(blur * blur + pixel * pixel);
                    float x = fract((angleOf(e) - shape.w) / STEP);
                    vec2 q = vec2(x, 1.0 - x) / width;
                    q = exp(-0.5 * q * q);
                    float lines = mix((q.x + q.y) / (width * 2.5066), 1.0, smoothstep(0.35, 0.50, width));
                    float dark = min(1.1 * THREAD_R / scale, 0.45) * lines;
                    light *= 1.0 - min(dark, 0.9) * (1.0 - smoothstep(0.0, 0.03, abs(bend.z))) * smoothstep(0.0, 0.05, HALF_H - abs(y));
                }
            }
            return light;
        }

        // Two threads at the same distance: the nearer one covers the other. Where the lattices touch,
        // neither lies clearly in front. Adds their light to col and returns how much view they leave.
        float weave(vec4 a, vec4 b, float depthA, float depthB, float clear, inout vec3 col) {
            float aFirst = smoothstep(-0.008, 0.008, depthB - depthA);
            col += clear * (a.rgb * a.a * (1.0 - (1.0 - aFirst) * b.a) + b.rgb * b.a * (1.0 - aFirst * a.a));
            return clear * (1.0 - a.a) * (1.0 - b.a);
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            float px = pixelSize();
            vec2 uv = pBase + vec2(0.0, 0.06 * portraitBias());
            vec3 ray = vAhead.xyz + vRight.xyz * uv.x + vUp.xyz * uv.y;
            vec3 rd = normalize(ray);
            vec3 mid = normalize(LAMP - rd);

            // Pluck: touches ripple the threads sideways.
            float pluck = 0.0;
            vec3 touch = vec3(0.0);
            if (uRippleCount > 0) {
                vec2 sp = toScreenCentered(vUv);
                touch = applyTouchRipples(sp) * 0.30;
                for (int i = 0; i < 4; i++) {
                    if (i >= uRippleCount) break;
                    vec4 r = uRipples[i];
                    float d = length(sp - r.xy);
                    pluck += sin(d * 34.0 - r.z * 15.0) * exp(-d * 4.5 - r.z * 1.9) * r.w * 0.9;
                }
            }

            // A lattice shows half a thread beyond its outline.
            float reach = 0.012 + 4.0 * px;
            vec3 bendA;
            vec3 bendB;
            vec4 atA = crossings(vEye.xyz, ray, vShapeA, bendA);
            vec4 atB = crossings(vEye.xyz, ray, vShapeB, bendB);
            bool seeA = abs(bendA.z) < reach;
            bool seeB = abs(bendB.z) < reach;

            // Front to back: col is the light so far, clear what is left of the view.
            vec3 col = vec3(0.0);
            float ringDepth;
            float depthA = 1e3;
            float depthB = 1e3;
            vec4 ring = hoop(ray, rd, mid, uv.y > 0.0, px, ringDepth);
            vec4 a = vec4(0.0);
            vec4 b = vec4(0.0);
            if (seeA) a = threads(ray, mid, vShapeA, vHue.xy, atA.xy, bendA, 1.0, pluck, px, depthA);
            if (seeB) b = threads(ray, mid, vShapeB, -vHue.zw, atB.xy, bendB, 1.0, pluck, px, depthB);
            a.a *= depthA > ringDepth ? 1.0 - ring.a : 1.0;
            b.a *= depthB > ringDepth ? 1.0 - ring.a : 1.0;
            float clear = weave(a, b, depthA, depthB, 1.0, col);
            col += clear * ring.rgb * ring.a;
            clear *= 1.0 - ring.a;

            if (clear > 0.01 && (seeA || seeB)) {
                a = vec4(0.0);
                b = vec4(0.0);
                if (seeA) a = threads(ray, mid, vShapeA, vHue.xy, atA.zw, bendA, -1.0, pluck, px, depthA);
                if (seeB) b = threads(ray, mid, vShapeB, -vHue.zw, atB.zw, bendB, -1.0, pluck, px, depthB);
                clear = weave(a, b, depthA, depthB, clear, col);
            }

            if (clear > 0.01) {
                // Studio void with a soft pool behind the sculpture.
                float pool = exp(-length((uv - vec2(0.03, 0.12)) * vec2(1.10, 0.60)) * 1.7);
                vec3 back = uBg * (0.55 + 0.45 * smoothstep(-0.25, 0.45, rd.y));
                back += mix(uSecondary, uPrimary, 0.30) * pool * 0.075;

                // Floor: a pool of lamplight that carries the shadow, fading into the void.
                if (ray.y < -1e-3) {
                    float away = (FLOOR_Y - vEye.y) / ray.y;
                    float haze = smoothstep(4.0, 9.5, away * length(ray));
                    if (haze < 1.0) {
                        vec3 at = vEye.xyz + ray * away;
                        vec2 spot = at.xz - vec2(0.35, 0.30);
                        float light = exp(-dot(spot, spot) * 0.55);
                        vec2 stepX = px * away * vRight.xz;
                        vec2 stepY = px * away * (vUp.xz - ray.xz * (vUp.y / ray.y));
                        light *= latticeLight(at, stepX, stepY, vShapeA) * latticeLight(at, stepX, stepY, vShapeB);
                        // Both hoops.
                        vec2 top = at.xz + LAMP.xz * ((HALF_H - FLOOR_Y) / LAMP.y);
                        vec2 bottom = at.xz + LAMP.xz * ((-HALF_H - FLOOR_Y) / LAMP.y);
                        light *= 1.0 - 0.28 * (1.0 - smoothstep(TUBE, 0.10, abs(length(top) - RING_R)));
                        light *= 1.0 - 0.75 * (1.0 - smoothstep(TUBE * 0.5, TUBE + 0.016, abs(length(bottom) - RING_R)));
                        back = mix(uBg * 0.70 + mix(uPrimary, uAccent, 0.55) * 0.16 * light, back, haze);
                    }
                }
                col += clear * back;
            }

            fragColor = vec4(finalizeColor(col + touch, pBase), 1.0);
        }
    """)

    /**
     * 3. Brass Choir
     * Rows are walked front to back, only through the slab the beads can reach, with one exact
     * ray/sphere test each, composited with analytic edge coverage. Every bead only rises and falls
     * on its wire; a 96 second loop cross-fades four movements (a radial swell, a two-armed spiral,
     * crossing tides and a unison breath) so the field always reads as one calm, legible surface.
     * The brass mirrors a small studio and the beads next to it. Touches drop a ring wave into the
     * field. A coarse layer drawn first holds the height of every bead and their shadows on the floor.
     */
    val BRASS_CHOIR_VERT = AetherShaders.vertex("""
        flat out vec3 vEye;
        flat out vec3 vAhead;     // view axis times focal length
        flat out vec3 vRight;
        flat out vec3 vUp;
        flat out vec4 vChoir;     // share of each movement
        flat out vec4 vTouch[4];  // where a touch landed on the field, its age and strength

        const float NZ = 19.0;
        const float SPACING = 0.17;
        const float LOOP = 96.0;

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            // Four movements, a quarter of the loop each, cross-fading into one another.
            float ph = fract(uTime / LOOP) * 4.0;
            vec4 away = abs(mod(vec4(ph) - vec4(0.5, 1.5, 2.5, 3.5) + 2.0, 4.0) - 2.0);
            vec4 share = 1.0 - smoothstep(vec4(0.35), vec4(0.85), away);
            vChoir = share / dot(share, vec4(1.0));

            float zc = (NZ - 1.0) * SPACING * 0.5;
            float yaw = -uParallax.x * 0.30 + 0.05 * sin(uTime * 0.047);
            float pitch = 0.52 + uParallax.y * 0.12;
            vec3 back = vec3(sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch));
            vEye = vec3(0.0, -0.06, zc - 0.20) + 2.45 * back;
            vAhead = -1.6 * back;
            vRight = vec3(cos(yaw), 0.0, sin(yaw));
            vUp = cross(-back, vRight);

            // Touches land on the bead plane and drop a ring wave into the field.
            float lift = 0.02 * smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            for (int i = 0; i < 4; i++) {
                vTouch[i] = vec4(0.0);
                vec4 r = uRipples[i];
                if (r.w > 0.001 && r.z >= 0.0 && r.z <= 2.2) {
                    vec2 at = (r.xy - uOffset) / max(uZoom, 0.35) + vec2(0.0, lift);
                    vec3 ray = vAhead + vRight * at.x + vUp * at.y;
                    vec3 hit = vEye + ray * (-vEye.y / min(ray.y, -0.03));
                    vTouch[i] = vec4(hit.x, hit.z - zc, r.z, r.w * exp(-r.z * 1.3));
                }
            }
        }
    """)

    // What both passes of Brass Choir share.
    private val BRASS_CHOIR_FIELD = """
        flat in vec3 vEye;
        flat in vec3 vAhead;
        flat in vec3 vRight;
        flat in vec3 vUp;
        flat in vec4 vChoir;
        flat in vec4 vTouch[4];

        const float NX = 13.0;
        const float NZ = 19.0;
        const float SPACING = 0.17;
        const float FIELD_Z = 1.53;      // middle of the field
        const float BEAD_R = 0.056;
        const float AMP = 0.17;
        const float FLOOR_Y = -0.90;
        const vec3 LAMP = vec3(-0.25007, 0.92025, 0.30008);

        vec3 viewRay() {
            vec2 uv = toCentered(vUv) + vec2(0.0, 0.02 * portraitBias());
            return vAhead + vRight * uv.x + vUp * uv.y;
        }

        // Where bead (i, j) of the field hangs, seen from above.
        vec2 beadAt(vec2 cell) {
            return (cell - vec2((NX - 1.0) * 0.5, 0.0)) * SPACING;
        }
    """.trimIndent()

    private fun composeChoir(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + ATELIER_HELPERS + "\n" + BRASS_CHOIR_FIELD + "\n" + body.trimIndent()

    internal val BRASS_CHOIR_SOFT = SoftLayer(4, composeChoir("""
        // Height of the bead hanging at p (relative to the field centre).
        float choir(vec2 p, float t) {
            float r = length(p * vec2(1.0, 0.8));
            float h = 0.0;
            if (vChoir.x > 0.001) h += vChoir.x * cos(6.5 * r - 1.2 * t) * (0.6 + 0.4 * exp(-r));
            if (vChoir.y > 0.001) h += vChoir.y * cos(5.0 * r - 2.0 * atan(p.y, p.x + 1e-5) - 0.9 * t);
            if (vChoir.z > 0.001) h += vChoir.z * 0.62 * (cos(dot(p, vec2(2.6, 1.1)) - 0.8 * t) + cos(dot(p, vec2(-1.4, 2.5)) + 0.6 * t));
            if (vChoir.w > 0.001) h += vChoir.w * (0.85 * sin(0.55 * t) + 0.15 * cos(3.0 * r - 0.7 * t));
            h *= AMP;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                vec4 touch = vTouch[i];
                float front = length(p - touch.xy) - touch.z * 1.3;
                h += AMP * 0.9 * touch.w * sin(front * 14.0) * exp(-abs(front) * 4.0);
            }
            return h;
        }

        float beadHeight(vec2 cell) {
            return choir(beadAt(cell) - vec2(0.0, FIELD_Z), uTime);
        }

        void main() {
            // Alpha: the first texels list the height of every bead, column i, row j.
            vec2 texel = floor(gl_FragCoord.xy);
            float height = texel.x < NX && texel.y < NZ ? beadHeight(texel) : 0.0;

            // Red: how much lamplight the beads leave on the floor.
            float light = 1.0;
            vec3 ray = viewRay();
            float far = (FLOOR_Y - vEye.y) / min(ray.y, -1e-3);
            if (ray.y < -1e-3 && far < 7.0) {
                // Seen along the light, from the plane in which the beads swing.
                vec2 at = vEye.xz + ray.xz * far + LAMP.xz * (-FLOOR_Y / LAMP.y);
                vec2 grid = at / SPACING + vec2((NX - 1.0) * 0.5, 0.0);
                if (all(greaterThan(grid, vec2(-1.5))) && all(lessThan(grid, vec2(NX, NZ) + 0.5))) {
                    vec2 first = floor(grid);
                    for (int k = 0; k < 4; k++) {
                        vec2 cell = first + vec2(float(k & 1), float(k >> 1));
                        if (cell.x >= 0.0 && cell.y >= 0.0 && cell.x < NX && cell.y < NZ) {
                            float h = beadHeight(cell);
                            float d = length(at - beadAt(cell) + LAMP.xz * (h / LAMP.y)) / SPACING;
                            // The higher the bead, the wider and paler its shadow.
                            float wide = 0.50 + 0.9 * h;
                            float core = 1.0 - smoothstep(0.02, wide, d);
                            light *= 1.0 - (0.36 - 0.5 * h) * core;
                        }
                    }
                    vec2 outside = max(max(-grid, grid - vec2(NX - 1.0, NZ - 1.0)), 0.0);
                    light *= 1.0 - 0.12 * (1.0 - smoothstep(0.0, 1.4, length(outside)));
                }
            }
            fragColor = vec4(light, light, light, height);
        }
    """))

    val BRASS_CHOIR_FRAG = composeChoir("""
        uniform highp sampler2D uSoft;

        float beadHeight(vec2 cell) {
            return texelFetch(uSoft, ivec2(cell), 0).a;
        }

        // Dark gallery seen in the brass: a warm dome overhead, a round softbox (the key), a slim
        // strip light to the right, a dim horizon band and the lamplit floor below.
        vec3 studio(vec3 r, vec3 warm) {
            float box = smoothstep(0.90, 0.955, dot(r, LAMP));
            float strip = smoothstep(0.20, 0.35, r.y) * (1.0 - smoothstep(0.03, 0.07, abs(r.x - 0.55)));
            return uBg * 0.5 + warm * (0.55 * smoothstep(0.0, 0.95, r.y) + 0.35 * (1.0 - smoothstep(-0.7, -0.05, r.y)))
                + mix(uAccent, vec3(1.0), 0.35) * box * 1.8 + uAccent * strip * 0.6
                + uSecondary * 0.25 * exp(-abs(r.y + 0.02) * 8.0);
        }

        // The bead at centre c, seen in the mirror from p along r: x = share of the view it hides, yz = how
        // much of the warm dome and of the lamp it sends back. spread = how fast the view of one pixel widens.
        vec3 mirrored(vec3 p, vec3 r, vec3 c, float spread) {
            vec3 to = c - p;
            float along = dot(to, r);
            float d2 = dot(to, to) - along * along;
            float blur = along * spread;
            float outer = BEAD_R + blur;
            if (along <= 0.0 || d2 >= outer * outer) return vec3(0.0);
            float inner = max(BEAD_R - blur, 0.0);
            float hide = (1.0 - smoothstep(inner, outer, sqrt(max(d2, 0.0)))) * min(BEAD_R / blur, 1.0);
            vec3 n = (r * (along - sqrt(max(BEAD_R * BEAD_R - d2, 0.0))) - to) / BEAD_R;
            vec3 r2 = reflect(r, n);
            float soft = 0.05 + 2.0 * blur / BEAD_R;
            return vec3(hide, 0.55 * smoothstep(0.0, 0.95, r2.y) + 0.30 * smoothstep(0.05, 0.7, -r2.y),
                smoothstep(0.905 - soft, 0.905 + soft, dot(r2, LAMP)) * min(0.05 / soft + 0.2, 1.0));
        }

        vec3 shadeBrass(vec3 p, vec3 n, vec3 rd, vec2 cell, float detail, float spread) {
            vec3 f0 = mix(uPrimary, vec3(1.0, 0.92, 0.78), 0.18);
            vec3 warm = mix(uPrimary, uAccent, 0.5);
            vec3 r = reflect(rd, n);
            float rim = 1.0 - clamp(dot(n, -rd), 0.0, 1.0);
            float rim2 = rim * rim;
            vec3 seen = studio(r, warm);
            float spark = dot(r, LAMP);
            spark = spark > 0.97 ? pow(spark, 220.0) * detail : 0.0;

            // Its neighbours in the direction it mirrors: beside, behind and across.
            if (detail > 0.0 && abs(r.y) < 0.75) {
                vec2 next = vec2(r.x < 0.0 ? -1.0 : 1.0, r.z < 0.0 ? -1.0 : 1.0);
                spread /= max(1.0 - rim, 0.15);
                float open = 1.0;
                vec3 beads = vec3(0.0);
                for (int k = 0; k < 3; k++) {
                    vec2 other = cell + (k == 0 ? vec2(next.x, 0.0) : k == 1 ? vec2(0.0, next.y) : next);
                    // Seen from above, does the view pass over that bead at all?
                    vec2 at = beadAt(other);
                    vec2 to = at - p.xz;
                    float beside = to.x * r.z - to.y * r.x;
                    float reach = BEAD_R + 0.3 * spread;
                    if (beside * beside < reach * reach && other.x >= 0.0 && other.y >= 0.0 && other.x < NX && other.y < NZ) {
                        vec3 m = mirrored(p, r, vec3(at.x, beadHeight(other), at.y), spread);
                        beads += open * m.x * (warm * m.y + mix(uAccent, vec3(1.0), 0.35) * 1.5 * m.z);
                        open *= 1.0 - m.x;
                    }
                }
                seen = mix(seen, seen * open + beads * f0, detail);
                spark *= open;
            }
            return seen * (f0 + (1.0 - f0) * rim2 * rim2 * rim) + spark * mix(uAccent, vec3(1.0), 0.6) * 4.0;
        }

        void main() {
            vec3 ro = vEye;
            // Greatest height of a bead: two opposing tides reach 2 * 0.62.
            float reach = AMP * 1.24;
            for (int i = 0; i < 4; i++) {
                if (i >= uRippleCount) break;
                reach += AMP * 0.9 * vTouch[i].w;
            }
            vec3 rd = normalize(viewRay());
            float pixel = pixelSize() / 1.6;

            vec3 acc = vec3(0.0);
            float alpha = 0.0;
            vec3 wireCol = mix(uAccent, vec3(0.85), 0.4) * 0.40;
            // Rows between the place where the ray comes down to the wires and the one where it leaves the beads.
            float first = 0.0;
            float last = NZ - 1.0;
            float perRow = rd.y / rd.z;
            if (rd.y < -1e-3) {
                first = max(ceil((ro.z + (reach + 0.5 - ro.y) / perRow) / SPACING), 0.0);
                last = min(floor((ro.z + (-reach - BEAD_R * 1.7 - ro.y) / perRow) / SPACING), last);
            }
            // The ray meets row after row at even steps: x = distance, y = column, z = height.
            vec3 perZ = vec3(1.0, rd.x / SPACING, rd.y) / rd.z;
            vec3 at = vec3(0.0, ro.x / SPACING + (NX - 1.0) * 0.5, ro.y) + perZ * (first * SPACING - ro.z);
            perZ *= SPACING;
            // How far beside its row's plane, and above or below it, a ray may pass and still touch a bead.
            float slant = sqrt(1.0 + rd.x * rd.x / (rd.z * rd.z));
            float upright = 1.0 / max(rd.z - pixel, 1e-4);
            for (int k = 0; k < 19; k++) {
                float j = first + float(k);
                if (j > last || alpha > 0.985) break;
                float tz = at.x;
                float height = at.z;
                float i = floor(at.y + 0.5);
                float beside = abs(at.y - i) * SPACING;
                at += perZ;
                float foot = tz * pixel;
                bool nearWire = beside < foot + 0.0007 && height > -reach;
                bool nearBead = beside < BEAD_R * slant + foot && abs(height) <= reach + (BEAD_R + foot + 0.001) * upright;
                if ((nearWire || nearBead) && tz > 0.0 && i >= 0.0 && i < NX) {
                    vec2 cell = vec2(i, j);
                    vec2 place = beadAt(cell);
                    vec3 c = vec3(place.x, beadHeight(cell), place.y);
                    float haze = smoothstep(2.8, 5.8, tz) * 0.85;

                    // Hairline suspension wire, fading into the dark above.
                    float above = height - c.y;
                    if (nearWire && above > BEAD_R * 0.6) {
                        float wa = clamp(0.0014 / foot, 0.0, 0.18) * (1.0 - smoothstep(0.0, foot, beside - 0.0007));
                        wa *= exp(-above * 2.6) * (1.0 - smoothstep(0.20, 0.50, above)) * (1.0 - haze);
                        acc += (1.0 - alpha) * wa * wireCol;
                        alpha += (1.0 - alpha) * wa;
                    }

                    vec3 oc = c - ro;
                    float b = dot(oc, rd);
                    float d2 = max(dot(oc, oc) - b * b, 0.0);
                    float d = sqrt(d2);
                    float fp = b * pixel * 0.9;
                    if (nearBead && d < BEAD_R + fp) {
                        float a = 1.0 - smoothstep(BEAD_R - fp, BEAD_R + fp, d);
                        vec3 p = rd * (b - sqrt(max(BEAD_R * BEAD_R - d2, 0.0))) - oc;
                        vec3 n = normalize(p);
                        // Gallery spot: the centre of the choir is lit, its edges sink into shadow.
                        vec2 off = (c.xz - vec2(0.0, FIELD_Z - 0.15)) * vec2(0.85, 0.55);
                        float spot = mix(0.30, 1.0, exp(-dot(off, off) * 1.6));
                        float detail = smoothstep(9.0, 22.0, BEAD_R / fp) * (1.0 - haze);
                        vec3 brass = shadeBrass(c + p, n, rd, cell, detail, 1.2 * fp / BEAD_R);
                        acc += (1.0 - alpha) * a * mix(brass * spot, uBg * 0.35, haze);
                        alpha += (1.0 - alpha) * a;
                    }
                }
            }

            vec3 col = acc;
            if (alpha < 0.995) {
                // Gallery floor with a warm pool and the beads' soft shadows riding the wave.
                vec3 back = uBg * 0.45;
                if (rd.y < -1e-3) {
                    float far = (FLOOR_Y - ro.y) / rd.y;
                    vec2 at = (ro.xz + rd.xz * far - vec2(0.0, FIELD_Z)) * vec2(0.50, 0.36);
                    float pool = exp(-dot(at, at) * 2.0);
                    vec3 lit = (uBg * 0.65 + mix(uPrimary, uAccent, 0.35) * pool * 0.20) * textureLod(uSoft, vUv, 0.0).r;
                    back = mix(lit, back, smoothstep(5.0, 9.0, far));
                }
                col += (1.0 - alpha) * back;
            }
            if (uRippleCount > 0) col += applyTouchRipples(toScreenCentered(vUv)) * 0.20;
            fragColor = vec4(finalizeColor(col, toCentered(vUv)), 1.0);
        }
    """)
}
