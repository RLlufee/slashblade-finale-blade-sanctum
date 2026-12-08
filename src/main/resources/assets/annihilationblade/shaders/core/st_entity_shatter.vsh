#version 150

// 星穹引擎 3D 活体网格多模碎解顶点着色器（Step 4.1 + Step 9.5 实心星海断面与真实贴图切片升级 · NEW_ENTITY）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 ShatterParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=hasEntitySkin(>0.5)

out vec4 vertexColor; // rgb=三角形重心坐标(fwidth棱线), a=shardAlpha
out vec3 vBodyPos;    // Mode 0/1: 归一化体表坐标; Mode 2: 断面局部坐标(x=径向,y=边掩码); Mode 3: 体表估算坐标
out vec2 vSkinUv;     // Mode 3: 原始生物皮肤 UV0; Mode 2: 断面局部 UV
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec3 vViewNormal;
out vec3 vMeta;       // x=shardSeed(0..1), y=crackOrProg(0..1), z=peelOrSeamProx(0..1)
flat out int vMode;   // 0=FROST_CRACK, 1=STRING_SLICE_HOLO, 2=STRING_SLICE_CAP(实心星海断面), 3=STRING_SLICE_SKIN(真实贴图刚体)
flat out int vSubTag; // bits 0..1=quadrant, bit 2=isProxy

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= ShatterParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    vRelPos = Position;
    vSkinUv = UV0;

    float nLen2 = dot(Normal, Normal);
    vec3 wn = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    vWorldNormal = wn;

    vec3 vn = mat3(ModelViewMat) * wn;
    float vnLen2 = dot(vn, vn);
    vViewNormal = (vnLen2 > 1.0e-8) ? (vn * inversesqrt(vnLen2)) : vec3(0.0, 0.0, 1.0);

    int flags = UV1.x;
    vMode = flags & 3;
    vSubTag = (flags >> 2) & 7;
    float bzNorm = float((flags >> 5) & 255) * (1.0 / 255.0);
    vBodyPos = vec3(UV0.x * 2.0 - 1.0, UV0.y, bzNorm * 2.0 - 1.0);

    vMeta = vec3(
        clamp(float(UV1.y) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.x) * (1.0 / 30000.0), 0.0, 1.0),
        clamp(float(UV2.y) * (1.0 / 30000.0), 0.0, 1.0)
    );
}
