#version 150

// D3 纯客户端 TBO 实例化立体翻块顶点着色器（OpenGL 3.2 Core）
// 每实例在 RGBA32F TBO 中占 6 个连续 texel（24 floats）：
//   base+0 : xyz = 相对相机中心坐标, w = scaleXZ
//   base+1 : xyzw = 单位四元数旋转 (qx, qy, qz, qw)
//   base+2 : (topU0, topV0, topU1, topV1) 顶面图集 UV 边界
//   base+3 : (sideU0, sideV0, sideU1, sideV1) 侧面/底面图集 UV 边界
//   base+4 : (tintR, tintG, tintB, topTintOnlyFlag) 群系染色 RGB 与仅染顶面标记
//   base+5 : (scaleY, heat01, formState01, alphaFade) 厚度缩放、焦边余温、三态色阶与淡出透明度

// 属性槽位由 NightfallTboShaders 在 glLinkProgram 前通过 glBindAttribLocation 绑定
in vec3 inPos;     // 单位立方体局部顶点 [-0.5 .. +0.5]
in vec3 inNormal;  // 单位面外法线
in vec2 inFaceUv;  // 面局部 UV [0..1]
in float inFaceId; // 0=顶(+Y), 1=底(-Y), 2..5=侧面

uniform samplerBuffer BlockData;
uniform mat4 ViewProj;
uniform mat4 ViewMat;

out vec2 vAtlasUv;
out vec2 vLocalUv;
out vec3 vWorldNorm;
out vec3 vLocalPos;
out vec3 vTintRgb;
out vec4 vBlockMeta; // x=heat01, y=formState01, z=alphaFade, w=isTopFace
out float vViewDist;

vec3 quatRotate(vec4 q, vec3 v) {
    vec3 t = 2.0 * cross(q.xyz, v);
    return v + q.w * t + cross(q.xyz, t);
}

void main() {
    int base = gl_InstanceID * 6;
    vec4 d0 = texelFetch(BlockData, base + 0);
    vec4 d1 = texelFetch(BlockData, base + 1);
    vec4 d2 = texelFetch(BlockData, base + 2);
    vec4 d3 = texelFetch(BlockData, base + 3);
    vec4 d4 = texelFetch(BlockData, base + 4);
    vec4 d5 = texelFetch(BlockData, base + 5);

    float scaleXZ = max(d0.w, 0.05);
    float scaleY = max(d5.x, 0.05);
    vec3 scaledLocal = vec3(inPos.x * scaleXZ, inPos.y * scaleY, inPos.z * scaleXZ);
    vec3 worldOffset = quatRotate(d1, scaledLocal);
    vec3 worldRel = d0.xyz + worldOffset;
    vec3 worldN = normalize(quatRotate(d1, inNormal));

    gl_Position = ViewProj * vec4(worldRel, 1.0);
    vec4 viewP = ViewMat * vec4(worldRel, 1.0);
    vViewDist = max(-viewP.z, 0.01);

    float isTop = (inFaceId < 0.5) ? 1.0 : 0.0;
    vec4 uvBounds = mix(d3, d2, isTop);
    // 侧面按高度缩放裁切 UV，避免半砖拉伸贴图
    vec2 localUv = inFaceUv;
    if (inFaceId >= 1.5) {
        localUv.y = mix(1.0 - min(scaleY, 1.0), 1.0, inFaceUv.y);
    }
    vAtlasUv = mix(uvBounds.xy, uvBounds.zw, localUv);
    vLocalUv = inFaceUv;
    vWorldNorm = worldN;
    vLocalPos = inPos;

    // 仅草方块等顶面染色时，侧面与底面保持白底避免泥土染绿
    float applyTint = (d4.w > 0.5) ? isTop : 1.0;
    vTintRgb = mix(vec3(1.0), d4.rgb, applyTint);
    vBlockMeta = vec4(d5.y, d5.z, d5.w, isTop);
}
