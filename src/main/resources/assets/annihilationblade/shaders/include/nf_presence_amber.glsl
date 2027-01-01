// 在单位球内跟踪折射光，用入射点到出射点之间的弦长计算琉璃金龙珠的吸收与内焰旋涡。
// n 是球面法线，eye 指向相机，pixel 是相邻像素间法线的变化量。
vec3 nfAmber(vec3 n, vec3 eye, float seed, float combat, float clockSec, float pixel, bool emission) {
    float phase = seed * 6.28318531;
    float tick = clockSec * (6.28318531 / 3600.0);
    float spin = tick * 533.0 + phase;
    float wave = sin(tick * 1259.0 + phase);
    float focus = 1.0 - smoothstep(0.20, 0.92, pixel);
    float ndv = clamp(dot(n, eye), 0.0, 1.0);
    vec3 ray = refract(-eye, n, 1.0 / 1.56);
    float chord = max(0.0, -2.0 * dot(n, ray));
    vec3 center = vec3(0.088 * cos(spin), 0.056 * sin(phase + spin), 0.088 * sin(spin));
    float along = clamp(dot(center - n, ray), 0.0, chord);
    vec3 q = n + along * ray - center;
    float swirl = sin(15.0 * q.y + 6.5 * q.x + spin) * sin(13.5 * q.z - 8.5 * q.x - phase);
    float filament = 0.5 + 0.5 * sin(24.0 * q.x - 16.0 * q.z + spin * 2.1);
    float sparkArc = stSafePow(0.5 + 0.5 * sin(28.0 * q.y - 19.0 * q.x + spin * 3.4), 5.0);
    float radius = 0.265 + 0.014 * wave + 0.032 * combat + 0.022 * swirl * focus;
    float radial = length(q);
    float width = 0.028 + min(pixel, 0.67) * 0.28;
    float core = 1.0 - smoothstep(radius - width, radius + width, radial);
    float melt = exp(-nfSquare(radial / (radius * 0.74)));
    float drive = 1.18 + 0.08 * wave + 0.42 * combat;
    vec3 trans = exp(-vec3(0.12, 0.34, 1.38) * along);
    vec3 fire = vec3(1.98, 1.20, 0.16) * trans * drive;
    if (emission) {
        float hot = (0.50 * core + 1.16 * melt + 0.36 * sparkArc * focus) * (0.82 + 0.18 * swirl * focus);
        float rimGlow = nfSquare(1.0 - ndv) * 0.42;
        return fire * mix(0.32, hot, focus) + vec3(1.68, 1.02, 0.15) * rimGlow;
    }

    vec3 key = normalize(vec3(0.42, 0.80, 0.42));
    vec3 rim = normalize(vec3(-0.62, 0.36, -0.69));
    vec3 exitN = n + ray * chord;
    float glint = max(dot(n, nfUnit(key + eye, key)), 0.0);
    float gleam = max(dot(n, nfUnit(rim + eye, rim)), 0.0);
    float edge = nfSquare(1.0 - ndv);
    float light = clamp(0.5 + 0.5 * dot(n, key), 0.0, 1.0);
    float caustic = nfSquare(max(dot(exitN, key), 0.0));
    vec3 shell = vec3(0.11, 0.052, 0.008) * (0.50 + light);
    shell += vec3(1.06, 0.62, 0.085) * exp(-vec3(0.24, 0.52, 1.48) * chord)
        * (0.54 + caustic * 2.65 + 0.16 * filament * focus);
    shell += fire * (0.62 * core + 0.46 * melt + 0.20 * exp(-nfSquare(radial * 2.25)));
    shell += vec3(1.22, 0.74, 0.12) * edge * (0.38 + 0.62 * light);
    shell += vec3(1.92, 1.52, 0.76) * pow(glint, 96.0) + vec3(1.12, 0.72, 0.22) * pow(gleam, 52.0);
    return mix(vec3(1.12, 0.66, 0.095) * (0.72 + 0.48 * light), shell, focus);
}
