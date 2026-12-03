#version 150

#ifdef GL_ARB_explicit_attrib_location
#extension GL_ARB_explicit_attrib_location : enable
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outAux;
layout(location = 2) out vec4 outEmissive;
#else
out vec4 outColor;
out vec4 outAux;
out vec4 outEmissive;
#endif

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>
#moj_import <annihilationblade:st_astro.glsl>
#moj_import <annihilationblade:st_relativity.glsl>

// =================================================================================================
// 星穹引擎 Step 2 电影级史瓦西测地线黑洞完整体（100% 原创 GLSL 150 · 3 附件 MRT）
//   Attachment 0 (outColor)    : 事件视界暗核 + 三级引力透镜世界/天空替换色 + 覆盖蒙版 alpha
//   Attachment 1 (outAux)      : R=等效线性深度（供 3D 浮雕法阵 & 16k TBO 粒子/丝带真前后互穿）
//                                G=透射率, B=命中类别, A=细节回传权重
//   Attachment 2 (outEmissive) : RGB=吸积盘/光子环/双极喷流对称纯自发光
//                                A=超额多普勒聚束标量（零显存直通 st_bloom 独立 DOPPLER_SIGMA 非对称光晕）
// =================================================================================================
uniform sampler2D Sampler0;        // 线性 HDR 实时场景颜色
uniform sampler2D Sampler1;        // R32F 纯净不透明场景深度（AFTER_BLOCK_ENTITIES）
uniform sampler2D Sampler2;        // 256x1 RGBA16F 精确普朗克×CIE 1931 物理黑体 LUT
uniform sampler2D Sampler3;        // 64x64 Ulichney Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;         // GL_TEXTURE12: 64³ 3D 体积与无散度 Curl 噪声
uniform sampler2D DiskNoiseTex;    // GL_TEXTURE13: 256² 带完整硬件 Mipmap 4 通道吸积盘脊噪声
uniform sampler2D ReliefMetaTex;   // GL_TEXTURE14: 3D 物理浮雕法阵 RGBA32F ReliefMeta
uniform sampler2D WorldCaptureTex; // GL_TEXTURE15: 3×2 RGBA16F 世界捕获图集（Alpha=真实线性命中距离）

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 FrameMeta;     // x=frameIdx, y=bhSteps(64/96/128), z=auroraLayers, w=diskSubSamples(10/16/24)
uniform vec4 BhSphere;      // xyz=黑洞中心(相对相机), w=当前动态缩放后基准半径 R
uniform vec4 BhAxis;        // xyz=吸积盘单位法向/自旋轴, w=引力透镜强度倍率
uniform vec4 BhParams;      // x=能量倍率, y=诞生/坍缩平滑包络 fadeEnv(0..1), z=双极喷流强度(0..2), w=霍金蒸发脉冲(0..1)
uniform vec4 BobOffset;     // xyz=由 ViewProj 3×3 齐次零空间解出的视角晃动真实光心偏移, w=有效标记
uniform vec4 CamVel;        // xyz=相机局部速度方向(归一化), w=抵近光行差 β(0..0.45)

// 以下高槽位附加参数由 Java 侧 extraGlBinder 注入（不强制写入 JSON）
uniform vec4 ReliefParams;  // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform vec4 CaptureCenter; // xyz=世界捕获中心(相对当前相机), w=捕获有效半径
uniform vec4 CaptureMeta;   // x=faceSize(256/384/512), y=bladePhase(0..1), z=hasCapture(>0.5), w=nightOverride(0..1)

in vec2 texCoord;

// 吸积盘局部半厚 H(r)：ISCO 处紧致收薄、向外微微外展
float evalDiskScaleHeight(float r, float innerR, float outerR, float baseR) {
    float u = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    return baseR * (0.062 + 0.056 * stSafePow(u, 1.18));
}

// 采样单点吸积盘体积介质（整数倍公共周期防剪切径向带 + 256² 带 Mip 脊噪声各向异性 textureLod + Novikov-Thorne + 三轨光能）
void evalDiskPoint(
    vec3 p,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float baseR,
    float energy,
    float fadeEnv,
    float hawkingPulse,
    float stepWeight,
    out vec3 outMainCol,
    out vec3 outSymEmit,
    out float outDopplerExcess,
    out float outOpticalDepth
) {
    outMainCol = vec3(0.0);
    outSymEmit = vec3(0.0);
    outDopplerExcess = 0.0;
    outOpticalDepth = 0.0;

    float px = dot(p, ringU);
    float py = dot(p, ringV);
    float r = sqrt(px * px + py * py);
    if (r <= innerR * 0.90 || r >= outerR) {
        return;
    }

    float uNorm = stSaturate((r - innerR) / max(outerR - innerR, 1.0e-3));
    float ang = stSafeAtan(py, px);

    // 1. 永不剪切撕裂的开普勒差速旋转：对数半径重叠离散带 + 公共周期 T_BASE = 3600s 整数倍谐波
    const float T_BASE = 3600.0;
    float logR = log(max(r / innerR, 1.0)) * 2.25;
    float band0 = floor(logR);
    float band1 = band0 + 1.0;
    float bandBlend = smoothstep(0.14, 0.86, fract(logR));

    float rRep0 = innerR * exp((band0 + 0.5) / 2.25);
    float rRep1 = innerR * exp((band1 + 0.5) / 2.25);
    float harm0 = max(1.0, floor(680.0 * stSafePow(innerR / max(rRep0, innerR), 1.5) + 0.5));
    float harm1 = max(1.0, floor(680.0 * stSafePow(innerR / max(rRep1, innerR), 1.5) + 0.5));
    float shift0 = fract(harm0 * (StTime / T_BASE)) * ST_TAU;
    float shift1 = fract(harm1 * (StTime / T_BASE)) * ST_TAU;

    float spiralTwist = log(max(r / innerR, 1.0)) * 0.44;
    vec2 uv0 = vec2(fract((ang - shift0) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.52 + band0 * 0.29));
    vec2 uv1 = vec2(fract((ang - shift1) * (1.0 / ST_TAU) + spiralTwist), fract(logR * 0.52 + band1 * 0.29));

    // 2. 按盘面掠射余弦与步距显式计算各向异性 Mip 级别，杜绝大倾角俯视/平视噪点与摩尔纹
    float cosGraze = max(abs(dot(rayDir, ringNormal)), 0.085);
    float distScale = max((r / max(baseR, 0.1)) * 0.42, 0.35);
    float diskLod = clamp(log2(distScale / cosGraze) + 0.25, 0.0, 5.2);

    vec4 n0 = textureLod(DiskNoiseTex, uv0, diskLod);
    vec4 n1 = textureLod(DiskNoiseTex, uv1, diskLod);
    vec4 dn = mix(n0, n1, bandBlend);

    // 叠加轻微 3D Curl 旋度纵向翻涌，双开普勒环带同步按 bandBlend 插值，消除周期跳变
    float hLocal = dot(p, ringNormal) / max(evalDiskScaleHeight(r, innerR, outerR, baseR), 1.0e-3);
    float zVol = hLocal * 0.14 + StTime * 0.025;
    float curl0 = texture(Noise3D, vec3(uv0.x, uv0.y, zVol)).a;
    float curl1 = texture(Noise3D, vec3(uv1.x, uv1.y, zVol)).a;
    float curl3d = mix(curl0, curl1, bandBlend);

    // 预烘焙平方脊噪声 (dn.b) 驱动锐利炽热等离子磁丝，R/G 驱动云带基底，A 驱动细碎热斑
    float cloudBase = dn.r * 0.54 + dn.g * 0.28 + curl3d * 0.18;
    float filaments = dn.b;
    float hotKnots = dn.a * dn.b;
    float structure = smoothstep(0.14, 0.90, cloudBase * 0.52 + filaments * 0.62 + hotKnots * 0.34);

    // 3. Novikov-Thorne 归一化径向温谱 + 平滑内外缘衰减
    float ntTemp = stNovikovThorneTemp(r, innerR);
    float innerSoft = smoothstep(innerR * 0.90, innerR * 1.12, r);
    float outerSoft = 1.0 - smoothstep(0.54, 1.0, uNorm);
    float radialEnv = innerSoft * outerSoft * outerSoft;

    // 4. 开普勒相对论切向速度 + 多普勒聚束 + 引力红移
    float betaMag = clamp(sqrt(0.5 * rs / max(r - rs, rs * 0.52)), 0.06, 0.56);
    vec3 tangDir = normalize(-sin(ang) * ringU + cos(ang) * ringV);
    float gDoppler = stDopplerFactor(tangDir * betaMag, -rayDir);
    float gGrav = stGravitationalRedshift(r, rs);
    float gTotal = clamp(gDoppler * gGrav, 0.24, 2.85);

    // 结合 Novikov-Thorne 物理色温与 Planck-CIE 黑体 LUT（内脊炽热蓝白金、外缘深橘绯红）
    float baseKelvin = mix(2000.0, 17800.0, stSafePow(ntTemp, 0.72));
    baseKelvin += hotKnots * 4200.0 * ntTemp + hawkingPulse * 6500.0;
    vec3 bbCol = stSampleBlackbodyLut(Sampler2, baseKelvin * gTotal);

    // 极高温迎面区自然叠加切伦科夫冰青特征，高能相变期（CaptureMeta.y）提亮为星白青蓝（杜绝粉紫漂染）
    float approachCyan = smoothstep(1.38, 2.25, gDoppler) * ntTemp * 0.36;
    vec3 phaseAccent = mix(vec3(0.18, 0.90, 1.00), vec3(0.56, 0.95, 1.00), stSaturate(CaptureMeta.y) * 0.45);
    bbCol = mix(bbCol, phaseAccent, approachCyan);

    // 5. 三轨光能解耦（介质密度随 fadeEnv 同步衰减，使光深 tau 与辐射度同比归零，杜绝退场暗灰遮罩与 fadeEnv² 骤暗）：
    //    - 主显示清晰辐射（outMainCol → outColor.rgb，不进泛光，保丝状磁结构与高对比层次）
    //    - 常规对称泛光（outSymEmit → outEmissive.rgb，聚焦炽热高能区驱动 6 级对称双频泛光）
    //    - 超额多普勒聚束标量（outDopplerExcess → outEmissive.a，驱动零显存独立 1.65× DOPPLER_SIGMA 单侧镜头眩光）
    float density = radialEnv * (0.20 + 1.38 * structure) * stSaturate(fadeEnv);
    float tau = density * stepWeight * (1.28 / max(baseR, 0.1));
    float dopplerPower = stSafePow(gTotal, 2.65);
    float rawRadiant = density * dopplerPower * (0.35 + 1.55 * filaments + 0.75 * hotKnots) * energy * (stepWeight / max(baseR, 0.1));

    outMainCol = bbCol * (rawRadiant * 0.78);
    float hotHighlight = smoothstep(0.28, 0.92, ntTemp * 0.55 + filaments * 0.45 + hotKnots * 0.35);
    outSymEmit = bbCol * (rawRadiant * (0.68 + 0.95 * hotHighlight));
    float excessBeam = max(gDoppler - 1.16, 0.0);
    outDopplerExcess = excessBeam * excessBeam * stLuma(outSymEmit) * (0.85 + 0.75 * ntTemp);
    outOpticalDepth = tau;
}

// 对穿越厚吸积盘包络的射线弦段 [pPrev, pCur] 执行 erf/erfInv 高斯垂向重要性采样积分（零横纹切片）
void integrateDiskSegment(
    vec3 pPrev,
    vec3 pCur,
    vec3 rayDir,
    vec3 ringU,
    vec3 ringV,
    vec3 ringNormal,
    float rs,
    float innerR,
    float outerR,
    float baseR,
    float energy,
    float fadeEnv,
    float hawkingPulse,
    float blueJitter,
    int maxSubSamples,
    inout vec3 accumMainCol,
    inout vec3 accumSymEmit,
    inout float accumDoppler,
    inout float diskTrans,
    inout float bestHitT,
    vec3 relCam,
    float sceneT
) {
    vec3 pMid = 0.5 * (pPrev + pCur);
    float rMid = length(pMid - ringNormal * dot(pMid, ringNormal));
    if (rMid <= innerR * 0.86 || rMid >= outerR * 1.05 || diskTrans <= 0.015) {
        return;
    }

    float H = evalDiskScaleHeight(clamp(rMid, innerR, outerR), innerR, outerR, baseR);
    float envH = H * 2.60;
    float z0 = dot(pPrev, ringNormal);
    float z1 = dot(pCur, ringNormal);

    // 若整段都在盘体上下包络之外且未跨越中平面，立即跳过
    if ((z0 > envH && z1 > envH) || (z0 < -envH && z1 < -envH)) {
        return;
    }

    // 精确裁出落入 [-envH, +envH] 的参数子区间 [sA, sB] ⊂ [0, 1]
    float sA = 0.0;
    float sB = 1.0;
    float dz = z1 - z0;
    if (abs(dz) > 1.0e-5) {
        float tLo = (-envH - z0) / dz;
        float tHi = ( envH - z0) / dz;
        sA = max(0.0, min(tLo, tHi));
        sB = min(1.0, max(tLo, tHi));
        if (sB <= sA + 1.0e-4) {
            return;
        }
    }

    vec3 pA = mix(pPrev, pCur, sA);
    vec3 pB = mix(pPrev, pCur, sB);
    float hitDistA = length(pA - relCam);
    if (hitDistA >= sceneT) {
        return;
    }
    float hitDistB = length(pB - relCam);
    if (hitDistB > sceneT) {
        float clipFrac = stSaturate((sceneT - hitDistA) / max(hitDistB - hitDistA, 1.0e-4));
        pB = mix(pA, pB, clipFrac);
    }

    float segLen = length(pB - pA);
    if (segLen <= 1.0e-4) {
        return;
    }

    float zA = dot(pA, ringNormal);
    float zB = dot(pB, ringNormal);
    float dzSeg = zB - zA;
    float invSqrt2H = 0.70710678 / max(H, 1.0e-4);
    float vA = zA * invSqrt2H;
    float vB = zB * invSqrt2H;

    // 按穿段垂直跨度分配子样本数（1..12），匹配 BALANCED/CINEMATIC/ULTIMATE 的 10/16/24 子样预算
    float spanH = abs(dzSeg) / max(H, 1.0e-4);
    int subN = clamp(int(ceil(spanH * 1.45 + segLen / max(H * 2.2, 0.08))), 1, clamp(maxSubSamples / 2, 2, 12));
    bool useErfImportance = abs(dzSeg) > H * 0.06;

    float cA = useErfImportance ? stErf(vA) : 0.0;
    float cB = useErfImportance ? stErf(vB) : 0.0;
    float invSub = 1.0 / float(subN);
    // erf/erfInv 高斯垂向重要性采样解析雅可比常数：
    //   int exp(-v²) ds = (segLen / |dzSeg|) * sqrt(2)*H * (sqrt(pi)/2) * |cB - cA| * E[f(z_q)]
    //   其中 exp(v_q²) 与高斯密度 exp(-v_q²) 精确抵消，彻底零溢出、零切片！
    float erfWeightConst = useErfImportance
        ? (abs(cB - cA) * 0.5 * 1.253314137 * (1.41421356 * H) * (segLen / max(abs(dzSeg), 1.0e-4)) * invSub)
        : 0.0;

    for (int q = 0; q < 12; q++) {
        if (q >= subN || diskTrans <= 0.015) {
            break;
        }
        float uq = (float(q) + fract(blueJitter + float(q) * 0.61803399)) * invSub;
        float tPos;
        float sampleWeight;

        if (useErfImportance) {
            // 混合 80% erfInv 垂向高斯重要性采样 + 20% 均匀兜底
            float cq = mix(cA, cB, uq);
            float vq = stErfInv(cq);
            float zq = vq * (1.41421356 * H);
            tPos = stSaturate((zq - zA) / dzSeg);
            sampleWeight = erfWeightConst;
        } else {
            tPos = uq;
            float zq = mix(zA, zB, tPos);
            float vq = zq * invSqrt2H;
            sampleWeight = exp(-vq * vq) * segLen * invSub;
        }

        vec3 pq = mix(pA, pB, tPos);
        vec3 mainCol;
        vec3 symEmit;
        float dopplerEx;
        float tau;
        evalDiskPoint(
            pq, rayDir, ringU, ringV, ringNormal,
            rs, innerR, outerR, baseR, energy, fadeEnv, hawkingPulse, sampleWeight,
            mainCol, symEmit, dopplerEx, tau
        );
        if (tau > 1.0e-5) {
            float absorb = 1.0 - exp(-tau * 1.35);
            accumMainCol += mainCol * diskTrans;
            accumSymEmit += symEmit * diskTrans;
            accumDoppler += dopplerEx * diskTrans;
            diskTrans *= (1.0 - absorb * 0.88);
            bestHitT = min(bestHitT, length(pq - relCam));
        }
    }
}

// 螺旋磁场双极相对论喷流（沿 ±ringNormal，融合 64³ Curl-3D 噪声 + 迎面切伦科夫蓝移）
void evalBipolarJet(
    vec3 rayOrigin,
    vec3 rayDir,
    vec3 center,
    vec3 axis,
    vec3 ringU,
    vec3 ringV,
    float baseR,
    float jetStrength,
    float energy,
    float sceneT,
    float blueJitter,
    inout vec3 outJetEmit,
    inout float outJetDoppler
) {
    if (jetStrength <= 0.01 || energy <= 0.001) {
        return;
    }
    float jetLen = baseR * 5.8;
    float jetMaxR = baseR * 1.15;
    vec2 boundHit = stIntersectSphere(rayOrigin, rayDir, center, jetLen);
    if (boundHit.y <= 0.0 || boundHit.x >= sceneT) {
        return;
    }
    float t0 = max(0.0, boundHit.x);
    float t1 = min(boundHit.y, sceneT);
    if (t1 <= t0 + 0.05) {
        return;
    }

    const int JSTEPS = 10;
    float dt = (t1 - t0) / float(JSTEPS);
    float t = t0 + dt * blueJitter;
    for (int i = 0; i < JSTEPS; i++) {
        vec3 p = (rayOrigin + rayDir * t) - center;
        float h = dot(p, axis);
        float ah = abs(h);
        if (ah > baseR * 0.55 && ah < jetLen) {
            vec3 radial = p - axis * h;
            float r = length(radial);
            float hNorm = stSaturate((ah - baseR * 0.55) / max(jetLen - baseR * 0.55, 0.1));
            float coneR = mix(baseR * 0.14, jetMaxR * 0.52, stSafePow(hNorm, 0.82));
            if (r < coneR * 2.2) {
                float ang = stSafeAtan(dot(radial, ringV), dot(radial, ringU));
                float poleSign = (h >= 0.0) ? 1.0 : -1.0;
                // 螺旋磁力线双股缠绕
                float helixPhase = ang * 2.0 - poleSign * ah * (2.4 / max(baseR, 0.1)) + StTime * 4.2;
                float helixStrand = 0.45 + 0.55 * stSafePow(0.5 + 0.5 * cos(helixPhase), 2.0);

                vec3 nPos = vec3(p.x, p.y, p.z) / max(baseR * 2.2, 0.2) - axis * (poleSign * StTime * 0.55);
                vec4 n3 = texture(Noise3D, nPos);
                float coreProf = exp(-(r * r) / max(coneR * coneR * 0.55, 1.0e-4));
                float longEnv = smoothstep(0.0, 0.16, hNorm) * stSafePow(1.0 - hNorm, 1.65);

                // 朝向观测者的一侧喷流整体多普勒聚束蓝移至切伦科夫冰青白热，背离侧沉入纯正极夜深靛蓝
                vec3 jetDir = axis * poleSign;
                float gJet = stDopplerFactor(jetDir * 0.48, -rayDir);
                float jPhase = stSaturate(CaptureMeta.y);
                vec3 jetFar = mix(vec3(0.10, 0.24, 0.94), vec3(0.22, 0.36, 0.98), jPhase * 0.48);
                vec3 jetNear = mix(vec3(0.12, 0.92, 1.00), vec3(0.46, 0.95, 1.00), jPhase * 0.38);
                vec3 jetCol = mix(jetFar, jetNear, stSaturate((gJet - 0.65) * 0.95));
                jetCol = mix(jetCol, vec3(0.96, 0.99, 1.00), coreProf * 0.42);

                float dens = coreProf * longEnv * helixStrand * (0.40 + 0.60 * n3.a) * (dt / max(baseR, 0.1));
                vec3 contrib = jetCol * (dens * energy * jetStrength * stSafePow(gJet, 1.65) * 1.15);
                outJetEmit += contrib;
                outJetDoppler += max(gJet - 1.15, 0.0) * stLuma(contrib) * 0.45;
            }
        }
        t += dt;
    }
}

// 由深度缓冲精确还原相对 frame.camera 的三维世界相对坐标（保留 InvView 平移，在 View Bobbing 下与 BobOffset 严格同系）
vec3 reconstructSceneWorldRel(float depth, vec2 uv) {
    vec4 v = InvProj * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    float denom = abs(v.w) < 1.0e-5 ? (v.w < 0.0 ? -1.0e-5 : 1.0e-5) : v.w;
    vec3 vp = v.xyz / denom;
    return (InvView * vec4(vp, 1.0)).xyz;
}

// 投影相对相机 3D 点到屏幕 UV + 到真实光心 rayOrigin 的线性距离
bool projectToScreen(vec3 relPos, vec3 rayOrigin, out vec2 outUv, out float outDist) {
    vec4 clip = ViewProj * vec4(relPos, 1.0);
    if (clip.w <= 0.12) {
        outUv = vec2(-1.0);
        outDist = 1.0e6;
        return false;
    }
    outUv = (clip.xy / clip.w) * 0.5 + 0.5;
    outDist = length(relPos - rayOrigin);
    return outUv.x >= 0.002 && outUv.x <= 0.998 && outUv.y >= 0.002 && outUv.y <= 0.998;
}

// Tier 1: 实时活屏 SSR（12 步二次直尾 + 深度符号翻转 + 厚度护卫 + 6 步二分求精）
bool traceLiveScreenSsr(
    vec3 startRel,
    vec3 dir,
    vec3 rayOrigin,
    float maxTraceDist,
    float protectNearDist,
    out vec3 outColorLin,
    out vec2 outHitUv
) {
    outColorLin = vec3(0.0);
    outHitUv = texCoord;

    const int SSR_STEPS = 12;
    float tPrev = 0.0;
    float prevDiff = -1.0;
    bool hasPrev = false;

    for (int i = 1; i <= SSR_STEPS; i++) {
        float frac = float(i) / float(SSR_STEPS);
        float tCur = maxTraceDist * frac * frac;
        vec3 pCur = startRel + dir * tCur;
        vec2 uv;
        float rayDist;
        if (!projectToScreen(pCur, rayOrigin, uv, rayDist)) {
            hasPrev = false;
            tPrev = tCur;
            continue;
        }
        float dSample = texture(Sampler1, uv).r;
        float sceneD = (dSample >= 0.9999) ? 1.0e6 : length(reconstructSceneWorldRel(dSample, uv) - rayOrigin);
        float diff = rayDist - sceneD;

        if (dSample < 0.9999 && sceneD > protectNearDist && hasPrev && prevDiff <= 0.0 && diff > 0.0) {
            float stepLen = max(tCur - tPrev, 0.5);
            // 厚度护卫：避免细柱/悬空块背面被误认为实心厚墙
            if (diff < max(3.2, stepLen * 1.55)) {
                float lo = tPrev;
                float hi = tCur;
                vec2 bestUv = uv;
                for (int b = 0; b < 6; b++) {
                    float mid = 0.5 * (lo + hi);
                    vec3 pm = startRel + dir * mid;
                    vec2 mUv;
                    float mDist;
                    if (projectToScreen(pm, rayOrigin, mUv, mDist)) {
                        float mDepth = texture(Sampler1, mUv).r;
                        float mScene = (mDepth >= 0.9999) ? 1.0e6 : length(reconstructSceneWorldRel(mDepth, mUv) - rayOrigin);
                        if (mDepth < 0.9999 && mDist > mScene) {
                            hi = mid;
                            bestUv = mUv;
                        } else {
                            lo = mid;
                        }
                    } else {
                        lo = mid;
                    }
                }
                outHitUv = bestUv;
                outColorLin = max(stSanitize(texture(Sampler0, bestUv).rgb), vec3(0.0));
                return true;
            }
        }
        prevDiff = diff;
        hasPrev = true;
        tPrev = tCur;
    }
    return false;
}

// Tier 2: 3×2 世界捕获图集追踪（10 步 + 6 步二分 + 捕获命中点回投当前 ViewProj 升级高清实时 SceneColor）
bool traceWorldCaptureAtlas(
    vec3 startRel,
    vec3 dir,
    vec3 rayOrigin,
    out vec3 outColorLin,
    out float outEdgeFade
) {
    outColorLin = vec3(0.0);
    outEdgeFade = 0.0;
    if (CaptureMeta.z < 0.5 || CaptureCenter.w < 4.0) {
        return false;
    }

    float capRadius = CaptureCenter.w;
    float faceSize = CaptureMeta.x;
    vec3 capOrigin = CaptureCenter.xyz;

    // 射线起点转换到捕获中心坐标系，求与捕获球出口交点
    vec3 oCap = startRel - capOrigin;
    vec2 capSphere = stIntersectSphere(oCap, dir, vec3(0.0), capRadius);
    if (capSphere.y <= 0.05) {
        return false;
    }
    float tStart = max(0.0, capSphere.x);
    float tEnd = capSphere.y;
    if (tEnd <= tStart + 0.05) {
        return false;
    }

    const int CAP_STEPS = 14;
    float rStart = length(oCap + dir * tStart);
    float prevDiff = -60000.0;
    vec4 s0 = vec4(0.0, 0.0, 0.0, 60000.0);
    if (rStart >= 0.25) {
        s0 = stSampleCaptureAtlas(WorldCaptureTex, (oCap + dir * tStart) / rStart, faceSize);
        if (s0.a < 55000.0) {
            prevDiff = rStart - s0.a;
        }
    }

    float tPrev = tStart;
    bool hit = false;
    float hitLo = tStart;
    float hitHi = tEnd;
    vec4 hitSample = vec4(0.0);

    // 起点贴近表面（轻微渗入 <= 2.5m）直接锁定；若已深处障碍物背后阴影锥（prevDiff > 2.5）则不误判穿越
    if (prevDiff > 0.0 && prevDiff <= 2.5) {
        hit = true;
        hitLo = tStart;
        hitHi = tStart;
        hitSample = s0;
    }

    for (int i = 1; i <= CAP_STEPS && !hit; i++) {
        float frac = float(i) / float(CAP_STEPS);
        float tCur = mix(tStart, tEnd, frac * frac);
        float stepLen = max(tCur - tPrev, 0.05);
        vec3 pCap = oCap + dir * tCur;
        float rCap = length(pCap);
        if (rCap < 0.25) {
            tPrev = tCur;
            prevDiff = -60000.0;
            continue;
        }
        vec4 s = stSampleCaptureAtlas(WorldCaptureTex, pCap / rCap, faceSize);
        float curDiff = (s.a < 55000.0) ? (rCap - s.a) : -60000.0;
        float thickTol = max(4.0, min(18.0, stepLen * 1.65));
        // 穿越守卫 + 厚度上限：防止光线掠过柱体/树木后方进入背侧无穷投影阴影锥时被假命中截断
        if (prevDiff <= 0.0 && curDiff > 0.0 && curDiff <= thickTol) {
            hit = true;
            hitLo = tPrev;
            hitHi = tCur;
            hitSample = s;
            break;
        }
        tPrev = tCur;
        prevDiff = curDiff;
    }

    if (!hit) {
        return false;
    }

    // 6 步二分精确锁定捕获图集三维命中点
    if (hitHi > hitLo + 1.0e-3) {
        for (int b = 0; b < 6; b++) {
            float mid = 0.5 * (hitLo + hitHi);
            vec3 pm = oCap + dir * mid;
            float rm = length(pm);
            if (rm > 0.2) {
                vec4 sm = stSampleCaptureAtlas(WorldCaptureTex, pm / rm, faceSize);
                if (sm.a < 55000.0 && rm >= sm.a) {
                    hitHi = mid;
                    hitSample = sm;
                } else {
                    hitLo = mid;
                }
            } else {
                hitLo = mid;
            }
        }
    }

    vec3 hitPosCap = oCap + dir * hitHi;
    float hitDistCap = length(hitPosCap);
    // 二分残差复核：拒绝跨轮廓进入孤立物体背侧阴影锥导致的深度断裂假命中
    if (hitSample.a >= 55000.0 || abs(hitDistCap - hitSample.a) > 3.2) {
        return false;
    }
    vec3 hitPosRel = capOrigin + hitPosCap;

    // 捕获命中点回投当前帧 ViewProj：若正好落在实时屏可见区且深度一致，立即升级采样全分辨率高清 SceneColor！
    vec3 resolvedCol = max(hitSample.rgb, vec3(0.0));
    vec2 projUv;
    float projDist;
    if (projectToScreen(hitPosRel, rayOrigin, projUv, projDist)) {
        if (projUv.x >= 0.006 && projUv.x <= 0.994 && projUv.y >= 0.006 && projUv.y <= 0.994) {
            float liveDepth = texture(Sampler1, projUv).r;
            if (liveDepth < 0.9999) {
                float liveDist = length(reconstructSceneWorldRel(liveDepth, projUv) - rayOrigin);
                float tol = max(1.5, 0.025 * projDist);
                if (abs(projDist - liveDist) < tol) {
                    vec3 liveCol = max(stSanitize(texture(Sampler0, projUv).rgb), vec3(0.0));
                    // 靠近屏幕边缘平滑混合升级，避免硬边跳变
                    float edgeGuard = smoothstep(0.006, 0.04, min(min(projUv.x, 1.0 - projUv.x), min(projUv.y, 1.0 - projUv.y)));
                    resolvedCol = mix(resolvedCol, liveCol, edgeGuard);
                }
            }
        }
    }

    outColorLin = resolvedCol;
    outEdgeFade = 1.0 - smoothstep(capRadius * 0.78, capRadius * 0.99, hitDistCap);
    return outEdgeFade > 0.01;
}

void main() {
    // ── 严格在所有动态分支之前求取屏幕导数，100% 遵守 GLSL 150 无 UB 红线 ──
    vec3 center = BhSphere.xyz;
    vec3 rayOrigin = (BobOffset.w > 0.5) ? BobOffset.xyz : vec3(0.0);
    // 由完整 InvProj/InvView 远平面点减真实光心 BobOffset 构造射线，无论 View Bobbing 施加在 View 还是 Proj 均零抖动
    vec3 farWorldRel = reconstructSceneWorldRel(1.0, texCoord);
    vec3 rdRaw = normalize(farWorldRel - rayOrigin);
    vec3 relCamRaw = rayOrigin - center;

    float rawImpactB = length(cross(relCamRaw, rdRaw));
    float dbPixel = max(fwidth(rawImpactB), 1.0e-4);
    float basePixAng = clamp(max(length(dFdx(rdRaw)), length(dFdy(rdRaw))), 0.0005, 0.04);

    float fadeEnv = stSaturate(BhParams.y);
    float R = max(BhSphere.w, 0.05);
    float energy = max(BhParams.x, 0.0);
    float jetStrength = max(BhParams.z, 0.0);
    float hawkingPulse = stSaturate(BhParams.w);

    float sceneDepth = texture(Sampler1, texCoord).r;
    float sceneT = (sceneDepth >= 0.9999) ? 1.0e6 : length(reconstructSceneWorldRel(sceneDepth, texCoord) - rayOrigin);

    // 物理比例：rs = 0.285*R -> b_c ≈ 0.740*R, ISCO = 3*rs ≈ 0.855*R, 外吸积盘 = 3.05*R, 透镜球 = 5.20*R (≈ 18.2*rs)
    float rs = R * 0.285;
    float innerR = rs * 3.0;
    float outerR = R * 3.05;
    float lensR = R * 5.20;
    float camDistCenter = length(relCamRaw);
    float lensGain = max(BhAxis.w, 0.5);

    vec4 bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x);

    vec3 ringNormal = normalize(length(BhAxis.xyz) > 1.0e-4 ? BhAxis.xyz : vec3(0.22, 0.94, 0.25));
    vec3 ringU;
    vec3 ringV;
    stSafeOrthoBasis(ringNormal, ringU, ringV);

    // 初始化最终输出变量（保证 exitDir 在一致流中可求屏幕导数）
    vec3 exitDir = rdRaw;
    vec3 escPosRel = rayOrigin;
    bool activePixel = (fadeEnv > 0.001 && R > 0.06);
    bool captured = false;
    bool hitForegroundTerrain = false;
    bool enteredLens = false;
    bool worldInsideHit = false;
    vec3 worldInsideCol = vec3(0.0);

    vec3 diskMainCol = vec3(0.0);
    vec3 diskSymEmit = vec3(0.0);
    float diskDoppler = 0.0;
    float diskTrans = 1.0;
    float bestHitT = 1.0e6;
    float minRadiusVisited = 1.0e6;
    float totalPhiTurned = 0.0;
    float impactB = rawImpactB;
    float insideLensBlend = 0.0;
    float observerDopplerG = 1.0;

    if (activePixel) {
        vec2 lensHit = stIntersectSphere(rayOrigin, rdRaw, center, lensR);
        if (lensHit.y > 0.0 && lensHit.x < sceneT) {
            enteredLens = true;

            // 1. 玩家抵近透镜球内部时：叠加相对论光行差 + staticToCoord 静观者标架（含 g_rr = (1 - rs/r)^-1）
            vec3 rayStart = relCamRaw;
            vec3 rayDir = rdRaw;
            float r0 = length(rayStart);

            if (r0 < lensR) {
                insideLensBlend = smoothstep(lensR, rs * 1.85, r0);
                vec3 radialUnit = rayStart / max(r0, 1.0e-4);
                vec3 coordDir = stStaticToCoordDir(rayDir, radialUnit, r0, rs);
                // 静观者标架平滑切入，杜绝穿越透镜球界面瞬间的画面硬跳
                rayDir = normalize(mix(rayDir, coordDir, insideLensBlend * 0.85));

                if (CamVel.w > 0.002 && dot(CamVel.xyz, CamVel.xyz) > 0.01) {
                    // effBeta 随 insideLensBlend 从 0 平滑切入，彻底消除透镜球边界跳变
                    float effBeta = CamVel.w * insideLensBlend;
                    if (effBeta > 0.001) {
                        vec3 camVelDir = normalize(CamVel.xyz);
                        rayDir = stAberrationDir(rayDir, camVelDir, effBeta);
                        // 前冲接近发光体应触发蓝移 (g > 1)，且无分母奇点
                        float obsGamma = inversesqrt(max(1.0 - effBeta * effBeta, 0.05));
                        observerDopplerG = clamp(obsGamma * (1.0 + effBeta * dot(camVelDir, rdRaw)), 0.35, 2.5);
                    }
                }
            } else if (lensHit.x > 0.0) {
                // 2. 透镜球外：有限段解析预偏折，零步进将射线无缝送入透镜球表面
                vec3 entryRel = (rayOrigin + rdRaw * lensHit.x) - center;
                rayDir = stFiniteSegmentDeflect(rayStart, rdRaw, rs, r0, lensR, false);
                rayStart = entryRel;
            }

            // 3. 球内 2D 共面轨道平面精确 Binet RK4（64 / 96 / 128 步自适应加密）
            StBinetOrbit orb = stInitBinetOrbit(rayStart, rayDir, rs);
            impactB = orb.b;
            captured = !orb.valid;

            int cfgSteps = clamp(int(FrameMeta.y + 0.5), 48, 128);
            int diskSubBudget = clamp(int(FrameMeta.w + 0.5), 8, 24);
            float baseDphi = (cfgSteps >= 120) ? 0.056 : ((cfgSteps >= 90) ? 0.072 : 0.095);

            float u = orb.u;
            float du = orb.du;
            float phi = orb.phi;
            float uHorizon = 1.0 / max(rs * 1.02, 1.0e-4);
            float uEscape = 1.0 / max(lensR * 1.03, 0.5);

            if (captured) {
                // 极小冲击参数（b≈0 或直指黑洞核心）同样必须完成前景地形遮挡检查与前景吸积盘积分
                float rPlunge0 = length(rayStart);
                if (rPlunge0 > rs * 1.001) {
                    vec3 radialUnit = rayStart / max(rPlunge0, 1.0e-4);
                    vec3 capPos = radialUnit * (rs * 1.02);
                    float capDist = length(capPos - relCamRaw);
                    if (sceneDepth < 0.9999 && capDist >= sceneT) {
                        vec3 fgEnd = rayOrigin + rdRaw * sceneT - center;
                        integrateDiskSegment(
                            rayStart, fgEnd, rayDir, ringU, ringV, ringNormal,
                            rs, innerR, outerR, R, energy, fadeEnv, hawkingPulse, bn.g, diskSubBudget,
                            diskMainCol, diskSymEmit, diskDoppler, diskTrans, bestHitT, relCamRaw, sceneT
                        );
                        hitForegroundTerrain = true;
                        captured = false;
                    } else {
                        integrateDiskSegment(
                            rayStart, capPos, rayDir, ringU, ringV, ringNormal,
                            rs, innerR, outerR, R, energy, fadeEnv, hawkingPulse, bn.g, diskSubBudget,
                            diskMainCol, diskSymEmit, diskDoppler, diskTrans, bestHitT, relCamRaw, sceneT
                        );
                        bestHitT = min(bestHitT, max(0.20, capDist));
                    }
                } else {
                    bestHitT = min(bestHitT, 0.20);
                }
            } else {
                vec3 pPrev = stBinetPos(orb, max(u, 1.0e-5), phi);
                minRadiusVisited = min(minRadiusVisited, length(pPrev));
                float firstJitter = 0.86 + 0.28 * bn.r;

                bool trackInsideCap = (CaptureMeta.z > 0.5 && CaptureCenter.w >= 4.0);
                vec3 capCheckPrev = pPrev + center - CaptureCenter.xyz;
                float rCapCheckPrev = length(capCheckPrev);
                float diffCapPrev = -60000.0;
                if (trackInsideCap && rCapCheckPrev > 0.25 && rCapCheckPrev < CaptureCenter.w) {
                    vec4 sCap0 = stSampleCaptureAtlas(WorldCaptureTex, capCheckPrev / rCapCheckPrev, CaptureMeta.x);
                    if (sCap0.a < 55000.0) {
                        diffCapPrev = rCapCheckPrev - sCap0.a;
                    }
                }

                int stepsDone = 0;
                bool escapedOrTerminated = false;

                for (int step = 0; step < 128; step++) {
                    if (step >= cfgSteps) {
                        break;
                    }
                    stepsDone++;
                    // 按 |du| 限幅极角步长 dphi，消除小 b 近径向直落首步跨越十余格及步进洞穿吸积盘问题
                    float duLimit = (0.32 * max(u, 1.0 / max(lensR, 1.0)) + 0.04 / max(rs, 0.05)) / max(abs(du), 1.0e-4);
                    float dphi = min(stBinetAdaptiveDphi(u, rs, baseDphi), max(0.012, duLimit)) * (step == 0 ? firstJitter : 1.0);
                    float uPrev = u;
                    float duPrev = du;
                    float phiPrev = phi;

                    stBinetStep(u, du, rs, dphi);
                    phi += dphi;
                    totalPhiTurned = phi;

                    if (u >= uHorizon) {
                        captured = true;
                        vec3 capPos = stBinetPos(orb, uHorizon, phi);
                        float capDist = length(capPos - relCamRaw);
                        vec3 capSegDir = stBinetDir(orb, max(0.5 * (uPrev + uHorizon), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                        integrateDiskSegment(
                            pPrev, capPos, capSegDir, ringU, ringV, ringNormal,
                            rs, innerR, outerR, R, energy, fadeEnv, hawkingPulse, bn.g, diskSubBudget,
                            diskMainCol, diskSymEmit, diskDoppler, diskTrans, bestHitT, relCamRaw, sceneT
                        );
                        if (sceneDepth < 0.9999 && capDist >= sceneT) {
                            hitForegroundTerrain = true;
                            captured = false;
                        } else {
                            bestHitT = min(bestHitT, max(0.20, capDist));
                        }
                        escapedOrTerminated = true;
                        break;
                    }

                    vec3 pCur = stBinetPos(orb, max(u, 1.0e-5), phi);
                    float rCur = length(pCur);
                    minRadiusVisited = min(minRadiusVisited, rCur);

                    if (sceneDepth < 0.9999) {
                        float camD = length(pCur - relCamRaw);
                        if (camD >= sceneT) {
                            // 抵达前景实体前，仍对穿过的那小段吸积盘积分，让薄盘真实包裹到地形表面
                            vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                            integrateDiskSegment(
                                pPrev, pCur, segDir, ringU, ringV, ringNormal,
                                rs, innerR, outerR, R, energy, fadeEnv, hawkingPulse, bn.g, diskSubBudget,
                                diskMainCol, diskSymEmit, diskDoppler, diskTrans, bestHitT, relCamRaw, sceneT
                            );
                            hitForegroundTerrain = true;
                            escapedOrTerminated = true;
                            break;
                        }
                    }

                    vec3 segDir = stBinetDir(orb, max(0.5 * (uPrev + u), 1.0e-5), 0.5 * (duPrev + du), 0.5 * (phiPrev + phi));
                    integrateDiskSegment(
                        pPrev, pCur, segDir, ringU, ringV, ringNormal,
                        rs, innerR, outerR, R, energy, fadeEnv, hawkingPulse, bn.g, diskSubBudget,
                        diskMainCol, diskSymEmit, diskDoppler, diskTrans, bestHitT, relCamRaw, sceneT
                    );

                    // 透镜球内部弯曲轨迹世界捕获检查点（每 6 步采样一次 WorldCaptureTex，弯曲命中近景建筑/柱体同样真实折射）
                    if (trackInsideCap && (step % 6 == 5)) {
                        vec3 capCheckCur = pCur + center - CaptureCenter.xyz;
                        float rCapCur = length(capCheckCur);
                        if (rCapCur > 0.25 && rCapCur < CaptureCenter.w) {
                            vec4 cs = stSampleCaptureAtlas(WorldCaptureTex, capCheckCur / rCapCur, CaptureMeta.x);
                            float cDiff = (cs.a < 55000.0) ? (rCapCur - cs.a) : -60000.0;
                            float chordLen = max(length(capCheckCur - capCheckPrev), 0.1);
                            float thickTol = max(4.0, min(18.0, chordLen * 1.65));
                            if (diffCapPrev <= 0.0 && cDiff > 0.0 && cDiff <= thickTol) {
                                float loT = 0.0;
                                float hiT = 1.0;
                                vec4 hitSm = cs;
                                for (int b = 0; b < 4; b++) {
                                    float midT = 0.5 * (loT + hiT);
                                    vec3 pm = mix(capCheckPrev, capCheckCur, midT);
                                    float rm = length(pm);
                                    if (rm > 0.2) {
                                        vec4 sm = stSampleCaptureAtlas(WorldCaptureTex, pm / rm, CaptureMeta.x);
                                        if (sm.a < 55000.0 && rm >= sm.a) {
                                            hiT = midT;
                                            hitSm = sm;
                                        } else {
                                            loT = midT;
                                        }
                                    } else {
                                        loT = midT;
                                    }
                                }
                                vec3 hitPosCap = mix(capCheckPrev, capCheckCur, hiT);
                                float hitRm = length(hitPosCap);
                                if (hitSm.a < 55000.0 && abs(hitRm - hitSm.a) <= 3.5) {
                                    vec3 hitPosRel = CaptureCenter.xyz + hitPosCap;
                                    vec3 resolvedCol = max(hitSm.rgb, vec3(0.0));
                                    vec2 projUv;
                                    float projDist;
                                    if (projectToScreen(hitPosRel, rayOrigin, projUv, projDist)) {
                                        if (projUv.x >= 0.006 && projUv.x <= 0.994 && projUv.y >= 0.006 && projUv.y <= 0.994) {
                                            float liveDepth = texture(Sampler1, projUv).r;
                                            if (liveDepth < 0.9999) {
                                                float liveDist = length(reconstructSceneWorldRel(liveDepth, projUv) - rayOrigin);
                                                float tol = max(1.5, 0.025 * projDist);
                                                if (abs(projDist - liveDist) < tol) {
                                                    vec3 liveCol = max(stSanitize(texture(Sampler0, projUv).rgb), vec3(0.0));
                                                    float edgeGuard = smoothstep(0.006, 0.04, min(min(projUv.x, 1.0 - projUv.x), min(projUv.y, 1.0 - projUv.y)));
                                                    resolvedCol = mix(resolvedCol, liveCol, edgeGuard);
                                                }
                                            }
                                        }
                                    }
                                    worldInsideHit = true;
                                    worldInsideCol = resolvedCol;
                                    escPosRel = hitPosRel;
                                    escapedOrTerminated = true;
                                    break;
                                }
                            }
                            capCheckPrev = capCheckCur;
                            diffCapPrev = cDiff;
                        }
                    }

                    pPrev = pCur;
                    if (u <= uEscape && du < 0.0) {
                        escapedOrTerminated = true;
                        break;
                    }
                    if (phi > ST_TAU * 2.4) {
                        captured = true;
                        bestHitT = min(bestHitT, max(0.25, camDistCenter - rs * 1.15));
                        escapedOrTerminated = true;
                        break;
                    }
                }

                // 步数耗尽仍在光子球内侧且继续向视界坠落时安全封闭为视界捕获，消除 BALANCED 64 步外圈伪洞
                if (!escapedOrTerminated && stepsDone >= cfgSteps && u > 1.0 / max(rs * 2.2, 1.0e-4) && du > 0.0) {
                    captured = true;
                    bestHitT = min(bestHitT, max(0.25, camDistCenter - rs * 1.15));
                }

                if (!captured && !hitForegroundTerrain && !worldInsideHit) {
                    vec3 escRelCenter = stBinetPos(orb, max(u, 1.0e-5), phi);
                    vec3 rawExit = stBinetDir(orb, max(u, 1.0e-5), du, phi);
                    // 4. 离开透镜球：有限段解析尾偏折
                    exitDir = stFiniteSegmentDeflect(escRelCenter, rawExit, rs, 1.0e5, max(length(escRelCenter), lensR), true);
                    escPosRel = center + escRelCenter;
                }
            }
        }
    }

    // ── 一致控制流下求取弯曲出射方向的屏幕角足迹，驱动透镜星场星弧展宽守恒（零 GLSL UB） ──
    float lensedPixA = clamp(max(length(dFdx(exitDir)), length(dFdy(exitDir))), basePixAng, 0.14);

    if (!activePixel || (!enteredLens && insideLensBlend <= 0.001)) {
        outColor = vec4(0.0);
        outAux = vec4(1.0e6, 1.0, 0.0, 0.0);
        outEmissive = vec4(0.0);
        return;
    }

    // 5. fwidth(b) 通量守恒光子环（含近光子球滞留门控 + 多普勒非对称调制）
    vec3 photonRingEmit = vec3(0.0);
    float photonRingDoppler = 0.0;
    if (!hitForegroundTerrain && energy > 0.001) {
        float dwellGate = smoothstep(2.45 * rs, 1.58 * rs, minRadiusVisited) + smoothstep(1.35, 2.65, totalPhiTurned) * 0.65;
        // 严格与吸积盘右手开普勒自旋方向一致：dot(ringNormal × rOffset, toObserver) = dot(rOffset, ringNormal × toCenter)
        vec3 toCenter = center - rayOrigin;
        vec3 rOffset = rdRaw * dot(toCenter, rdRaw) - toCenter;
        vec3 sideVec = normalize(cross(ringNormal, normalize(toCenter + vec3(1.0e-4))));
        float asymSign = dot(normalize(rOffset + vec3(1.0e-4)), sideVec);
        float dopplerAsym = mix(0.62, 1.72, stSaturate(0.5 + 0.5 * asymSign));

        float prGlow = stPhotonRingFluxConserved(impactB, dbPixel, rs, dwellGate, dopplerAsym);
        if (prGlow > 0.002) {
            vec3 bbRing = stSampleBlackbodyLut(Sampler2, mix(11500.0, 24000.0, stSaturate(0.5 + 0.5 * asymSign)));
            vec3 irid = stThinFilmIridescence(stSaturate(abs(impactB - 2.598076 * rs) / max(rs * 0.25, 0.04)), 490.0 + 110.0 * sin(StTime * 1.4));
            photonRingEmit = mix(bbRing, irid, 0.24) * (prGlow * energy * (3.2 + hawkingPulse * 2.2) * fadeEnv);
            photonRingDoppler = max(dopplerAsym - 1.05, 0.0) * prGlow * energy * 0.55 * fadeEnv;
            if (prGlow > 0.08) {
                bestHitT = min(bestHitT, max(0.25, camDistCenter - rs * 1.8));
            }
        }
    }

    // 6. 螺旋磁场双极相对论喷流
    vec3 jetEmit = vec3(0.0);
    float jetDoppler = 0.0;
    if (jetStrength > 0.01) {
        evalBipolarJet(
            rayOrigin, rdRaw, center, ringNormal, ringU, ringV,
            R, jetStrength * fadeEnv, energy, sceneT, bn.b,
            jetEmit, jetDoppler
        );
    }

    // 7. 三级背景解析（视界暗核 / Tier 1 活屏 SSR / Tier 2 3×2 世界捕获+实时回投升级 / Tier 3 逃逸天空借景→st_astro深空）
    vec3 worldLayerRgb = vec3(0.0);
    float worldLayerAlpha = 0.0;
    float hitKind = 0.0;
    float detailMask = 0.0;

    float horizonFade = smoothstep(0.0, 0.30, fadeEnv);
    float lensFade = smoothstep(0.0, 0.40, fadeEnv);

    if (captured && !hitForegroundTerrain) {
        worldLayerRgb = vec3(0.0);
        worldLayerAlpha = horizonFade;
        hitKind = 0.25;
        bestHitT = min(bestHitT, max(0.20, camDistCenter - rs * 1.15));
    } else if (!hitForegroundTerrain && lensFade > 0.002) {
        vec3 baseDefl = exitDir - rdRaw;
        float deflMag = length(baseDefl);
        // 透镜球外缘柔和归零，彻底杜绝球壳边界线
        float envEdge = 1.0 - smoothstep(lensR * 0.62, lensR * 0.99, impactB);
        float effectiveDefl = deflMag * lensGain * max(envEdge, insideLensBlend);

        if (effectiveDefl > 0.0008 || insideLensBlend > 0.02 || worldInsideHit) {
            vec3 finalExit = normalize(rdRaw + baseDefl * (lensGain * mix(envEdge, 1.0, insideLensBlend)));
            float traceCap = max(CaptureCenter.w * 1.15, 96.0);
            float protectNear = max(0.25, camDistCenter - R * 1.25);

            vec3 bgLin = vec3(0.0);
            vec2 ssrUv = texCoord;
            bool hasTerrainSample = false;
            vec3 terrainSampleCol = vec3(0.0);
            float terrainSampleWeight = 0.0;

            // 光子球附近高倍率强偏折区（phi > 1.25 或抵近 2.45*rs）平滑退让近景地形采样，避免脚下树叶/方块以像素碎块贴在黑洞上缘
            float terrainLensKeep = 1.0 - max(
                smoothstep(1.25, 2.35, totalPhiTurned),
                1.0 - smoothstep(1.75 * rs, 2.45 * rs, minRadiusVisited)
            );

            if (worldInsideHit) {
                hasTerrainSample = true;
                terrainSampleCol = worldInsideCol;
                terrainSampleWeight = terrainLensKeep;
                hitKind = 0.75;
            }

            // Tier 1: 活屏 SSR
            if (!hasTerrainSample && terrainLensKeep > 0.01 && traceLiveScreenSsr(escPosRel, finalExit, rayOrigin, traceCap, protectNear, terrainSampleCol, ssrUv)) {
                hasTerrainSample = true;
                terrainSampleWeight = terrainLensKeep;
                hitKind = 0.50;
                // 仅在位移温和的 SSR 像素上启用高频细节回传，强畸变区保持纯净防重影
                float shiftLen = length(ssrUv - texCoord);
                detailMask = (1.0 - smoothstep(0.015, 0.08, shiftLen)) * 0.85 * terrainSampleWeight;
            }

            // Tier 2: 3×2 世界捕获图集 + 实时屏幕回投升级
            float capFade = 0.0;
            if (!hasTerrainSample && terrainLensKeep > 0.01 && traceWorldCaptureAtlas(escPosRel, finalExit, rayOrigin, terrainSampleCol, capFade)) {
                hasTerrainSample = true;
                terrainSampleWeight = capFade * terrainLensKeep;
                hitKind = 0.75;
            }

            // Tier 3: 逃逸天空实时借景（卷曲原版霞光/光影云海）→ 昼夜自适应天空基色 + st_astro 深空 + 展宽星弧
            if (!hasTerrainSample || terrainSampleWeight < 0.99) {
                vec3 skyLin = vec3(0.0);
                float liveSkyWeight = 0.0;
                vec2 skyUv;
                float skyDist;
                if (projectToScreen(rayOrigin + finalExit * 512.0, rayOrigin, skyUv, skyDist)) {
                    float sd = texture(Sampler1, skyUv).r;
                    if (sd >= 0.9999) {
                        vec3 borrowed = max(stSanitize(texture(Sampler0, skyUv).rgb), vec3(0.0));
                        float edgeFeather = smoothstep(0.005, 0.14, min(min(skyUv.x, 1.0 - skyUv.x), min(skyUv.y, 1.0 - skyUv.y)));
                        skyLin = borrowed;
                        liveSkyWeight = edgeFeather;
                    }
                }

                // 程序化深空（银河 + 多座旋涡星系 + 透镜角足迹展宽星场，与 Stage 2e 全天星海穹顶无缝对齐）
                float nightOv = stSaturate(CaptureMeta.w);
                float bhPhase = stSaturate(CaptureMeta.y);
                float dustTrans = 1.0;
                vec3 astro = stCosmicAtmosphereTwilight(finalExit, normalize(vec3(0.2, 0.9, -0.3))) * (0.72 + 0.22 * nightOv);
                astro += stMilkyWayTex(finalExit, StTime, Noise3D, dustTrans) * (1.15 + 0.35 * nightOv);
                astro += stSpiralGalaxy(finalExit, normalize(vec3(0.55, 0.35, -0.75)), vec3(0.0, 1.0, 0.0), 0.18, 5.2, vec3(0.95, 0.88, 0.78), vec3(0.18, 0.72, 1.00));
                if (nightOv > 0.01) {
                    vec3 galArmA = mix(vec3(0.14, 0.74, 1.00), vec3(0.32, 0.90, 1.00), bhPhase * 0.45);
                    vec3 galArmB = mix(vec3(0.16, 0.32, 0.96), vec3(0.28, 0.40, 0.98), bhPhase * 0.48);
                    astro += stSpiralGalaxy(finalExit, normalize(vec3(-0.68, 0.44, 0.58)), vec3(0.18, 0.95, -0.22), 0.14, 4.6, vec3(0.96, 0.92, 0.82), galArmA) * nightOv;
                    astro += stSpiralGalaxy(finalExit, normalize(vec3(0.24, 0.62, 0.75)), vec3(-0.28, 0.92, 0.25), 0.11, 5.8, vec3(0.92, 0.97, 1.00), galArmB) * (0.85 * nightOv);
                    // SA 夺夜期与全天星海穹顶统一深蓝冷青基色，杜绝屏幕内外边缘亮度断层
                    astro += mix(stPhaseNebulaCyan(bhPhase), stPhaseNebulaViolet(bhPhase), 0.52) * (0.045 * nightOv * (0.35 + 0.65 * dustTrans));
                }
                astro += stStarfieldLut(finalExit, StTime, lensedPixA, Sampler2) * (0.35 + 0.65 * dustTrans);

                // 白昼保底：捕获图集若命中原版亮天光，则平滑溶向原版线性天色；SA 夺夜（nightOv → 1）彻底压除蓝天渗边！
                vec3 envSky = astro;
                if (CaptureMeta.z > 0.5 && nightOv < 0.995) {
                    vec4 skyCap = stSampleCaptureAtlas(WorldCaptureTex, finalExit, CaptureMeta.x);
                    if (skyCap.a >= 55000.0) {
                        float dayFactor = smoothstep(0.015, 0.14, stLuma(skyCap.rgb)) * (1.0 - nightOv);
                        envSky = mix(astro, max(skyCap.rgb, vec3(0.0)), dayFactor);
                    }
                }

                bgLin = mix(envSky, skyLin, liveSkyWeight * (1.0 - insideLensBlend * 0.45));
                if (!hasTerrainSample || terrainSampleWeight <= 0.01) {
                    hitKind = 1.0;
                }
            }
            if (hasTerrainSample && terrainSampleWeight > 0.01) {
                bgLin = mix(bgLin, terrainSampleCol, terrainSampleWeight);
            }

            // 抵近球内叠加三波长多普勒谱移
            if (insideLensBlend > 0.01 && abs(observerDopplerG - 1.0) > 0.015) {
                bgLin = mix(bgLin, stDopplerSpectralShift3Band(bgLin, observerDopplerG), insideLensBlend);
            }

            float solidAlpha = max(smoothstep(0.0008, 0.018, effectiveDefl), max(insideLensBlend * 0.92, (worldInsideHit && terrainLensKeep > 0.5) ? 1.0 : 0.0)) * lensFade;
            // 被致密前景吸积盘遮挡的背景按 diskTrans 真实衰减（折射世界层绝不覆盖 bestHitT，保持透明区浮雕/TBO 真实前后深度）
            worldLayerRgb = bgLin * solidAlpha * (0.18 + 0.82 * diskTrans);
            worldLayerAlpha = solidAlpha;
        }
    }

    // 亚像素视界轮廓抗锯齿（柔化降分辨率 HeavyMRT 下事件视界圆盘边缘阶梯锯齿）
    float bcShadow = 2.59807621 * rs;
    float aaWidth = max(1.15 * dbPixel, 0.015 * rs);
    float horizonEdgeAA = (!captured && !hitForegroundTerrain && enteredLens && !worldInsideHit && lensFade > 0.002)
        ? (1.0 - smoothstep(bcShadow - 0.15 * aaWidth, bcShadow + aaWidth, impactB))
        : 0.0;
    if (horizonEdgeAA > 0.001) {
        worldLayerRgb *= (1.0 - horizonEdgeAA * 0.92);
        worldLayerAlpha = mix(worldLayerAlpha, max(worldLayerAlpha, horizonFade), horizonEdgeAA);
    }

    // 汇总三轨辐射度（吸积盘、光子环、双极喷流均已按 fadeEnv¹ 严格线性衰减，此处不再重复乘 fadeEnv）：
    //  - 轨道 1 主显示清晰吸积盘磁丝 → 叠加进 Attachment 0（worldLayerRgb，不进泛光、保极高清晰度）
    //  - 轨道 2 对称纯自发光 → Attachment 2.rgb（驱动 6 级对称双频泛光 + 星芒）
    //  - 轨道 3 超额多普勒聚束标量 → Attachment 2.a（驱动零显存独立 1.65× DOPPLER_SIGMA 单侧镜头眩光）
    vec3 totalSymEmit = diskSymEmit + photonRingEmit + jetEmit;
    float totalDoppler = diskDoppler + photonRingDoppler + jetDoppler;

    // 致密吸积盘遮挡率随真实光深与淡出包络平滑归零，尾段自动过渡为纯净自发光淡出
    float diskCover = (1.0 - diskTrans) * 0.78 * stSaturate(fadeEnv * 1.4);
    worldLayerRgb += diskMainCol;
    worldLayerAlpha = max(worldLayerAlpha, diskCover);

    if (hitForegroundTerrain && diskTrans > 0.995 && worldLayerAlpha <= 0.002) {
        bestHitT = 1.0e6;
    }

    // 透射率严格解耦 outColor.a：事件视界=0、致密吸积盘按 diskCover 衰减，折射背景透明区保持 1.0 不吞没浮雕/粒子
    float auxTransmittance = captured ? (1.0 - horizonFade) : stSaturate((1.0 - diskCover) * (1.0 - horizonEdgeAA * horizonFade));

    outColor = vec4(stSanitize(worldLayerRgb), stSaturate(worldLayerAlpha));
    outAux = vec4(bestHitT, auxTransmittance, hitKind, detailMask);
    outEmissive = vec4(stSanitize(totalSymEmit), clamp(isnan(totalDoppler) || isinf(totalDoppler) ? 0.0 : totalDoppler, 0.0, 24.0));
}
