#version 150

// SE 3「伽马霆爆」Bucket 1：不透光实心白热主柱顶点着色器（Step 5.2 · 共享 D24 双通道）
//   - body 通道写共享 24-bit 硬件深度 + 极夜暗核托底，100% 阻断白昼背景穿透；
//   - hdrGeo 通道读共享 D24，叠出轴心白热奇点脊、双速滚涌冰青/电紫等离子与 stepDown 接地熔融环；
//   - 同时自然遮挡绕至实心柱背面的 3 条螺旋带与 5 层条码扫描壳！
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 BeamParams; // x=passMode(0=body, 1=hdr), y=energyScale, z=depthBiasNdc, w=insideMode(>0.5)

out vec4 vertexColor; // r=beamEnv(0..1), g=pinchSpike(0..1), b=seed01(0..1), a=alpha(0..1)
out vec2 texCoord0;   // x=azimuth(0..1), y=along(0=ground, 1=top, <0=stepDown)
out vec3 vRelPos;
out vec3 vWorldNormal;
out vec2 vMeta;       // x=edgeFade(0..1), y=ignitionFront(0..1)

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vec4 clipPos = ProjMat * viewPos;
    clipPos.z -= BeamParams.z * clipPos.w;
    gl_Position = clipPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(1.0, 0.0, 0.0);

    float edgeFade = clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0);
    float ignFront = clamp(float(UV2.y), 0.0, 30000.0) * (1.0 / 30000.0);
    vMeta = vec2(edgeFade, ignFront);
}
