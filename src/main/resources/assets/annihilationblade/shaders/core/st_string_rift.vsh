#version 150

// SE 2「宇宙弦切 2.0」3D 立体次元星海裂幕 / 3D 闭合弦环 / Cusp 针芒 / 穿刺天文锚标 顶点着色器（Step 9.5 · NEW_ENTITY）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 RiftParams; // x=passMode(0=body, 1=hdr, 2=warp), y=energyScale, z=depthBiasNdc, w=bladePhase

out vec4 vAttr;      // r=openWidthNorm, g=energyBoost, b=sweepMask, a=alpha
out vec2 vUv;        // x=uAlong(0..1), y=vAcross(0..1, 0.5为弦中心)
out vec3 vRelPos;
out vec3 vWorldDir;  // 沿弦/切面切向（供 WARP 通道计算屏幕切向扭曲）
out vec3 vMeta;      // x=seed01, y=tensionOrSnap, z=flashBoost
flat out int vKind;  // 0=3D次元星海裂幕, 1=3D重连闭合弦环, 2=Cusp双极针芒光枪, 3=目标穿刺天文锚标

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= RiftParams.z * clipPos.w;
    gl_Position = clipPos;

    vAttr = Color;
    vUv = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldDir = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(1.0, 0.0, 0.0);

    vKind = UV1.x & 7;
    vMeta = vec3(
        clamp(float(UV1.y) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.x) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0)
    );
}
