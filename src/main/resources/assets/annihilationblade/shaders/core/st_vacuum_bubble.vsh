#version 150

// Step 7.1：SA「真空衰变·坍缩」A2 6 波长物理薄膜虹彩真空泡顶点着色器（静态 48×28 单位球壳零 GC 复用）

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 BubbleOrigin; // xyz = 相对相机中心, w = 当前物理半径 R(m)
uniform vec4 BubbleStyle;  // x = passMode(0=body, 1=hdr), y = alpha, z = progress01, w = seed01

out vec3 vRelPos;
out vec3 vUnitNormal;
out vec2 vUv;
out float vFragDist;

void main() {
    vec3 unitN = normalize(Position);
    float prog = clamp(BubbleStyle.z, 0.0, 1.0);
    float seed = BubbleStyle.w;

    // 极微弱量子驻波谐波扰动（赋予 64m 巨型真空相变球壳生动流动的量子膜质感）
    float harmonic = sin(unitN.x * 7.0 + StTime * 2.8 + seed * 6.283)
                   * cos(unitN.y * 6.0 - StTime * 2.2)
                   + 0.5 * sin(unitN.z * 9.0 + StTime * 3.4);
    float disp = 1.0 + 0.012 * (1.0 - prog * 0.55) * harmonic;
    vec3 relPos = BubbleOrigin.xyz + unitN * (BubbleOrigin.w * disp);

    vRelPos = relPos;
    vUnitNormal = unitN;
    vUv = UV0;
    vFragDist = length(relPos);

    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
