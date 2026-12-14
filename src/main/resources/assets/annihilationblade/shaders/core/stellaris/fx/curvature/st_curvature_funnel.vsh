#version 150

// =================================================================================================
// SE 4「曲率撕裂」真 3D 64×64 顶点下凹爱因斯坦橡胶膜重力漏斗顶点着色器（Step 6.2 主镜头核心）
//   - 静态 64×64 单位格网（Position.xz ∈ [-1, 1]²），0 GC / 0 每帧 CPU 重建；
//   - Shirley-Chiu 同心方→圆映射 + 中心 r^1.38 加密：把顶点集中到曲率最剧烈的漏斗喉口，丝滑无折角；
//   - 双线性采样 4×4 地形高度偏移场 TerrainRow0..3，令外缘严丝合缝贴合起伏草坡与台阶；
//   - 同步计算地表未下陷参考点距离 vSurfaceDist 与真 3D 下陷距离 vFunnelDist，实现双深度物理防穿墙！
// =================================================================================================
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float StTime;
uniform vec4 FunnelOrigin; // xyz=漏斗地表中心相对相机坐标, w=漏斗外缘半径 R(m)
uniform vec4 FunnelShape;  // x=最大下陷深度 D(m), y=喉口特征半径 r0(m), z=strainNorm(0..1), w=subProgress(0..1)
uniform vec4 FunnelStyle;  // x=passMode(0=body,1=hdr), y=alpha(0..1), z=seed01, w=pinchBoost(预留6.3)
uniform vec4 TerrainRow0;
uniform vec4 TerrainRow1;
uniform vec4 TerrainRow2;
uniform vec4 TerrainRow3;

out vec2 vDiskPos;       // 归一化圆盘局部坐标 (x, z) ∈ 单位圆
out float vRadialNorm;   // 归一化径向位置 r / R ∈ [0, 1]
out float vSinkNorm;     // 归一化下陷深度 0..1（0=外缘地表, 1=最深喉底）
out float vSurfaceDist;  // 未下陷地表开口参考点到相机的线性距离（用于前景墙体防穿墙！）
out float vFunnelDist;   // 真实 3D 下陷漏斗壁点到相机的线性距离
out vec3 vFunnelNormal;  // 弯曲后 3D 漏斗精确解析曲面法线
out vec3 vWorldRel;      // 漏斗壁世界相对坐标

// 从 4×4 打包地形高度行采样单个格点
float fetchGridHeight(int ix, int iz) {
    vec4 row = (iz == 0) ? TerrainRow0 : ((iz == 1) ? TerrainRow1 : ((iz == 2) ? TerrainRow2 : TerrainRow3));
    return (ix == 0) ? row.x : ((ix == 1) ? row.y : ((ix == 2) ? row.z : row.w));
}

// 4×4 地形高度偏移双线性插值（输入 uv ∈ [-1, 1]²）
float sampleTerrainOffset(vec2 normXZ) {
    vec2 g = clamp((normXZ * 0.5 + 0.5) * 3.0, vec2(0.0), vec2(2.999));
    ivec2 i0 = ivec2(floor(g));
    ivec2 i1 = min(i0 + ivec2(1), ivec2(3));
    vec2 f = fract(g);
    float h00 = fetchGridHeight(i0.x, i0.y);
    float h10 = fetchGridHeight(i1.x, i0.y);
    float h01 = fetchGridHeight(i0.x, i1.y);
    float h11 = fetchGridHeight(i1.x, i1.y);
    return mix(mix(h00, h10, f.x), mix(h01, h11, f.x), f.y);
}

// Shirley-Chiu 同心正方形→单位圆保拓扑映射（零极点奇异、100% 三角形有效利用）
vec2 squareToDisk(vec2 s) {
    if (abs(s.x) < 1.0e-5 && abs(s.y) < 1.0e-5) {
        return vec2(0.0);
    }
    float r;
    float phi;
    if (abs(s.x) > abs(s.y)) {
        r = s.x;
        phi = 0.78539816 * (s.y / s.x);
    } else {
        r = s.y;
        phi = 1.57079633 - 0.78539816 * (s.x / s.y);
    }
    return vec2(r * cos(phi), r * sin(phi));
}

// 爱因斯坦橡胶膜 Flamm 近似下陷方程（外缘 r=R 精确归零贴地，喉口随应力深陷地下）
float evalEinsteinSink(float rMeters, float R, float D, float r0, float strain, float subP, float seed) {
    float rNorm = clamp(rMeters / max(R, 0.25), 0.0, 1.0);
    float invCenter = 1.0 / sqrt(1.0 + (rMeters / max(r0, 0.12)) * (rMeters / max(r0, 0.12)));
    float invEdge   = 1.0 / sqrt(1.0 + (R / max(r0, 0.12)) * (R / max(r0, 0.12)));
    float rawWell = max(0.0, invCenter - invEdge) / max(1.0 - invEdge, 0.05);
    // 外缘柔化收平，保证与地面星盘 100% 无缝咬合
    float rimFade = 1.0 - smoothstep(0.78, 1.0, rNorm);
    // 临叠层微幅时空呼吸波纹（向心收缩重力涟漪）
    float ripple = sin(rNorm * 14.0 - StTime * (2.6 + 2.4 * strain) + seed * 6.2831853)
                 * (0.045 + 0.040 * strain) * (1.0 - rNorm) * smoothstep(0.05, 0.28, rNorm);
    float breathe = 1.0 + 0.06 * sin(StTime * (2.2 + 3.0 * strain) + subP * 6.2831853);
    return -D * breathe * (rawWell * rimFade) + ripple * D * 0.16;
}

void main() {
    vec2 diskRaw = squareToDisk(Position.xz);
    float rawLen = length(diskRaw);
    // 径向非线性加密：r^1.38 将更多三角形汇集至曲率最陡的喉口
    float rUnit = (rawLen > 1.0e-5) ? pow(clamp(rawLen, 0.0, 1.0), 1.38) : 0.0;
    vec2 disk = (rawLen > 1.0e-5) ? (diskRaw * (rUnit / rawLen)) : vec2(0.0);

    float R = max(FunnelOrigin.w, 1.0);
    float D = max(FunnelShape.x, 0.25);
    float r0 = max(FunnelShape.y, 0.18);
    float strain = clamp(FunnelShape.z, 0.0, 1.0);
    float subP = clamp(FunnelShape.w, 0.0, 1.0);
    float seed = FunnelStyle.z;

    vec2 localMeters = disk * R;
    float rMeters = length(localMeters);

    // 贴合周围地形起伏（喉口核心逐渐向基准平面平滑过渡，避免陡崖折断）
    float rawTerrainY = sampleTerrainOffset(disk);
    float terrainBlend = smoothstep(0.16, 0.72, rUnit);
    float surfaceY = rawTerrainY * terrainBlend + 0.055;

    float sinkY = evalEinsteinSink(rMeters, R, D, r0, strain, subP, seed);

    // 精确解析法线：通过径向微小差分求弯曲后 3D 漏斗壁切面法线
    float eps = max(0.04, R * 0.015);
    float sinkRPlus = evalEinsteinSink(min(R, rMeters + eps), R, D, r0, strain, subP, seed);
    float dSinkDr = (sinkRPlus - sinkY) / eps;
    vec2 radDir = (rMeters > 1.0e-4) ? (localMeters / rMeters) : vec2(1.0, 0.0);
    vec3 nFunnel = normalize(vec3(-radDir.x * dSinkDr, 1.0, -radDir.y * dSinkDr));

    vec3 surfRel = FunnelOrigin.xyz + vec3(localMeters.x, surfaceY, localMeters.y);
    vec3 funnelRel = FunnelOrigin.xyz + vec3(localMeters.x, surfaceY + sinkY, localMeters.y);

    vec4 viewSurf = ModelViewMat * vec4(surfRel, 1.0);
    vec4 viewFunnel = ModelViewMat * vec4(funnelRel, 1.0);

    vDiskPos = disk;
    vRadialNorm = rUnit;
    vSinkNorm = clamp(-sinkY / max(D, 0.1), 0.0, 1.0);
    vSurfaceDist = length(viewSurf.xyz);
    vFunnelDist = length(viewFunnel.xyz);
    vFunnelNormal = nFunnel;
    vWorldRel = funnelRel;

    gl_Position = ProjMat * viewFunnel;
}
