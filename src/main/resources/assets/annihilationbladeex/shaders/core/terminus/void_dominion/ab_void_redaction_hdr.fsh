#version 150
#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_void_glyphs.glsl>

// [REDACTED] 涂黑封条 / 编目铭牌 / 3D 判决铭文（HDR Pass · 克制锐利发白，绝不糊字！）
uniform sampler2D Sampler1; // R32F 场景深度
uniform sampler2D AtlasTex; // 可选 GL_TEXTURE13: TerminusRedactionAtlas 4 槽 SDF 图集

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 AtlasMeta; // x = atlasReady (0/1), y = slotCount (4)

in vec4 vColor;
in vec2 vUv;
in float vViewDist;
in float vFacing;
in float vReveal;
in float vDissolve;
flat in int vPartId;
flat in int vCodeId;
flat in int vDataVal;

out vec4 outColor;

const vec3 WHITE_EMIT = vec3(0.98, 0.985, 0.99);

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, clamp(screenUv, vec2(0.0005), vec2(0.9995)), 0.0).r;
    vec2 uvFw = max(fwidth(vUv), vec2(1.0e-4));
    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) discard;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.14) discard;
    if (vUv.x > vReveal) discard;
    if (vDissolve > 0.005) {
        float row = floor(vUv.y * 10.0);
        float cut = stHash11(row * 29.1 + float(vCodeId) * 7.3) * 0.45 + vDissolve * 1.15;
        if (cut > 0.85 && vUv.x < (cut - 0.85) * 2.2) discard;
    }

    // 拍入前沿的极细白炽扫描闪边
    float leadEdge = (vReveal < 0.98) ? exp(-abs(vUv.x - vReveal) * 48.0) * 2.4 : 0.0;
    float e = leadEdge;

    if (vPartId == 0) {
        vec2 tp = vec2((vUv.x - 0.39) * 14.0, (vUv.y - 0.5) * 1.88);
        float aa = max(uvFw.x * 15.0, uvFw.y * 2.0);
        float glyph = abWordRedacted(tp, 0.082, aa);
        e = max(e, glyph * 0.68);
    } else if (vPartId == 1) {
        float edgeX = max(uvFw.x * 1.15, 0.006);
        float leftBar = (1.0 - smoothstep(0.028, 0.032 + edgeX, vUv.x))
            * (0.78 + 0.22 * sin(AbTime * 10.0 + float(vCodeId)));
        float sec = float(vDataVal) * 0.01;
        vec2 tp = vec2((vUv.x - 0.52) * 13.8, (vUv.y - 0.5) * 1.94);
        float aa = max(uvFw.x * 14.5, uvFw.y * 2.1);
        float glyph = abWordObjCountdown(tp, vCodeId, sec, 0.080, aa);
        e = max(e, max(leftBar * 0.95, glyph * 0.56));
    } else {
        float frontVis = smoothstep(0.04, 0.26, vFacing);
        if (frontVis <= 0.005) discard;
        float slotIdx = float(vCodeId & 3);
        float textMask = 0.0;
        if (AtlasMeta.x > 0.5) {
            float uAtlas = (vUv.x - 0.5) * 1.06 + 0.5;
            float uIn = step(0.005, uAtlas) * step(uAtlas, 0.995);
            float slotCount = max(AtlasMeta.y, 1.0);
            float vAtlas = ((slotCount - 1.0 - slotIdx) + clamp(vUv.y, 0.02, 0.98)) / slotCount;
            vec2 texSample = textureLod(AtlasTex, vec2(clamp(uAtlas, 0.005, 0.995), vAtlas), 0.0).rg;
            float aaSdf = clamp(max(uvFw.x * 1.06, uvFw.y) * 2.2, 0.020, 0.14);
            float sdfMask = smoothstep(0.45 - aaSdf, 0.45 + aaSdf, texSample.g);
            textMask = max(sdfMask, texSample.r * 0.92) * uIn;
        } else {
            vec2 tp = vec2((vUv.x - 0.5) * 16.5, (vUv.y - 0.5) * 1.85);
            float aa = max(uvFw.x * 17.5, uvFw.y * 2.1);
            textMask = (mod(slotIdx, 2.0) < 0.5)
                ? abWordFormatPurged(tp, 0.082, aa)
                : abWordVoidNull(tp, 0.082, aa);
        }
        e = max(e, textMask * 0.66 * frontVis);
    }

    vec3 emit = WHITE_EMIT * e * alphaIn;
    outColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(6.0)), 0.0);
}
