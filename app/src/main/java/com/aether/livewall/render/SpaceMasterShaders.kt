package com.aether.livewall.render

/**
 * Second-generation sci-fi space shaders for OpenGL ES 3.0:
 * 1. Carina Cliffs: multi-plane fractal star-forming nebula cliffs, overhanging dust spire,
 *    detached Bok globules, analytical gradient ionization rims, volumetric rays & 6-point JWST stars.
 * 2. Sovereign Rift: ray-traced brutalist megastructure canyon
 *    flythrough with beveled armor hulls, micro-window decks, crimson plasma conduits, and shuttles.
 * 3. Kepler Dawn: pole-free 3D ray-sphere low-orbit exoplanet limb at sunrise with rotating
 *    storm clouds casting shadows onto night-side city webs, Rayleigh halo, and orbital aurora.
 *
 * Each shader builds on [AetherShaders.COMMON_HEADER] so every palette, X/Y offset, zoom,
 * parallax, ripple, intensity, dim, and vignette control works uniformly.
 */
object SpaceMasterShaders {

    private val SPACE_HELPERS = """
        const float PI = 3.14159265;
        const float TAU = 6.28318530;

        mat2 rot2(float a) {
            float c = cos(a);
            float s = sin(a);
            return mat2(c, -s, s, c);
        }

        float gauss(float x) {
            return exp(-x * x);
        }

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

        float hash31(vec3 p3) {
            p3 = fract(p3 * 0.1031);
            p3 += dot(p3, p3.zyx + 31.32);
            return fract((p3.x + p3.y) * p3.z);
        }

        float noise3(vec3 p) {
            vec3 i = floor(p);
            vec3 f = fract(p);
            vec3 u = f * f * (3.0 - 2.0 * f);
            float n000 = hash31(i + vec3(0.0, 0.0, 0.0));
            float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
            float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
            float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
            float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
            float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
            float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
            float n111 = hash31(i + vec3(1.0, 1.0, 1.0));
            float nx00 = mix(n000, n100, u.x);
            float nx10 = mix(n010, n110, u.x);
            float nx01 = mix(n001, n101, u.x);
            float nx11 = mix(n011, n111, u.x);
            return mix(mix(nx00, nx10, u.y), mix(nx01, nx11, u.y), u.z);
        }

        float portraitBias() {
            return smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
        }

        // Crisp multi-temperature star layer with natural blackbody color variety.
        vec3 spaceStarLayer(vec2 uv, float density, float t, float seed, float threshold) {
            vec2 q = uv * density;
            vec2 id = floor(q) + seed;
            vec2 gv = fract(q) - 0.5;
            float n = hash21(id);
            if (n < threshold) return vec3(0.0);
            vec2 off = (vec2(hash21(id + 5.7), hash21(id + 13.3)) - 0.5) * 0.72;
            float d = length(gv - off);
            float tw = 0.65 + 0.35 * sin(t * (1.2 + fract(n * 23.0) * 2.4) + n * 51.0);
            float mag = smoothstep(threshold, 1.0, n);
            float sharpness = mix(58.0, 24.0, mag);
            float core = exp(-d * sharpness) * (0.38 + 1.05 * mag) * tw;
            float temp = fract(n * 37.0);
            vec3 tint = mix(vec3(0.72, 0.88, 1.0), vec3(1.0, 0.96, 0.88), smoothstep(0.15, 0.65, temp));
            tint = mix(tint, vec3(1.0, 0.78, 0.58), smoothstep(0.72, 0.98, temp));
            return tint * core;
        }
    """.trimIndent()

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + SPACE_HELPERS + "\n" + body.trimIndent()

    /**
     * 1. Carina Cliffs: Sculpted Star-Forming Nebula Spires
     * Asymmetric sweeping cosmic dust cliffs + eroded central-left nebula pillar + detached dark
     * Bok globules backlit by an upper-right O-type supergiant cluster with razor-crisp fractal
     * photo-evaporative rims, internal lacy filaments, volumetric rays, and 6-point JWST stars.
     */
    val CARINA_CLIFFS_FRAG = compose("""
        float nebulaFbm5(vec2 p) {
            float v = 0.0;
            float a = 0.50;
            mat2 m = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 5; i++) {
                v += a * noise(p);
                p = m * p * 2.05 + vec2(11.3, 27.9);
                a *= 0.50;
            }
            return v;
        }

        // Sharp billowy ridged-turbulence for JWST-style cauliflower gas sculpture.
        float nebulaBillow(vec2 p) {
            float v = 0.0;
            float a = 0.52;
            mat2 m = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 4; i++) {
                float n = 1.0 - abs(noise(p) * 2.0 - 1.0);
                v += a * n * n;
                p = m * p * 2.12 + vec2(17.7, 9.3);
                a *= 0.48;
            }
            return v;
        }

        // Far receding cosmic dust wall arching high on the right side of the ionized cavity.
        float farCliffField(vec2 q, float t) {
            vec2 flow = vec2(t * 0.014, -t * 0.018);
            float diagShelf = -0.06 + 0.44 * q.x + 0.16 * gauss((q.x - 0.30) * 4.5);
            float crag = 0.22 * gauss((q.x - 0.08) * 6.8);
            // Noise raises the shelf by at most 0.21. Above this bound even
            // the far mist is below its existing cutoff, so skip all octaves.
            if (diagShelf + crag - q.y < -0.54) return -1.0;
            float w1 = nebulaFbm5(q * 3.0 + flow + vec2(3.1, 7.4));
            float w2 = nebulaBillow(q * 6.8 + vec2(w1 * 1.35, -w1 * 0.95) - flow * 0.8);
            float micro = noise(q * 24.0 + vec2(w2 * 2.2, -t * 0.035));
            float h = diagShelf + crag + (w1 - 0.5) * 0.24 + (w2 - 0.48) * 0.16 + (micro - 0.5) * 0.04;
            return h - q.y;
        }

        // Hero foreground sculpted cosmic cliff + bold leaning Pillar of Creation spire + Bok globules.
        float heroCliffField(vec2 q, float t) {
            vec2 flow = vec2(-t * 0.012, -t * 0.018);
            // Sweeping diagonal lower-left cliff bank climbing toward a dramatic leaning spire
            float baseBank = -0.16 - 0.26 * q.x + 0.14 * gauss((q.x - 0.38) * 3.6);
            // Leaning towering eroded nebula pillar reaching boldly toward the upper star cluster
            float leanX = q.x + 0.20 - 0.13 * clamp(q.y + 0.15, -0.4, 0.8);
            float pillar = 0.64 * gauss(leanX * 5.2) * smoothstep(-0.35, 0.15, q.y + 0.45);
            // Secondary overhanging crag on mid-right for rich canyon depth
            float rightCrag = 0.34 * gauss((q.x - 0.35 + 0.06 * q.y) * 4.6);

            // Include the noise envelope and evaporation band around both the
            // main bank and the two detached globules before rejecting empty sky.
            vec2 b1 = (q - vec2(-0.02, 0.36)) * vec2(1.15, 1.55);
            vec2 b2 = (q - vec2(0.14, 0.21)) * vec2(1.4, 1.1);
            float bank = baseBank + pillar + rightCrag;
            if (bank - q.y < -0.40 && dot(b1,b1) > 0.09 && dot(b2,b2) > 0.075) return -1.0;
            if (bank - q.y > 1.10) return bank - q.y;

            // Multi-scale domain-warped cauliflower cloud sculpting
            float w1 = nebulaFbm5(q * 3.4 + flow + vec2(14.2, 5.1));
            float w2 = nebulaBillow(q * 7.8 + vec2(w1 * 1.45, -w1 * 1.10) + flow * 0.6);
            float w3 = nebulaBillow(q * 16.5 - vec2(w2 * 1.2, t * 0.03));
            float h = bank
                + (w1 - 0.5) * 0.20 + (w2 - 0.5) * 0.135 + (w3 - 0.5) * 0.048;
            float dCliff = h - q.y;

            // Two detached floating dark Bok globules (tiny sunlit dust islands off the spire tip)
            float dBok1 = 0.068 + (w2 - 0.5) * 0.045 - length(b1);
            float dBok2 = 0.046 + (w3 - 0.5) * 0.032 - length(b2);

            return max(dCliff, max(dBok1, dBok2));
        }

        // Razor-sharp 6-point JWST hexagonal diffraction optics with delicate spectral fringe.
        vec3 jwstStar(vec2 p, vec2 pos, float scale, float t, float phase, vec3 tint) {
            vec2 d = (p - pos) / max(scale, 0.005);
            float r = length(d);
            if (r > 3.8) return vec3(0.0);
            float tw = 0.90 + 0.10 * sin(t * 2.2 + phase);
            float core = exp(-r * 34.0) * 2.4 + exp(-r * 8.5) * 0.38;
            vec2 d1 = rot2(0.16) * d;
            vec2 d2 = rot2(0.16 + PI / 3.0) * d;
            vec2 d3 = rot2(0.16 + 2.0 * PI / 3.0) * d;
            float s1 = exp(-abs(d1.y) * 92.0) * exp(-abs(d1.x) * 1.35);
            float s2 = exp(-abs(d2.y) * 92.0) * exp(-abs(d2.x) * 1.35);
            float s3 = exp(-abs(d3.y) * 92.0) * exp(-abs(d3.x) * 1.35);
            float spikes = (s1 + s2 + s3) * 0.72;
            // Secondary subtle vertical/horizontal flare glint
            vec3 specTint = mix(vec3(1.0, 0.99, 0.96), tint, clamp(r * 0.55, 0.0, 1.0));
            return (vec3(1.0, 0.99, 0.97) * core + specTint * spikes) * tw;
        }

        void main() {
            float t = uTime * 0.55;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.12;
            vec2 p = pBase - vec2(0.0, mix(0.04, 0.14, portraitBias()));

            vec2 starCluster = vec2(0.14, 0.54) - par * 0.045;
            vec2 toStar = starCluster - p;
            float distStar = length(toStar);
            vec2 lightDir = toStar / max(distStar, 0.001);

            // 1. Deep interstellar sapphire-black void & ionized H-II emission cavity
            vec2 skyP = p + par * 0.028;
            float cavityGlow = exp(-distStar * 1.85);
            float wideGlow = exp(-distStar * 0.95);
            vec3 col = uBg * 0.42;
            // The pillar is opaque inside its narrow antialiasing band. Resolve its
            // coverage first so the entire sky and back ridge can sleep underneath.
            vec2 qNear = p + par * 0.135;
            float dNear = heroCliffField(qNear, t);
            if (dNear < 0.006) {
                float skyFil1 = nebulaFbm5(skyP * 3.6 + vec2(t * 0.018, -t * 0.012));
                float skyFil2 = nebulaBillow(skyP * 7.2 - vec2(skyFil1 * 1.1, t * 0.025));

                // Rich deep-space contrast: dark outer zenith corners, glowing turquoise cavity around the cluster
                col += uPrimary * (0.26 * cavityGlow + 0.14 * skyFil1 * wideGlow + 0.16 * skyFil2 * cavityGlow);
                col += mix(uPrimary, uAccent, 0.48) * pow(skyFil2, 1.8) * cavityGlow * 0.22;
                col += uSecondary * smoothstep(0.45, 0.88, skyFil1) * wideGlow * 0.10;

                // Delicate crepuscular light shafts streaming down from the O-star nursery
                float ang = atan(p.y - starCluster.y, p.x - starCluster.x);
                float rayN = noise(vec2(ang * 8.5 + 1.4, distStar * 1.2 - t * 0.055)) * 0.65
                    + noise(vec2(ang * 19.0 - 3.2, distStar * 2.1 - t * 0.085)) * 0.35;
                float rays = pow(clamp(rayN, 0.0, 1.0), 2.8) * exp(-distStar * 1.35);
                col += mix(uPrimary, uAccent, 0.50) * rays * 0.44;

                // Crisp dense deep-space starfield behind the cliffs
                col += spaceStarLayer(skyP, 13.0, uTime, 1.7, 0.75) * 1.05;
                col += spaceStarLayer(skyP + vec2(0.31, -0.19), 24.0, uTime * 0.8, 19.3, 0.83) * 0.72;
                col += spaceStarLayer(skyP - vec2(0.17, 0.29), 42.0, uTime * 0.6, 53.7, 0.89) * 0.42;

                // 2. Far backlit cosmic cliff ridge with wispy cyan evaporation mist
                vec2 qFar = p + par * 0.072;
                float dFar = farCliffField(qFar, t);
                float farMist = exp(-abs(dFar + 0.042) * 20.0) * smoothstep(0.05, -0.015, dFar);
                if (farMist > 0.004) {
                    float mw = nebulaBillow(qFar * 11.0 - lightDir * t * 0.32);
                    col += mix(uPrimary, uAccent, 0.30) * farMist * (0.35 + 0.95 * mw) * 0.36;
                }
                if (dFar > -0.015) {
                    float maskFar = smoothstep(-0.010, 0.008, dFar);
                    float dFarLit = farCliffField(qFar + lightDir * 0.015, t);
                    float rimFar = clamp((dFar - dFarLit) * 26.0, 0.0, 1.3);
                    float edgeFar = exp(-max(dFar, 0.0) * 58.0);
                    float sssFar = exp(-max(dFar, 0.0) * 9.0);
                    float lacy = nebulaBillow(qFar * 11.5 + vec2(t * 0.012, -t * 0.016));
                    float darkLane = smoothstep(0.35, 0.75, nebulaFbm5(qFar * 14.0 + vec2(2.3, 8.1)));

                    vec3 farCore = mix(uBg * 0.30, uSecondary * 0.16, lacy * (1.0 - 0.55 * darkLane));
                    vec3 farGlow = mix(uSecondary * 1.05, uAccent * 0.82, rimFar * 0.5) * sssFar * (0.38 + 0.85 * lacy);
                    vec3 farRim = mix(uAccent, vec3(1.0, 0.98, 0.92), 0.62) * edgeFar * (0.35 + 1.35 * rimFar) * (0.55 + 0.85 * cavityGlow);
                    col = mix(col, farCore + farGlow * 0.72 + farRim * 0.95, maskFar * 0.96);
                }
            }

            // 3. Foreground sculpted hero cosmic pillar, diagonal cliff & Bok globules
            // Photo-evaporative ionized gas streamers peeling off the backlit spire edges
            float evapBand = exp(-abs(dNear + 0.022) * 32.0) * smoothstep(0.03, -0.012, dNear);
            if (evapBand > 0.004) {
                float evCurl = nebulaBillow(qNear * 16.0 - lightDir * t * 0.45 + vec2(4.1, 7.9));
                col += mix(uPrimary, vec3(0.92, 0.99, 1.0), 0.52) * evapBand * (0.35 + 1.05 * evCurl) * 0.58;
            }

            if (dNear > -0.012) {
                float maskNear = smoothstep(-0.006, 0.006, dNear);
                // The two directional samples contribute only through decaying rim
                // terms. Deep in the bank their strongest weight is below 0.006.
                float slopeLit = 0.0;
                float ridgeRelief = 0.0;
                if (dNear < 0.72) {
                    float dLit = heroCliffField(qNear + lightDir * 0.013, t);
                    float dSide = heroCliffField(qNear + vec2(-lightDir.y, lightDir.x) * 0.013, t);
                    slopeLit = clamp((dNear - dLit) * 34.0, 0.0, 1.6);
                    ridgeRelief = clamp(abs(dNear - dSide) * 26.0, 0.0, 1.2);
                }

                // Crisp internal dust-pillar filaments, dark molecular veins & backlit subsurface coral
                float filA = nebulaBillow(qNear * 12.5 - vec2(t * 0.010, t * 0.014));
                float filB = nebulaFbm5(qNear * 22.0 + vec2(filA * 1.4, -t * 0.02));
                float darkDust = smoothstep(0.40, 0.80, filB);
                float depthFade = exp(-max(dNear, 0.0) * 7.2);
                float razorRim = exp(-max(dNear, 0.0) * 78.0);
                float subRim = exp(-max(dNear, 0.0) * 24.0);

                // Deep obsidian-crimson core with lacy lit dust tendrils inside
                vec3 deepCore = mix(uBg * 0.18, uSecondary * 0.12, filA * (1.0 - 0.7 * darkDust));
                // Warm copper-rose backlit cloud folds carved by slopeLit & ridgeRelief
                vec3 warmLobes = mix(uSecondary * 1.15, mix(uSecondary, uAccent, 0.58), clamp(slopeLit * 0.55 + filA * 0.35, 0.0, 1.0))
                    * depthFade * (0.28 + 0.85 * filA + 0.42 * ridgeRelief) * (1.0 - 0.45 * darkDust);
                // Incandescent silver-gold razor ionization edge facing the O-stars
                vec3 hotEdge = mix(uAccent, vec3(1.0, 0.98, 0.94), 0.70)
                    * (razorRim * (0.45 + 1.55 * slopeLit) + subRim * 0.28 * slopeLit)
                    * (0.55 + 0.95 * cavityGlow);
                // Subtle cool cyan sky bounce on upward-facing shadowed curls
                vec3 coolBounce = uPrimary * 0.24 * subRim * (0.25 + 0.75 * ridgeRelief) * (1.0 - slopeLit * 0.4);

                // Embedded glowing Herbig-Haro protostar jets & amber newborn stars inside the pillar tips
                vec2 knot1 = qNear - vec2(-0.14, 0.34);
                vec2 knot2 = qNear - vec2(0.32, 0.09);
                float jet = exp(-abs(knot1.x * 0.85 - knot1.y * 0.52) * 140.0) * exp(-length(knot1) * 14.0);
                float p1 = exp(-length(knot1) * 28.0) * (0.82 + 0.18 * sin(uTime * 1.5 + 0.4));
                float p2 = exp(-length(knot2) * 24.0) * (0.82 + 0.18 * sin(uTime * 1.2 + 2.5));
                vec3 proto = mix(uAccent, vec3(1.0, 0.92, 0.74), 0.65) * (p1 * 0.85 + p2 * 0.65 + jet * 0.95);

                vec3 nearCol = deepCore + warmLobes + hotEdge + coolBounce + proto;
                col = mix(col, nearCol, maskNear);
            }

            // 4. Blazing O-type newborn supergiants with crisp 6-point JWST diffraction needles
            vec2 starP = p + par * 0.05;
            col += jwstStar(starP, vec2(0.14, 0.54), 0.115, uTime, 0.4, uPrimary) * 1.15;
            col += jwstStar(starP, vec2(-0.24, 0.72), 0.072, uTime, 2.1, uAccent) * 0.92;
            col += jwstStar(starP, vec2(0.33, 0.41), 0.058, uTime, 4.3, uPrimary) * 0.82;
            col += jwstStar(starP, vec2(-0.02, 0.82), 0.045, uTime, 5.4, uAccent) * 0.70;
            col += jwstStar(starP, vec2(-0.34, 0.44), 0.040, uTime, 1.2, uPrimary) * 0.60;

            // Foreground sunlit micro-dust motes drifting slowly upward
            col += mix(uPrimary, uAccent, 0.5) * spaceStarLayer(p + par * 0.20 + vec2(0.0, -t * 0.022), 6.8, uTime * 0.9, 41.0, 0.92) * 0.50;

            // Chromatic touch shockwaves
            col += applyTouchRipples(toScreenCentered(vUv)) * 0.90;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 2. Sovereign Rift: Ray-traced 3D Brutalist Megastructure Canyon
     * Analytic slab intersections along a deep-space corridor with local SDF probes for lighting,
     * solid cantilevered armor ribs, overhead sky-bridges, recessed hangar bays, micro-window
     * city walls, twin crimson plasma conduits along the trench floor, an off-center crisp
     * shadowed world overhead, volumetric searchlights, and gliding courier shuttles.
     */
    val SOVEREIGN_RIFT_FRAG = compose("""
        const float CELL_SPAN = 3.2;
        const float MISS = 35.0;

        // One set of dimensions for both exact ray/box hits and local bevel/AO probes.
        float canyonBox(vec3 p, vec3 b, vec3 invRay, bool trace) {
            if (trace) {
                vec3 t0 = (-b - p) * invRay;
                vec3 t1 = ( b - p) * invRay;
                vec3 lo = min(t0, t1);
                vec3 hi = max(t0, t1);
                float enter = max(max(lo.x, lo.y), lo.z);
                float leave = min(min(hi.x, hi.y), hi.z);
                return enter >= 0.0 && enter <= leave ? enter : MISS;
            }
            vec3 q = abs(p) - b;
            return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0);
        }

        // X is reflected onto the side being sampled. The camera is always inside the
        // central aisle, so a forward ray can reach only one side's walls and trusses.
        float mapCell(vec3 p, float cz, float side, vec3 invRay, bool trace) {
            float lz = p.z - (cz + 0.5) * CELL_SPAN;
            float ax = p.x;

            float h1 = hash21(vec2(cz, side * 1.7 + 3.1));
            float h2 = hash21(vec2(cz * 1.37 + 7.2, side * 2.9));
            float h3 = hash21(vec2(cz * 0.73 - 4.1, side * 5.3));

            // Stepped brutalist superstructure monolith block spanning this bay
            float wallX = 1.48 + 0.30 * h1;
            float upperSetback = 0.34 + 0.22 * h2;
            float lowerSlab = canyonBox(vec3(ax - (wallX + 1.5), p.y + 0.65, lz), vec3(1.5, 1.85, CELL_SPAN * 0.5 + 0.02), invRay, trace);
            float upperSlab = canyonBox(vec3(ax - (wallX + upperSetback + 1.5), p.y - 1.95, lz), vec3(1.5, 1.55, CELL_SPAN * 0.5 + 0.02), invRay, trace);
            float dWall = min(lowerSlab, upperSlab);

            // Protruding vertical armored buttress rib
            float ribHalfZ = 0.28 + 0.30 * h3;
            float ribDepth = 0.24 + 0.28 * h2;
            float ribTop = 1.35 + 1.45 * h1;
            float dRib = canyonBox(vec3(ax - (wallX - ribDepth * 0.48), p.y - (ribTop * 0.5 - 1.15), lz), vec3(ribDepth * 0.5, ribTop * 0.5 + 1.15, ribHalfZ), invRay, trace);

            // Cantilevered docking balcony / armor fin
            float ledgeY = -0.45 + 1.35 * h2;
            float ledgeOut = 0.26 + 0.22 * h3;
            float dLedge = canyonBox(vec3(ax - (wallX - ledgeOut * 0.42), p.y - ledgeY, lz - (h1 - 0.5) * 0.65), vec3(ledgeOut * 0.5, 0.11 + 0.06 * h1, 0.68 + 0.35 * h3), invRay, trace);

            float d = min(dWall, min(dRib, dLedge));

            // Monumental sky-bridge gantry spanning overhead every 3rd bay
            if (mod(cz, 3.0) < 0.5) {
                float gantryY = 2.08 + 0.36 * hash11(cz * 0.31 + 1.9);
                float dBridge = canyonBox(vec3(p.x, p.y - gantryY, lz), vec3(2.9, 0.16, 0.40), invRay, trace);
                float dTruss = canyonBox(vec3(p.x - 0.66, p.y - (gantryY - 0.26), lz), vec3(0.09, 0.22, 0.16), invRay, trace);
                d = min(d, min(dBridge, dTruss));
            }
            return d;
        }

        // Clip to one deck rail in XY, then step over the 16 cm gap if necessary.
        float railHit(vec3 ro, vec3 invRay, float x) {
            vec2 t0 = (vec2(x - 0.14, -2.24) - ro.xy) * invRay.xy;
            vec2 t1 = (vec2(x + 0.14, -1.92) - ro.xy) * invRay.xy;
            float enter = max(min(t0.x, t1.x), t1.y);
            float leave = min(max(t0.x, t1.x), t0.y);
            if (enter > leave) return MISS;
            float z = mod(ro.z + enter / invRay.z - 0.08, 1.6);
            if (z > 1.44) enter += (1.6 - z) * invRay.z;
            return enter <= leave ? enter : MISS;
        }

        float traceCanyon(vec3 ro, vec3 rd) {
            float side = rd.x >= 0.0 ? 1.0 : -1.0;
            ro.x *= side;
            rd.x = max(abs(rd.x), 1e-6);
            rd.y = abs(rd.y) < 1e-6 ? 1e-6 : rd.y;
            vec3 invRay = 1.0 / rd;
            float best = MISS;
            if (rd.y < 0.0) {
                best = min(best, (-2.24 - ro.y) * invRay.y);
                best = min(best, canyonBox(vec3(ro.x, ro.y + 2.14, 0.0), vec3(0.16, 0.10, 40.0), invRay, true));
                best = min(best, railHit(ro, invRay, 0.42));
                if (ro.x < -0.28) best = min(best, railHit(ro, invRay, -0.42));
            }

            // Skip the empty aisle. No buttress reaches inside X=0.97 and no
            // cross-aisle truss hangs below Y=1.60. Keep the 2 cm slab overlap.
            float first = (0.96 - ro.x) * invRay.x;
            float last = min(best, 34.0);
            if (rd.y > 0.0) {
                first = min(first, (1.59 - ro.y) * invRay.y);
                last = min(last, (3.51 - ro.y) * invRay.y);
            }
            if (first > last) return best;
            float cz = floor((ro.z + rd.z * first - 0.021) / CELL_SPAN);
            // The 34-unit far plane spans at most 12 bays including partial ends.
            for (int i = 0; i < 12; ++i) {
                best = min(best, mapCell(ro, cz, side, invRay, true));
                cz += 1.0;
                if (cz * CELL_SPAN - 0.021 > ro.z + rd.z * min(last, best)) break;
            }
            return best;
        }

        // Evaluate only boxes close enough to affect a bevel or occlusion probe.
        float mapCanyon(vec3 p, float reach) {
            float cz = floor(p.z / CELL_SPAN);
            float lz = p.z - (cz + 0.5) * CELL_SPAN;
            float czNext = cz + (lz >= 0.0 ? 1.0 : -1.0);

            float side = p.x >= 0.0 ? 1.0 : -1.0;
            p.x = abs(p.x);
            float dArch = reach;
            if (p.x + reach >= 0.96 || p.y + reach >= 1.59) {
                dArch = mapCell(p, cz, side, vec3(0.0), false);
                if (abs(lz) + reach >= CELL_SPAN * 0.5 - 0.021) {
                    dArch = min(dArch, mapCell(p, czNext, side, vec3(0.0), false));
                }
            }
            if (p.y - reach > -1.92) return dArch;

            // Smooth continuous lower chasm deck with recessed twin plasma conduit rails
            float dFloor = p.y + 2.24;
            float dRail = canyonBox(vec3(abs(p.x) - 0.42, p.y + 2.08, mod(p.z, 1.6) - 0.8), vec3(0.14, 0.16, 0.72), vec3(0.0), false);
            float dCenterKeep = canyonBox(vec3(p.x, p.y + 2.14, 0.0), vec3(0.16, 0.10, 1e4), vec3(0.0), false);

            return min(dArch, min(dFloor, min(dRail, dCenterKeep)));
        }

        vec3 calcCanyonNormal(vec3 p) {
            const vec2 e = vec2(0.0045, -0.0045);
            return normalize(
                e.xyy * mapCanyon(p + e.xyy, 0.010) +
                e.yyx * mapCanyon(p + e.yyx, 0.010) +
                e.yxy * mapCanyon(p + e.yxy, 0.010) +
                e.xxx * mapCanyon(p + e.xxx, 0.010)
            );
        }

        // Gliding courier shuttles with razor-crisp engine wakes threading down the corridor.
        vec3 shuttleLights(vec3 ro, vec3 rd, float maxT, float t) {
            vec3 acc = vec3(0.0);
            for (int i = 0; i < 4; i++) {
                float fi = float(i);
                float dirSign = (i < 2) ? 1.0 : -1.0;
                float speed = 2.6 + 0.9 * fi;
                float relZ = mod(fi * 6.9 + dirSign * t * speed - ro.z, 26.0) + 3.4;
                if (relZ >= maxT) continue;
                float sx = mix(-0.76, 0.76, hash11(fi * 11.3 + 2.1)) + 0.12 * sin(t * 0.45 + fi * 2.1);
                float sy = -0.70 + 0.54 * fi + 0.07 * cos(t * 0.6 + fi);
                vec3 sPos = vec3(sx, sy, ro.z + relZ);
                vec3 toS = sPos - ro;
                float proj = dot(toS, rd);
                if (proj <= 0.5 || proj >= maxT) continue;
                float dist = length(toS - rd * proj);
                float sz = 0.020 + 0.0055 * proj;
                float head = exp(-dist * dist / (sz * sz));
                // Luminous contrail streak behind craft
                vec3 tailPos = sPos - vec3(0.0, 0.0, dirSign * 0.65);
                vec3 toT = tailPos - ro;
                float projT = dot(toT, rd);
                float distT = length(toT - rd * projT);
                float wake = exp(-distT / (sz * 1.25)) * smoothstep(0.0, 1.0, projT / max(maxT, 1.0));
                vec3 sCol = (dirSign > 0.0) ? mix(uSecondary, uAccent, 0.30) : mix(uPrimary, uAccent, 0.72);
                acc += (vec3(1.0) * head * 1.25 + sCol * (head * 0.90 + wake * 0.24)) * exp(-proj * 0.055);
            }
            return acc;
        }

        void main() {
            float t = uTime * 0.52;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;
            vec2 uv = pBase - vec2(0.0, mix(0.04, 0.17, portraitBias()));

            vec3 ro = vec3(
                par.x * 2.3 + 0.07 * sin(t * 0.35),
                0.24 + par.y * 1.45 + 0.04 * cos(t * 0.28),
                t * 1.35
            );
            vec3 lookAt = ro + vec3(-par.x * 1.05, -0.05 - par.y * 0.55, 4.3);
            vec3 fwd = normalize(lookAt - ro);
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), fwd));
            vec3 up = cross(fwd, right);
            vec3 rd = normalize(fwd * 1.34 + right * uv.x + up * uv.y);

            // 1. Intersect the architecture directly, walking bays front to back.
            float maxDist = 34.0;
            float distTotal = traceCanyon(ro, rd);
            bool hit = distTotal <= maxDist;
            vec3 skyCol = uBg * 0.45;
            if (!hit || distTotal > 12.0) {
                // 2. Deep-space zenith sky & crisp high-contrast crescent moon looming beyond the monoliths
                vec2 skyUv = vec2(atan(rd.x, max(rd.z, 0.01)), rd.y);
                skyCol += uPrimary * 0.12 * smoothstep(0.45, -0.15, rd.y);
                skyCol += spaceStarLayer(skyUv * 1.5, 16.0, uTime, 9.4, 0.78) * smoothstep(-0.04, 0.18, rd.y) * 1.15;
                skyCol += spaceStarLayer(skyUv * 1.5 + 0.4, 28.0, uTime * 0.7, 31.1, 0.87) * smoothstep(0.04, 0.26, rd.y) * 0.68;

                // Off-center sculpted pale ice-slate crescent world (crisp 3D noise relief, zero banded artifacts)
                vec2 moonCenter = vec2(0.07 - par.x * 0.05, 0.27 - par.y * 0.04);
                vec2 md = skyUv - moonCenter;
                float mr = length(md);
                float moonR = 0.155;
                if (mr < moonR * 1.42) {
                    float sunBias = smoothstep(-0.14, 0.12, md.x * 0.8 + md.y * 0.6);
                    float limbHalo = exp(-max(mr - moonR, 0.0) * 34.0) * sunBias;
                    skyCol += mix(uPrimary, uAccent, 0.55) * limbHalo * 0.34;
                    if (mr < moonR) {
                        float mz = sqrt(max(moonR * moonR - mr * mr, 0.0));
                        vec3 mn = normalize(vec3(md.x, md.y, mz));
                        vec3 mLight = normalize(vec3(0.76, 0.52, -0.18));
                        float diff = max(dot(mn, mLight), 0.0);
                        float fineRelief = noise3(mn * 9.5 + 1.4) * 0.6 + noise3(mn * 21.0 + 5.2) * 0.4;
                        float crescent = pow(1.0 - max(mn.z, 0.0), 3.4) * smoothstep(-0.10, 0.45, dot(mn, mLight));
                        vec3 moonCol = uBg * 0.25 + mix(uPrimary, uAccent, 0.62) * (diff * (0.42 + 0.42 * fineRelief) + crescent * 1.15);
                        skyCol = mix(skyCol, moonCol, smoothstep(moonR, moonR - 0.004, mr));
                    }
                }
            }

            // Atmospheric glowing abyssal horizon mist tucked strictly down inside the canyon mouth
            float vanishGlow = exp(-length(vec2(rd.x * 2.4, (rd.y + 0.06) * 2.2)) * 3.8);
            float lowBeacon = exp(-abs(rd.x) * 38.0) * smoothstep(-0.24, -0.02, rd.y) * smoothstep(0.14, -0.02, rd.y);
            skyCol += mix(uPrimary, uAccent, 0.28) * vanishGlow * 0.58;
            skyCol += mix(uSecondary, uAccent, 0.55) * lowBeacon * 0.62;

            vec3 col = skyCol;
            if (hit) {
                vec3 pos = ro + rd * distTotal;
                vec3 n = calcCanyonNormal(pos);

                // Architectural 2-tap ambient occlusion for deep structural weight
                float ao = clamp((mapCanyon(pos + n * 0.14, 0.14) / 0.14) * 0.55 + (mapCanyon(pos + n * 0.45, 0.45) / 0.45) * 0.45, 0.10, 1.0);

                // Crisp beveled armored hull paneling & sub-panel seams
                vec2 wallUv = abs(n.x) > 0.5 ? pos.zy : (abs(n.y) > 0.5 ? pos.xz : pos.xy);
                vec2 plateId = floor(wallUv * 2.2);
                vec2 plateF = fract(wallUv * 2.2);
                float edgeDist = min(min(plateF.x, 1.0 - plateF.x), min(plateF.y, 1.0 - plateF.y));
                float seam = smoothstep(0.022, 0.055, edgeDist);
                float plateShade = 0.66 + 0.34 * hash21(plateId + 3.4);

                // High-contrast cold starlight key + sharp metallic specular bevels
                vec3 keyDir = normalize(vec3(0.50, 0.78, -0.32));
                vec3 halfVec = normalize(keyDir - rd);
                float diffKey = max(dot(n, keyDir), 0.0);
                float spec = pow(max(dot(n, halfVec), 0.0), 28.0) * 0.95;
                float fresnel = pow(1.0 - max(dot(n, -rd), 0.0), 3.6);
                float upBounce = max(-n.y, 0.0) * 0.28 + max(dot(n, vec3(0.0, -0.35, -0.92)), 0.0) * 0.18;

                vec3 hullBase = mix(uBg * 0.80, uPrimary * 0.30, 0.38) * plateShade * (0.72 + 0.28 * seam);
                vec3 litHull = hullBase * (0.20 + 1.08 * diffKey) * ao
                    + mix(uPrimary, uAccent, 0.60) * (spec + fresnel * 0.48) * ao
                    + uPrimary * 0.20 * upBounce;

                // Kilometer-scale micro-window strips & recessed illuminated hangar slits
                if (abs(n.x) > 0.65 && pos.y > -1.80 && pos.y < 2.25) {
                    vec2 winGrid = vec2(pos.z * 8.0, pos.y * 15.0);
                    vec2 wid = floor(winGrid);
                    vec2 wgv = fract(winGrid);
                    float deckBand = step(0.46, hash21(vec2(floor(pos.z * 0.62), floor(pos.y * 2.2))));
                    float winOn = step(0.66, hash21(wid + 19.3)) * deckBand;
                    float winShape = step(0.18, wgv.x) * step(wgv.x, 0.82) * step(0.28, wgv.y) * step(wgv.y, 0.72);
                    float winMask = winOn * winShape * seam * exp(-distTotal * 0.065);
                    vec3 winCol = mix(uAccent, uPrimary, step(0.70, hash21(wid + 41.7)));
                    litHull += winCol * winMask * 1.15;

                    // Occasional glowing recessed hangar bay slit
                    float bayId = floor(pos.z / CELL_SPAN);
                    float bayH = hash21(vec2(bayId, sign(pos.x) * 4.3));
                    if (bayH > 0.65) {
                        float bayY = -0.15 + 0.9 * fract(bayH * 7.3);
                        float bayLocalZ = abs(fract(pos.z / CELL_SPAN) - 0.5);
                        float bayMask = smoothstep(0.065, 0.025, abs(pos.y - bayY)) * smoothstep(0.14, 0.09, bayLocalZ);
                        litHull += mix(uPrimary, uAccent, 0.65) * bayMask * 1.25 * exp(-distTotal * 0.06);
                    }
                }

                // Razor-crisp crimson plasma conduits along lower wall channels & twin trench floor rails
                float wallConduit = exp(-abs(pos.y + 1.18) * 28.0) * abs(n.x);
                float floorRails = exp(-abs(abs(pos.x) - 0.28) * 28.0) * smoothstep(-1.90, -2.18, pos.y) * max(n.y, 0.25);
                float pulse = 0.75 + 0.25 * sin(pos.z * 0.95 - t * 3.4);
                float dash = 0.45 + 0.55 * smoothstep(0.15, 0.28, fract(pos.z * 0.625));
                vec3 plasmaCol = mix(uSecondary, uAccent, 0.24);
                litHull += plasmaCol * (wallConduit * dash + floorRails * 1.25) * pulse * 1.85;
                // Subtle crimson bounce lighting on nearby lower armored walls and deck
                float wallBounce = exp(-abs(pos.y + 1.25) * 2.8) * abs(n.x) * 0.22;
                float deckBounce = exp(-abs(abs(pos.x) - 0.28) * 3.2) * smoothstep(-1.75, -2.24, pos.y) * 0.28;
                litHull += uSecondary * (wallBounce + deckBounce) * ao;

                // Blinking warning beacons on upper monolith corners
                vec2 bCell = vec2(floor(pos.z / CELL_SPAN), sign(pos.x));
                float bDist = length(vec2(fract(pos.z / CELL_SPAN) - 0.5, pos.y - 1.18));
                float bBlink = smoothstep(0.78, 0.98, sin(uTime * 2.5 + hash21(bCell) * TAU));
                litHull += uSecondary * exp(-bDist * 30.0) * bBlink * 1.25 * abs(n.x);

                // Deep atmospheric perspective fog merging seamlessly into the glowing central chasm
                float fogAmount = 1.0 - exp(-distTotal * distTotal * 0.0020);
                vec3 fogCol = mix(uBg * 0.75 + uPrimary * 0.16, mix(uPrimary, uAccent, 0.30) * 0.50, vanishGlow);
                col = mix(litHull, fogCol, clamp(fogAmount, 0.0, 0.96));
                col = mix(col, skyCol, smoothstep(12.0, maxDist, distTotal));
            }

            // 3. Sweeping volumetric xenon searchlights slicing diagonally across the misty chasm
            float shaftDepth = hit ? distTotal : maxDist;
            float beamPhase = sin(t * 0.36) * 0.22;
            vec2 bUvA = rot2(0.42 + beamPhase) * (uv - vec2(-0.34, 0.12));
            vec2 bUvB = rot2(-0.38 - beamPhase * 0.7) * (uv - vec2(0.36, -0.04));
            float coneA = exp(-abs(bUvA.x) * (18.0 / max(0.35 + bUvA.y, 0.25))) * smoothstep(-0.2, 0.55, bUvA.y) * exp(-max(bUvA.y, 0.0) * 1.9);
            float coneB = exp(-abs(bUvB.x) * (20.0 / max(0.35 + bUvB.y, 0.25))) * smoothstep(-0.2, 0.55, bUvB.y) * exp(-max(bUvB.y, 0.0) * 2.2);
            float fogMask = smoothstep(2.0, 14.0, shaftDepth);
            col += mix(uPrimary, uAccent, 0.58) * (coneA * 0.15 + coneB * 0.11) * fogMask;

            // 4. Tiny gliding courier shuttles threading through the canyon
            col += shuttleLights(ro, rd, shaftDepth, t);

            // Touch shockwave ripples
            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 3. Kepler Dawn: Pole-Free 3D Exoplanet Limb, Night Cities, Cloud Shadows & Orbital Aurora
     * Exact 3D ray-sphere intersection using 3D noise for continents/clouds and a pole-free
     * equatorial basis for Voronoi night-side megacities (zero UV pinch anywhere!), framed so the
     * sparkling city webs, sunlit storm clouds, sapphire Rayleigh limb, emerald orbital aurora,
     * and blazing sunrise shine cleanly in both Gallery and full-screen Lock/Home views.
     */
    val KEPLER_DAWN_FRAG = compose("""
        // 4-octave 3D FBM directly on the unit sphere normal -> 100% seamless, zero pole pinch!
        float fbm3(vec3 p) {
            float v = 0.0;
            float a = 0.52;
            for (int i = 0; i < 4; i++) {
                v += a * noise3(p);
                p = p * 2.04 + vec3(13.7, 29.1, 7.3);
                a *= 0.49;
            }
            return v;
        }

        // Fast Voronoi cellular web for interconnected night-side orbital city lights & highways.
        vec2 cityCells(vec2 p) {
            vec2 ip = floor(p);
            vec2 fp = fract(p);
            float f1 = 8.0;
            float f2 = 8.0;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    vec2 g = vec2(float(i), float(j));
                    vec2 o = vec2(hash21(ip + g + 1.3), hash21(ip + g + 9.7));
                    vec2 r = g + o - fp;
                    float d = dot(r, r);
                    f2 = min(f2, max(f1, d));
                    f1 = min(f1, d);
                }
            }
            return vec2(sqrt(f1), sqrt(f2) - sqrt(f1));
        }

        // Swirling 3D storm-cloud bands with crisp cyclonic filaments (completely singularity-free!).
        vec3 cloudWarp(vec3 p) {
            return vec3(
                fbm3(p * 0.58 + vec3(4.1, -1.7, 2.3)),
                fbm3(p * 0.58 + vec3(-2.8, 5.4, -3.1)),
                fbm3(p * 0.58 + vec3(1.9, -4.2, 6.2))
            ) - 0.5;
        }

        float cloudField3(vec3 p, vec3 warp, float t) {
            float c1 = fbm3(p + warp * 2.1 + vec3(t * 0.03, 0.0, 0.0));
            float c2 = noise3(p * 3.4 + warp * 3.2 - vec3(t * 0.04, 0.0, 0.0));
            return smoothstep(0.47, 0.77, c1 * 0.70 + c2 * 0.30);
        }

        void main() {
            float t = uTime * 0.55;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;
            // Frame the sweeping horizon higher on portrait phones so cities, aurora & dawn shine above UI deck.
            vec2 uv = pBase - vec2(0.0, mix(0.04, 0.19, portraitBias()));

            vec3 ro = vec3(par.x * 0.26, 0.06 + par.y * 0.18, 2.52);
            vec3 rd = normalize(vec3(uv.x * 1.04, uv.y * 1.04, -1.56));

            vec3 sphereC = vec3(0.46, -1.86, -0.35);
            float R = 2.15;
            // Diagonal grazing dawn: upper-right 35-40% gleams with sunlit ocean & clouds,
            // sweeping through a copper-sapphire terminator into sparkling coastal night cities & aurora.
            vec3 sunDir = normalize(vec3(0.88, 0.36, -0.30));

            vec3 oc = ro - sphereC;
            float b = dot(oc, rd);
            float c = dot(oc, oc) - R * R;
            float disc = b * b - c;

            float tClosest = max(-b, 0.0);
            vec3 closestPt = ro + rd * tClosest;
            float distCenter = length(closestPt - sphereC);
            float alt = (distCenter - R) / R;

            // 1. Pitch-black deep space + diagonal Milky Way dust ribbon + multi-temperature starfield
            vec3 col = uBg * 0.38;
            if (disc < 0.0) {
                vec2 starUv = uv + par * 0.045;
                vec2 mw = rot2(-0.56) * (starUv - vec2(-0.10, 0.38));
                float mwBand = exp(-abs(mw.y) * 3.8);
                float mwDust = fbm4(mw * vec2(2.6, 5.2) + vec2(3.1, 7.4));
                float mwLane = smoothstep(0.44, 0.74, noise(mw * vec2(4.4, 11.5) + 1.5));
                col += mix(uPrimary, uAccent, 0.30) * mwBand * mwDust * (1.0 - 0.62 * mwLane) * 0.16;
                col += uSecondary * mwBand * smoothstep(0.54, 0.86, mwDust) * 0.06;
                col += spaceStarLayer(starUv, 13.0, uTime, 2.3, 0.74) * 1.10;
                col += spaceStarLayer(starUv + vec2(0.17, 0.41), 25.0, uTime * 0.75, 17.9, 0.84) * 0.75;
                col += spaceStarLayer(starUv - vec2(0.28, 0.12), 44.0, uTime * 0.5, 43.1, 0.90) * 0.42;

                // Occasional crisp grazing meteor streaking across the upper vacuum
                float mCycle = fract(uTime * 0.095);
                float mId = floor(uTime * 0.095);
                if (mCycle < 0.24) {
                    float mProg = mCycle / 0.24;
                    vec2 mStart = vec2(-0.34 + 0.50 * hash11(mId * 7.3 + 1.1), 0.62 + 0.18 * hash11(mId * 3.7));
                    vec2 mDir = normalize(vec2(0.84, -0.54));
                    vec2 mHead = mStart + mDir * mProg * 0.44;
                    vec2 mRel = starUv - mHead;
                    float along = dot(mRel, -mDir);
                    float perp = abs(dot(mRel, vec2(-mDir.y, mDir.x)));
                    float streak = exp(-perp * 280.0) * smoothstep(0.0, 0.012, along) * exp(-max(along, 0.0) * 15.0);
                    col += mix(vec3(1.0), uAccent, 0.42) * streak * sin(mProg * PI) * 1.40;
                }
            }

            // 2. Exoplanet 3D sphere (pole-free 3D continents, oceans, cities, and shadow-casting clouds)
            if (disc >= 0.0) {
                float hitT = -b - sqrt(max(disc, 0.0));
                if (hitT > 0.0) {
                    vec3 hitPos = ro + rd * hitT;
                    vec3 n = normalize(hitPos - sphereC);
                    float ndotl = dot(n, sunDir);
                    float ndotv = max(dot(n, -rd), 0.0);

                    // Orthonormal spin basis with pole axis orthogonal to the visible limb -> ZERO UV pole pinch!
                    vec3 ePole = normalize(vec3(0.18, -0.60, 0.78));
                    vec3 eEast = normalize(cross(vec3(0.0, 1.0, 0.0), ePole));
                    vec3 eNorth = cross(ePole, eEast);

                    // Spin surface smoothly around ePole
                    float spin = t * 0.036;
                    float cSpin = cos(spin);
                    float sSpin = sin(spin);
                    float uCoord = dot(n, eEast);
                    float vCoord = dot(n, eNorth);
                    float wCoord = dot(n, ePole);
                    vec3 rn = vec3(
                        uCoord * cSpin - vCoord * sSpin,
                        uCoord * sSpin + vCoord * cSpin,
                        wCoord
                    );
                    // Pole-free equatorial lon/lat (|lat| stays < 0.55 across the entire visible planet!)
                    vec2 eqUv = vec2(atan(rn.x, rn.y), asin(clamp(rn.z, -0.98, 0.98)));

                    // 3D seamless continents, sweeping ocean basins & organic archipelago coastlines
                    float cont = fbm3(rn * 2.65 + vec3(1.8, -0.6, 2.3));
                    float detail = noise3(rn * 12.0 + vec3(3.2, 1.1, -2.4));
                    float elev = cont * 0.80 + detail * 0.20;
                    float isLand = smoothstep(0.505, 0.545, elev);

                    // Sunlit day side: deep orbital sapphire ocean + rich terrain + grazing sun specular glint
                    float dayLit = smoothstep(-0.04, 0.22, ndotl);
                    float twilight = gauss((ndotl + 0.01) * 12.5);
                    vec3 oceanCol = mix(uBg * 0.45, uPrimary * 0.72, 0.36 + 0.48 * detail);
                    vec3 landCol = mix(uPrimary * 0.20 + uSecondary * 0.16, uAccent * 0.44 + uPrimary * 0.18, smoothstep(0.54, 0.84, elev));
                    vec3 surfDay = mix(oceanCol, landCol, isLand) * (0.04 + 1.38 * max(ndotl, 0.0));

                    vec3 hVec = normalize(sunDir - rd);
                    float oceanSpec = pow(max(dot(n, hVec), 0.0), 42.0) * (1.0 - isLand) * smoothstep(-0.02, 0.18, ndotl);
                    surfDay += mix(uAccent, vec3(1.0, 0.96, 0.88), 0.68) * oceanSpec * 1.65;
                    surfDay += mix(uAccent, vec3(1.0, 0.52, 0.28), 0.46) * twilight * 0.20;

                    // Organic ISS-style night-side coastal city constellations (domain-warped, zero honeycomb!)
                    float nightMask = smoothstep(0.08, -0.10, ndotl);
                    vec3 cityGlow = vec3(0.0);
                    if (nightMask > 0.004 && isLand > 0.03) {
                        vec2 warpC = vec2(
                            fbm3(rn * 8.5 + vec3(2.4, -5.1, 1.3)),
                            fbm3(rn * 8.5 + vec3(-4.2, 1.7, 6.8))
                        ) - 0.5;
                        vec2 cPos = eqUv * 24.0 + warpC * 2.5;
                        vec2 cc = cityCells(cPos);

                        float metroField = fbm3(rn * 5.2 + vec3(7.3, 2.1, -3.9));
                        float metroMask = smoothstep(0.45, 0.74, metroField);
                        // Civilizations hug curving coastlines & bays against pitch-black oceans
                        float shoreLine = exp(-abs(elev - 0.545) * 28.0);
                        float settlement = clamp(metroMask * 0.72 + shoreLine * smoothstep(0.32, 0.60, metroField) * 1.05, 0.0, 1.35);

                        float hubCore = exp(-cc.x * 11.5);
                        float hubSprawl = exp(-cc.x * 4.8) * smoothstep(0.34, 0.80, noise(cPos * 3.8 + warpC * 2.0));
                        // Sparse, broken curving highway filaments only between dense adjacent hubs
                        float roadBreak = smoothstep(0.58, 0.84, noise(cPos * 1.8 + vec2(4.7, -2.3)));
                        float artery = exp(-cc.y * 44.0) * roadBreak * smoothstep(0.38, 0.76, metroMask) * 0.26;
                        // Multi-scale glittering pinpoint towns & coastal harbors
                        float spark1 = pow(noise(cPos * 7.8 + vec2(1.9, 6.2)), 4.4) * 2.4;
                        float spark2 = pow(noise(cPos * 16.5 - vec2(5.1, 2.8)), 5.0) * 3.2;

                        float urban = (hubCore * 1.45 + hubSprawl * 0.62 + artery + (spark1 + spark2) * (0.24 + 0.95 * hubSprawl))
                            * pow(settlement, 1.50) * isLand;
                        vec3 warmSodium = mix(uAccent, vec3(1.0, 0.66, 0.24), 0.52);
                        vec3 hotCore = mix(warmSodium, vec3(1.0, 0.94, 0.82), clamp(hubCore * 0.85, 0.0, 1.0));
                        cityGlow = hotCore * urban * nightMask * 1.75;
                    }

                    // Swirling 3D storm clouds casting real directional shadows onto oceans & cities beneath
                    // Adjacent sun and surface samples use the same low-frequency
                    // flow. Cast the second sample only where light can reach.
                    const vec3 cloudScale = vec3(7.2, 9.8, 7.2);
                    vec3 cloudPos = rn * cloudScale;
                    vec3 warp = cloudWarp(cloudPos);
                    float cloud = cloudField3(cloudPos, warp, t);
                    float cloudTowardSun = cloud;
                    if (ndotl > -0.18) {
                        vec3 sunLocal = vec3(
                            dot(sunDir, eEast) * cSpin - dot(sunDir, eNorth) * sSpin,
                            dot(sunDir, eEast) * sSpin + dot(sunDir, eNorth) * cSpin,
                            dot(sunDir, ePole)
                        );
                        vec3 sunTan = normalize(sunLocal - rn * dot(sunLocal, rn) + vec3(0.0001));
                        vec3 shadowPos = normalize(rn + sunTan * 0.014) * cloudScale;
                        float shadow = cloudField3(shadowPos, warp, t);
                        cloudTowardSun = mix(cloud, shadow, smoothstep(-0.18, -0.12, ndotl));
                    }
                    float cloudShadow = smoothstep(0.20, 0.72, cloudTowardSun);
                    float cloudSculpt = clamp(0.62 + 1.35 * (cloud - cloudTowardSun), 0.20, 1.50);

                    vec3 planetSurf = surfDay * (1.0 - 0.68 * cloudShadow * dayLit)
                        + cityGlow * (1.0 - 0.75 * cloud)
                        + cityGlow * cloud * 0.20;

                    vec3 cloudTint = mix(vec3(0.95, 0.98, 1.0), mix(uAccent, vec3(1.0, 0.66, 0.38), 0.35), twilight * 0.52);
                    vec3 cloudDay = cloudTint * (0.03 + 1.75 * max(ndotl, 0.0) + twilight * 0.30) * cloudSculpt
                        + uPrimary * 0.03 * nightMask;
                    vec3 surf = mix(planetSurf, cloudDay, cloud * (0.28 + 0.68 * max(dayLit, twilight * 0.55)));

                    // Crisp Rayleigh Fresnel atmospheric scattering across the curved limb
                    float fres = pow(max(1.0 - ndotv, 0.0), 3.3);
                    float sunSide = smoothstep(-0.35, 0.55, ndotl);
                    vec3 limbTint = mix(uPrimary * 0.55, mix(uPrimary, uAccent, 0.40 * twilight), sunSide);
                    surf += limbTint * fres * (0.30 + 1.40 * sunSide);

                    col = surf;
                }
            }

            // 3. Exterior Rayleigh atmospheric halo + shimmering emerald polar aurora curtain above limb
            if (disc < 0.0 && alt > -0.004 && alt < 0.28) {
                vec3 limbDir = normalize(closestPt - sphereC);
                float limbSun = dot(limbDir, sunDir);
                float dayHalo = smoothstep(-0.45, 0.45, limbSun);
                float rayleigh = exp(-max(alt, 0.0) * 34.0);
                float thinUpper = exp(-max(alt, 0.0) * 92.0);
                vec3 haloCol = mix(uPrimary * 0.62, mix(uPrimary, vec3(0.88, 0.97, 1.0), 0.50), dayHalo);
                haloCol = mix(haloCol, uAccent, smoothstep(0.22, 0.84, limbSun) * 0.58);
                col += haloCol * (rayleigh * (0.26 + 0.92 * dayHalo) + thinUpper * (0.45 + 0.90 * dayHalo));

                // Shimmering vertical striated emerald orbital aurora along the night-side limb
                float auroraMask = smoothstep(0.30, -0.22, limbSun)
                    * smoothstep(0.002, 0.020, alt)
                    * exp(-max(alt - 0.020, 0.0) * 24.0);
                if (auroraMask > 0.003) {
                    float aLon = atan(limbDir.x, limbDir.y);
                    float ribbon = 0.5 + 0.5 * sin(aLon * 20.0 + t * 0.95 + noise(vec2(aLon * 6.5, t * 0.35)) * 4.2);
                    float stria = noise(vec2(aLon * 46.0 - t * 0.50, alt * 8.0));
                    float rays = pow(ribbon, 2.1) * (0.42 + 0.95 * stria);
                    vec3 aurCol = mix(uSecondary, mix(uSecondary, uPrimary, 0.55), smoothstep(0.02, 0.10, alt));
                    col += aurCol * auroraMask * rays * 1.28;
                }
            }

            // 4. Blazing orbital sunrise corona & razor horizontal anamorphic streak cresting the limb
            vec2 sunPos = vec2(0.39, 0.22) - par * 0.065;
            vec2 sd = uv - sunPos;
            float sr = length(sd);
            float sunOcc = smoothstep(-0.018, 0.018, alt);
            float sunCore = exp(-sr * 26.0) * 1.75 + exp(-sr * 6.5) * 0.45;
            float anamorphic = exp(-abs(sd.y) * 105.0) * exp(-abs(sd.x) * 2.6) * 0.85;
            float diagGlint = exp(-abs(sd.x * 0.7 - sd.y * 0.7) * 70.0) * exp(-sr * 6.2) * 0.26;
            vec3 dawnTint = mix(uAccent, vec3(1.0, 0.98, 0.94), 0.65);
            col += (dawnTint * sunCore + mix(uPrimary, dawnTint, 0.52) * (anamorphic + diagGlint)) * (0.35 + 0.65 * sunOcc);

            // Interactive touch ripples across orbit
            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
