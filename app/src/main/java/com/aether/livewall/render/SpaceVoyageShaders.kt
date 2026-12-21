package com.aether.livewall.render

/**
 * Third-generation space-travel shaders for OpenGL ES 3.0 ("Voyage Edition"):
 * 1. Slipstream Warp: Relativistic Alcubierre hyperdrive corridor with true exponential
 *    perspective Doppler star-streaks, seamless cylindrical Cherenkov plasma helices,
 *    chromatic aberration dispersion, and gyro-steered vanishing singularity.
 * 2. Kuiper Drift: Grid traversal and local SDF raymarching through a
 *    tumbling sunlit ice-and-basalt asteroid belt with a shadowed ringed ice giant and
 *    advancing 3D frost dust parallax.
 * 3. Veil Transit: Front-to-back Beer-Lambert 3D volumetric raymarched flight directly
 *    through a winding rose-and-emerald supernova nebula corridor with embedded gliding
 *    star clusters and directional silver-lining scattering.
 *
 * Each shader builds on [AetherShaders.COMMON_HEADER] so every palette, X/Y offset, zoom,
 * parallax, ripple, intensity, dim, and vignette control works uniformly.
 */
object SpaceVoyageShaders {

    private val VOYAGE_HELPERS = """
        uniform highp sampler3D uVoyageNoise;
        const float PI = 3.14159265;
        const float TAU = 6.28318530;

        mat2 rot2(float a) {
            float c = cos(a);
            float s = sin(a);
            return mat2(c, -s, s, c);
        }

        float hash31(vec3 p3) {
            p3 = fract(p3 * 0.1031);
            p3 += dot(p3, p3.zyx + 31.32);
            return fract((p3.x + p3.y) * p3.z);
        }

        vec3 hash33(vec3 p3) {
            p3 = fract(p3 * vec3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yxz + 33.33);
            return fract((p3.xxy + p3.yxx) * p3.zyx);
        }

        float noise3(vec3 p) {
            vec3 i = floor(p);
            vec3 f = fract(p);
            vec3 u = f * f * (3.0 - 2.0 * f);
            // Eight neighboring hash values in one linearly filtered 3D lookup.
            // Explicit level zero also works inside divergent raymarch branches.
            return textureLod(uVoyageNoise, (i + u + 0.5) * (1.0 / 64.0), 0.0).r;
        }

        float fbm3(vec3 p) {
            float v = 0.0;
            float a = 0.52;
            for (int i = 0; i < 4; i++) {
                v += a * noise3(p);
                p = p * 2.03 + vec3(13.7, 29.1, 7.3);
                a *= 0.49;
            }
            return v;
        }

        float portraitBias() {
            return smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
        }

        vec3 voyageStarLayer(vec2 uv, float density, float t, float seed, float threshold) {
            vec2 q = uv * density;
            vec2 id = floor(q) + seed;
            vec2 gv = fract(q) - 0.5;
            float n = hash21(id);
            if (n < threshold) return vec3(0.0);
            vec2 off = (vec2(hash21(id + 5.7), hash21(id + 13.3)) - 0.5) * 0.72;
            float d = length(gv - off);
            float tw = 0.68 + 0.32 * sin(t * (1.3 + fract(n * 19.0) * 2.2) + n * 47.0);
            float mag = smoothstep(threshold, 1.0, n);
            float core = exp(-d * mix(56.0, 22.0, mag)) * (0.38 + 1.05 * mag) * tw;
            float temp = fract(n * 31.0);
            vec3 tint = mix(vec3(0.72, 0.88, 1.0), vec3(1.0, 0.96, 0.90), smoothstep(0.18, 0.65, temp));
            tint = mix(tint, vec3(1.0, 0.78, 0.56), smoothstep(0.74, 0.98, temp));
            return tint * core;
        }
    """.trimIndent()

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + VOYAGE_HELPERS + "\n" + body.trimIndent()

    /**
     * 1. Slipstream Warp: Relativistic Hyperdrive Tunnel & Perspective Doppler Star-Streaks
     * Seamless 3D cylindrical Cherenkov plasma corridor with subtle radial R/G/B aberration,
     * multi-shell perspective star streaks accelerating exponentially past the camera with zero
     * cell clipping or atan seams, and gyro-steered forward horizon singularity.
     */
    val SLIPSTREAM_WARP_FRAG = compose("""
        // Seamless cylindrical plasma filaments on deep OLED void (evaluated on unit circle -> zero atan seam!)
        float warpTunnelField(vec2 dir, float r, float t, float chromaShift) {
            float rSafe = max(r, 0.025);
            float z = 0.56 / (rSafe + 0.055) + chromaShift;
            float twist = z * 0.14 - t * 0.34;
            vec2 cDir = rot2(twist) * dir;
            // 3D cylindrical coordinates wrapped smoothly in cos/sin space
            vec3 cyl1 = vec3(cDir * 2.60, z * 0.65 - t * 2.55);
            vec3 cyl2 = vec3(cDir * 5.60, z * 1.25 - t * 4.25);
            float wisps = smoothstep(0.46, 0.86, fbm3(cyl1));
            float ridges = 1.0 - abs(noise3(cyl2) * 2.0 - 1.0);
            ridges = pow(clamp(ridges, 0.0, 1.0), 5.0);
            // Counter-rotating Alcubierre containment helices
            float a = atan(cDir.y, cDir.x);
            float helixA = pow(0.5 + 0.5 * sin(a * 3.0 + z * 1.20 - t * 3.9), 8.0);
            float helixB = pow(0.5 + 0.5 * sin(a * 5.0 - z * 0.98 - t * 3.0), 10.0);
            // Passing relativistic bow-wave pulses
            float wave = pow(0.5 + 0.5 * sin(z * 1.85 - t * 5.1), 12.0);
            float radialMask = smoothstep(0.08, 0.44, r) * exp(-r * 0.58);
            return (wisps * 0.34 + ridges * 0.82 + helixA * 0.52 + helixB * 0.38 + wave * 0.46) * radialMask;
        }

        // Crisp radial perspective star-streaks with constant screen-space line width & zero cell clipping
        vec3 warpStreakShell(float r, float angNorm, float nLanes, float speed, float t, float seed) {
            float laneCoord = angNorm * nLanes;
            float laneId = floor(laneCoord);
            float laneFrac = fract(laneCoord) - 0.5;

            vec3 acc = vec3(0.0);
            for (int k = 0; k < 2; k++) {
                float fk = float(k);
                float h1 = hash21(vec2(laneId + seed * 17.3, fk * 31.7 + seed * 5.1));
                float h2 = hash21(vec2(laneId * 1.7 + seed * 9.1, fk * 13.3 + 4.2));
                if (h1 < 0.24) continue;

                float z = fract(h1 - t * speed * (0.72 + 0.55 * h2));
                float rHead = 0.044 / (z * z * 0.85 + 0.032) - 0.026;
                float tailLen = clamp(rHead * (0.24 + 0.46 * rHead) * (0.65 + 0.7 * h2), 0.025, 0.68);
                float rTail = max(rHead - tailLen, 0.02);

                float jitter = (h2 - 0.5) * 0.56;
                float perp = abs(laneFrac - jitter) * (TAU / nLanes) * max(r, 0.04);
                float along = rHead - r;

                if (r >= rTail - 0.02 && r <= rHead + 0.03) {
                    float widthSharp = mix(560.0, 300.0, smoothstep(0.15, 1.1, rHead));
                    float lineCore = exp(-perp * widthSharp);
                    float lineHalo = exp(-perp * (widthSharp * 0.24)) * 0.28;
                    float headFade = smoothstep(-0.015, 0.003, along);
                    float tailFade = 1.0 - smoothstep(0.0, tailLen, along);
                    float headHot = exp(-abs(along) * 68.0) * 1.65;
                    float birth = smoothstep(0.04, 0.18, rHead) * (1.0 - smoothstep(1.25, 2.4, rHead));
                    float energy = (lineCore + lineHalo) * headFade * (pow(tailFade, 1.55) + headHot) * birth;

                    // Vivid relativistic Doppler palette: white-hot head -> electric cyan/violet/gold wake
                    vec3 headCol = mix(vec3(0.96, 0.99, 1.0), uAccent, 0.26 * h2);
                    vec3 tailCol = mix(uPrimary, uSecondary, smoothstep(0.0, 0.82, along / max(tailLen, 0.001)));
                    tailCol = mix(tailCol, uAccent, 0.34 * step(0.74, h2));
                    vec3 streakCol = mix(headCol, tailCol, smoothstep(0.0, 0.28, along / max(tailLen, 0.001)));
                    acc += streakCol * energy * (0.72 + 0.88 * h1);
                }
            }
            return acc;
        }

        void main() {
            float t = uTime * 0.72;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.20;
            vec2 vanish = vec2(sin(t * 0.32) * 0.032, mix(0.04, 0.17, portraitBias()) + cos(t * 0.26) * 0.024) - par * 0.45;
            vec2 d = pBase - vanish;
            float r = length(d);
            vec2 dir = d / max(r, 0.0001);
            float angNorm = fract((atan(d.y, d.x) + PI) / TAU);

            // 1. Deep OLED cosmic void + distant destination starfield peeking through the dark calm warp eye
            vec3 col = uBg * 0.28;
            float eyeMask = exp(-r * 3.4);
            col += voyageStarLayer(d * 1.35 + vec2(0.0, t * 0.008), 18.0, uTime, 3.1, 0.74) * eyeMask * 1.25;
            col += voyageStarLayer(d * 1.35 - vec2(0.14, 0.22), 34.0, uTime * 0.8, 19.7, 0.84) * eyeMask * 0.75;

            // 2. High-contrast Chromatic Alcubierre Slipstream Tunnel (saturated cyan/violet ribbons on deep obsidian!)
            float disp = 0.065 * smoothstep(0.12, 0.95, r);
            float tunR = warpTunnelField(dir, r, t, disp);
            float tunG = warpTunnelField(dir, r, t, 0.0);
            float tunB = warpTunnelField(dir, r, t, -disp);

            vec3 tunnelCol = uPrimary * (tunB * 0.78 + tunG * 0.22)
                + uSecondary * (tunR * 0.92 + tunG * 0.26)
                + uAccent * pow(max(tunG, 0.0), 3.0) * 0.65;
            // Subtle relativistic prism separation at high radial velocity
            tunnelCol += vec3(max(tunR - tunG, 0.0) * 0.55, 0.0, max(tunB - tunG, 0.0) * 0.65);
            col += tunnelCol * 0.58;

            // 3. Three layered 3D perspective Doppler star-streak shells rushing past the cockpit
            col += warpStreakShell(r, angNorm, 44.0, 0.36, t, 1.0) * 1.15;
            col += warpStreakShell(r, fract(angNorm + 0.371), 68.0, 0.54, t + 1.7, 2.0) * 0.95;
            col += warpStreakShell(r, fract(angNorm + 0.619), 96.0, 0.78, t + 4.3, 3.0) * 0.68;

            // 4. Sculpted Alcubierre bow-shock ring & pinpoint forward singularity horizon (OLED high contrast)
            float bowRadius = 0.145 + 0.010 * sin(t * 2.2);
            float bowRing = exp(-abs(r - bowRadius) * 44.0) * (0.70 + 0.30 * sin(atan(d.y, d.x) * 4.0 - t * 2.8));
            float outerBow = exp(-abs(r - (bowRadius + 0.095)) * 24.0) * 0.34;
            float corePinpoint = exp(-r * 34.0) * 1.25 + exp(-r * 10.5) * 0.22;
            float anamorphic = exp(-abs(d.y) * 135.0) * exp(-abs(d.x) * 3.4) * 0.75;
            vec3 coreTint = mix(uPrimary, vec3(0.95, 0.99, 1.0), 0.60);
            col += coreTint * corePinpoint + mix(uPrimary, uSecondary, 0.45) * (bowRing * 0.85 + outerBow);
            col += mix(uPrimary, uAccent, 0.38) * anamorphic;

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.95;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 2. Kuiper Drift: 3D Raymarched Tumbling Ice-Asteroid Belt & Ringed Ice Giant Flythrough
     * Bounded 3D SDF asteroids with jagged basalt/ice facets, crisp sunlit
     * specular frost glints, cleared flight corridor so rocks swoop dramatically past the lens,
     * a distant shadowed ringed ice giant, and 3D advancing frost-dust motes.
     */
    val KUIPER_DRIFT_FRAG = compose("""
        const float K_CELL = 4.5;

        // Flight path centerline curving smoothly forward through the Kuiper corridor
        vec2 kuiperPath(float z) {
            return vec2(sin(z * 0.11) * 0.85, cos(z * 0.085) * 0.52);
        }

        // A single asteroid in object space. Rotation, stretch and noise scale are
        // constant for this whole intersection, including its four normal samples.
        float rockDistance(vec3 q, vec3 scale, float radius, vec3 seed) {
            vec3 coord = q * (2.6 / radius) + seed;
            float facets = noise3(coord) - 0.5;
            float ridges = abs(noise3(coord * 2.45 + 7.2) - 0.5) - 0.24;
            return length(q * scale) - radius + (facets * 0.30 + ridges * 0.14) * radius;
        }

        // Visit only the cells the ray crosses, from front to back. A center is at
        // least 1.26 units from every face even after clearing the flight path.
        // The largest deformed rock fits inside 1.22, including the hit tolerance.
        bool traceBelt(vec3 ro, vec3 rd, float t, out float dist, out float ice, out vec3 normal) {
            const float farT = 28.0;
            vec3 cell = floor(ro / K_CELL);
            vec3 positive = step(vec3(0.0), rd);
            vec3 stride = positive * 2.0 - 1.0;
            vec3 invDir = 1.0 / max(abs(rd), vec3(1e-6));
            vec3 delta = K_CELL * invDir;
            vec3 next = abs((cell + positive) * K_CELL - ro) * invDir;
            // 28 * sqrt(3) / 4.5 plus up to three partial steps.
            for (int i = 0; i < 16; ++i) {
                if (hash31(cell * 1.37 + vec3(4.1, 9.7, 2.3)) >= 0.32) {
                    vec3 rnd = hash33(cell + vec3(11.3, 3.7, 7.9));
                    vec3 pos = (cell + 0.5) * K_CELL + (rnd - 0.5) * (K_CELL * 0.44);
                    vec2 path = kuiperPath(pos.z);
                    vec2 rel = pos.xy - path;
                    float pathDist = length(rel);
                    if (pathDist < 1.74) pos.xy = path + rel * ((1.78 + 0.35 * rnd.x) / pathDist);

                    // Reject the whole rock with a ray/sphere intersection before
                    // paying for rotation, surface detail or illumination.
                    vec3 toRock = pos - ro;
                    float mid = dot(toRock, rd);
                    vec3 miss = rd * mid - toRock;
                    float radius = mix(0.26, 0.72, pow(rnd.y, 1.35));
                    vec3 stretch = vec3(1.18 - 0.30 * rnd.x, 0.84 + 0.24 * rnd.y, 0.96 + 0.22 * rnd.z);
                    float small = min(min(stretch.x, stretch.y), stretch.z);
                    float large = max(max(stretch.x, stretch.y), stretch.z);
                    float bound = (1.184 * radius + 0.008) * (large / small);
                    float chordSq = bound * bound - dot(miss, miss);
                    if (chordSq > 0.0 && mid + bound >= 0.25 && mid - bound <= farT) {
                        float chord = sqrt(chordSq);
                        float enter = max(0.25, mid - chord);
                        float exitT = min(farT, mid + chord);
                        float spin = t * (0.28 + 0.55 * rnd.z) * (rnd.x > 0.5 ? 1.0 : -1.0);
                        mat2 xz = rot2(spin + rnd.x * TAU);
                        mat2 yz = rot2(spin * 0.68 + rnd.y * TAU);
                        vec3 localDir = rd;
                        localDir.xz = xz * localDir.xz;
                        localDir.yz = yz * localDir.yz;
                        vec3 origin = miss;
                        origin.xz = xz * origin.xz;
                        origin.yz = yz * origin.yz;
                        vec3 scale = small / stretch;
                        vec3 seed = cell * 3.1;
                        dist = enter;
                        for (int j = 0; j < 24; ++j) {
                            if (dist > exitT) break;
                            vec3 q = origin + localDir * (dist - mid);
                            float d = rockDistance(q, scale, radius, seed);
                            if (d < 0.008) {
                                vec2 e = vec2(0.012, -0.012);
                                normal = normalize(
                                    e.xyy * rockDistance(q + e.xyy, scale, radius, seed) +
                                    e.yyx * rockDistance(q + e.yyx, scale, radius, seed) +
                                    e.yxy * rockDistance(q + e.yxy, scale, radius, seed) +
                                    e.xxx * rockDistance(q + e.xxx, scale, radius, seed)
                                );
                                normal.yz = normal.yz * yz;
                                normal.xz = normal.xz * xz;
                                ice = rnd.z;
                                return true;
                            }
                            dist += max(d * 0.88, 0.04);
                        }
                    }
                }
                float crossing = min(next.x, min(next.y, next.z));
                if (crossing > farT) break;
                vec3 advance = step(next, vec3(crossing));
                cell += stride * advance;
                next += delta * advance;
            }
            return false;
        }

        // Background sky: deep space, distant banded ringed ice giant casting shadow onto its own rings,
        // and grazing solar flare casting warm rim light across the belt.
        vec3 kuiperSky(vec3 rd, vec3 sunDir, float t) {
            vec3 sky = uBg * 0.42;
            vec2 skyUv = rd.xy / max(-rd.z, 0.22);

            // Subtle Milky Way dust band + crisp multi-temperature stars
            vec2 mw = rot2(-0.48) * (skyUv - vec2(0.08, 0.16));
            float mwGlow = exp(-abs(mw.y) * 3.4) * fbm4(mw * vec2(2.4, 4.8) + 2.1);
            sky += mix(uPrimary, uSecondary, 0.30) * mwGlow * 0.11;
            sky += voyageStarLayer(skyUv, 14.0, uTime, 5.2, 0.74) * 1.15;
            sky += voyageStarLayer(skyUv + vec2(0.21, 0.37), 27.0, uTime * 0.7, 23.1, 0.85) * 0.72;
            sky += voyageStarLayer(skyUv - vec2(0.31, 0.14), 46.0, uTime * 0.5, 41.9, 0.91) * 0.38;

            // Distant banded ringed ice giant hovering silently in the upper-left sky
            vec3 pCenter = vec3(-0.34, 0.30, -1.55);
            float pRad = 0.40;
            vec3 oc = -pCenter;
            float b = dot(oc, rd);
            float c = dot(oc, oc) - pRad * pRad;
            float disc = b * b - c;
            float hitPlanetT = 1e5;
            vec3 planetCol = vec3(0.0);
            bool hitPlanet = false;
            if (disc >= 0.0) {
                float th = -b - sqrt(disc);
                if (th > 0.0) {
                    hitPlanet = true;
                    hitPlanetT = th;
                    vec3 hp = rd * th;
                    vec3 pn = normalize(hp - pCenter);
                    float ndl = dot(pn, sunDir);
                    float ndv = max(dot(pn, -rd), 0.0);
                    // Tilted banded atmospheric stripes
                    vec3 rAxis = normalize(vec3(-0.22, 0.94, 0.24));
                    float lat = dot(pn, rAxis);
                    float bands = 0.5 + 0.5 * sin(lat * 26.0 + noise3(pn * 6.0 + vec3(0.0, t * 0.04, 0.0)) * 2.4);
                    vec3 bandA = mix(uBg * 1.6, uPrimary * 0.72, 0.55);
                    vec3 bandB = mix(uPrimary * 0.85, uAccent * 0.95, 0.32);
                    vec3 albedo = mix(bandA, bandB, bands);
                    float day = smoothstep(-0.10, 0.32, ndl);
                    float fres = pow(1.0 - ndv, 3.2);
                    planetCol = albedo * (0.04 + 1.05 * max(ndl, 0.0))
                        + mix(uPrimary, uAccent, 0.35) * fres * (0.18 + 0.88 * day);
                    sky = planetCol;
                }
            }

            // Analytical planetary ring plane with crisp Cassini-style divisions and planet shadow!
            vec3 ringN = normalize(vec3(-0.24, 0.92, 0.30));
            float denom = dot(rd, ringN);
            if (abs(denom) > 0.001) {
                float rt = dot(pCenter, ringN) / denom;
                if (rt > 0.0) {
                    vec3 rHit = rd * rt;
                    float rr = length(rHit - pCenter);
                    if (rr > pRad * 1.24 && rr < pRad * 2.42) {
                        bool behindPlanet = hitPlanet && (rt > hitPlanetT);
                        if (!behindPlanet) {
                            float uRing = (rr - pRad * 1.24) / (pRad * 1.18);
                            float ringlets = 0.55 + 0.45 * sin(uRing * 54.0) * cos(uRing * 17.0);
                            float outer = (uRing - 0.58) * 16.0;
                            float inner = (uRing - 0.24) * 24.0;
                            float cassiniGap = 1.0 - 0.88 * exp(-outer * outer);
                            float innerGap = 1.0 - 0.65 * exp(-inner * inner);
                            float ringEdge = smoothstep(0.0, 0.08, uRing) * (1.0 - smoothstep(0.84, 1.0, uRing));
                            // Exact geometric shadow cast by the planet sphere onto its rings
                            vec3 fromCenter = rHit - pCenter;
                            float projSun = dot(fromCenter, sunDir);
                            float perpSun = length(fromCenter - sunDir * projSun);
                            float shadow = (projSun < 0.0) ? smoothstep(pRad * 0.94, pRad * 1.06, perpSun) : 1.0;
                            float alpha = clamp(ringEdge * cassiniGap * innerGap * (0.28 + 0.46 * ringlets), 0.0, 0.82);
                            vec3 ringCol = mix(uPrimary * 0.80, uAccent * 0.96, 0.42 + 0.35 * ringlets)
                                * (0.08 + 0.92 * shadow);
                            sky = mix(sky, ringCol, alpha);
                        }
                    }
                }
            }

            // Grazing golden-white solar flare on the upper-right horizon
            float sunDot = max(dot(rd, sunDir), 0.0);
            float sunCore = pow(sunDot, 220.0) * 1.75 + pow(sunDot, 26.0) * 0.42 + pow(sunDot, 6.0) * 0.14;
            vec3 sunTint = mix(uSecondary, uAccent, 0.68);
            sky += sunTint * sunCore;
            // Thin anamorphic lens flare from the grazing sun
            vec2 sunProj = sunDir.xy / max(-sunDir.z, 0.2);
            vec2 sd = skyUv - sunProj;
            float streak = exp(-abs(sd.y) * 90.0) * exp(-abs(sd.x) * 2.8) * 0.52;
            sky += mix(uSecondary, vec3(1.0, 0.96, 0.90), 0.55) * streak;
            return sky;
        }

        // Advancing 3D frost-dust motes rushing past the viewport along the flight vector
        vec3 frostDustLayer(vec2 uv, float t, float speed, float density, float seed) {
            float z = fract(seed - t * speed);
            float persp = mix(10.0, 1.1, 1.0 - z);
            vec2 q = uv * persp * density;
            vec2 id = floor(q) + seed * 37.0;
            vec2 gv = fract(q) - 0.5;
            float n = hash21(id);
            if (n < 0.86) return vec3(0.0);
            vec2 off = (vec2(hash21(id + 3.1), hash21(id + 9.4)) - 0.5) * 0.7;
            // Subtle radial stretch as motes zip close to camera
            vec2 rel = gv - off;
            float d = length(rel);
            float fade = smoothstep(0.0, 0.16, z) * (1.0 - smoothstep(0.72, 1.0, z));
            float glow = exp(-d * 26.0) * fade * smoothstep(0.86, 1.0, n);
            return mix(uPrimary, uAccent, fract(n * 17.0)) * glow;
        }

        void main() {
            float t = uTime * 0.65;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.18;
            vec2 uv = pBase - vec2(0.0, mix(0.02, 0.12, portraitBias()));

            float camZ = -t * 2.35;
            vec2 pathNow = kuiperPath(camZ);
            vec2 pathAhead = kuiperPath(camZ - 3.6);
            vec3 ro = vec3(pathNow.x + par.x * 0.70, pathNow.y + par.y * 0.55, camZ);
            vec3 lookAt = vec3(pathAhead.x, pathAhead.y + 0.15, camZ - 3.6);

            vec3 fwd = normalize(lookAt - ro);
            vec3 right = normalize(cross(fwd, vec3(0.0, 1.0, 0.0)));
            vec3 up = cross(right, fwd);
            // Gentle weightless banking roll
            vec2 rolled = rot2(sin(t * 0.22) * 0.09 + par.x * 0.14) * uv;
            vec3 rd = normalize(fwd * 1.42 + right * rolled.x + up * rolled.y);

            vec3 sunDir = normalize(vec3(0.62, 0.40, -0.67));
            vec3 col = kuiperSky(rd, sunDir, t);

            float dist, iceTag;
            vec3 n;
            if (traceBelt(ro, rd, t, dist, iceTag, n)) {
                vec3 hp = ro + rd * dist;
                float ndl = max(dot(n, sunDir), 0.0);
                float backBounce = max(dot(n, normalize(vec3(-0.6, 0.25, -0.5))), 0.0);
                float ndv = max(dot(n, -rd), 0.0);
                float fres = pow(1.0 - ndv, 3.4);

                // Micro-mineral crystal texture & frost veins
                float veins = smoothstep(0.55, 0.86, noise3(hp * 13.0 + 4.1));
                vec3 rockDark = mix(uBg * 1.4, vec3(0.08, 0.10, 0.14), 0.65);
                vec3 iceBase = mix(uPrimary * 0.58, uAccent * 0.90, 0.45 + 0.35 * iceTag);
                vec3 albedo = mix(rockDark, iceBase, 0.24 + 0.52 * veins * (0.4 + 0.6 * iceTag));

                // Specular icy crystal glints + grazing warm solar rim + cool giant planet bounce
                vec3 hVec = normalize(sunDir - rd);
                float spec = pow(max(dot(n, hVec), 0.0), mix(18.0, 52.0, veins)) * (0.55 + 1.05 * veins);
                vec3 sunCol = mix(uSecondary, uAccent, 0.55);

                vec3 rockCol = albedo * (0.08 + 1.45 * ndl) * mix(vec3(1.0), sunCol, 0.48);
                rockCol += uPrimary * albedo * backBounce * 0.36;
                rockCol += mix(uAccent, vec3(1.0), 0.62) * spec * 1.42;
                rockCol += mix(uSecondary, uPrimary, 0.36 * (1.0 - ndl)) * fres * (0.42 + 1.15 * ndl);

                // Subtle sunlit cosmic dust haze with distance so far boulders recede seamlessly into depth
                float fog = 1.0 - exp(-dist * dist * 0.0024);
                vec3 fogCol = mix(uBg * 0.65, mix(uPrimary, uSecondary, 0.35) * 0.16, 0.45);
                col = mix(rockCol, mix(col, fogCol, 0.38), clamp(fog, 0.0, 0.88));
            }

            // Advancing 3D ice-crystal dust motes rushing past the camera
            col += frostDustLayer(uv, t, 0.32, 2.8, 0.17) * 0.85;
            col += frostDustLayer(uv + vec2(0.14, -0.09), t, 0.52, 4.4, 0.63) * 0.55;
            col += frostDustLayer(uv - vec2(0.08, 0.19), t, 0.21, 1.9, 0.89) * 0.95;

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 3. Veil Transit: 3D Volumetric Interstellar Supernova Nebula Flythrough
     * Front-to-back Beer-Lambert volumetric raymarching gliding continuously through a winding
     * rose-magenta and ionized-emerald cosmic cloud canyon, with directional golden silver-lining
     * scattering, self-shadowing dark dust filaments, and advancing 3D embedded star pockets.
     */
    val VEIL_TRANSIT_FRAG = compose("""
        vec2 veilChannel(float z) {
            return vec2(sin(z * 0.24) * 1.25 + cos(z * 0.13) * 0.45,
                        cos(z * 0.20) * 0.92 + sin(z * 0.11) * 0.35);
        }

        float veilDensity(float rad, float cloud) {
            float wall = smoothstep(0.75, 2.30, rad);
            float bridge = smoothstep(0.68, 0.88, cloud) * smoothstep(0.32, 1.05, rad) * 0.42;
            return smoothstep(0.49, 0.83, cloud) * wall + bridge;
        }

        // Embedded 3D star clusters advancing smoothly forward through the nebula mist (zero cell box edges!)
        vec3 transitStars(vec2 uv, float t, float speed, float density, float seed) {
            float z = fract(seed - t * speed);
            float persp = 0.55 / (z + 0.08);
            vec2 q = uv * (density / persp * 2.8);
            vec2 id = floor(q) + seed * 53.0;
            vec2 gv = fract(q) - 0.5;
            float h = hash21(id);
            if (h < 0.82) return vec3(0.0);
            vec2 off = (vec2(hash21(id + 7.1), hash21(id + 15.9)) - 0.5) * 0.44;
            float d = length(gv - off);
            // Smooth cell edge taper guarantees zero square glow clipping on bright stars
            float cellSafe = 1.0 - smoothstep(0.24, 0.50, max(abs(gv.x), abs(gv.y)));
            float fade = smoothstep(0.0, 0.16, z) * (1.0 - smoothstep(0.66, 1.0, z));
            float mag = smoothstep(0.82, 1.0, h);
            float core = exp(-d * mix(54.0, 24.0, mag)) * (0.48 + 1.25 * mag) * fade;
            float halo = exp(-d * 13.5) * 0.30 * mag * fade * cellSafe;
            vec3 starCol = mix(uAccent, vec3(0.96, 0.99, 1.0), 0.55);
            starCol = mix(starCol, uSecondary, 0.38 * fract(h * 19.0));
            return starCol * (core + halo);
        }

        void main() {
            float t = uTime * 0.58;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.20;
            vec2 uv = pBase - vec2(0.0, mix(0.02, 0.11, portraitBias()));

            float camZ = t * 1.65;
            vec2 cNow = veilChannel(camZ);
            vec2 cLook = veilChannel(camZ + 3.4);
            vec3 ro = vec3(cNow.x + par.x * 0.62, cNow.y + par.y * 0.52, camZ);
            vec3 target = vec3(cLook.x, cLook.y, camZ + 3.4);

            vec3 fwd = normalize(target - ro);
            vec3 right = normalize(cross(fwd, vec3(0.0, 1.0, 0.0)));
            vec3 up = cross(right, fwd);
            vec2 banked = rot2(sin(t * 0.19) * 0.11 + par.x * 0.16) * uv;
            vec3 rd = normalize(fwd * 1.28 + right * banked.x + up * banked.y);

            // Deep starry space & distant golden-emerald supernova core down the open corridor
            vec2 skyUv = banked;
            float coreR = length(skyUv - vec2(0.0, 0.04));
            vec3 bgCol = uBg * 0.32;
            bgCol += voyageStarLayer(skyUv + par * 0.05, 16.0, uTime, 7.4, 0.73) * 1.15;
            bgCol += voyageStarLayer(skyUv - vec2(0.18, 0.26), 31.0, uTime * 0.7, 29.3, 0.84) * 0.72;
            bgCol += mix(uSecondary, uAccent, 0.42) * exp(-coreR * 5.2) * 0.58;
            bgCol += mix(uPrimary, uAccent, 0.58) * exp(-coreR * 15.0) * 0.78;

            // March the same depth in 20 wider steps. Scale scattering and
            // extinction by 26/20 to preserve the original optical thickness.
            float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            vec3 accum = vec3(0.0);
            float trans = 1.0;
            float rayT = 0.755 + ign * 0.10;
            vec3 light = normalize(vec3(0.24, 0.35, 0.90)) * 0.48;
            vec3 shadowCore = uBg * 0.9 + uPrimary * 0.14;

            for (int i = 0; i < 20; ++i) {
                float depth = rayT;
                rayT += 0.432 + rayT * 0.0589;
                vec3 wp = ro + rd * depth;
                vec2 fromCenter = wp.xy - veilChannel(wp.z);
                float rad = length(fromCenter);
                if (rad < 0.32) continue; // empty flight corridor

                // Preserve the turbulent domain warp and all four density octaves.
                vec3 q = wp * 0.36;
                vec3 warp = vec3(
                    noise3(q + vec3(2.1, -4.3, 1.7)),
                    noise3(q + vec3(-3.4, 1.9, 5.2)),
                    noise3(q + vec3(5.1, 3.2, -2.8))
                ) - 0.5;
                vec3 gas = q * 1.12 + warp * 1.38;
                vec3 ions = q * 2.65 - warp * 1.72;
                float n = noise3(ions);
                float d = veilDensity(rad, fbm3(gas) * 0.74 + n * 0.26);
                if (d <= 0.006) continue;

                // Probe along the light direction using the same local warp.
                // Replace the two finest shadow octaves with their average energy.
                vec3 litGas = gas + light * (0.36 * 1.12);
                vec3 litIons = ions + light * (0.36 * 2.65);
                float litNoise = 0.52 * noise3(litGas) +
                    0.2548 * noise3(litGas * 2.03 + vec3(13.7, 29.1, 7.3)) + 0.093;
                float litRadius = length(fromCenter + light.xy);
                float litDensity = veilDensity(litRadius, litNoise * 0.74 + noise3(litIons) * 0.26);
                float silverRim = clamp((d - litDensity) * 2.8 + 0.38, 0.04, 1.75);
                float depthFade = smoothstep(0.7, 2.4, depth) * exp(-depth * 0.092);

                float ionize = smoothstep(0.34, 0.74, n) * (1.0 - smoothstep(0.65, 2.5, rad));
                vec3 baseGas = mix(uPrimary * 1.18, uSecondary * 1.15, ionize);
                vec3 shadedGas = mix(shadowCore, baseGas, clamp(silverRim * 0.82, 0.0, 1.0));
                shadedGas += uAccent * pow(max(silverRim - 0.58, 0.0), 1.9) * 0.95;
                shadedGas += mix(uSecondary, uAccent, 0.35) * smoothstep(0.50, 0.92, ionize) * 0.55;

                float opticalDepth = d * depthFade;
                accum += trans * shadedGas * (opticalDepth * 0.364 * 1.48);
                trans *= exp(-opticalDepth * 0.442);
                if (trans < 0.03) break;
            }

            vec3 col = accum + bgCol * trans;

            // Advancing 3D embedded newborn stars gliding smoothly through and past the nebula mist
            col += transitStars(banked, t, 0.18, 2.4, 0.13) * (0.48 + 0.52 * trans);
            col += transitStars(banked + vec2(0.11, -0.07), t, 0.30, 3.8, 0.59) * (0.58 + 0.42 * trans);
            col += transitStars(banked - vec2(0.09, 0.16), t, 0.44, 5.4, 0.87) * 0.86;

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
