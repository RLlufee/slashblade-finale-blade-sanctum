#version 150
#moj_import <annihilationbladeex:st_common.glsl>

// 中枢 ∅ 真 3D 巨构（HDR Pass · 加法混合，读取共享 D24 不写深度，严格控制发光面 ≤ 10%）
uniform sampler2D Sampler1; // R32F 场景深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in float vViewDist;
in float vSeed;
in float vExtra;
in float vAuxA;
in float vAuxB;
in float vCrtFlat;
flat in int vPartId;

out vec4 outColor;

const vec3 SILVER_EMIT = vec3(0.84, 0.85, 0.86);
const vec3 WHITE_EMIT  = vec3(0.98, 0.985, 0.99);

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, clamp(screenUv, vec2(0.0005), vec2(0.9995)), 0.0).r;
    float duv = max(length(dFdx(vUv)), length(dFdy(vUv)));
    vec2 uvFw = max(fwidth(vUv), vec2(1.0e-4));
    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) discard;

    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) discard;

    vec3 viewDir = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-5));
    float ndv = clamp(abs(dot(normalize(vWorldNorm), viewDir)), 0.0, 1.0);
    float boost = 0.72 + vColor.g * 1.35;
    float crtMask = 1.0;
    vec3 emit = vec3(0.0);

    if (vPartId == 0) {
        // 绝对黑核仅在掠射极缘燃起 1.5px 刀锋日蚀白环（中心严格 0.0 绝不糊灰）
        float rim = pow(max(1.0 - ndv, 0.0), 10.5);
        float pulse = 0.92 + 0.08 * sin(AbTime * 2.8 + vUv.x * ST_TAU * 2.0);
        emit = WHITE_EMIT * rim * 3.6 * boost * pulse;
    } else if (vPartId == 1) {
        // 双半厚壁主环：单侧受光倒角棱脊 + 内侧凹槽 + 45° 机械断口端面亮线
        float ridge = smoothstep(0.84, 0.995, vAuxA);
        float groove = smoothstep(0.88, 0.995, vAuxB);
        float endCap = smoothstep(0.55, 0.95, vColor.b);
        float sweep = 0.58 + 0.42 * pow(max(sin(vUv.x * ST_TAU - AbTime * 1.35 + vSeed * 6.0) * 0.5 + 0.5, 0.0), 3.5);
        float shimmer = 0.92 + 0.08 * textureLod(Noise3D, vec3(vUv.x * 6.0, AbTime * 0.25, 0.4), 0.0).r;
        emit = mix(SILVER_EMIT, WHITE_EMIT, max(ridge, endCap))
            * (ridge * 1.45 * sweep + groove * 1.35 + endCap * 2.6) * boost * shimmer;
    } else if (vPartId == 2) {
        // 三轴浑天仪钢轨：整圈暗钢 0 Bloom，仅局部短段巡游游标弧发出清晰冷白光
        float arcPos = fract(vUv.x - AbTime * (0.14 + vSeed * 0.18) * (vSeed > 0.5 ? 1.0 : -1.0));
        float head1 = smoothstep(0.0, 0.012, arcPos) * (1.0 - smoothstep(0.02, 0.12, arcPos));
        float head2 = smoothstep(0.50, 0.512, arcPos) * (1.0 - smoothstep(0.52, 0.59, arcPos)) * 0.65;
        float ridge = 0.35 + 0.65 * smoothstep(0.65, 0.98, vAuxA);
        emit = WHITE_EMIT * max(head1, head2) * ridge * 2.25 * boost;
    } else if (vPartId == 3) {
        // 72/12 刻度盘：透明区域严格 discard（杜绝 CRT 压扁时整块方片发白！）
        float r = length(vUv);
        float ang = stSafeAtan(vUv.y, vUv.x) / ST_TAU + 0.5;
        float aRot = fract(ang + AbTime * 0.008);
        float pxUv = max(duv * 1.15, 0.0018);
        float arcPx = pxUv / max(r, 0.1);
        float ringIn = 1.0 - smoothstep(pxUv * 0.40, pxUv * 1.25, abs(r - 0.845));
        float t12 = (1.0 - smoothstep(arcPx * 1.0, arcPx * 2.4, abs(fract(aRot * 12.0) - 0.5)))
            * step(0.835, r) * step(r, 0.982);
        float t36 = (1.0 - smoothstep(arcPx * 2.2, arcPx * 5.6, abs(fract(aRot * 36.0) - 0.5)))
            * step(0.855, r) * step(r, 0.930);
        float scanArc = fract(ang - AbTime * 0.22);
        float cursorArc = smoothstep(0.0, 0.01, scanArc) * (1.0 - smoothstep(0.015, 0.075, scanArc)) * ringIn;
        crtMask = max(max(ringIn * 0.65, t36 * 0.55), t12);
        if (crtMask <= 0.004 && cursorArc <= 0.004) discard;
        emit = WHITE_EMIT * (t12 * 0.95 + cursorArc * 2.25) * boost * (1.0 - vCrtFlat * 0.70);
    } else if (vPartId == 4) {
        // 4 组立体卡钳：内侧咬合面发出锐利冷白光
        float jaw = smoothstep(0.84, 0.995, vAuxA);
        emit = WHITE_EMIT * jaw * 1.95 * boost;
    } else if (vPartId == 5) {
        // 贯穿「/」终焉裁切巨刃：单侧剃刀刃口极细白炽锋 + 尖端针芒
        float razor = smoothstep(0.86, 0.995, vAuxA);
        float tip = pow(clamp(vExtra, 0.0, 1.0), 3.0);
        emit = WHITE_EMIT * (razor * 2.55 + tip * 1.65) * boost;
    } else if (vPartId == 6) {
        // 现实测绘铅垂柱列：波前扫过瞬间仅细竖棱与主刻度轻闪（严格能量限宽，绝不整杆糊白）
        vec2 ef = clamp(uvFw * 1.15, vec2(0.025), vec2(0.10));
        float energyX = clamp(0.11 / max(uvFw.x, 0.001), 0.22, 1.0);
        float energyY = clamp(0.14 / max(uvFw.y, 0.001), 0.22, 1.0);
        float bx = max(1.0 - smoothstep(0.0, ef.x, vUv.x), smoothstep(1.0 - ef.x, 1.0, vUv.x)) * energyX;
        float tickMajor = (1.0 - smoothstep(0.0, clamp(uvFw.y * 1.25, 0.020, 0.09), abs(fract(vUv.y) - 0.5)))
            * step(0.18, vUv.x) * step(vUv.x, 0.82) * vAuxB * energyY;
        float glow = (bx * 0.26 + tickMajor * 0.58) * (0.18 + vColor.g * 1.45);
        emit = mix(SILVER_EMIT, WHITE_EMIT, vColor.g) * glow;
    } else if (vPartId == 7) {
        // 悬空错落建筑断层巨碑：常态零 Bloom 暗银细轮廓，扫描波前扫过时点亮锐利瓷白锋棱
        vec2 ef = clamp(uvFw * 1.25, vec2(0.015), vec2(0.09));
        float energyX = clamp(0.10 / max(uvFw.x, 0.001), 0.24, 1.0);
        float energyY = clamp(0.10 / max(uvFw.y, 0.001), 0.24, 1.0);
        float bx = max(1.0 - smoothstep(0.0, ef.x, vUv.x), smoothstep(1.0 - ef.x, 1.0, vUv.x)) * energyX;
        float by = max(1.0 - smoothstep(0.0, ef.y, vUv.y), smoothstep(1.0 - ef.y, 1.0, vUv.y)) * energyY;
        float frame = max(bx, by);
        emit = mix(SILVER_EMIT, WHITE_EMIT, vColor.b) * frame * (0.12 + vColor.b * 1.95) * (0.65 + vAuxA * 0.45);
    } else if (vPartId == 8) {
        // 大尺度空间测绘轨道环：短段巡游白炽刻度游标，整圈克制零糊白
        float across = abs(vUv.y - 0.5) * 2.0;
        float core = 1.0 - smoothstep(0.18, 0.92, across);
        float arcPos = fract(vUv.x - AbTime * 0.065 + vSeed);
        float cursor = smoothstep(0.0, 0.015, arcPos) * (1.0 - smoothstep(0.03, 0.14, arcPos)) * vExtra;
        if (core <= 0.01) discard;
        emit = mix(SILVER_EMIT, WHITE_EMIT, cursor) * core * (0.14 + cursor * 1.75 + vColor.g * 0.40);
    }

    // CRT 压扁阶段拉升为极亮白炽水平线（严格乘以 crtMask，绝不让透明方片泛白！）
    if (vCrtFlat > 0.08 && crtMask > 0.004) {
        emit += WHITE_EMIT * pow(vCrtFlat, 2.2) * 3.8 * crtMask;
    }

    emit *= alphaIn;
    outColor = vec4(min(max(stSanitize(emit), vec3(0.0)), vec3(12.0)), 0.0);
}
