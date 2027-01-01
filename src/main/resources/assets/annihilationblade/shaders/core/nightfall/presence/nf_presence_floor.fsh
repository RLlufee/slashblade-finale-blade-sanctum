#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:nf_presence_math.glsl>

// 魔龙夜陨三态脚下双龙法阵（Body / HDR）与 Stage 1b 贴地动态翼影三模式片元着色器
//   FloorMeta.x : 0=Body预乘暗底+高通提纯双龙原画环, 1=HDR焦点符文流芒, 2=Stage 1b 硬件明暗同混贴地翼影
//   FloorMeta.y : 全局透明度倍率
//   FloorMeta.z : 是否有 Noise3D (>0.5)
//   FloorMeta.w : HDR 增益或暗影深度倍率
uniform sampler2D Sampler0;   // R32F 场景深度图
uniform sampler2D Sampler1;   // model/nightfall_dragon_halo.png（双龙圣环原画）
uniform sampler3D Noise3D;    // GL_TEXTURE12 64^3 噪声
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float StTime;
uniform vec4 FloorMeta;

in vec4 vColor;
in vec2 vLocal;
in vec3 vWorldRel;
in float vViewDist;

out vec4 fragColor;

float evalSceneDist(vec2 screenUv) {
    float rawDepth = textureLod(Sampler0, clamp(screenUv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (!(rawDepth >= 0.0 && rawDepth < 0.99995)) {
        return 1.0e5;
    }
    vec4 ndc = vec4(screenUv * 2.0 - 1.0, rawDepth * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return max(-viewP.z / max(abs(viewP.w), 1.0e-5), 0.01);
}

vec2 rot2(vec2 p, float ang) {
    float c = cos(ang);
    float s = sin(ang);
    return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
}

// 局部高通差分提纯原画线稿：保留双龙与古篆线条，抑制外圈低频洋红光雾。
float sampleHaloRawLod(vec2 uv, float lod) {
    vec4 tex = textureLod(Sampler1, clamp(uv, vec2(0.001), vec2(0.999)), lod);
    float lineBias = tex.g * 0.80 + min(tex.r, tex.b) * 0.20;
    return tex.a * lineBias;
}

float sampleNoiseVal(vec3 p) {
    if (FloorMeta.z > 0.5) {
        return textureLod(Noise3D, p, 0.0).r;
    }
    return stNoise3(p * 3.0);
}

// 沿屏幕投影长轴双点各向异性采样并结合邻域与 Mip 差分，抑制斜视闪烁与低频雾斑。
float nfFloorInk(vec2 p, vec2 major, float angle, float lod, float footprint) {
    vec2 uv = rot2(p, angle) * 0.5 + 0.5;
    float bounds = step(0.002, uv.x) * step(uv.x, 0.998) * step(0.002, uv.y) * step(uv.y, 0.998);
    vec2 span = rot2(major, angle) * 0.125;
    float safeLod = clamp(lod, 0.0, 3.2);
    float ink = 0.5 * (sampleHaloRawLod(uv - span, safeLod) + sampleHaloRawLod(uv + span, safeLod));
    float o = 0.020;
    float blur4 = 0.25 * (
        sampleHaloRawLod(uv + vec2(o, 0.0), safeLod)
        + sampleHaloRawLod(uv - vec2(o, 0.0), safeLod)
        + sampleHaloRawLod(uv + vec2(0.0, o), safeLod)
        + sampleHaloRawLod(uv - vec2(0.0, o), safeLod)
    );
    float blurMip = sampleHaloRawLod(uv, min(safeLod + 2.6, 6.5));
    float blur = min(blur4, blurMip);
    float detail = max(ink - blur * 0.78, 0.0);
    float crisp = smoothstep(0.024, 0.190, detail + 0.14 * ink);
    return crisp * bounds * (1.0 - smoothstep(0.11, 0.30, footprint));
}

float nfFloorBand(float dist, float width, float pixel) {
    float span = sqrt(width * width + pixel * pixel * 0.17);
    return exp(-nfSquare(dist / span)) * (width / span);
}

vec4 nfFloorUnified(
    int mode, float form, float r, float alpha, float pulse, float lightRaw, vec2 dx, vec2 dy, float pixel
) {
    float t12 = smoothstep(0.22, 0.48, form);
    float t23 = smoothstep(0.58, 0.88, form);
    float light = smoothstep(0.04, 0.90, lightRaw);
    float lightGain = mix(0.76, 1.12, light);

    vec2 sizePx = vec2(textureSize(Sampler1, 0)) * 0.5;
    vec2 major = dot(dx, dx) >= dot(dy, dy) ? dx : dy;
    vec2 minor = dot(dx, dx) >= dot(dy, dy) ? dy : dx;
    float footprint = length(major);
    float lod = nfMip(major * 0.5, minor, sizePx);

    // 帧时钟每 3600 秒回绕，内外环角速度均取整数圈避免回绕跳变。
    float cycle = StTime * (6.28318530718 / 3600.0);
    float rotOuter = -cycle * mix(mix(138.0, 183.0, t12), 96.0, t23);
    float rotInner = cycle * mix(mix(108.0, 241.0, t12), 144.0, t23);

    float outer = nfFloorInk(vLocal, major, rotOuter, lod, footprint);
    float inner = 0.0;
    if (r < 0.72) {
        inner = nfFloorInk(vLocal * 1.42, major * 1.42, rotInner, lod + 0.506, footprint * 1.42);
    }

    // 远距投影不足若干像素时，平滑过渡到解析宽环带，避免细笔画混叠闪烁。
    float distant = smoothstep(0.075, 0.250, footprint);
    float n = mix(sampleNoiseVal(vec3(vLocal * 2.2, StTime * 0.10)), 0.5, distant);
    float fracture = smoothstep(0.18, 0.54, n + 0.18 * (1.0 - r));
    float sealedKeep = mix(0.54 + 0.46 * fracture, 0.80, distant);
    float keep = mix(mix(sealedKeep, 1.0, t12), 0.78 + 0.22 * n, t23);

    float centerMask = smoothstep(0.06, 0.16, r);
    float edge = 1.0 - smoothstep(0.88 - 0.14 * distant, 0.995, r);
    float fade = 1.0 - smoothstep(0.36, 0.94, footprint);

    float outerRing = nfFloorBand(r - 0.867, 0.011, pixel);
    float innerRing = nfFloorBand(r - 0.663, 0.008, pixel);
    float coreRing = nfFloorBand(r - 0.345, 0.007, pixel);
    float innerZone = centerMask * (1.0 - smoothstep(0.56, 0.70, r));

    // 八方位星标与外圈高频游走雷电环脉（适配 5~6m 大尺度圣阵）
    float ang = stSafeAtan(vLocal.y, vLocal.x);
    float star8 = stSafePow(abs(cos((ang + rotOuter * 0.5) * 4.0)), 18.0)
        * smoothstep(0.60, 0.88, r) * (1.0 - smoothstep(0.88, 0.98, r)) * (1.0 - distant);
    float nArc = sampleNoiseVal(vec3(cos(ang) * 3.1, sin(ang) * 3.1, StTime * 1.40));
    float arcDist = r - (0.915 + (nArc - 0.5) * 0.045);
    float thunderRing = nfFloorBand(arcDist, 0.008, pixel)
        * smoothstep(0.28, 0.86, sin(ang * 8.0 - StTime * 5.8 + nArc * 5.2) * 0.5 + 0.5) * (1.0 - distant);

    // 一态：纯冷渊紫双龙阵+冷紫雷脉（0% 暖金）；二态：外紫双龙 + 反旋真金内阵 + 紫金外雷环；三态：低亮黑蚀残阵。
    float purple1 = outer * centerMask * 1.14 + inner * innerZone * 0.38 + outerRing * 0.72 + innerRing * 0.36 + star8 * 0.46 + thunderRing * 0.92;
    float purple2 = outer * smoothstep(0.22, 0.40, r) * 1.06 + innerRing * 0.26 + thunderRing * 0.46;
    float gold2 = inner * innerZone * 1.02 + outerRing * 0.92 + innerRing * 0.46 + coreRing * 0.62 + star8 * 0.72 + thunderRing * 0.84
        + outer * smoothstep(0.48, 0.80, n) * 0.26;
    float purple3 = (outer * centerMask * 0.92 + outerRing * 0.48 + innerRing * 0.28) * 0.56;
    float gold3 = (inner * innerZone * 0.34 + outerRing * 0.28) * 0.46;

    float purple = mix(mix(purple1, purple2, t12), purple3, t23);
    float gold = mix(mix(0.0, gold2, t12), gold3, t23);

    float annulus = nfFloorBand(r - 0.753, 0.147, pixel);
    float innerBand = nfFloorBand(r - 0.465, 0.105, pixel);
    float distPurple = mix(mix(0.52, 0.44, t12), 0.30, t23) * annulus;
    float distGold = mix(mix(0.0, 0.26 * annulus + 0.34 * innerBand, t12), 0.12 * annulus, t23);
    purple = mix(purple, distPurple, distant);
    gold = mix(gold, distGold, distant);
    if (form < 0.22) {
        gold = 0.0;
    }

    float total = min(1.0, max(purple, gold) + 0.24 * min(purple, gold));
    float line = total * edge * keep * fade;
    float goldMix = (form < 0.22) ? 0.0 : gold / max(0.001, gold + purple);

    vec3 purpleCol = mix(vec3(0.36, 0.055, 1.12), vec3(0.82, 0.20, 2.08), smoothstep(0.24, 0.88, line));
    vec3 goldCol = mix(vec3(1.28, 0.74, 0.095), vec3(1.94, 1.18, 0.16), smoothstep(0.28, 0.90, line));
    vec3 hue = mix(purpleCol, goldCol, goldMix);

    float breath = 0.92 + 0.08 * sin(cycle * 1375.0 + 4.5 * r) + 0.18 * pulse;
    float energy = breath * lightGain * mix(mix(0.98, 1.06, t12), 0.56, t23);

    if (mode == 0) {
        // 白昼草地上适度加强墨紫衬底反差，保留线稿边界清晰度。
        float dayPad = mix(0.22, 0.38, light);
        float coreDark = (1.0 - smoothstep(0.18, 0.88, r)) * (dayPad + 0.10 * t12 + 0.06 * t23) * edge * keep * fade;
        float lineEdgePad = smoothstep(0.06, 0.36, line) * edge * keep * fade;
        float darkMask = clamp(max(coreDark, lineEdgePad * 0.82), 0.0, 0.90);
        float outAlpha = clamp(max(darkMask, line * 0.94), 0.0, 0.96);
        vec3 rgb = vec3(0.005, 0.002, 0.015) * darkMask + hue * (line * energy);
        return vec4(clamp(stSanitize(rgb * alpha), vec3(0.0), vec3(2.6)), stSanitize1(outAlpha * alpha));
    }

    float highlight = smoothstep(0.30, 0.92, line) * line;
    float sharpRing = (outerRing * 0.42 + star8 * 0.34 + thunderRing * 0.68) * edge * keep * fade;
    float power = (highlight * 0.78 + sharpRing) * energy * alpha * FloorMeta.w;
    vec3 emit = clamp(stSanitize(hue * power), vec3(0.0), vec3(2.5));
    if (max(emit.r, max(emit.g, emit.b)) < 0.004) {
        discard;
    }
    return vec4(emit, 0.0);
}

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float sceneDist = evalSceneDist(screenUv);

    float r = length(vLocal);
    vec2 dx = dFdx(vLocal);
    vec2 dy = dFdy(vLocal);
    float pixel = fwidth(r);
    float baseAlpha = vColor.a * FloorMeta.y;
    if (r > 1.02 || baseAlpha < 0.004) {
        discard;
    }

    int mode = int(floor(FloorMeta.x + 0.5));
    float form = stSaturate(vColor.r);
    float pulse = stSaturate(vColor.g);
    float auxFactor = stSaturate(vColor.b);

    float depthDelta = vViewDist - sceneDist;
    float depthVis = 1.0 - smoothstep(0.08, 0.24, depthDelta);
    if (depthVis < 0.01) {
        discard;
    }

    if (mode == 2) {
        // Stage 1b 硬件明暗同混贴地动态翼影：out = dst * (srcRGB + srcA)
        float groundStick = 1.0 - smoothstep(0.28, 0.85, abs(depthDelta));
        float softFade = depthVis * groundStick * baseAlpha;

        float t12 = smoothstep(0.22, 0.48, form);
        float t23 = smoothstep(0.58, 0.88, form);
        float wingSpan = mix(mix(0.46, 0.68, t12), 0.96 * (0.48 + 0.52 * auxFactor), t23);

        float coreDisk = exp(-dot(vLocal, vLocal) * 4.4);
        vec2 pWingL = vec2((vLocal.x + 0.36 * wingSpan) / max(0.40 * wingSpan, 0.14), (vLocal.y + 0.18) / 0.48);
        vec2 pWingR = vec2((vLocal.x - 0.36 * wingSpan) / max(0.40 * wingSpan, 0.14), (vLocal.y + 0.18) / 0.48);
        float wingL = exp(-dot(pWingL, pWingL) * 2.0);
        float wingR = exp(-dot(pWingR, pWingR) * 2.0);
        float wingShape = clamp((wingL + wingR) * (0.38 * t12 + 0.95 * t23), 0.0, 1.0);

        float nSmoke = sampleNoiseVal(vec3(vLocal * 1.6, StTime * 0.18));
        float edgeMask = 1.0 - smoothstep(0.64, 1.00, r);
        float shadowDensity = clamp((coreDisk * 0.44 + wingShape * 0.56) * (0.88 + 0.20 * nSmoke) * edgeMask * softFade * FloorMeta.w, 0.0, 0.66);
        vec3 coldTint = vec3(0.020, 0.004, 0.056) * shadowDensity;
        fragColor = stSanitize4(vec4(coldTint, 1.0 - shadowDensity));
        return;
    }

    fragColor = nfFloorUnified(mode, form, r, baseAlpha * depthVis, pulse, auxFactor, dx, dy, pixel);
}
