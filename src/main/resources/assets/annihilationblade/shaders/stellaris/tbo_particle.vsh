#version 150

// 星穹引擎 GPU 实例化多形态粒子顶点着色器（Step 2 升级：亚像素角下限钳位 + (orig/clamped)² 面积能量守恒防远距爆闪 + 切向多普勒色移）
// 每个粒子占 3 个 vec4（48 字节）：
//   base + 0: xyz = 相对相机世界坐标, w = 世界半径
//   base + 1: xyz = 速度向量(格/tick), w = 速度拉伸系数
//   base + 2: rgb = 完整 float32 线性 HDR 辐射度(零 8-bit 量化断层), w = floor(形态0..4) + fract(旋转随机种子)
uniform samplerBuffer ParticleData;
uniform mat4 ViewProj;
uniform vec3 CamLeft;
uniform vec3 CamUp;
uniform float StTime;

out vec2 vUv;
out vec3 vHdrColor;
out float vViewDist;
out float vShapeId;
out float vSeed;

void main() {
    int base = gl_InstanceID * 3;
    vec4 d0 = texelFetch(ParticleData, base + 0);
    vec4 d1 = texelFetch(ParticleData, base + 1);
    vec4 d2 = texelFetch(ParticleData, base + 2);

    vec3 pos = d0.xyz;
    float origRadius = max(d0.w, 0.008);
    vec3 vel = d1.xyz;
    float stretch = max(d1.w, 0.0);

    float shapeId = floor(d2.w + 0.0001);
    float seed = fract(d2.w);

    // 亚像素角下限钳位 + (orig/clamped)² 面积能量守恒：远看数千颗绕行星尘如丝滑星雾，彻底杜绝高频爆闪！
    float centerDist = max(length(pos), 0.15);
    float minAngularRadius = centerDist * 0.0016;
    float radius = max(origRadius, minAngularRadius);
    float sizeRatio = origRadius / radius;
    float energyConserve = sizeRatio * sizeRatio;

    // TRIANGLE_STRIP 4 顶点顺序：(-1,-1), (1,-1), (-1,1), (1,1)
    vec2 corner = vec2((gl_VertexID & 1) == 0 ? -1.0 : 1.0, (gl_VertexID & 2) == 0 ? -1.0 : 1.0);

    vec3 axisU;
    vec3 axisV;
    vec3 dopplerTint = vec3(1.0);
    float spd2 = dot(vel, vel);
    bool useStreak = (shapeId > 2.5 && shapeId < 3.5) || (stretch > 0.55 && spd2 > 1.0e-6);

    if (spd2 > 1.0e-7) {
        float spd = sqrt(spd2);
        vec3 velDir = vel / spd;
        // 全部高速绕行粒子共享相对论切向多普勒微调（朝向相机略偏冷青白、背离相机略偏暖金绯）
        vec3 toCam = -pos / centerDist;
        float approach = clamp(dot(velDir, toCam) * min(spd * 2.2, 1.0), -1.0, 1.0);
        vec3 blueShift = vec3(0.84, 1.06, 1.24);
        vec3 redShift = vec3(1.22, 0.86, 0.72);
        dopplerTint = (approach >= 0.0) ? mix(vec3(1.0), blueShift, approach * 0.55) : mix(vec3(1.0), redShift, -approach * 0.55);

        if (useStreak) {
            vec3 side = cross(pos, velDir);
            float sideLen2 = dot(side, side);
            if (sideLen2 > 1.0e-7) {
                side *= inversesqrt(sideLen2);
                float streakBoost = (shapeId > 2.5 && shapeId < 3.5) ? max(stretch, 1.5) : stretch;
                float halfLen = radius * (1.0 + min(7.5, spd * 7.2 * streakBoost));
                float halfW = radius * ((shapeId > 2.5 && shapeId < 3.5) ? 0.44 : 0.56);
                axisU = velDir * halfLen;
                axisV = side * halfW;
            } else {
                axisU = CamLeft * radius;
                axisV = CamUp * radius;
            }
        } else {
            float spinRate = (shapeId > 0.5 && shapeId < 1.5) ? 1.8 : 0.45;
            float ang = seed * 6.2831853 + StTime * spinRate * ((seed > 0.5) ? 1.0 : -1.0);
            float c = cos(ang);
            float s = sin(ang);
            axisU = (CamLeft * c + CamUp * s) * radius;
            axisV = (CamUp * c - CamLeft * s) * radius;
        }
    } else {
        float spinRate = (shapeId > 0.5 && shapeId < 1.5) ? 1.8 : 0.45;
        float ang = seed * 6.2831853 + StTime * spinRate * ((seed > 0.5) ? 1.0 : -1.0);
        float c = cos(ang);
        float s = sin(ang);
        axisU = (CamLeft * c + CamUp * s) * radius;
        axisV = (CamUp * c - CamLeft * s) * radius;
    }

    vec3 worldPos = pos + axisU * corner.x + axisV * corner.y;
    gl_Position = ViewProj * vec4(worldPos, 1.0);
    vUv = corner;
    vHdrColor = max(d2.rgb, vec3(0.0)) * (energyConserve * dopplerTint);
    vViewDist = length(worldPos);
    vShapeId = shapeId;
    vSeed = seed;
}
