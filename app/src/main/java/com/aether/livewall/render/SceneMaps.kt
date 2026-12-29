package com.aether.livewall.render

/**
 * A picture a scene draws once, when it is first shown, and reads as uBake on every frame after that.
 */
internal class SceneMap(val width: Int, val height: Int, val clampV: Boolean, val frag: String)

/**
 * Clouds, coastlines, city streets and plasma need far more noise than a phone can work out 60 times a
 * second. These shaders work it out once and keep it as a tiling, mip-mapped texture.
 */
internal object SceneMaps {

    private val HELPERS = """
        #version 300 es
        precision highp float;
        precision highp int;

        in vec2 vUv;
        out vec4 fragColor;

        uniform vec2 uResolution;
        uniform highp sampler3D uVoyageNoise;

        const float PI = 3.14159265;
        const float TAU = 6.28318530;

        mat2 rot2(float a) {
            float c = cos(a);
            float s = sin(a);
            return mat2(c, -s, s, c);
        }

        float sat(float x) {
            return clamp(x, 0.0, 1.0);
        }

        // Integer hash: identical on every GPU.
        uvec3 pcg3(uvec3 v) {
            v = v * 1664525u + 1013904223u;
            v.x += v.y * v.z;
            v.y += v.z * v.x;
            v.z += v.x * v.y;
            v ^= v >> 16u;
            v.x += v.y * v.z;
            v.y += v.z * v.x;
            v.z += v.x * v.y;
            return v;
        }

        // Three random numbers in [0, 1) for a lattice cell that wraps every period cells.
        vec3 cellRand(vec2 cell, vec2 period, float seed) {
            vec2 c = mod(cell, period);
            return vec3(pcg3(uvec3(uint(c.x), uint(c.y), uint(seed) + 7u)) >> 8u) * (1.0 / 16777216.0);
        }

        vec2 cellGrad(vec2 cell, vec2 period, float seed) {
            float a = cellRand(cell, period, seed).x * TAU;
            return vec2(cos(a), sin(a));
        }

        // Tileable gradient noise. x = value (about -0.7 to 0.7), yz = its exact slope. period = whole cells.
        vec3 tileNoiseD(vec2 p, vec2 period, float seed) {
            vec2 i = floor(p);
            vec2 f = p - i;
            vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            vec2 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
            vec2 ga = cellGrad(i, period, seed);
            vec2 gb = cellGrad(i + vec2(1.0, 0.0), period, seed);
            vec2 gc = cellGrad(i + vec2(0.0, 1.0), period, seed);
            vec2 gd = cellGrad(i + vec2(1.0, 1.0), period, seed);
            float va = dot(ga, f);
            float vb = dot(gb, f - vec2(1.0, 0.0));
            float vc = dot(gc, f - vec2(0.0, 1.0));
            float vd = dot(gd, f - vec2(1.0, 1.0));
            float k = va - vb - vc + vd;
            float v = va + u.x * (vb - va) + u.y * (vc - va) + u.x * u.y * k;
            vec2 g = ga + u.x * (gb - ga) + u.y * (gc - ga) + u.x * u.y * (ga - gb - gc + gd);
            return vec3(v, g + du * (u.yx * k + vec2(vb, vc) - va));
        }

        float tileNoise(vec2 p, vec2 period, float seed) {
            return tileNoiseD(p, period, seed).x;
        }

        // Tileable fractal noise, about -1 to 1. uv in [0, 1]; period = whole cells of the first octave.
        float tileFbm(vec2 uv, vec2 period, int octaves, float gain, float seed) {
            float v = 0.0;
            float a = 1.0;
            float n = 0.0;
            for (int i = 0; i < octaves; i++) {
                v += a * tileNoise(uv * period, period, seed + float(i) * 11.0);
                n += a;
                a *= gain;
                period *= 2.0;
            }
            return v / n * 1.6;
        }

        // Tileable ridged fractal, 0 to 1: bright thin crests.
        float tileRidge(vec2 uv, vec2 period, int octaves, float gain, float seed) {
            float v = 0.0;
            float a = 1.0;
            float n = 0.0;
            float w = 1.0;
            for (int i = 0; i < octaves; i++) {
                float r = 1.0 - abs(tileNoise(uv * period, period, seed + float(i) * 11.0)) * 1.9;
                r = max(r, 0.0);
                r *= r;
                v += a * r * w;
                w = clamp(r * 1.6, 0.0, 1.0);
                n += a;
                a *= gain;
                period *= 2.0;
            }
            return v / n;
        }

        // Divergence-free swirl velocity (in uv per unit time) for advecting uv coordinates.
        vec2 tileCurl(vec2 uv, vec2 period, float seed) {
            vec2 g = tileNoiseD(uv * period, period, seed).yz;
            return vec2(g.y, -g.x) / period;
        }

        // Tileable cellular noise. x = nearest distance, y = second nearest (both in cells), z = random id.
        vec3 tileCells(vec2 uv, vec2 period, float seed) {
            vec2 p = uv * period;
            vec2 i = floor(p);
            vec2 f = p - i;
            vec3 best = vec3(8.0, 8.0, 0.0);
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 g = vec2(float(x), float(y));
                    vec3 r = cellRand(i + g, period, seed);
                    float d = length(g + r.xy - f);
                    if (d < best.x) best = vec3(d, best.x, r.z);
                    else best.y = min(best.y, d);
                }
            }
            return best;
        }
    """.trimIndent()

    fun map(width: Int, height: Int, clampV: Boolean = false, body: String): SceneMap =
        SceneMap(width, height, clampV, HELPERS + "\n" + body.trimIndent())

    val ROCHE_LIMIT = map(1024, 1024, body = """
        // Gas map, u runs along the flow and v across it. R: silky sheared filaments. G: broad torn clouds.
        // B: braided strands. A: distant star clouds with dust lanes.
        void main() {
            vec2 uv = vUv;
            for (int i = 0; i < 12; i++) {
                uv += (tileCurl(uv, vec2(3.0, 6.0), 3.0) + 0.45 * tileCurl(uv, vec2(7.0, 15.0), 5.0)) * 0.080;
            }
            float silk = 0.5 + 0.5 * tileFbm(uv, vec2(3.0, 18.0), 6, 0.62, 1.0);
            float cloud = smoothstep(-0.30, 0.60, tileFbm(uv, vec2(3.0, 7.0), 7, 0.56, 40.0));
            float strand = tileRidge(uv, vec2(3.0, 12.0), 5, 0.55, 80.0);

            vec2 q = vUv + 0.035 * vec2(tileFbm(vUv, vec2(5.0), 5, 0.55, 120.0), tileFbm(vUv, vec2(5.0), 5, 0.55, 140.0));
            float milk = 0.5 + 0.5 * tileFbm(q, vec2(4.0), 8, 0.62, 160.0);
            float rift = smoothstep(0.42, 0.85, tileRidge(q, vec2(3.0), 7, 0.60, 180.0));
            float glow = smoothstep(0.25, 0.85, milk) * (1.0 - 0.92 * rift);
            float dust = tileRidge(q, vec2(9.0), 6, 0.62, 220.0);
            glow *= mix(1.30, 0.35, smoothstep(0.30, 0.90, dust));
            fragColor = vec4(silk, cloud, strand, sat(glow * 0.75));
        }
    """)

    val ROSEN_BRIDGE = map(1024, 1024, body = """
        // A spiral galaxy seen from above. R = starlight of the arms, G = dust, B = star-forming knots.
        // A = a separate tileable sheet of glowing gas for the sky behind it.

        const float WIND = 1.95;         // cotangent of the arms' pitch angle (27 degrees)

        float sq(float x) {
            return x * x;
        }

        // Distance across a two-armed spiral, in arm spacings: 0 on the crest, negative inside, positive outside.
        float acrossArm(vec2 lp, float wind, float phase) {
            float a = 2.0 * (lp.x + wind * lp.y) + phase;
            return a - floor(a + 0.5);
        }

        // Steeper on the inner side, soft on the trailing side.
        float armProfile(float c, float inner, float outer) {
            return exp(-sq(c / (c < 0.0 ? inner : outer)));
        }

        // Billowing gas with dark dust drawn across it.
        float nebula(vec2 uv) {
            for (int i = 0; i < 8; i++) {
                uv += (tileCurl(uv, vec2(3.0), 103.0) + 0.5 * tileCurl(uv, vec2(8.0), 105.0)) * 0.061;
            }
            float gas = 0.5 + 0.5 * tileFbm(uv, vec2(3.0), 8, 0.60, 140.0);
            float murk = tileRidge(uv + 0.31, vec2(4.0), 6, 0.60, 180.0);
            return sat(smoothstep(0.30, 0.95, gas) * 1.5 * exp(-2.2 * murk * murk));
        }

        void main() {
            // The layout gives the core about twice the resolution of the edge; the scene undoes it.
            vec2 m = (vUv * 2.0 - 1.0) * 1.05;
            float g0 = length(m);
            float r = 0.8 * g0 / max(1.8 - g0, 0.2);
            // Log-polar coordinates keep angles, wrap at 1 and make every pattern shrink toward the core.
            vec2 lp = vec2(atan(m.y, m.x), log(max(r, 1e-4))) / TAU;

            // Slow swirls draw every pattern out into filaments.
            vec2 q = lp;
            for (int i = 0; i < 7; i++) {
                q += (0.6 * tileCurl(q, vec2(9.0), 3.0) + 0.5 * tileCurl(q, vec2(26.0), 5.0)) * 0.0446;
            }

            // Arms wander a little, one more than the other.
            float bend = 0.20 * tileNoise(lp * 3.0, vec2(3.0), 17.0) + 0.10 * tileNoise(lp * 9.0, vec2(9.0), 19.0);
            vec2 g = mix(lp, q, 0.45);
            float c1 = acrossArm(g, WIND, bend);
            // A looser pair leaves the main arms halfway out.
            float c2 = acrossArm(g, WIND * 0.74, 0.42 + 1.4 * bend);
            float second = smoothstep(0.24, 0.55, r);

            // Noise stretched along the arms, steeper noise for the feathers that cross them, and round clumps.
            vec2 along = vec2(q.x + WIND * q.y, q.y * 4.0);
            vec2 spur = vec2(q.x + 0.8 * q.y, q.y * 1.2);
            float broadClump = tileFbm(along, vec2(4.0), 3, 0.6, 23.0);
            float clump = tileFbm(along, vec2(13.0), 7, 0.72, 21.0);
            float mottle = tileFbm(spur, vec2(22.0), 6, 0.74, 41.0);
            float lumps = tileFbm(vUv, vec2(40.0), 5, 0.75, 211.0);

            float arm = max(armProfile(c1, 0.10, 0.20), 0.55 * second * armProfile(c2, 0.09, 0.15));
            float crest = max(armProfile(c1, 0.055, 0.085), 0.6 * second * armProfile(c2, 0.05, 0.07));

            // The disk frays: arms reach further out than the space between them, and clumps further than gaps.
            float reach = r * (1.0 + 0.38 * broadClump + 0.24 * clump + 0.10 * mottle - 0.30 * arm);
            float edge = 1.0 - smoothstep(0.40, 1.00, reach);

            float feathers = sq(tileRidge(vec2(q.x + 0.9 * q.y, q.y * 0.5), vec2(17.0), 5, 0.62, 81.0));
            float light = 0.15 + 0.50 * arm * exp(1.2 * broadClump) + 1.10 * crest * exp(2.2 * broadClump)
                + 0.9 * feathers * smoothstep(-0.05, 0.05, c1) * exp(-max(c1, 0.0) / 0.20);
            light *= exp(1.6 * clump + 1.3 * mottle + 1.2 * lumps - 0.35);

            // Dust: broken strands along the inner edge of each arm, and feathers combed outward from them.
            float ragged = 0.06 * mottle + 0.06 * clump + 0.015 * lumps;
            float broken = smoothstep(-0.55, 0.35, clump + 0.6 * broadClump + 0.4 * mottle);
            float lane = exp(-sq((c1 + 0.105 + ragged) / 0.026)) + 0.65 * exp(-sq((c1 + 0.175 + 1.6 * ragged) / 0.034))
                + 0.8 * second * exp(-sq((c2 + 0.10 + ragged) / 0.028));
            float web = tileRidge(spur, vec2(21.0), 5, 0.65, 61.0);
            float strand = tileRidge(along, vec2(14.0), 5, 0.65, 71.0);
            // The strands thin out in the outer disk, or they would outline it.
            float dust = 1.3 * lane * broken * (1.0 - 0.75 * smoothstep(0.45, 0.85, r))
                + sq(web) * (0.10 + 0.8 * armProfile(c1, 0.16, 0.20))
                + sq(strand) * (0.10 + 0.4 * armProfile(c1 + 0.12, 0.14, 0.14));

            // Star nurseries sit in chains on the crests, behind the dust.
            vec2 shake = vec2(tileNoise(vUv * 80.0, vec2(80.0), 301.0), tileNoise(vUv * 80.0, vec2(80.0), 303.0));
            vec2 knotUv = vUv + (q - lp) * 0.05 + 0.0035 * shake;
            float chain = max(armProfile(c1 + 0.03, 0.05, 0.07), 0.8 * second * armProfile(c2 + 0.03, 0.05, 0.06));
            float where = smoothstep(0.30, 0.80, chain) * smoothstep(-0.45, 0.35, broadClump + clump);
            vec3 big = tileCells(knotUv, vec2(40.0), 9.0);
            vec3 small = tileCells(knotUv, vec2(96.0), 29.0);
            float knots = exp(-sq(big.x / (0.10 + 0.24 * sq(fract(big.z * 7.0)))))
                    * step(0.35, big.z) * (0.4 + 0.6 * fract(big.z * 31.0))
                + 0.8 * exp(-sq(small.x / 0.26)) * step(0.55, small.z) * fract(small.z * 17.0)
                + 0.10 * exp(1.5 * lumps);

            vec3 grain = tileCells(vUv, vec2(340.0), 12.0);
            float stars = exp(-sq(grain.x / 0.30)) * sq(sq(grain.z)) * 2.2;
            light *= 0.70 + stars;

            float dark = (1.0 - exp(-dust * 1.1)) * smoothstep(0.0, 0.35, edge);
            fragColor = vec4(1.0 - exp(-light * edge * 0.60), dark, sat(knots * where * edge), nebula(vUv));
        }
    """)

    val JOVIAN_EYE = map(1024, 1024, body = """
        // R: band cloud brightness, G: high white cloud. Both tile and are folded by eddies.
        // B: brightness of the great storm, whose edge is a circle of radius 0.3125 around the middle of the map.
        // A: height of small thunderheads that rise in clusters along the folds.

        // Octaves finer than a texel are faded out, so squeezed filaments stay clean.
        float foldedFbm(vec2 p, vec2 period, int octaves, float gain, float seed, float squeeze) {
            float v = 0.0;
            float a = 1.0;
            float n = 0.0;
            for (int i = 0; i < octaves; i++) {
                float keep = 1.0 - smoothstep(0.22, 0.55, squeeze * max(period.x, period.y));
                v += a * keep * tileNoise(p * period, period, seed + float(i) * 11.0);
                n += a;
                a *= gain;
                period *= 2.0;
            }
            return v / n * 1.6;
        }

        // Round cloud towers of many sizes, one per cell. Where few belong, only the tallest stick out, and lower.
        float towers(vec2 uv, vec2 period, float seed, float crowd) {
            vec2 p = uv * period;
            vec2 i = floor(p);
            vec2 f = p - i;
            float top = 0.0;
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 cell = vec2(float(x), float(y));
                    vec3 h = cellRand(i + cell, period, seed);
                    float d = length(cell + 0.2 + 0.6 * h.xy - f) / mix(0.25, 0.95, h.z);
                    top = max(top, (1.0 - d * d) * mix(0.10, 1.0, h.z));
                }
            }
            return max(top - 1.0 + crowd, 0.0);
        }

        float texelSqueeze(vec2 p) {
            return max(length(dFdx(p)), length(dFdy(p)));
        }

        void main() {
            // Bands. Backwards in time: jets shear the clouds while drifting eddies of three sizes fold them.
            vec2 p = vUv;
            for (int i = 0; i < 22; i++) {
                float age = float(i);
                float jets = sin(p.y * TAU * 2.0) + 0.55 * sin(p.y * TAU * 5.0 + 1.3) + 0.3 * sin(p.y * TAU * 11.0 + 4.0);
                p.x += jets * 0.004;
                p += (tileCurl(p + vec2(0.011 * age, 0.0), vec2(4.0, 5.0), 8.0)
                    + 0.55 * tileCurl(p - vec2(0.009 * age, 0.004 * age), vec2(9.0, 10.0), 13.0)
                    + 0.35 * tileCurl(p + vec2(0.0, 0.006 * age), vec2(17.0, 19.0), 3.0)) * 0.030;
            }
            float sq = texelSqueeze(p);
            float tone = 0.5 + 0.95 * foldedFbm(p, vec2(3.0, 5.0), 7, 0.60, 1.0, sq);
            float wisps = smoothstep(-0.10, 0.60, foldedFbm(p + 0.37, vec2(4.0, 7.0), 6, 0.58, 40.0, sq));

            float crowd = smoothstep(-0.20, 0.75, foldedFbm(p + 0.71, vec2(4.0, 7.0), 4, 0.6, 80.0, sq));
            vec2 ragged = vUv + 0.004 * vec2(tileNoise(vUv * 96.0, vec2(96.0), 90.0), tileNoise(vUv * 96.0, vec2(96.0), 91.0));
            float heads = max(towers(ragged, vec2(40.0, 26.0), 92.0, crowd), 0.8 * towers(ragged, vec2(83.0, 53.0), 93.0, crowd));

            // Storm. Winding differs with radius, eddies fold the arms.
            vec2 q = (vUv - 0.5) * 3.2;
            for (int i = 0; i < 24; i++) {
                float r = length(q);
                float wind = 0.26 * exp(-(r - 0.78) * (r - 0.78) * 5.0);
                q = rot2(wind) * q;
                vec2 c = q / 3.2 + 0.5;
                q += (tileCurl(c, vec2(9.0), 21.0) + 0.6 * tileCurl(c, vec2(19.0), 25.0)) * 0.05 * smoothstep(0.1, 0.6, r);
            }
            vec2 c = q / 3.2 + 0.5;
            float storm = 0.5 + 0.9 * foldedFbm(c, vec2(8.0), 6, 0.6, 60.0, texelSqueeze(c));
            fragColor = vec4(tone, wisps, storm, heads);
        }
    """)

    val CORONAL_RAIN = map(1024, 1024, body = """
        // R convection cells, G hair strands (long along u, fine along v), B fluid fibrils

        // Bright hair lines along u at uneven distances. Each has its own width and fades along its length.
        float strands(vec2 uv, float count, float width, float seed) {
            float wander = tileNoise(uv * vec2(3.0, 8.0), vec2(3.0, 8.0), seed + 1.0) * count * 0.016;
            float q = uv.y * count + wander;
            float cell = floor(q);
            float v = 0.0;
            for (int k = -1; k <= 1; k++) {
                float id = cell + float(k);
                vec3 r = cellRand(vec2(id, 3.0), vec2(count, 8.0), seed);
                float d = (q - id - 0.5 - (r.x - 0.5) * 0.9) / (width * (0.55 + 0.9 * r.y));
                float along = tileNoise(vec2(uv.x * 4.0, id * 0.5), vec2(4.0, count * 0.5), seed + 5.0);
                v += exp(-d * d) * r.z * r.z * smoothstep(-0.40, 0.30, along);
            }
            return v;
        }

        // Domes with rounded corners. x = how clearly one cell centre wins (1 inside a cell, 0.5 on a lane,
        // less where three meet), y = random id of that cell.
        vec2 domes(vec2 uv, float count, float sharp, float seed) {
            vec2 p = uv * count;
            vec2 i = floor(p);
            vec2 f = p - i;
            float sum = 0.0;
            float best = 0.0;
            float id = 0.0;
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 g = vec2(float(x), float(y));
                    vec3 r = cellRand(i + g, vec2(count), seed);
                    float w = exp(-sharp * (length(g + r.xy - f) - 0.30 * r.z));
                    sum += w;
                    if (w > best) {
                        best = w;
                        id = r.z;
                    }
                }
            }
            return vec2(best / sum, id);
        }

        float cellHeight(vec2 uv) {
            vec2 g = uv;
            g += tileCurl(g, vec2(17.0), 3.0) * 0.08;
            g += tileCurl(g, vec2(61.0), 4.0) * 0.05;
            vec2 big = domes(g, 38.0, 4.8, 9.0);
            vec2 small = domes(g + 0.013, 67.0, 4.4, 21.0);
            float height = smoothstep(0.30, 0.76, big.x);
            float broken = smoothstep(0.45, 0.60, big.y);
            height *= mix(1.0, 0.45 + 0.55 * smoothstep(0.28, 0.80, small.x), broken);
            return height * (0.35 + 0.65 * mix(big.y, small.y, 0.35 + 0.4 * broken));
        }

        void main() {
            vec2 uv = vUv;

            float h = cellHeight(uv);
            float slope = cellHeight(uv - vec2(0.0, 0.003)) - h;
            float cell = 0.10 + 0.80 * h + 0.20 * slope;
            cell += 0.16 * tileFbm(uv, vec2(37.0), 4, 0.65, 60.0) + 0.05;

            float hair = strands(uv, 40.0, 0.16, 11.0) * 0.9 + strands(uv, 96.0, 0.20, 31.0) * 0.55
                + strands(uv, 210.0, 0.30, 51.0) * 0.28;

            vec2 f = uv;
            for (int i = 0; i < 20; i++) {
                f += (tileCurl(f, vec2(5.0), 71.0) + 0.5 * tileCurl(f, vec2(11.0), 73.0)) * 0.05;
            }
            float fibril = 0.5 + 0.75 * tileFbm(f, vec2(9.0), 5, 0.62, 80.0);

            fragColor = vec4(sat(cell), sat(hair), sat(fibril), 1.0);
        }
    """)

    val VELA_BEACON = map(1024, 1024, body = """
        // Torn gas of the exploded star. R and A = hot threads, G = cold threads, B = how deep the threads in R lie.

        float square(float x) {
            return x * x;
        }

        // Two independent tileable gradient noises for the price of one.
        vec2 tilePair(vec2 p, vec2 period, float seed) {
            vec2 i = floor(p);
            vec2 f = p - i;
            vec2 g = f - 1.0;
            vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            vec2 a = cellRand(i, period, seed).xy * TAU;
            vec2 b = cellRand(i + vec2(1.0, 0.0), period, seed).xy * TAU;
            vec2 c = cellRand(i + vec2(0.0, 1.0), period, seed).xy * TAU;
            vec2 d = cellRand(i + vec2(1.0, 1.0), period, seed).xy * TAU;
            vec2 va = cos(a) * f.x + sin(a) * f.y;
            vec2 vb = cos(b) * g.x + sin(b) * f.y;
            vec2 vc = cos(c) * f.x + sin(c) * g.y;
            vec2 vd = cos(d) * g.x + sin(d) * g.y;
            return mix(mix(va, vb, u.x), mix(vc, vd, u.x), u.y);
        }

        // Follows eddies of three sizes for a while, which draws straight threads out into streams and curls.
        vec2 stir(vec2 uv, vec3 period, vec3 strength, float seed) {
            for (int i = 0; i < 14; i++) {
                uv += strength.x * tileCurl(uv, vec2(period.x), seed)
                    + strength.y * tileCurl(uv, vec2(period.y), seed + 3.0)
                    + strength.z * tileCurl(uv, vec2(period.z), seed + 5.0);
            }
            return uv;
        }

        // Looks straight through a crumpled thin sheet of gas: bright threads where it is seen edge-on, a faint veil elsewhere.
        // The sheet is where a sum of noises, each turning at its own rate with depth, crosses zero.
        // x = light, y = mean depth it comes from.
        vec2 crumpledSheet(vec2 uv, vec2 base, float seed) {
            const float THICKNESS = 0.009;
            const vec4 GAIN = vec4(1.0, 0.55, 0.30, 0.16);
            const vec4 RATE = vec4(1.0, 1.7, 2.9, 4.6) * 0.115;
            vec2 n0 = tilePair(uv * base, base, seed);
            vec2 n1 = tilePair(uv * base * 2.0, base * 2.0, seed + 1.0);
            vec2 n2 = tilePair(uv * base * 4.0, base * 4.0, seed + 2.0);
            vec2 n3 = tilePair(uv * base * 8.0, base * 8.0, seed + 3.0);
            vec4 x = vec4(n0.x, n1.x, n2.x, n3.x) * GAIN;
            vec4 y = vec4(n0.y, n1.y, n2.y, n3.y) * GAIN;

            // A thread narrower than a texel gets wider and fainter instead of breaking into dots.
            vec4 xdx = dFdx(x);
            vec4 xdy = dFdy(x);
            vec4 ydx = dFdx(y);
            vec4 ydy = dFdy(y);
            float slope2 = dot(xdx, xdx) + dot(xdy, xdy) + dot(ydx, ydx) + dot(ydy, ydy);
            float wide = sqrt(THICKNESS * THICKNESS + slope2);

            vec4 stepCos = cos(RATE);
            vec4 stepSin = sin(RATE);
            vec4 c = vec4(1.0);
            vec4 s = vec4(0.0);
            float light = 0.0;
            float depth = 0.0;
            float before = dot(x, c);
            float sumBefore = before * inversesqrt(1.0 + square(before / wide));
            for (int i = 1; i <= 56; i++) {
                vec4 turned = c * stepCos - s * stepSin;
                s = s * stepCos + c * stepSin;
                c = turned;
                float now = dot(x, c) + dot(y, s);
                // Exact light of the sheet between two depths, so no crossing is ever missed.
                float sumNow = now * inversesqrt(1.0 + square(now / wide));
                float change = now - before;
                float part = abs(change) > 1e-4 ? (sumNow - sumBefore) / change : pow(1.0 + square(now / wide), -1.5);
                light += part;
                depth += part * float(i) / 56.0;
                before = now;
                sumBefore = sumNow;
            }
            return vec2(light * THICKNESS / wide, depth / max(light, 1e-4));
        }

        // One family of threads, torn away in places. x = light, y = depth.
        vec2 threads(vec2 uv, vec2 base, vec2 patchBase, float seed) {
            vec2 gas = crumpledSheet(uv, base, seed);
            float patches = smoothstep(-0.25, 0.30, tileFbm(uv, patchBase, 4, 0.55, seed + 50.0));
            return vec2(1.0 - exp(-0.15 * gas.x * patches), gas.y);
        }

        void main() {
            vec2 fine = stir(vUv, vec3(3.0, 7.0, 15.0), vec3(0.022, 0.0066, 0.0026), 63.0);
            vec2 cool = stir(vUv, vec3(3.0, 6.0, 13.0), vec3(0.030, 0.0075, 0.0030), 23.0);
            vec2 bold = stir(vUv, vec3(2.0, 5.0, 12.0), vec3(0.050, 0.0110, 0.0040), 3.0);
            vec2 hot = threads(fine, vec2(2.0, 7.0), vec2(2.0, 4.0), 41.0);
            vec2 cold = threads(cool, vec2(3.0, 8.0), vec2(3.0), 21.0);
            vec2 streams = threads(bold, vec2(4.0), vec2(3.0), 11.0);
            fragColor = vec4(hot.x, cold.x, hot.y, streams.x);
        }
    """)

    val KEPLER_DAWN = map(1024, 1024, body = """
        // R: weather systems, G: cumulus cells, B: how much both face the light, A: city lights.

        // Cumulus: round heads of four sizes, small ones sitting on big ones. x = height here, y = height a little nearer
        // to the light, a quarter of a head for every size, so each size shows its own lit and shaded side.
        vec2 billows(vec2 uv, float count, float seed) {
            vec2 v = vec2(0.0);
            float a = 0.50;
            for (int i = 0; i < 4; i++) {
                vec2 p = uv * count;
                vec2 cell = floor(p);
                vec2 f = p - cell;
                vec2 top = vec2(0.0);
                for (int y = -1; y <= 1; y++) {
                    for (int x = -1; x <= 1; x++) {
                        vec2 c = vec2(float(x), float(y));
                        vec3 r = cellRand(cell + c, vec2(count), seed + float(i) * 7.0);
                        vec2 to = c + r.xy - f;
                        vec2 near = to - 0.177;
                        float size = 0.45 + 0.35 * r.z;
                        top = max(top, (0.40 + 0.60 * r.z) * (1.0 - vec2(dot(to, to), dot(near, near)) / (size * size)));
                    }
                }
                v += a * top;
                uv += 0.12 / count * vec2(top.x - 0.5, 0.4 - top.x);
                a *= 0.62;
                count *= 2.0;
            }
            return v;
        }

        // One size of town: small dots, more and brighter where people live.
        float towns(vec2 uv, float cells, float people, float seed, float size) {
            vec2 p = uv * cells;
            vec2 i = floor(p);
            vec2 f = p - i;
            float v = 0.0;
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 g = vec2(float(x), float(y));
                    vec3 r = cellRand(i + g, vec2(cells), seed);
                    float d = length(g + 0.15 + 0.7 * r.xy - f);
                    float lit = max(r.z - 1.0 + people, 0.0) / max(people, 0.02);
                    v += (0.15 + 0.85 * lit * lit) * step(1.0 - people, r.z) * exp(-d * d / (size * size));
                }
            }
            return v;
        }

        // Places on a lattice and the roads between them. x = roads: brightest between two big places and
        // close to either end. y = the places themselves: many small ones, very few big ones. z = how far their
        // people spread.
        vec3 country(vec2 uv, float count, float width, vec2 size, float seed) {
            vec2 p = uv * count;
            vec2 i = floor(p);
            vec3 v = vec3(0.0);
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 c = i + vec2(float(x), float(y));
                    vec3 a = cellRand(c, vec2(count), seed);
                    vec2 from = p - c - a.xy;
                    float big = pow(a.z, 5.0);
                    v.yz += (0.04 + big) * exp(-length(from) / (size * (0.35 + 0.65 * big)));
                    for (int k = 0; k < 2; k++) {
                        vec2 next = k == 0 ? vec2(1.0, 0.0) : vec2(a.z > 0.5 ? 1.0 : 0.0, 1.0);
                        vec3 b = cellRand(c + next, vec2(count), seed);
                        vec2 way = next + b.xy - a.xy;
                        float along = clamp(dot(from, way) / max(dot(way, way), 1e-3), 0.0, 1.0);
                        float off = length(from - way * along) / width;
                        v.x += smoothstep(0.10, 0.75, a.z * b.z) * exp(-off * off) * (0.30 + 0.70 * exp(-8.0 * min(along, 1.0 - along)));
                    }
                }
            }
            return v;
        }

        void main() {
            vec2 uv = vUv;

            // Winds: carry the coordinate along swirling flow so cloud decks fold and roll up.
            vec2 w = uv;
            for (int i = 0; i < 14; i++) {
                w += tileCurl(w, vec2(3.0), 3.0) * 0.050 + tileCurl(w, vec2(7.0), 5.0) * 0.036 + tileCurl(w, vec2(17.0), 8.0) * 0.018;
            }
            float broad = tileFbm(w, vec2(4.0), 5, 0.52, 1.0);
            float wisps = tileRidge(w, vec2(6.0), 3, 0.50, 60.0);
            float crumbs = tileFbm(mix(uv, w, 0.5), vec2(24.0), 6, 0.66, 30.0);
            float weather = 0.42 + 0.44 * broad + 0.26 * (wisps - 0.40) + 0.17 * crumbs;

            vec2 heads = billows(uv + (w - uv) * 0.12, 18.0, 20.0);
            float cumulus = 0.16 + 0.75 * heads.x + 0.08 * tileFbm(uv, vec2(64.0), 4, 0.6, 33.0);

            // The low sun shines along the diagonal of the map: sides that face it are bright, sides turned away dark.
            float relief = 0.5 - clamp(2.0 * (dFdx(weather) + dFdy(weather)), -0.2, 0.2) + 1.2 * (heads.x - heads.y);

            // Cities: roads that wind a little run from place to place, so lights string out along them.
            // The people of the big cities fill the land around with towns and villages.
            vec2 bent = 0.012 * vec2(tileNoise(uv * 14.0, vec2(14.0), 80.0), tileNoise(uv * 14.0, vec2(14.0), 81.0))
                + 0.0050 * vec2(tileNoise(uv * 47.0, vec2(47.0), 82.0), tileNoise(uv * 47.0, vec2(47.0), 83.0))
                + 0.0022 * vec2(tileNoise(uv * 131.0, vec2(131.0), 84.0), tileNoise(uv * 131.0, vec2(131.0), 85.0));
            vec2 q = uv + bent;
            vec3 cities = country(q, 8.0, 0.012, vec2(0.13, 0.60), 90.0);
            float region = smoothstep(-0.30, 0.40, tileFbm(uv, vec2(6.0), 4, 0.5, 95.0));
            float people = min((0.10 + 1.6 * cities.z) * (0.12 + 0.95 * region), 1.0);
            vec3 local = country(q + 0.31, 30.0, 0.032, vec2(0.09), 100.0);
            vec3 streets = country(q + 0.17, 96.0, 0.100, vec2(0.20), 104.0);
            float lamps = towns(uv, 384.0, 0.70, 118.0, 0.36);
            float villages = 1.2 * towns(uv, 160.0, 0.012 + 0.40 * people * people, 110.0, 0.17) + 0.9 * towns(uv, 288.0, 0.008 + 0.60 * people * people, 114.0, 0.27);
            // Rivers and bays stay dark, even in the middle of a city.
            float river = smoothstep(0.0, 0.035, abs(tileNoise(q * 11.0, vec2(11.0), 120.0) + 0.4 * tileNoise(q * 33.0, vec2(33.0), 121.0)));
            float lights = villages * (0.2 + 0.8 * people)
                + (cities.x * 0.55 + local.x * smoothstep(0.06, 0.50, people) * 0.55 + streets.x * smoothstep(0.35, 0.95, people) * 0.60) * (0.30 + 1.1 * lamps)
                + (local.y * smoothstep(0.02, 0.30, people) * 0.9 + cities.y * 3.2) * (0.12 + 1.3 * lamps);
            lights *= 0.25 + 0.75 * river;

            fragColor = vec4(sat(weather), sat(cumulus), sat(relief), sat(sqrt(lights * 0.55)));
        }
    """)
}
