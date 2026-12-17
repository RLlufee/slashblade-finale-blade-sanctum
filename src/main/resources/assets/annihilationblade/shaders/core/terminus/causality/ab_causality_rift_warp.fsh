#version 150

#moj_import <annihilationblade:st_common.glsl>

// 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」Stage 2b 真 3D 碎镜棱面折射 & 愈合残疤扭曲通道（v2 精雕版）
// 写入 RGBA16F WarpMask（RG = 精确屏幕 UV 阶跃折面位移, B = vViewDist * weight 前景防鬼影深度, A = weight）
uniform sampler2D Sampler0; // R32F 场景原始深度
uniform sampler3D Noise3D;  // GL_TEXTURE12 64³ 体积噪声

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec3 CamPos;
uniform vec4 CaptureMeta; // x=hasNoise3D, yzw=reserved

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta; // x=seed01, y=open01, z=rimWeight01
flat in int vPartId;
flat in float vRollRad;

out vec4 fragColor;

void main() {
    float alpha = vColor.a;
    if (alpha <= 0.004) {
        discard;
    }

    vec2 screenUv = clamp(gl_FragCoord.xy / max(OutSize, vec2(1.0)), vec2(0.001), vec2(0.999));
    float rawDepth = textureLod(Sampler0, screenUv, 0.0).r;
    float sceneT = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneT + 0.10) {
        discard;
    }

    float devourOverload = vColor.r;
    float openFlash = vColor.g;
    float bpMix = vColor.b;
    float seed01 = vMeta.x;
    float hasNoise = CaptureMeta.x;

    float nVal = (hasNoise > 0.5)
        ? textureLod(Noise3D, (vWorldRel + CamPos) * 1.15 + vec3(seed01 * 5.3, AbTime * 0.42, 0.0), 0.0).r
        : 0.5;
    vec2 baseDir = normalize(vViewNorm.xy + vec2(0.0015, -0.0011));
    vec2 off = vec2(0.0);
    float w = 0.0;

    if (vPartId == 1) {
        // Part 1 断壁外沿：紧贴锯齿厚晶的清脆阶跃空间错位
        float bevel = stSaturate(vUv.y);
        float skirt = smoothstep(0.12, 0.82, bevel) * (1.0 - smoothstep(0.84, 1.0, bevel));
        vec2 facetDir = stRot2(seed01 * 6.28318 + floor(vUv.x * 8.0) * 0.92) * baseDir;
        float mag = (0.0040 + 0.0025 * openFlash + 0.0025 * devourOverload) * skirt;
        off = facetDir * mag;
        w = alpha * skirt * 0.78;
    } else if (vPartId == 2) {
        // Part 2 碎镜棱面折射翼片：聚焦紧贴断壁的干脆水晶折面错位，避免散射污染远侧夜空星点
        float edgeFade = smoothstep(0.0, 0.20, vUv.x) * (1.0 - smoothstep(0.62, 0.94, vUv.x))
            * smoothstep(0.0, 0.22, vUv.y) * (1.0 - smoothstep(0.78, 1.0, vUv.y));
        vec2 prismDir = stRot2(vRollRad + seed01 * 4.71 + (nVal - 0.5) * 0.22) * vec2(1.0, 0.35);
        float mag = (0.0042 + 0.0024 * devourOverload + 0.0018 * openFlash) * edgeFade;
        off = prismDir * mag;
        w = alpha * edgeFade * 0.80;
    } else if (vPartId == 3) {
        // Part 3 闭合后 3 秒透明空间愈合残疤：清晰可辨的锯齿玻璃折断错位细痕（令地平线与草地沿缝清晰错开数毫米！）
        float crossD = abs(vUv.y);
        float endTaper = pow(max(1.0 - vUv.x * vUv.x, 1.0e-4), 0.72);
        float slitFall = exp(-crossD * 4.6) * endTaper;
        float sideSign = (vUv.y >= 0.0) ? 1.0 : -1.0;
        float shimmer = 0.72 + 0.28 * sin(vUv.x * 16.0 - AbTime * 6.4 + seed01 * 6.28318);
        vec2 shearDir = stRot2(vRollRad) * vec2(sideSign * 0.42, sideSign * 0.88 + (nVal - 0.5) * 0.25);
        float mag = (0.0085 + 0.0030 * openFlash) * slitFall * shimmer;
        off = shearDir * mag;
        w = alpha * slitFall * 0.88;
    } else if (vPartId == 4) {
        // Part 4 吞噬瞬态棱镜冲击波纹
        float endTaper = pow(max(1.0 - vUv.x * vUv.x, 1.0e-4), 0.65);
        float band = exp(-abs(vUv.y) * 5.2) * endTaper;
        vec2 shockDir = stRot2(vRollRad + 1.57079) * baseDir;
        off = shockDir * (0.0130 * band);
        w = alpha * band * 0.90;
    } else {
        discard;
    }

    float bpKeep = 1.0 - bpMix * 0.85;
    off *= bpKeep;
    w = stSaturate(w * bpKeep);

    if (w < 0.004 || dot(off, off) < 1.0e-8) {
        discard;
    }
    fragColor = vec4(stSanitize(vec3(off.x, off.y, vViewDist * w)), w);
}
