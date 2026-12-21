package com.aether.livewall.render

/**
 * Five gallery-grade procedural OpenGL ES 3.0 shaders crafted for QHD+ AMOLED displays.
 * Each reuses [AetherShaders.COMMON_HEADER] helpers (FBM noise, ACES tone mapping, parallax,
 * touch shockwave ripples, OLED dithering) so every palette and slider works across engines.
 */
object AetherMasterShaders {

    /**
     * 1. Gargantua: Relativistic Black Hole
     * Gravitationally lensed accretion disk bending over AND beneath the shadow sphere,
     * asymmetric Doppler beaming, razor photon ring, spiral plasma streaks, and lensed star arcs.
     */
    val GARGANTUA_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        float starArcField(vec2 p, float rHole, float t) {
            // Gravitational deflection pushes star coordinates outward near the Einstein radius
            float r = length(p);
            float warp = rHole * rHole * 0.48 / max(r, 0.06);
            vec2 sp = p * (1.0 + warp * 0.85);
            vec2 gv = fract(sp * 8.8) - 0.5;
            vec2 id = floor(sp * 8.8);
            float n = hash21(id + 4.3);
            if (n < 0.80) return 0.0;
            vec2 off = (vec2(hash21(id + 9.1), hash21(id + 2.7)) - 0.5) * 0.65;
            float d = length(gv - off);
            float tw = 0.6 + 0.4 * sin(t * (1.4 + fract(n * 19.0) * 2.2) + n * 37.0);
            float s = exp(-d * (42.0 + fract(n * 13.0) * 26.0)) * tw;
            if (n > 0.96) {
                vec2 q = abs(gv - off);
                s += exp(-q.x * 72.0) * exp(-q.y * 12.0) * 0.55 * tw;
                s += exp(-q.y * 72.0) * exp(-q.x * 12.0) * 0.55 * tw;
            }
            return s * smoothstep(rHole * 0.98, rHole * 1.45, r);
        }

        float diskNoise(float radius, float angle, float t) {
            // Seamless swirl using periodic polar coordinates around the black hole axis
            float twist = angle + 2.6 / max(radius, 0.22) - t * (1.25 / max(radius, 0.28));
            vec2 p1 = vec2(cos(twist), sin(twist)) * (radius * 4.4);
            vec2 p2 = vec2(cos(twist * 2.0 + 1.3), sin(twist * 2.0 + 1.3)) * (radius * 7.8);
            float f1 = fbm4(p1 + vec2(t * 0.14, -t * 0.10));
            float f2 = fbm4(p2 - vec2(t * 0.20, t * 0.12));
            return clamp(f1 * 0.65 + f2 * 0.55, 0.0, 1.0);
        }

        void main() {
            float t = uTime * 0.52;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.12;
            vec2 center = vec2(0.0, 0.33) - par * 0.2;
            vec2 pc = pBase - center;

            // Tilt the accretion disk diagonally for cinematic widescreen drama on a tall phone
            float tilt = -0.24 + par.x * 0.08;
            float cs = cos(tilt), sn = sin(tilt);
            vec2 q = mat2(cs, -sn, sn, cs) * pc;

            float r = length(q);
            float rHole = 0.158;

            // True obsidian deep-space backdrop with subtle lensed star field
            vec3 col = uBg * 0.55;
            float stars = starArcField(pc + par * 0.08, rHole, uTime);
            col += mix(vec3(0.92, 0.95, 1.0), uAccent, 0.3) * stars * 0.95;

            // Soft galactic nebula haze tucked far behind the plane
            float planeHaze = exp(-abs(q.y) * 4.2) * exp(-r * 1.4);
            col += mix(uSecondary, uPrimary, 0.35) * planeHaze * 0.14;

            float doppler = mix(0.48, 1.55, smoothstep(0.45, -0.45, q.x));
            vec3 hotCol = mix(uAccent, vec3(1.0, 0.97, 0.92), 0.58);
            float rBend = length(vec2(q.x * 0.92, q.y * 1.02));
            // Even the widest halo is below its 0.004 threshold beyond this radius.
            if (r <= rHole * 0.955) {
                col = vec3(0.0);
            } else if (rBend < 0.64) {
                // 1. Gravitationally-lensed upper & lower halo arcs (skip 8-octave noise in empty black sky!)
                float bandTop = exp(-pow(max((rBend - rHole * 1.32) * 14.5, 0.0), 1.55)) * smoothstep(-0.04, 0.12, q.y);
                float bandBot = exp(-pow(max((rBend - rHole * 1.24) * 17.5, 0.0), 1.55)) * smoothstep(0.04, -0.10, q.y);
                float haloOuter = exp(-pow(max((rBend - rHole * 1.62) * 7.8, 0.0), 1.6)) * smoothstep(-0.05, 0.18, abs(q.y));
                float haloEnv = bandTop + bandBot + haloOuter;
                vec3 warmCol = mix(uSecondary, uPrimary, 0.55);

                if (haloEnv > 0.004) {
                    float angHalo = atan(q.y, q.x);
                    float haloStreaks = diskNoise(rBend * 1.65, angHalo + 1.2, t * 0.85);
                    vec3 haloCol = mix(warmCol, hotCol, clamp(haloStreaks * 0.85 + (doppler - 0.5) * 0.45, 0.0, 1.0));
                    col += haloCol * (bandTop * 1.15 + bandBot * 0.82) * (0.45 + 0.78 * haloStreaks) * doppler;
                    col += mix(uSecondary, uPrimary, 0.4) * haloOuter * (0.35 + 0.65 * haloStreaks) * 0.46;
                }

                // 2. Crisp razor Einstein photon ring hugging the event horizon
                float photon = exp(-pow(max(abs(r - rHole * 1.025) * 120.0, 0.0), 1.3));
                float photonSoft = exp(-pow(max(abs(r - rHole * 1.05) * 32.0, 0.0), 1.45));
                vec3 photonCol = mix(uPrimary, hotCol, smoothstep(0.3, -0.3, q.x));
                col += photonCol * photon * 1.65 + uPrimary * photonSoft * 0.52 * doppler;

                // 3. Punch out pure pitch-black event horizon shadow (back disk behind it stays occluded!)
                float shadow = smoothstep(rHole * 1.015, rHole * 0.955, r);
                col = mix(col, vec3(0.0), shadow);
            }

            // 4. Foreground horizontal accretion disk (skip plasma noise outside disk band!)
            if (abs(q.y) < 0.22) {
                vec2 dq = vec2(q.x, q.y * 5.8);
                float dr = length(dq);
                float inFront = smoothstep(-0.025, 0.015, -q.y);
                float wingMask = smoothstep(rHole * 0.78, rHole * 1.18, dr)
                    * exp(-max(dr - rHole * 1.15, 0.0) * 3.1)
                    * exp(-abs(q.y) * (24.0 / (1.0 + dr * 1.2)));
                float diskProfile = mix(wingMask * smoothstep(rHole * 0.96, rHole * 1.14, abs(q.x)), wingMask, inFront);
                if (diskProfile > 0.003) {
                    float turb = diskNoise(dr, atan(dq.y, dq.x), t * 1.1);
                    float ridge = 0.52 + 0.48 * sin(dr * 48.0 - t * 2.2 + turb * 5.5);
                    vec3 dCol = mix(uSecondary * 0.85, uPrimary, smoothstep(0.18, 0.68, turb));
                    dCol = mix(dCol, hotCol, clamp(smoothstep(0.45, 0.92, turb * ridge) * doppler * 0.78, 0.0, 1.0));
                    col += dCol * diskProfile * (0.48 + 0.95 * turb * ridge) * doppler;
                }
                float flare = exp(-abs(q.y) * 105.0) * exp(-max(dr - rHole * 1.05, 0.0) * 2.6);
                col += hotCol * flare * mix(0.28, 0.88, inFront) * doppler * 0.65;
            }

            // Subtle lens-flare ambient dust sparks drifting slowly inward
            vec2 sparkUv = (pc + par * 0.35) * 4.8;
            sparkUv.x -= uTime * 0.05;
            vec2 sid = floor(sparkUv);
            vec2 sgv = fract(sparkUv) - 0.5;
            float sparkN = hash21(sid + 77.2);
            if (sparkN > 0.82 && r > rHole * 1.15) {
                float sd = length(sgv - (vec2(hash21(sid + 2.1), hash21(sid + 8.3)) - 0.5) * 0.5);
                col += mix(uPrimary, hotCol, fract(sparkN * 5.0)) * exp(-sd * 36.0) * 0.55;
            }

            // Gravitational touch ripples
            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * 2. Astral Medusa: Bioluminescent Deep-Sea Glass Jellyfish
     * Translucent pulsing bell with neural vein glow, Fresnel iridescent dome rim,
     * seven undulating silk tentacles, drifting deep-sea light rays, and rising micro-bubbles.
     */
    val MEDUSA_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        float sdBell(vec2 p, float pulse) {
            float w = 0.245 * (1.0 + pulse * 0.09);
            float h = 0.195 * (1.0 - pulse * 0.06);
            // Smooth scalloped umbrella curve
            float scallop = sin(p.x * 38.0) * 0.008 * smoothstep(-0.02, -0.10, p.y);
            vec2 q = vec2(p.x / max(w, 1e-4), (p.y + 0.02 - scallop) / max(h, 1e-4));
            float dome = length(q) - 1.0;
            // Tuck bottom slightly inward for organic jellyfish silhouette
            float cut = (-0.06 - p.y) - cos(p.x / max(w, 1e-4) * 1.55) * 0.03;
            return max(dome * min(w, h), cut);
        }

        void main() {
            float t = uTime * 0.72;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.12;

            // Deep abyssal ocean gradient with faint sunlit god rays from the surface
            vec3 col = mix(uBg * 0.45, mix(uBg, uSecondary * 0.22, 0.48), smoothstep(-0.85, 0.95, vUv.y));
            float rayX = pBase.x + par.x * 0.35 + (pBase.y - 0.8) * 0.22;
            float godRays = pow(max(0.5 + 0.5 * sin(rayX * 9.5 + sin(t * 0.35 + rayX * 2.0) * 0.8), 0.0), 4.0)
                * smoothstep(-0.3, 1.0, pBase.y);
            col += mix(uPrimary, uSecondary, 0.4) * godRays * 0.095;

            // Gentle swimming bob & contraction cycle
            float swimPhase = t * 1.35;
            float pulse = sin(swimPhase) * 0.5 + sin(swimPhase * 2.0 - 0.6) * 0.15;
            vec2 jellyCenter = vec2(sin(t * 0.26) * 0.045, 0.38 + sin(swimPhase - 0.7) * 0.032) - par * 0.22;
            vec2 pj = pBase - jellyCenter;
            float tilt = sin(t * 0.26 - 0.5) * 0.12 - par.x * 0.1;
            float cs = cos(tilt), sn = sin(tilt);
            pj = mat2(cs, -sn, sn, cs) * pj;

            // 1. Seven flowing translucent silk tentacles (skipped completely outside jellyfish column!)
            float below = -pj.y - 0.04;
            if (below > -0.02 && below < 0.86 && abs(pj.x) < 0.42) {
                vec3 tentCol = vec3(0.0);
                for (int i = 0; i < 7; i++) {
                    float fi = float(i) - 3.0;
                    float norm = fi / 3.0;
                    float anchorX = norm * 0.175 * (1.0 + pulse * 0.08);
                    float span = 0.86 - abs(norm) * 0.18;
                    if (below >= span) continue;
                    float reach = max(below / span, 0.0);
                    float env = smoothstep(-0.02, 0.04, below) * pow(max(1.0 - reach, 0.0), 1.35);
                    float sway = sin(below * (7.5 + abs(fi) * 0.9) - swimPhase * 1.45 + fi * 1.15) * (0.022 + below * 0.068)
                        + sin(below * 3.8 - t * 0.9 + fi * 0.7) * 0.028 * reach;
                    float dx = abs(pj.x - (anchorX + sway + par.x * below * 0.18));
                    float thick = mix(0.011, 0.0028, reach) * (abs(fi) < 1.5 ? 1.45 : 0.85);
                    float coreLine = exp(-dx / max(thick, 1e-4));
                    float glowLine = exp(-dx / max(thick * 4.8, 1e-4)) * 0.34;
                    float bead = pow(max(0.5 + 0.5 * sin(below * 18.0 - swimPhase * 2.4 + fi * 1.9), 0.0), 8.0);
                    vec3 tc = mix(uPrimary, uSecondary, 0.35 + 0.5 * abs(norm));
                    tc = mix(tc, uAccent, bead * 0.65 + (1.0 - reach) * 0.18);
                    tentCol += tc * (coreLine * 0.85 + glowLine + bead * coreLine * 0.8) * env;
                }
                col += tentCol * 0.92;
            }

            // 2. Translucent pulsing glass bell (outer glow -> inner organ glow -> razor Fresnel rim)
            float d = sdBell(pj, pulse);
            float bellMask = smoothstep(0.005, -0.006, d);
            float outerGlow = exp(-max(d, 0.0) * 14.0);
            float rim = exp(-abs(d) * 78.0);

            vec3 bellGrad = mix(uSecondary, uPrimary, smoothstep(-0.08, 0.16, pj.y));
            col += bellGrad * outerGlow * 0.40;
            if (d < 0.125) {
                // Inner glowing horseshoe bioluminescent organs & radial rib veins
                float ang = atan(pj.y + 0.05, pj.x);
                float ribFreq = 18.0;
                float ribs = pow(max(0.5 + 0.5 * sin(ang * ribFreq), 0.0), 5.0);
                float ribWave = 0.5 + 0.5 * sin(length(pj) * 14.0 - swimPhase * 2.0);
                float coreOrgan = exp(-length((pj - vec2(0.0, 0.02)) * vec2(1.4, 1.8)) * 9.5);
                float bellSpec = exp(-length((pj - vec2(-0.08, 0.085)) * vec2(1.3, 2.2)) * 12.0);

                vec3 insideCol = bellGrad * (0.28 + 0.52 * ribs * ribWave)
                    + mix(uAccent, vec3(1.0), 0.45) * coreOrgan * (0.75 + 0.35 * sin(swimPhase))
                    + vec3(0.92, 0.98, 1.0) * bellSpec * 0.52;
                vec3 rimCol = mix(uPrimary, uAccent, smoothstep(-0.08, 0.12, pj.y + sin(ang * 2.0 + t) * 0.06));

                col = mix(col, insideCol, bellMask * 0.86);
                col += mix(rimCol, vec3(1.0), 0.32) * rim * 1.15;
            }

            // Rising luminous micro-bubbles & ocean plankton specks
            vec2 bu = (pBase + par * 0.55) * 5.6;
            bu.y -= uTime * 0.14;
            vec2 bid = floor(bu);
            vec2 bgv = fract(bu) - 0.5;
            float bn = hash21(bid + 31.4);
            if (bn > 0.78) {
                vec2 boff = vec2(sin(uTime * 0.8 + bn * 20.0) * 0.2, cos(uTime * 0.6 + bn * 15.0) * 0.18);
                float bd = length(bgv - boff);
                float bSize = 0.04 + fract(bn * 17.0) * 0.05;
                float ring = exp(-abs(bd - bSize) * 65.0) * 0.65 + exp(-bd * 28.0) * 0.45;
                col += mix(uPrimary, uAccent, fract(bn * 9.0)) * ring * 0.58;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.92;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * 3. Shattered Prism: Ray-traced 3D Crystal Monolith
     * Floating faceted octahedron-prism with orbital crystal shards, studio Fresnel reflection,
     * rainbow chromatic edge dispersion, glowing internal caustic core, and soft shadow aura.
     */
    val PRISM_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        mat3 rotateXZ(float a) {
            float c = cos(a), s = sin(a);
            return mat3(c,0,s, 0,1,0, -s,0,c);
        }

        mat3 rotateXY(float a) {
            float c = cos(a), s = sin(a);
            return mat3(c,s,0, -s,c,0, 0,0,1);
        }

        mat3 rotateYZ(float a) {
            float c = cos(a), s = sin(a);
            return mat3(1,0,0, 0,c,s, 0,-s,c);
        }

        // An octahedron is the intersection of four pairs of parallel planes.
        vec4 facetPairs(vec3 p) {
            return p.x + vec4(p.y, p.y, -p.y, -p.y) + vec4(p.z, -p.z, p.z, -p.z);
        }

        void crystal(vec3 ro, vec3 rd, mat3 toLocal, float size, float shard,
                     inout float best, inout float closest, inout vec3 normal, inout float isShard) {
            vec3 o = toLocal * ro;
            vec3 d = toLocal * rd;
            vec4 q = facetPairs(o);
            vec4 v = facetPairs(d);
            v = mix(v, vec4(1e-6), lessThan(abs(v), vec4(1e-6)));
            vec4 ta = (-size - q) / v;
            vec4 tb = ( size - q) / v;
            vec4 lo = min(ta, tb);
            vec4 hi = max(ta, tb);
            float enter = max(max(lo.x, lo.y), max(lo.z, lo.w));
            float leave = min(min(hi.x, hi.y), min(hi.z, hi.w));
            if (enter <= leave && enter > 0.0) {
                if (enter < best) {
                    best = enter;
                    isShard = shard;
                    // Smooth the sign of the facet gradient across a narrow bevel.
                    vec3 g = clamp((o + d * enter) / 0.0025, -1.0, 1.0);
                    normal = normalize(g * toLocal);
                }
            } else if (best > 4.2) {
                // Approximate the halo by the distance to the three diamond
                // cross sections. Each is a line segment in its first quadrant.
                vec3 t = -o / mix(d, vec3(1e-6), lessThan(abs(d), vec3(1e-6)));
                vec3 a = abs(o.yzx + d.yzx * t);
                vec3 b = abs(o.zxy + d.zxy * t);
                vec3 k = clamp(0.5 * (a - b + size), 0.0, size);
                vec3 r = a - k;
                vec3 s = b - (size - k);
                vec3 d2 = r * r + s * s;
                float halo = sqrt(min(d2.x, min(d2.y, d2.z)));
                closest = min(closest, halo * mix(0.86, 1.0, shard));
            }
        }

        void main() {
            float t = uTime * 0.72;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;

            // Frame crystal high in the upper third above Gallery title & beneath lock-screen clock
            vec2 screenP = pBase - vec2(0.0, 0.34);
            vec3 ro = vec3(par.x * 0.22, par.y * 0.18, 2.05);
            vec3 rd = normalize(vec3(screenP, -1.72));

            // Deep obsidian void with radiant spectral caustic beams fanning outward from crystal
            vec3 col = uBg * 0.55;
            float backHalo = exp(-length(screenP) * 2.8);
            col += mix(uSecondary, uPrimary, 0.5 + 0.5 * sin(screenP.x * 2.5 + t * 0.4)) * backHalo * 0.38;
            float beam1 = exp(-abs(screenP.x * 0.56 + screenP.y * 0.83 + sin(t * 0.35) * 0.05) * 10.5) * exp(-length(screenP) * 1.35);
            float beam2 = exp(-abs(screenP.x * 0.78 - screenP.y * 0.62 - 0.04) * 13.0) * exp(-length(screenP) * 1.55);
            float beam3 = exp(-abs(screenP.y) * 32.0) * exp(-abs(screenP.x) * 2.6);
            col += uPrimary * beam1 * 0.40 + uAccent * beam2 * 0.30 + mix(uSecondary, vec3(1.0), 0.35) * beam3 * 0.32;

            // Reject rays outside the complete cluster before testing individual crystals.
            float b = dot(ro, rd);
            float c = dot(ro, ro) - 0.68 * 0.68;
            float disc = b * b - c;
            float closestDist = 9.0;
            float hitShard = 0.0;
            float dist = 9.0;
            vec3 n = vec3(0.0);
            if (disc > 0.0) {
                mat3 scale = mat3(1.18,0,0, 0,0.74,0, 0,0,1.18);
                mat3 hero = scale * rotateXY(sin(t * 0.28) * 0.14 + uParallax.y * 0.35)
                                  * rotateXZ(t * 0.36 + uParallax.x * 0.75);
                crystal(ro - vec3(0.0, sin(t * 0.85) * 0.038, 0.0), rd, hero, 0.33,
                        0.0, dist, closestDist, n, hitShard);

                for (int i = 0; i < 3; i++) {
                    float fi = float(i);
                    float a = t * (0.48 + fi * 0.11) + fi * 2.094395;
                    float rad = 0.44 + sin(t * 0.55 + fi * 1.7) * 0.04;
                    vec3 center = vec3(cos(a) * rad, sin(a * 1.3 + fi) * 0.17, sin(a) * rad * 0.50);
                    mat3 spin = rotateYZ(t * 0.75 - fi) * rotateXZ(t * 1.1 + fi);
                    crystal(ro - center, rd, spin, 0.056 + fi * 0.010,
                            1.0, dist, closestDist, n, hitShard);
                }
            }

            // Soft luminous halo hugging the crystal perimeter
            col += mix(uPrimary, uSecondary, 0.45) * exp(-closestDist * 18.0) * 0.28;

            float edgeLine = clamp(length(fwidth(n)) * 2.2, 0.0, 1.0);
            if (dist < 4.2) {
                vec3 p = ro + rd * dist;
                vec3 v = -rd;
                vec3 l1 = normalize(vec3(-0.72 + uParallax.x * 0.55, 0.82 + uParallax.y * 0.4, 0.82));
                vec3 l2 = normalize(vec3(0.85 - uParallax.x * 0.45, -0.45, 0.65));

                float fresnel = pow(max(1.0 - max(dot(n, v), 0.0), 0.0), 2.1);
                float spec1 = pow(max(dot(reflect(-l1, n), v), 0.0), 72.0);
                float spec2 = pow(max(dot(reflect(-l2, n), v), 0.0), 48.0);

                // Spectral rainbow dispersion across each facet reflection angle
                vec3 refDir = reflect(rd, n);
                float disp = dot(refDir, vec3(0.58, 0.62, -0.53));
                vec3 prismCol = mix(uPrimary, uSecondary, smoothstep(-0.65, 0.25, disp));
                prismCol = mix(prismCol, uAccent, smoothstep(0.12, 0.88, disp));

                // Deep jewel smoked glass base + radiant inner core heart + crisp glowing facet edges
                float coreGlow = exp(-length(p.xy) * 5.6) * (1.0 - hitShard * 0.3);
                float innerFace = 0.5 + 0.5 * dot(n, normalize(vec3(sin(t), cos(t * 0.8), 0.5)));
                float facetRim = smoothstep(0.28, 0.82, edgeLine);

                col = uBg * 0.28
                    + mix(uSecondary * 0.45, prismCol * 0.52, innerFace) * 0.36
                    + prismCol * fresnel * 1.15
                    + mix(uAccent, vec3(1.0), 0.6) * coreGlow * 0.88
                    + vec3(1.0, 0.99, 0.96) * spec1 * 1.55
                    + uPrimary * spec2 * 0.95
                    + mix(prismCol, vec3(1.0), 0.55) * facetRim * 0.92;
            }

            // Crisp floating stardust specks around the monolith
            vec2 su = (pBase + par * 0.55) * 6.5;
            su.y -= uTime * 0.06;
            vec2 sid = floor(su);
            vec2 sgv = fract(su) - 0.5;
            float sn = hash21(sid + 11.7);
            if (sn > 0.80) {
                float sd = length(sgv - (vec2(hash21(sid + 3.0), hash21(sid + 9.0)) - 0.5) * 0.5);
                float tw = 0.5 + 0.5 * sin(uTime * 1.8 + sn * 30.0);
                col += mix(uAccent, uPrimary, fract(sn * 7.0)) * exp(-sd * 44.0) * tw * 0.82;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.95;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * 4. Neon Rain: Rainy Window Glass Refracting Soft City Bokeh
     * Atmospheric cozy cyber-noir: glowing out-of-focus neon city bokeh orbs viewed through
     * dark steamed glass with animated sliding raindrops that refract the city lights!
     */
    val NEON_RAIN_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        vec3 cityBokeh(vec2 uv, float t) {
            vec3 bg = mix(uBg * 0.55, mix(uBg, uSecondary * 0.22, 0.55), smoothstep(-0.25, 0.85, uv.y));
            // Misty nocturnal city horizon glow
            float horizon = exp(-abs(uv.y - 0.14) * 3.2);
            bg += mix(uPrimary, uSecondary, 0.55) * horizon * 0.20;
            float streak = pow(max(0.5 + 0.5 * sin(uv.x * 5.2 + 0.7), 0.0), 5.0);
            bg += mix(uPrimary, uAccent, 0.45) * streak * smoothstep(0.65, -0.45, uv.y) * 0.14;

            // Rich, lush out-of-focus neon city bokeh discs clustered like a real telephoto lens at night
            vec3 bokeh = vec3(0.0);
            for (int i = 0; i < 18; i++) {
                float fi = float(i);
                float bx = (hash21(vec2(fi * 1.37, 2.91)) - 0.5) * 1.12;
                float by = (hash21(vec2(fi * 4.13, 8.77)) - 0.5) * 1.15 + 0.22;
                float size = 0.068 + hash21(vec2(fi, 5.2)) * 0.135;
                vec2 drift = vec2(sin(t * 0.18 + fi) * 0.016, cos(t * 0.14 + fi * 1.4) * 0.014);
                float d = length(uv - (vec2(bx, by) + drift));
                float disc = smoothstep(size, size * 0.12, d);
                float edge = (d / size - 0.84) * 12.5;
                float rim = exp(-edge * edge) * 0.35;
                float sel = fract(fi * 0.38196);
                vec3 c = (sel < 0.36) ? uPrimary : ((sel < 0.68) ? uAccent : uSecondary);
                float pulse = 0.72 + 0.28 * sin(t * (0.45 + fract(fi * 0.7) * 0.7) + fi * 2.1);
                bokeh += c * (disc * 0.42 + rim * 0.26) * pulse;
            }
            return bg + bokeh;
        }

        // Returns vec3(refractX, refractY, dropCoverage) for solid glassy raindrops (no hollow rings!)
        vec3 dropLayer(vec2 uv, float t, float scale, float speed) {
            vec2 a = vec2(scale * 1.25, scale * 0.62);
            vec2 st = uv * a;
            st.y += t * speed;
            vec2 id = floor(st);
            vec2 gv = fract(st) - 0.5;
            float n = hash21(id);
            float tLocal = t * speed + n * 6.28318;
            float y = -sin(tLocal + sin(tLocal + sin(tLocal) * 0.45)) * 0.38;
            float x = (n - 0.5) * 0.72 + sin(gv.y * 7.0 + n * 19.0) * 0.07;
            vec2 p = gv - vec2(x, y);
            // Smooth teardrop falling head
            float dMain = length(p * vec2(1.0, 0.72));
            float mainDrop = smoothstep(0.115, 0.02, dMain);
            // Trailing spherical beads left above the sliding head
            vec2 trailCell = vec2(gv.x - x, fract(gv.y * 4.5 + n * 3.0) - 0.5);
            float trailZone = smoothstep(y, y + 0.05, gv.y) * smoothstep(0.50, 0.04, gv.y - y);
            float beadMask = smoothstep(0.058, 0.012, length(trailCell * vec2(1.0, 0.52))) * trailZone;
            float cov = clamp(max(mainDrop, beadMask * 0.85), 0.0, 1.0);
            vec2 lensOffset = p * mainDrop * 1.9 + trailCell * beadMask * 1.05;
            return vec3(lensOffset, cov);
        }

        void main() {
            float t = uTime * 0.62;
            vec2 pBase = toCentered(vUv);
            vec2 par = uParallax * 0.14;

            // Fine delicate rain mist beads across the glass pane
            vec2 fg = pBase * 15.0;
            vec2 fid = floor(fg);
            vec2 fgv = fract(fg) - 0.5;
            float fn = hash21(fid + 21.7);
            vec2 foff = (vec2(hash21(fid + 3.1), hash21(fid + 7.9)) - 0.5) * 0.52;
            vec2 fp = fgv - foff;
            float fd = length(fp);
            float staticDrop = (fn > 0.70) ? smoothstep(0.19, 0.03, fd) : 0.0;
            float staticGlint = (fn > 0.70) ? exp(-length(fp - vec2(-0.045, 0.05)) * 24.0) * staticDrop : 0.0;

            vec3 d1 = dropLayer(pBase + vec2(0.31, 0.0), t, 4.4, 0.24);
            vec3 d2 = dropLayer(pBase + vec2(1.72, 0.5), t * 0.85, 7.0, 0.16);
            vec2 refractVec = d1.xy * 0.24 + d2.xy * 0.14 + fp * staticDrop * 0.04;
            float dropCov = clamp(max(max(d1.z, d2.z * 0.85), staticDrop * 0.65), 0.0, 1.0);

            // Fold the two exposure-weighted samples into one lens displacement.
            // The background varies slowly over a droplet, so keep the first-order
            // refraction and avoid a second 18-light pass through wet pixels.
            vec2 bgUv = pBase + par * 0.35;
            float exposure = mix(0.85, 1.48, dropCov);
            vec2 lens = refractVec * (1.15 * 1.48 * dropCov / exposure);
            vec3 col = cityBokeh(bgUv - lens, t) * exposure;

            // Clean top-left wet specular pearl highlights (glassy dome look)
            float glint1 = exp(-length(d1.xy - vec2(-0.04, 0.05)) * 18.0) * d1.z;
            float glint2 = exp(-length(d2.xy - vec2(-0.03, 0.04)) * 22.0) * d2.z;
            col += mix(uPrimary, vec3(1.0), 0.72) * (glint1 * 0.42 + glint2 * 0.28 + staticGlint * 0.24);

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.9;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()

    /**
     * 5. Gilded Kintsugi: Sculpted Dark Volcanic Obsidian Veined with Molten Gold
     * Luxury horology / dark marble aesthetic: cracked organic basalt reliefs illuminated by
     * traveling molten-gold veins, PBR specular sheen following phone tilt, and subtle rising embers.
     */
    val KINTSUGI_FRAG = AetherShaders.COMMON_HEADER + "\n" + """
        // Voronoi cell distance returning (edge distance, cell id hash) for razor organic porcelain fractures
        vec2 voronoiEdge(vec2 x) {
            vec2 n = floor(x);
            vec2 f = fract(x);
            vec2 mg, mr;
            float md = 8.0;
            float cid = 0.0;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    vec2 g = vec2(float(i), float(j));
                    vec2 o = vec2(hash21(n + g + 1.1), hash21(n + g + 5.7));
                    vec2 r = g + o - f;
                    float d = dot(r, r);
                    if (d < md) {
                        md = d;
                        mr = r;
                        mg = g;
                        cid = hash21(n + g + 19.3);
                    }
                }
            }
            md = 8.0;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    vec2 g = mg + vec2(float(i), float(j));
                    vec2 o = vec2(hash21(n + g + 1.1), hash21(n + g + 5.7));
                    vec2 r = g + o - f;
                    if (dot(mr - r, mr - r) > 1e-5) {
                        md = min(md, dot(0.5 * (mr + r), normalize(r - mr)));
                    }
                }
            }
            return vec2(md, cid);
        }

        void main() {
            float t = uTime * 0.42;
            vec2 pBase = toCentered(vUv);
            vec2 p = pBase + uParallax * 0.08;

            // Gentle domain warp bends geometric cracks into organic sculptural marble rivers
            vec2 warp = vec2(
                fbm4(p * 2.2 + vec2(1.4, 3.7)),
                fbm4(p * 2.2 + vec2(6.2, 1.9))
            ) - 0.5;
            vec2 wp = p * 2.7 + warp * 0.85;

            vec2 vor = voronoiEdge(wp);
            float edge = vor.x;
            float cellId = vor.y;

            // Volcanic obsidian stone relief with fine mineral grain
            float grain = fbm4(p * 8.5 + warp * 1.4);
            vec3 stoneNormal = normalize(vec3(
                (grain - 0.5) * 0.48 + (cellId - 0.5) * 0.22,
                (fbm4(p * 8.5 + vec2(0.05, 0.0)) - grain) * 2.4 + (fract(cellId * 7.0) - 0.5) * 0.22,
                1.0
            ));
            vec3 lightDir = normalize(vec3(-0.55 + uParallax.x * 0.72, 0.65 + uParallax.y * 0.55, 0.62));
            vec3 halfVec = normalize(lightDir + vec3(0.0, 0.0, 1.0));
            float stoneSpec = pow(max(dot(stoneNormal, halfVec), 0.0), 42.0);
            float stoneDiff = max(dot(stoneNormal, lightDir), 0.0);

            vec3 stoneCol = uBg * (0.65 + 0.55 * grain)
                + uSecondary * stoneDiff * 0.06
                + mix(uPrimary, vec3(1.0), 0.4) * stoneSpec * 0.16;

            // Molten kintsugi gold seams hugging the Voronoi fractures
            float vein = 0.0;
            if (edge < 0.036) {
                float width = 0.022 + 0.014 * fbm4(wp * 3.1 + 4.0);
                vein = smoothstep(width, width * 0.22, edge);
            }
            float veinHalo = exp(-edge * 18.0);
            // Traveling shimmering molten pulse sweeping diagonally across the slab
            float sweep = pow(max(0.5 + 0.5 * sin(p.x * 3.6 + p.y * 2.8 - t * 1.85 + warp.x * 3.2), 0.0), 4.0);
            float goldSpec = pow(max(dot(normalize(vec3(warp.x, warp.y, 0.9)), halfVec), 0.0), 28.0);

            vec3 goldBase = mix(uSecondary * 0.9, uPrimary, 0.55 + 0.45 * sweep);
            vec3 goldHot = mix(uAccent, vec3(1.0, 0.97, 0.88), 0.55);
            vec3 goldCol = mix(goldBase, goldHot, clamp(sweep * 0.85 + goldSpec * 0.75, 0.0, 1.0));

            // Fine secondary hairline fractures (skipped in dark stone valleys & inside solid gold veins!)
            float hairline = 0.0;
            if (grain > 0.40 && vein < 0.96) {
                vec2 vorFine = voronoiEdge(wp * 2.15 + vec2(3.1, 7.4));
                hairline = smoothstep(0.014, 0.002, vorFine.x) * smoothstep(0.4, 0.8, grain);
            }

            vec3 col = stoneCol;
            col += mix(uPrimary, uAccent, 0.4) * veinHalo * (0.14 + 0.26 * sweep);
            col += goldCol * hairline * 0.34;
            col = mix(col, goldCol * (1.05 + 0.55 * sweep), vein);

            // Delicate rising molten spark embers
            vec2 emUv = (pBase + uParallax * 0.35) * 6.0;
            emUv.y -= uTime * 0.12;
            vec2 eid = floor(emUv);
            vec2 egv = fract(emUv) - 0.5;
            float en = hash21(eid + 61.8);
            if (en > 0.84) {
                vec2 eoff = vec2(sin(uTime * 0.7 + en * 20.0) * 0.22, cos(uTime * 0.5 + en * 14.0) * 0.18);
                float ed = length(egv - eoff);
                col += goldHot * exp(-ed * 46.0) * 0.85;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """.trimIndent()
}
