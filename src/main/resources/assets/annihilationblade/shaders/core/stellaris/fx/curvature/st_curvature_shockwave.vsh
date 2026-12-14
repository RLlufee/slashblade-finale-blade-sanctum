#version 150

// Step 6.3 / 7.6：真 3D 球形时空压波壳 × 真空坍缩抹除式多波次扁球核爆顶点着色器（静态单位球 VBO 零 GC 复用）

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 WaveOrigin; // xyz = 相对相机中心, w = 水平半径 (m)
uniform vec4 WaveStyle;  // x = passMode (0=body, 1=hdr), y = alpha, z = progress01, w = seed01
uniform vec4 BladePhase; // x = bladePhase, y = verticalScale (<=0.001 回退 1.0), z = mode (0=经典时空压波, 1=抹除沸腾核心, 2=先导水平切割刃, 3=多层毁灭波穹, 4=苍白吞噬光雾), w = intensityBoost

out vec3 vRelPos;
out vec3 vUnitNormal;
out vec2 vUv;
out float vFragDist;

void main() {
    // 静态单位球 Position.xyz ∈ S²，支持任意纵横比扁球拉伸（用于 DE 风格抹除核心、极薄水平切割刃与错层毁灭波穹）
    vec3 unitN = normalize(Position);
    float prog = clamp(WaveStyle.z, 0.0, 1.0);
    float vScale = (BladePhase.y > 0.001) ? BladePhase.y : 1.0;
    float mode = BladePhase.z;

    float quadDef = (mode < 0.5)
        ? (1.0 + 0.032 * (1.0 - prog) * (unitN.x * unitN.x - unitN.z * unitN.z))
        : (1.0 + 0.048 * (1.0 - prog) * sin(unitN.x * 5.0 + unitN.z * 5.0 + WaveStyle.w * 6.2831853));

    vec3 localDir = vec3(unitN.x, unitN.y * vScale, unitN.z);
    vec3 relPos = WaveOrigin.xyz + localDir * (WaveOrigin.w * quadDef);

    // 扁球体几何外法线（避免压扁后菲涅尔高光失真），同时保留原始球面采样方向给片元
    vec3 ellipN = normalize(vec3(unitN.x, unitN.y / max(vScale, 0.05), unitN.z));

    vRelPos = relPos;
    vUnitNormal = (mode < 0.5) ? unitN : ellipN;
    vUv = vec2(UV0.x, unitN.y * 0.5 + 0.5);
    vFragDist = length(relPos);

    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
