#version 150
#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:ab_void_glyphs.glsl>

// [REDACTED] 涂黑封条 / 编目铭牌 / 3D 判决铭文（Body Pass · 预乘 Alpha 纯黑墨底 + 锐利矢量白字）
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

const vec3 PORCELAIN = vec3(0.98, 0.985, 0.99);
const vec3 SILVER    = vec3(0.76, 0.77, 0.78);

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, clamp(screenUv, vec2(0.0005), vec2(0.9995)), 0.0).r;
    vec2 uvFw = max(fwidth(vUv), vec2(1.0e-4));
    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) discard;
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.14) discard;

    // 水平拍入裁切 + 细条纹扫描消散
    if (vUv.x > vReveal) discard;
    if (vDissolve > 0.005) {
        float row = floor(vUv.y * 10.0);
        float cut = stHash11(row * 29.1 + float(vCodeId) * 7.3) * 0.45 + vDissolve * 1.15;
        if (cut > 0.85 && vUv.x < (cut - 0.85) * 2.2) discard;
    }

    // 精确四边 1.1px 锐利框线（下/上 & 左/右均严格在边界外沿 1px 内生效）
    float edgeY = max(uvFw.y * 1.15, 0.022);
    float edgeX = max(uvFw.x * 1.15, 0.006);
    float botLine   = 1.0 - smoothstep(0.0, edgeY * 1.6, vUv.y);
    float topLine   = smoothstep(1.0 - edgeY * 1.6, 1.0, vUv.y);
    float leftLine  = 1.0 - smoothstep(0.0, edgeX * 1.6, vUv.x);
    float rightLine = smoothstep(1.0 - edgeX * 1.6, 1.0, vUv.x);
    float topBot = max(botLine, topLine);
    float border = max(topBot, max(leftLine, rightLine));

    if (vPartId == 0) {
        // [REDACTED] 机密涂黑封条（纯黑墨底 + 左 74% 矢量白字 + 分隔细线 + 右 18% 程序化条形码）
        vec2 tp = vec2((vUv.x - 0.39) * 14.0, (vUv.y - 0.5) * 1.88);
        float aa = max(uvFw.x * 15.0, uvFw.y * 2.0);
        float glyph = abWordRedacted(tp, 0.082, aa);
        float divider = (1.0 - smoothstep(0.0, edgeX * 1.4, abs(vUv.x - 0.775)))
            * step(0.16, vUv.y) * step(vUv.y, 0.84) * 0.55;
        float barcode = step(0.80, vUv.x) * step(vUv.x, 0.962) * step(0.18, vUv.y) * step(vUv.y, 0.82)
            * abBarcodeStrip((vUv.x - 0.80) / 0.162, float(vCodeId) * 0.13 + floor(AbTime * 0.5) * 0.01, 20.0);
        float ink = max(max(border * 0.88, divider), max(glyph, barcode * 0.88));
        vec3 rgb = mix(vec3(0.0), PORCELAIN, clamp(ink, 0.0, 1.0));
        float a = alphaIn * 0.985;
        outColor = vec4(rgb * a, a);
        return;
    }

    if (vPartId == 1) {
        // OBJ-XX // 0.XX 编目倒计时铭牌（深墨底 + 左侧实心指示条 + 极细上下框线 + 锐利白字）
        float sec = float(vDataVal) * 0.01;
        vec2 tp = vec2((vUv.x - 0.52) * 13.8, (vUv.y - 0.5) * 1.94);
        float aa = max(uvFw.x * 14.5, uvFw.y * 2.1);
        float glyph = abWordObjCountdown(tp, vCodeId, sec, 0.080, aa);
        float leftBar = 1.0 - smoothstep(0.028, 0.032 + edgeX, vUv.x);
        float ink = max(max(leftBar, border * 0.62), glyph);
        vec3 rgb = mix(vec3(0.002), PORCELAIN, clamp(ink, 0.0, 1.0));
        float a = alphaIn * mix(0.92, 0.99, clamp(ink, 0.0, 1.0));
        outColor = vec4(rgb * a, a);
        return;
    }

    // partId == 2: 中枢环绕 3D 判决铭文弧（仅渲染朝向观测者的正面弧段，彻底消除背面镜像字穿帮！）
    float frontVis = smoothstep(0.04, 0.26, vFacing);
    if (frontVis <= 0.005) discard;
    float slotIdx = float(vCodeId & 3);
    float textMask = 0.0;
    if (AtlasMeta.x > 0.5) {
        // 放宽水平缩放至 1.06，同时融合 SDF(0.46 阈值加粗防远距断笔) 与高清原字 Alpha(.r)，确保中文四语言锐利正读！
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
    float rule = topBot * 0.58;
    float bgA = 0.62;
    float ink = max(textMask, rule);
    vec3 rgb = mix(vec3(0.0), mix(SILVER, PORCELAIN, textMask), clamp(ink, 0.0, 1.0));
    float a = mix(bgA, 0.96, clamp(ink, 0.0, 1.0)) * alphaIn * frontVis;
    if (a <= 0.008) discard;
    outColor = vec4(rgb * a, a);
}
