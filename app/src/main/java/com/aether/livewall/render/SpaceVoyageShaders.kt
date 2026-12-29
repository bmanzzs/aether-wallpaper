package com.aether.livewall.render

/**
 * Third-generation space-travel shaders for OpenGL ES 3.0 ("Voyage Edition"):
 * 1. Slipstream Warp: Relativistic Alcubierre hyperdrive corridor with perspective Doppler
 *    star-streaks, seamless cylindrical Cherenkov plasma helices, chromatic aberration
 *    dispersion, and gyro-steered vanishing singularity.
 * 2. Kuiper Drift: Grid traversal through a tumbling sunlit ice-and-basalt asteroid belt
 *    with a shadowed ringed ice giant and advancing 3D frost dust parallax.
 * 3. Veil Transit: Flight through a winding rose-and-emerald supernova nebula corridor,
 *    a stack of gas planes lit from the core, with embedded stars that glide past.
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

        float noise3(vec3 p) {
            vec3 i = floor(p);
            vec3 f = fract(p);
            vec3 u = f * f * (3.0 - 2.0 * f);
            // Eight neighboring hash values in one linearly filtered 3D lookup.
            // Explicit level zero also works inside divergent raymarch branches.
            return textureLod(uVoyageNoise, (i + u + 0.5) * (1.0 / 64.0), 0.0).r;
        }

        // A star of radius size at distance d2 (squared). It never gets thinner than a pixel, only fainter.
        float starShape(float d2, float size, float pixel) {
            float wide = max(size, 0.75 * pixel);
            float x = d2 / (wide * wide);
            return (exp(-x) + 0.10 / (1.0 + x * 0.25) * max(1.0 - x * 0.006, 0.0)) * size * size / (wide * wide);
        }

        // Far stars, at most one per cell.
        vec3 farStars(vec2 q, float cells, float keep, float pixel) {
            q *= cells;
            vec2 cell = floor(q);
            vec4 r = cellRandom(cell);
            if (r.x > keep) return vec3(0.0);
            vec2 d = (q - cell - 0.5 - 0.6 * (r.yz - 0.5)) / cells;
            float mag = 1.0 - r.x / keep;
            float glint = 0.75 + 0.25 * sin(uTime * (1.3 + 2.2 * r.y) + 47.0 * r.z);
            vec3 tint = mix(vec3(0.70, 0.86, 1.0), vec3(1.0, 0.82, 0.62), r.w);
            return tint * (0.12 + 1.5 * mag * mag * mag) * glint * starShape(dot(d, d), 0.0009 + 0.0011 * mag, pixel);
        }
    """.trimIndent()

    private fun compose(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + VOYAGE_HELPERS + "\n" + body.trimIndent()

    /**
     * 1. Slipstream Warp: Relativistic Hyperdrive Tunnel & Perspective Doppler Star-Streaks
     * A corridor of glowing plasma around a calm eye, its colors pulled apart toward the edge, and
     * stars that stretch into streaks as they rush past. The plasma is soft and drawn small.
     */
    internal val SLIPSTREAM_WARP_SOFT = SoftLayer(2, compose("""
        in vec2 vEyeToPixel;

        void main() {
            float t = uTime * 0.72;
            float r = length(vEyeToPixel);
            vec2 dir = vEyeToPixel / max(r, 0.0001);

            // Depth along the corridor, a little different for red, green and blue
            float apart = 0.065 * smoothstep(0.12, 0.95, r);
            float depth = 0.56 / (max(r, 0.025) + 0.055);
            float mask = smoothstep(0.08, 0.44, r) * exp(-r * 0.58);
            vec3 plasma = vec3(0.0);
            for (int i = 0; i < 3; i++) {
                float z = depth + apart * (1.0 - float(i));
                vec2 c = rot2(z * 0.14 - t * 0.34) * dir;

                // Noise on a cylinder has no seam: wide clouds, sheets with sharp crests, and fine strands in the clouds.
                vec3 q = vec3(c * 2.60, z * 0.65 - t * 2.55);
                float cloud = 0.58 * noise3(q) + 0.42 * noise3(q * 2.03 + vec3(13.7, 29.1, 7.3));
                float crest = 1.0 - abs(noise3(vec3(c * 5.60, z * 1.25 - t * 4.25)) * 2.0 - 1.0);
                float strand = noise3(vec3(c * 17.0, z * 0.80 - t * 3.10));
                crest *= crest;

                // Two helices with three and five arms, turning against each other
                vec2 c2 = vec2(c.x * c.x - c.y * c.y, 2.0 * c.x * c.y);
                vec2 c3 = vec2(c2.x * c.x - c2.y * c.y, c2.x * c.y + c2.y * c.x);
                vec2 c5 = vec2(c3.x * c2.x - c3.y * c2.y, c3.x * c2.y + c3.y * c2.x);
                float a = z * 1.20 - t * 3.9;
                float b = -z * 0.98 - t * 3.0;
                float helixA = 0.5 + 0.5 * (c3.y * cos(a) + c3.x * sin(a));
                float helixB = 0.5 + 0.5 * (c5.y * cos(b) + c5.x * sin(b));
                float pulse = 0.5 + 0.5 * sin(z * 1.85 - t * 5.1);
                helixA *= helixA;
                helixB *= helixB;
                pulse *= pulse * pulse;

                float gas = smoothstep(0.45, 0.82, cloud);
                float light = gas * (0.10 + 1.05 * strand * strand) + crest * crest * (0.28 + 0.75 * strand)
                    + helixA * helixA * 0.34 * (0.3 + strand) + helixB * helixB * 0.24 * (0.3 + strand) + pulse * pulse * 0.26;
                plasma[i] = light * mask;
            }

            vec3 col = uBg * 0.28;
            // Thin plasma has deep colors, only dense plasma glows brightly.
            float blue = plasma.b * 0.78 + plasma.g * 0.22;
            float red = plasma.r * 0.92 + plasma.g * 0.26;
            vec3 glow = uPrimary * mix(uPrimary, vec3(1.0), min(0.40 + blue * 0.60, 1.0)) * blue
                + uSecondary * mix(uSecondary, vec3(1.0), min(0.40 + red * 0.60, 1.0)) * red
                + uAccent * plasma.g * plasma.g * plasma.g * 0.65;
            glow += vec3(max(plasma.r - plasma.g, 0.0) * 0.55, 0.0, max(plasma.b - plasma.g, 0.0) * 0.65);
            col += glow * 0.60;

            // Bow shock around the eye
            float ringAt = 0.145 + 0.010 * sin(t * 2.2);
            vec2 d2 = vec2(dir.x * dir.x - dir.y * dir.y, 2.0 * dir.x * dir.y);
            vec2 d4 = vec2(d2.x * d2.x - d2.y * d2.y, 2.0 * d2.x * d2.y);
            float lobes = 0.70 + 0.30 * (d4.y * cos(t * 2.8) - d4.x * sin(t * 2.8));
            float ring = exp(-abs(r - ringAt) * 44.0) * lobes * 0.85 + exp(-abs(r - ringAt - 0.095) * 24.0) * 0.34;
            col += mix(uPrimary, uSecondary, 0.45) * ring + mix(uPrimary, vec3(0.95, 0.99, 1.0), 0.60) * exp(-r * 10.5) * 0.22;
            fragColor = vec4(col, 1.0);
        }
    """))

    val SLIPSTREAM_WARP_VERT = AetherShaders.vertex("""
        out vec2 vEyeToPixel;   // from the vanishing point, short edge = 1
        flat out float vPixel;  // size of a pixel there

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float zoom = max(uZoom, 0.35);
            float portrait = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            float t = uTime * 0.72;
            vec2 vanish = vec2(sin(t * 0.32) * 0.032, mix(0.04, 0.17, portrait) + cos(t * 0.26) * 0.024) - uParallax * 0.09;
            vEyeToPixel = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / zoom - vanish;
            vPixel = 1.0 / (shortEdge * zoom);
        }
    """)

    val SLIPSTREAM_WARP_FRAG = compose("""
        uniform mediump sampler2D uSoft;
        in vec2 vEyeToPixel;
        flat in float vPixel;

        // Stars rushing past, two in every lane around the eye. turn = angle in turns, speed = flights per second
        vec3 streaks(float r, float turn, float lanes, float speed, float t, float seed) {
            float lane = turn * lanes;
            float id = floor(lane);
            float across = lane - id - 0.5;
            float laneWidth = TAU / lanes * r;
            vec3 light = vec3(0.0);
            for (int k = 0; k < 2; k++) {
                vec4 rnd = cellRandom(vec2(id + seed * 31.0, float(k) + seed * 7.0));
                float z = fract(rnd.x - t * speed * (0.72 + 0.55 * rnd.y));
                float head = 0.044 / (z * z * 0.85 + 0.032) - 0.026;
                float len = clamp(head * (0.24 + 0.46 * head) * (0.65 + 0.7 * rnd.y), 0.025, 0.68);
                float behind = head - r;    // distance behind the head of the streak
                if (rnd.z > 0.24 && behind < len && behind > -0.02 - 0.01 * head) {
                    float along = clamp(behind / len, 0.0, 1.0);
                    float fade = (1.0 - along) * (1.0 - along);
                    // Thickest just behind the round head, drawn out to nothing at the tail
                    float wide = (0.0013 + 0.0023 * smoothstep(0.1, 1.1, head)) * (0.30 + 0.70 * fade);
                    float seen = max(wide, 0.70 * vPixel);
                    float side = (across - (rnd.y - 0.5) * 0.56) * laneWidth;
                    float d2 = side * side + min(behind, 0.0) * min(behind, 0.0);
                    float x = d2 / (seen * seen);
                    // The glow ends before the next lane begins and close to the head.
                    float room = min(0.22 * laneWidth, 0.02) + 1e-5;
                    float halo = max(1.0 - d2 / (room * room), 0.0);
                    float shape = (exp(-x) + 0.30 * halo * halo / (1.0 + 0.12 * x)) * wide / seen;
                    float hot = exp(-max(behind, 0.0) * 34.0 / (0.6 + head));
                    float show = smoothstep(0.04, 0.18, head) * smoothstep(0.0, 0.10, z);

                    // White-hot head, then the colors of the wake
                    vec3 wake = mix(uPrimary, uSecondary, along);
                    wake = rnd.y > 0.74 ? mix(wake, uAccent, 0.34) : wake;
                    vec3 tint = mix(wake * 1.25, mix(vec3(0.96, 0.99, 1.0), uAccent, 0.26 * rnd.y), hot);
                    light += tint * shape * (fade + 1.1 * hot) * show * (0.95 + 0.85 * rnd.x);
                }
            }
            return light;
        }

        void main() {
            float t = uTime * 0.72;
            vec2 pBase = toCentered(vUv);
            float r = length(vEyeToPixel);
            vec3 col = texture(uSoft, vUv).rgb;

            // Far stars in the calm eye
            if (r < 0.9) {
                vec2 sky = vEyeToPixel * 1.35;
                float calm = exp(-r * 3.4) * (1.0 - smoothstep(0.6, 0.9, r));
                col += (farStars(sky + vec2(0.0, t * 0.008), 18.0, 0.26, vPixel * 1.35) * 1.25
                    + farStars(sky - vec2(0.14, 0.22), 34.0, 0.16, vPixel * 1.35) * 0.75) * calm;
            }

            float turn = atan(vEyeToPixel.y, vEyeToPixel.x) / TAU + 0.5;
            col += streaks(r, turn, 44.0, 0.36, t, 1.0) * 1.15;
            col += streaks(r, fract(turn + 0.371), 68.0, 0.54, t + 1.7, 2.0) * 0.95;
            col += streaks(r, fract(turn + 0.619), 96.0, 0.78, t + 4.3, 3.0) * 0.68;

            // The point everything flies out of, with a thin lens flare
            col += mix(uPrimary, vec3(0.95, 0.99, 1.0), 0.60) * exp(-r * 34.0) * 1.25;
            col += mix(uPrimary, uAccent, 0.38) * exp(-abs(vEyeToPixel.y) * 160.0 - abs(vEyeToPixel.x) * 4.2) * 0.75;

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.95;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 2. Kuiper Drift: 3D Tumbling Ice-Asteroid Belt & Ringed Ice Giant Flythrough
     * Cratered basalt and ice asteroids in crisp sunlight, a cleared flight corridor so rocks swoop
     * dramatically past the lens, a distant shadowed ringed ice giant, and 3D advancing frost-dust motes.
     */
    internal val KUIPER_DRIFT_MAP = SceneMaps.map(1024, 1024, clampV = true, body = """
        // One asteroid, unfolded onto a square (octahedral map). R: distance of the surface from the middle.
        // G, B and A: the direction it faces.

        vec3 rand3(vec3 cell, uint seed) {
            return vec3(pcg3(uvec3(ivec3(cell) + 512) + seed * 1031u) >> 8u) * (1.0 / 16777216.0);
        }

        float cornerSlope(vec3 cell, vec3 g, vec3 f, uint seed) {
            return dot(rand3(cell + g, seed) * 2.0 - 1.0, f - g);
        }

        // Solid gradient noise, about -0.8 to 0.8.
        float solidNoise(vec3 p, uint seed) {
            vec3 i = floor(p);
            vec3 f = p - i;
            vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
            vec2 e = vec2(0.0, 1.0);
            return mix(
                mix(mix(cornerSlope(i, e.xxx, f, seed), cornerSlope(i, e.yxx, f, seed), u.x),
                    mix(cornerSlope(i, e.xyx, f, seed), cornerSlope(i, e.yyx, f, seed), u.x), u.y),
                mix(mix(cornerSlope(i, e.xxy, f, seed), cornerSlope(i, e.yxy, f, seed), u.x),
                    mix(cornerSlope(i, e.xyy, f, seed), cornerSlope(i, e.yyy, f, seed), u.x), u.y), u.z);
        }

        // Bowls with raised rims, a few in every cell of space.
        float craters(vec3 p, float scale, uint seed) {
            p *= scale;
            vec3 cell = floor(p);
            float h = 0.0;
            for (int i = 0; i < 27; i++) {
                vec3 g = cell + vec3(float(i % 3), float((i / 3) % 3), float(i / 9)) - 1.0;
                vec3 r = rand3(g, seed);
                float size = 0.18 + 0.42 * r.x * r.y;
                float d = length(p - g - r.zxy) / size;
                if (d < 1.6) {
                    float bowl = min(max(d * d, 0.22) - 1.0, 0.0) * 0.55;
                    float rim = exp(-18.0 * (d - 1.0) * (d - 1.0)) * 0.20;
                    h += size * (bowl + rim) * (1.0 - smoothstep(1.2, 1.6, d));
                }
            }
            return h / scale;
        }

        float radiusAt(vec3 n) {
            // Broken faces: the smallest distance to a dozen planes, with worn edges.
            float s = 0.0;
            for (int i = 0; i < 16; i++) {
                vec3 r = rand3(vec3(float(i), 3.0, 7.0), 5u);
                float z = 1.0 - (2.0 * float(i) + 0.4 + 1.2 * r.x) / 16.0;
                float a = float(i) * 2.39996;
                vec3 face = vec3(sqrt(max(1.0 - z * z, 0.0)) * vec2(cos(a), sin(a)), z);
                s += exp(-26.0 * (0.80 + 0.22 * r.y) / max(dot(n, face), 0.05));
            }
            float body = -log(max(s, 1e-30)) / 26.0;
            vec3 warped = n + 0.10 * vec3(solidNoise(n * 2.3, 11u), solidNoise(n * 2.3, 12u), solidNoise(n * 2.3, 13u));
            float h = body + 0.10 * solidNoise(n * 1.7, 21u) + 0.05 * solidNoise(warped * 4.1, 22u);
            h += 0.85 * craters(warped, 1.7, 31u) + 0.80 * craters(warped, 4.3, 32u) + 0.75 * craters(warped, 10.0, 33u) + 0.6 * craters(n, 24.0, 34u);
            float a = 0.022;
            float f = 9.0;
            for (int i = 0; i < 4; i++) {
                h += a * solidNoise(n * f, 41u + uint(i));
                a *= 0.52;
                f *= 2.1;
            }
            return h;
        }

        void main() {
            // The outermost texels continue on the other side of the fold, so filtering finds no seam.
            vec2 p = (vUv * 2.0 - 1.0) * (33.0 / 32.0);
            if (abs(p.x) > 1.0) p = vec2(sign(p.x) * (2.0 - abs(p.x)), -p.y);
            if (abs(p.y) > 1.0) p = vec2(-p.x, sign(p.y) * (2.0 - abs(p.y)));
            vec3 n = vec3(p, 1.0 - abs(p.x) - abs(p.y));
            if (n.z < 0.0) n.xy = (1.0 - abs(n.yx)) * vec2(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0);
            n = normalize(n);
            vec3 side = normalize(abs(n.z) < 0.7 ? vec3(n.y, -n.x, 0.0) : vec3(0.0, n.z, -n.y));
            vec3 other = cross(n, side);
            const float STEP = 0.004;
            float r = radiusAt(n);
            vec3 slope = side * (radiusAt(normalize(n + side * STEP)) - r) + other * (radiusAt(normalize(n + other * STEP)) - r);
            vec3 facing = normalize(n * r - slope / STEP);
            fragColor = vec4((r - 0.5) / 0.7, facing * 0.5 + 0.5);
        }
    """)

    val KUIPER_DRIFT_VERT = AetherShaders.vertex("""
        out vec3 vRay;          // view ray, 1.42 long in the middle of the screen
        out vec2 vView;         // screen position for the dust
        flat out vec4 vEye;     // xyz = camera, w = size of a pixel at distance 1
        flat out vec3 vDustScale;
        flat out vec3 vDustShow;

        vec2 flightPath(float z) {
            return vec2(sin(z * 0.11) * 0.85, cos(z * 0.085) * 0.52);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float zoom = max(uZoom, 0.35);
            float portrait = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vView = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / zoom - vec2(0.0, mix(0.02, 0.12, portrait));

            float t = uTime * 0.65;
            vec2 par = uParallax * 0.18;
            float camZ = -t * 2.35;
            vec3 eye = vec3(flightPath(camZ) + par * vec2(0.70, 0.55), camZ);
            vec3 fwd = normalize(vec3(flightPath(camZ - 3.6) + vec2(0.0, 0.15), camZ - 3.6) - eye);
            vec3 right = normalize(cross(fwd, vec3(0.0, 1.0, 0.0)));
            vec3 up = cross(right, fwd);
            // Gentle weightless banking roll
            float bank = sin(t * 0.22) * 0.09 + par.x * 0.14;
            float c = cos(bank);
            float s = sin(bank);
            vec2 rolled = mat2(c, -s, s, c) * vView;
            vRay = fwd * 1.42 + right * rolled.x + up * rolled.y;
            vEye = vec4(eye, 1.0 / (1.42 * shortEdge * zoom));

            // Three sheets of dust come closer over and over, each faded out while it starts again.
            vec3 z = fract(vec3(0.17, 0.63, 0.89) - t * vec3(0.32, 0.52, 0.21));
            vDustScale = mix(vec3(1.1), vec3(10.0), z) * vec3(2.8, 4.4, 1.9);
            vDustShow = smoothstep(0.0, 0.16, z) * (1.0 - smoothstep(0.72, 1.0, z)) * vec3(0.85, 0.55, 0.95);
        }
    """)

    val KUIPER_DRIFT_FRAG = compose("""
        uniform highp sampler2D uBake;
        in vec3 vRay;
        in vec2 vView;
        flat in vec4 vEye;
        flat in vec3 vDustScale;
        flat in vec3 vDustShow;

        const float CELL = 4.5;
        const float FARTHEST = 25.0;
        const vec3 SUN = vec3(0.6221, 0.4014, -0.6723);
        const vec3 ROCK_SUN = vec3(0.7683, 0.5488, -0.3293);    // a little more from the side, to model the rocks
        const vec3 PLANET_SIDE = vec3(-0.74, 0.31, -0.60);

        // Flight path centerline curving smoothly forward through the Kuiper corridor
        vec2 flightPath(float z) {
            return vec2(sin(z * 0.11) * 0.85, cos(z * 0.085) * 0.52);
        }

        // Surface of the asteroid in direction d (any length). x = distance from its middle, yzw = the way it faces.
        vec4 surfaceAt(vec3 d, float lod) {
            d /= abs(d.x) + abs(d.y) + abs(d.z);
            vec2 p = d.z >= 0.0 ? d.xy : (1.0 - abs(d.yx)) * vec2(d.x < 0.0 ? -1.0 : 1.0, d.y < 0.0 ? -1.0 : 1.0);
            vec4 s = textureLod(uBake, 0.5 + p * (16.0 / 33.0), lod);
            return vec4(0.5 + 0.7 * s.x, s.yzw * 2.0 - 1.0);
        }

        // Light on an asteroid. Everything is given in its own unstretched frame.
        vec3 rockColor(vec3 q, vec3 ray, vec3 sun, vec3 bounce, float radius, float lod, float ice, float away) {
            vec4 ground = surfaceAt(q, lod);
            float hollow = surfaceAt(q, 5.0).x - ground.x;
            vec3 n = normalize(ground.yzw);
            vec3 view = -normalize(ray);
            sun = normalize(sun);

            // Low sun throws long shadows: look along the light whether a rim or a bump is in the way.
            float free = 1.0;
            for (int i = 0; i < 3; i++) {
                float reach = 0.05 * exp2(float(i) * 1.4);
                vec3 p = q + sun * reach;
                free = min(free, (length(p) - surfaceAt(p, lod + 1.0).x) / reach);
            }
            float ndl = max(dot(n, sun), 0.0);
            float ndv = max(dot(n, view), 0.0);
            // Powdery ground scatters evenly: it stays bright toward the limb.
            float lit = mix(ndl, ndl * 1.5 / (ndl + ndv + 0.2), 0.6) * smoothstep(-0.02, 0.10, free);
            float open = clamp(1.0 - hollow * 9.0, 0.25, 1.15);

            // Frost keeps to the hollows.
            float frost = smoothstep(0.015, 0.07, hollow + 0.03 * ice);
            vec3 basalt = mix(uBg * 1.4, vec3(0.19, 0.195, 0.21), 0.85);
            vec3 albedo = mix(basalt, mix(uPrimary * 0.58, uAccent * 0.90, 0.6), (0.15 + 0.45 * ice) * frost + 0.10 * ice);
            vec3 sunColor = mix(vec3(1.0), mix(uSecondary, uAccent, 0.62), 0.75);
            vec3 col = albedo * (sunColor * lit * 3.4 + mix(uPrimary, vec3(0.6), 0.3) * open * (0.05 + 0.42 * max(dot(n, normalize(bounce)), 0.0)));
            vec3 halfway = normalize(sun + view);
            float glint = max(dot(n, halfway), 0.0);
            glint *= glint;
            glint *= glint;
            glint *= glint;
            col += sunColor * glint * glint * lit * frost * 0.18;
            return col * mix(1.0, 0.45, clamp(away / FARTHEST, 0.0, 1.0));
        }

        // The asteroids on the ray, their share of the pixel in alpha.
        vec4 belt(vec3 ro, vec3 rd) {
            vec4 seen = vec4(0.0);
            vec3 cell = floor(ro / CELL);
            vec3 positive = step(vec3(0.0), rd);
            vec3 stride = positive * 2.0 - 1.0;
            vec3 invDir = 1.0 / max(abs(rd), vec3(1e-6));
            vec3 delta = CELL * invDir;
            vec3 next = abs((cell + positive) * CELL - ro) * invDir;
            for (int i = 0; i < 16; i++) {
                vec4 rnd = cellRandom(cell.xy + cell.z * vec2(37.0, 91.0));
                if (rnd.w > 0.32) {
                    vec3 toRock = (cell + 0.5 + (rnd.xyz - 0.5) * 0.44) * CELL - ro;
                    // Keep the corridor clear: rocks too close to the flight path stand beside it.
                    vec2 path = flightPath(toRock.z + ro.z) - ro.xy;
                    vec2 aside = toRock.xy - path;
                    float gap = length(aside);
                    if (gap < 1.74) toRock.xy = path + aside * ((1.78 + 0.35 * rnd.x) / max(gap, 1e-3));

                    float mid = dot(toRock, rd);
                    vec3 miss = rd * mid - toRock;
                    // Far rocks grow out of nothing, so none of them ever pops up.
                    float radius = mix(0.26, 0.72, rnd.y * sqrt(rnd.y)) * clamp((FARTHEST - length(toRock)) * 0.18, 0.0, 1.0);
                    vec3 stretch = vec3(1.18 - 0.30 * rnd.x, 0.84 + 0.24 * rnd.y, 0.96 + 0.22 * rnd.z);
                    float reach = 1.3 * radius;
                    if (mid > 0.0 && dot(miss, miss) < reach * reach) {
                        float spin = uTime * 0.65 * (0.28 + 0.55 * rnd.z) * (rnd.x > 0.5 ? 1.0 : -1.0);
                        mat2 xz = rot2(spin + rnd.x * TAU);
                        mat2 yz = rot2(spin * 0.68 + rnd.y * TAU);
                        // Into the frame of the unstretched rock, where its surface is about 1 from the middle.
                        vec3 ray = rd;
                        ray.xz = xz * ray.xz;
                        ray.yz = yz * ray.yz;
                        vec3 from = miss;
                        from.xz = xz * from.xz;
                        from.yz = yz * from.yz;
                        vec3 fit = 1.0 / (stretch * radius);
                        ray *= fit;
                        from *= fit;
                        float a = dot(ray, ray);
                        float b = dot(from, ray);
                        float h = b * b - a * (dot(from, from) - 1.32);
                        if (h > 0.0) {
                            h = sqrt(h);
                            float s = (-b - h) / a;
                            float leave = (h - b) / a;
                            float perUnit = 1.0 / sqrt(a);
                            float pixel = vEye.w * mid / radius;
                            float lod = max(log2(pixel * 460.0), 0.0);
                            float closest = 1.0;
                            float at = s;
                            float before = 0.0;
                            float moved = 0.0;
                            for (int j = 0; j < 12; j++) {
                                vec3 q = from + ray * s;
                                float clear = length(q) - surfaceAt(q, lod).x;
                                if (clear < closest) {
                                    closest = clear;
                                    // Once below the ground, go back to where the ray went through it.
                                    at = clear < 0.0 ? s - moved * clear / min(clear - before, -1e-4) : s;
                                }
                                if (clear < 0.0 || s > leave) break;
                                before = clear;
                                moved = max(clear * 0.85, 0.03) * perUnit;
                                s += moved;
                            }
                            // A ray that misses by less than a pixel still sees part of the edge, and then what is behind.
                            float cover = 1.0 - smoothstep(0.0, 1.0, closest / pixel);
                            if (cover > 0.0) {
                                vec3 sun = ROCK_SUN;
                                sun.xz = xz * sun.xz;
                                sun.yz = yz * sun.yz;
                                vec3 bounce = PLANET_SIDE;
                                bounce.xz = xz * bounce.xz;
                                bounce.yz = yz * bounce.yz;
                                vec3 rock = rockColor(from + ray * at, ray, sun * fit, bounce * fit, radius, lod, rnd.z, length(toRock));
                                seen += (1.0 - seen.a) * cover * vec4(rock, 1.0);
                                if (seen.a > 0.99) return seen;
                            }
                        }
                    }
                }
                float crossing = min(next.x, min(next.y, next.z));
                if (crossing > FARTHEST) break;
                vec3 advance = step(next, vec3(crossing));
                cell += stride * advance;
                next += delta * advance;
            }
            return seen;
        }

        // Banded ice giant with its rings in the upper left. The sun stands behind it, so it shows a crescent.
        vec3 iceGiant(vec3 sky, vec3 rd) {
            const vec3 CENTER = vec3(-0.34, 0.30, -1.55);
            const float RADIUS = 0.40;
            const vec3 RING_AXIS = vec3(-0.2407, 0.9226, 0.3009);
            float along = dot(CENTER, rd);
            vec3 miss = rd * along - CENTER;
            float missR = length(miss);
            float pixel = vEye.w * along;
            float nearSide = 1e5;
            if (along > 0.0 && missR < RADIUS + pixel) {
                float depth = sqrt(max(RADIUS * RADIUS - missR * missR, 0.0));
                nearSide = along - depth;
                vec3 n = (miss - rd * depth) / RADIUS;
                float lat = dot(n, vec3(-0.2212, 0.9451, 0.2413));
                // Bands of different width, drawn out by the wind and slowly drifting.
                float lon = dot(n, vec3(0.9726, 0.2325, -0.0189));
                float wave = noise(vec2(lon * 3.0 - uTime * 0.013, lat * 7.0)) - 0.5;
                float bands = noise(vec2(lat * 8.0 + wave * 0.35, 3.7)) * 0.65 + noise(vec2(lat * 23.0 + wave * 1.3, lon * 0.7)) * 0.35;
                vec3 surface = mix(mix(uBg * 1.6, uPrimary * 0.72, 0.55), mix(uPrimary * 0.85, uAccent * 0.95, 0.32), smoothstep(0.25, 0.75, bands));
                float ndl = dot(n, SUN);
                float limb = 1.0 - depth / RADIUS;
                float haze = limb * limb * limb;
                vec3 air = mix(uPrimary, uAccent, 0.35);
                // The air carries light a little past the edge of night, reddened on the way.
                float day = smoothstep(-0.18, 0.55, ndl);
                vec3 globe = surface * (0.035 + 1.25 * day * day) + air * haze * (0.10 + 0.95 * smoothstep(-0.25, 0.35, ndl))
                    + mix(uSecondary, uPrimary, 0.5) * 0.05 * exp(-ndl * ndl * 40.0);
                sky = mix(sky, globe, clamp((RADIUS - missR) / pixel + 0.5, 0.0, 1.0));
            }

            float slant = dot(rd, RING_AXIS);
            float ringT = dot(CENTER, RING_AXIS) / (abs(slant) > 0.001 ? slant : 0.001);
            if (ringT > 0.0 && ringT < nearSide) {
                vec3 v = rd * ringT - CENTER;
                float r = length(v);
                float u = (r - RADIUS * 1.24) / (RADIUS * 1.18);
                if (u > 0.0 && u < 1.0) {
                    // Width of a pixel across the rings. Ringlets finer than that fade out.
                    vec3 e = v / r;
                    float fine = vEye.w * ringT * length(e - RING_AXIS * dot(rd, e) / slant) / (RADIUS * 1.18);
                    vec3 cells = vec3(17.0, 47.0, 130.0);
                    vec3 keep = 1.0 - smoothstep(vec3(0.25), vec3(0.8), cells * fine);
                    float ringlets = 0.5 + dot(keep * vec3(0.55, 0.50, 0.45),
                        vec3(noise(vec2(u * cells.x, 1.5)), noise(vec2(u * cells.y, 5.5)), noise(vec2(u * cells.z, 9.5))) - 0.5);
                    float soft = max(fine, 0.008);
                    float gaps = 1.0 - 0.92 * (smoothstep(0.545 - soft, 0.545 + soft, u) - smoothstep(0.605 - soft, 0.605 + soft, u));
                    gaps *= 1.0 - 0.6 * (smoothstep(0.23 - soft, 0.23 + soft, u) - smoothstep(0.255 - soft, 0.255 + soft, u));
                    float density = smoothstep(0.0, 0.10, u) * (1.0 - smoothstep(0.985 - 2.0 * soft, 0.985, u)) * gaps
                        * clamp(0.15 + 0.95 * ringlets, 0.0, 1.0);
                    // The globe throws its shadow across the rings behind it.
                    float behind = dot(v, SUN);
                    float shade = behind < 0.0 ? smoothstep(RADIUS * 0.95, RADIUS * 1.05, length(v - SUN * behind)) : 1.0;
                    vec3 ice = mix(uPrimary * 0.80, uAccent * 0.96, 0.35 + 0.45 * ringlets);
                    sky = mix(sky, ice * (0.05 + 0.90 * shade), 0.80 * density);
                }
            }
            return sky;
        }

        vec3 skyColor(vec3 rd) {
            vec2 p = rd.xy / max(-rd.z, 0.22);
            vec3 sky = uBg * 0.42;
            // Faint band of the galaxy
            vec2 band = rot2(-0.48) * (p - vec2(0.08, 0.16));
            sky += mix(uPrimary, uSecondary, 0.30) * exp(-abs(band.y) * 3.4) * 0.10
                * (0.6 * noise(band * vec2(2.4, 4.8)) + 0.4 * noise(band * vec2(6.1, 11.3)));
            float pixel = vEye.w;
            sky += farStars(p, 14.0, 0.24, pixel) * 1.1 + farStars(p + vec2(0.21, 0.37), 27.0, 0.15, pixel) * 0.75
                + farStars(p - vec2(0.31, 0.14), 46.0, 0.10, pixel) * 0.5;

            sky = iceGiant(sky, rd);

            // The sun just outside the upper right corner, and its glare
            float s = max(dot(rd, SUN), 0.0);
            float s2 = s * s;
            float s6 = s2 * s2 * s2;
            float s24 = s6 * s6 * s6 * s6;
            float s96 = s24 * s24 * s24 * s24;
            sky += mix(uSecondary, uAccent, 0.68) * (s96 * s96 * s24 * 1.75 + s24 * 0.40 + s6 * 0.13);
            vec2 d = abs(p - SUN.xy / -SUN.z);
            sky += mix(uSecondary, vec3(1.0, 0.96, 0.90), 0.55) * exp(-d.y * 60.0 - d.x * 2.8) * 0.28;
            return sky;
        }

        // Ice crystals drifting past the camera, at most one per cell
        vec3 frostDust(vec2 q, float seed, float show) {
            vec2 cell = floor(q);
            vec4 r = cellRandom(cell + seed);
            if (r.x > 0.14) return vec3(0.0);
            float d = length(q - cell - 0.5 - 0.7 * (r.yz - 0.5));
            return mix(uPrimary, uAccent, r.w) * exp(-d * 26.0) * show * (1.0 - r.x / 0.14);
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            vec3 rd = normalize(vRay);
            vec4 rock = belt(vEye.xyz, rd);
            vec3 col = rock.rgb;
            if (rock.a < 0.99) col += skyColor(rd) * (1.0 - rock.a);

            col += frostDust(vView * vDustScale.x, 63.0, vDustShow.x);
            col += frostDust((vView + vec2(0.14, -0.09)) * vDustScale.y, 233.0, vDustShow.y);
            col += frostDust((vView - vec2(0.08, 0.19)) * vDustScale.z, 329.0, vDustShow.z);

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * 3. Veil Transit: 3D Volumetric Interstellar Supernova Nebula Flythrough
     * Gliding continuously through a winding rose-magenta and ionized-emerald cosmic cloud canyon
     * toward the hot core at its end, which lights the billows from the front and rims them in gold.
     * The gas is a stack of planes that stand still in space: each one takes its large shapes from
     * 3D noise and its folds from a map. It is soft, so it is drawn small. Stars are drawn at full size.
     */
    internal val VEIL_TRANSIT_MAP = SceneMaps.map(1024, 1024, body = """
        // Folded gas for one depth of the nebula. R: gas. G and B: its slope along u and v.

        // Fractal noise whose octaves do not share their lattice points, which would show as a grid of crosses.
        float cloudNoise(vec2 uv, float period, int octaves, float gain, float seed) {
            float v = 0.0;
            float a = 1.0;
            float n = 0.0;
            for (int i = 0; i < octaves; i++) {
                float k = float(i);
                v += a * tileNoise(uv * period + vec2(0.37, 0.71) * (k + seed), vec2(period), seed + 11.0 * k);
                n += a;
                a *= gain;
                period *= 2.0;
            }
            return v / n * 1.6;
        }

        // Bright creases. Every octave is carried along by the slopes of the ones before it, like cloth.
        float creases(vec2 uv, float period, int octaves, float gain, float seed) {
            float v = 0.0;
            float a = 1.0;
            float n = 0.0;
            for (int i = 0; i < octaves; i++) {
                float k = float(i);
                vec3 d = tileNoiseD(uv * period + vec2(0.61, 0.23) * (k + 1.0), vec2(period), seed + 11.0 * k);
                v += a * (1.0 - min(abs(d.x) * 2.4, 1.0));
                uv += 0.10 * a * d.yz / period;
                n += a;
                a *= gain;
                period *= 2.0;
            }
            return v / n;
        }

        float folds(vec2 uv) {
            vec2 a = vec2(cloudNoise(uv, 4.0, 5, 0.5, 1.0), cloudNoise(uv, 4.0, 5, 0.5, 101.0));
            vec2 b = vec2(cloudNoise(uv + 0.08 * a, 4.0, 5, 0.5, 201.0), cloudNoise(uv + 0.08 * a, 4.0, 5, 0.5, 301.0));
            float gas = cloudNoise(uv + 0.10 * b, 4.0, 8, 0.60, 401.0);
            float w = creases(uv + 0.04 * a, 5.0, 7, 0.60, 501.0);
            return 0.5 + 0.72 * gas + 0.35 * (w - 0.6);
        }

        void main() {
            vec2 e = vec2(5.0 / uResolution.x, 0.0);
            vec2 slope = vec2(folds(vUv + e.xy) - folds(vUv - e.xy), folds(vUv + e.yx) - folds(vUv - e.yx)) * 4.0;
            fragColor = vec4(folds(vUv), 0.5 + 0.5 * slope / (1.0 + length(slope)), 1.0);
        }
    """)

    internal val VEIL_TRANSIT_SOFT = SoftLayer(2, compose("""
        uniform highp sampler2D uBake;
        in vec3 vRay;
        in vec2 vSky;
        flat in vec4 vEye;

        // The corridor winds with four slow waves.
        vec2 channelAt(float z) {
            vec4 s = sin(z * vec4(0.24, 0.13, 0.20, 0.11) + vec4(0.0, 0.5 * PI, 0.5 * PI, 0.0));
            return vec2(s.x * 1.25 + s.y * 0.45, s.z * 0.92 + s.w * 0.35);
        }

        void main() {
            const float SPACING = 0.34;     // between two planes of gas
            const float NEAREST = 0.75;
            const float FARTHEST = 15.0;
            const float HALF_FROM = 4.0;    // beyond this every second plane is enough
            const float QUARTER_FROM = 8.0; // and beyond this every fourth
            const float MAP_SCALE = 0.31;   // map repeats per unit

            vec2 slope = vRay.xy / max(vRay.z, 0.25);
            float stretch = length(vec3(slope, 1.0));
            vec2 fromCore = vSky - vec2(0.0, 0.04);
            float coreR = length(fromCore);
            vec2 outward = fromCore / max(coreR, 1e-3);
            // The lattices of the noise are turned away from the screen, or large clouds would end in upright edges.
            const mat3 TURN = mat3(-0.6827, -0.3306, 0.6517, 0.3369, 0.6489, 0.6822, -0.6484, 0.6853, -0.3316);
            const mat2 TURN_WARP = mat2(0.8415, 0.5403, -0.5403, 0.8415);
            vec3 towardCore = TURN * vec3(-0.28 * outward, 0.12);
            float mapLod = log2(MAP_SCALE * 2048.0 * vEye.w);
            // The gas is thin in front of the core, and what is left of it lets the light through.
            float clear = mix(0.16, 1.0, smoothstep(0.02, 0.34, coreR));
            vec3 through = mix(uSecondary, uAccent, 0.62) * exp(-coreR * 7.0) * 0.8;

            vec3 deep = uPrimary * mix(vec3(1.0), uPrimary, 0.1);
            vec3 dust = uBg * 0.9 + deep * 0.10;
            vec3 light = vec3(0.0);
            float trans = 1.0;
            float k = ceil((vEye.z + NEAREST) / SPACING);
            for (int i = 0; i < 34; i++) {
                float z = k * SPACING;
                float depth = z - vEye.z;
                if (depth > FARTHEST || trans < 0.04) break;

                // Planes that are left out farther away fade first, and the others take over their share of the gas.
                float allHere = clamp((HALF_FROM - depth) / (0.35 * HALF_FROM), 0.0, 1.0);
                float halfHere = clamp((QUARTER_FROM - depth) / (0.30 * QUARTER_FROM), 0.0, 1.0);
                bool odd = fract(k * 0.5) > 0.25;
                bool second = fract(k * 0.25) > 0.25;
                float share = odd ? allHere : (second ? (2.0 - allHere) * halfHere : 4.0 - 2.0 * halfHere - allHere);

                vec2 wp = vEye.xy + slope * depth;
                float rad = length(wp - channelAt(z));
                if (rad > 0.50) {
                    vec4 warp = noise4(TURN_WARP * wp * 0.42 + z * vec2(0.24, -0.33));
                    vec4 bend = noise4(TURN_WARP * wp * 1.27 + warp.zw * 1.6 + z * vec2(-0.41, 0.37));
                    vec3 q = TURN * vec3(wp, z) * 0.403 + (warp.xyz - 0.5) * 1.9 + (bend.xyz - 0.5) * 0.62;
                    float billow = noise3(q);
                    // The corridor is worn into the clouds, so its opening has the shape of the billows.
                    float wall = smoothstep(0.3, 1.9, rad);
                    // Close to the eye the large shapes carry the picture, far away the folds do.
                    float fine = mix(0.35, 1.0, smoothstep(1.5, 7.0, depth));
                    float cloud = 0.48 * billow + 0.20 * warp.w + 0.03 - 0.26 * (1.0 - wall);
                    float d = 0.0;
                    float lobes = 0.0;
                    vec4 fold = vec4(0.5);
                    // Most planes are empty here even with the strongest folds.
                    if (cloud > 0.36 - 0.12 * fine) {
                        lobes = noise3(TURN * q * 2.63 + 5.3);
                        fold = textureLod(uBake, wp * MAP_SCALE + k * vec2(0.387, 0.618) + 0.10 * warp.xy, mapLod + log2(depth));
                        cloud += 0.26 * lobes + 0.36 * fine * (fold.r - 0.5);
                        d = smoothstep(0.562, 0.89, cloud) * mix(0.42, 1.0, wall) * clear;
                    }
                    if (d > 0.004) {
                        float dist = depth * stretch;
                        // Lit where the gas gets thinner toward the core: large billows first, then the folds in them.
                        float relief = (billow - noise3(q + towardCore)) * 4.0 + (lobes - 0.55) * 1.1 + dot(fold.gb * 2.0 - 1.0, outward) * 0.8 * fine;
                        float silver = clamp(0.55 - 0.20 * d + relief, 0.04, 1.75);
                        float ionize = smoothstep(0.34, 0.74, warp.w) * (1.0 - smoothstep(0.65, 3.0, rad));
                        vec3 gas = mix(mix(deep, uPrimary, min(silver, 1.0)) * 1.18, uSecondary * 1.15, ionize);
                        gas = mix(dust, gas, min(silver * 0.82, 1.0));
                        float rim = max(silver - 0.58, 0.0);
                        gas = mix(gas, mix(uPrimary, uAccent, 0.72) * (0.45 + rim), min(rim, 0.75)) + through;
                        gas += mix(uSecondary, uAccent, 0.35) * smoothstep(0.50, 0.92, ionize) * 0.55;
                        gas *= mix(0.40, 1.05, smoothstep(1.0, 8.0, dist));

                        float haze = smoothstep(0.7, 2.4, dist) * exp(-0.092 * dist) / (0.977 + 0.133 * dist);
                        haze *= clamp((FARTHEST - depth) * 0.3, 0.0, 1.0);
                        float alpha = 1.0 - exp(-2.2 * SPACING * stretch * d * haze * share);
                        light += trans * alpha * 1.15 * gas;
                        trans *= 1.0 - alpha;
                    }
                }
                k += (odd || depth + SPACING < HALF_FROM) ? 1.0 : ((second || depth + 2.0 * SPACING < QUARTER_FROM) ? 2.0 : 4.0);
            }

            // The hot core at the end of the corridor.
            vec3 core = uBg * 0.32 + mix(uSecondary, uAccent, 0.42) * exp(-coreR * 5.2) * 0.58
                + mix(uPrimary, uAccent, 0.58) * exp(-coreR * 15.0) * 0.78;
            fragColor = vec4(light + trans * core, trans);
        }
    """))

    val VEIL_TRANSIT_VERT = AetherShaders.vertex("""
        out vec3 vRay;          // view ray, 1.28 long in the middle of the screen
        out vec2 vSky;          // the same direction for things without depth
        flat out vec4 vEye;     // xyz = camera, w = size of a pixel at distance 1

        vec2 channelAt(float z) {
            return vec2(sin(z * 0.24) * 1.25 + cos(z * 0.13) * 0.45, cos(z * 0.20) * 0.92 + sin(z * 0.11) * 0.35);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float zoom = max(uZoom, 0.35);
            float portrait = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vec2 uv = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / zoom - vec2(0.0, mix(0.02, 0.11, portrait));

            float t = uTime * 0.58;
            vec2 par = uParallax * 0.20;
            float camZ = t * 1.65;
            vec3 eye = vec3(channelAt(camZ) + par * vec2(0.62, 0.52), camZ);
            vec3 fwd = normalize(vec3(channelAt(camZ + 3.4), camZ + 3.4) - eye);
            vec3 right = normalize(cross(fwd, vec3(0.0, 1.0, 0.0)));
            vec3 up = cross(right, fwd);
            float bank = sin(t * 0.19) * 0.11 + par.x * 0.16;
            float c = cos(bank);
            float s = sin(bank);
            vSky = mat2(c, -s, s, c) * uv;
            vRay = fwd * 1.28 + right * vSky.x + up * vSky.y;
            vEye = vec4(eye, 1.0 / (1.28 * shortEdge * zoom));
        }
    """)

    val VEIL_TRANSIT_FRAG = compose("""
        uniform mediump sampler2D uSoft;
        in vec3 vRay;
        in vec2 vSky;
        flat in vec4 vEye;

        void main() {
            vec2 pBase = toCentered(vUv);
            float pixel = vEye.w * 1.28;
            vec4 gas = texture(uSoft, vUv);
            vec3 col = gas.rgb;

            vec2 sky = vSky + uParallax * 0.01;
            vec3 stars = farStars(sky, 16.0, 0.27, pixel) + farStars(sky + vec2(0.35, 0.11), 31.0, 0.16, pixel) * 0.7;
            col += stars * gas.a;

            // Stars inside the nebula hang at fixed places, on sheets the camera flies through.
            const float SHEET = 2.4;
            const float CELL = 0.40;
            vec2 slope = vRay.xy / max(vRay.z, 0.25);
            float k = ceil((vEye.z + 0.6) / SHEET);
            for (int i = 0; i < 4; i++) {
                float depth = k * SHEET - vEye.z;
                vec2 q = (vEye.xy + slope * depth) / CELL;
                vec2 cell = floor(q);
                vec4 r = cellRandom(cell + k * vec2(37.0, 11.0));
                if (r.x < 0.20) {
                    vec2 d = (q - cell - 0.5 - 0.6 * (r.yz - 0.5)) * CELL * 1.28 / depth;
                    float mag = 1.0 - r.x / 0.20;
                    float edge = 0.2 * CELL * 1.28 / depth;    // the glow ends inside the cell
                    float d2 = dot(d, d);
                    float show = max(1.0 - d2 / (edge * edge), 0.0) * smoothstep(0.7, 2.2, depth) * (1.0 - smoothstep(6.5, 9.8, depth)) * mix(1.0, gas.a, min(depth * 0.12, 1.0));
                    vec3 tint = mix(mix(uAccent, vec3(0.96, 0.99, 1.0), 0.55), uSecondary, 0.38 * r.w);
                    col += tint * show * (0.35 + 1.3 * mag) * starShape(d2, 0.0018 + (0.0024 + 0.0125 * mag * mag) / depth, pixel);
                }
                k += 1.0;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;

            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
