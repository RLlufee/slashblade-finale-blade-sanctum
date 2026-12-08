#version 150

// 立体体积星海光幕封闭 3D 放样棱柱壳顶点着色器（Step 9.4 · Far-Face-Only · NEW_ENTITY 15-bit 零增量打包）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec3 vRelPos;
out vec3 vWorldNormal;
out vec2 texCoord0;
out vec4 vVeilAttr;   // x=lifeFade, y=energyScale, z=collapseWave(0..1), w=isSideCap(0/1)
out vec4 vVeilGeom;   // x=halfThick(m), y=localSplit(0..1), z=maxChord(m), w=panelSeed(0..1)
out vec4 vVeilAnim;   // x=revealFront(0..1.25), y=dissolveFront(0..1), z=ageCycle(0..1), w=hasStarKnot(0/1)
flat out vec2 vSeamFlags; // x=seamA(v=0 共享中剑), y=seamB(v=1 共享中剑)
flat out int vModeId;     // 0=连斩绸带, 1=幻影剑拱桥, 2=SE2弦切牢笼, 3=SA七星尾迹, 4=展示场

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vRelPos = Position;
    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
    texCoord0 = UV0;
    vVeilAttr = Color;

    vModeId = UV1.x & 15;
    float seed01 = float((UV1.x >> 4) & 255) * (1.0 / 255.0);
    float hasKnot = float((UV1.x >> 12) & 1);
    float seamA = float((UV1.x >> 13) & 1);
    float seamB = float((UV1.x >> 14) & 1);

    float halfThick = float(UV1.y & 255) * (1.80 / 255.0);
    float revealFront = float((UV1.y >> 8) & 127) * (1.25 / 127.0);

    // Step 9.4：UV2.x 低 8 bit 改为逐截面局部发散撕裂因子 localSplit (0..1)
    float localSplit = float(UV2.x & 255) * (1.0 / 255.0);
    float dissolveFront = float((UV2.x >> 8) & 127) * (1.0 / 127.0);

    float maxChord = float(UV2.y & 255) * (12.0 / 255.0);
    float ageCycle = float((UV2.y >> 8) & 127) * (1.0 / 127.0);

    vVeilGeom = vec4(max(halfThick, 0.04), localSplit, max(maxChord, 0.25), seed01);
    vVeilAnim = vec4(revealFront, dissolveFront, ageCycle, hasKnot);
    vSeamFlags = vec2(seamA, seamB);
}
