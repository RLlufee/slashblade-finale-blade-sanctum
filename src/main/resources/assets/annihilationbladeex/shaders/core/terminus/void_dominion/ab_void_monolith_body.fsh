#version 150
#moj_import <annihilationbladeex:st_common.glsl>

// 中枢 ∅ 真 3D 巨构（Body Pass · 预乘 Alpha 写入共享 D24 硬件深度）
//   partId 0 = 绝对黑曜日蚀球核（写 D24，极缘极细刻槽）
//   partId 1 = 双半错位厚壁 ∅ 建筑主环（≥85% 哑光纯黑钢体，清晰倒角银棱 + 45° 机械断口端面）
//   partId 2 = 三轴非对称浑天仪钢轨（极细黑钢 + 精致连续 1px 暗银外脊 + 短游标弧）
//   partId 3 = 72/12 瑞士腕表级解析刻度盘（不写深度，dialVbo）
//   partId 4 = 4 组立体倒角 L/[ 黑钢卡钳块（写 D24 + 锐利 1px 盒体倒角白棱）
//   partId 5 = 贯穿「/」终焉裁切巨刃（双面纯黑实心 + 单侧剃刀白锋 + 极细中脊）
//   partId 6 = 8 座拔地而起现实测绘铅垂柱列（2m 刻度槽 + 1px 银白竖棱）
//   partId 7 = 18 块悬空错落建筑断层巨碑（纯黑钢体 + 极锐 1px 矩形框 + 45° CAD 排线暗纹）
//   partId 8 = 大尺度空间测绘轨道环 / 地心铅垂基准轴 / 悬浮准星锚标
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

const vec3 BLACK_STEEL = vec3(0.005, 0.0052, 0.0056);
const vec3 DARK_STEEL  = vec3(0.042, 0.044, 0.047);
const vec3 SILVER_LINE = vec3(0.76, 0.77, 0.78);
const vec3 PORCELAIN   = vec3(0.98, 0.985, 0.99);

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, clamp(screenUv, vec2(0.0005), vec2(0.9995)), 0.0).r;
    float crease = length(dFdx(vWorldNorm)) + length(dFdy(vWorldNorm));
    vec2 uvFw = max(fwidth(vUv), vec2(1.0e-4));
    float duv = max(uvFw.x, uvFw.y);
    float alphaIn = clamp(vColor.a, 0.0, 1.0);
    if (alphaIn <= 0.005) discard;

    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.06) discard;

    vec3 viewDir = normalize(-vWorldRel + vec3(0.0, 0.0, 1.0e-5));
    vec3 n = normalize(vWorldNorm);
    float ndv = clamp(abs(dot(n, viewDir)), 0.0, 1.0);
    vec3 keyDir = normalize(vec3(0.45, 0.68, -0.58));
    vec3 fillDir = normalize(vec3(-0.62, -0.35, 0.70));
    float ndl = clamp(dot(n, keyDir), 0.0, 1.0);
    float ndlFill = clamp(dot(n, fillDir), 0.0, 1.0);
    vec3 halfVec = normalize(keyDir + viewDir);
    float spec = pow(clamp(abs(dot(n, halfVec)), 0.0, 1.0), 28.0);

    vec3 rgb = BLACK_STEEL;
    float a = alphaIn;

    if (vPartId == 0) {
        // 绝对黑曜日蚀球核：98% 纯黑 + 极克制经纬微刻槽 + 掠射极细银边
        float lat = 1.0 - smoothstep(0.002, 0.002 + max(duv * 1.8, 0.003), abs(fract(vUv.y * 6.0) - 0.5));
        float lon = 1.0 - smoothstep(0.002, 0.002 + max(duv * 1.8, 0.003), abs(fract(vUv.x * 12.0) - 0.5));
        float groove = max(lat, lon) * smoothstep(0.18, 0.68, ndv) * 0.048;
        float rim = pow(max(1.0 - ndv, 0.0), 9.0);
        rgb = vec3(0.0) + SILVER_LINE * groove + PORCELAIN * rim * 0.78;
        a = alphaIn * 0.996;
    } else if (vPartId == 1) {
        // 双半错位厚壁 ∅ 主环：哑光纯黑钢体 + 精密装甲分缝 + 锐利内外倒角银棱 + 45° 断口亮面
        float seam = 1.0 - smoothstep(0.002, 0.002 + max(uvFw.x * 2.0, 0.003), abs(fract(vUv.x * 10.0) - 0.5));
        float brushed = textureLod(Noise3D, vec3(vUv.x * 14.0, vUv.y * 3.0, 0.25), 0.0).r;
        rgb = mix(BLACK_STEEL, DARK_STEEL, ndl * 0.75 + ndlFill * 0.28 + brushed * 0.14);
        rgb += SILVER_LINE * spec * 0.28;
        rgb *= (1.0 - seam * 0.78);
        // 清晰的内外倒角高光棱线（从正面与侧视角都能一眼看出厚壁八棱雕塑体积！）
        float ridge = smoothstep(0.72, 0.98, vAuxA);
        float innerGroove = smoothstep(0.78, 0.98, vAuxB);
        float endCap = smoothstep(0.45, 0.92, vColor.b);
        float fresEdge = pow(max(1.0 - ndv, 0.0), 4.2) * 0.42;
        float edgeTrim = clamp(max(ridge * (0.52 + 0.42 * ndl), innerGroove * 0.78) + fresEdge + crease * 0.28 + seam * 0.18, 0.0, 0.92);
        rgb = mix(rgb, mix(SILVER_LINE, PORCELAIN, max(ridge, innerGroove)), edgeTrim);
        rgb = mix(rgb, PORCELAIN * 0.95, endCap * 0.85);
    } else if (vPartId == 2) {
        // 三轴非对称浑天仪钢轨：纯黑细钢 + 极细连续暗银外脊（防隐身）+ 短段游标弧
        float arcPos = fract(vUv.x - AbTime * (0.14 + vSeed * 0.18) * (vSeed > 0.5 ? 1.0 : -1.0));
        float vernier = smoothstep(0.0, 0.018, arcPos) * (1.0 - smoothstep(0.08, 0.13, arcPos));
        float vernier2 = smoothstep(0.50, 0.518, arcPos) * (1.0 - smoothstep(0.56, 0.60, arcPos)) * 0.68;
        float cursor = max(vernier, vernier2);
        float hairRidge = smoothstep(0.55, 0.98, vAuxA) * 0.34 + pow(max(1.0 - ndv, 0.0), 3.0) * 0.18;
        rgb = mix(BLACK_STEEL, DARK_STEEL, ndl * 0.55 + ndlFill * 0.25);
        rgb = mix(rgb, SILVER_LINE, clamp(hairRidge, 0.0, 0.44));
        rgb = mix(rgb, PORCELAIN, cursor * 0.88);
    } else if (vPartId == 3) {
        // 72/12 瑞士腕表级解析刻度盘（UV0 ∈ [-1, 1]²，半径 0.80..1.00 为刻度区）
        float r = length(vUv);
        float ang = stSafeAtan(vUv.y, vUv.x) / ST_TAU + 0.5;
        float pxUv = max(duv * 1.15, 0.0018);

        float ringIn  = 1.0 - smoothstep(pxUv * 0.40, pxUv * 1.25, abs(r - 0.845));
        float ringOut = 1.0 - smoothstep(pxUv * 0.35, pxUv * 1.15, abs(r - 0.965));

        float aRot = fract(ang + AbTime * 0.008);
        float arcPx = pxUv / max(r, 0.1);
        float t72 = 1.0 - smoothstep(arcPx * 4.2, arcPx * 10.5, abs(fract(aRot * 72.0) - 0.5));
        float t36 = 1.0 - smoothstep(arcPx * 2.2, arcPx * 5.6, abs(fract(aRot * 36.0) - 0.5));
        float t12 = 1.0 - smoothstep(arcPx * 1.0, arcPx * 2.5, abs(fract(aRot * 12.0) - 0.5));

        float m72 = t72 * step(0.865, r) * step(r, 0.905) * 0.38;
        float m36 = t36 * step(0.855, r) * step(r, 0.930) * 0.64;
        float m12 = t12 * step(0.825, r) * step(r, 0.985) * 0.96;

        float bandBg = smoothstep(0.815, 0.835, r) * (1.0 - smoothstep(0.965, 0.988, r)) * 0.14;
        float ink = max(max(ringIn * 0.56, ringOut * 0.34), max(m72, max(m36, m12)));
        float mask = max(bandBg, ink);
        if (mask <= 0.004) discard;
        rgb = mix(vec3(0.0), mix(SILVER_LINE, PORCELAIN, m12), clamp(ink / max(mask, 0.001), 0.0, 1.0));
        a = alphaIn * mask * (1.0 - vCrtFlat * 0.72);
    } else if (vPartId == 4) {
        // 4 组立体倒角黑钢卡钳块（每面四周均带精确 1px 银白倒角轮廓线，彻底摆脱黑糊块！）
        rgb = mix(BLACK_STEEL, DARK_STEEL, ndl * 0.68 + ndlFill * 0.25) + SILVER_LINE * spec * 0.20;
        vec2 ef = max(uvFw * 1.25, vec2(0.045));
        float bx = max(1.0 - smoothstep(0.0, ef.x, vUv.x), smoothstep(1.0 - ef.x, 1.0, vUv.x));
        float by = max(1.0 - smoothstep(0.0, ef.y, vUv.y), smoothstep(1.0 - ef.y, 1.0, vUv.y));
        float boxTrim = max(bx, by);
        float jawFace = smoothstep(0.75, 0.98, vAuxA);
        float edge = clamp(max(boxTrim * 0.78, jawFace * 0.92), 0.0, 0.98);
        rgb = mix(rgb, mix(SILVER_LINE, PORCELAIN, max(jawFace, boxTrim * 0.6)), edge);
    } else if (vPartId == 5) {
        // 贯穿「/」终焉裁切巨刃：纯黑实心双面切刃 + 极细银色中脊 + 单侧剃刀白锋
        rgb = mix(vec3(0.003), DARK_STEEL * 1.15, ndl * 0.52 + ndlFill * 0.18) + SILVER_LINE * spec * 0.25;
        float razor = smoothstep(0.76, 0.985, vAuxA);
        float spine = smoothstep(0.72, 0.96, vAuxB) * 0.42;
        float edge = clamp(max(razor * 0.96, spine), 0.0, 1.0);
        rgb = mix(rgb, mix(SILVER_LINE, PORCELAIN, razor), edge);
        a = alphaIn * 0.996;
    } else if (vPartId == 6) {
        // 现实测绘铅垂柱列：深黑厚钢体 + 能量守恒限宽 1px 竖棱（杜绝远距整根发白成灯管！）+ 每 2m 标尺刻槽
        rgb = mix(BLACK_STEEL, DARK_STEEL * 0.72, ndl * 0.45 + ndlFill * 0.18);
        vec2 ef = clamp(uvFw * 1.15, vec2(0.025), vec2(0.11));
        float energyX = clamp(0.12 / max(uvFw.x, 0.001), 0.28, 1.0);
        float energyY = clamp(0.14 / max(uvFw.y, 0.001), 0.25, 1.0);
        float bx = max(1.0 - smoothstep(0.0, ef.x, vUv.x), smoothstep(1.0 - ef.x, 1.0, vUv.x)) * energyX;
        float tickMajor = (1.0 - smoothstep(0.0, clamp(uvFw.y * 1.25, 0.020, 0.10), abs(fract(vUv.y) - 0.5)))
            * step(0.18, vUv.x) * step(vUv.x, 0.82) * vAuxB * energyY;
        float tickMinor = (1.0 - smoothstep(0.0, clamp(uvFw.y * 1.10, 0.016, 0.08), abs(fract(vUv.y * 4.0) - 0.5)))
            * step(0.24, vUv.x) * step(vUv.x, 0.52) * vAuxB * energyY * 0.45;
        float trim = clamp(max(bx * 0.70, max(tickMajor * 0.78, tickMinor)), 0.0, 0.90);
        rgb = mix(rgb, mix(SILVER_LINE, PORCELAIN, max(vAuxA * bx * 0.75, tickMajor * 0.55)), trim);
        a = alphaIn * 0.992;
    } else if (vPartId == 7) {
        // 悬空错落建筑断层巨碑：深墨钢芯 + 限宽 1px 锐利轮廓 + 极淡 45° CAD 排线 + 水平切缝
        rgb = mix(BLACK_STEEL, DARK_STEEL * 0.70, ndl * 0.42 + ndlFill * 0.20);
        vec2 ef = clamp(uvFw * 1.25, vec2(0.015), vec2(0.095));
        float energyX = clamp(0.11 / max(uvFw.x, 0.001), 0.30, 1.0);
        float energyY = clamp(0.11 / max(uvFw.y, 0.001), 0.30, 1.0);
        float bx = max(1.0 - smoothstep(0.0, ef.x, vUv.x), smoothstep(1.0 - ef.x, 1.0, vUv.x)) * energyX;
        float by = max(1.0 - smoothstep(0.0, ef.y, vUv.y), smoothstep(1.0 - ef.y, 1.0, vUv.y)) * energyY;
        float frame = max(bx, by);
        float hatch = (1.0 - smoothstep(0.0, clamp(duv * 2.0, 0.025, 0.14), abs(fract((vUv.x + vUv.y) * 7.0) - 0.5))) * 0.075 * min(energyX, energyY);
        float sliceLine = (1.0 - smoothstep(0.0, ef.y * 1.1, abs(vUv.y - 0.68))) * step(0.08, vUv.x) * step(vUv.x, 0.92) * 0.34 * energyY;
        rgb += SILVER_LINE * hatch;
        float trim = clamp(max(frame * (0.64 + 0.30 * vAuxA), sliceLine), 0.0, 0.94);
        rgb = mix(rgb, mix(SILVER_LINE, PORCELAIN, max(frame * vColor.b, vAuxA * 0.50)), trim);
        a = alphaIn * 0.985;
    } else if (vPartId == 8) {
        // 大尺度空间测绘轨道环 / 地心铅垂基准轴 / 中空对焦准星（丝滑连续轨 + 游标，杜绝 0.5px 虚点碎渣）
        float across = abs(vUv.y - 0.5) * 2.0;
        float core = 1.0 - smoothstep(0.15, 0.92, across);
        float ringMod = mix(1.0, 0.38 + 0.62 * smoothstep(0.15, 0.35, fract(vUv.x * 24.0)), vExtra);
        float arcPos = fract(vUv.x - AbTime * 0.065 + vSeed);
        float cursor = smoothstep(0.0, 0.015, arcPos) * (1.0 - smoothstep(0.03, 0.14, arcPos)) * vExtra;
        float mask = core * max(ringMod * 0.72, cursor);
        if (mask <= 0.01) discard;
        rgb = mix(SILVER_LINE * 0.78, PORCELAIN, max(cursor, vAuxA * 0.50));
        a = alphaIn * mask * mix(0.58, 0.88, max(vAuxA, cursor));
    }

    // CRT 压扁阶段整体急速提白汇入水平白炽线（仅作用于实体几何与刻度，透明区已 discard）
    rgb = mix(rgb, PORCELAIN, vCrtFlat * 0.82);
    outColor = vec4(max(stSanitize(rgb * a), vec3(0.0)), clamp(a, 0.0, 1.0));
}
