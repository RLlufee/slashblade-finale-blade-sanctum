#version 150

// Step 6.3：SE 4 虫洞崩断真 3D 球形时空压波壳顶点着色器（静态单位球 VBO 零 GC 复用）

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 WaveOrigin; // xyz = 相对相机中心, w = 当前球壳半径 (m)
uniform vec4 WaveStyle;  // x = passMode (0=body, 1=hdr), y = alpha, z = progress01, w = seed01

out vec3 vRelPos;
out vec3 vUnitNormal;
out vec2 vUv;
out float vFragDist;

void main() {
    // 静态单位球 Position.xyz ∈ S²，外扩至当前物理压波半径，并在经纬方向施加极微弱四极潮汐波纹形变
    vec3 unitN = normalize(Position);
    float prog = clamp(WaveStyle.z, 0.0, 1.0);
    float quadDef = 1.0 + 0.032 * (1.0 - prog) * (unitN.x * unitN.x - unitN.z * unitN.z);
    vec3 relPos = WaveOrigin.xyz + unitN * (WaveOrigin.w * quadDef);

    vRelPos = relPos;
    vUnitNormal = unitN;
    vUv = UV0;
    vFragDist = length(relPos);

    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
