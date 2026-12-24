package com.sevenstudio.klok.ui.ringing.weather

/**
 * GLSL ES 3.00 sources for the weather renderer. Radiance is linear HDR until [FINAL_FS].
 * World space is x right, y up, z into the scene.
 *
 * Two kinds of passes. [CLOUD_FS], [RESOLVE_FS], [SHAFTS_FS], [STILL_FS] and [FRONT_FS] make a keyframe,
 * strip by strip over many frames of the display. [COMPOSITE_FS], [BLOOM_FS], [GLARE_FS] and [FINAL_FS]
 * run for every single one, so nothing expensive belongs there.
 */
internal object WeatherShaders {

    private const val HEAD = """#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp sampler3D;
"""

    private const val CAMERA = """
uniform vec2 uTan;
const float HORIZON = 0.42;
vec3 viewRay(vec2 ndc) { return normalize(vec3(ndc.x * uTan.x, (ndc.y + HORIZON) * uTan.y, 1.0)); }
vec2 project(vec3 p) { return vec2(p.x / (p.z * uTan.x), p.y / (p.z * uTan.y) - HORIZON); }
"""

    /**
     * Clouds are drawn a little beyond the edges of the picture, so that there is something to drift in
     * from there until the next keyframe.
     */
    private const val PADDED = """
const float PAD = 1.04;
vec2 padded(vec2 uv) { return (uv - 0.5) / PAD + 0.5; }
vec2 unpadded(vec2 uv) { return (uv - 0.5) * PAD + 0.5; }
"""

    private const val HASH = """
float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
vec3 hash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}
vec4 hash41(float p) {
    vec4 q = fract(vec4(p) * vec4(0.1031, 0.1030, 0.0973, 0.1099));
    q += dot(q, q.wzxy + 33.33);
    return fract((q.xxyz + q.yzzw) * q.zywx);
}
"""

    const val FULLSCREEN_VS = HEAD + """
out vec2 vUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

    /** One slice of a tiling noise volume: r = Perlin-Worley, gba = Worley at rising frequency. */
    const val NOISE_FS = HEAD + HASH + """
in vec2 vUv;
out vec4 o;
uniform float uSlice;
uniform float uDetail;
vec3 cell(vec3 p, float period) { return mod(p, period); }
float worley(vec3 p, float freq) {
    p *= freq;
    vec3 i = floor(p), f = fract(p);
    float d = 1.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
        vec3 c = vec3(float(x), float(y), float(z));
        vec3 r = c + hash33(cell(i + c, freq) + freq * 1.7) - f;
        d = min(d, dot(r, r));
    }
    return 1.0 - sqrt(d);
}
float grad(vec3 i, vec3 f, float period) { return dot(normalize(hash33(cell(i, period) + 7.3) * 2.0 - 1.0 + 1e-4), f); }
float perlin(vec3 p, float freq) {
    p *= freq;
    vec3 i = floor(p), f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec2 e = vec2(0.0, 1.0);
    return mix(
        mix(mix(grad(i, f, freq), grad(i + e.yxx, f - e.yxx, freq), u.x),
            mix(grad(i + e.xyx, f - e.xyx, freq), grad(i + e.yyx, f - e.yyx, freq), u.x), u.y),
        mix(mix(grad(i + e.xxy, f - e.xxy, freq), grad(i + e.yxy, f - e.yxy, freq), u.x),
            mix(grad(i + e.xyy, f - e.xyy, freq), grad(i + e.yyy, f - e.yyy, freq), u.x), u.y), u.z);
}
float worleyFbm(vec3 p, float f) { return worley(p, f) * 0.625 + worley(p, f * 2.0) * 0.25 + worley(p, f * 4.0) * 0.125; }
void main() {
    vec3 p = vec3(vUv, uSlice);
    if (uDetail > 0.5) {
        o = vec4(worleyFbm(p, 2.0), worleyFbm(p, 4.0), worleyFbm(p, 8.0), perlin(p, 4.0) * 0.5 + 0.5);
        return;
    }
    float pn = 0.0, a = 1.0, f = 4.0;
    for (int i = 0; i < 5; i++) { pn += a * perlin(p, f); a *= 0.55; f *= 2.0; }
    pn = clamp(pn * 0.62 + 0.5, 0.0, 1.0);
    float w1 = worleyFbm(p, 4.0);
    float pw = clamp((pn - (w1 - 1.0)) / (2.0 - w1), 0.0, 1.0);
    pw = mix(pn, pw, 0.85);
    o = vec4(pw, w1, worleyFbm(p, 8.0), worleyFbm(p, 14.0));
}
"""

    /** Volumetric cloud march with multi-octave scattering; also records a separate lightning response. */
    const val CLOUD_FS = HEAD + CAMERA + PADDED + """
in vec2 vUv;
layout(location = 0) out vec4 oColor;
layout(location = 1) out vec4 oAux;
uniform sampler3D uNoise;
uniform sampler3D uDetail;
uniform sampler2D uSky, uTerrain;
uniform vec3 uLightDir, uLightCol, uAmbient, uGroundLight, uBolt;
uniform float uNight, uTwilight, uRolls, uClosed, uCoverage, uDensity, uStratus, uBase, uTop, uCirrus, uHaze, uJitter;
uniform vec2 uWind, uSubpixel;
uniform int uSteps;
const float R = 6360.0;
const float PI = 3.14159265;

float remap(float v, float a, float b, float c, float d) { return c + (v - a) / (b - a) * (d - c); }

float cloud(vec3 p, bool fine) {
    float h = (p.y - uBase) / (uTop - uBase);
    if (h <= 0.0 || h >= 1.0) return 0.0;
    vec3 q = vec3(p.x + uWind.x, p.y, p.z + uWind.y);
    float region = textureLod(uNoise, vec3(q.xz * 0.031, 0.37), 0.0).g;
    float c = clamp(uCoverage + (region - 0.45) * mix(mix(0.42, 0.36, uCoverage), 0.10, uClosed), 0.0, 1.0);
    if (c < 0.02) return 0.0;
    float reach = mix(0.35 + 0.65 * smoothstep(0.25, 0.8, c), 1.0, uStratus);
    float heaped = smoothstep(0.0, 0.09, h) * (1.0 - smoothstep(0.22 * reach, reach, h));
    // Wind shear leans the tops forward.
    q.x += h * 0.22;
    vec4 n = textureLod(uNoise, q * mix(vec3(0.235, 0.255, 0.235), vec3(0.205, 0.30, 0.205), uStratus), 0.0);
    float sheet = smoothstep(0.0, 0.14, h) * (1.0 - smoothstep(0.45, 1.0, h));
    float shape = mix(heaped, sheet, uStratus);
    float low = n.g * 0.625 + n.b * 0.25 + n.a * 0.125;
    float base = clamp((n.r - (low - 1.0)) / (2.0 - low), 0.0, 1.0);
    // Fair-weather cumulus grows over separate thermals: carve the field into rounded cells, so
    // that distant clouds read as individual heaps and not as banks tapering to a point.
    vec2 cellUv = q.xz * 0.128 + (n.gb - 0.5) * 0.10;
    float cells = textureLod(uNoise, vec3(cellUv, 0.09), 0.0).g;
    float thermal = smoothstep(0.30, 0.66, cells + (uCoverage - 0.45) * 0.55);
    base *= mix(mix(0.62, 1.06, thermal), 1.0, max(uStratus, uClosed));
    float d = remap(base * shape, 1.0 - c, 1.0, 0.0, 1.0);
    if (d <= 0.0) return 0.0;
    d *= mix(1.0, c, 0.5);
    if (uClosed > 0.0 && fine) {
        // Thick and thin patches of a closed deck: this is what gives a grey sky its texture.
        float broad = textureLod(uNoise, vec3(q.x * 0.115, 0.71, q.z * 0.090), 0.0).r;
        float lumps = textureLod(uDetail, vec3(q.x * 0.33, 0.31, q.z * 0.26), 0.0).g;
        d *= mix(1.0, 0.42 + 1.05 * smoothstep(0.34, 0.74, broad * 0.60 + lumps * 0.42), uClosed);
    }
    if (fine) {
        vec4 dn = textureLod(uDetail, q * 0.95 + vec3(0.0, -uWind.x * 0.30, 0.0), 0.0);
        float finest = textureLod(uDetail, q * 3.1 + 0.37, 0.0).g;
        float erosion = dn.r * 0.40 + dn.g * 0.32 + finest * 0.28;
        // Wispy underneath, cauliflower on top.
        erosion = smoothstep(0.22, 0.78, erosion);
        erosion = mix(1.0 - erosion, erosion, clamp(h * 6.0, 0.0, 1.0));
        if (uNight > 0.0) {
            // Against the dark every little curl of an edge can be seen.
            float curls = textureLod(uDetail, q * 6.7 + 0.71, 0.0).g;
            erosion = clamp(erosion + (curls - 0.52) * 0.42 * uNight * (1.0 - uClosed), 0.0, 1.0);
        }
        d = remap(d, (1.0 - erosion) * mix(0.62, 0.70, uStratus) + 0.035, 1.0, 0.0, 1.0);
    }
    return clamp(d * 2.6, 0.0, 1.0) * (0.55 + 0.75 * h);
}

float hg(float c, float g) { float g2 = g * g; return (1.0 - g2) / (4.0 * PI * pow(1.0 + g2 - 2.0 * g * c, 1.5)); }

float opticalDepth(vec3 p, vec3 l) {
    float sum = 0.0, t = 0.0, dt = 0.045;
    for (int i = 0; i < 5; i++) {
        vec3 q = p + l * (t + dt * 0.5);
        sum += cloud(q, i < 2) * dt;
        t += dt;
        dt *= 2.0;
    }
    return sum * uDensity;
}

float shellDistance(float up, float h) { return R * (-up + sqrt(up * up + 2.0 * h / R)); }

void main() {
    vec2 at = unpadded(vUv);
    vec2 ndc = unpadded(vUv + uSubpixel) * 2.0 - 1.0;
    vec3 rd = viewRay(ndc);
    oColor = vec4(0.0, 0.0, 0.0, 1.0);
    oAux = vec4(0.0, 3.0, 0.0, 1.0);
    if (rd.y < 0.012) return;
    // The deck lies beyond the mountains; what drifts among them is another kind of cloud (see SCENE_FS).
    vec2 below = vec2(0.0, 0.012);
    if (textureLod(uTerrain, at + below, 0.0).a > 0.5 && textureLod(uTerrain, at - below, 0.0).a > 0.5) return;
    vec3 sky = mix(textureLod(uSky, at, 0.0).rgb, uAmbient * 1.15, 0.92 * uClosed);
    float cosL = dot(rd, uLightDir);
    float t0 = shellDistance(rd.y, uBase);
    float t1 = min(shellDistance(rd.y, uTop), t0 + 11.0);
    // Low rays cross the deck at a grazing angle and need finer sampling to keep their detail.
    int steps = int(float(uSteps) * mix(1.6, 1.0, smoothstep(0.08, 0.50, rd.y)));
    float dt = (t1 - t0) / float(steps);
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + uJitter);
    float t = t0 + dt * noise;
    vec3 L = vec3(0.0);
    float T = 1.0, bolt = 0.0, depthSum = 0.0, weight = 0.0;
    // Phase for each scattering octave: direct light is strongly forward, later bounces isotropic.
    float ph0 = min(mix(hg(cosL, 0.72), hg(cosL, -0.22), 0.36), 0.62) + 0.02;
    float ph1 = mix(hg(cosL, 0.45), hg(cosL, -0.12), 0.40);
    float ph2 = 1.0 / (4.0 * PI);
    // A closed deck diffuses the sun completely; no single thin spot may glow like a lamp.
    ph0 = mix(ph0, 0.09, 0.93 * uClosed);
    ph1 = mix(ph1, 0.09, 0.75 * uClosed);
    if (t0 < 60.0) {
        for (int i = 0; i < steps; i++) {
            vec3 p = vec3(rd.x * t, rd.y * t + t * t / (2.0 * R), rd.z * t);
            float d = cloud(p, true);
            if (d > 0.004) {
                float sigma = d * uDensity;
                float tau = opticalDepth(p, uLightDir);
                float h = (p.y - uBase) / (uTop - uBase);
                float powder = mix(1.0, 1.0 - exp(-sigma * 0.30 - tau * 0.8), 0.55 * (1.0 - max(cosL, 0.0)));
                // Under a low sun only the edges burn; what has bounced around inside comes out mauve.
                vec3 inside = mix(vec3(1.0), vec3(0.30, 0.44, 1.05), min(1.35 * uTwilight, 1.0));
                vec3 S = uLightCol * powder * (
                    exp(-tau) * ph0 + inside * (0.46 * exp(-tau * 0.30) * ph1 + 0.32 * exp(-tau * 0.075) * ph2));
                S += uLightCol * uTwilight * 0.014 * exp(-tau * 0.22) * smoothstep(0.40, 0.0, h);
                S += uAmbient * mix(0.24 + 0.52 * h, 0.38 + 0.42 * h, uTwilight) + uGroundLight * (1.0 - h) * 0.16;
                if (uNight > 0.0) {
                    // Photographs of moonlit clouds: tops three to four times as bright as the sky, bases hardly
                    // brighter than it, and nearly neutral, for the moon is only reflected sunlight. Where the
                    // moon is close behind, thin edges shine almost white.
                    float open = 1.0 - uClosed;
                    vec3 inner = uLightCol * (1.30 * exp(-tau * 0.15) * ph1 + 0.72 * exp(-tau * 0.035) * ph2) * mix(1.0, mix(0.62, 1.30, smoothstep(0.05, 0.75, h)), open);
                    inner *= mix(mix(0.45, 0.80, open), 1.0, max(uClosed, smoothstep(0.76, 0.97, cosL)));
                    inner += uLightCol * open * min(hg(cosL, 0.86), 1.6) * 0.30 * exp(-tau * 0.75);
                    // Only what the moon itself lights is neutral; shade belongs to the blue of the sky.
                    vec3 shade = uAmbient * mix(vec3(0.46 + 0.34 * h), vec3(0.62, 0.66, 0.74) * (0.75 + 0.35 * h), open);
                    S = mix(S, (S * 0.75 + inner) * mix(vec3(0.84, 0.97, 1.17), vec3(1.21, 1.13, 1.04), open) + shade * mix(vec3(0.84, 0.97, 1.17), vec3(1.0), open), uNight);
                }
                float stepT = exp(-sigma * dt);
                L += T * S * (1.0 - stepT);
                vec3 toBolt = p - uBolt;
                float r2 = dot(toBolt, toBolt);
                bolt += T * (1.0 - stepT) * (0.35 / (0.10 + r2)) * exp(-sqrt(r2) * 0.55);
                depthSum += t * T * (1.0 - stepT);
                weight += T * (1.0 - stepT);
                T *= stepT;
                if (T < 0.012) { T = 0.0; break; }
            }
            t += dt;
        }
    }
    float meanDepth = weight > 0.001 ? depthSum / weight : t0;
    // Air between us and the cloud.
    float far = meanDepth * 0.058;
    float air = exp(-meanDepth * uHaze - far * far);
    L *= 1.0 - 0.55 * uNight * uClosed;
    if (uNight * uClosed > 0.0) {
        // Under a closed deck the moon shows only as thinner and thicker places drifting by.
        vec2 at = rd.xz * t0 + uWind;
        float folds = textureLod(uNoise, vec3(at * vec2(0.060, 0.10), 0.23), 0.0).r * 0.62 + textureLod(uDetail, vec3(at * vec2(0.16, 0.25), 0.55), 0.0).r * 0.38;
        L *= mix(1.0, 0.68 + 0.80 * smoothstep(0.28, 0.78, folds), uNight * uClosed);
    }
    if (uRolls > 0.0 || uTwilight > 0.02) {
        // The base of a rain or thunder cloud hangs down in long dark rolls, darkest overhead.
        vec2 at = rd.xz * t0 + uWind;
        float rolls = textureLod(uNoise, vec3(at * vec2(0.17, 0.25), 0.47), 0.0).r * 0.66 + textureLod(uDetail, vec3(at * vec2(0.46, 0.62), 0.15), 0.0).r * 0.34;
        L *= mix(1.0, (0.40 + 1.05 * smoothstep(0.36, 0.64, rolls)) * mix(1.25, 0.72, smoothstep(0.04, 0.42, rd.y)), uRolls * mix(0.35, 1.0, smoothstep(0.08, 0.26, rd.y)));
        // A low sun reaches under the clouds: what bulges down turns coral, the hollows stay mauve.
        L *= mix(vec3(1.0), mix(vec3(0.58, 0.72, 1.10), vec3(1.28, 0.96, 0.92), smoothstep(0.42, 0.62, rolls)), uTwilight * (1.0 - uNight));
    }
    L = L * air + sky * (1.0 - T) * (1.0 - air);
    bolt *= air;

    // High ice cloud, combed out by the jet stream.
    if (T > 0.01 && uCirrus > 0.0) {
        float tc = shellDistance(rd.y, 9.0);
        vec2 q = vec2(rd.x, rd.z) * tc + uWind * 1.6;
        vec2 bend = textureLod(uDetail, vec3(q * 0.012, 0.2), 0.0).rg - 0.5;
        q = mat2(0.86, 0.50, -0.50, 0.86) * q + bend * 5.0;
        float streak = textureLod(uNoise, vec3(q.x * 0.022, q.y * 0.075, 0.61), 0.0).r * 0.62
            + textureLod(uNoise, vec3(q.x * 0.085, q.y * 0.26, 0.17), 0.0).r * 0.38;
        float veil = textureLod(uNoise, vec3(q * 0.012, 0.83), 0.0).g;
        float a = smoothstep(0.52, 1.02, streak + (veil - 0.52) * 1.1) * uCirrus * (1.0 - uClosed) * smoothstep(0.03, 0.30, rd.y);
        vec3 ice = uLightCol * (min(hg(cosL, 0.62) * 0.9, 0.20) * (1.0 - 0.45 * uTwilight) + 0.055) + uAmbient * 0.5;
        ice = mix(sky, ice, exp(-tc * uHaze * 0.22));
        L += T * a * ice;
        T *= 1.0 - a;
    }
    oColor = vec4(L, T);
    oAux = vec4(bolt, meanDepth, 0.0, 1.0);
}
"""

    /** Accumulates jittered cloud pictures, following the clouds as wind moves them. */
    const val RESOLVE_FS = HEAD + CAMERA + PADDED + """
in vec2 vUv;
layout(location = 0) out vec4 oColor;
layout(location = 1) out vec4 oAux;
uniform sampler2D uCurrent, uCurrentAux, uHistory, uHistoryAux;
uniform vec2 uWindStep;
/** Share of the new picture; 1 when there is none before it. */
uniform float uBlend;
// Catmull-Rom keeps repeatedly resampled history sharp.
vec4 sharp(sampler2D tex, vec2 uv) {
    vec2 size = vec2(textureSize(tex, 0));
    vec2 p = uv * size, c = floor(p - 0.5) + 0.5, f = p - c;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f)), w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f)), w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2;
    vec2 a = (c - 1.0) / size, b = (c + w2 / w12) / size, d = (c + 2.0) / size;
    vec4 r = texture(tex, vec2(b.x, a.y)) * (w12.x * w0.y) + texture(tex, vec2(a.x, b.y)) * (w0.x * w12.y)
        + texture(tex, b) * (w12.x * w12.y) + texture(tex, vec2(d.x, b.y)) * (w3.x * w12.y)
        + texture(tex, vec2(b.x, d.y)) * (w12.x * w3.y);
    float w = w12.x * w0.y + w0.x * w12.y + w12.x * w12.y + w3.x * w12.y + w12.x * w3.y;
    return max(r / w, vec4(0.0));
}
void main() {
    vec4 c = texture(uCurrent, vUv);
    vec4 a = texture(uCurrentAux, vUv);
    if (uBlend >= 1.0) {
        // On its own a picture has the grain of its random samples. That differs from pixel to pixel in
        // a pattern made to cancel out among neighbours.
        vec2 e = 1.0 / vec2(textureSize(uCurrent, 0));
        vec4 sum = c * 2.0;
        float w = 2.0;
        for (int i = 0; i < 12; i++) {
            vec2 d = i < 8 ? vec2(cos(float(i) * 0.7854), sin(float(i) * 0.7854)) * 1.45 : vec2(cos(float(i) * 1.5708 + 0.4), sin(float(i) * 1.5708 + 0.4)) * 2.6;
            vec4 n = texture(uCurrent, vUv + d * e);
            // Never across the edge of a cloud.
            float k = (i < 8 ? 1.0 : 0.55) * exp(-abs(n.a - c.a) * 5.0);
            sum += n * k;
            w += k;
        }
        oColor = sum / w;
        oAux = a;
        return;
    }
    vec3 p = viewRay(unpadded(vUv) * 2.0 - 1.0) * a.g;
    p.xz += uWindStep;
    vec2 prev = padded(project(p) * 0.5 + 0.5);
    float ok = step(0.0, prev.x) * step(prev.x, 1.0) * step(0.0, prev.y) * step(prev.y, 1.0);
    float k = mix(1.0, uBlend, ok);
    oColor = mix(sharp(uHistory, prev), c, k);
    oAux = mix(texture(uHistoryAux, prev), a, k);
}
"""

    /** Crepuscular rays: how much open sky lies between each pixel and the light. */
    const val SHAFTS_FS = HEAD + PADDED + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uClouds, uTerrain;
uniform vec2 uLightUv;
uniform float uAspect, uJitter;
void main() {
    vec2 d = uLightUv - vUv;
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + uJitter);
    float sum = 0.0, w = 0.0;
    for (int i = 0; i < 28; i++) {
        float f = (float(i) + noise) / 28.0;
        vec2 p = vUv + d * f;
        float k = 0.35 + 0.65 * f;
        float open = textureLod(uClouds, padded(p), 0.0).a * (1.0 - step(0.5, textureLod(uTerrain, p, 0.0).a));
        sum += open * k;
        w += k;
    }
    vec2 q = vec2(d.x * uAspect, d.y);
    float glow = exp(-dot(q, q) * 1.6) * 0.65 + 0.8 * exp(-length(q) * 4.0);
    // Rays all meet at the light; blending them out there keeps the sun round.
    float shaft = mix(0.72, sum / w, smoothstep(0.03, 0.26, length(q)));
    o = vec4(shaft * shaft * glow, 0.0, 0.0, 1.0);
}
"""

    /**
     * Ray-marches mountains and every single tree of the forest once, storing what is needed to
     * relight them each frame. Units are metres; the viewer stands on a hillside.
     * oSurface = normal.x, normal.z, altitude, distance. oMaterial = tree, occlusion, tint, grain.
     */
    const val TERRAIN_FS = HEAD + CAMERA + HASH + """
in vec2 vUv;
layout(location = 0) out vec4 oSurface;
layout(location = 1) out vec4 oMaterial;
vec3 noised(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec2 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    float a = hash12(i), b = hash12(i + vec2(1, 0)), c = hash12(i + vec2(0, 1)), d = hash12(i + vec2(1, 1));
    return vec3(a + (b - a) * u.x + (c - a) * u.y + (a - b - c + d) * u.x * u.y,
        du * (vec2(b - a, c - a) + (a - b - c + d) * u.yx));
}
float lump(vec3 p) {
    float i = floor(p.y), f = fract(p.y);
    return mix(noised(p.xz + i * 37.3).x, noised(p.xz + (i + 1.0) * 37.3).x, f * f * (3.0 - 2.0 * f));
}
float mountains(vec2 p, int octaves) {
    if (p.y < 6000.0) return 0.0;
    vec2 q = p * 0.00021 + vec2(31.4, 12.7);
    // Folded strata: without this, ridged noise piles up into smooth domes.
    q += 0.16 * (vec2(noised(q * 2.3 + 4.0).x, noised(q * 2.3 + 17.0).x) - 0.5);
    float sum = 0.0, amp = 0.5;
    vec2 slope = vec2(0.0);
    for (int i = 0; i < octaves; i++) {
        vec3 n = noised(q);
        slope += n.yz * amp;
        float crest = 1.0 - abs(n.x * 2.0 - 1.0);
        // Water cuts gullies down the flanks and leaves the valley floors smooth.
        sum += amp * mix(crest, crest * crest, 0.45) * 1.10 / (1.0 + dot(slope, slope) * 0.16);
        amp *= 0.485;
        q = mat2(1.6, 1.2, -1.2, 1.6) * q;
    }
    // The range dips where the sun comes up.
    float saddle = mix(0.34, 1.0, smoothstep(0.02, 0.34, abs(p.x / max(p.y, 100.0) - 0.113)));
    return sum * sum * 3700.0 * smoothstep(6000.0, 15000.0, p.y) * saddle;
}
/** Wooded hills between the viewpoint and the range, stepping back in overlapping ridges. */
float hills(vec2 p) {
    float h = -250.0;
    float far = p.y;
    float bend = p.x / max(far, 200.0);
    h += 95.0 * (noised(p * 0.0021 + 3.1).x - 0.35) * smoothstep(250.0, 900.0, far);
    h += 330.0 * (noised(p * 0.00062 + 8.7).x - 0.30) * smoothstep(1100.0, 3600.0, far);
    h += 520.0 * (noised(p * vec2(0.00020, 0.00034) + 21.3).x - 0.42) * smoothstep(3200.0, 8000.0, far);
    // Slopes close in on both sides and frame the valley.
    h += 190.0 * smoothstep(0.20, 0.55, abs(bend - 0.05)) * smoothstep(350.0, 1500.0, far);
    return h;
}
float ground(vec2 p, int octaves) { return hills(p) + mountains(p, octaves); }

/**
 * Highest crown above the ground at p. shape.xyz = outward normal of that crown,
 * shape.w = height within the crown. kind.x = 0 spruce, 1 larch; kind.y = random tint.
 */
float canopy(vec2 p, out vec4 shape, out vec2 kind) {
    shape = vec4(0.0, 1.0, 0.0, 1.0);
    kind = vec2(0.0);
    float density = smoothstep(0.13, 0.27, noised(p * 0.0034 + 19.0).x + 0.20 * (noised(p * 0.021).x - 0.5) + 0.10 * (noised(p * 0.061 + 7.0).x - 0.5));
    if (density < 0.05) return 0.0;
    const float CELL = 7.0;
    vec2 id = floor(p / CELL);
    float best = 0.0;
    for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
        vec2 c = id + vec2(float(i), float(j));
        float r1 = hash12(c + 3.7), r2 = hash12(c.yx + 11.3), r3 = hash12(c * 1.7 + 29.1);
        if (r3 > 0.24 + density * 0.64) continue;
        vec2 d = p - (c + 0.5 + 1.05 * (vec2(r1, r2) - 0.5)) * CELL;
        // Lighter larches mingle into the spruce at the edges of their stands.
        float larch = step(0.98, noised(c * 0.030 + 5.0).x * 0.9 + 0.42 * r2);
        float tall = (12.0 + 17.0 * r1 * r1 + 5.0 * r2) * (0.60 + 0.40 * density) * (0.62 + 0.42 * noised(c * 0.075 + 51.0).x);
        float reach = 2.4 + 1.3 * r2 + 0.055 * tall;
        // Crowns are uneven, but never frayed: foliage texture belongs to shading, not geometry.
        float f = length(d) / reach + 0.26 * (noised(d * 0.55 + c * 7.0).x - 0.5);
        if (f >= 1.0) continue;
        f = max(f, 0.0);
        float crown = 1.0 - 0.94 * pow(f, 0.92);
        float h = tall * crown;
        if (h > best) {
            best = h;
            vec2 o = d / reach;
            shape = vec4(normalize(vec3(o.x, 0.42, o.y)), crown);
            kind = vec2(larch, r3 / (0.24 + density * 0.64));
        }
    }
    return best;
}

const float TREES_END = 6000.0;
const float CANOPY = 34.0;

void main() {
    vec3 rd = viewRay(vUv * 2.0 - 1.0);
    oSurface = vec4(0.0);
    oMaterial = vec4(0.0);
    if (rd.y > 0.36) return;
    float t = 260.0, last = t;
    bool hit = false;
    vec4 shape;
    vec2 kind;
    for (int i = 0; i < 900; i++) {
        vec3 p = rd * t;
        float base = p.y - ground(p.xz, 9);
        float gap = base;
        float stride;
        if (t < TREES_END && base < CANOPY) {
            gap = base - canopy(p.xz, shape, kind);
            stride = clamp(gap * 0.30, 0.35 + 0.00055 * t, 12.0);
        } else {
            stride = clamp((t < TREES_END ? base - CANOPY + 1.0 : base) * (t < TREES_END ? 0.35 : 0.22), 0.6 + 0.0005 * t, 420.0);
        }
        if (gap < 0.0) { hit = true; break; }
        last = t;
        t += stride;
        if (t > 42000.0) break;
    }
    // Grazing rays that ran out of steps are skimming the valley floor.
    if (!hit && (t > 42000.0 || rd.y > 0.03)) return;
    for (int i = 0; i < 7; i++) {
        float m = 0.5 * (last + t);
        vec3 p = rd * m;
        float h = ground(p.xz, 9) + (m < TREES_END ? canopy(p.xz, shape, kind) : 0.0);
        if (p.y < h) t = m; else last = m;
    }
    vec3 at = rd * t;
    vec2 p = at.xz;
    float e = max(0.0016 * t, 6.0);
    vec3 n = normalize(vec3(ground(p - vec2(e, 0.0), 9) - ground(p + vec2(e, 0.0), 9), 2.0 * e,
        ground(p - vec2(0.0, e), 9) - ground(p + vec2(0.0, e), 9)));
    float tree = t < TREES_END ? step(0.01, canopy(p, shape, kind)) : 0.0;
    float close = exp(-t / 900.0);
    if (tree > 0.5) {
        float leaves = lump(at * 0.9);
        float sprigs = lump(at * 2.3 + 9.0);
        vec3 bumps = vec3(lump(at * 1.1 + 40.0), leaves, lump(at * 1.1 + 71.0)) - 0.5;
        n = normalize(shape.xyz + n * 0.35 + bumps * 0.95 * close);
        float occlusion = smoothstep(0.02, 0.80, shape.w) * mix(1.0, 0.62 + 0.76 * leaves, close);
        oMaterial = vec4(1.0, clamp(occlusion, 0.0, 1.0), 0.5 * kind.x + 0.49 * kind.y, mix(0.5, sprigs, close));
    } else {
        // Clearings lie in the shade of the trees around them.
        vec4 s2;
        vec2 k2;
        float shade = t < TREES_END ? canopy(p + vec2(4.5, 2.0), s2, k2) + canopy(p + vec2(-4.0, 4.0), s2, k2) : 0.0;
        float tufts = noised(p * 0.55).x * 0.6 + noised(p * 0.16).x * 0.4;
        oMaterial = vec4(0.0, 1.0 - clamp(shade / 40.0, 0.0, 0.75), noised(p * 0.018).x, mix(0.5, tufts, exp(-t / 1600.0)));
    }
    float height = ground(p, 9);
    if (t > 6000.0) {
        // Gullies and the feet of walls see less sky than ridges do.
        float w = 0.016 * t;
        float around = 0.25 * (ground(p + vec2(w, 0.0), 9) + ground(p - vec2(w, 0.0), 9) + ground(p + vec2(0.0, w), 9) + ground(p - vec2(0.0, w), 9));
        oMaterial.g = clamp(0.62 + (height - around) / (w * 0.95), 0.12, 1.0);
    }
    oSurface = vec4(n.x, n.z, height + 250.0, t);
}
"""

    /** All that is beyond the clouds, except the sun, which shines through them: sky, stars and moon. */
    const val STILL_FS = HEAD + CAMERA + HASH + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uSky, uMoonMap;
uniform sampler3D uNoise;
uniform vec3 uAmbient, uMoonDir, uMoonSun;
uniform vec2 uMoonAxis;
uniform float uStars, uMoon, uTime, uOvercast;

vec3 stars(vec3 rd, vec2 plane) {
    vec3 sum = vec3(0.0);
    // Slow sidereal drift around the pole.
    float a = uTime * 0.0005;
    vec2 pole = vec2(-0.5, 0.7);
    vec2 s = mat2(cos(a), sin(a), -sin(a), cos(a)) * (plane - pole) + pole;
    vec3 band = normalize(vec3(0.62, -0.46, 0.63));
    float b = dot(rd, band);
    float river = exp(-b * b * 14.0);
    float scale = 30.0;
    for (int k = 0; k < 5; k++) {
        vec2 g = s * scale;
        vec2 id = floor(g);
        vec3 h = hash33(vec3(id, float(k) * 17.0 + 3.0));
        vec3 j = hash33(vec3(id.yx, float(k) * 5.0 + 41.0));
        // Star counts follow a power law: each step fainter there are several times more of them.
        if (j.y < 0.42 + 0.50 * river) {
            float flux = min(0.0105 * pow(max(h.z, 0.0006), -0.80), 2.2) / (1.0 + 0.35 * float(k));
            float r = length(g - (id + 0.12 + 0.76 * h.xy)) / scale;
            // All stars are points; only the light spilling in the eye makes bright ones look bigger.
            float point = exp(-r * r / 2.7e-7);
            float glow = flux > 0.35 ? 0.020 * exp(-r * 900.0) + 0.0030 * exp(-r * 260.0) : 0.0;
            // Steady to the eye, except that the few brightest shimmer a little.
            float shimmer = flux > 0.35 ? 0.16 * sin(uTime * (2.1 + 2.0 * j.x) + j.y * 40.0) * sin(uTime * 0.9 + j.x * 9.0) : 0.0;
            vec3 tint = mix(vec3(1.0, 0.86, 0.72), vec3(0.80, 0.89, 1.0), smoothstep(0.05, 0.55, j.z));
            sum += tint * flux * (1.0 + shimmer) * (point * 2.2 + glow);
        }
        scale *= 1.55;
    }
    // Milky Way.
    float dust = textureLod(uNoise, rd * 1.3 + 0.3, 0.0).r;
    float fine = textureLod(uNoise, rd * 4.1, 0.0).g;
    float grit = textureLod(uNoise, rd * 9.7 + 0.6, 0.0).b;
    float mist = dust * 0.52 + fine * 0.30 + grit * 0.22;
    // Clouds of dust hide the middle of the band behind dark, torn lanes.
    float middle = b + 0.10 * (dust - 0.5);
    float lanes = exp(-middle * middle * 170.0) * smoothstep(0.44, 0.60, mist);
    float bulge = exp(-b * b * 46.0);
    float mw = (0.72 * bulge + 0.28 * exp(-b * b * 9.0)) * smoothstep(0.22, 0.72, mist) * (1.0 - 0.80 * lanes);
    sum += mix(vec3(0.66, 0.74, 0.95), vec3(1.0, 0.87, 0.70), 0.75 * bulge) * mw * 0.034;
    return sum;
}

/**
 * The real near side: albedo and relief baked from NASA LRO maps. Measured on the image plane so
 * the disc stays round away from the lens axis. rgb = moonlight, a = coverage.
 */
vec4 moon(vec2 plane) {
    vec2 p = (plane - uMoonDir.xy / uMoonDir.z) / 0.027;
    float r2 = dot(p, p);
    if (r2 >= 1.0) return vec4(0.0);
    // The disc is seldom upright in the sky: turn into its own frame, north up.
    p = vec2(p.x * uMoonAxis.x + p.y * uMoonAxis.y, p.y * uMoonAxis.x - p.x * uMoonAxis.y);
    float mu = sqrt(1.0 - r2);
    vec3 map = texture(uMoonMap, vec2(0.5 + 0.49 * p.x, 0.5 - 0.49 * p.y)).rgb;
    vec3 round = vec3(p, mu);
    vec3 n = normalize(vec3(p - (map.gb - 0.5) * 1.5, mu));
    vec3 sun = uMoonSun;
    // Lunar dust scatters light back evenly (Lommel-Seeliger): a full moon is flat, not a shaded ball.
    float mu0 = max(dot(n, sun), 0.0);
    float lit = 2.0 * mu0 / (mu0 + mu + 0.02) * smoothstep(-0.04, 0.10, dot(round, sun));
    vec3 col = vec3(1.0, 0.965, 0.90) * pow(map.r, 2.9) * lit * 0.88 + vec3(0.0032, 0.0040, 0.0054) * map.r * (0.6 + 2.8 * (0.5 - 0.5 * sun.z) * (0.5 - 0.5 * sun.z));
    return vec4(col, smoothstep(1.0, 0.955, sqrt(r2)));
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec3 rd = viewRay(ndc);
    // Above a closed deck nobody sees blue sky or the sun, only more cloud.
    vec3 col = mix(texture(uSky, vUv).rgb, uAmbient * 1.15, 0.92 * uOvercast);
    vec2 plane = vec2(ndc.x * uTan.x, (ndc.y + HORIZON) * uTan.y);
    if (rd.y > 0.0) {
        float hidden = 0.0;
        if (uMoon > 0.0) {
            // Moonlight adds to the sky: the unlit part of the disc is simply sky-coloured.
            vec4 m = moon(plane);
            hidden = m.a;
            float d = length(plane - uMoonDir.xy / uMoonDir.z);
            float full = 0.5 + 0.5 * uMoonSun.z;
            float clear = 1.0 - uOvercast;
            col += m.rgb * m.a * uMoon * clear;
            // The glow in photographs: three dozen times the sky at the disc, still three times it an eighth of the picture away.
            col += uMoon * full * full * clear * (vec3(1.0, 0.97, 0.92) * (0.060 * exp(-d * 30.0) + 0.020 * exp(-d * 10.0)) + vec3(0.80, 0.88, 1.0) * 0.0028 * exp(-d * 3.4));
        }
        if (uStars > 0.0 && uOvercast < 0.99) {
            col += stars(rd, plane) * uStars * (1.0 - uOvercast) * (1.0 - hidden) * smoothstep(0.0, 0.35, rd.y);
            // The upper air glows by itself, faintly; seen edge-on above the horizon it adds up.
            col += vec3(0.0052, 0.0044, 0.0026) * uStars * 10.0 * (1.0 - uOvercast) * exp(-rd.y * 7.5) * (1.0 - smoothstep(0.0, 0.004, uMoon * (0.5 + 0.5 * uMoonSun.z) * 0.10));
        }
    }
    o = vec4(min(col, vec3(60.0)), 1.0);
}
"""

    /** [FULLSCREEN_VS] with what the clouds mean for the light below: the same for every pixel, so found once. */
    const val FRONT_VS = HEAD + PADDED + """
out vec2 vUv;
/** Share of sunlight that gets through the clouds in front of the sun right now. */
flat out float vOpen;
/** The clouds just above the horizon, on average. */
flat out vec4 vDeck;
uniform sampler2D uClouds;
uniform vec2 uLightUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
    vOpen = 0.0;
    for (int i = 0; i < 6; i++) {
        float a = float(i) * 1.0472;
        vOpen += textureLod(uClouds, padded(clamp(uLightUv + vec2(cos(a) * 0.10, sin(a) * 0.045), 0.0, 1.0)), 0.0).a / 6.0;
    }
    vOpen = mix(0.22, 1.0, vOpen);
    vDeck = vec4(0.0);
    for (int i = 0; i < 8; i++) vDeck += 0.125 * textureLod(uClouds, padded(vec2((float(i) + 0.5) / 8.0, 0.44 + 0.02 * float(i % 3))), 0.0);
}
"""

    /**
     * All that stands or hangs in front of the clouds: land, haze, fog, low clouds. Every one of them
     * covers a share of what is behind it, so together they are one picture (rgb) and the share of the
     * sky that is still seen through it (a). oFlash is how much of a flash of lightning they give back.
     */
    const val FRONT_FS = HEAD + CAMERA + HASH + """
in vec2 vUv;
flat in float vOpen;
flat in vec4 vDeck;
layout(location = 0) out vec4 oFront;
layout(location = 1) out vec4 oFlash;
uniform sampler2D uSky, uTerrain, uMaterial, uBefore;
uniform sampler3D uNoise;
uniform vec3 uLightDir, uLightCol, uGroundLightCol, uAmbient, uHorizon;
uniform float uTime, uGroundHaze, uFog, uSnowCover, uOvercast, uWindMs, uMist, uJitter, uKeep;
uniform float uLowClouds, uLowSun, uDusk, uHazeDim, uFogWarm, uThunder, uSnowNight;

float through;
vec3 col, flash;
/** Puts [c] in front of everything so far, hiding [share] of it. [f] is the light of a flash on it. */
void lay(vec3 c, vec3 f, float share) {
    col = mix(col, c, share);
    flash = mix(flash, f, share);
    through *= 1.0 - share;
}

/**
 * Low clouds: damp air that condenses along the flanks of mountains, well below the deck. Banks and
 * shreds a few kilometres long hang around the middle of the range and leave its summits free.
 * [at] is kilometres across and up on an upright plane; [seed] sets one such plane apart from another.
 */
float lowCloud(vec2 at, float seed) {
    float level = 0.70 + 0.55 * (textureLod(uNoise, vec3(at.x * 0.045 + seed, 0.17, 0.9), 0.0).r - 0.5);
    float off = at.y - level;
    // Flat and thin at the foot, rounder on top.
    float layer = exp(-off * off / (off > 0.0 ? 0.062 : 0.026));
    if (layer < 0.02) return 0.0;
    // A few metres a second, now more, now less, while the shreds slowly climb and dissolve.
    float drift = (uTime + 5.0 * sin(uTime * 0.083 + seed * 9.0)) * (0.00016 + 0.000105 * uWindMs);
    vec3 q = vec3(at.x * 0.105 + drift + seed, at.y * 0.30 - uTime * 0.00025, seed * 1.7 + uTime * 0.0005);
    float banks = textureLod(uNoise, q, 0.0).r;
    float heads = textureLod(uNoise, q * vec3(2.9, 2.6, 1.0) + 0.31, 0.0).g;
    float shreds = textureLod(uNoise, q * vec3(7.3, 6.1, 1.0) + 0.57, 0.0).b;
    float body = banks * 0.60 + heads * 0.28 + shreds * 0.16;
    float dry = mix(0.70, 0.415, uLowClouds);
    return smoothstep(dry, dry + 0.20, body * (0.60 + 0.40 * layer)) * smoothstep(0.02, 0.35, layer);
}

/** Lays one plane of low clouds, [far] kilometres away, over what is behind it. */
void throughLowClouds(vec3 rd, float far, float seed, vec3 lit, vec3 shaded, float strength) {
    vec2 at = rd.xy / max(rd.z, 0.2) * far;
    float d = lowCloud(at, seed);
    if (d <= 0.0) return;
    // Where there is less cloud towards the light, light comes in.
    vec2 sun = normalize(uLightDir.xy / max(uLightDir.z, 0.2) * far - at + 1e-4);
    float open = clamp(0.55 + 0.9 * (d - lowCloud(at + sun * 0.11, seed)), 0.0, 1.0);
    lay(mix(shaded, lit, open), vec3(0.03), d * strength);
}

/** Terrain sample that ignores empty texels, so ridges get clean anti-aliased edges. */
vec4 land(vec2 uv, out float cover, out vec4 material) {
    ivec2 size = textureSize(uTerrain, 0);
    vec2 p = uv * vec2(size) - 0.5;
    ivec2 i = ivec2(floor(p));
    vec2 f = fract(p);
    vec4 sum = vec4(0.0);
    material = vec4(0.0);
    cover = 0.0;

    for (int k = 0; k < 4; k++) {
        ivec2 o = ivec2(k & 1, k >> 1);
        ivec2 at = clamp(i + o, ivec2(0), size - 1);
        vec4 t = texelFetch(uTerrain, at, 0);
        float w = (o.x == 1 ? f.x : 1.0 - f.x) * (o.y == 1 ? f.y : 1.0 - f.y) * step(0.5, t.a);
        sum += t * w;
        material += texelFetch(uMaterial, at, 0) * w;
        cover += w;
    }
    material /= max(cover, 1e-4);
    return sum / max(cover, 1e-4);
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec3 rd = viewRay(ndc);
    through = 1.0;
    col = vec3(0.0);
    flash = vec3(0.0);
    // Fog in front of a low sun glows cream towards it and turns mauve away from it.
    float sunward = pow(max(dot(rd, uLightDir), 0.0), 7.0);
    vec3 fogTint = mix(vec3(1.0), mix(vec3(1.02, 0.96, 1.01), vec3(1.30, 1.03, 0.76), sunward), uFogWarm);
    lay(uAmbient * vec3(1.42, 1.40, 1.36) * fogTint, vec3(0.0), smoothstep(0.25, 0.70, uFog));

    // ---- Land ----
    float cover;
    vec4 m;
    float open = vOpen;
    vec4 g = land(vUv, cover, m);
    float dist = cover > 0.0 ? g.a : 1e6;
    float back = pow(max(dot(rd, uLightDir), 0.0), 4.0);
    vec3 murk = mix(uHorizon, uAmbient * mix(0.80, 1.36, uFog) * fogTint, uOvercast);
    const float MURK_FLASH = 0.10;
    if (cover > 0.0) {
        vec3 n = vec3(g.x, sqrt(max(1.0 - g.x * g.x - g.y * g.y, 0.0)), g.y);
        vec3 p = rd * dist;
        float steep = 1.0 - n.y;
        float occ = m.g;
        float leafy = step(0.5, m.b);
        float tint = fract(m.b * 2.0);
        vec3 spruce = mix(vec3(0.017, 0.026, 0.019), vec3(0.034, 0.043, 0.026), tint);
        vec3 leaf = mix(vec3(0.030, 0.042, 0.018), vec3(0.050, 0.058, 0.025), tint);
        vec3 tree = mix(spruce, leaf, leafy) * (0.72 + 0.56 * m.a);
        float grain = textureLod(uNoise, p * vec3(0.00080, 0.0011, 0.00080), 0.0).r;
        float stand = textureLod(uNoise, p * 0.0031, 0.0).g;
        tree *= 0.62 + 0.76 * stand;
        vec3 grass = mix(vec3(0.044, 0.050, 0.024), vec3(0.078, 0.076, 0.040), m.b) * (0.45 + 1.1 * m.a);
        // Broken rock: bedding planes run almost level, scree and shadow break them up.
        float beds = textureLod(uNoise, p * vec3(0.00055, 0.0042, 0.00055) + 0.3, 0.0).r;
        float scree = textureLod(uNoise, p * 0.0013, 0.0).g;
        float range = smoothstep(6000.0, 8000.0, dist);
        vec3 rock = mix(vec3(0.024, 0.026, 0.031), vec3(0.150, 0.138, 0.124), clamp(beds * 0.95 + scree * 0.75 - 0.42, 0.0, 1.0));
        float alpine = smoothstep(520.0, 980.0, g.b + (grain - 0.5) * 800.0 + (scree - 0.5) * 500.0);
        // Beyond the individually drawn trees the forest is a dark, soft texture.
        vec3 meadow = mix(grass, vec3(0.024, 0.034, 0.020) * (0.8 + 0.45 * stand), smoothstep(3800.0, 6000.0, dist));
        vec3 bare = mix(meadow, rock, clamp(max(alpine, smoothstep(0.34, 0.60, steep) * range), 0.0, 1.0));
        vec3 albedo = mix(bare, tree, m.r);

        float line = mix(1650.0, -700.0, uSnowCover);
        float powder = smoothstep(line, line + 900.0, g.b + (grain - 0.5) * 700.0 + (scree - 0.5) * 900.0);
        // Snow lies on ledges and fills gullies; steep faces shed it and show rock.
        float lies = smoothstep(0.62 + 0.30 * uSnowCover * range, 0.30 + 0.30 * uSnowCover * range, steep + 0.06 + (scree - 0.5) * 0.65 + (beds - 0.5) * 0.30 + (occ - 0.6) * 0.30 * range);
        float holds = mix(lies, mix(smoothstep(0.62, 0.92, n.y + (m.a - 0.5) * 0.70) * smoothstep(0.45, 0.95, occ) * 0.55, 0.10 + 0.10 * stand, 0.92 * smoothstep(350.0, 1100.0, dist)), m.r);
        albedo = mix(albedo, vec3(0.80, 0.84, 0.90), powder * holds);

        float direct = (1.0 - uOvercast * 0.95) * open;
        // While the sun is low, hills keep it from the valley and trees turn their dark side to us.
        direct *= mix(1.0, mix(0.10, 0.75, range), uLowSun);
        float wrap = m.r * 0.18 * (1.0 - 0.8 * uLowSun);
        float sunlit = max((dot(n, uLightDir) + wrap) / (1.0 + wrap), 0.0) * mix(1.0, smoothstep(0.05, 0.75, occ), 0.85);
        vec3 light = uGroundLightCol * sunlit * direct * mix(0.78, 0.46, range);
        light += uAmbient * (0.35 + 0.65 * n.y) * mix(1.0, 0.30 + 0.95 * occ, 0.9) * mix(1.70 + 4.6 * uDusk + 3.2 * uLowSun * (1.0 - uDusk), 3.70 + uSnowNight, uOvercast);
        vec3 ground = albedo * light;
        // Sun shining through the needles of trees between us and it.
        ground += tree * vec3(1.25, 1.35, 0.6) * uGroundLightCol * back * direct * m.r * smoothstep(0.45, 1.0, occ) * 0.13;
        lay(ground, albedo * 0.75 * (0.3 + 0.7 * n.y), cover);
    }

    // ---- Air: haze, fog banks, rain curtains, all measured against real distance ----
    vec3 skyLow = texture(uSky, vec2(vUv.x, 0.335)).rgb;
    // Distant air takes the colour of the sky it stands in front of, clouds included.
    vec4 deck = vDeck;
    skyLow = mix(skyLow, skyLow * deck.a + deck.rgb, 0.85);
    float skyLum = dot(skyLow, vec3(0.2126, 0.7152, 0.0722));
    vec3 hazeCol = mix(mix(skyLow, skyLum * vec3(0.93, 1.0, 1.12), 0.45), murk, clamp(uOvercast + uFog, 0.0, 1.0));
    // After sunset the air between the ridges is lit by the blue sky above, except towards the glow.
    hazeCol = mix(hazeCol, skyLum * vec3(0.42, 0.66, 1.12), 0.92 * uDusk * (1.0 - 0.7 * sunward));
    // At sunrise only the air under the sun is orange; to the sides the ridges stay cool.
    hazeCol = mix(hazeCol, skyLum * vec3(0.90, 0.93, 1.20), 0.78 * uLowSun * (1.0 - uOvercast) * (1.0 - uDusk) * (1.0 - sunward));
    // Hazy mountains come close to the sky behind them but stay darker than it.
    hazeCol *= mix(vec3(1.0), uHazeDim * mix(vec3(1.0), vec3(0.90, 1.0, 1.13), uOvercast * (1.0 - uFog)), cover);
    float landKm = min(dist, 24000.0) * 0.001;
    float skyPath = min(0.42 / max(rd.y + 0.02, 0.02), 9.0);
    float path = mix(skyPath, landKm, cover);
    float hazeAmount = 1.0 - exp(-path * uGroundHaze * mix(0.45, 1.0 + 0.9 * uDusk, cover) * mix(1.0, smoothstep(0.3, 3.0, landKm), cover * max(uLowSun, uFog)));
    // Lightning lights up the murk as well, as far as the haze is made of it.
    float murky = clamp(uOvercast + uFog, 0.0, 1.0);
    lay(hazeCol + uLightCol * 0.010 * back * open * (1.0 - uOvercast), vec3(MURK_FLASH * murky), hazeAmount);

    float thick = uFog + uMist;
    // Morning mist lies on the valley floor: whoever looks up looks over it.
    if (uFog > 0.0 || (thick > 0.01 && rd.y < 0.0)) {
        vec3 glow = mix(murk, hazeCol, 1.0 - clamp(uFog + uOvercast, 0.0, 1.0)) * mix(0.84, 1.06, uFog) + uLightCol * open * (0.004 + 0.016 * back + 0.050 * pow(max(dot(rd, uLightDir), 0.0), 90.0)) * (0.3 + uFog);
        // Mist takes on the colour of the light grazing through it.
        vec3 sunTint = uLightCol / max(dot(uLightCol, vec3(0.2126, 0.7152, 0.0722)), 1e-4);
        glow *= mix(vec3(1.0), min(sunTint, vec3(1.5)), 0.38 * open * (1.0 - uOvercast) * (0.45 + 0.55 * back));
        float jitter = 0.35 + 0.30 * hash12(gl_FragCoord.xy + uJitter * 211.0);
        float lit = 0.0, litWeight = 0.001;
        float limit = min(dist, 6000.0), T = 1.0, prev = 120.0;
        for (int i = 0; i < 20; i++) {
            float f = (float(i) + jitter) / 20.0;
            float t = 120.0 * pow(50.0, f);
            if (t > limit) t = limit;
            vec3 p = rd * (0.5 * (prev + t));
            float drift = uTime * (1.4 + 0.35 * uWindMs);
            vec3 w = vec3(p.x + drift, p.y * 2.2 - uTime * 0.4, p.z + drift * 0.3);
            float bank = textureLod(uNoise, w * 0.00110, 0.0).r;
            float wisp = textureLod(uNoise, w * 0.0041 + 0.4, 0.0).r;
            float body = smoothstep(0.30, 0.78, bank * 0.62 + wisp * 0.40);
            float above = p.y + 250.0;
            // Fog fills the valley; its ragged top slowly rises and sinks.
            float roof = mix(40.0, 420.0, uFog) * (0.55 + 0.9 * bank);
            float density = uFog * uFog * (0.00016 + 0.0013 * body) * exp(-max(above - roof, 0.0) / mix(22.0, 170.0, uFog)) * mix(1.0, 0.10 + 2.3 * smoothstep(420.0, 2400.0, t), smoothstep(0.35, 0.65, uFog))
                + uMist * 0.0034 * body * exp(-max(above, 0.0) / 20.0) * smoothstep(1700.0, 2600.0, t);
            float stepT = exp(-density * max(t - prev, 0.0));
            // Dense banks catch more light than the thin air between them.
            lit += T * (1.0 - stepT) * (0.80 + 0.42 * body);
            litWeight += T * (1.0 - stepT);
            T *= stepT;
            prev = t;
            if (t >= limit) break;
        }
        lay(glow * mix(1.0, lit / litWeight, step(0.002, litWeight)), vec3(MURK_FLASH), 1.0 - T);
    }
    if (uLowClouds > 0.0 && rd.y > 0.0 && rd.y < 0.32) {
        // Damp air makes high, distant rock paler, but never takes it away.
        float up = rd.y * dist * 0.001;
        float pale = cover * smoothstep(5000.0, 13000.0, dist) * smoothstep(0.35, 1.9, up) * uLowClouds;
        vec3 body = deck.a < 0.97 ? deck.rgb / (1.0 - deck.a) : hazeCol;
        vec3 lit = mix(hazeCol, body, 0.45) * 1.12 + uLightCol * open * (1.0 - uOvercast) * (0.012 + 0.030 * back);
        vec3 shaded = mix(hazeCol, body, 0.55) * 0.80;
        // Air in the shadow of a dark deck is darker too.
        lay(hazeCol * mix(0.74, 1.0, open), vec3(MURK_FLASH * murky), 0.34 * pale);
        // One bank behind the nearer summits, one in front of them: the range stands in the clouds.
        if (dist > 11500.0) throughLowClouds(rd, 11.5, 0.23, lit, shaded, 0.72);
        if (dist > 7000.0) throughLowClouds(rd, 7.0, 0.68, lit, shaded, 0.80);
    }
    if (uThunder > 0.0) {
        // Under a thunderstorm rain comes down in separate shafts, far away and slanting with the wind.
        float slant = ndc.x * uTan.x + rd.y * 0.35 - uTime * 0.0016;
        float shaft = smoothstep(0.50, 0.70, textureLod(uNoise, vec3(slant * 0.62, 0.35, 0.21), 0.0).r + 0.10 * (textureLod(uNoise, vec3(slant * 4.1, rd.y * 0.5, 0.6), 0.0).r - 0.5));
        shaft *= smoothstep(0.40, 0.12, rd.y) * mix(1.0, smoothstep(5000.0, 12000.0, dist), cover);
        lay(murk * 0.62, vec3(MURK_FLASH * 0.62), 0.55 * shaft * uThunder);
    }
    oFront = vec4(min(col, vec3(60.0)), through);
    // Fog is sampled at random depths; over a few keyframes that evens out.
    if (uKeep > 0.0) oFront = mix(oFront, texture(uBefore, vUv), uKeep);
    oFlash = vec4(flash, 1.0);
}
"""

    /** For every pixel of the picture: r = share covered by land, g = 1000 / its distance in metres. */
    const val LAND_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uTerrain;
void main() {
    float a = texelFetch(uTerrain, ivec2(gl_FragCoord.xy), 0).a;
    o = vec4(step(0.5, a), a > 0.5 ? 1000.0 / a : 0.0, 0.0, 1.0);
}
"""

    /**
     * What the shore looks like depends on nothing but the place along it: r = how far the waterline is
     * from its usual height, g = where washed stones catch light.
     */
    const val SHORE_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler3D uNoise;
void main() {
    float x = vUv.x;
    // Seen from this far a shore is all but straight.
    float bays = textureLod(uNoise, vec3(x * 0.42 + 0.21, 0.13, 0.52), 0.0).r - 0.5;
    float points = textureLod(uNoise, vec3(x * 1.70 + 0.40, 0.61, 0.27), 0.0).g - 0.5;
    float crumbs = textureLod(uNoise, vec3(x * 7.0, 0.37, 0.80), 0.0).b - 0.5;
    float stones = textureLod(uNoise, vec3(x * 2.6 + 0.15, 0.21, 0.44), 0.0).g + 0.25 * (textureLod(uNoise, vec3(x * 21.0, 0.6, 0.1), 0.0).g - 0.5);
    o = vec4(bays * 0.020 + points * 0.0075 + crumbs * 0.0024, smoothstep(0.58, 0.72, stones), 0.0, 1.0);
}
"""

    /**
     * The picture as it is at this very moment, from the last two keyframes. Clouds are moved to where
     * the wind has carried them since, and one keyframe fades into the next, so that nobody can tell
     * how seldom they are made. Exposure is applied here: from now on 1 is about as bright as paper.
     * a = share of light that comes from clouds.
     */
    const val COMPOSITE_FS = HEAD + CAMERA + PADDED + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uStill0, uStill1, uClouds0, uClouds1, uAux0, uAux1, uFront0, uFront1, uShafts0, uShafts1, uFlash0, uFlash1;
uniform sampler2D uLand, uTitle, uTitleBefore;
uniform sampler3D uNoise;
uniform vec2 uCloudTexel, uDrift0, uDrift1;
/** xy = where the sun is, z = whether it shines. */
uniform vec3 uSun0, uSun1;
/** Light of the sun, exposure included, and exposure alone. */
uniform vec4 uLight0, uLight1;
uniform float uShaftGain0, uShaftGain1;
/** Share of keyframe 1. */
uniform float uMix;
/** 1 if there is no keyframe 0 any more, only the finished picture of one, in uFront0. */
uniform float uFrozen;
/** 1 while one sky gives way to a different one. */
uniform float uDissolves;
uniform float uTime, uWindMs, uRain, uRainWind, uThunder;
uniform vec3 uVeil, uFlashCol;
uniform vec3 uTitleInk, uTitleInkBefore;
/** Rows that letters can be in, strength, share of the new letters. */
uniform vec4 uTitlePlace;
uniform float uTitleShade, uTitleShadeBefore;

/**
 * Clouds are drawn small. Enlarged the usual way, between two pixels in a straight line, every one of
 * them would show as a soft square; a cubic B-spline has no corners. Four samples stand for sixteen.
 */
vec4 softClouds(sampler2D clouds, vec2 uv) {
    vec2 p = uv / uCloudTexel - 0.5, f = fract(p);
    vec2 g = 1.0 - f;
    vec2 w0 = g * g * g / 6.0, w3 = f * f * f / 6.0;
    vec2 w1 = 2.0 / 3.0 - 0.5 * f * f * (2.0 - f), w2 = 1.0 - w0 - w1 - w3;
    vec2 a = w0 + w1, b = w2 + w3;
    vec2 i = floor(p) + 0.5;
    vec2 lo = (i - 1.0 + w1 / a) * uCloudTexel, hi = (i + 1.0 + w3 / b) * uCloudTexel;
    return (texture(clouds, lo) * a.x + texture(clouds, vec2(hi.x, lo.y)) * b.x) * a.y
        + (texture(clouds, vec2(lo.x, hi.y)) * a.x + texture(clouds, hi) * b.x) * b.y;
}


vec4 view(
    sampler2D still, sampler2D clouds, sampler2D aux, sampler2D front, sampler2D flash,
    vec2 drift, vec3 sun, vec4 light, vec2 place, vec2 plane, vec3 rd
) {
    vec4 f = texture(front, place);
    vec4 sum = vec4(f.rgb, 0.0);
    vec3 lit = vec3(0.0);
    if (f.a > 0.002) {
        vec2 a = texture(aux, padded(vUv)).rg;
        vec3 p = rd * a.g;
        p.xz += drift;
        vec4 c = softClouds(clouds, padded(project(p) * 0.5 + 0.5));
        vec3 sky = texture(still, vUv).rgb;
        if (sun.z > 0.0) {
            float ang = length(plane - sun.xy);
            float disc = 1.0 - smoothstep(0.0105, 0.0125, ang);
            float limb = sqrt(max(1.0 - (ang * ang) / 0.000156, 0.0));
            float open = c.a * c.a;
            sky += light.rgb / light.a * (disc * (0.6 + 0.4 * limb) * 12.0 + 0.55 * exp(-ang * 38.0) + 0.085 * exp(-ang * 12.0) + 0.004 * exp(-ang * 5.0)) * sun.z * open * open;
        }
        sum = vec4((sky * c.a + c.rgb) * f.a + f.rgb, 1.0 - c.a);
        lit = vec3((a.r * 3.4 + 0.05 * (1.0 - c.a)) * f.a);
    }
    if (uFlashCol.g > 0.0) sum.rgb += uFlashCol / light.a * (lit + texture(flash, place).rgb);
    return vec4(min(sum.rgb, vec3(60.0)) * light.a, sum.a);
}

vec3 lettered(vec3 col, sampler2D title, float lod, vec3 ink, float shade, float behind) {
    vec2 at = vec2(vUv.x, 1.0 - vUv.y);
    col *= 1.0 - shade * textureLod(title, at, 5.0).r * behind;
    return mix(col, ink, textureLod(title, at, lod).r * behind);
}

void main() {
    vec2 ndc = vUv * 2.0 - 1.0;
    vec3 rd = viewRay(ndc);
    vec2 plane = vec2(ndc.x * uTan.x, (ndc.y + HORIZON) * uTan.y);
    vec2 place = vUv;
    vec2 ground = texture(uLand, vUv).rg;
    if (ground.g > 0.0) {
        // Wind moves the crowns of nearby trees; distant ones barely shift on screen.
        float gust = sin(uTime * 1.1 + ndc.x * 7.0) * 0.6 + sin(uTime * 2.7 + ndc.x * 19.0 + ndc.y * 11.0) * 0.4;
        place.x += gust * uWindMs * 0.000020 * min(ground.g, 5.0);
        ground = texture(uLand, place).rg;
    }
    float cover = ground.r;
    vec4 now = vec4(0.0);
    if (uMix > 0.0) now = view(uStill1, uClouds1, uAux1, uFront1, uFlash1, uDrift1, uSun1, uLight1, place, plane, rd);
    if (uMix < 1.0) {
        vec4 before = uFrozen > 0.5 ? texture(uFront0, vUv)
            : view(uStill0, uClouds0, uAux0, uFront0, uFlash0, uDrift0, uSun0, uLight0, place, plane, rd);
        if (uDissolves > 0.5) {
            // Half way between day and night is what the eye takes for it, not half the light: that is still day.
            now = vec4(mix(sqrt(max(before.rgb, 0.0)), sqrt(max(now.rgb, 0.0)), uMix), mix(before.a, now.a, uMix));
            now.rgb *= now.rgb;
        } else {
            now = mix(before, now, uMix);
        }
    }
    vec3 col = now.rgb;
    // Found out here: next to pixels that skip the letters the GPU could not tell their size.
    float lod = max(log2(float(textureSize(uTitle, 0).x) * dFdx(vUv.x)), 0.0);
    if (uTitlePlace.z > 0.0 && vUv.y > uTitlePlace.x && vUv.y < uTitlePlace.y) {
        // Letters standing in the valley: ridges and treetops cover their feet, and everything
        // drawn after this line (rain, snow, light shafts) passes in front of them.
        float behind = (1.0 - cover) * uTitlePlace.z;
        vec3 with = lettered(col, uTitle, lod, uTitleInk, uTitleShade, behind);
        if (uTitlePlace.w < 1.0) with = mix(lettered(col, uTitleBefore, lod, uTitleInkBefore, uTitleShadeBefore, behind), with, uTitlePlace.w);
        col = with;
    }
    if (uRain > 0.02) {
        // Rain too far away to see as drops forms grey sheets that sweep past on the gusts.
        vec2 lean = vec2(ndc.x * uTan.x + (ndc.y + HORIZON) * uTan.y * uRainWind * 0.11, ndc.y);
        float sheet = textureLod(uNoise, vec3(lean.x * 0.55 - uTime * 0.030, lean.y * 0.10 + uTime * 0.16, uTime * 0.012), 0.0).r;
        float fineSheet = textureLod(uNoise, vec3(lean.x * 2.6 - uTime * 0.05, lean.y * 0.22 + uTime * 0.55, 0.5), 0.0).r;
        float path = cover > 0.5 ? 1.0 / max(ground.g, 0.04) : min(0.42 / max(viewRay(ndc).y + 0.02, 0.02), 9.0);
        float veil = smoothstep(0.35, 0.85, sheet * 0.7 + fineSheet * 0.35) * uRain * uRain * (1.0 - exp(-path * 1.6));
        col = mix(col, uVeil, veil * 0.40 * (1.0 - 0.6 * uThunder));
    }

    // Shafts hang in the air above the land; close ground is only lightly veiled by them.
    if (uShaftGain0 + uShaftGain1 > 0.0) {
        vec3 shaft = uLight1.rgb * texture(uShafts1, vUv).r * uShaftGain1 * uMix;
        if (uMix < 1.0 && uFrozen < 0.5) shaft += uLight0.rgb * texture(uShafts0, vUv).r * uShaftGain0 * (1.0 - uMix);
        col += shaft * (1.0 - 0.94 * cover);
    }
    o = vec4(col, now.a);
}
"""

    /** Rain, snow and hail: a motion-blurred, defocused capsule per simulated particle. */
    const val PARTICLE_VS = HEAD + CAMERA + """
layout(location = 0) in vec4 aBody;
layout(location = 1) in vec4 aMotion;
uniform float uPixel, uShutter;
/** Seconds since the drops were last moved: they fly on from there. */
uniform float uAhead;
out vec2 vP;
flat out float vRound;
flat out float vAlpha;
flat out float vSoft;
flat out float vKind;
flat out float vSeed;
void main() {
    vec3 body = aBody.xyz + aMotion.xyz * uAhead;
    float z = max(body.z, 0.3);
    vKind = floor(aMotion.w);
    vSeed = fract(aMotion.w) * 10.0;
    vec3 tail = body - aMotion.xyz * uShutter * (vKind == 1.0 ? 0.22 : 1.0);
    tail.z = max(tail.z, 0.3);
    // Work in view-space tangents, where x and y share one scale.
    vec2 a = body.xy / z, b = tail.xy / tail.z;
    vec2 d = b - a;
    float len = length(d);
    d = len > 1e-6 ? d / len : vec2(0.0, 1.0);
    // Slightly oversized: a camera's glare around each particle makes it read larger.
    float real = (vKind == 1.0 ? 0.85 : 0.95) * aBody.w / z;
    float focus = vKind == 1.0 ? 3.2 : 4.5;
    float blur = (vKind == 1.0 ? 0.0034 : 0.0016) * abs(1.0 / z - 1.0 / focus);
    float r = max(sqrt(real * real + blur * blur), uPixel * 0.62);
    // Light is spread over the blurred area, so blurred particles get fainter.
    // Falling off slower than pure area keeps thin distant drops visible, as wet sparkle does.
    vAlpha = pow(real / r, vKind == 1.0 ? 1.15 : 0.62) * smoothstep(0.45, 0.95, z);
    // Against dark woods a drop has no bright sky behind it to refract.
    if (vKind != 1.0) vAlpha *= mix(0.32, 1.0, smoothstep(-0.10, 0.12, body.y / z));
    vSoft = clamp(blur / real, 0.0, 1.0);
    vec2 corner = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
    float halfLen = 0.5 * len + r;
    vRound = r / halfLen;
    vP = corner;
    vec2 p = 0.5 * (a + b) + d * corner.y * halfLen + vec2(-d.y, d.x) * corner.x * r;
    gl_Position = vec4(p.x / uTan.x, p.y / uTan.y - HORIZON, 0.0, 1.0);
}
"""

    const val PARTICLE_FS = HEAD + """
in vec2 vP;
flat in float vRound;
flat in float vAlpha;
flat in float vSoft;
flat in float vKind;
flat in float vSeed;
out vec4 o;
uniform vec3 uRain, uSnow;
uniform float uAlpha;
void main() {
    // Distance from the capsule axis, 0 in the middle, 1 at the outline.
    float along = max(abs(vP.y) - (1.0 - vRound), 0.0) / vRound;
    float d = length(vec2(vP.x, along));
    if (d >= 1.0) discard;
    if (vKind == 0.0) {
        // Water is a lens: bright rim, darker core, and the falling end is the sharpest.
        float body = 1.0 - d * d;
        float taper = smoothstep(1.0, -0.75, vP.y);
        float lens = mix(0.75, 1.45, vP.x * 0.5 + 0.5);
        float a = body * mix(0.25, 1.0, taper) * min(vAlpha * 1.45, 0.80);
        o = vec4(uRain * lens * a, a) * uAlpha;
    } else {
        float ang = atan(vP.y, vP.x) + vSeed * 6.28;
        float ragged = 0.80 + 0.11 * sin(ang * 3.0 + vSeed * 9.0) + 0.08 * sin(ang * 5.0 - vSeed * 5.0);
        float crisp = smoothstep(ragged, ragged * 0.30, d);
        float disc = (1.0 - smoothstep(0.55, 1.0, d)) * 0.8;
        float a = mix(crisp, disc, vSoft) * min(vAlpha * 1.5, 0.92);
        // Clumps of crystals shade themselves.
        float shade = 0.86 + 0.20 * vP.y * (1.0 - vSoft);
        o = vec4(uSnow * shade * a, a * 0.96) * uAlpha;
    }
}
"""

    const val BOLT_VS = HEAD + """
layout(location = 0) in vec4 aLine;
layout(location = 1) in vec3 aInfo;
uniform float uReveal, uAspect;
out vec2 vP;
out float vPower;
void main() {
    vec2 corner = vec2(float(gl_VertexID & 1) * 2.0 - 1.0, float(gl_VertexID >> 1));
    vec2 a = vec2(aLine.x * uAspect, aLine.y), b = vec2(aLine.z * uAspect, aLine.w);
    vec2 d = b - a;
    float len = max(length(d), 1e-5);
    d /= len;
    float w = 0.021 * (0.35 + 0.65 * aInfo.x);
    vec2 p = mix(a - d * w * 0.15, b + d * w * 0.15, corner.y) + vec2(-d.y, d.x) * corner.x * w;
    vP = corner;
    vPower = aInfo.y * step(aInfo.z, uReveal);
    gl_Position = vec4(p.x / uAspect, p.y, 0.0, 1.0);
}
"""

    const val BOLT_FS = HEAD + """
in vec2 vP;
in float vPower;
out vec4 o;
uniform vec3 uColor;
uniform float uGain;
void main() {
    float x = abs(vP.x);
    float core = smoothstep(0.13, 0.05, x);
    float halo = exp(-x * 9.0) * 0.045 * (1.0 - x);
    o = vec4((vec3(1.0) * core * 1.0 + uColor * halo) * vPower * uGain, 0.0);
}
"""

    /** Water on glass. rg = lens offset, b = thickness, a = coverage (thresholded so drops merge). */
    const val DROP_VS = HEAD + """
layout(location = 0) in vec4 aDrop;
layout(location = 1) in float aStretch;
uniform float uPaneAspect;
out vec2 vP;
out float vSeed;
out float vSize;
void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
    vP = corner;
    vSeed = aDrop.w;
    vSize = aDrop.z;
    vec2 p = aDrop.xy + vec2(corner.x, -corner.y * aStretch) * aDrop.z * 1.35;
    gl_Position = vec4(p.x * 2.0 - 1.0, 1.0 - p.y / uPaneAspect * 2.0, 0.0, 1.0);
}
"""

    const val DROP_FS = HEAD + """
in vec2 vP;
in float vSeed;
in float vSize;
out vec4 o;
void main() {
    vec2 p = vP;
    // Gravity makes drops heavier at the bottom; surface irregularities bend the outline.
    p.x *= 1.0 + 0.26 * clamp(p.y, -0.3, 1.0);
    float ang = atan(p.y, p.x);
    float wobble = 0.055 * sin(ang * 2.0 + vSeed * 6.3) + 0.04 * sin(ang * 3.0 + vSeed * 17.0);
    float d = length(p) * (1.0 + wobble);
    if (d > 1.0) discard;
    float a = clamp((1.0 - d) * 2.6, 0.0, 1.0);
    vec2 lens = p * (0.35 + 0.65 * d);
    o = vec4(lens * 0.5 + 0.5, clamp(vSize * 40.0, 0.05, 1.0), a);
}
"""

    const val WIPE_FS = HEAD + """
in vec2 vP;
in float vSeed;
in float vSize;
out vec4 o;
void main() {
    float a = smoothstep(1.0, 0.55, length(vP * vec2(1.35, 1.0)));
    o = vec4(0.0, 0.0, 0.0, a);
}
"""

    /** White where there is land: what can hide something standing in the valley. */
    const val RIDGE_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uTerrain;
void main() {
    o = vec4(step(0.5, texelFetch(uTerrain, ivec2(gl_FragCoord.xy), 0).a));
}
"""

    /** [FULLSCREEN_VS] for passes that need to know how much of the sun's disc clears clouds and ridges. */
    const val SCREEN_VS = HEAD + PADDED + """
out vec2 vScreen;
/** The same for every pixel, so found once. */
flat out float vSeen;
uniform sampler2D uClouds0, uClouds1, uLand;
uniform vec2 uRes, uLightUv;
uniform float uFlare, uMix;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vScreen = p;
    vSeen = 0.0;
    if (uFlare > 0.0) {
        for (int i = 0; i < 9; i++) {
            float a = float(i) * 2.4;
            vec2 at = uLightUv + vec2(cos(a) * uRes.y / uRes.x, sin(a)) * 0.0045 * sqrt(float(i));
            float open = mix(textureLod(uClouds0, padded(at), 0.0).a, textureLod(uClouds1, padded(at), 0.0).a, uMix);
            vSeen += open * (1.0 - step(0.5, textureLod(uLand, at, 0.0).r));
        }
        vSeen /= 9.0;
        vSeen *= vSeen * uFlare;
    }
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

    /** Glow around bright things. It has no detail, so a small picture of it is enough. */
    const val BLOOM_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uScene;
vec3 tapBlur(vec2 uv, float lod) {
    vec2 e = exp2(lod) * 0.75 / vec2(textureSize(uScene, 0));
    return 0.25 * (textureLod(uScene, uv + e, lod).rgb + textureLod(uScene, uv - e, lod).rgb
        + textureLod(uScene, uv + vec2(e.x, -e.y), lod).rgb + textureLod(uScene, uv + vec2(-e.x, e.y), lod).rgb);
}
void main() {
    o = vec4(tapBlur(vUv, 2.0) * 0.30 + tapBlur(vUv, 3.5) * 0.28 + tapBlur(vUv, 5.0) * 0.24 + tapBlur(vUv, 6.5) * 0.18, 1.0);
}
"""

    /**
     * The mean of a picture in a single pixel. Its smallest mip level would be that too, if every driver
     * made it with care: at odd sizes some simply leave out a row.
     */
    const val AVERAGE_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uScene;
void main() {
    vec4 sum = vec4(0.0);
    for (int y = 0; y < 40; y++) for (int x = 0; x < 27; x++) sum += textureLod(uScene, (vec2(float(x), float(y)) + 0.5) / vec2(27.0, 40.0), 3.0);
    o = sum / 1080.0;
}
"""

    /** Two sets of letters, partly one and partly the other, as one. */
    const val BLEND_TITLES_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uOld, uNew;
uniform float uShare;
void main() { o = vec4(mix(texture(uOld, vUv).r, texture(uNew, vUv).r, uShare)); }
"""

    /** One step of a wide, soft blur, for the glass on the page. */
    const val BLUR_FS = HEAD + """
in vec2 vUv;
out vec4 o;
uniform sampler2D uPictureSharp;
uniform vec2 uStep;
void main() {
    vec3 sum = texture(uPictureSharp, vUv).rgb * 0.204;
    sum += (texture(uPictureSharp, vUv + uStep * 1.407).rgb + texture(uPictureSharp, vUv - uStep * 1.407).rgb) * 0.304;
    sum += (texture(uPictureSharp, vUv + uStep * 3.294).rgb + texture(uPictureSharp, vUv - uStep * 3.294).rgb) * 0.094;
    o = vec4(sum, 1.0);
}
"""

    /** Stray light in the lens (rgb) and sunbeams (a). Nothing in it is sharp, so it is drawn small. */
    const val GLARE_FS = HEAD + """
in vec2 vScreen;
flat in float vSeen;
out vec4 o;
uniform sampler3D uNoise;
uniform vec2 uRes, uLightUv;
uniform float uTime;

/** One reflection between two lens surfaces: a soft disc, brighter at its edge, fringed with colour. */
vec3 ghost(vec2 p, vec2 at, float size, vec3 coating) {
    float d = length(p - at) / size;
    // Glass bends each colour a little differently, so the three discs do not quite coincide.
    vec3 r = d * vec3(0.965, 1.0, 1.04);
    vec3 disc = 1.0 - smoothstep(vec3(0.70), vec3(1.0), r);
    vec3 edge = smoothstep(vec3(0.35), vec3(0.95), r) * disc;
    // Light crosses the glass at a slant, so one side of every reflection is brighter.
    float slant = 0.62 + 0.38 * dot((p - at) / (d * size + 1e-5), normalize(at + 1e-5)) * min(d, 1.0);
    return coating * (disc * 0.42 + edge * 0.62) * slant;
}

/**
 * Stray light inside the lens. Reflections line up through the centre of the picture, opposite the
 * sun, and sway a little as if the camera were hand-held. No spikes: those come from a closed
 * aperture, and the eye has none.
 */
vec3 lensFlare(vec2 uv, vec2 light, float aspect) {
    vec2 k = vec2(aspect, 1.0);
    vec2 sway = vec2(sin(uTime * 0.31) + 0.5 * sin(uTime * 0.73), cos(uTime * 0.23) + 0.5 * cos(uTime * 0.57)) * 0.0025;
    vec2 p = (uv - 0.5) * k;
    vec2 s = (light - 0.5 + sway) * k;
    vec3 f = vec3(0.0);
    f += ghost(p, s * 0.42, 0.030, vec3(1.00, 0.72, 0.38)) * 0.12;
    f += ghost(p, s * 0.16, 0.014, vec3(0.55, 0.95, 0.80)) * 0.25;
    f += ghost(p, -s * 0.22, 0.052, vec3(0.45, 0.62, 1.00)) * 0.10;
    f += ghost(p, -s * 0.46, 0.022, vec3(1.00, 0.55, 0.62)) * 0.55;
    f += ghost(p, -s * 0.78, 0.105, vec3(0.50, 0.85, 0.72)) * 0.13;
    f += ghost(p, -s * 1.12, 0.040, vec3(0.85, 0.62, 1.00)) * 0.18;
    // A thin ring around the sun, split into colours and strongest on the side facing the centre.
    vec2 q = p - s;
    float r = length(q);
    vec3 band = exp(-pow((vec3(r) - vec3(0.262, 0.250, 0.239)) / 0.0125, vec3(2.0)));
    float facing = 0.5 + 0.5 * dot(normalize(q + 1e-5), normalize(-s + 1e-5));
    f += band * vec3(1.0, 0.92, 0.95) * 0.05 * facing * facing;
    return f * 0.020;
}

void main() {
    o = vec4(0.0);
    if (vSeen <= 0.0005) return;
    float aspect = uRes.x / uRes.y;
    vec2 q = (vScreen - uLightUv) * vec2(aspect, 1.0);
    float r = length(q);
    // Sunbeams: broad soft shafts fanning out, each slowly brightening and fading.
    // A shaft is a gap between clouds: it stays where it is, and brightens or dies as they drift
    // across. That takes the better part of a minute, with pauses, and no two shafts keep time.
    float pace = uTime + 6.5 * sin(uTime * 0.071) + 2.6 * sin(uTime * 0.173 + 1.1);
    vec2 ring = q / max(r, 1e-5);
    float broad = textureLod(uNoise, vec3(ring * 0.31 + 0.5, pace * 0.0040), 0.0).r;
    float narrow = textureLod(uNoise, vec3(ring * 0.74 + 0.5, 0.4 + pace * 0.0062), 0.0).r;
    float beams = smoothstep(0.40, 0.92, broad * 0.66 + narrow * 0.38);

    o = vec4(lensFlare(vScreen, uLightUv, aspect), beams);
}
"""

    private const val FINAL = """
in vec2 vScreen;
flat in float vSeen;
out vec4 o;
/** Where in the picture this pixel looks: straight ahead, or up again from the water. */
vec2 vUv;
uniform sampler2D uScene, uBloomMap, uBeads, uDrops, uLand, uGlare, uShoreline, uInAir;
uniform float uFalls;
uniform sampler3D uNoise;
uniform vec2 uRes, uLightUv;
uniform vec3 uLightCol;
uniform sampler2D uTitle;
uniform float uTitleBlocks, uPicture, uShore, uShoreMist, uRippleWind, uRainfall;
uniform vec3 uFloor, uMistCol;
uniform float uMoonlit, uGlass, uBloom, uBeams, uFade, uTime, uScrim, uNight, uPunch, uDaylight;

vec3 tapBlur(vec2 uv, float lod) {
    vec2 e = exp2(lod) * 0.75 / vec2(textureSize(uScene, 0));
    return 0.25 * (textureLod(uScene, uv + e, lod).rgb + textureLod(uScene, uv - e, lod).rgb
        + textureLod(uScene, uv + vec2(e.x, -e.y), lod).rgb + textureLod(uScene, uv + vec2(-e.x, e.y), lod).rgb);
}

vec3 aces(vec3 v) {
    v = mat3(0.59719, 0.07600, 0.02840, 0.35458, 0.90834, 0.13383, 0.04823, 0.01566, 0.83777) * v;
    v = (v * (v + 0.0245786) - 0.000090537) / (v * (0.983729 * v + 0.4329510) + 0.238081);
    return clamp(mat3(1.60475, -0.10208, -0.00327, -0.53108, 1.10813, -0.07276, -0.07367, -0.00605, 1.07602) * v, 0.0, 1.0);
}

vec3 throughDrop(vec4 w, float scale, float lod, out float mask) {
    mask = smoothstep(0.30, 0.46, w.a);
    vec2 lens = (w.rg - 0.5) * 2.0;
    float r = length(lens);
    // A drop is a tiny fisheye: it shows the whole landscape upside down.
    vec2 uv = vec2(mix(0.5, vUv.x, 0.55) - lens.x * 0.42, mix(0.34, vUv.y, 0.22) - lens.y * 0.40 * scale);
    uv = clamp(uv, vec2(0.02), vec2(0.98));
    vec3 c = tapBlur(uv, lod);
    float rim = smoothstep(0.55, 1.0, r);
    c *= mix(1.12, 0.62, rim);
    c += tapBlur(vec2(vUv.x, 0.8), 6.0) * mix(0.18, 0.55, smoothstep(0.20, 0.42, vUv.y)) * smoothstep(0.26, 0.05, length(lens - vec2(-0.28, 0.44)));
    return c;
}

#ifdef LAKE
/**
 * Slope of the lake surface at a point given in metres-like coordinates. Smooth trains of waves, bent
 * and gathered into groups by slow noise. [fine] is the size of one pixel in these coordinates: waves
 * too small to be seen one by one are left out here and come back as [rough], a vertical smear.
 */
vec2 ripples(vec2 at, float rain, float fine, out float rough) {
    vec2 bend = textureLod(uNoise, vec3(at * vec2(0.035, 0.060) + uTime * vec2(0.0012, 0.0050), 0.30 + uTime * 0.0040), 0.0).rg - 0.5;
    float group = textureLod(uNoise, vec3(at * vec2(0.055, 0.105) + uTime * vec2(-0.0020, 0.0085), 0.71 + uTime * 0.0055), 0.0).r;
    vec2 slope = vec2(0.0);
    rough = 0.0;
    float k = 0.95, amp = 0.36, lean = 0.16;
    for (int i = 0; i < 6; i++) {
        // Short waves are slower, as gravity has it, and every train comes from its own direction.
        float phase = (at.y + at.x * lean) * k + (bend.x * 7.0 + bend.y * 5.0 * float(i & 1)) * sqrt(k) + uTime * 1.05 * sqrt(k) + float(i) * 2.4;
        float seen = 1.0 - smoothstep(0.45, 1.5, k * fine);
        float a = amp * mix(0.45, 1.25, smoothstep(0.32, 0.70, group + 0.10 * sin(float(i) * 1.7)));
        slope += a * seen * vec2(lean * 1.6, 1.0) * cos(phase);
        rough += a * (1.0 - seen);
        k *= 1.62;
        amp *= 0.70;
        lean = -lean * 1.28;
    }
    slope *= 0.50 + 0.085 * uRippleWind;
    rough *= 0.50 + 0.085 * uRippleWind;
    if (rain > 0.0) {
        // Every drop sends out a ring that widens and dies away.
        for (int k = 0; k < 2; k++) {
            vec2 g = at * (k == 0 ? 2.3 : 3.7) + float(k) * 7.3;
            vec2 id = floor(g);
            vec3 h = hash33(vec3(id, float(k) * 19.0 + 5.0));
            float beat = uTime * (0.55 + 0.35 * h.z) + h.z * 9.0;
            float age = fract(beat);
            vec3 spot = hash33(vec3(id, floor(beat) + float(k) * 31.0));
            if (spot.z < 0.25 + 0.75 * rain) {
                vec2 d = g - id - (0.25 + 0.5 * spot.xy);
                float r = length(d);
                float ring = sin((r - age * 0.46) * 46.0) * smoothstep(0.09, 0.0, abs(r - age * 0.46)) * (1.0 - age) * (1.0 - age);
                slope += d / (r + 1e-4) * ring * 1.3;
            }
        }
    }
    return slope;
}
#endif

void main() {
    vUv = vScreen;
    // 0 on land and sky, otherwise how far the water is from the shore, towards the viewer.
    float water = 0.0, glint = 0.5, bank = 1.0, spot = 0.0;
    // Where this pixel really is, before the water bends the look of it.
    vec2 place = vUv;
    vec3 col;
    float cloudy = 0.0;
    vec2 along = vec2(0.0);
    if (uPicture > 0.0) {
        vUv.y = (vScreen.y - (1.0 - uPicture)) / uPicture;
        place = vUv;
        along = texture(uShoreline, vec2(vUv.x, 0.5)).rg;
        bank = vUv.y - uShore - along.r;
    }
#ifdef LAKE
    if (bank < 0.0) {
        float below = -bank;
        water = max(below, 1e-4);
        // Rows of water close to the shore are far away and squeezed together.
        float reach = 1.0 / (below + 0.045);
        vec2 at = vec2((vUv.x - 0.5) * reach * 1.5, reach * 1.9);
        float rough;
        vec2 slope = ripples(at, uRainfall, 1.9 * reach * reach / uRes.y, rough);
        glint = clamp(0.5 + slope.y * 0.9, 0.0, 1.0);
        spot = slope.x;
        float sway = 0.004 + 0.105 * below;
        // The bank is mirrored where it stands, the far mountains about the level of the water.
        float axis = mix(place.y + below, uShore, smoothstep(0.0, 0.10, below));
        vUv = vec2(vUv.x + slope.x * sway * 0.5, axis + (axis - place.y) * 0.94 + slope.y * sway);
        vUv = clamp(vUv, vec2(0.003), vec2(0.997));
        // Waves tilt towards us and away, hardly ever sideways: a mirror image on water is drawn out
        // up and down, the more so the closer it is.
        float drawn = (0.0025 + 0.060 * below) * (0.35 + 1.5 * rough) + 0.022 * below;
        float lod = 0.3 + 2.4 * smoothstep(0.03, 0.50, water);
        col = vec3(0.0);
        // Out on the lake the reflection is faint and soft: fewer samples of a softer picture are the same there.
        int n = water < 0.24 ? 3 : (water < 0.46 ? 2 : 1);
        lod += 0.5 * float(3 - n);
        float weight = 0.0;
        for (int i = -n; i <= n; i++) {
            float o = float(i) / float(n + (3 - n) / 2);
            float w = 1.0 - 0.55 * o * o;
            vec4 seen = textureLod(uScene, vUv + vec2(0.0, o * drawn), lod);
            col += seen.rgb * w;
            weight += w;
            if (i == 0) cloudy = seen.a;
        }
        col /= weight;
        // Water never gives back all the light it gets.
        col *= 0.86;
    } else {
        vec4 seen = textureLod(uScene, vUv, 0.0);
        col = seen.rgb;
        cloudy = seen.a;
    }
#else
    vec4 plain = textureLod(uScene, vUv, 0.0);
    col = plain.rgb;
    cloudy = plain.a;
#endif
    if (uPicture > 0.0) {
        // Under the bank it is damp and dark; here and there a strip of washed stones catches light.
        col *= 1.0 - (bank > 0.0 ? 0.40 * exp(-bank * 170.0) : 0.30 * exp(bank * 90.0));
        float strip = smoothstep(0.0, 0.0008, bank) * (1.0 - smoothstep(0.0014, 0.0030, bank));
        col = mix(col, vec3(dot(col, vec3(0.33))) * vec3(1.35, 1.30, 1.20), 0.45 * strip * along.g);
    }
    // Kilometres of moving air soften the far range.
    vec2 land = texture(uLand, vUv).rg;
    float ridge = land.g > 0.0 ? 1000.0 / land.g : 0.0;
    float far = smoothstep(6500.0, 15000.0, ridge);
    if (far > 0.0) col = mix(col, tapBlur(vUv, 0.7), 0.6 * far);
    if (uGlass > 0.0 && water <= 0.0) {
        // The eye focuses near the pane, so the world behind softens slightly.
        col = mix(col, tapBlur(vUv, 1.0), 0.55 * uGlass);
    }
    if (uFalls > 0.0 && water <= 0.0) {
        // What falls is part of that world.
        vec4 air = textureLod(uInAir, vUv, 0.0);
        if (uGlass > 0.0) {
            vec2 e = 1.5 / vec2(textureSize(uInAir, 0));
            vec4 soft = 0.25 * (textureLod(uInAir, vUv + e, 0.0) + textureLod(uInAir, vUv - e, 0.0)
                + textureLod(uInAir, vUv + vec2(e.x, -e.y), 0.0) + textureLod(uInAir, vUv + vec2(-e.x, e.y), 0.0));
            air = mix(air, soft, 0.55 * uGlass);
        }
        col = col * (1.0 - air.a) + air.rgb;
    }
    if (uGlass > 0.0 && water <= 0.0) {
        vec4 b = texture(uBeads, vUv);
        float m;
        vec3 c;
        // Most of the pane is only glass.
        if (b.a > 0.30) {
            c = throughDrop(b, 0.8, 2.0, m);
            col = mix(col, c, m * 0.85);
        }
        vec4 d = texture(uDrops, vUv);
        // Contact shadow just outside each drop.
        float halo = texture(uDrops, vUv + vec2(0.0, 5.0) / uRes).a;
        col *= 1.0 - 0.20 * smoothstep(0.05, 0.45, halo) * (1.0 - smoothstep(0.30, 0.46, d.a));
        if (d.a > 0.30) {
            c = throughDrop(d, 1.0, 1.0, m);
            col = mix(col, c, m);
        }
    }

    vec3 bloom = textureLod(uBloomMap, vUv, 0.0).rgb;
    float bleed = uBloom;
    if (uTitleBlocks > 0.0) bleed *= 1.0 - 0.7 * texture(uTitle, vec2(vUv.x, 1.0 - vUv.y)).r;
    col = mix(col, bloom, bleed);

    if (vSeen > 0.0005) {
        float seen = vSeen;
        float aspect = uRes.x / uRes.y;
        vec2 q = (vUv - uLightUv) * vec2(aspect, 1.0);
        float r = length(q);
        vec4 stray = texture(uGlare, vUv);
        // Around the disc there is only a round glow; beams take shape further out.
        float away = smoothstep(0.030, 0.17, r);
        // Light scatters in the air, so the little air in front of close woods hardly glows.
        float aired = ridge > 0.5 ? mix(0.05, 0.60, smoothstep(1500.0, 14000.0, ridge)) : 1.0;
        float halo = 0.30 * exp(-r * r * 2400.0) + aired * (0.105 * exp(-r * 20.0) + 0.010 * exp(-r * 6.0));
        // Dark letters stand between us and the sun and keep their colour.
        if (uTitleBlocks > 0.0) seen *= 1.0 - uTitleBlocks * texture(uTitle, vec2(vUv.x, 1.0 - vUv.y)).r * (1.0 - land.r);
        col += uLightCol * vec3(1.06, 0.98, 0.84) * seen * (halo + uBeams * aired * stray.a * away * (0.034 * exp(-r * 2.0) + 0.075 * exp(-r * 5.0)));
        col += uLightCol * seen * stray.rgb;
    }

#ifdef LAKE
    if (water > 0.0 && vSeen > 0.0005) {
        // The path of light: every little wave that happens to face the sun flashes for a moment.
        float path = place.x - uLightUv.x + spot * 0.10;
        float width = 0.035 + 0.40 * water;
        float flash = smoothstep(0.60, 0.98, glint) * exp(-path * path / (width * width));
        col += uLightCol * vSeen * vec3(1.05, 0.97, 0.82) * flash * (0.020 + 0.055 * exp(-water * 7.0));
    }
#endif
    if (uPicture > 0.0 && uShoreMist > 0.0 && bank < 0.05) {
        // Air that has cooled over the lake gathers in two or three shallow pools in the bays; between
        // them the woods meet their own reflection in a dark line.
        float drift = textureLod(uNoise, vec3(place.x * 0.60 - uTime * 0.0040, 0.33, 0.30 + uTime * 0.0030), 0.0).r;
        float pool = smoothstep(0.54, 0.72, drift);
        float deep = 0.003 + 0.016 * pool;
        float veil = bank > 0.0 ? exp(-bank * bank / (deep * deep)) : exp(bank / 0.007);
        col = mix(col, uMistCol, uShoreMist * veil * pool);
    }

    // Rods take over in the dark: colours fade towards blue.
    float l = dot(col, vec3(0.2126, 0.7152, 0.0722));
    // Moonlit clouds are bright enough to keep theirs.
    float moonlit = vUv.y > 0.3 ? uMoonlit * cloudy : 0.0;
    col = mix(col, l * vec3(0.72, 0.92, 1.30), uNight * mix(0.60, 0.22, moonlit) * (1.0 - smoothstep(0.0, 0.5, l)));

    // Shade behind the clock and the buttons keeps white text readable.
    vec2 s = (vUv - vec2(0.5, 0.70)) * vec2(1.0, 1.9);
    float shade = 0.13 * exp(-dot(s, s) * 2.0) + 0.30 * smoothstep(0.50, 0.0, vUv.y);
    vec2 v = vUv - 0.5;
    shade += 0.30 * dot(v, v) * (1.0 - vUv.y);
    col *= 1.0 - shade * uScrim;

    col = aces(col * 1.35) * 1.06;
    col = max(mix(vec3(dot(col, vec3(0.2126, 0.7152, 0.0722))), col, 1.22 - 0.10 * uNight), 0.0);
    // The tone curve pushes clear blue towards violet; pull it back to azure in daylight.
    float violet = max(min(col.r, col.b) - col.g, 0.0);
    col.g += violet * 0.46;
    float azure = max(col.b - max(col.r, col.g), 0.0) * uDaylight;
    col = clamp(col + azure * vec3(-0.20, 0.02, 0.02), 0.0, 1.0);
    col.r = max(col.r, 0.060 * col.b);
    col = pow(col, vec3(1.0 / 2.2));
    col = mix(col, col * col * (3.0 - 2.0 * col), uPunch);
    float n = hash12(gl_FragCoord.xy + fract(uTime) * 61.0) + hash12(gl_FragCoord.xy + 17.0 + fract(uTime) * 37.0) - 1.0;
    col += n * (1.0 / 255.0 + 0.006 * uNight);
#ifdef LAKE
    if (water > 0.0) {
        // At a glancing angle water is a mirror; looking down into it one sees only its depth.
        float mirror = mix(0.93, 0.10, smoothstep(0.0, 0.62, water));
        vec3 deep = uFloor * (1.0 + 0.12 * (glint - 0.5));
        col = mix(deep, col, mirror);
    }
#endif
    o = vec4(col * uFade, 1.0);
}
"""

    /**
     * Glass refraction, bloom, lens effects and tone mapping. Drawn in two parts: above the shore
     * [FINAL_FS], and from there down [LAKE_FS], which alone has to know about water.
     */
    const val FINAL_FS = HEAD + HASH + FINAL
    const val LAKE_FS = HEAD + "#define LAKE\n" + HASH + FINAL
}
