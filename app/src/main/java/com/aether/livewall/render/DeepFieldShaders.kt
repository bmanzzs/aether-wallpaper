package com.aether.livewall.render


/**
 * Deep Field: five wonders far from home, and Kepler Dawn seen again through a better lens. Built for
 * OpenGL ES 3.0 on [AetherShaders.COMMON_HEADER], so every palette, offset, zoom, parallax, ripple,
 * intensity, dim and vignette control works.
 */
object DeepFieldShaders {

    private val HELPERS = """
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

        float square(float x) {
            return x * x;
        }

        // pow() of a negative base is undefined, and rounding can push a unit cosine just past one.
        float grazing(float cosV, float power) {
            return pow(max(1.0 - cosV, 0.0), power);
        }

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

        vec3 hash33(vec3 p3) {
            p3 = fract(p3 * vec3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yxz + 33.33);
            return fract((p3.xxy + p3.yxx) * p3.zyx);
        }

        // Smooth value noise in [0, 1] from the shared 64-cubed lattice: one fetch. Repeats every 64 units.
        float noise3(vec3 p) {
            vec3 i = floor(p);
            vec3 f = p - i;
            vec3 u = f * f * (3.0 - 2.0 * f);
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

        // One rendered pixel in centred short-edge units (follows zoom and the quality scale).
        float pixelSize() {
            return 1.0 / (min(uResolution.x, uResolution.y) * max(uZoom, 0.35));
        }

        // 0 on square screens, 1 on tall phones.
        float portraitBias() {
            return smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
        }

        vec3 starTint(float h) {
            vec3 c = mix(vec3(0.70, 0.84, 1.0), vec3(1.0, 0.97, 0.92), smoothstep(0.15, 0.60, h));
            return mix(c, vec3(1.0, 0.76, 0.54), smoothstep(0.74, 0.98, h));
        }

        // Stars on one cell grid. footprint is one pixel measured in cells: no star gets narrower than
        // a pixel, so slowly drifting stars never flicker. face = position on a cube face (zero on a plane);
        // it undoes the stretch toward the cube's edges, so stars stay round.
        vec3 starCells(vec2 q, vec2 face, float seed, float threshold, float t, float footprint) {
            vec2 cell = floor(q);
            vec2 gv = q - cell - 0.5;
            vec2 id = mod(cell, 512.0) + seed;
            float n = hash21(id);
            if (n < threshold) return vec3(0.0);
            vec2 off = gv - (vec2(hash21(id + 5.7), hash21(id + 13.3)) - 0.5) * 0.60;
            float mag = (n - threshold) / (1.0 - threshold);
            float size = 0.020 + 0.040 * mag * mag;
            float w = max(size, footprint * 0.75);
            float k = 1.0 + dot(face, face);
            float d = sqrt(max(dot(off, off) * k - square(dot(off, face)), 0.0)) / (k * w);
            float tw = 0.78 + 0.22 * sin(t * (0.9 + 1.9 * fract(n * 23.0)) + n * 51.0);
            float core = exp(-d * d * 1.4) * (size * size) / (w * w);
            float halo = exp(-d * 0.55) * 0.05 * mag * (1.0 - smoothstep(0.2, 0.5, max(abs(gv.x), abs(gv.y))));
            return starTint(fract(n * 37.0)) * (core * (0.35 + 1.9 * mag * mag) + halo) * tw;
        }

        vec3 starCells(vec2 q, float seed, float threshold, float t, float footprint) {
            return starCells(q, vec2(0.0), seed, threshold, t, footprint);
        }

        // Star layer on the screen plane (or any plane): density = cells per unit of uv.
        vec3 starPlane(vec2 uv, float density, float seed, float threshold, float t) {
            return starCells(uv * density, seed, threshold, t, pixelSize() * density);
        }

        // Star layer by view direction, for lensed or turning skies. Cube-face cells, no pole pinch.
        // footprint = angle of one pixel in radians (times any lens magnification).
        vec3 starSphere(vec3 dir, float density, float seed, float threshold, float t, float footprint) {
            vec3 a = abs(dir);
            float m = max(a.x, max(a.y, a.z));
            vec2 uv = m == a.x ? dir.yz : (m == a.y ? dir.zx : dir.xy);
            float face = m == a.x ? (dir.x > 0.0 ? 1.0 : 2.0) : (m == a.y ? (dir.y > 0.0 ? 3.0 : 4.0) : (dir.z > 0.0 ? 5.0 : 6.0));
            return starCells(uv / m * density + 64.0, uv / m, seed + face * 17.3, threshold, t, footprint * density);
        }
    """.trimIndent()

    // For scenes that read the picture [SceneMaps] drew for them.
    private fun composeWithMap(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + HELPERS + "\nuniform highp sampler2D uBake;\n" + body.trimIndent()

    // Where a light path goes depends only on how far from the hole it is aimed, so all paths fit into one small table that
    // the soft layer of Roche Limit holds. Along its long side runs the aim rho, finest near the edge of the shadow, along
    // the short side the angle psi round the hole, and past that a strip that tells how the path leaves.
    // A path lies in one plane. Its state is u = 1 / r and the slope of u over psi, then how both change per unit of
    // rho, which tells what a pixel covers anywhere on the path.
    private val LIGHT_PATHS = """
        const float CAMERA = 22.0;
        const float ANGLES = 6.4;     // the table ends at this psi
        const float SHARE = 0.92;     // part of the short side that holds angles

        float pathRow(float rho) {
            float x = (rho - 2.6) * 2.0;
            return (log(x + sqrt(x * x + 1.0)) + 2.36) / 7.6;
        }

        // Short side, long side to a place in the table.
        vec2 inTable(vec2 p) {
            return uResolution.y >= uResolution.x ? p : p.yx;
        }
    """.trimIndent()

    private fun composePaths(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + HELPERS + "\nuniform highp sampler2D uBake;\n" + LIGHT_PATHS + "\n" + body.trimIndent()

    /**
     * Roche Limit
     * A black hole unravelling a blue giant into a river of gas. Every pixel follows its own bent
     * light path and carries the width of that path along, so even hair-thin lensed images stay clean.
     * The tide pulls the star into a drop, and once per orbit it passes right behind the hole and its
     * light opens into a full ring.
     */
    internal val ROCHE_LIMIT_SOFT = SoftLayer(4, composePaths("""
        // A straight line only turns the pair (u, slope) round by psi. Einstein's correction, 1.5 u * u, adds to the slope.
        vec2 bend(vec2 u) {
            return vec2(1.5 * u.x, 3.0 * u.y) * u.x;
        }

        vec4 turned(vec4 path, vec2 turn) {
            return vec4(turn.x * path.xz + turn.y * path.yw, turn.x * path.yw - turn.y * path.xz).xzyw;
        }

        // Follows the path to the angle psi.
        vec4 follow(vec4 path, float psi) {
            float stride = psi / 40.0;
            vec2 turn = vec2(cos(stride), sin(stride));
            path.yw += 0.5 * stride * bend(path.xz);
            for (int i = 0; i < 40; i++) {
                path = turned(path, turn);
                path.yw += (i < 39 ? 1.0 : 0.5) * stride * bend(path.xz);
                if (path.x > 1.2) {
                    path = vec4(1.2, 0.0, 0.0, 0.0);   // fallen in
                    break;
                }
            }
            return path;
        }

        // How far the path has been turned off a straight line when it leaves, and how that changes with rho.
        vec2 leave(vec4 path, float rho) {
            const float STRIDE = 0.11;
            vec2 turn = vec2(cos(STRIDE), sin(STRIDE));
            float psi = 0.0;
            path.yw += 0.5 * STRIDE * bend(path.xz);
            for (int i = 0; i < 80; i++) {
                path = turned(path, turn);
                path.yw += STRIDE * bend(path.xz);
                psi += STRIDE;
                if (path.x > 1.2 || (path.x < 0.02 && path.y < 0.0)) break;
            }
            path.yw -= 0.5 * STRIDE * bend(path.xz);
            // Past the last step it still bends a little: the exact rest, or the sky would jump at every radius where
            // the number of steps changes.
            float tail = max(length(path.xy), 1e-4);
            float fall = clamp(path.y / tail, -1.0, 1.0);
            float cube = fall * fall * fall;
            float psiOut = psi + atan(path.x, -path.y) + tail * (1.0 + 1.5 * fall - 0.5 * cube);
            float slope = (path.x * path.w - path.y * path.z) / (tail * tail) + (1.0 + cube) * dot(path.xy, path.zw) / tail
                + 1.5 * (1.0 - fall * fall) * path.w;
            return vec2(psiOut - PI + atan(rho / CAMERA), clamp(slope, -50.0, 50.0));
        }

        void main() {
            vec2 place = inTable(vUv);
            float x = place.y * 7.6 - 2.36;
            float rho = max(2.6 + 0.25 * (exp(x) - exp(-x)), 0.05);
            vec4 path = vec4(1.0 / CAMERA, 1.0 / rho, 0.0, -1.0 / (rho * rho));
            if (place.x > SHARE + 0.01) path = vec4(leave(path, rho), 0.0, 0.0);
            else path = follow(path, place.x * ANGLES / SHARE);
            fragColor = path;
        }
    """))

    val ROCHE_LIMIT_VERT = AetherShaders.vertex("""
        const float UNIT = 0.053;
        const float ORBIT = 9.0;
        const float PERIOD = 96.0;
        const float ROLL = 0.38;
        const float TAU = 6.28318530;

        out vec2 vPlace;            // place on screen, counted from the hole in horizon radii
        flat out vec3 vEye;         // the way from the hole to the camera
        flat out vec4 vSides;       // x and z of the way to the right on screen, and of the way the star's tip points
        flat out vec3 vStar;        // x and z of the star, then its angle round the hole
        flat out mat3 vSky;         // into the frame of the sky: x along the river of stars, y across it
        flat out vec3 vEmber;       // logarithm of the colour of cool gas
        flat out vec3 vSpot;        // where the star stands on screen, and how far from there its glow can reach

        mat2 rot2(float a) {
            return mat2(cos(a), -sin(a), sin(a), cos(a));
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            float starAngle = TAU * uTime / PERIOD - 0.85;
            vec2 star = ORBIT * vec2(sin(starAngle), cos(starAngle));
            vStar = vec3(star, starAngle);
            // The camera rises while the star is in front, so the star passes below the shadow, and sinks while
            // it is behind, so its light closes into a full ring.
            float nearSide = cos(starAngle);
            float elev = 0.145 + nearSide * (0.125 + 0.06 * nearSide) + uParallax.y * 0.035;
            float yaw = uParallax.x * 0.10;
            vEye = vec3(sin(yaw) * cos(elev), sin(elev), cos(yaw) * cos(elev));
            // The tip points toward the hole and a little ahead, the way the gas falls.
            vSides = vec4(cos(yaw), -sin(yaw), normalize(vec2(0.55 * star.y - star.x, -0.55 * star.x - star.y)));

            vec3 star3 = vec3(star.x, 0.0, star.y);
            vec3 right = vec3(vSides.x, 0.0, vSides.y);
            float nearer = 22.0 / (22.0 - dot(star3, vEye));
            vSpot = vec3(dot(star3, right), dot(star3, cross(vEye, right)), 6.4) * nearer + vec3(0.0, 0.0, 2.0);

            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            vec2 p = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / max(uZoom, 0.35);
            vPlace = rot2(ROLL) * (p - vec2(-(0.12 + 0.035 * nearSide) * sin(starAngle), 0.12)) / UNIT;

            // The sky turns slowly about y.
            mat2 tip = rot2(-1.17);
            mat2 turn = rot2(uTime * 0.003 + 0.4);
            // Some drivers cannot write a single column of an output that the soft layer has no use for.
            mat3 sky;
            for (int i = 0; i < 3; i++) {
                vec3 v = vec3(i == 0, i == 1, i == 2);
                v.xy = tip * v.xy;
                v.xz = turn * vec2(v.x, -v.z);
                sky[i] = v;
            }
            vSky = sky;
            vEmber = log2(max(uSecondary, vec3(0.02)));
        }
    """)

    val ROCHE_LIMIT_FRAG = composePaths("""
        in vec2 vPlace;
        flat in vec3 vEye;
        flat in vec4 vSides;
        flat in vec3 vStar;
        flat in mat3 vSky;
        flat in vec3 vEmber;
        flat in vec3 vSpot;
        uniform mediump sampler2D uSoft;

        // A black hole pulls a star apart. Every pixel follows its own light path round the hole, so the far
        // side of the disk, the star and the sky all bend the way they should.
        // Lengths are in horizon radii: light can circle at 1.5, and the shadow is 2.6 in radius on screen.
        const float UNIT = 0.053;
        const float ORBIT = 9.0;
        // Disk gas: life of one layer in seconds, and turning speed at the inner edge.
        const float CYCLE = 13.0;
        const float SPIN = 0.62;

        vec4 pathAt(float row, float psi) {
            return textureLod(uSoft, inTable(vec2(psi * SHARE / ANGLES, row)), 0.0);
        }

        vec4 pathLeaves(float row) {
            return textureLod(uSoft, inTable(vec2(0.5 * SHARE + 0.505, row)), 0.0);
        }

        vec3 heatColor(float h) {
            vec3 c = exp2(vEmber * (2.2 / (0.7 + 1.1 * h)));
            c = mix(c, uAccent, 0.9 * smoothstep(0.8, 2.4, h));
            c = mix(c, vec3(1.0), 0.5 * smoothstep(2.0, 4.0, h));
            return c * h * 1.4;
        }

        vec4 over(vec4 near, vec4 far) {
            return vec4(near.rgb + far.rgb * (1.0 - near.a), near.a + far.a * (1.0 - near.a));
        }

        // The straight line that touches a light path where its state is (u, slope), in a direction given as (cosine,
        // sine): all points q of the path's plane with dot(q, g) = 1.
        vec2 touching(vec2 uw, vec2 way) {
            return vec2(uw.x * way.x - uw.y * way.y, uw.x * way.y + uw.y * way.x);
        }

        // The map carried round by the orbit. Inner gas is faster, so a layer winds up: two layers take turns,
        // each unseen while it restarts. radial and around are one pixel's steps in (phi, log r).
        vec4 orbitingGas(float phi, float r, vec2 radial, vec2 around) {
            float omega = SPIN * 3.0 / r * sqrt(3.0 / r);
            vec4 mean = vec4(0.5, 0.3, 0.44, 0.0);
            vec4 sum = mean;
            for (int k = 0; k < 2; k++) {
                float c = uTime / CYCLE + 0.5 * float(k);
                float age = fract(c) * CYCLE;
                float a = phi - omega * (age + 6.0) + floor(c) * 2.4 + float(k) * 1.1;
                vec2 uv = vec2(a * 3.0 / TAU, log(r) * 1.1 + a / TAU + floor(c) * 0.37 + float(k) * 0.5);
                float shear = 1.5 * omega * (age + 6.0);
                float ax = (radial.x + shear * radial.y) / TAU;
                float ay = (around.x + shear * around.y) / TAU;
                vec4 m = textureGrad(uBake, uv, vec2(3.0 * ax, ax + 1.1 * radial.y), vec2(3.0 * ay, ay + 1.1 * around.y));
                sum += (m - mean) * sin(PI * fract(c));
            }
            return sum;
        }

        // turned = angle round the hole, counted from the star.
        vec4 diskGas(vec3 pos, float r, float turned, vec3 dir, vec2 radial, vec2 around) {
            float phi = turned + vStar.z;
            float blur = min(length(vec2(radial.y, around.y)) * r, 12.0);
            vec4 m = orbitingGas(phi, r, radial, around);

            // Gas rushing toward us is brighter: half the speed of light at the inner edge.
            float beta = 1.0 / sqrt(2.0 * (max(r, 2.8) - 1.0));
            float g = sqrt(1.0 - 1.0 / r) * sqrt(1.0 - beta * beta) / (1.0 + beta * dot(vec3(pos.z, 0.0, -pos.x), dir) / r);
            // Where the stream has landed, the rim runs hotter and reaches further out.
            float ahead = mod(turned, TAU);
            float splash = smoothstep(1.3, 2.1, ahead) * exp(-0.55 * max(ahead - 2.1, 0.0)) * (1.0 - smoothstep(4.6, TAU, ahead));

            // Edges widen and dim where a pixel covers much of the disk.
            float body = smoothstep(2.2 - blur, 3.3 + blur, r) * (1.0 - smoothstep(4.7 - blur, 6.7 + 0.5 * splash + blur, r));
            body *= min(1.0, 3.5 / max(blur, 0.1));
            float rim = sat((r - 3.0) / 3.2);
            float torn = mix(0.25, 1.0, rim) + 0.5 * (1.0 - smoothstep(2.6, 3.5, r));
            float alpha = smoothstep(0.0, 0.75 + blur * 0.8, body * 1.75 - (1.0 - m.g) * torn) * mix(0.97, 0.80, rim);

            float silk = sat(0.5 + (m.r - 0.5) * 2.4);
            // The star's tide raises two spiral arms.
            float arms = 1.0 + 0.30 * sin(2.0 * turned + 6.0 * log(r));
            float heat = 2.3 * square(3.0 / max(r, 3.0)) * mix(0.55, 1.30, silk) * mix(0.50, 1.5, m.b) * arms * pow(g, 1.3);
            heat += splash * exp(-square((r - 5.9) / 0.7)) * 3.0 * m.b * m.b;
            float haze = 0.16 * exp(-1.1 * max(r - 5.2, 0.0)) * smoothstep(1.8, 3.0, r) * (1.0 - smoothstep(8.0, 10.0, r));
            return vec4(heatColor(heat) * alpha + heatColor(0.55 * g) * haze * (1.0 - alpha), alpha);
        }

        // Two tubes of gas leave the star along spirals: inward 1 falls ahead of it to the disk, -1 trails out
        // behind it. Gives a point's place in a tube, sideways and up in tube radii, then the angle along the
        // spiral and the tube's radius.
        vec4 inTube(float r, float y, float turned, float inward, float soft) {
            float s = mod(turned * inward + 1.0, TAU) - 1.0;
            float t = max(s, 0.0);
            float e1 = exp(-7.0 * t);
            float e2 = exp(-0.6 * t);
            // How far out the axis is, the slope of that, and the radius.
            vec3 shape = inward > 0.0
                ? vec3(5.6 + 2.1 * e1 + 1.3 * e2, -14.7 * e1 - 0.78 * e2, 0.24 + 0.22 * e1 + 0.10 * t)
                : vec3(10.2 - 1.2 * e1 + 1.6 * t, 8.4 * e1 + 1.6, 0.22 + 0.25 * e1 + 0.30 * t);
            float wide = sqrt(shape.z * shape.z + soft);
            return vec4(vec2((r - shape.x) * r / sqrt(r * r + shape.y * shape.y), y / 0.75) / wide, s, wide);
        }

        // Running total of a bell curve.
        float bellSum(float x) {
            return 0.5 * sign(x) * sqrt(1.0 - exp(-1.273 * x * x));
        }

        // The same for a point beside pos, which is r from the hole and at the angle turned.
        vec4 inTubeNear(vec3 pos, vec3 aside, float r, float turned, float inward, float soft) {
            vec3 q = pos + aside;
            float away = length(q.xz);
            // The angle from pos to q round the hole, from the tangent of its half.
            float h = (q.x * pos.z - q.z * pos.x) / max(away * r + dot(q.xz, pos.xz), 1e-3);
            float ahead = h * (2.0 - h * h * (0.66667 - 0.4 * h * h));
            return inTube(away, q.y, turned + ahead, inward, soft);
        }

        // Gas of one tube along a light path that crosses the orbital plane at pos. The path is cut into short
        // straight pieces and each adds its exact share, so bends of the tube stay smooth from any side.
        vec4 stream(vec3 pos, vec3 dir, float r, float turned, float inward, float foot) {
            vec4 gas = vec4(0.0);
            // Never thinner than a pixel: wider and dimmer instead.
            float soft = 0.5 * foot * foot;
            vec4 middle = inTube(r, 0.0, turned, inward, soft);
            // Stay within the tube's height, and near the hole, where paths bend most, close to pos.
            float passing = sqrt(max(r * r - square(dot(pos.xz, dir.xz)) / max(dot(dir.xz, dir.xz), 1e-3), 0.0));
            float reach = min(1.4 * middle.w / max(abs(dir.y), 0.02), 4.0 + 0.7 * passing);
            float end = inward > 0.0 ? 2.5 : 3.1;
            // Paths that cross farther out are not traced, so fade toward them.
            float fade = 1.0 - smoothstep(13.0, 19.5, r);
            if ((abs(middle.x) - 2.5) * middle.w > 1.2 * reach || fade <= 0.0) return gas;

            // Most paths stay beside the tube's length or between it and the hole: their ends tell.
            vec4 last = inTubeNear(pos, -dir * reach, r, turned, inward, soft);
            vec4 final = inTubeNear(pos, dir * reach, r, turned, inward, soft);
            vec3 s3 = vec3(last.z, middle.z, final.z);
            s3 -= TAU * step(0.5 * end + PI, s3);
            float lowest = min(s3.x, min(s3.y, s3.z));
            float highest = max(s3.x, max(s3.y, s3.z));
            if (lowest > end || highest < 0.0 || max(last.x, max(middle.x, final.x)) < -3.0) return gas;

            const float PIECE = 0.5;
            for (int i = 1; i < 5; i++) {
                vec4 here = i == 2 ? middle : i < 4 ? inTubeNear(pos, dir * reach * (float(i) * PIECE - 1.0), r, turned, inward, soft) : final;
                vec2 move = here.xy - last.xy;
                float len = max(length(move), 1e-3);
                float from = dot(last.xy, move) / len;
                float across = (move.x * last.y - move.y * last.x) / len;
                float s = mix(last.z, here.z, clamp(-from / len, 0.0, 1.0));
                if (abs(across) < 2.5 && abs(from + 0.5 * len) < 0.5 * len + 2.3 && s > 0.0 && s < end && abs(here.z - last.z) < 3.0) {
                    float along = reach * PIECE / len;
                    float body = exp(-across * across) * (bellSum(from + len) - bellSum(from)) * along * fade;
                    body *= smoothstep(0.0, 0.20, s) * (1.0 - soft / square(here.w));
                    body *= inward > 0.0 ? 1.0 - smoothstep(1.5, 2.5, s) : exp(-s) * (1.0 - smoothstep(1.4, 3.1, s));
                    // Two sheets of the map, the near and the far wall of the tube, carried along at one speed.
                    float flow = s * 0.45 - uTime * 0.035;
                    float angle = asin(clamp(across * 0.6, -0.98, 0.98)) / TAU;
                    float lod = max(log2(foot / here.w * max(130.0, 25.0 * along)), 0.0);
                    float front = textureLod(uBake, vec2(flow + angle * 0.5, angle + 0.3 * inward), lod).b;
                    float back = textureLod(uBake, vec2(flow * 0.8 - angle * 0.5, 0.5 - angle + 0.3 * inward), lod + 0.5).b;
                    float glow = body * (0.10 + 2.1 * front * front + 1.2 * back * back);
                    vec3 tint = mix(uPrimary, vec3(1.0), 0.55 * sat(glow));
                    if (inward > 0.0) tint = mix(tint, mix(uAccent, heatColor(1.15), smoothstep(0.7, 1.5, s)), smoothstep(0.7, 1.7, s));
                    gas = over(gas, vec4(tint * glow * (inward > 0.0 ? 2.6 : 1.7), 1.0 - exp(-glow)));
                }
                last = here;
            }
            return gas;
        }

        // All the gas a light path meets where it crosses the orbital plane, in the direction way of its own plane.
        // swing is how far one pixel turns the crossing round the line of sight: as a length at r = 1, and in (phi, log r).
        vec4 gasAt(vec4 at, vec2 way, mat2x3 plane, vec3 swing, float px, out vec3 pos) {
            pos = plane * way / max(at.x, 0.03);
            vec4 gas = vec4(0.0);
            if (at.x < 0.05 || at.x > 0.5) return gas;
            vec2 line = touching(at.xy, way);
            vec3 dir = normalize(plane * vec2(-line.y, line.x));
            float foot = max(swing.x, abs(at.z) / length(at.xy) * px) / at.x;
            float r = length(pos.xz);
            float turned = atan(pos.x, pos.z) - vStar.z;
            // The outer tube, the disk, the inner tube.
            for (int i = 0; i < 2; i++) {
                if (i == 1 && at.x > 0.10) {
                    vec2 radial = vec2(0.0, -at.z / at.x * px * 1.4);
                    vec2 around = vec2(swing.y, -at.y / at.x * swing.z);
                    gas = over(diskGas(pos, r, turned, dir, radial, around), gas);
                }
                gas = over(stream(pos, dir, r, turned, float(i) * 2.0 - 1.0, foot), gas);
            }
            return gas;
        }

        // Roche lobe: a round star drawn out to a point along +x. Returns value and slope.
        vec4 lobe(vec3 q) {
            float s = (q.x - 0.85) / 1.65;
            float t = max(1.0 - s, 0.0);
            float k = 0.70;
            return vec4(dot(q.yz, q.yz) - k * (1.0 + s) * t * t, k * t * (1.0 + 3.0 * s) / 1.65, 2.0 * q.yz);
        }

        // The star for a light path that passes it at off, heading along dir: its surface with its coverage,
        // and separately the light spilling round it.
        vec4 tornStar(vec3 off, vec3 dir, float foot, out vec3 spill) {
            // Own frame: x to the stretched tip.
            vec3 ax = vec3(vSides.z, 0.0, vSides.w);
            vec3 az = vec3(-ax.z, 0.0, ax.x);
            vec3 lo = vec3(dot(off, ax), off.y, dot(off, az));
            vec3 ld = vec3(dot(dir, ax), dir.y, dot(dir, az));
            float d = length(off);
            vec4 body = vec4(0.0);
            float facing = 0.0;
            if (d < 2.6) {
                float t = -sqrt(max(2.6 * 2.6 - d * d, 0.0));
                float gap = 9.0;
                vec4 f = vec4(0.0);
                for (int i = 0; i < 16; i++) {
                    f = lobe(lo + ld * t);
                    float ahead = f.x / (length(f.yzw) + 0.02);
                    gap = min(gap, ahead);
                    if (ahead < 0.004 || t > 2.6) break;
                    t += ahead;
                }
                vec3 q = lo + ld * t;
                vec3 n = normalize(f.yzw + 1e-5);
                float mu = max(dot(n, -ld), 0.0);
                // The map is wrapped round the long axis and stretched along it, so streaks of gas drain to the tip.
                // It blurs toward the rim. Over the blunt end, where it would pinch, it is laid flat.
                float lod = log2(max(foot * 230.0, 1.0) / max(mu, 0.15));
                float turn = atan(q.y, q.z) / TAU;
                float blunt = smoothstep(0.25, 0.75, -n.x);
                float wide = mix(textureLod(uBake, vec2(q.x * 0.07 - uTime * 0.014, turn), lod).b, textureLod(uBake, q.zy * 0.26 + 0.5, lod).b, blunt);
                float fine = mix(textureLod(uBake, vec2(q.x * 0.14 - uTime * 0.028, turn * 4.0), lod + 1.0).b, textureLod(uBake, q.yz * 0.80, lod + 1.0).b, blunt);
                // The gas is calm on the back and combed where it drains.
                float gas = mix(0.62, 1.2 * wide * wide + 1.7 * fine * fine, mix(0.34, 1.0, smoothstep(-0.8, 0.9, q.x)));
                // White-hot where it faces us, blue toward the rim.
                float glare = (0.06 + gas) * (0.22 + 2.5 * mu * mu);
                float cover = (1.0 - smoothstep(0.0, 1.5 * min(foot, 0.6), gap)) * (1.0 - smoothstep(1.6, 2.45, q.x));
                body = vec4(mix(uPrimary, vec3(1.0), smoothstep(0.20, 1.6, glare)) * glare, 1.0) * cover;
                facing = mu * cover;
            }
            // Spilled light is drawn out toward the tip and combed into faint streamers.
            float reach = length(vec3(lo.x * (lo.x > 0.0 ? 0.47 : 1.0), lo.yz));
            float halo = max(reach - 0.9, 0.0);
            vec3 level = normalize(vec3(-ld.z, 0.0, ld.x) + 1e-5);
            float bearing = atan(dot(lo, cross(level, ld)), dot(lo, level) + 1e-5) / TAU;
            float comb = textureLod(uBake, vec2(log(reach + 0.1) * 0.25 - uTime * 0.012, bearing), 3.5).b;
            spill = uPrimary * (0.62 * exp(-halo * 3.0) + 0.20 / (1.0 + 2.5 * halo * halo) * exp(-halo * 0.3)) * (0.60 + 0.85 * comb);
            spill += mix(uPrimary, vec3(1.0), 0.3) * exp(-halo * 7.0);
            // The halo runs on over the rim, so the star has no outline, and clears toward the middle.
            spill *= (1.0 - smoothstep(3.0, 6.4, d)) * (1.0 - 0.8 * facing);
            return body;
        }

        // Stars seen past the hole: their places are bent, but each stays a point of light. place = position on a face of a
        // cube round us and the number of that face. toPixel turns a step on that face into pixels away from the hole
        // and around it. A share crowd of the cells is lit.
        vec3 lensedStars(vec3 place, mat2 toPixel, vec2 foot, float cells, float crowd) {
            vec2 q = place.xy * cells + 64.0;
            vec2 cell = floor(q);
            vec2 id = cell + 3.0 + place.z * 17.3;
            float n = hash21(id);
            if (n < 1.0 - crowd) return vec3(0.0);
            vec2 v = q - cell - 0.5;
            float edge = 1.0 - smoothstep(0.35, 0.5, max(abs(v.x), abs(v.y)));
            float mag = (n - 1.0 + crowd) / crowd;
            v -= (vec2(hash21(id + 5.7), hash21(id + 13.3)) - 0.5) * (0.60 - 0.35 * mag);
            mag *= mag * mag;
            // From the face of the cube to the sky, then to pixels: the lens moves a star but does not smear it.
            v = toPixel * v / cells;
            // Bright stars are wider, but never wider than their cell allows.
            float size = (0.0007 + 0.017 * mag / cells) / pixelSize();
            float w = max(size, 0.75);
            float d = length(v) / w;
            float light = (exp(-d * d) * (0.25 + 2.3 * mag) + 0.40 * mag * exp(-d * 0.40)) * square(size / w);
            float twinkle = 0.80 + 0.20 * sin(uTime * (0.8 + 1.7 * fract(n * 23.0)) + n * 51.0);
            // Lensing also makes it brighter or fainter.
            return starTint(fract(n * 37.0)) * light * twinkle * edge * min(square(pixelSize() / (UNIT * CAMERA)) / (foot.x * foot.y), 1.6);
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            float px = pixelSize() / UNIT;
            vec3 star = vec3(vStar.x, 0.0, vStar.y);
            float rho = max(length(vPlace), 1e-3);
            vec2 p = vPlace / rho;

            // The plane of the path: e1 from the hole to the camera, e2 outward on screen.
            vec3 e1 = vEye;
            vec3 right = vec3(vSides.x, 0.0, vSides.y);
            vec3 e2 = right * p.x + cross(e1, right) * p.y;
            vec3 normal = cross(e1, e2);
            mat2x3 plane = mat2x3(e1, e2);

            // Angles at which the path crosses the orbital plane, and at which it passes the star.
            vec2 way = normalize(vec2(-e2.y, e1.y));
            float psi1 = atan(way.y, way.x);
            // The path itself comes from the table: its state at both crossings and beside the star, and the way it leaves.
            float row = pathRow(rho);
            vec4 at1 = pathAt(row, psi1);
            vec4 at2 = pathAt(row, psi1 + PI);
            vec4 exit = pathLeaves(row);
            bool escaped = rho > 2.614;
            float psiOut = PI - atan(rho / CAMERA) + exit.x;
            vec2 leaving = vec2(cos(psiOut), sin(psiOut));

            vec3 col = vec3(0.0);
            if (escaped) {
                // The sky one pixel covers, away from the hole and around it.
                vec2 foot = max(abs(vec2(exit.y, leaving.y / rho)), 0.01 / CAMERA) * px;
                vec3 sky = vSky * (plane * leaving);
                vec3 radial = vSky * (plane * vec2(-leaving.y, leaving.x));
                vec3 across = cross(sky, radial);
                float river = exp(-square((sky.y - 0.05) / 0.21));
                float milk = 0.0;
                if (river > 0.003) {
                    // The river of stars. The exact footprint of a pixel on its map draws crisp arcs where a round one would smear.
                    // On the thin ring where the point behind the hole is seen, stars would dart round it: blur them there.
                    float ringed = 1.0 - smoothstep(0.0, 0.15, foot.y / px * CAMERA);
                    float blur = 1.0 + 4.0 * ringed;
                    vec3 out1 = radial * foot.x * blur;
                    vec3 round1 = across * foot.y * blur;
                    vec3 east = vec3(sky.z, 0.0, -sky.x) * 7.0 / TAU / max(1.0 - sky.y * sky.y, 0.01);
                    milk = textureGrad(uBake, vec2(atan(sky.x, sky.z) * 7.0 / TAU, sky.y * 1.1 + 0.3), vec2(dot(east, out1), out1.y * 1.1), vec2(dot(east, round1), round1.y * 1.1)).a;
                    milk *= river * (1.0 - 0.55 * ringed);
                    col = mix(uPrimary * 0.6, mix(uPrimary, vec3(1.0), 0.35), sat(milk * 1.3)) * milk * milk * 0.45;
                }
                // A few bright stars, and many faint ones that crowd in the river.
                vec3 size = abs(sky);
                float m = max(size.x, max(size.y, size.z));
                vec3 place;
                vec4 onFace;
                if (m == size.x) {
                    place = vec3(sky.yz, sky.x > 0.0 ? 1.0 : 2.0);
                    onFace = vec4(radial.yz, across.yz);
                } else if (m == size.y) {
                    place = vec3(sky.zx, sky.y > 0.0 ? 3.0 : 4.0);
                    onFace = vec4(radial.zx, across.zx);
                } else {
                    place = vec3(sky.xy, sky.z > 0.0 ? 5.0 : 6.0);
                    onFace = vec4(radial.xy, across.xy);
                }
                place.xy /= m;
                mat2 toPixel = mat2(onFace.x / foot.x, onFace.z / foot.y, onFace.y / foot.x, onFace.w / foot.y) * m;
                col += lensedStars(place, toPixel, foot, 17.0, 0.28);
                col += lensedStars(place, toPixel, foot, 61.0, 0.02 + 0.9 * milk) * 1.2;
                col = uBg * 0.3 + col * smoothstep(3.0, 5.0, rho);
            }
            // Photon ring: light that went round the hole at least once, piled up at the shadow's edge.
            if (abs(rho - 2.614) < 0.9) {
                float ringWidth = max(0.016, 0.7 * px);
                float ring = exp(-square((rho - 2.614) / ringWidth)) * 0.016 / ringWidth + 0.10 * exp(-abs(rho - 2.614) * 9.0);
                col += heatColor(1.3 - 0.8 * p.x) * ring * 1.6;
            }

            vec3 swing = vec3(1.0, 1.0 / sqrt(max(1.0 - normal.y * normal.y, 1e-4)), way.y * p.x * sqrt(1.0 - e1.y * e1.y) / e1.y) * way.y * px / rho;
            // The path crosses the orbital plane twice, half a turn apart.
            vec3 pos1;
            vec3 pos2;
            vec4 near;
            vec4 far;
            for (int i = 0; i < 2; i++) {
                vec3 pos;
                vec4 gas = gasAt(i == 0 ? at1 : at2, i == 0 ? way : -way, plane, swing, px, pos);
                if (i == 0) {
                    near = gas;
                    pos1 = pos;
                } else {
                    far = gas;
                    pos2 = pos;
                }
            }

            // The glow of the star reaches 6.4 from it. Bent light shows it elsewhere too, but only near the hole.
            vec3 starlight = vec3(0.0);
            if (abs(dot(star, normal)) < 6.4 && (rho < 9.0 || length(vPlace - vSpot.xy) < vSpot.z)) {
                // The straight piece of path that passes the star: at the star's own angle, or the way out if the
                // path never gets there, or its very start if that is nearer to a star on our side of the hole.
                vec2 starIn = star * plane;
                float psiS = atan(starIn.y, starIn.x);
                if (psiS < 0.0) psiS += TAU;
                vec2 passing = starIn / max(length(starIn), 1e-3);
                if (escaped && psiS > psiOut - 0.30) {
                    // The path never gets there. Take it shortly before it leaves.
                    psiS = psiOut - 0.30;
                    passing = vec2(leaving.x * 0.95534 + leaving.y * 0.29552, leaving.y * 0.95534 - leaving.x * 0.29552);
                }
                vec4 atS = pathAt(row, psiS);
                bool reaches = atS.x > 0.0 && atS.x < 1.0;
                vec2 line = touching(atS.xy, passing);
                if (starIn.x > 0.0 && starIn.y < 0.0) {
                    vec4 start = vec4(1.0 / CAMERA, 1.0 / rho, 0.0, -1.0 / (rho * rho));
                    float missStart = abs(1.0 - dot(starIn, start.xy)) * length(line);
                    if (!reaches || missStart < abs(1.0 - dot(starIn, line)) * length(start.xy)) {
                        atS = start;
                        passing = vec2(1.0, 0.0);
                        line = start.xy;
                        reaches = true;
                    }
                }
                vec2 miss = (1.0 - dot(starIn, line)) * line / dot(line, line);
                // The star's second image, beside the photon ring, is squeezed thinner than a pixel: draw it wider
                // and dimmer.
                float squeeze = abs(dot(starIn + miss, touching(atS.zw, passing))) / length(line) * px;
                float thin = max(squeeze * 0.8, 1.0);
                vec3 off = plane * miss / thin - normal * dot(star, normal);
                if (reaches && dot(off, off) < 6.4 * 6.4) {
                    vec3 dir = normalize(plane * vec2(-line.y, line.x));
                    vec3 spill;
                    vec4 body = tornStar(off, dir, max(squeeze, ORBIT * px / CAMERA), spill) / thin;
                    // Which gas lies behind the star: weights instead of sorting, so the glow never shows a seam.
                    vec2 behind = vec2(dot(pos1 - star - off, dir), dot(pos2 - star - off, dir));
                    vec2 clear = mix(1.0 - vec2(near.a, far.a), vec2(1.0), smoothstep(vec2(-1.0), vec2(1.0), behind));
                    near *= 1.0 - body.a * step(0.0, behind.x);
                    far *= 1.0 - body.a * step(0.0, behind.y);
                    col *= 1.0 - body.a;
                    starlight = (body.rgb + spill / thin) * clear.x * clear.y;
                }
            }
            col = over(near, over(far, vec4(col, 1.0))).rgb + starlight;

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Rosen Bridge
     * A wormhole with another galaxy burning inside. Light outside is bent as an Ellis wormhole would
     * bend it, only more gently; light that enters comes out under a foreign sky. Its endless images
     * pile up at the rim, where every texture read knows its exact footprint. About once a minute a
     * bright star passes right behind the ball and its light closes into a ring.
     */
    val ROSEN_BRIDGE_VERT = AetherShaders.vertex("""
        const float FOCAL = 1.4524;

        out vec2 vPlace;            // place on screen, counted from the ball's centre
        flat out mat3 vOurs;        // our own sky as the camera sees it. Columns: right, up, forward.
        flat out mat3 vTheirs;      // the same for the sky at the other end
        flat out vec3 vMouth;       // where we look out of the wormhole. Unit: the galaxy's radius.
        flat out vec4 vTurns;       // cosine and sine of the galaxy's turn and of the drift of the sky behind it

        mat2 rot2(float a) {
            return mat2(cos(a), -sin(a), sin(a), cos(a));
        }

        mat3 lookAlong(vec3 dir, vec3 up) {
            vec3 r = normalize(cross(dir, up));
            return mat3(r, cross(r, dir), dir);
        }

        // Rolls the camera about its line of sight.
        mat3 rolled(mat3 view, float a) {
            return mat3(cos(a) * view[0] - sin(a) * view[1], sin(a) * view[0] + cos(a) * view[1], view[2]);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float tall = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vec2 lean = uParallax * 0.03;
            vPlace = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / max(uZoom, 0.35) - vec2(0.0, 0.07 * tall) + lean;

            float yaw = uTime * 0.024;
            mat3 view = lookAlong(vec3(sin(yaw), 0.0, cos(yaw)), vec3(0.0, 1.0, 0.0));
            // Our stars are far behind the ball, so tilting the phone moves them only a third as much.
            vec3 shift = view * vec3(rot2(-0.42) * lean, 0.0);
            view = lookAlong(normalize(view[2] - shift * 0.67 / FOCAL), vec3(0.0, 1.0, 0.0));
            vOurs = rolled(view, -0.42);

            // The far mouth rises and sinks above the galaxy, so its disk opens and closes under us. That takes
            // 112 s and a turn of the galaxy 70 s, so the same view does not come back turn after turn.
            float height = 0.52 + 0.15 * sin(uTime * 0.056);
            vMouth = 1.50 * vec3(0.0, -cos(height), sin(height));
            view = lookAlong(normalize(vec3(0.0, -0.13, 0.0) - vMouth), vec3(0.0, 0.0, 1.0));
            shift = view * vec3(rot2(0.42) * uParallax, 0.0);
            vMouth += shift * 0.16;
            view = lookAlong(normalize(view[2] + shift * 0.08), vec3(0.0, 0.0, 1.0));
            vTheirs = rolled(view, 0.42);
            vTurns = vec4(cos(uTime * 0.090), sin(uTime * 0.090), cos(uTime * 0.052), sin(uTime * 0.052));
        }
    """)

    val ROSEN_BRIDGE_FRAG = composeWithMap("""
        in vec2 vPlace;
        flat in mat3 vOurs;
        flat in mat3 vTheirs;
        flat in vec3 vMouth;
        flat in vec4 vTurns;

        // A wormhole: a ball of bent space. Around it our own sky is bent into rings; inside it lies the sky at
        // the other end, where a spiral galaxy turns below the far mouth.
        const float DIST = 4.0;         // camera distance in throat radii
        const float BALL = 0.375;       // radius of the ball on screen
        const float FOCAL = 1.4524;     // follows from it: BALL * sqrt(DIST * DIST - 1)
        const float CENTRE_VIEW = 0.90; // radians of far sky per ball radius near the centre
        const float RIM_PILEUP = 1.45;  // how strongly images of the far sky crowd at the rim
        const float BENDING = 0.23;     // how strongly our own sky is bent (1 = Ellis wormhole)
        const float FAR_LIGHT = 1.25;   // how brightly the far sky shines through

        // A line of sight after the lens, with exact derivatives, so nothing blurs or shimmers.
        struct Ray {
            vec3 dir;
            vec3 away;      // where dir moves when the pixel moves away from the ball's centre (unit)
            vec3 around;    // where dir moves when the pixel moves around it (unit)
            float fpAway;   // how far it moves per pixel, in radians
            float fpAround;
        };

        // A point on a plane and how it moves per pixel.
        struct Hit {
            vec2 at;
            vec2 dx;
            vec2 dy;
        };

        // Complete elliptic integrals K and E, by the polynomials of Hastings. They are right to one part in ten million.
        vec2 ellipticKE(float k) {
            float m = max(1.0 - k * k, 1e-6);
            vec4 powers = vec4(m, m * m, m * m * m, m * m * m * m);
            float depth = -log(m);
            return vec2(1.38629436 + dot(powers, vec4(0.09666344, 0.03590092, 0.03742564, 0.01451196))
                    + depth * (0.5 + dot(powers, vec4(0.12498594, 0.06880249, 0.03328355, 0.00441787))),
                1.0 + dot(powers, vec4(0.44325141, 0.06260601, 0.04757384, 0.01736506))
                    + depth * dot(powers, vec4(0.24998368, 0.09200180, 0.04069698, 0.00526450)));
        }

        // q = pixel position from the ball's centre, phi = angle by which its line of sight leaves the view axis.
        Ray leave(vec2 q, float phi, float dphi, mat3 view, float px) {
            float rho = max(length(q), 1e-4);
            vec2 n = q / rho;
            vec3 side = view * vec3(n, 0.0);
            float c = cos(phi);
            float s = sin(phi);
            return Ray(c * view[2] + s * side, c * side - s * view[2], view * vec3(-n.y, n.x, 0.0), dphi * px, s / rho * px);
        }

        // The same colour, more saturated: tone mapping washes bright light out.
        vec3 deepen(vec3 c, float amount) {
            return mix(c, c * c / max(max(c.r, max(c.g, c.b)), 0.1), amount);
        }

        // Where a line of sight meets a cube round us: the place on that face, a number for the face, and what turns a
        // step on the face into radians, x along the direction the lens squeezes and y along the one it stretches.
        struct Patch {
            vec2 uv;
            float face;
            mat2 toSky;
        };

        Patch cubePatch(Ray ray) {
            vec3 d = ray.dir;
            vec3 u = ray.away;
            vec3 v = ray.around;
            vec3 a = abs(d);
            float face = 5.0;
            if (a.x > a.y && a.x > a.z) {
                d = d.yzx;
                u = u.yzx;
                v = v.yzx;
                face = 1.0;
            } else if (a.y > a.z) {
                d = d.zxy;
                u = u.zxy;
                v = v.zxy;
                face = 3.0;
            }
            vec2 uv = d.xy / d.z;
            vec2 eu = (u.xy - uv * u.z) / d.z;
            vec2 ev = (v.xy - uv * v.z) / d.z;
            return Patch(uv, (face + step(0.0, d.z)) * 17.3, mat2(ev.y, -eu.y, -ev.x, eu.x) / (eu.x * ev.y - eu.y * ev.x));
        }

        // One star per cell of a cube face. Stars have a true angular size, so the lens squeezes them toward the rim
        // and draws them out around it. They never get thinner than a pixel: they get fainter instead.
        vec3 lensedStars(Ray ray, Patch on, float density, float seed, float threshold, float size) {
            float crowd = 1.0 - smoothstep(0.05, 0.22, abs(ray.fpAway) * density);
            if (crowd <= 0.0) return vec3(0.0);
            vec2 q = on.uv * density + 64.0;
            vec2 cell = floor(q);
            vec2 id = cell + seed + on.face;
            float n = hash21(id);
            if (n < threshold) return vec3(0.0);
            vec2 gv = q - cell - 0.5;
            // Stars of the dense layers may stray further from the middle of their cell, or they would stand in
            // rows; those of the sparse layers need the room for their halo.
            float stray = min(0.50 + 0.01 * density, 0.78);
            vec2 off = (gv - (vec2(hash21(id + 5.7), hash21(id + 13.3)) - 0.5) * stray) / density;
            vec2 at = on.toSky * off;

            float mag = (n - threshold) / (1.0 - threshold);
            float s = size * (0.50 + 0.30 * mag * mag);
            float thin = 0.9 * abs(ray.fpAway);
            vec2 w = max(vec2(s), vec2(thin, max(0.9 * abs(ray.fpAround), 1.2 * thin)));
            float r = length(at / w);
            // A small hot core in a soft halo: a wide flat disc would look like a dot, not like a star.
            float halo = 0.12 * mag * exp(-r * 0.7) + 0.14 * mag * mag * mag * exp(-r * 0.22);
            halo *= 1.0 - smoothstep(0.2, 0.5, max(abs(gv.x), abs(gv.y)));
            float light = exp(-r * r * 1.4) * (0.40 + 3.4 * mag * mag) + halo;
            float twinkle = 0.80 + 0.20 * sin(uTime * (0.9 + 1.9 * fract(n * 23.0)) + n * 51.0);
            return starTint(fract(n * 37.0)) * (light * s * s / (w.x * w.y) * twinkle * crowd);
        }

        // Reads the galaxy map at a point given in galaxy radii, undoing the map's core-heavy layout.
        vec4 galaxyMap(Hit h) {
            float R = max(length(h.at), 1e-4);
            float k = 1.8 / (R + 0.8) / 2.1;
            vec2 pull = h.at / (R * (R + 0.8));
            return textureGrad(uBake, h.at * k + 0.5, k * (h.dx - pull * dot(h.at, h.dx)), k * (h.dy - pull * dot(h.at, h.dy)));
        }

        // Where a line of sight crosses the galaxy at some height, in coordinates that turn with it.
        Hit diskHit(vec3 mouth, Ray ray, float height, mat2 spin) {
            float s = (height - mouth.z) / ray.dir.z;
            vec2 slope = ray.dir.xy / ray.dir.z;
            return Hit(spin * (mouth.xy + ray.dir.xy * s),
                spin * (ray.away.xy - slope * ray.away.z) * s * ray.fpAway,
                spin * (ray.around.xy - slope * ray.around.z) * s * ray.fpAround);
        }

        // Single stars of the disk, one pixel wide: finer than the map can hold.
        float diskStars(Hit h, float density) {
            float crowd = 1.0 - smoothstep(0.12, 0.35, max(length(h.dx), length(h.dy)) * density);
            if (crowd <= 0.0) return 0.0;
            vec2 q = h.at * density;
            vec2 cell = floor(q);
            vec2 off = (q - cell - 0.5 - (vec2(hash21(cell + 5.7), hash21(cell + 13.3)) - 0.5) * 0.7) / density;
            vec2 pixels = vec2(off.x * h.dy.y - off.y * h.dy.x, h.dx.x * off.y - h.dx.y * off.x) / (h.dx.x * h.dy.y - h.dx.y * h.dy.x);
            float n4 = square(square(hash21(cell + 71.0)));
            return exp(-dot(pixels, pixels) * 1.1) * n4 * n4 * crowd;
        }

        // Star clouds all around our sky: the map's arms, unrolled three times. frame[2] = pole of the band.
        vec3 milkyBand(Ray ray) {
            const mat3 frame = mat3(0.992877, -0.119145, 0.000000, -0.008261, -0.068840, 0.997593, 0.118858, 0.990487, 0.069334);
            vec3 d = ray.dir * frame;
            if (abs(d.z) > 0.5) return vec3(0.0);
            vec3 u = ray.away * frame * ray.fpAway;
            vec3 v = ray.around * frame * ray.fpAround;
            // Cubing a complex number triples its angle without atan and its seam.
            float flat2 = dot(d.xy, d.xy);
            vec2 c = d.xy / sqrt(flat2);
            vec2 c2 = vec2(c.x * c.x - c.y * c.y, 2.0 * c.x * c.y);
            vec2 at = vec2(c2.x * c.x - c2.y * c.y, c2.x * c.y + c2.y * c.x) * 0.52 * exp(3.0 * d.z);
            vec2 side = vec2(-at.y, at.x) / flat2;
            vec4 m = galaxyMap(Hit(at, 3.0 * (at * u.z + side * (d.x * u.y - d.y * u.x)), 3.0 * (at * v.z + side * (d.x * v.y - d.y * v.x))));
            vec3 tint = mix(deepen(uPrimary, 0.3), mix(uAccent, vec3(1.0), 0.3), smoothstep(0.15, 0.75, m.r) * 0.7);
            vec3 light = tint * (0.16 + 1.9 * m.r) + deepen(uSecondary, 0.5) * m.b;
            float band = exp(-d.z * d.z * 36.0) * (1.0 - smoothstep(0.38, 0.5, abs(d.z)));
            return light * band * exp(-m.g * 2.4 * vec3(0.8, 1.0, 1.25));
        }

        // Faint wisps across the rest of our sky. The gas sheet is wrapped twice around the axis we turn about,
        // so it has no seam, and the points where it is squeezed lie above and below the picture.
        float skyDust(Ray ray) {
            vec3 d = ray.dir;
            float flat2 = max(dot(d.xz, d.xz), 1e-3);
            float wrap = 2.0 / TAU;
            vec2 st = vec2(atan(d.x, abs(d.z) < 1e-5 ? 1e-5 : d.z), d.y) * wrap;
            vec2 dx = vec2((d.z * ray.away.x - d.x * ray.away.z) / flat2, ray.away.y) * wrap * ray.fpAway;
            vec2 dy = vec2((d.z * ray.around.x - d.x * ray.around.z) / flat2, ray.around.y) * wrap * ray.fpAround;
            float broad = textureGrad(uBake, st + vec2(0.35, 0.33), dx, dy).a;
            return broad * (0.25 + textureGrad(uBake, st * 3.0 + vec2(0.13, 0.42), dx * 3.0, dy * 3.0).a);
        }

        // Four bright suns lie on the circle that turns past behind the ball. About once a minute one of them
        // stands exactly behind it: its light opens into two arcs, closes into a ring and parts again.
        vec3 brightSuns(Ray ray) {
            vec3 d = ray.dir;
            if (abs(d.y) > 0.30) return vec3(0.0);
            float quarter = TAU / 4.0;
            // The 0.21 makes the first one meet the ball at 24 s.
            float lon = atan(-d.x, abs(d.z) < 1e-5 ? 1e-5 : -d.z) + 0.21;
            float k = floor(lon / quarter);
            float centre = (k + 0.5 + 0.06 * sin(k * 2.4)) * quarter;
            // They pass a hair above or below the exact line, so the brightest part runs round the ring.
            float miss = 0.0055 * (1.0 - 2.0 * mod(k, 2.0));
            vec2 off = vec2((lon - centre) * length(d.xz), d.y - miss);
            float r = length(off);
            // Core, glow and halo: never narrower than a pixel, or their squeezed images at the rim break into dots.
            vec3 size = vec3(0.0040, 0.010, 0.045);
            vec3 w = max(size, vec3(0.7 * abs(ray.fpAway)));
            vec3 light = vec3(7.0, 0.75, 0.10) * vec3(exp(-r * r / (w.x * w.x)), exp(-r / w.y), exp(-r / w.z));
            return mix(vec3(1.0), uAccent, 0.35) * dot(light, size * size / (w * w));
        }

        vec3 nearSky(Ray ray, float phi, float screenY) {
            vec3 clouds = milkyBand(ray);
            // Between ring and rim lies the same sky again, mirrored and squeezed.
            clouds *= mix(1.0, 0.45, smoothstep(PI, 1.4 * PI, phi));
            // Darker behind the clock of the lock screen.
            clouds *= mix(1.0, 0.55, smoothstep(0.45, 0.65, screenY));
            Patch on = cubePatch(ray);
            vec3 col = uBg * 0.35 + deepen(uPrimary, 0.35) * 0.16 * skyDust(ray);
            if (max(clouds.r, max(clouds.g, clouds.b)) > 0.004) {
                vec3 grain = lensedStars(ray, on, 140.0, 41.0, 0.2, 0.0005) * 1.9 + lensedStars(ray, on, 70.0, 13.0, 0.3, 0.0007) * 2.4;
                grain += lensedStars(ray, on, 26.0, 23.0, 0.2, 0.0011) * 4.8;
                col += clouds * (0.55 + grain);
            }
            col += brightSuns(ray);
            // Few bright stars, many faint ones.
            col += lensedStars(ray, on, 5.0, 5.0, 0.72, 0.0020) * 1.6;
            col += lensedStars(ray, on, 14.0, 7.0, 0.72, 0.0016) * 0.80;
            col += lensedStars(ray, on, 42.0, 11.0, 0.70, 0.0011) * 0.40;
            return col;
        }

        // Glowing gas on one half of the far sky: side = 1 above the galaxy's plane, -1 below it.
        // x = brightness, y = colour.
        vec2 gasSheet(Ray ray, float side) {
            float shrink = 1.0 / (1.0 + side * ray.dir.z);
            vec2 st = ray.dir.xy * shrink * 0.40;
            vec2 dx = (ray.away.xy * 0.40 - st * side * ray.away.z) * shrink * ray.fpAway;
            vec2 dy = (ray.around.xy * 0.40 - st * side * ray.around.z) * shrink * ray.fpAround;
            // Each half has its own part of the map, or opposite points of the sky would look the same.
            vec2 part = side > 0.0 ? vec2(0.5) : vec2(0.0);
            vec2 at = st + vec2(0.27, 0.61) + part;
            float lod = 0.25 * log2(dot(dx, dx) * dot(dy, dy) * 3.6e17 + 1.0);
            float soft = textureLod(uBake, at, lod).a;
            float broad = textureGrad(uBake, at, dx, dy).a;
            const mat2 turn = mat2(2.065074, -1.739388, 1.739388, 2.065074);
            float fine = textureGrad(uBake, turn * st + vec2(0.13, 0.42) + part, turn * dx, turn * dy).a;
            float hue = textureLod(uBake, st * 0.6 + vec2(0.71, 0.18) + part, lod).a;
            return vec2(0.30 * soft + broad * (0.40 + 0.90 * fine), hue);
        }

        // Glowing gas all over the far sky fills the ball with light up to its rim. Two sheets of it melt
        // into each other at the galaxy's plane, so there is no seam and no point where it is squeezed.
        vec3 farGas(Ray ray) {
            float above = smoothstep(-0.25, 0.25, ray.dir.z);
            vec2 sheet = vec2(0.0);
            if (above > 0.0) sheet += above * gasSheet(ray, 1.0);
            if (above < 1.0) sheet += (1.0 - above) * gasSheet(ray, -1.0);
            float gas = sheet.x;
            vec3 cold = deepen(mix(uPrimary, uSecondary, 0.12), 0.50);
            vec3 rose = deepen(mix(uSecondary, uPrimary, 0.12), 0.45);
            vec3 tint = mix(cold, rose, smoothstep(0.20, 0.52, sheet.y));
            tint = mix(tint, mix(uSecondary, uAccent, 0.85), smoothstep(0.50, 1.20, gas) * 0.8);
            return tint * (0.020 + 0.72 * gas + 0.95 * gas * gas);
        }

        Ray turned(Ray ray, mat2 turn) {
            ray.dir.xy = turn * ray.dir.xy;
            ray.away.xy = turn * ray.away.xy;
            ray.around.xy = turn * ray.around.xy;
            return ray;
        }

        // The sky at the other end. mouth = where we look out of the wormhole. Unit: the galaxy's radius.
        // spin turns the galaxy, drift the sky behind it.
        vec3 farSky(Ray ray, vec3 mouth, mat2 spin, mat2 drift, float shell, float ghost) {
            vec3 warm = deepen(uAccent, 0.55);
            vec3 blue = deepen(uPrimary, 0.55);
            Ray sky = turned(ray, drift);
            Patch on = cubePatch(sky);
            vec3 col = uBg * 0.6 + farGas(sky) * shell;
            col += lensedStars(sky, on, 7.0, 53.0, 0.77, 0.0050) + lensedStars(sky, on, 13.0, 3.0, 0.74, 0.0030);
            col += lensedStars(sky, on, 29.0, 31.0, 0.71, 0.0017) * 0.8;

            // The disk: starlight in the middle plane, dust and newborn stars a little above it.
            vec3 clear = vec3(1.0);
            if (ray.dir.z < -0.02) {
                Hit h = diskHit(mouth, ray, 0.0, spin);
                vec4 low = galaxyMap(h);
                vec4 high = galaxyMap(diskHit(mouth, ray, 0.02, spin));
                float R = length(h.at);
                float inside = 1.0 - smoothstep(1.02, 1.11, R);
                float grain = 0.85 + 5.0 * (diskStars(h, 60.0) + diskStars(h, 140.0));
                float young = low.r * inside * smoothstep(0.02, 0.25, R) * (0.9 + 0.9 * low.r) * (0.9 + 2.2 * exp(-R * 3.0));
                vec3 disk = mix(blue, vec3(1.0), 0.45 * low.r * low.r) * young * grain * 1.55;
                disk += warm * (1.8 * exp(-R * 10.0) + 0.12 * exp(-R * 3.2)) * (0.7 + 0.6 * low.r);
                clear = exp(-high.g * inside * 1.9 * vec3(0.7, 1.0, 1.35));
                // Images that went around the throat are fainter, or the galaxy would draw a hard gold line.
                float path = min(-1.0 / ray.dir.z, 1.6) * 0.8 * ghost;
                // Little of the sky behind shines through the inner disk.
                col = col * clear * exp(-1.4 * low.r * inside) * mix(0.08, 1.0, smoothstep(0.25, 0.95, R)) + disk * path * clear;
                col += deepen(uSecondary, 0.6) * 1.8 * high.b * inside * path * mix(clear, vec3(1.0), 0.4);
            }

            // The bulge: a flattened ball of old stars. A third of it lies in front of the dust.
            vec3 squash = vec3(1.0, 1.0, 1.7);
            vec3 o = mouth * squash;
            vec3 d = ray.dir * squash;
            float nearest = -dot(o, d) / length(d);
            float miss2 = max(dot(o, o) - nearest * nearest, 0.0) + square(max(abs(ray.fpAway), abs(ray.fpAround)) * length(mouth));
            float bulge = 0.0034 / (miss2 + 0.0003) + 0.45 * exp(-sqrt(miss2) * 14.0) + 0.0050 / (miss2 + 0.03);
            return col + warm * bulge * ghost * smoothstep(0.0, 0.1, nearest) * mix(clear, vec3(1.0), 0.35);
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            float px = pixelSize();
            vec2 q = vPlace;

            float rho = max(length(q), 1e-4);
            float alpha = atan(rho, FOCAL);
            float inv = 1.0 / (rho * rho + FOCAL * FOCAL);
            float b = DIST * rho * sqrt(inv);   // how far the line of sight would miss the centre, in throat radii
            float db = DIST * FOCAL * FOCAL * inv * sqrt(inv);
            float dalpha = FOCAL * inv;

            vec3 col = vec3(0.0);
            float blur = 0.0;
            // At the very rim every pixel holds whole skies: only their average is left.
            vec3 average = mix(uAccent, uPrimary, 0.5) * 0.035;
            if (b < 1.0) {
                mat2 spin = mat2(vTurns.x, -vTurns.y, vTurns.y, vTurns.x);
                mat2 drift = mat2(vTurns.z, -vTurns.w, vTurns.w, vTurns.z);
                // Images crowd toward the rim: take more samples per pixel there.
                int samples = b > 0.90 ? 3 : (b > 0.76 ? 2 : 1);
                float share = 1.0 / float(samples);
                for (int i = 0; i < 3; i++) {
                    if (i >= samples) break;
                    float x = min(b + ((float(i) + 0.5) * share - 0.5) * db * px, 0.9999);
                    float x7 = square(x * x) * x * x * x;
                    float open = 1.0 - x7 * x;
                    float phi = x * CENTRE_VIEW - log(open) * RIM_PILEUP - alpha;
                    float dphi = (CENTRE_VIEW + 8.0 * RIM_PILEUP * x7 / open) * db - dalpha;
                    Ray ray = leave(q, phi, dphi, vTheirs, px);
                    ray.fpAway *= share;
                    blur = ray.fpAway;
                    // The gas gathers in a bright shell: that makes a ball of the disk on the screen.
                    float shell = 0.42 + 1.9 * square(smoothstep(0.45, 1.0, x));
                    float ghost = 1.0 - 0.75 * smoothstep(PI, 1.4 * PI, phi);
                    col += farSky(ray, vMouth, spin, drift, shell, ghost) * FAR_LIGHT * share;
                }
                // The rim takes the colour of the sky it winds up, so light travels round it as that sky turns.
                if (blur > 0.10) {
                    vec3 glow = 2.3 * FAR_LIGHT * farGas(turned(leave(q, 0.55 * PI, 0.25 / px, vTheirs, px), drift));
                    average = mix(glow, average, smoothstep(BALL - 1.5 * px, BALL, rho));
                }
            } else {
                float k = min(1.0 / b, 0.99999);
                vec2 ke = ellipticKE(k);
                float phi = PI + (2.0 * ke.x - PI) * BENDING - alpha;
                float dphi = -2.0 * k * (ke.y / (1.0 - k * k) - ke.x) * BENDING * db - dalpha;
                Ray ray = leave(q, phi, dphi, vOurs, px);
                blur = -ray.fpAway;
                col = nearSky(ray, phi, pBase.y);
            }
            col = mix(col, average, smoothstep(0.10, 0.6, blur));
            // The far sky is bright, so some of its light spills over the rim.
            col += deepen(mix(uPrimary, uSecondary, 0.5), 0.4) * 0.10 * exp(-abs(rho - BALL) * 60.0);

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    // What the wind and the picture of Jovian Eye both need to know.
    private val JOVIAN_WINDS = """
        // World frame: planet radius 1, centre at the origin. +Z points at the storm, X runs along the bands.
        // Places on the ground are longitude and latitude in radians.
        // Half axes of the storm, map tiles per radian (and how much finer the small clouds are), width of a belt and zone.
        const vec2 STORM = vec2(0.138, 0.104);
        const vec2 TILE = vec2(3.40, 5.30);
        const float FINE = 2.6;
        const float JETS = 0.25;
        const float JET_SPEED = 0.012;

        // Seconds until a copy of the clouds is redrawn.
        const float LIFE = 13.0;
        const float FINE_LIFE = 7.0;
        const float STORM_LIFE = 30.0;

        // Slow waves on the jets: wave numbers along and across the bands, drift, phase and strength.
        const vec4 WAVE_X = vec4(17.0, 31.0, -25.0, 58.0);
        const vec4 WAVE_Y = vec4(9.0, -16.0, -29.0, 23.0);
        const vec4 WAVE_T = vec4(0.050, -0.071, 0.061, 0.113);
        const vec4 WAVE_P = vec4(0.4, 2.1, 4.4, 1.0);
        const vec4 WAVE_A = vec4(0.00013, 0.00012, 0.00012, 0.00006);

        // A string of small white storms rides on the jet south of the great one, as on the real Jupiter.
        // Returns the place in the nearest one (its edge is a circle of radius 1), its height in radians and its number.
        vec4 smallStorm(vec2 g) {
            float x = g.x / 0.165 + uTime * 0.052;
            float id = floor(x);
            vec3 h = hash33(vec3(id, 5.0, 2.0));
            vec2 size = mix(0.009, 0.020, h.x) * vec2(1.35, 1.0);
            vec2 q = vec2((x - id - 0.4 - 0.2 * h.y) * 0.165, g.y + 0.19 + 0.016 * h.z) / size;
            return vec4(q, size.y, id);
        }

        // The bands part around the storms like a stream around stones.
        vec2 partAround(vec2 g, vec4 small) {
            vec2 q = g / STORM;
            float r2 = dot(small.xy, small.xy);
            float aside = square(max(1.0 - 0.2 * r2, 0.0)) / max(r2, 1.0);
            return vec2(g.x, g.y * (1.0 - 1.0 / max(dot(q, q), 1.0)) - small.y * small.z * aside);
        }

        // Longitude and latitude where a line of sight meets the planet, with its distance.
        // Rays that miss it use their lowest point, so everything stays smooth across the limb. For rays that point
        // away from the planet that is the camera itself. b is the way to that lowest point.
        vec3 groundAt(vec3 ro, vec3 rd, float b, out vec3 n) {
            float hit = -b - sqrt(max(b * b - dot(ro, ro) + 1.0, 0.0));
            n = normalize(ro + rd * hit);
            return vec3(atan(n.x, n.z), asin(clamp(n.y, -1.0, 1.0)), hit);
        }

        // The eddies stay away from the storms, great and small.
        float eddies(vec2 g, vec4 small) {
            return smoothstep(1.0, 1.9, length(g / STORM)) * smoothstep(0.2, 2.6, length(small.xy));
        }

        // How fast the alternating jets carry the clouds along the bands.
        float jetAt(float lat) {
            return JET_SPEED * (0.85 + 0.15 * sin(lat * 9.0 + 1.0)) * sin(lat * TAU / JETS);
        }
    """.trimIndent()

    private fun composeJovian(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + HELPERS + "\nuniform highp sampler2D uBake;\n" + JOVIAN_WINDS + "\n" + body.trimIndent()

    /**
     * Jovian Eye
     * A low pass over a gas giant and its great storm. The wind is a closed formula, so every cloud is
     * traced back to where it came from, and two generations of clouds hand over to each other by
     * height instead of fading. White storms ride the jet stream and the bands part around them,
     * lightning glows in the night clouds, and a moon crosses the sky while its shadow slides over the
     * great storm.
     */
    val JOVIAN_EYE_VERT = AetherShaders.vertex("""
        const float FOCAL = 1.5;

        out vec3 vRay;               // line of sight, not normalised
        flat out vec3 vEye;          // the camera
        flat out vec4 vMoon;         // w: its radius
        flat out vec4 vShadow;       // where the moon's shadow falls. w: which moon it is

        vec3 directionTo(float lon, float lat) {
            return vec3(cos(lat) * sin(lon), sin(lat), cos(lat) * cos(lon));
        }

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float zoom = max(uZoom, 0.35);

            // The camera hangs south of the storm and looks north across it. It sways a little, always facing the storm.
            float altitude = 0.36 + 0.012 * sin(uTime * 0.037);
            float south = 0.27 - uParallax.y * 0.03 + 0.008 * sin(uTime * 0.029 + 1.0);
            float heading = 0.10 + uParallax.x * 0.07 + 0.035 * sin(uTime * 0.047);
            vEye = (1.0 + altitude) * vec3(sin(heading) * sin(south), -cos(heading) * sin(south), cos(south));
            vec3 look = normalize(vec3(0.0, 0.0, 1.0) - vEye);
            vec3 right = normalize(cross(look, vEye));
            float tall = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vec2 p = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / zoom - vec2(0.0, mix(-0.10, 0.05, tall));
            vec2 uv = mat2(0.98006658, 0.19866933, -0.19866933, 0.98006658) * p;
            vRay = look * FOCAL + right * uv.x + cross(right, look) * uv.y;

            // The moon crosses from right to left, and its shadow runs ahead over the clouds. Each pass brings another moon
            // and begins and ends out of sight.
            float halfWidth = (0.5 * uResolution.x / shortEdge + abs(uOffset.x)) / zoom;
            vec2 path = vec2(0.32, -0.46) + vec2(0.9, -0.9) * max(halfWidth - 0.5, 0.0);
            float along = (path.x - 0.0746 + uTime * 0.0058) / (path.x - path.y);
            float id = floor(along);
            float lon = mix(path.x, path.y, along - id);
            vMoon = vec4(1.045 * directionTo(lon, 0.375), 0.026 - 0.006 * hash11(id + 0.3));
            vShadow = vec4(directionTo(lon - 0.05, mix(-0.15, 0.03, fract(id * 0.618 + 0.14))), id);
        }
    """)

    // The way the eddies push a cloud on top of the steady jets, followed back in time: xy after half a cloud's
    // life, zw after all of it. It is so smooth that a coarse picture is enough.
    internal val JOVIAN_EYE_SOFT = SoftLayer(3, composeJovian("""
        in vec3 vRay;
        flat in vec3 vEye;

        void main() {
            vec3 rd = normalize(vRay);
            vec3 n;
            vec2 start = groundAt(vEye, rd, min(dot(vEye, rd), 0.0), n).xy;
            vec4 small = smallStorm(start);
            float waves = eddies(start, small);
            start = partAround(start, small);

            // Alternating jets carry the clouds, and slow waves bend the jets and break them into eddies. Moving x first
            // and then y keeps the eddies closed.
            const float DT = LIFE / 6.0;
            vec2 g = start;
            vec2 halfway = vec2(0.0);
            float t = uTime;
            for (int i = 0; i < 6; i++) {
                vec4 strength = WAVE_A * waves * (0.80 - 0.45 * cos(g.y * TAU / JETS));
                vec4 phase = g.y * WAVE_Y + t * WAVE_T + WAVE_P;
                g.x += (jetAt(g.y) + dot(sin(g.x * WAVE_X + phase) * strength, WAVE_Y)) * DT;
                g.y -= dot(sin(g.x * WAVE_X + phase) * strength, WAVE_X) * DT;
                t -= DT;
                if (i == 2) halfway = g;
            }
            vec2 jet = vec2(jetAt(start.y) * LIFE, 0.0);
            fragColor = vec4(halfway - start - 0.5 * jet, g - start - jet);
        }
    """))

    val JOVIAN_EYE_FRAG = composeJovian("""
        uniform mediump sampler2D uSoft;
        in vec3 vRay;
        flat in vec3 vEye;
        flat in vec4 vMoon;
        flat in vec4 vShadow;

        const vec3 SUN = vec3(0.655, 0.730, 0.195);
        const float FOCAL = 1.5;
        // Where the clouds came from: a smooth curve that starts out with today's wind and passes through both places
        // the soft layer knows.
        struct Wind {
            vec2 start;
            vec2 jet;
            vec2 c1;
            vec2 c2;
            vec2 c3;
        };

        vec2 cloudOrigin(Wind w, float seconds) {
            float s = seconds / LIFE;
            return w.start + s * (w.jet + w.c1 + s * (w.c2 + s * w.c3));
        }

        // Place on the storm map. The core turns as one piece; further out the arms wind up as they age from 0 to 1.
        vec2 stormPlace(vec2 g, float age) {
            vec2 q = g / STORM;
            float r = length(q);
            float winding = 0.6 * smoothstep(0.15, 0.85, r) / (1.0 + 2.4 * square(max(r - 0.9, 0.0)));
            return rot2(0.060 * uTime + winding * (age - 0.5)) * q / 3.2 + 0.5;
        }

        // A place on the map, how it changes from pixel to pixel, and a small step from it towards the sun.
        struct Place {
            vec2 at;
            vec2 dx;
            vec2 dy;
            vec2 sunward;
        };

        // sunPixels is that step on the screen, in pixels.
        Place place(vec2 at, vec2 sunPixels) {
            vec2 dx = dFdx(at);
            vec2 dy = dFdy(at);
            return Place(at, dx, dy, dx * sunPixels.x + dy * sunPixels.y);
        }

        // The same for the small clouds, with an equal footprint in all directions: they need no sharper filter.
        Place finePlace(vec2 at, vec2 sunPixels) {
            Place p = place(at, sunPixels);
            float across = max(sqrt(length(p.dx) * length(p.dy)), 0.4 * max(length(p.dx), length(p.dy)));
            return Place(at, vec2(across, 0.0), vec2(0.0, across), p.sunward);
        }

        // The same for a place that small eddies have pushed aside. The step towards the sun leaves them out: taken from
        // neighbouring pixels it would turn their smallest wrinkles into blocks.
        Place pushedPlace(vec2 at, vec2 push, vec2 sunPixels) {
            Place p = place(at, sunPixels);
            return Place(at + push, dFdx(at + push), dFdy(at + push), p.sunward);
        }

        // What the map shows there: crisp, softened, and its slope, positive where the cloud tops face the sun.
        // gain makes up for the contrast that blending costs.
        struct Clouds {
            vec4 crisp;
            vec4 soft;
            vec4 slope;
            float gain;
        };

        // The surroundings a step nearer to the sun, softened over three pixels, which needs no sharp filter.
        vec4 readAhead(Place p) {
            float lod = 0.25 * log2(dot(p.dx, p.dx) * dot(p.dy, p.dy) + 1e-18) + log2(3.0 * 1024.0);
            return textureLod(uBake, p.at + p.sunward * 1.3 / (1.0 + 12.0 * length(p.sunward)), lod);
        }

        // Higher here than there means this slope faces the sun. That difference also sharpens the picture, like those
        // of a space probe.
        Clouds compare(vec4 here, vec4 ahead, vec4 soft, float gain) {
            vec4 slope = here - ahead;
            return Clouds(here + slope * 0.4, soft, slope * 1.1, gain);
        }

        Clouds readMap(Place p) {
            vec4 ahead = readAhead(p);
            return compare(textureGrad(uBake, p.at, p.dx, p.dy), ahead, ahead, 1.0);
        }

        // Blends two copies of different age. The higher cloud wins, so edges stay crisp where a plain fade would show
        // both, and most places need the sharp picture of one copy only. A copy has no weight at all while its age
        // restarts, however high its clouds are. The softened values only push other clouds about, so they fade slowly
        // and nothing twitches.
        Clouds readAges(Place placeA, Place placeB, float ageOfB, vec4 height) {
            float lead = -cos(ageOfB * TAU);
            vec4 aheadA = vec4(0.0);
            vec4 aheadB = vec4(0.0);
            if (lead < 0.6) aheadA = readAhead(placeA);
            if (lead > -0.6) aheadB = readAhead(placeB);
            float m = step(0.0, lead);
            if (abs(lead) < 0.6) m = smoothstep(-0.32, 0.32, lead + 3.0 * dot(aheadB - aheadA, height) * (0.36 - lead * lead));
            vec4 here = vec4(0.0);
            if (m < 1.0) here += (1.0 - m) * textureGrad(uBake, placeA.at, placeA.dx, placeA.dy);
            if (m > 0.0) here += m * textureGrad(uBake, placeB.at, placeB.dx, placeB.dy);
            float gain = 1.0 / sqrt(m * m + (1.0 - m) * (1.0 - m));
            return compare(here, mix(aheadA, aheadB, m), mix(aheadA, aheadB, smoothstep(-0.6, 0.6, lead)), gain);
        }

        // From the storm map to the band map, laid along the arms: gives the storm fine streaks.
        // The slopes are worked out exactly, because the angle jumps where it wraps.
        Place alongArms(Place p) {
            vec2 q = p.at - 0.5;
            float r = max(length(q), 0.003);
            float turn = atan(q.y, q.x + 1e-6) / TAU;
            mat2 slope = mat2(-4.0 * q.y, 3.0 * q.y, 4.0 * q.x, -3.0 * q.x) / (r * r * TAU);
            slope += mat2(0.0, q.x, 0.0, q.y) * 9.7 / r;
            return Place(vec2(turn * 4.0, r * 9.7 - turn * 3.0), slope * p.dx, slope * p.dy, slope * p.sunward * 0.5);
        }

        // A small step along the ground, in pixels.
        vec2 inPixels(vec2 g, vec2 way) {
            vec2 gx = dFdx(g);
            vec2 gy = dFdy(g);
            float area = gx.x * gy.y - gx.y * gy.x;
            return vec2(way.x * gy.y - way.y * gy.x, way.y * gx.x - way.x * gx.y) / (abs(area) > 1e-12 ? area : 1e-12);
        }

        // Craters of three sizes, scattered through space and cut by the moon's surface.
        // Returns the slope of the ground and, in w, bright dust thrown out by the younger ones.
        vec4 craters(vec3 p) {
            vec4 sum = vec4(0.0);
            float weight = 1.0;
            p *= 3.0;
            vec3 base = floor(p - 0.5);
            int corner = 0;
            for (int i = 0; i < 24; i++) {
                vec3 cell = base + vec3(float(corner & 1), float((corner >> 1) & 1), float(corner >> 2));
                vec3 h = hash33(cell);
                vec3 off = p - cell - 0.25 - 0.5 * h;
                float size = 0.14 + 0.24 * fract(h.x * 5.0 + h.y * 3.0);
                float d = length(off) / size;
                float wall = smoothstep(0.30, 0.90, d) * (1.0 - smoothstep(0.90, 1.10, d));
                float flank = smoothstep(0.95, 1.15, d) * exp(-4.0 * max(d - 1.0, 0.0));
                sum += weight * vec4(off / (d * size + 1e-3) * (wall - 0.4 * flank), step(0.6, h.z) * exp(-1.6 * d));
                corner++;
                if (corner == 8) {
                    corner = 0;
                    weight *= 0.75;
                    p *= 2.1;
                    base = floor(p - 0.5);
                }
            }
            return sum;
        }

        vec3 moonSurface(vec3 n, vec3 sun, vec3 down, float id) {
            vec3 p = n + 9.0 + id * 1.7;
            vec4 pits = craters(p);
            vec3 bump = normalize(n - (pits.xyz - n * dot(n, pits.xyz)) * 0.75);
            float plains = smoothstep(0.36, 0.60, fbm3(p * 2.3));
            vec3 albedo = mix(mix(uSecondary, uPrimary, 0.6) * 0.42, mix(uAccent, uPrimary, 0.25) * 0.8, plains);
            albedo = mix(albedo, uAccent * 1.1, sat(pits.w * 0.7)) * (0.75 + 0.5 * fbm3(p * 9.0));
            float light = max(dot(bump, sun), 0.0) * smoothstep(-0.05, 0.15, dot(n, sun));
            float planetShine = 0.075 + 0.065 * dot(bump, down);
            return albedo * (light * 1.9 + mix(uPrimary, uAccent, 0.5) * planetShine);
        }

        // Thunderstorms deep in the night clouds, one in each cell of a loose grid. Every ten seconds or so a storm lights up
        // twice, softly over half a second. Returns blue light that spreads through the clouds and the white heart in it.
        // The seed 109 lets one of them flash right at the start, where the preview picture is taken.
        vec2 lightning(vec2 g) {
            vec2 q = g / 0.075 + vec2(0.5, 0.0);
            vec2 cell = floor(q);
            vec3 h = hash33(vec3(cell, 109.0));
            float period = 6.0 + 5.0 * h.x;
            float beat = uTime / period + h.y;
            h = hash33(vec3(cell, floor(beat) + 109.0));
            vec2 since = max(fract(beat) * period - 3.0 * h.z - vec2(0.0, 0.8), 0.0) / 0.55;
            vec2 glow = since * since * exp(2.0 - 2.0 * since);
            float d = length(q - cell - 0.34 - 0.32 * h.xy) / 0.34;
            float spread = square(max(1.0 - d, 0.0));
            return (0.45 * glow.x + glow.y) * vec2(spread, spread * exp(-16.0 * d * d));
        }

        void main() {
            vec2 pBase = toCentered(vUv);

            vec3 ro = vEye;
            vec3 rd = normalize(vRay);
            float b = min(dot(ro, rd), 0.0);
            float above = sqrt(max(dot(ro, ro) - b * b, 0.0)) - 1.0;
            float px = pixelSize() / FOCAL;
            float edge = px * max(-b, 0.1);
            float cover = 1.0 - smoothstep(-edge, edge, above);
            vec3 n;
            vec3 ground = groundAt(ro, rd, b, n);
            vec2 g = ground.xy;
            float hit = ground.z;
            float r = length(g / STORM);
            float ndl = dot(n, SUN);

            // Every cloud exists twice, half a life apart. The wind draws a copy out until it is replaced, unseen, while the
            // other is in its prime. Restarts sweep over the planet, so about as much changes at any one moment as at any other.
            vec4 small = smallStorm(g);
            float rSmall = length(small.xy);
            float waves = eddies(g, small);
            vec2 stream = partAround(g, small);
            bool hasBands = above < 4.0 * px && r > 0.85;
            // The wind follows the lines of equal tone, so bands and eddies last while the clouds stream along them.
            // tone: 1 in the middle of a zone, -1 in a belt, and more than that inside eddies.
            float across = cos(stream.y * TAU / JETS);
            vec4 phase = stream.x * WAVE_X + stream.y * WAVE_Y + uTime * WAVE_T + WAVE_P;
            vec4 strength = WAVE_A * waves * (0.80 - 0.45 * across);
            float bandTone = across + dot(cos(phase), strength) * TAU / (JET_SPEED * JETS);
            vec4 push4 = sin(phase) * strength * LIFE;
            vec4 traced = texture(uSoft, vUv);
            Wind wind;
            wind.start = stream;
            wind.jet = vec2(jetAt(stream.y) * LIFE, 0.0);
            wind.c1 = vec2(dot(push4, WAVE_Y), -dot(push4, WAVE_X));
            wind.c2 = 8.0 * traced.xy - traced.zw - 3.0 * wind.c1;
            wind.c3 = traced.zw - wind.c1 - wind.c2;

            // Small clouds live shorter, so they never stretch into long hairs. Softened, they push the big ones about.
            vec2 fineBeat = uTime / FINE_LIFE + 0.3 * sin(g.x * 11.0) + 0.3 * sin(g.y * 17.0 + 2.0) + vec2(0.0, 0.5);
            vec2 fineAge = fract(fineBeat);

            // A small step towards the sun, for the relief of the cloud tops: along the ground, and the same in pixels.
            vec3 east = vec3(cos(g.x), 0.0, -sin(g.x));
            vec2 sunStep = vec2(dot(SUN, east), dot(SUN, cross(n, east))) * 0.0024;
            vec2 sunPixels = inPixels(g, sunStep);

            Place fineA = finePlace(cloudOrigin(wind, fineAge.x * FINE_LIFE) * TILE * FINE, sunPixels * 0.7);
            Place fineB = finePlace(cloudOrigin(wind, fineAge.y * FINE_LIFE) * TILE * FINE, sunPixels * 0.7);

            Clouds fine = Clouds(vec4(0.0), vec4(0.0), vec4(0.0), 1.0);
            vec2 push = vec2(0.0);
            // On the night side nobody sees them.
            if (hasBands && ndl > -0.01) {
                fineA.at += cellRandom(vec2(floor(fineBeat.x), 31.0)).rg;
                fineB.at += cellRandom(vec2(floor(fineBeat.y), 46.0)).rg;
                fine = readAges(fineA, fineB, fineAge.y, vec4(0.5, 0.2, 0.0, 0.3));
                push = (fine.soft.rg - vec2(0.5, 0.16)) * vec2(0.012, 0.034) / TILE;
            }

            vec2 beat = uTime / LIFE + 1.5 * (g.y - g.x) + 0.05 * sin(g.x * 23.0 + 1.0) + 0.05 * sin(g.y * 19.0) + vec2(0.0, 0.5);
            vec2 age = fract(beat);
            Place bandsA = pushedPlace(cloudOrigin(wind, age.x * LIFE) * TILE, push * TILE, sunPixels);
            Place bandsB = pushedPlace(cloudOrigin(wind, age.y * LIFE) * TILE, push * TILE, sunPixels);

            vec2 stormBeat = uTime / STORM_LIFE + 1.2 * g.x + 1.6 * g.y + vec2(0.0, 0.5);
            vec2 stormAge = fract(stormBeat);
            Place stormA = place(stormPlace(g, stormAge.x), sunPixels);
            Place stormB = place(stormPlace(g, stormAge.y), sunPixels);

            Place curlPlace = place(rot2(0.12 * uTime + small.w) * small.xy / 3.2 + 0.5, sunPixels);

            vec2 stirred = vec2(0.0);
            vec3 haze = mix(uAccent, vec3(0.55, 0.78, 1.0), 0.6);
            vec3 col = uBg * 0.25;
            if (cover < 1.0) {
                vec3 sky = rd;
                sky.xz = rot2(uTime * 0.0012) * sky.xz;
                col += starSphere(sky, 58.0, 3.0, 0.962, uTime, px) * 1.4;
                float h = max(above, 0.0);
                // Dense haze, thin air far above it and one faint detached layer in between.
                float glow = 0.50 * exp(-h / 0.0024) + 0.13 * exp(-h / 0.014) + 0.05 * exp(-square(h * 1000.0 - 6.8));
                col += haze * glow * smoothstep(-0.10, 0.22, ndl);
            }

            if (cover > 0.0) {
                vec3 cloud = vec3(0.0);
                float relief = 0.0;
                float bright = 0.0;
                float inside = 0.0;

                if (r < 1.42) {
                    Clouds streaks = readAges(alongArms(stormA), alongArms(stormB), stormAge.y, vec4(0.5, 0.0, 0.0, 0.0));
                    // Small eddies tear the arms, and more so further out.
                    vec2 tear = vec2(1.0, 0.0) + (streaks.soft.rg - vec2(0.5, 0.16)) * vec2(0.05, 0.085);
                    mat2 torn = mat2(tear.x, tear.y, -tear.y, tear.x);
                    stormA.at = torn * (stormA.at - 0.5) + 0.5;
                    stormB.at = torn * (stormB.at - 0.5) + 0.5;
                    Clouds arms = readAges(stormA, stormB, stormAge.y, vec4(0.0, 0.0, 0.5, 0.0));

                    float rough = smoothstep(0.12, 0.55, r);
                    bright = (arms.crisp.b - 0.5) * arms.gain + (streaks.crisp.r - 0.5) * streaks.gain * 0.24 * rough;
                    relief = arms.slope.b * arms.gain + streaks.slope.r * streaks.gain * 0.45 * rough;
                    float ring = r + bright * 0.18;
                    cloud = mix(uSecondary * 0.28, uSecondary * 0.95, smoothstep(0.04, 0.42, ring));
                    cloud = mix(cloud, mix(uSecondary, uPrimary, 0.55) * 0.9, smoothstep(0.60, 0.88, ring));
                    cloud = mix(cloud, uAccent * 0.90, smoothstep(0.86, 1.0, ring));
                    vec3 deep = mix(uSecondary * 0.28, uPrimary * 0.40, smoothstep(0.8, 1.05, r));
                    cloud = mix(cloud, deep, sat(-bright * 2.3));
                    cloud = mix(cloud, uAccent * 1.05, sat(bright * 1.6) * smoothstep(0.25, 0.95, r) * 0.75);
                    inside = 1.0 - smoothstep(1.02, 1.30, ring);
                }

                if (r > 0.90) {
                    bandsA.at += cellRandom(vec2(floor(beat.x), 15.0)).rg;
                    bandsB.at += cellRandom(vec2(floor(beat.y), 29.0)).rg;
                    Clouds big = readAges(bandsA, bandsB, age.y, vec4(0.5, 0.2, 0.0, 0.0));

                    stirred = big.soft.rg - vec2(0.5, 0.16);
                    // From deep belts (0) to high zones (1): slate, rust, tan, cream, and white clouds on top.
                    float tone = (big.crisp.r - 0.5) * big.gain;
                    float fineTone = (fine.crisp.r - 0.5) * fine.gain;
                    float zone = 0.5 + 0.44 * bandTone + tone * 0.75 + fineTone * 0.25;
                    vec3 slate = mix(vec3(0.30, 0.35, 0.41), normalize(uBg + 0.004) * 0.6, 0.4);
                    vec3 rust = mix(uSecondary * 0.62, uPrimary * 0.42, 0.35);
                    vec3 bands = mix(slate * 0.55, rust, smoothstep(-0.25, 0.20, zone));
                    bands = mix(bands, uPrimary * 0.62, smoothstep(0.18, 0.62, zone));
                    bands = mix(bands, uAccent * 0.82, smoothstep(0.55, 1.15, zone));
                    bands = mix(bands, slate, 0.5 * sat(-tone * 2.0) * sat(zone));
                    bands = mix(bands, uAccent * 1.10, big.crisp.g * 0.55);
                    bands = mix(bands, uAccent * 1.15, sat(fine.crisp.a * 1.1));

                    float slope = big.slope.r * big.gain + 0.5 * big.slope.g + 0.40 * fine.slope.r * fine.gain + 0.8 * fine.slope.a;

                    // The small storms are white domes with a darker eye and a rusty rim, frayed by the clouds around them.
                    if (rSmall < 1.6) {
                        Clouds curl = readMap(curlPlace);
                        float arm = 0.5 * (curl.soft.b + curl.crisp.b) - 0.5;
                        float ring = rSmall + arm * 0.30 + (fine.soft.r - 0.5) * 0.5;
                        float dark = 0.5 * exp(-5.0 * rSmall * rSmall) - arm * 2.2 - fineTone * 0.9;
                        vec3 dome = mix(uAccent * 1.05, uPrimary * 0.55, sat(dark));
                        dome = mix(dome, rust, smoothstep(0.80, 1.0, ring) * 0.85);
                        float share = 1.0 - smoothstep(0.98, 1.16, ring);
                        bands = mix(bands, dome, share);
                        slope = mix(slope, curl.slope.b * 0.55, share);
                        slope += exp(-square((rSmall - 0.75) * 2.0)) * dot(small.xy, sunStep) / max(rSmall, 0.1) * 100.0;
                    }

                    cloud = mix(bands, cloud, inside);
                    relief = mix(slope, relief, inside);
                    bright = mix(tone + 0.3 * fineTone, bright, inside);
                }

                // The storm's collar stands higher than the clouds around it, and its inside sinks towards the middle.
                float collar = exp(-square((r - 1.14) * 7.0)) - 0.5 * exp(-square((r - 0.88) * 9.0));
                collar -= 0.30 * smoothstep(0.05, 0.45, r) * (1.0 - smoothstep(0.75, 1.0, r));
                relief += collar * dot(g, sunStep) / max(length(g), 1e-4) * 85.0;

                // High cloud tops still catch the sun beyond the edge of the night. Shaded slopes never turn black: light
                // leaks through the clouds and takes on their colour.
                float day = 1.0 - exp(-max(ndl - 0.02 + min(relief, 0.5) * 0.04, 0.0) * 6.5);
                day *= 1.0 + min(max(relief, 0.0) * 1.8, 1.2);
                vec3 shade = exp(-1.6 * (1.0 - exp(min(relief, 0.0) * 2.6)) * (1.2 - min(cloud, 1.0)));
                vec3 dusk = mix(mix(uSecondary, uPrimary, 0.65) * 1.2, vec3(1.0), smoothstep(0.0, 0.22, ndl));
                vec3 off = n - vShadow.xyz;
                float eclipse = mix(0.05, 1.0, smoothstep(0.0135, 0.0165, length(off - SUN * dot(off, SUN) * 0.22)));
                vec3 lit = cloud * dusk * shade * day * eclipse * 1.3;

                float night = 1.0 - smoothstep(0.0, 0.12, ndl);
                if (night > 0.0) {
                    lit += haze * cloud * 0.022 * night;
                    // Seen through the clouds above it, which bend its outline and cover parts of it.
                    vec2 flash = lightning(g + stirred * 0.03) * (1.0 - smoothstep(0.0, 0.04, ndl));
                    lit += vec3(0.34, 0.50, 1.0) * flash.x * 0.85 * max(0.5 + bright * 1.6, 0.0);
                    lit += mix(haze, vec3(1.0), 0.5) * flash.y * 2.8 * max(0.35 + bright * 2.4, 0.0);
                }
                lit = mix(lit, haze * day * 0.55, grazing(max(dot(n, -rd), 0.0), 5.0) * 0.8);
                col = mix(col, lit, cover);
            }

            vec3 toMoon = vMoon.xyz - ro;
            float moonSize = vMoon.w;
            float reach = max(dot(toMoon, rd), 0.1);
            float miss = length(toMoon - rd * reach);
            float disk = 1.0 - smoothstep(moonSize - px * reach, moonSize + px * reach, miss);
            disk *= 1.0 - cover * step(hit, reach);
            if (disk > 0.0) {
                vec3 mn = normalize(rd * (reach - sqrt(max(moonSize * moonSize - miss * miss, 0.0))) - toMoon);
                // Lit a little from the front, so more than a thin crescent shows.
                vec3 sun = normalize(SUN - normalize(toMoon) * 0.55);
                col = mix(col, moonSurface(mn, sun, normalize(-vMoon.xyz), vShadow.w), disk);
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Coronal Rain
     * Arches of plasma over a boiling star. Each loop is a flat sheet of magnetic field lines that the
     * view ray meets once. Glowing rain falls along the lines in showers, in true free fall, and
     * lights the ground where it lands. Every 41 seconds another arch flares up. The sunspots comb the
     * gas around them into whirls.
     */
    // Shared by both stages of Coronal Rain. The ground under a foot is lit by the drops that land there, which is one
    // value per foot, so the vertex stage works it out.
    private val RAIN = """
        vec4 dropRandom(vec3 p) {
            vec4 q = fract(p.xyzx * vec4(0.1031, 0.1030, 0.0973, 0.1099));
            q += dot(q, q.wzxy + 33.33);
            return fract((q.xxyz + q.yzzw) * q.zywx);
        }

        // Drops of one strand. x = light of the drop passing here, y = glow left behind after it passed.
        vec2 rainDrop(float release, vec2 strand, float jitter) {
            // Neighbouring strands cool together, so drops come in showers: a front runs across four lanes.
            float group = floor(strand.x / 4.0) + 50.0;
            float label = release / 2.6 + dropRandom(vec3(group, strand.y, 9.1)).x * 71.0 + 0.22 * jitter;   // a drop every 2.6 s
            float turn = floor(label);
            float f = label - turn;
            if (dropRandom(vec3(group, strand.y, turn)).y > 0.72) return vec2(0.0);
            vec4 h = dropRandom(vec3(strand, turn));
            float size = 0.05 + 0.15 * h.z;
            float x = (f - 0.04 - 0.34 * h.y) / size;
            float power = (0.35 + 1.8 * h.z * h.z) * (1.0 - smoothstep(0.75, 1.0, f));
            float drop = smoothstep(0.0, 0.6, x) * exp(-1.1 * max(x - 0.4, 0.0));
            float after = smoothstep(0.0, 1.0, x) * exp(-0.38 * max(x - 0.5, 0.0));
            return vec2(drop, after) * power;
        }
    """.trimIndent()

    private fun composeRain(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + HELPERS + "\nuniform highp sampler2D uBake;\n" + RAIN.trimIndent() + "\n" + body.trimIndent()

    val CORONAL_RAIN_VERT = AetherShaders.vertex("""
        const float FOCAL = 1.6;

        out vec3 vRay;               // line of sight, not normalised
        flat out vec3 vEye;          // the camera
        flat out vec3 vSideways;     // directions along and away from the edge of the star, for the corona
        flat out vec3 vUpward;
        flat out vec2 vSwell;        // which loop flares up, and how far it has got
        flat out mat4 vLanded;       // rain landing at the left and right foot of the first eight sheets

        vec2 rainDrop(float release, vec2 strand, float jitter);

        // delay = how long a drop of the outer bundle falls. The two outermost strands of the sheet count.
        float landed(float delay, float sheet, float leg) {
            float lane = leg * 32.0;
            return rainDrop(uTime + delay, vec2(lane + 9.0, sheet), 0.3).y + rainDrop(uTime + delay, vec2(lane + 10.0, sheet), 0.8).y;
        }

        vec2 bothFeet(float delay, float sheet) {
            return vec2(landed(delay, sheet, 0.0), landed(delay, sheet, 1.0));
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            // The camera swings slowly around the arcade. Tilting the phone moves the same camera.
            float az = 0.11 * sin(uTime * 0.052 + 0.4) + 0.06 * sin(uTime * 0.031 + 2.0) + uParallax.x * 0.11;
            float el = 0.30 + 0.02 * sin(uTime * 0.041) + uParallax.y * 0.05;
            vec3 back = vec3(sin(az) * cos(el), sin(el), cos(az) * cos(el));
            vEye = vec3(0.0, 0.13, 0.0) + back * FOCAL;
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), back));
            vec3 up = cross(back, right);
            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            vec2 p = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / max(uZoom, 0.35) + vec2(0.0, 0.22);
            vec2 uv = mat2(0.99500417, -0.09983342, 0.09983342, 0.99500417) * p;
            vRay = right * uv.x + up * uv.y - back * FOCAL;

            vec3 down = -normalize(vEye - vec3(0.0, -2.7, 0.0));
            vSideways = normalize(cross(down, up));
            vUpward = cross(vSideways, down);

            // One sheet of the arcade after another slowly brightens, lifts a little and settles again. The
            // tallest one is the first, so the wallpaper opens with the great arch ablaze.
            float event = uTime / 41.0 + 0.30;
            vSwell = vec2(1.0 + mod(floor(event) * 2.0 + 2.5, 5.0) - 0.5,
                smoothstep(0.02, 0.30, fract(event)) * (1.0 - smoothstep(0.38, 0.90, fract(event))));

            vLanded[0] = vec4(bothFeet(2.0651, 34.0), bothFeet(1.8930, 90.0));
            vLanded[1] = vec4(bothFeet(1.7533, 48.0), bothFeet(1.7978, 7.0));
            vLanded[2] = vec4(bothFeet(1.7117, 63.0), bothFeet(1.8992, 21.0));
            vLanded[3] = vec4(bothFeet(1.8895, 77.0), bothFeet(2.3870, 36.0));
        }
    """) + "\n" + RAIN

    val CORONAL_RAIN_FRAG = composeRain("""
        in vec3 vRay;
        flat in vec3 vEye;
        flat in vec3 vSideways;
        flat in vec3 vUpward;
        flat in vec2 vSwell;
        flat in mat4 vLanded;

        // A star seen from low orbit. Its loops stand in 13 flat sheets, each hit once by the ray, so dozens of
        // thin strands keep true depth for two map reads per sheet. Distances: the screen is 1 wide at the arcade.
        const float STAR_R = 2.7;
        const vec3 STAR_C = vec3(0.0, -STAR_R, 0.0);
        const float FOCAL = 1.6;      // also the distance from the camera to the arcade
        const float SINK = 0.085;     // the loops converge this far below the surface
        const float STRETCH = 1.25;   // loops are this much taller than circles
        const float GRAVITY = 0.040;
        const float LANES = 11.0;     // strands per sheet that can carry rain
        const int SHEETS = 13;

        // One colour family: cool gas is deep red, warmer orange, the hottest pale gold.
        vec3 plasma(float heat) {
            vec3 tone = mix(uSecondary, uPrimary, smoothstep(0.10, 1.15, heat));
            tone = mix(tone, uAccent, smoothstep(1.10, 3.00, heat));
            return tone * heat;
        }

        float bell(float x) {
            return exp(-x * x);
        }

        // Where sheet i stands: the first eight are the hero, an arcade marching away from the viewer with its fans leaning
        // apart, then a smaller group further back, then one great faint arch behind everything. All of it is fixed, so
        // it is worked out beforehand: foot = middle between the feet and half their distance, along = from foot to foot
        // and height, rise = the way up and brightness, look = seed (it picks the strands of the map), slant, and where the
        // outer bundle touches the ground on the right and on the left.
        void sheetPlan(int i, out vec4 foot, out vec4 along, out vec4 rise, out vec4 look) {
            if (i < 7) {
                if (i < 4) {
                    if (i < 2) {
                        if (i < 1) {
                            foot = vec4(-0.12925, -0.01551, 0.25851, 0.24500);
                            along = vec4(0.91067, 0.08282, -0.40475, 0.39683);
                            rise = vec4(0.09975, 0.90663, 0.40996, 0.58756);
                            look = vec4(0.35600, 0.21884, 0.27690, -0.24714);
                        } else {
                            foot = vec4(-0.09273, -0.00787, 0.18396, 0.24787);
                            along = vec4(0.92065, 0.05809, -0.38605, 0.46811);
                            rise = vec4(0.06371, 0.95326, 0.29537, 1.04151);
                            look = vec4(0.93000, -0.10530, 0.26848, -0.28280);
                        }
                    } else {
                        if (i < 3) {
                            foot = vec4(-0.05594, -0.00278, 0.10889, 0.23942);
                            along = vec4(0.93838, 0.03335, -0.34399, 0.51299);
                            rise = vec4(0.02900, 0.98422, 0.17453, 0.75106);
                            look = vec4(0.50400, 0.21259, 0.29031, -0.26140);
                        } else {
                            foot = vec4(-0.01900, -0.00027, 0.03350, 0.25296);
                            along = vec4(0.90472, 0.01165, -0.42584, 0.53147);
                            rise = vec4(0.00830, 0.99895, 0.04496, 1.30015);
                            look = vec4(0.07800, 0.00475, 0.28886, -0.28821);
                        }
                    }
                } else {
                    if (i < 6) {
                        if (i < 5) {
                            foot = vec4(0.01800, -0.00039, -0.04199, 0.23513);
                            along = vec4(0.93758, -0.01166, -0.34757, 0.52355);
                            rise = vec4(-0.01836, 0.99638, -0.08296, 0.68350);
                            look = vec4(0.65200, 0.17860, 0.28631, -0.26202);
                        } else {
                            foot = vec4(0.05494, -0.00311, -0.11736, 0.25622);
                            along = vec4(0.92369, -0.03542, -0.38150, 0.48923);
                            rise = vec4(-0.04848, 0.97691, -0.20807, 0.52151);
                            look = vec4(0.22600, 0.08258, 0.29070, -0.27946);
                        }
                    } else {
                        foot = vec4(0.09171, -0.00843, -0.19240, 0.23309);
                        along = vec4(0.91040, -0.06028, -0.40931, 0.42851);
                        rise = vec4(-0.08455, 0.94134, -0.32668, 0.52000);
                        look = vec4(0.80000, 0.12131, 0.26661, -0.25011);
                    }
                }
            } else {
                if (i < 10) {
                    if (i < 9) {
                        if (i < 8) {
                            foot = vec4(0.12822, -0.01628, -0.26688, 0.25691);
                            along = vec4(0.93976, -0.07800, -0.33282, 0.34139);
                            rise = vec4(-0.08676, 0.88731, -0.45293, 0.52000);
                            look = vec4(0.37400, 0.14963, 0.27106, -0.25071);
                        } else {
                            foot = vec4(0.42826, -0.07205, -0.44773, 0.10500);
                            along = vec4(0.98726, -0.15415, 0.03951, 0.21696);
                            rise = vec4(0.15289, 0.98768, 0.03324, 0.78000);
                            look = vec4(0.95000, 0.06520, 0.13104, -0.12217);
                        }
                    } else {
                        foot = vec4(0.45219, -0.08563, -0.50060, 0.11000);
                        along = vec4(0.98587, -0.16510, 0.02831, 0.23936);
                        rise = vec4(0.16751, 0.97184, -0.16573, 0.69000);
                        look = vec4(0.09900, -0.16061, 0.12513, -0.14697);
                    }
                } else {
                    if (i < 12) {
                        if (i < 11) {
                            foot = vec4(0.47564, -0.10032, -0.55267, 0.11500);
                            along = vec4(0.98404, -0.16698, 0.06144, 0.22976);
                            rise = vec4(0.17789, 0.91673, -0.35772, 0.60000);
                            look = vec4(0.24800, -0.10455, 0.12897, -0.14319);
                        } else {
                            foot = vec4(0.49860, -0.11606, -0.60388, 0.12000);
                            along = vec4(0.98216, -0.18791, 0.00691, 0.18816);
                            rise = vec4(0.16229, 0.82855, -0.53589, 0.51000);
                            look = vec4(0.39700, -0.03766, 0.12274, -0.12786);
                        }
                    } else {
                        foot = vec4(-0.01967, -0.04521, -0.49163, 0.52000);
                        along = vec4(0.98857, -0.02035, -0.14941, 0.80000);
                        rise = vec4(-0.02228, 0.96026, -0.27820, 0.45000);
                        look = vec4(0.08750, -0.07717, 0.53329, -0.54379);
                    }
                }
            }
        }

        // ball = centre and squared radius.
        bool meets(vec3 ro, vec3 rd, vec4 ball) {
            vec3 to = ball.xyz - ro;
            float b = dot(to, rd);
            return dot(to, to) - b * b < ball.w;
        }

        // One bit for every sheet whose loops this ray may touch.
        int sheetsNear(vec3 ro, vec3 rd) {
            int near = 0;
            if (meets(ro, rd, vec4(-0.11781, 0.08844, 0.30551, 0.13727))) near += 1;
            if (meets(ro, rd, vec4(-0.08243, 0.14629, 0.23173, 0.15679))) near += 2;
            if (meets(ro, rd, vec4(-0.04949, 0.21606, 0.14769, 0.18349))) near += 4;
            if (meets(ro, rd, vec4(-0.01728, 0.20649, 0.04280, 0.18220))) near += 8;
            if (meets(ro, rd, vec4(0.01383, 0.22571, -0.06082, 0.18213))) near += 16;
            if (meets(ro, rd, vec4(0.04659, 0.16501, -0.15317, 0.16787))) near += 32;
            if (meets(ro, rd, vec4(0.08011, 0.12080, -0.23724, 0.13728))) near += 64;
            if (meets(ro, rd, vec4(0.12543, 0.01226, -0.28145, 0.12882))) near += 128;
            if (meets(ro, rd, vec4(0.42993, -0.06128, -0.44736, 0.04226))) near += 256;
            if (meets(ro, rd, vec4(0.45849, -0.04910, -0.50683, 0.04687))) near += 512;
            if (meets(ro, rd, vec4(0.47898, -0.08312, -0.55938, 0.04688))) near += 1024;
            if (meets(ro, rd, vec4(0.49860, -0.11606, -0.60388, 0.04840))) near += 2048;
            if (meets(ro, rd, vec4(-0.02627, 0.23949, -0.57411, 0.49027))) near += 4096;
            return near;
        }

        // Loops gather in an outer and an inner bundle per sheet. s = 0 to 1, height of the strand's top.
        float bundles(float s, float seed) {
            float inner = 0.42 + 0.30 * fract(seed * 7.3);
            float loose = 0.05 * smoothstep(0.2, 0.4, s) * (1.0 - smoothstep(0.9, 1.0, s));
            return loose + bell((s - 0.91) / 0.055) + 0.75 * bell((s - inner) / 0.05);
        }

        // Quarter-angle tangent along a circular arch: 0 at the top, 1 at the very bottom.
        float quarterTan(float halfTan) {
            return halfTan / (1.0 + sqrt(1.0 + halfTan * halfTan));
        }

        // Free fall along a circular arch has an exact solution: the time since leaving the top is the
        // logarithm of this tangent. Whatever depends on the moment of release falls as gravity wants,
        // slowly at first, and stretches by itself as it speeds up.
        float releaseTime(float t, float logQuarter, float radius) {
            return t - logQuarter * sqrt(radius / GRAVITY);
        }

        float logOf(float quarter) {
            return log(max(quarter, 1e-4));
        }

        // All light from one sheet of loops: circles through two shared feet a little below the surface.
        // a = how strongly landing rain lights the ground here.
        vec4 loopSheet(vec3 ro, vec3 rd, float tMax, vec4 foot, vec4 along, vec4 rise, vec4 look, float swell, vec2 landing, float px, float t) {
            vec3 n = cross(along.xyz, rise.xyz);
            float dist = dot(foot.xyz - ro, n) / dot(rd, n);
            float a = foot.w;
            float high = along.w * (1.0 + 0.06 * swell);
            float seed = look.x;
            float shear = look.y;
            vec3 w = ro + rd * min(dist, tMax) - foot.xyz;
            float x = dot(w, along.xyz);
            float y = (dot(w, rise.xyz) + SINK) / STRETCH;
            float leg = x < 0.0 ? 0.0 : 1.0;
            float landed = x < 0.0 ? landing.x : landing.y;
            float sheet = floor(seed * 97.0);
            float glow = 0.0;
            float ground = 0.0;

            // Rain lands: a pool of light on the ground around the foot of the outer bundle.
            float pool = length(w - along.xyz * (x < 0.0 ? look.w : look.z));
            if (pool < 0.09) {
                glow = (0.20 + 0.9 * landed) * exp(-pool * 130.0);
                ground = (0.35 + 1.5 * landed) * bell(pool / 0.040);
            }

            x -= shear * y;
            leg = x < 0.0 ? 0.0 : 1.0;
            float light = 0.0;
            if (dist > 0.0 && dist < tMax && y > 0.002 && y < high && abs(x) < high) {
                float yc = (x * x + y * y - a * a) / (2.0 * y);
                float r = sqrt(yc * yc + a * a);
                float top = yc + r;
                // Real strands are never perfect arcs: they undulate a little and sway slowly.
                float way = abs(x) / max(r + y - yc, 1e-4) * (leg - 0.5);
                top += high * smoothstep(0.02, 0.30, y / high) * (0.016 * sin(way * 7.0 + seed * 40.0 + t * 0.21)
                    + 0.007 * sin(way * 19.0 - seed * 25.0 + top * 23.0 - t * 0.13));
                float s = top / high;
                if (s < 1.0) {
                    float quarter = quarterTan(abs(x) / max(r + y - yc, 1e-4));
                    // Strands crowd together toward the feet. squeeze = their distance relative to the top.
                    float squeeze = sqrt((square(x + a) + y * y) * (square(x - a) + y * y)) / (a * a + top * top);
                    float fp = px * dist / FOCAL;
                    float lod = log2(max(fp / squeeze * 2.7 * 1024.0, 1.0));
                    // The strands also wind a little around each other, or they would look drawn with compasses.
                    float braid = 0.007 * sin(quarter * (leg * 14.0 - 7.0) + top * 30.0 + seed * 40.0);
                    vec2 uv = vec2(quarter * (leg - 0.5) + seed, (top + braid - 0.91 * high) * 2.7 + seed);
                    float hair = textureLod(uBake, uv, lod).g;
                    float haze = textureLod(uBake, uv, max(lod, 5.0)).g;
                    float falling = smoothstep(0.05, 0.25, quarter);
                    float logQuarter = logOf(quarter);

                    vec2 flow = vec2(releaseTime(t, logQuarter, r) * 0.11 + leg * 0.37 + seed, top * 2.3);
                    float stream = textureLod(uBake, flow, 2.0).b;
                    light = (hair * 2.2 + haze * 0.26) * bundles(s, seed)
                        * (0.45 + 0.55 * smoothstep(0.2, 0.9, quarter)) * mix(1.0, 0.35 + 1.3 * stream, falling);

                    // Near the feet a lane gets narrower than a drop, so drops fade toward the lane's borders.
                    float lane = floor(s * LANES);
                    float inLane = s * LANES - lane;
                    float inside = smoothstep(0.0, 0.25, min(inLane, 1.0 - inLane));
                    if (falling * inside > 0.0) {
                        vec2 id = vec2(lane + leg * 32.0, sheet);
                        float jitter = lane > 9.5 ? 0.8 : lane > 8.5 ? 0.3 : hash21(id + 3.7);
                        float midS = (lane + 0.3 + 0.4 * jitter) / LANES;
                        float mid = midS * high;
                        float rMid = (mid * mid + a * a) / (2.0 * mid);
                        float d = abs(top - mid) * squeeze / max(0.0022, fp);
                        float soft = exp(-d * 0.42);
                        vec2 rain = rainDrop(releaseTime(t, logQuarter, rMid), id, jitter);
                        light += (rain.x * (3.2 * bell(d) + 0.22 * soft) + rain.y * (0.75 * bell(d * 0.8) + 0.11 * soft))
                            * falling * inside * min(bundles(midS, seed) * 2.5, 1.0);
                    }
                    // The legs melt into the ground instead of being cut off by it.
                    light *= smoothstep(-0.004, 0.030, length(ro + rd * dist - STAR_C) - STAR_R);
                }
            }
            float temper = 1.0 + 0.9 * fract(seed * 13.7);
            float power = rise.w * (1.0 + 1.9 * swell);
            return vec4(plasma((light + glow) * power * temper) / temper, ground * power);
        }

        // Fur of small jets on the limb: strong hairs reach higher, so every hair ends in a fine tip.
        float limbFur(float around, float alt, float fp, float t) {
            float v = 0.0;
            float lean = 0.5 * sin(around * 13.0 + 1.0) + 0.3 * sin(around * 37.0);
            float tall = 0.026 + 0.016 * sin(around * 9.0 + 2.0) * sin(around * 23.0);
            float lod = log2(max(fp * 6.0 * 1024.0, 1.0));
            for (int i = 0; i < 3; i++) {
                float clock = t / 6.0 + float(i) / 3.0;
                float age = fract(clock);
                float life = floor(clock) * 0.37 + float(i) * 0.19;
                vec2 uv = vec2(alt * 3.0 + life, (around + lean * alt) * 6.0 + life);
                float hair = textureLod(uBake, uv, lod).g;
                float grown = tall * (0.35 + 1.1 * sin(PI * age));
                v += square(sin(PI * age)) * max(sqrt(hair) * 1.25 - alt / grown, 0.0);
            }
            return v;
        }

        // Sunspot: a deep red core in a ring of packed filaments that end raggedly between the cells. Further out
        // long fibrils comb the gas around it into a whirl. Returns the new surface heat.
        float sunspot(float heat, float cells, vec2 q, float size, float seed, float fp, float t) {
            float r = length(q) / size;
            if (r > 2.9) return heat;
            float a = r > 0.0 ? atan(q.y, q.x) : 0.0;
            float turns = floor(size * 50.0 + 0.5);
            float bent = a + 0.55 * max(r - 0.6, 0.0) + min(r, 1.3) * (0.10 * sin(a * 3.0 + seed * 9.0) + 0.05 * sin(a * 7.0 + 1.0));
            float around = bent * turns / TAU;
            vec2 uv = vec2(r * size * 3.6 - t * 0.030 + seed, around);
            uv.x += 0.37 * floor(uv.y);   // every turn of the map shows another stretch, so no pattern repeats
            float lod = log2(max(fp * 1024.0 * turns / (TAU * max(r, 0.2) * size), 1.0));
            float hair = textureLod(uBake, uv, lod).g;
            float thread = sat(hair * 1.1 + textureLod(uBake, uv, lod + 2.5).g * 1.2);
            float body = textureLod(uBake, vec2(r * size * 1.6 - t * 0.006 + seed, around * 4.0), lod + 2.0).b;
            float blotch = textureLod(uBake, q * 2.3 + seed, 3.0).b;
            float grain = sat(0.85 * body + 0.35 * hair);
            float edge = r + 0.10 * sin(a * 2.0 + 0.6 + seed) + 0.05 * sin(a * 5.0 + 2.2 + seed * 7.0) + 0.20 * (blotch - 0.5);
            float whirl = 1.0 - smoothstep(0.9, 2.7, edge + 0.7 * (0.5 - thread));
            heat = heat * mix(1.0, 0.40 + 0.95 * thread, whirl) + 0.24 * whirl * thread * thread;
            float ring = 1.0 - smoothstep(0.76, 1.12, edge + 0.50 * (0.5 - grain) + 0.18 * (cells - 0.5));
            float core = 1.0 - smoothstep(0.26, 0.56, edge - 0.36 * (grain - 0.45));
            float filaments = (0.12 + 0.46 * smoothstep(0.28, 0.80, grain)) * (0.80 + 0.45 * blotch + 0.6 * bell((edge - 0.54) / 0.14));
            heat = mix(heat, filaments, ring);
            return mix(heat, 0.035 + 0.075 * blotch + 0.04 * cells, core);
        }

        // A filament: a dark rope of cool gas hanging over the cells. Its threads stream along it both ways.
        float filament(float heat, vec2 q, float fp, float t) {
            vec2 p = q - vec2(0.225, 0.515);
            float s = dot(p, vec2(0.725, -0.689));
            float d = dot(p, vec2(0.689, 0.725)) + 0.035 * sin(s * 9.0 + 0.6) + 0.010 * sin(s * 27.0 + 2.0);
            if (abs(d) > 0.11 || abs(s) > 0.34) return heat;
            float ends = 1.0 - smoothstep(0.10, 0.33, abs(s));
            float lod = log2(max(fp * 5.0 * 1024.0, 1.0));
            float one = textureLod(uBake, vec2(s * 1.6 + d * 2.0 + t * 0.011, d * 5.0 - s * 1.2), lod).g;
            float two = textureLod(uBake, vec2(s * 1.6 - d - t * 0.014, d * 5.0 + s * 0.8 + 0.4), lod).g;
            float thread = sat(one + two);
            // Thick knots, thin necks and side barbs, as the gas gathers in some threads and leaves others.
            float knots = textureLod(uBake, vec2(s * 1.3 + 0.35, 0.17), 4.0).b;
            float width = 0.026 * ends * (0.20 + 1.6 * smoothstep(0.30, 0.72, knots)) + 0.001;
            float body = 1.0 - smoothstep(0.3, 1.5, abs(d) / width - 1.9 * (thread - 0.25));
            body *= 0.84 * smoothstep(0.0, 0.12, ends);
            heat *= 1.0 + 0.55 * ends * bell((abs(d) - 0.050) / 0.028);   // brighter cells line both sides
            return mix(heat, 0.05 + 0.40 * thread * thread, body);
        }

        vec3 starSurface(vec3 pos, vec3 rd, float dist, float px, float t) {
            vec3 n = (pos - STAR_C) / STAR_R;
            vec2 q = n.xz * STAR_R * sqrt(2.0 / (1.0 + n.y));
            float cosV = max(-dot(n, rd), 0.0);
            vec2 away = (rd + n * cosV).xz;
            away /= max(length(away), 1e-4);
            float fp = px * dist / FOCAL;
            vec2 gx = vec2(-away.y, away.x) * fp;
            vec2 gy = away * fp / max(cosV, 0.02);

            // Broad patches of brighter and darker gas, a dozen cells wide and more.
            float net = 1.0 - textureGrad(uBake, q * 0.27 + 0.21, gx * 0.27, gy * 0.27).r;
            float longest = length(gy);
            float swirl = textureLod(uBake, q * 0.55, log2(longest * 1.5 * 1024.0 + 1.0)).b;
            float flow = textureGrad(uBake, q * 1.45 + 0.2, gx * 1.45, gy * 1.45).b;

            // Convection: two copies of the cell map take turns, each moved while it is invisible. The
            // brightest cell wins, so new cells rise as small islands and swell until they own the place.
            // Every region runs on its own clock, so the surface never breathes as a whole.
            const float TILE = 1.0 / 0.29;
            vec2 heave = q + 0.012 * vec2(sin(q.y * 11.0 + t * 0.10) + sin(q.y * 5.3 - q.x * 6.1),
                sin(q.x * 9.7 - t * 0.08) + sin(q.x * 4.9 + q.y * 7.3));
            float sum = 0.0;
            float weight = 0.0;
            for (int i = 0; i < 2; i++) {
                float clock = t / 10.0 + 0.5 * float(i) + 0.3 * sin(q.x * 5.1 + 1.0) + 0.3 * sin(q.y * 6.3 + q.x * 2.0);
                float age = fract(clock);
                float life = floor(clock) + float(i) * 7.0;
                vec2 uv = heave * (1.04 - 0.08 * age) * TILE + cellRandom(vec2(life, 5.0)).rg;
                float cell = textureGrad(uBake, uv, gx * TILE, gy * TILE).r;
                float w = square(sin(PI * age));
                w *= exp(6.0 * (cell * 0.7 + w));
                sum += w * cell;
                weight += w;
            }
            float cells = sum / max(weight, 1e-4);
            float dome = smoothstep(0.08, 0.92, cells);
            float region = max(1.7 * swirl * swirl + 0.9 * net * net + 0.9 * flow - 0.20, 0.0);
            float heat = mix(0.14, 0.52, dome) * (0.80 + 0.75 * exp(-cosV * 5.0)) * region;

            // Active region: the feet stand in two brilliant rows with a dark lane between them.
            float across = dot(q, vec2(0.90, 0.44));
            float lengthwise = dot(q, vec2(0.44, -0.90));
            if (abs(across) < 0.48 && abs(lengthwise) < 1.0) {
                float patches = textureLod(uBake, q * 1.7 + vec2(0.25, 0.90), log2(longest * 4.0 * 1024.0 + 1.0)).b;
                float row = abs(across) - 0.17 + 0.10 * (swirl - 0.5);
                float ribbon = bell(row / 0.045) * bell(lengthwise / 0.34) * smoothstep(0.38, 0.68, patches);
                float plage = bell(row / 0.095) * bell(lengthwise / 0.38);
                heat += (ribbon * 3.8 + plage * 1.2 * patches) * cells;
                heat *= 1.0 - 0.6 * bell(across / 0.05) * bell(lengthwise / 0.35);
            }

            float grazed = fp / max(cosV, 0.3);
            heat = filament(heat, q, grazed, t);
            heat = sunspot(heat, cells, q - vec2(-0.16, 0.54), 0.140, 0.0, grazed, t);
            heat = sunspot(heat, cells, q - vec2(0.05, 0.41), 0.048, 0.4, grazed, t);
            return plasma(heat);
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            float t = uTime;
            float px = pixelSize();

            vec3 ro = vEye;
            vec3 rd = normalize(vRay);

            // alt = height above the edge of the star where the ray passes closest to it.
            vec3 oc = ro - STAR_C;
            float b = dot(oc, rd);
            float cc = dot(oc, oc);
            float disc = b * b - cc + STAR_R * STAR_R;
            float alt = sqrt(max(cc - b * b, 0.0)) - STAR_R;
            float tHit = 1e5;

            vec3 surface = vec3(0.0);
            if (disc > 0.0) {
                tHit = -b - sqrt(disc);
                surface = starSurface(ro + rd * tHit, rd, tHit, px, t) * mix(0.62, 1.0, smoothstep(-1.0, -0.45, pBase.y));
            }
            vec3 col = disc > 0.0 ? surface : uBg * 0.25;

            // The edge: a thin ragged rim of hot gas with a fur of jets, and the corona above it.
            float around = atan(dot(rd, vSideways), dot(rd, vUpward));
            float fpLimb = px * -b / FOCAL;
            float glow = 0.0;
            if (abs(alt) < 0.10) {
                float ragged = textureLod(uBake, vec2(around * 1.1, 0.3), 3.0).b;
                glow += limbFur(around, alt + 0.003, fpLimb / STAR_R, t) * (0.35 + 1.1 * ragged) * smoothstep(-0.012, 0.001, alt);
                glow += (0.10 + 0.75 * smoothstep(0.35, 0.72, ragged)) * (exp(-abs(alt) / 0.0030) + 0.45 * exp(-abs(alt) / 0.014));
            }
            if (alt > 0.0) {
                // Streamers of the outer corona: soft radial threads gathered in a few broad beams, and a
                // warm haze that is thickest over the arcade.
                float bend = around + 0.12 * alt * sin(around * 5.0 + 1.0);
                float beam = textureLod(uBake, vec2(bend * 0.45 + 0.13, 0.62), 6.0).b;
                float ray = textureLod(uBake, vec2(bend * 1.9, alt * 0.10 + 0.3), 2.5).b;
                glow += exp(-alt * 3.2) * smoothstep(0.38, 0.62, beam) * (0.03 + 0.30 * ray * ray)
                    + (0.07 + 0.10 * bell((around + 0.02) / 0.16)) * exp(-alt * 3.6) + 0.22 * exp(-alt * 38.0);
                if (alt > 0.35) {   // lost in the glare of the arcade below that
                    vec3 stars = starSphere(rd, 40.0, 3.0, 0.90, t, px / FOCAL) + 0.6 * starSphere(rd, 71.0, 9.0, 0.94, t, px / FOCAL);
                    col += stars * 0.8 * smoothstep(0.35, 0.80, alt);
                }
            }
            col += plasma(glow);

            int near = sheetsNear(ro, rd);
            for (int i = 0; i < SHEETS; i++) {
                if ((near & (1 << i)) != 0) {
                    vec4 foot;
                    vec4 along;
                    vec4 rise;
                    vec4 look;
                    sheetPlan(i, foot, along, rise, look);
                    float swell = abs(float(i) - vSwell.x) < 0.5 ? vSwell.y : 0.0;
                    vec2 landing = i < 8 ? vec2(vLanded[i / 2][(i & 1) * 2], vLanded[i / 2][(i & 1) * 2 + 1]) : vec2(0.45);
                    vec4 loops = loopSheet(ro, rd, tHit, foot, along, rise, look, swell, landing, px, t);
                    col += loops.rgb + surface * loops.a;
                }
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    // Shared by both passes of Vela Beacon.
    private val VELA_WRECK = """
        flat in vec3 vEye;
        flat in vec4 vPoles;
        flat in vec4 vFar;
        flat in vec4 vNear;
        flat in vec4 vFarLuck;
        flat in vec4 vNearLuck;
        flat in vec4 vTurnLuck;

        // A pulsar in the wreck of its star. The star sits at the origin and the camera looks at it from -z.
        // The spin axis never moves on screen; the wreckage turns slowly around it instead.
        const float CAMERA = 2.4;
        const float LENS = 1.35;
        // The spin axis leans left and toward the viewer. PLANE_X lies in the equatorial plane and in the picture.
        const vec3 SPIN_AXIS = vec3(-0.385, 0.777, -0.498);
        const vec3 PLANE_X = vec3(0.896, 0.444, 0.0);
        // Cosine and sine of the angle between the beams and that plane.
        const vec2 BEAM_TILT = vec2(0.9928, 0.12);

        // Eye and view ray, and both again in the beam frame: x along the beam, y where it is heading, z the spin axis.
        vec3 eye;
        vec3 ray;
        vec3 eyeB;
        vec3 rayB;
        float pixelAngle;

        // One sheet of torn filaments: how old it is from 0 to 1, how far away, and what makes it different from the others.
        // Sheets are born near the star, move outward and fade away. side = 1 behind the star, -1 in front of it.
        // order 0 is the youngest.
        void findSheet(float side, int order, out float z, out float age, out vec3 rnd) {
            z = side > 0.0 ? vFar[order] : vNear[order];
            age = (z * side - 0.35) / (side > 0.0 ? 2.45 : 1.60);
            // The vertex stage packs two random numbers into each value.
            vec2 pair = vec2(side > 0.0 ? vFarLuck[order] : vNearLuck[order], vTurnLuck[order]);
            vec2 second = fract(pair * 4096.0);
            rnd = vec3(pair.x, second.x, side > 0.0 ? pair.y : second.y);
        }

        // The turning wreckage carries the far side one way and the near side the other.
        vec2 carried(float side, float age) {
            return PLANE_X.xy * (side * age * (0.29 + 1.01 * age));
        }

        float tiling(float side) {
            return side > 0.0 ? 0.30 : 1.00;
        }
    """.trimIndent()

    private fun composeVela(body: String): String =
        AetherShaders.COMMON_HEADER + "\n" + HELPERS + "\nuniform highp sampler2D uBake;\n" + VELA_WRECK + "\n" + body.trimIndent()

    /**
     * Vela Beacon
     * A pulsar in the wreck of its own star. Two beams sweep through sheets of torn gas; what each
     * view ray sees of them is worked out by formula instead of in steps. Clumps throw long shafts of
     * shadow, and hot threads glow on after the light has passed. A tilted ring sends ripples outward
     * and two jets sway above the poles.
     */
    // Holds what has no fine detail, in two halves. Left: x = light of the beams in the thin gas, y = shafts of light between
    // clumps close to the star. Right: how much of each of the eight sheets of filaments is there, 0 to 1, the four behind
    // the star below and the four in front of it above.
    internal val VELA_BEACON_SOFT = SoftLayer(3, composeVela("""
        // Light from the thin gas at one place on the ray. arm = cosine and sine of the angle around the star,
        // counted from the place on the ray nearest to the star, which is h away from it and mid away from the eye.
        float gasLight(vec2 arm, float h, float mid) {
            // Where a beam runs along the ray, its width keeps the light from coming from very far out.
            float r = h / max(abs(arm.x), 0.12);
            float away = mid + r * arm.y * clamp(arm.x / 0.12, -1.0, 1.0);
            return exp(-r) * (1.0 + 2.0 * r) * sat(0.20 + 2.0 * r) * smoothstep(0.5, 2.3, away);
        }

        // Light of the beams in the thin gas along the ray (x) and the shafts of light between clumps (y).
        // Seen from the star a beam is a bell around its axis, so the place on the ray nearest to the axis
        // and one on each side of it stand for the whole ray.
        vec2 beamGlow(vec2 uv) {
            float mid = -dot(eye, ray);
            vec3 nearest = eyeB + rayB * mid;
            float h2 = dot(nearest, nearest) + 1e-6;
            float h = sqrt(h2);
            vec3 side = nearest / h;
            vec2 arm = vec2(side.x * BEAM_TILT.x + side.z * BEAM_TILT.y, rayB.x * BEAM_TILT.x + rayB.z * BEAM_TILT.y);
            float along = length(arm) + 1e-4;
            arm /= along;

            // Clumps close to the star throw long shadows. The map is wound around the star three times and stretched outward.
            float far = length(uv);
            float lod = max(log2(3.0 * 1024.0 * pixelAngle * LENS / (TAU * far + 0.01)), 3.5);
            vec2 polar = vec2(atan(uv.y, uv.x + 1e-6) / TAU * 3.0, far * 0.25);
            vec4 m = textureLod(uBake, polar + vec2(0.0, arm.y * 0.15 - uTime * 0.008), lod);
            float rays = smoothstep(0.35, 0.65, m.b);

            // Half as bright 14 degrees away from the axis. The places on both sides are 20 degrees off.
            float bell = 0.85 * exp(24.0 * (along - 1.0)) - 0.005;
            if (bell <= 0.0) return vec2(0.0, rays);
            vec2 c = arm * 0.94;
            vec2 s = vec2(-arm.y, arm.x) * 0.34;
            float sum = gasLight(arm, h, mid) * 0.667 + (gasLight(c + s, h, mid) + gasLight(c - s, h, mid)) * 0.167;
            float smoke = mix(1.0, 0.6 + 1.6 * (m.a + m.g), smoothstep(0.05, 0.6, far));
            return vec2(bell * sum * smoke * mix(0.62, 1.0, rays) / sqrt(h2 + 0.002), rays);
        }

        // room = where wreckage may be seen, thick = where it is thick.
        float sheetCover(float side, int order, float room, float thick) {
            float z;
            float age;
            vec3 rnd;
            findSheet(side, order, z, age, rnd);
            float t = (z - eye.z) / ray.z;
            vec2 p = eye.xy + ray.xy * t;
            float cover = smoothstep(0.0, 0.2, min(age, 1.0 - age)) * room;
            // Keep the view of the star itself open.
            if (side < 0.0) cover *= smoothstep(0.25, 0.70, length(p)) * sat(t * 4.0 - 0.6);
            return cover * smoothstep(0.46, 0.675, noise3(vec3(p - carried(side, age), z) * (0.35 + tiling(side)) + rnd * 64.0) + thick);
        }

        void main() {
            bool left = vUv.x < 0.5;
            bool behind = vUv.y < 0.5;
            vec2 pBase = toCentered(left ? vec2(vUv.x * 2.0, vUv.y) : vec2(vUv.x, behind ? vUv.y : vUv.y - 0.5) * 2.0 - vec2(1.0, 0.0));
            vec2 uv = pBase - vec2(0.0, 0.12 * portraitBias());
            pixelAngle = pixelSize() * 4.5 / LENS;

            eye = vEye;
            vec3 fwd = -eye / CAMERA;
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), fwd));
            ray = normalize(fwd * LENS + right * uv.x + cross(fwd, right) * uv.y);
            if (left) {
                vec3 heading = PLANE_X * cos(vPoles.z * TAU) + cross(SPIN_AXIS, PLANE_X) * sin(vPoles.z * TAU);
                mat3 beamFrame = mat3(heading, cross(SPIN_AXIS, heading), SPIN_AXIS);
                eyeB = eye * beamFrame;
                rayB = ray * beamFrame;
                fragColor = vec4(beamGlow(uv), 0.0, 1.0);
            } else {
                // Thick wreckage below the star, little of it above, where the clock sits.
                float room = 1.0 - 0.75 * smoothstep(0.30, 0.50, pBase.y) * (1.0 - smoothstep(0.30, 0.75, abs(pBase.x)));
                float thick = 0.035 * smoothstep(-0.25, 0.35, -pBase.y);
                float side = behind ? 1.0 : -1.0;
                fragColor = vec4(sheetCover(side, 0, room, thick), sheetCover(side, 1, room, thick),
                    sheetCover(side, 2, room, thick), sheetCover(side, 3, room, thick));
            }
        }
    """))

    val VELA_BEACON_VERT = AetherShaders.vertex("""
        const float CAMERA = 2.4;
        const float LENS = 1.35;
        const float BEAM_TURN = 1.0 / 22.0;     // turns per second
        const float TAU = 6.28318530;
        const vec3 SPIN_AXIS = vec3(-0.385, 0.777, -0.498);
        const vec3 PLANE_X = vec3(0.896, 0.444, 0.0);
        const vec2 BEAM_TILT = vec2(0.9928, 0.12);

        out vec3 vRay;              // line of sight, not normalised
        out vec3 vRayB;             // the same in the beam frame: x along the beam, y where it is heading, z the spin axis
        flat out vec3 vEye;
        flat out vec3 vEyeB;
        flat out vec3 vBeam;        // direction of one beam as seen on screen: right, up, forward
        flat out vec4 vPoles;       // the spin axis on screen, turns of the beam, flare of the star
        flat out vec4 vFar;         // places of the four sheets of filaments behind the star, the youngest first
        flat out vec4 vNear;        // the same in front of it
        flat out vec4 vFarLuck;     // random numbers of the same sheets, two packed into each value: x and y behind the star,
        flat out vec4 vNearLuck;    // x and y in front of it,
        flat out vec4 vTurnLuck;    // z behind it and in front of it

        // Four sheets of filaments on each side of the star, each alive for 70 seconds.
        vec4 places(float births, float farthest) {
            return mix(vec4(0.35), vec4(farthest), (fract(births) + vec4(0.0, 1.0, 2.0, 3.0)) * 0.25);
        }

        // Three random numbers from 0 to 1 for one sheet.
        vec3 luck(float number, float side) {
            // 53 was picked by eye for a beautiful first minute.
            vec3 p = fract((vec3(number, side, 0.0) + 53.0) * vec3(0.1031, 0.1030, 0.0973));
            p += dot(p, p.yxz + 33.33);
            return fract((p.xxy + p.yxx) * p.zyx);
        }

        // Two numbers of twelve bits in one value.
        float pack2(float a, float b) {
            return floor(a * 4096.0) / 4096.0 + floor(b * 4096.0) / 16777216.0;
        }

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            float yaw = uParallax.x * 0.10;
            float pitch = uParallax.y * 0.08;
            vec3 fwd = vec3(-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch));
            vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), fwd));
            vec3 up = cross(fwd, right);
            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float tall = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            vec2 uv = ((vUv - 0.5) * uResolution / shortEdge - uOffset) / max(uZoom, 0.35) - vec2(0.0, 0.12 * tall);
            vEye = -CAMERA * fwd;
            vRay = fwd * LENS + right * uv.x + up * uv.y;

            float turns = fract(uTime * BEAM_TURN + 0.382);
            vec3 heading = PLANE_X * cos(turns * TAU) + cross(SPIN_AXIS, PLANE_X) * sin(turns * TAU);
            mat3 beamFrame = mat3(heading, cross(SPIN_AXIS, heading), SPIN_AXIS);
            vEyeB = vEye * beamFrame;
            vRayB = vRay * beamFrame;
            vec3 beam = heading * BEAM_TILT.x + SPIN_AXIS * BEAM_TILT.y;
            vBeam = vec3(dot(beam, right), dot(beam, up), dot(beam, fwd));

            float births = uTime * 4.0 / 70.0 + 0.24;
            vFar = places(births, 2.8);
            float newest = floor(births);
            births = uTime * 4.0 / 70.0 - 0.24;
            vNear = -places(births, 1.95);
            vec4 farLuck, nearLuck, turnLuck;
            for (int i = 0; i < 4; i++) {
                vec3 back = luck(newest - float(i), 1.0);
                vec3 front = luck(floor(births) - float(i), -1.0);
                farLuck[i] = pack2(back.x, back.y);
                nearLuck[i] = pack2(front.x, front.y);
                turnLuck[i] = pack2(back.z, front.z);
            }
            vFarLuck = farLuck;
            vNearLuck = nearLuck;
            vTurnLuck = turnLuck;

            // The star flares gently as a beam swings past our side.
            vec3 way = vEyeB / CAMERA;
            float along = way.x * BEAM_TILT.x + way.z * BEAM_TILT.y;
            float ahead = way.y * sign(along);
            float flare = 1.0 + 6.0 * exp((abs(along) - 1.0) * mix(7.0, 16.0, smoothstep(-0.35, 0.25, ahead))) * clamp(abs(along) * 3.0, 0.0, 1.0);
            vPoles = vec4(normalize(vec2(dot(SPIN_AXIS, right), dot(SPIN_AXIS, up))), turns, flare);
        }
    """)

    val VELA_BEACON_FRAG = composeVela("""
        in vec3 vRay;
        in vec3 vRayB;
        flat in vec3 vEyeB;
        flat in vec3 vBeam;
        uniform mediump sampler2D uSoft;

        // Turns per second.
        const float WRECK_TURN = 1.0 / 390.0;
        // Distance per second that wisps travel outward in the ring.
        const float WISP_SPEED = 0.033;

        // Where a direction (beam frame, length 1) lies from the nearer of the two opposite beams.
        // x = cosine of the angle, y > 0 where the beam has yet to arrive.
        vec2 beamAngle(vec3 way) {
            float along = way.x * BEAM_TILT.x + way.z * BEAM_TILT.y;
            return vec2(abs(along), way.y * sign(along));
        }

        // Light on a surface: a soft rise as a beam arrives, a slower afterglow once it has passed.
        // A smaller tail makes the afterglow longer.
        float beamLight(vec2 a, float tail) {
            return exp((a.x - 1.0) * mix(tail, 16.0, smoothstep(-0.35, 0.25, a.y))) * sat(a.x * 3.0);
        }

        // Angle around the spin axis in turns, carried along by the slowly turning wreckage.
        // The tiny offset avoids atan(0, 0), which is undefined, right on the axis.
        float azimuth(vec3 b) {
            return atan(b.y, b.x + 1e-6) / TAU + vPoles.z - uTime * WRECK_TURN;
        }

        // Deep and saturated when dim, nearly white when bright.
        vec3 glowTone(vec3 c, float x) {
            return mix(c * c, mix(c, uAccent, 0.15 + 0.6 * smoothstep(0.9, 2.2, x)), sat(x));
        }

        // Light and shade of one sheet of filaments on top of col. cover = how much of it is there.
        // rays = shafts of light between clumps close to the star.
        void drawSheet(float side, int order, float cover, float rays, inout vec3 col) {
            float z;
            float age;
            vec3 rnd;
            findSheet(side, order, z, age, rnd);
            float t = (z - eye.z) / ray.z;
            vec2 p = eye.xy + ray.xy * t;
            vec2 drift = carried(side, age);
            vec2 w = p - drift;
            float tile = tiling(side);

            // The sheet curves around the star and swells in and out. Sines, because filtered noise moves in small steps.
            float swell = sin(w.x * 2.3 + w.y * 1.1 + rnd.x * TAU) + sin(w.y * 2.9 - w.x * 1.3 + rnd.y * TAU);
            float reach = dot(p, p);
            t += (swell * 0.07 - side * 0.16 * reach / (1.0 + 0.2 * reach)) / ray.z;
            p = eye.xy + ray.xy * t;
            vec3 b = eyeB + rayB * t;
            float r2 = dot(b, b);
            // Ends in a smooth zero, so nothing pops up when the nearly invisible rest is skipped.
            cover = cover * smoothstep(0.20, 0.90, r2) - 0.02;
            if (cover <= 0.0) return;

            vec2 uv = rot2(rnd.z * TAU) * (p - drift) * tile + rnd.xy;
            vec4 m = textureLod(uBake, uv, log2(max(t * pixelAngle * tile * 1024.0, 1.0)));
            col *= 1.0 - sat(m.r + m.g) * cover * 0.8;
            // Steeper than a square: the crisp heart of each thread stays, the veils between the threads go dark.
            vec3 thread = m.rga * m.rga * (0.45 + 1.1 * m.rga);
            float warm = side > 0.0 ? thread.x * 4.2 : thread.z * 4.2 + thread.x * 0.7;
            // Threads too faint to be seen in any light are skipped, again with a smooth zero.
            vec2 gas = vec2(warm, thread.y * 5.4) * cover / (0.25 + r2) - 0.006;
            if (max(gas.x, gas.y) <= 0.0) return;
            gas = max(gas, 0.0);

            // Every thread has its own depth, so the light reaches neighbours at different moments.
            vec2 a = beamAngle(normalize(b + rayB * (m.b * 0.5 - 0.25)));
            float lit = beamLight(a, 3.0) * (0.40 + rays);
            // The hot threads glow on until the next beam comes, brightest 35 degrees behind the last one.
            // The blue light goes with the beam.
            float ember = 0.5 + 0.17 * (2.0 * a.x * a.x - 1.0) - 0.94 * a.x * a.y;
            gas *= vec2(0.17 + 0.62 * ember + 0.75 * lit, 0.32 + 0.9 * lit * exp(5.0 * min(a.x - 1.0, 0.0)));
            col += glowTone(uSecondary, gas.x * 0.45) * gas.x * 5.0 + glowTone(uPrimary, gas.y * 0.8) * gas.y * 2.8;
        }

        // The equatorial plane: a sharp inner ring, a wide torus, and wisps gliding outward.
        float ringLight(vec3 fwd) {
            float hit = -eyeB.z / min(rayB.z, -0.05);
            vec3 q = eyeB + rayB * hit;
            float rho = length(q.xy) + 1e-4;
            if (rho > 0.75) return 0.0;
            float turn = azimuth(q);
            float lod = log2(max(hit * pixelAngle * 1024.0, 1.0));
            float flow = rho - uTime * WISP_SPEED;
            vec4 arcs = textureLod(uBake, vec2(turn, flow * 3.0), lod + 1.58);
            vec4 swirl = textureLod(uBake, vec2(turn * 2.0 + rho * 0.6, flow * 1.3), lod + 0.58);
            float light = exp(-square((rho - 0.17) / 0.011)) * (0.45 + 6.0 * swirl.r);
            light += exp(-square((rho - 0.40) / 0.065)) * (0.10 + 1.8 * arcs.r + 1.3 * swirl.g);
            light += smoothstep(0.15, 0.24, rho) * (1.0 - smoothstep(0.40, 0.72, rho)) * (2.9 * square(arcs.r) + 0.8 * swirl.r);
            // Particles streaming toward the viewer look brighter, and the passing beam lights the plane.
            float away = dot(eye + ray * hit, fwd) / rho;
            vec2 a = beamAngle(q / rho);
            light *= pow(1.0 + 0.45 * away, -2.5) * (0.25 + 2.2 * beamLight(a, 7.0) + 1.4 * exp((a.x - 1.0) * 90.0));
            return light / (1.0 + 0.22 * light);
        }

        // Two thin jets along the spin axis, bending as they travel, with knots streaming outward.
        float jetLight(vec2 uv, vec2 axis) {
            float along = dot(uv, axis);
            float far = abs(along);
            float bend = 0.16 * far * far * sin(far * 11.0 - uTime * 0.35 + (along > 0.0 ? 0.0 : 2.0));
            float x = (dot(uv, vec2(axis.y, -axis.x)) - bend) / (0.0035 + 0.030 * far);
            if (abs(x) > 3.0 || far > 1.1) return 0.0;
            float knots = textureLod(uBake, vec2(x * 0.045 + 0.62, far * 1.5 - uTime * 0.06), 1.5).r * 1.6;
            float light = (exp(-x * x) * 0.5 + exp(-x * x * 7.0)) * smoothstep(0.012, 0.05, far) * exp(-far * 6.5);
            return light * (0.25 + 2.4 * square(knots)) * (along > 0.0 ? 3.6 : 2.6);
        }

        // The bright heart of both beams: two narrow cones of light. beam = direction of one of them (right, up, forward).
        // x = the cone, y = its white-hot centre.
        vec2 beamCore(vec2 uv, vec3 beam, float pix) {
            if (dot(uv, beam.xy) < 0.0) beam = -beam;
            float span = length(beam.xy);
            float far = dot(uv, beam.xy) / span;
            // Distance from the star at which the beam passes this pixel.
            float s = far * CAMERA / max(LENS * span - far * beam.z, 0.02);
            float girth = max(0.0024, pix) + 0.042 * s * LENS / (CAMERA + s * beam.z);
            float x = (uv.x * beam.y - uv.y * beam.x) / (span * girth);
            if (abs(x) > 3.0) return vec2(0.0);
            float strength = 0.034 / (girth * (0.35 + 0.65 * span));
            return strength * vec2(0.60 * exp(-x * x - s * (0.4 + 1.6 * s)), 0.28 * exp(-x * x * 7.0 - s * 2.8));
        }

        // The star itself.
        vec3 starLight(vec2 uv, float pix, float flare) {
            vec2 arm = abs(uv);
            if (min(arm.x, arm.y) > 0.02 && dot(uv, uv) > 0.12) return vec3(0.0);
            float core = max(0.0085, pix * 1.3);
            float falloff = 1.0 / square(1.0 + dot(uv, uv) / (core * core));
            float bloom = 0.7 * exp(-length(uv) * 28.0);
            float thin = max(0.0014, pix * 0.8);
            float spikes = exp(-arm.y / thin) / (1.0 + square(arm.x * 24.0)) + exp(-arm.x / thin) / (1.0 + square(arm.y * 24.0));
            return uPrimary * bloom * flare + uAccent * falloff * falloff * 12.0
                + mix(uPrimary, uAccent, 0.45) * (spikes * 1.1 + falloff * 6.0) * flare;
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            vec2 uv = pBase - vec2(0.0, 0.12 * portraitBias());
            float pix = pixelSize();
            pixelAngle = pix / LENS;
            float reach = length(vRay);
            eye = vEye;
            ray = vRay / reach;
            eyeB = vEyeB;
            rayB = vRayB / reach;

            vec2 sky = ray.xy / ray.z * LENS - PLANE_X.xy * uTime * 0.013;
            vec3 col = uBg * 0.25;
            col += starPlane(sky, 24.0, 3.0, 0.90, uTime);
            col += starPlane(sky * 0.98 + 0.31, 44.0, 19.0, 0.94, uTime);

            // The halves of the soft layer, read a little inside their borders.
            vec2 border = 1.5 / vec2(textureSize(uSoft, 0));
            vec2 half1 = clamp(vUv, border * 2.0, 1.0 - border * 2.0) * 0.5;
            vec2 thin = textureLod(uSoft, vec2(half1.x, vUv.y), 0.0).xy;
            vec4 behind = textureLod(uSoft, half1 + vec2(0.5, 0.0), 0.0);
            vec4 before = textureLod(uSoft, half1 + 0.5, 0.0);

            vec2 core = beamCore(uv, vBeam, pix);
            // The beams are dimmer behind the clock.
            float clock = smoothstep(0.30, 0.50, pBase.y) * (1.0 - smoothstep(0.30, 0.75, abs(pBase.x)));
            float glow = (thin.x + core.x) * (1.0 - 0.375 * clock) * (1.0 - 0.6 * smoothstep(0.10, 0.70, -pBase.y));
            for (int i = 3; i >= 0; i--) {
                if (behind[i] > 0.02) drawSheet(1.0, i, behind[i], thin.y, col);
            }

            glow /= 1.0 + 0.45 * glow;
            float ring = ringLight(-eye / CAMERA);
            // Bright gas hides some of what lies behind it, so blue and red stay separate instead of mixing to pink.
            col /= 1.0 + 0.5 * glow + 0.9 * ring;
            col += glowTone(uPrimary, glow * 0.9) * glow;
            col += glowTone(uPrimary, ring * 0.45) * ring * 1.6;
            float jet = jetLight(uv, vPoles.xy);
            col += glowTone(uPrimary, jet) * jet;
            col += starLight(uv, pix, vPoles.w) + mix(uPrimary, uAccent, 0.6) * core.y;

            for (int i = 0; i < 4; i++) {
                if (before[i] > 0.02) drawSheet(-1.0, i, before[i], thin.y, col);
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)

    /**
     * Kepler Dawn
     * Earth from low orbit, filmed at dawn: scattered light in the air, clouds with relief and
     * shadows, land, sea and sun glint, cities with their road webs, storms with lightning, and a
     * slowly turning hurricane. The aurora is integrated exactly along each ray through one curtain
     * that rides with the ground, so its bands never slip.
     */
    val KEPLER_DAWN_VERT = AetherShaders.vertex("""
        const float TAU = 6.28318530;
        const float ALT = 0.30;      // camera height in planet radii

        out vec3 vRay;               // line of sight, not normalised
        flat out vec4 vLight;        // xyz: where the light comes from, w: how far the Earth has turned
        flat out vec2 vTurned;       // cosine and sine of that angle
        flat out vec4 vDisc;         // xyz: where the sun's disc stands, w: how much of it is up
        flat out vec4 vSunCol;       // w: exposure
        flat out vec2 vSunAt;        // the disc on the screen
        flat out vec3 vScatter;      // colour the air scatters
        flat out vec3 vExt;          // light one vertical column of air takes away

        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);

            // What the air scatters (primary) and what survives a long path (accent).
            vScatter = max(pow(uPrimary / max(max(uPrimary.r, uPrimary.g), max(uPrimary.b, 0.05)), vec3(1.5)), vec3(0.17));
            vec3 lost = -log(clamp(uAccent, 0.08, 0.98));
            vExt = 0.010 + 0.130 * pow(lost / max(max(lost.r, lost.g), max(lost.b, 0.30)), vec3(0.80));

            // Camera: level with the horizon, then pitched down and rolled for a sweeping limb. Tall phones
            // get a wider lens so night, sunrise and day all fit across.
            float shortEdge = max(min(uResolution.x, uResolution.y), 1.0);
            float tall = smoothstep(1.0, 2.0, uResolution.y / max(uResolution.x, 1.0));
            float focal = mix(1.10, 0.90, tall);
            float dip = acos(1.0 / (1.0 + ALT));
            float pitch = -dip - atan(mix(0.05, 0.22, tall) / focal) + uParallax.y * 0.035;
            float yaw = uParallax.x * 0.055 + 0.012 * sin(uTime * 0.083);
            mat2 roll = mat2(0.97803, -0.20846, 0.20846, 0.97803);
            vec3 camF = vec3(sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch));
            vec3 camR = vec3(cos(yaw), 0.0, sin(yaw));
            vec3 camU = cross(camR, camF);
            vec2 uv = roll * (((vUv - 0.5) * uResolution / shortEdge - uOffset) / max(uZoom, 0.35));
            vRay = uv.x * camR + uv.y * camU + focal * camF;

            // The sun rises and sinks around the limb. Its light comes from a little higher than its disc,
            // which widens the band of low golden light.
            float rise = 0.045 + 0.055 * sin((uTime + 22.0) * TAU / 156.0);
            const float AZ = 0.40;
            const float SIDE = 1.20;
            float lift = rise + 0.38 - dip;
            vLight = vec4(sin(SIDE) * cos(lift), sin(lift), -cos(SIDE) * cos(lift), uTime * 0.016);
            vTurned = vec2(cos(vLight.w), sin(vLight.w));
            vDisc = vec4(sin(AZ) * cos(rise - dip), sin(rise - dip), -cos(AZ) * cos(rise - dip), smoothstep(-0.004, 0.012, rise));
            vec3 sc = vec3(dot(vDisc.xyz, camR), dot(vDisc.xyz, camU), dot(vDisc.xyz, camF));
            vSunAt = (sc.xy / max(sc.z, 0.1) * focal) * roll;
            vec3 white = mix(vec3(1.0), uAccent, 0.06);
            // With the sun behind the Earth the camera opens up: more stars, more cities, brighter clouds.
            vSunCol = vec4(mix(uAccent * vec3(1.0, 0.70, 0.42), white, smoothstep(0.0, 0.05, rise)),
                1.0 + 0.75 * (1.0 - smoothstep(-0.008, 0.016, rise)));
        }
    """)

    // Everything here is smooth or cut to shape later. The aurora: x = the green of its lower part, y = the crimson
    // and violet of its crown. The land: z = continents, whose shore is one contour of this value, w = lit slopes.
    internal val KEPLER_DAWN_SOFT = SoftLayer(2, composeWithMap("""
        const float ALT = 0.30;
        const float CLOUD_TOP = 1.00279;
        in vec3 vRay;
        flat in vec4 vLight;
        flat in vec2 vTurned;

        const vec3 AHEAD = vec3(0.342898, 0.0, -0.939373);
        const vec3 SIDE = vec3(0.939373, 0.0, 0.342898);

        // Continents, broken up into bays, capes and islands. footprint = what one pixel covers, in radians.
        vec2 landAt(vec3 n, float footprint, bool day) {
            vec3 e = vec3(dot(n, SIDE), n.y, dot(n, AHEAD));
            vec3 rn = vec3(e.x, vTurned.x * e.y - vTurned.y * e.z, vTurned.y * e.y + vTurned.x * e.z);
            float cont = noise3(rn * 2.7 + 80.6) * 0.62 + noise3(rn * 6.1 + 94.6) * 0.28;
            vec2 q = vec2(e.x, atan(e.z, max(e.y, 0.2)) + vLight.w) * 13.0 + vec2(111.1, 54.3);
            float wide = 13.0 * footprint;
            float slope = 0.0;
            float a = 0.15;
            const mat2 NEXT = mat2(1.30, 1.67, -1.67, 1.30);
            vec2 toward = vec2(0.13, 0.13);
            for (int i = 0; i < 6; i++) {
                float shown = a * (1.0 - smoothstep(0.25, 0.55, wide));
                if (shown <= 0.0) break;
                vec2 h = noise4(q).rg;
                cont += shown * (h.x - 0.5 + 0.8 * (0.33 - abs(h.y - 0.5)) - 0.10);
                if (day) {
                    vec2 k = noise4(q + toward).rg;
                    slope += shown * (h.x - k.x + 0.8 * (abs(k.y - 0.5) - abs(h.y - 0.5)));
                }
                q = NEXT * q + vec2(7.3, 3.1);
                toward = NEXT * toward / 2.116;
                wide *= 2.116;
                a *= 0.72;
            }
            return vec2(cont, slope);
        }

        // Aurora sheet at a point: x = distance from the folded sheet in sheet widths, y = place along it.
        // Folds and rays ride on one drift, and that drift is the ground's own speed along the oval, so the
        // curtain and the Earth below it move as one.
        const vec3 ARC_E1 = vec3(-0.59798, 0.47348, 0.64671);
        const vec3 ARC_E2 = vec3(-0.10297, 0.75480, -0.64783);
        const vec3 ARC_POLE = vec3(0.79487, 0.45398, 0.40260);
        const float ARC = 0.25;       // the oval lies this far on our side of the great circle, in front of the limb
        const float DRIFT = 0.0142;   // the ground's speed times the cosine between the two axes of rotation
        const float SHEET = 0.0050;   // half width of the curtain

        vec2 sheetAt(vec3 p, float t) {
            float s = atan(dot(p, ARC_E1), dot(p, ARC_E2)) - t * DRIFT;
            float sway = sin(s * 9.0 + 0.031 * t);
            float fold = 0.034 * sway + 0.010 * sin(s * 29.0 + 1.1 * sway - 0.043 * t);
            return vec2((dot(p, ARC_POLE) / length(p) - ARC - fold) / SHEET, s);
        }

        // Running total of light across a sheet, so each step adds its exact share however thin the sheet is.
        float across(float q) {
            return q / sqrt(1.0 + q * q);
        }

        // Mean light between two points that lie a and b sheet widths from the sheet.
        float between(float a, float b) {
            float d = abs(b - a) < 1e-3 ? 1e-3 : b - a;
            return (across(a + d) - across(a)) / d;
        }

        vec2 aurora(vec3 ro, vec3 rd, float b, float nearest, float px) {
            const float TOP = 1.13;
            const float SLAB = 0.068;
            float t = uTime;
            float reach = TOP * TOP - nearest;
            if (reach < 0.0 || b > 0.0) return vec2(0.0);
            float dn = dot(rd, ARC_POLE);
            dn = abs(dn) < 1e-4 ? 1e-4 : dn;
            float on = dot(ro, ARC_POLE) - ARC * 1.07;
            float ta = (-SLAB - on) / dn;
            float tb = (SLAB - on) / dn;
            float t0 = max(min(ta, tb), -b - sqrt(reach));
            // Nothing glows below the hem, so rays toward the ground can stop there.
            float below = 1.016 * 1.016 - nearest;
            float t1 = min(max(ta, tb), below > 0.0 ? -b - sqrt(below) : -b + sqrt(reach));
            if (t1 <= t0) return vec2(0.0);
            const int N = 20;
            float at = t0;
            vec2 q0 = sheetAt(ro + rd * at, t);
            vec2 sum = vec2(0.0);
            for (int i = 0; i < N; i++) {
                // Far from the curtain leap toward it, beside it share out the steps that are left.
                float dt = max((t1 - at) / float(N - i), (abs(q0.x) - 5.0) * SHEET * 0.7);
                dt = min(dt, t1 - at);
                vec2 q1 = sheetAt(ro + rd * (at + dt), t);
                // Only the steps that touch the sheet need the map. Each is split where the ray meets it.
                if (q0.x * q1.x < 0.0 || min(abs(q0.x), abs(q1.x)) < 7.0) {
                    float f = q0.x * q1.x < 0.0 ? q0.x / (q0.x - q1.x) : (abs(q0.x) < abs(q1.x) ? 0.0 : 1.0);
                    float hit = at + dt * f;
                    vec2 q = sheetAt(ro + rd * hit, t);
                    float share = dt * (f * between(q0.x, q.x) + (1.0 - f) * between(q.x, q1.x));
                    vec3 p = ro + rd * hit;
                    float r = length(p);
                    float s = q.y;
                    // Blur the rays over the stretch of curtain this step runs through, or grazed folds show ripples.
                    float along = abs(q1.y - q0.y) * min(1.0, 2.5 / max(abs(q1.x - q0.x), 1e-3));
                    float lod = log2(max(hit * px * 5500.0, along * 2300.0));
                    float ray = textureLod(uBake, vec2(s * 5.0, 0.37 + t * 0.0030), max(lod, 1.5)).r;
                    float fine = textureLod(uBake, vec2(s * 13.0, 0.71 + t * 0.0040), max(lod + 1.4, 1.5)).r;
                    // A continuous bright hem, with rays of uneven height standing on it.
                    float rays = smoothstep(0.26, 0.60, ray) * (0.45 + 0.9 * smoothstep(0.32, 0.58, fine));
                    float up = r - 1.021;
                    float body = smoothstep(-0.004, 0.005, up) * (1.0 - smoothstep(0.06, 0.105, up))
                        * (0.60 * exp(-max(up, 0.0) / 0.011) * (0.45 + 0.55 * smoothstep(0.24, 0.50, ray)) + rays * exp(-max(up, 0.0) / (0.007 + 0.026 * rays)));
                    float dark = 1.0 - smoothstep(-0.26, -0.04, dot(p, vLight.xyz) / r);
                    float crown = smoothstep(0.010, 0.050, up);
                    sum += vec2(1.0 - crown, crown) * (body * share * dark);
                }
                q0 = q1;
                at += dt;
                if (at >= t1) break;
            }
            return sum * 90.0;
        }

        void main() {
            vec3 rd = normalize(vRay);
            vec3 ro = vec3(uParallax.x * 0.02, 1.0 + ALT, 0.0);
            float px = 2.0 * pixelSize() / length(vRay);
            float b = dot(ro, rd);
            float nearest = dot(ro, ro) - b * b;
            vec2 land = vec2(0.0);
            if (nearest < 1.01 && b < 0.0) {
                float hit = -b - sqrt(max(CLOUD_TOP * CLOUD_TOP - nearest, 0.0));
                vec3 n = (ro + rd * hit) / CLOUD_TOP;
                land = landAt(n, px * hit / max(-dot(rd, n), 0.1), dot(n, vLight.xyz) > -0.05);
            }
            fragColor = vec4(aurora(ro, rd, b, nearest, px), land);
        }
    """))

    val KEPLER_DAWN_FRAG = composeWithMap("""
        uniform mediump sampler2D uSoft;
        in vec3 vRay;
        flat in vec4 vLight;
        flat in vec2 vTurned;
        flat in vec4 vDisc;
        flat in vec4 vSunCol;
        flat in vec2 vSunAt;
        flat in vec3 vScatter;
        flat in vec3 vExt;

        const float ALT = 0.30;      // camera height in planet radii
        const float AIR = 0.0031;    // height over which the air thins by e; enlarged so the blue rim reads
        const float CLOUD_TOP = 1.0 + 0.9 * AIR;
        const float SUN = 11.0;
        // Our flight over the ground: along AHEAD, with SIDE to the right.
        const vec3 AHEAD = vec3(0.342898, 0.0, -0.939373);
        const vec3 SIDE = vec3(0.939373, 0.0, 0.342898);
        // The low sun shines along the diagonal of the ground coordinates, and so along that of the map.
        const vec2 SUNWARD = vec2(0.70711, 0.70711);

        // Air between a point and the sun, in units of one vertical column (Chapman function).
        // h = height in air scale heights, c = cosine of the sun's angle from the zenith.
        float airToSun(float h, float c) {
            float x = 1.0 / AIR + h;
            float k = sqrt(1.5708 * x);
            float above = exp(-h) * k / ((k - 1.0) * abs(c) + 1.0);
            if (c >= 0.0) return above;
            float low = x * sqrt(max(1.0 - c * c, 0.0));
            return 2.0 * sqrt(1.5708 * low) * exp(min(1.0 / AIR - low, 30.0)) - above;
        }

        // Angle whose tangent is q, for -1 to 1.
        float angleOf(float q) {
            float s = q * q;
            return q * (0.999215 + s * (-0.321182 + s * (0.146277 - s * 0.038993)));
        }

        // A hurricane seen from above, v away from its eye: cloud bands winding into a dense middle. Everything
        // lives in the logarithm of the distance, where a spiral is a straight line. vx, vy = one pixel's steps.
        const float STORM = 0.105;   // radius in radians

        // Reads the map wound round the eye: spiral = (turns, logarithm of the distance), wind = how both run on the map.
        vec4 wound(vec2 spiral, vec2 dx, vec2 dy, mat2 wind, vec2 start) {
            return textureGrad(uBake, wind * spiral + start, wind * dx, wind * dy);
        }

        // The broad shape alone: smooth and unbroken round the eye, two loose arms further out. x = height, y = how far out.
        vec2 stormDeck(vec2 at, float band, float seed) {
            float r = exp(at.y);
            float outer = smoothstep(0.30, 0.85, r + 0.35 * band);
            float arm = 0.5 + 0.5 * cos(TAU * 2.0 * at.x - 5.0 * at.y + 7.0 * band + seed * 9.0);
            return vec2(mix(0.86 + 0.16 * (arm - 0.5), 0.34 + 0.34 * arm * (1.0 - smoothstep(0.9, 1.6, r)), outer) + band * mix(0.14, 0.42, outer), outer);
        }

        // x = height of the clouds, y = how much they face the sun, z = shadow of higher ones.
        vec3 hurricane(vec2 v, vec2 vx, vec2 vy, float seed) {
            float r2 = max(dot(v, v), 1e-7);
            float r1 = sqrt(r2);
            // From a step on the ground to a step in (turns, logarithm of the distance).
            mat2 toSpiral = mat2(-v.y / TAU, v.x, v.x / TAU, v.y) / r2;
            vec2 dx = toSpiral * vx;
            vec2 dy = toSpiral * vy;
            vec2 at = vec2(atan(v.y, v.x) / TAU + uTime * 0.0026, log(r1 / STORM));   // the storm turns, its arms trailing
            // Broad, uneven bands; then cloud streets along them; then puffs. Whole turns, so the map closes round the eye.
            const mat2 BANDS = mat2(2.0, 2.0, 0.30, -0.80);
            const mat2 STREETS = mat2(5.0, 6.0, 0.9, -2.4);
            const mat2 PUFFS = mat2(-12.0, 4.0, 2.47, 3.07);
            float band = wound(at, dx, dy, BANDS, vec2(seed, 0.0)).r - 0.42;
            float street = wound(at, dx, dy, STREETS, vec2(0.0, seed)).r - 0.42;
            vec4 puffs = wound(at, dx, dy, PUFFS, vec2(0.0, seed));
            vec2 deck = stormDeck(at, band, seed);
            float outer = deck.y;
            // The broad shape a step nearer to the sun: higher there means shadow here.
            vec2 next = at + toSpiral * SUNWARD * min(0.0100, 0.3 * r1);
            float rise = stormDeck(next, wound(next, dx, dy, BANDS, vec2(seed, 0.0)).r - 0.42, seed).x - deck.x;
            float f = deck.x + street * mix(0.30, 0.12, outer) + (puffs.g - 0.47) * mix(0.12, 0.64, outer);
            // The eye: a bowl with a sloping wall, and a few low curls of cloud over the sea at its bottom.
            float bowl = smoothstep(0.020, 0.165, r1 / STORM + 0.05 * band);
            f *= mix(0.42 + 0.30 * street, 1.0, bowl);
            // The puffs' relief turns with them round the eye.
            float facing = dot(v, SUNWARD) / r1;
            float slope = facing * ((puffs.b - 0.5) * mix(0.5, 2.2, outer) - 1.6 * bowl * (1.0 - bowl)) + street * mix(1.6, 0.5, outer) - 3.0 * rise;
            return vec3(f, slope, smoothstep(0.03, 0.20, rise));
        }

        void main() {
            vec2 pBase = toCentered(vUv);
            vec3 rd = normalize(vRay);
            vec3 ro = vec3(uParallax.x * 0.02, 1.0 + ALT, 0.0);
            vec3 sunL = vLight.xyz;
            float px = pixelSize() / length(vRay);
            vec3 white = mix(vec3(1.0), uAccent, 0.06);
            vec4 soft = texture(uSoft, vUv);

            float b = dot(ro, rd);
            float nearest = dot(ro, ro) - b * b;
            bool ground = nearest < CLOUD_TOP * CLOUD_TOP && b < 0.0;

            // Ground coordinates, taken for every pixel so texture footprints are known outside branches.
            float tHit = -b - sqrt(max(CLOUD_TOP * CLOUD_TOP - nearest, 0.0));
            vec3 n = (ro + rd * tHit) / CLOUD_TOP;
            vec3 e = vec3(dot(n, SIDE), n.y, dot(n, AHEAD));
            vec2 g = vec2(e.x, angleOf(e.z / max(e.y, 0.2)));
            vec2 gx = dFdx(g);
            vec2 gy = dFdy(g);
            float mu = dot(n, sunL);

            vec3 col = vec3(0.0);
            if (ground) {
                // On the turning Earth: w unrolled, rn as a point of the sphere.
                vec2 w = vec2(g.x, g.y + vLight.w);
                vec3 rn = vec3(e.x, vTurned.x * e.y - vTurned.y * e.z, vTurned.y * e.y + vTurned.x * e.z);
                float night = 1.0 - smoothstep(-0.10, 0.05, mu);

                // Now and then a hurricane comes over the horizon.
                const float EVERY = 1.70;
                float which = floor(w.y / EVERY);
                vec2 v = vec2(g.x - 0.045 - 0.06 * sin(which * 2.4), w.y - (which + 0.29) * EVERY) * (1.0 + 0.25 * sin(which * 1.7));
                float fromEye = length(v) / STORM;
                float inStorm = 1.0 - smoothstep(0.95, 1.6, fromEye);

                float broken = smoothstep(0.40, 0.68, noise3(rn * 6.3 + 23.0));
                float base = 0.0;
                float field = 0.0;
                float slope = 0.0;
                float shadow = 0.0;
                float ripple = 0.42;
                if (inStorm < 1.0) {
                    // Weather: broad systems, folded decks, then puffs. Two views of the map of systems trade
                    // places from region to region, so no front comes back.
                    float bias = 0.60 * (noise3(rn * 2.3 + 94.5) - 0.60) + 0.20 * (noise3(rn * 5.1 + 114.5) - 0.5);
                    float swap = smoothstep(0.38, 0.62, noise3(rn * 1.9 + 57.0));
                    float big = 0.0;
                    if (swap < 1.0) big += (1.0 - swap) * textureGrad(uBake, w + vec2(0.13, 0.0), gx, gy).r;
                    if (swap > 0.0) big += swap * textureGrad(uBake, w.yx * vec2(1.31, -1.31) + vec2(0.0, 0.61), gx.yx * 1.31, gy.yx * 1.31).r;
                    // Turning a layer round the diagonal keeps its relief lit from the same side.
                    vec4 mid = textureGrad(uBake, w * 5.0 + vec2(0.4, 0.0), gx * 5.0, gy * 5.0);
                    vec4 fine = textureGrad(uBake, w.yx * 14.0 + vec2(0.3, 0.7), gx.yx * 14.0, gy.yx * 14.0);
                    // Some decks are smooth sheets, others break into fields of small cumulus.
                    float k3 = mix(0.18, 0.44, broken);
                    float k4 = mix(0.20, 0.38, broken);
                    ripple = mid.r;
                    base = big + (mid.r - 0.42) * 0.36 + bias;
                    field = base + (mid.g - 0.47) * k3 + (fine.g - 0.47) * k4;
                    slope = (mid.b - 0.5) * k3 * 4.5 + (fine.b - 0.5) * k4 * 4.0;
                    if (mu > -0.03) {
                        // The lower the sun, the longer the shadows of the higher decks.
                        vec2 toward = SUNWARD * 0.0016 / (max(mu, 0.0) + 0.08);
                        vec4 above = textureGrad(uBake, (w + toward) * 5.0 + vec2(0.4, 0.0), gx * 8.0, gy * 8.0);
                        float over = big + (above.r - 0.42) * 0.36 + (above.g - 0.47) * k3 + bias;
                        shadow = smoothstep(0.02, 0.22, over - max(field, 0.48)) * (1.0 - inStorm);
                    }
                }
                if (inStorm > 0.0) {
                    vec3 storm = hurricane(v, gx, gy, which * 0.37);
                    field = mix(field, storm.x, inStorm);
                    slope = mix(slope, storm.y, inStorm);
                    shadow += storm.z * inStorm;
                    base = mix(base, mix(0.76, 0.60, smoothstep(0.35, 0.80, fromEye)), inStorm);
                    broken = mix(broken, 1.0, inStorm);
                }

                float cloud = smoothstep(mix(0.42, 0.49, broken), mix(0.66, 0.57, broken), field);
                float opacity = 1.0 - exp(-cloud * 3.5);
                // Low light brings out every slope.
                slope *= mix(1.0, 0.36 / (max(mu, 0.0) + 0.15), smoothstep(-0.05, 0.05, mu));
                float relief = clamp(0.64 + slope * (1.0 - 0.4 * smoothstep(0.56, 0.80, base)), 0.12, 2.0);
                relief *= 0.62 + 0.55 * smoothstep(0.50, 0.95, field);

                vec3 ambient = vScatter * 0.24 * smoothstep(-0.20, 0.20, mu);
                vec3 moon = mix(vScatter, vec3(0.8), 0.70) * 0.20 * exp(-shadow * 1.6);
                vec3 surf = ambient * 0.12 + moon * 0.06;
                vec3 deck = (ambient * (0.45 + 0.55 * cloud) + moon * mix(mix(0.50, 0.15, inStorm), mix(1.10, 1.30, inStorm), smoothstep(0.48, 0.88, field))) * (0.30 + 0.80 * relief);

                float cont = soft.z;
                float land = smoothstep(0.440, 0.452, cont);
                if (mu > -0.10) {
                    vec3 sunAt = exp(-vExt * airToSun(0.9, mu + 0.01) * mix(3.0, 1.0, smoothstep(0.0, 0.18, mu))) * white;
                    float direct = 0.62 * max(mu + 0.02, 0.0) / (max(mu, 0.0) + 0.17) * smoothstep(-0.03, 0.15, mu);
                    float lightIn = direct * exp(-shadow * 2.6);
                    // The last sunlight only catches the cloud tops, and it is deep gold turning to red.
                    vec3 embers = uAccent * mix(vec3(1.0, 0.46, 0.32), vec3(1.0, 0.86, 0.62), smoothstep(-0.06, 0.09, mu))
                        * smoothstep(-0.09, 0.02, mu) * (1.0 - smoothstep(0.04, 0.17, mu));
                    float own = exp(-2.0 * smoothstep(0.15, 0.90, -slope));
                    deck += 0.92 * SUN * sunAt * lightIn * relief * own + embers * relief * (0.35 + 0.65 * cloud) * 0.42;

                    if (opacity < 0.97) {
                        vec3 forest = uSecondary * 0.05 + uAccent * 0.045;
                        vec3 desert = uAccent * 0.40;
                        vec3 soil = mix(forest, desert, smoothstep(0.42, 0.66, noise3(rn * 7.3 + 51.0) + (cont - 0.50) * 1.2 + soft.w * 1.5));
                        vec3 sea = uPrimary * 0.075 + uBg;
                        surf += mix(sea, soil * clamp(0.9 + soft.w * 7.0, 0.35, 1.7), land) * sunAt * lightIn * SUN;
                        float facing = max(dot(n, normalize(vDisc.xyz - rd)), 0.0);
                        float spec = (0.55 * pow(facing, 300.0) + 0.45 * pow(facing, 36.0)) * (0.7 + 1.1 * (ripple - 0.25)) * (1.0 - land);
                        surf += sunAt * spec * 6.0 * smoothstep(-0.02, 0.10, mu) * exp(-shadow * 2.0);
                    }
                }

                // City lights
                float peopled = night * (1.0 - inStorm);
                if (peopled > 0.0 && cont > 0.42) {
                    // Each region shows the map of lights turned or mirrored in its own way, with empty land between.
                    float turned = noise3(rn * 3.7 + 41.0) - 0.5;
                    float mirrored = noise3(rn * 4.3 + 63.0) - 0.5;
                    peopled *= smoothstep(0.20, 0.52, noise3(rn * 5.3 + 143.3)) * smoothstep(0.0, 0.03, abs(turned)) * smoothstep(0.0, 0.03, abs(mirrored));
                    mat2 lay = turned > 0.0 ? mat2(2.48, 1.86, -1.86, 2.48) : mat2(2.9, 0.0, 0.0, 2.9);
                    if (mirrored > 0.0) lay = mat2(-lay[0].x, lay[0].y, -lay[1].x, lay[1].y);
                    vec2 at = lay * w + 0.27;
                    vec2 ax = lay * gx;
                    vec2 ay = lay * gy;
                    vec3 amber = mix(uAccent, vec3(1.0, 0.62, 0.26), 0.35) * vec3(1.0, 0.82, 0.60);
                    // Most towns burn sodium orange, some regions have gone over to white lamps.
                    vec3 lampTint = mix(amber, vec3(0.95, 0.93, 0.90), 0.35 * smoothstep(0.03, 0.10, mirrored));
                    float glow = textureLod(uBake, at, 0.5 * log2(max(dot(ax, ax), dot(ay, ay))) + 12.6).a;
                    float haze = glow * glow * smoothstep(0.42, 0.50, cont) * peopled;
                    deck += lampTint * haze * (0.5 + 0.5 * relief) * 9.0;     // a city lights the cloud above it from below
                    vec3 city = lampTint * haze * 0.8;
                    if (opacity < 0.97) {
                        float lamps = textureGrad(uBake, at, ax, ay).a;
                        // People live by the sea: at night the lights draw the coastline.
                        float shore = exp(-square((cont - 0.460) / 0.016));
                        if (shore > 0.02) lamps = max(lamps * (0.94 + 0.20 * shore), shore * 0.95 * textureGrad(uBake, at * 2.0 + 0.11, ax * 2.0, ay * 2.0).a);
                        city += mix(lampTint, vec3(1.0, 0.92, 0.80), lamps * lamps * 0.8) * lamps * lamps * 5.0 * land * peopled;
                    }
                    surf += city * exp(-cloud * 2.2);
                }

                if (night > 0.0 && base > 0.47) {
                    // Lightning deep inside the night's thickest clouds: each cell has its own slow schedule, and
                    // two soft pulses light the cloud from within.
                    vec2 cell = w * 9.0;
                    vec2 id = floor(cell);
                    vec4 rnd = cellRandom(id);
                    float rate = 0.11 + 0.05 * rnd.x;
                    float beat = uTime * rate + rnd.y * 40.0;
                    vec4 now = cellRandom(id + floor(beat) * vec2(37.0, 11.0));
                    float first = fract(beat) / rate / 0.60;
                    float second = max(first - 1.7, 0.0) * 1.2;
                    float flash = step(0.45, now.z) * (first * first * exp(2.0 - 2.0 * first) + 0.55 * second * second * exp(2.0 - 2.0 * second));
                    vec2 to = cell - id - 0.25 - 0.5 * now.xy;
                    // The light comes from inside the storm: broad cloud decides where, thin places glow brighter.
                    float d2 = dot(to, to);
                    float bolt = flash * night * smoothstep(0.47, 0.60, base) * (0.60 * exp(-d2 * 200.0) + 0.36 * square(max(1.0 - 4.0 * sqrt(d2), 0.0)));
                    deck += mix(vec3(0.75, 0.82, 1.0), vScatter, 0.35) * bolt * (0.55 + 0.45 * relief) * (1.25 - 0.75 * smoothstep(0.55, 0.90, field)) * 1.5;
                }
                col = mix(surf, deck, opacity);
            } else {
                // Stars, thickening into the grainy band of the Milky Way with its dark dust lanes.
                const vec3 POLE = vec3(-0.7136, -0.6066, 0.3504);
                float off = dot(rd, POLE);
                float haze = 0.0;
                if (abs(off) < 0.36) {
                    float dust = 0.6 * noise3(rd * 9.0 + 5.0) + 0.4 * noise3(rd * 23.0 + 9.0);
                    haze = exp(-square(off / 0.16)) * (1.0 - 0.9 * smoothstep(0.42, 0.62, dust + 0.16 * exp(-square(off / 0.05))));
                    col += mix(vec3(0.72, 0.80, 1.0), uAccent, 0.4) * haze * (0.35 + 0.65 * noise3(rd * 60.0)) * 0.045;
                }
                col += starSphere(rd, 32.0, 3.0, 0.92, uTime, px) * 1.1;
                col += starSphere(rd, 60.0, 9.0, 0.88, uTime, px) * 0.55;
                col += starSphere(rd, 110.0, 5.0, 0.92 - 0.50 * haze, uTime, px) * (0.25 + 0.35 * haze);
            }

            // Air: light scattered toward the camera along the ray, and what it lets through.
            float top = 1.0 + 6.5 * AIR;
            float inTop = top * top - nearest;
            if (inTop > 0.0 && b < 0.0) {
                float cosV = ground ? -dot(rd, n) : 0.0;
                float grazed = 1.0 - smoothstep(0.24, 0.32, cosV);
                float seen = 0.0;
                vec3 glowAir = vec3(0.0);
                if (grazed > 0.0) {
                    float t0 = -b - sqrt(inTop);
                    // Just above the ground the far half of the path fades in, or the edge would show steps.
                    float clear = (sqrt(nearest) - CLOUD_TOP) / (-b * px);
                    float t1 = ground ? tHit : -b + sqrt(inTop) * smoothstep(0.0, 3.0, clear);
                    float dt = (t1 - t0) / 10.0;
                    for (int i = 0; i < 10; i++) {
                        vec3 p = ro + rd * (t0 + (float(i) + 0.5) * dt);
                        float r = length(p);
                        float h = max((r - 1.0) / AIR, 0.0);
                        float air = exp(-h) * dt / AIR;
                        glowAir += air * exp(-vExt * (seen + 0.5 * air + airToSun(h, dot(p, sunL) / r)));
                        seen += air;
                    }
                }
                if (grazed < 1.0) {
                    // Looking down steeply, the sun stands equally high all along the ray, and the sum has a closed form.
                    const float DENSITY = 0.40657;   // at the cloud tops
                    float muAir = mu - AIR / cosV * (dot(rd, sunL) + cosV * mu);
                    vec3 k = vExt * (1.0 / cosV + airToSun(0.0, muAir));
                    float steep = DENSITY / cosV;
                    glowAir = mix((1.0 - exp(-k * DENSITY)) / (k * cosV), glowAir, grazed);
                    seen = mix(steep, seen, grazed);
                }
                float cosS = dot(rd, vDisc.xyz);
                float rayleigh = 0.06 * (1.0 + cosS * cosS);
                const float G = 0.80;
                float mie = 0.08 * (1.0 - G * G) / pow(1.0 + G * G - 2.0 * G * cosS, 1.5);
                glowAir *= (vScatter * 0.130 * rayleigh + white * 0.007 * mie) * 14.0;
                col = col * exp(-vExt * seen) + glowAir;
            }

            // Airglow: a thin, faint shell of light that outlines the night side.
            float edge = sqrt(max(nearest, 0.0)) - 1.0;
            if (b < 0.0 && edge < 0.03) {
                float shell = exp(-square((edge - 0.0155) / 0.0030)) + 0.35 * (1.0 - smoothstep(0.010, 0.0155, edge)) * (ground ? 0.25 : 1.0);
                col += mix(uSecondary, uAccent, 0.45) * shell * 0.085;
            }

            // Oxygen glows green low down; the thin air above it glows crimson and violet.
            col += uSecondary * vec3(1.0, 1.0, 0.62) * soft.x
                + mix(uPrimary, vec3(uAccent.r, 0.18 * uAccent.g, 0.40 * uPrimary.b), 0.62) * soft.y;
            col *= vSunCol.w;

            // Sun, seen through the same air
            if (vDisc.w > 0.0) {
                vec2 d = pBase - vSunAt;
                float dist = length(d) + 1e-4;
                float flare = 0.00075 / (dist * dist + 0.00008) + 0.055 * exp(-dist * 5.0);
                if (dist < 0.6) {
                    // Diffraction spikes of a small aperture: rays of constant width and uneven length.
                    float turn = atan(d.y, d.x) / TAU * 18.0 + 0.3;
                    float len = 0.45 + 0.40 * hash11(mod(floor(turn), 18.0) + 3.0);
                    float gap = abs(fract(turn) - 0.5) * TAU / 18.0 * dist;
                    flare += 0.70 * exp(-gap * gap / (0.0000040 + 0.000012 * dist)) * exp(-dist * 9.0 / len) * len * (1.0 - smoothstep(0.4, 0.6, dist));
                }
                float streak = exp(-abs(d.y) * 150.0 - abs(d.x) * 3.6);
                col += (vSunCol.rgb * flare + mix(uPrimary, vSunCol.rgb, 0.5) * streak * 0.36) * vDisc.w;
            }

            col += applyTouchRipples(toScreenCentered(vUv)) * 0.85;
            fragColor = vec4(finalizeColor(col, pBase), 1.0);
        }
    """)
}
