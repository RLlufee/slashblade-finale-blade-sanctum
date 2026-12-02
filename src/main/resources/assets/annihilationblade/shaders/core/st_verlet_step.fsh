#version 150

#moj_import <annihilationblade:st_common.glsl>

// Step 6.3：星穹引擎 v4.0 Stage 4c · GPU 2D 阻尼 Verlet 波动方程 PDE 求解器
// RG16F 紧凑双状态：r = 当前波高 u^n, g = 上一子步波高 u^{n-1}
// 方程：u^{n+1} = (2 - γ) u^n - (1 - γ) u^{n-1} + c² Δu^n + S_impulse  (CFL: c² = 0.215 <= 0.25)

uniform sampler2D Sampler0; // 上一子步 RG16F 波场

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform mat4 PrevViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 VerletMeta;    // x = impulseCount (0..8), y = useReproj (0/1), z = c2 (0.215), w = damping (0.026)
uniform vec4 VerletTexel;   // xy = (1/w, 1/h), z = aspect, w = time
uniform vec4 ImpulseUvRad[8]; // xy = scrUv, z = radiusUv, w = amplitude

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    vec2 tx = VerletTexel.xy;
    float aspect = max(VerletTexel.z, 0.5);
    float c2 = clamp(VerletMeta.z, 0.05, 0.242);
    float damp = clamp(VerletMeta.w, 0.005, 0.15);

    // 1. 相机旋转空间锚定重投影（玩家转头时波纹牢牢留在爆炸空间方向而非粘在屏幕上）
    vec2 sampleUv = uv;
    float reprojMask = 1.0;
    if (VerletMeta.y > 0.5) {
        vec3 farDir = stViewRay(uv, InvProj, InvView);
        vec4 prevClip = PrevViewProj * vec4(farDir * 64.0, 1.0);
        if (prevClip.w > 0.05) {
            vec2 prevUv = (prevClip.xy / prevClip.w) * 0.5 + 0.5;
            if (prevUv.x >= 0.005 && prevUv.x <= 0.995 && prevUv.y >= 0.005 && prevUv.y <= 0.995) {
                sampleUv = prevUv;
            } else {
                reprojMask = 0.0;
            }
        } else {
            reprojMask = 0.0;
        }
    }

    // 2. 5 点各向同性拉普拉斯算子（因纹理宽高比与视口一致，每个纹素严格为正方形）
    vec2 stateC = texture(Sampler0, sampleUv).rg * reprojMask;
    float uCurr = stSanitize1(stateC.r);
    float uPrev = stSanitize1(stateC.g);

    float uL = stSanitize1(texture(Sampler0, clamp(sampleUv + vec2(-tx.x, 0.0), vec2(0.0), vec2(1.0))).r) * reprojMask;
    float uR = stSanitize1(texture(Sampler0, clamp(sampleUv + vec2( tx.x, 0.0), vec2(0.0), vec2(1.0))).r) * reprojMask;
    float uD = stSanitize1(texture(Sampler0, clamp(sampleUv + vec2(0.0, -tx.y), vec2(0.0), vec2(1.0))).r) * reprojMask;
    float uU = stSanitize1(texture(Sampler0, clamp(sampleUv + vec2(0.0,  tx.y), vec2(0.0), vec2(1.0))).r) * reprojMask;

    float lap = (uL + uR + uD + uU) - 4.0 * uCurr;
    float uNext = (2.0 - damp) * uCurr - (1.0 - damp) * uPrev + c2 * lap;

    // 3. 墨西哥帽（Ricker wavelet）多波源环形脉冲注入（零直流偏置，瞬间激发锐利自由行波与多波源干涉）
    int impCount = int(clamp(VerletMeta.x + 0.5, 0.0, 8.0));
    for (int i = 0; i < 8; i++) {
        if (i >= impCount) {
            break;
        }
        vec4 imp = ImpulseUvRad[i];
        float amp = imp.w;
        float rad = max(imp.z, 0.018);
        if (amp <= 0.004) {
            continue;
        }
        vec2 d = vec2((uv.x - imp.x) * aspect, uv.y - imp.y);
        float r2 = dot(d, d) / (rad * rad);
        if (r2 < 9.0) {
            // 零均值墨西哥帽核：(1 - 2*r²) * exp(-r²)，自动激发中心凹陷 + 外缘锐利波峰
            float ricker = (1.0 - 2.0 * r2) * exp(-r2);
            uNext += amp * ricker * 0.92;
        }
    }

    // 4. 屏幕边界 8px 海绵吸波层（彻底吞噬边界反射鬼波）
    float edgeDist = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float sponge = smoothstep(0.0, 0.055, edgeDist);
    float edgeDamp = mix(0.74, 1.0, sponge);
    uNext *= edgeDamp;
    uCurr *= edgeDamp;

    // 5. 硬幅值钳位 + 极小死区归零（杜绝任何长期浮点底噪）
    uNext = clamp(stSanitize1(uNext), -2.4, 2.4);
    if (abs(uNext) < 1.2e-4 && abs(uCurr) < 1.2e-4) {
        uNext = 0.0;
        uCurr = 0.0;
    }

    fragColor = vec4(uNext, uCurr, 0.0, 1.0);
}
