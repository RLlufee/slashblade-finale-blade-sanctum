#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 星穹引擎 Step 7.1：球壳双尺度 3 八度 Beer-Powder 体积云洞（1/2 分辨率 2×2 棋盘时域分摊步进）
//   - 等效曲率球壳求交（R_EARTH = 3800m），从头顶到远方地平线呈现真实超级单体风暴眼透视压缩；
//   - 台风眼径向驱散 SDF + 质量守恒云墙推挤隆起：洞内清空袒露立体星海穹顶，洞缘堆高 1.48× 旋转银边云壁；
//   - 粗细双速跳空步进 + 4-tap 指数阴影步进 + 3 八度多散射 Beer-Powder 糖粉银边光照；
//   - CINEMATIC/ULTIMATE 启用 2×2 棋盘分块时域分摊 + 5-tap Catmull-Rom 锐利重投影（越界/首帧即时重算防拖影）；
//   - 输出 RGBA16F: rgb = 散射云体线性 HDR 亮度, a = 云体透射率 transmittance (0=全遮挡, 1=全透明)。
// =================================================================================================
uniform sampler2D Sampler0; // 上一帧 1/2 分辨率云洞历史 cloudPrev
uniform sampler2D Sampler1; // R32F 全分辨率纯净场景深度（注意通过归一化 uv 采样）
uniform sampler2D Sampler2; // 256×1 普朗克黑体 LUT
uniform sampler2D Sampler3; // 64×64 Void-and-Cluster 蓝噪声
uniform sampler3D Noise3D;  // GL_TEXTURE12: 64³ 体积 Curl 噪声

uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 ViewProj;
uniform mat4 PrevViewProj;
uniform vec4 DeltaCam;      // xyz=本帧相机相对上帧位移, w=historyValid(>0.5)
uniform float StTime;
uniform vec2 OutSize;       // 1/2 分辨率画布尺寸 (traceW, traceH)
uniform vec4 FrameMeta;     // x=frameIdx
uniform vec4 CloudCenter;   // xyz=云洞中心地面相对相机, w=洞口目标半径 holeR(m)
uniform vec4 CloudGeom;     // x=cloudBaseRelY(m), y=cloudThickness(m), z=wallOuterRadius(m), w=openProgress(0..1)
uniform vec4 CloudLightPos; // xyz=天顶奇点/黑洞光源相对相机, w=lightStrength
uniform vec4 CloudLightCol; // rgb=奇点光源色, a=bladePhase(0..1)
uniform vec4 CloudMeta;     // x=steps(8..32), y=useCheckerboard(>0.5), z=checkerPhase(0..3), w=alpha(0..1)
uniform vec4 CloudStyle;    // x=wallIntensity(0..1), y=seed01, z=redrawRadius(m), w=redrawFeather(m)

in vec2 texCoord;
out vec4 fragColor;

// 双瓣 Henyey-Greenstein 相位函数
float evalCloudPhase(float cosTheta) {
    float g1 = 0.62;
    float g2 = -0.22;
    float p1 = (1.0 - g1 * g1) / (4.0 * ST_PI * stSafePow(1.0 + g1 * g1 - 2.0 * g1 * cosTheta, 1.5));
    float p2 = (1.0 - g2 * g2) / (4.0 * ST_PI * stSafePow(1.0 + g2 * g2 - 2.0 * g2 * cosTheta, 1.5));
    return mix(p1, p2, 0.28);
}

// 5-tap Catmull-Rom 锐利历史重投影采样（避免双线性反复重投影模糊成糊状）
vec4 sampleCatmullRom5(sampler2D tex, vec2 uv, vec2 texSize) {
    vec2 samplePos = uv * texSize;
    vec2 tc1 = floor(samplePos - 0.5) + 0.5;
    vec2 f = samplePos - tc1;
    vec2 f2 = f * f;
    vec2 f3 = f2 * f;

    vec2 w0 = f2 - 0.5 * (f3 + f);
    vec2 w1 = 1.5 * f3 - 2.5 * f2 + 1.0;
    vec2 w3 = 0.5 * (f3 - f2);
    vec2 w2 = 1.0 - w0 - w1 - w3;

    vec2 w12 = w1 + w2;
    vec2 tc0 = (tc1 - 1.0) / texSize;
    vec2 tc3 = (tc1 + 2.0) / texSize;
    vec2 tc12 = (tc1 + w2 / max(w12, vec2(1.0e-4))) / texSize;

    vec4 s0 = stSanitize4(texture(tex, clamp(vec2(tc12.x, tc0.y), vec2(0.002), vec2(0.998))));
    vec4 s1 = stSanitize4(texture(tex, clamp(vec2(tc0.x, tc12.y), vec2(0.002), vec2(0.998))));
    vec4 s2 = stSanitize4(texture(tex, clamp(vec2(tc12.x, tc12.y), vec2(0.002), vec2(0.998))));
    vec4 s3 = stSanitize4(texture(tex, clamp(vec2(tc3.x, tc12.y), vec2(0.002), vec2(0.998))));
    vec4 s4 = stSanitize4(texture(tex, clamp(vec2(tc12.x, tc3.y), vec2(0.002), vec2(0.998))));

    float c0 = w12.x * w0.y;
    float c1 = w0.x * w12.y;
    float c2 = w12.x * w12.y;
    float c3 = w3.x * w12.y;
    float c4 = w12.x * w3.y;
    float wSum = max(c0 + c1 + c2 + c3 + c4, 1.0e-4);
    vec4 res = (s0 * c0 + s1 * c1 + s2 * c2 + s3 * c3 + s4 * c4) / wSum;
    // 防 Catmull-Rom 负振铃
    vec4 mn = min(min(min(s0, s1), min(s2, s3)), s4);
    vec4 mx = max(max(max(s0, s1), max(s2, s3)), s4);
    return clamp(res, mn, mx);
}

// 计算球壳内任意一点 p 的物理云密与云墙标记（coarseOnly=true 用于快速跳空与阴影射线）
float evalCloudDensity(vec3 p, float hNorm, float activeHoleR, float wallOuterR, float openProg, float wallBoost, float seed, bool coarseOnly, out float outWallFactor) {
    outWallFactor = 0.0;
    if (hNorm <= 0.001 || hNorm >= 0.999) {
        return 0.0;
    }

    vec2 q = p.xz - CloudCenter.xz;
    float r = length(q);
    float ang = stSafeAtan(q.y, q.x) + seed * ST_TAU;

    // 洞壁三频有机起伏 + 缓慢台风气旋切向旋卷（绝非呆板几何圆洞）
    float wallWave = 1.0
        + 0.13 * sin(ang * 3.0 - StTime * 0.22 + hNorm * 1.4)
        + 0.08 * cos(ang * 5.0 + StTime * 0.31 - hNorm * 2.1)
        + 0.05 * sin(ang * 8.0 - StTime * 0.40);
    float rEff = r / max(wallWave, 0.65);

    // 1. 洞内径向驱散清空 + 洞缘质量守恒推挤隆起（积雨云壁高度与密度同步倍增）
    float holeClear = smoothstep(activeHoleR * 0.78, activeHoleR * 1.06, rEff);
    float wallPeak = exp(-pow((rEff - activeHoleR * 1.18) / max(activeHoleR * 0.34, 8.0), 2.0));
    float wallOuterEnv = 1.0 - smoothstep(activeHoleR * 1.15, wallOuterR * 1.45, rEff);
    float wallPile = wallPeak * (0.55 + 0.45 * openProg) * wallBoost;
    outWallFactor = stSaturate(wallPile * 1.35);

    // 2. 垂直形态包络：洞壁处高耸如超级单体塔云，远景云海相对扁平厚实
    float effectiveH = hNorm / (1.0 + wallPile * 0.42);
    float vertProfile = smoothstep(0.0, 0.16, effectiveH) * (1.0 - smoothstep(0.56, 1.0, effectiveH));
    if (vertProfile <= 0.002) {
        return 0.0;
    }

    // 气旋切向扭曲坐标：越靠近洞壁云丝旋转拉扯越明显
    float swirl = wallPile * 0.72 * (1.0 - hNorm * 0.4) + StTime * 0.025;
    vec2 pRot = stRot2(swirl) * q;
    vec3 uvwCoarse = vec3(pRot.x * 0.0046, hNorm * 0.58, pRot.y * 0.0046)
        + vec3(StTime * 0.0085 + seed * 0.41, -StTime * 0.0032, StTime * 0.0052 - seed * 0.27);
    vec4 nCoarse = texture(Noise3D, uvwCoarse);

    // 宏观覆盖率：洞壁处高密翻涌，洞外连绵夜幕云海，洞内残留极少量撕裂碎云丝
    float baseShape = nCoarse.r * 0.62 + nCoarse.b * 0.38;
    float coverage = mix(0.46, 0.74, stSaturate(wallPile + wallOuterEnv * 0.32));
    // 洞内紧贴洞壁保留一丝拉丝感，中心彻底清空袒露星海穹顶
    float tornWisp = smoothstep(activeHoleR * 0.72, activeHoleR * 0.96, rEff) * smoothstep(0.68, 0.88, nCoarse.g) * 0.28;
    float coarseMask = smoothstep(1.0 - coverage, 1.0 - coverage + 0.38, baseShape) * holeClear + tornWisp;
    float dCoarse = coarseMask * vertProfile * (1.0 + wallPile * 0.95);

    if (coarseOnly || dCoarse <= 0.004) {
        return dCoarse;
    }

    // 高频 Curl 卷云边缘雕琢（造出花椰菜般蓬松锐利的翻卷云朵与糖粉边缘）
    vec3 curlWarp = (nCoarse.rgb - 0.5) * 0.11;
    vec4 nFine = texture(Noise3D, uvwCoarse * 2.55 + curlWarp + vec3(-StTime * 0.011, 0.19, StTime * 0.009));
    float detailErode = (1.0 - nFine.r) * 0.26 + (1.0 - nFine.g) * 0.14;
    float dFinal = max(0.0, dCoarse - detailErode * (1.0 - dCoarse * 0.55) * (0.45 + 0.55 * hNorm));
    return dFinal;
}

void main() {
    vec2 uv = texCoord;
    float alpha = stSaturate(CloudMeta.w);
    float openProg = stSaturate(CloudGeom.w);
    if (alpha <= 0.002 || openProg <= 0.001) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    vec3 rd = stViewRay(uv, InvProj, InvView);
    // 1. 解析求交曲率球壳云层（R_EARTH = 3800m，锚定至 SA 结界高度）
    const float R_EARTH = 3800.0;
    float baseY = CloudCenter.y + CloudGeom.x;
    float topY = baseY + CloudGeom.y;
    if (baseY > 0.0 && rd.y <= -0.015) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec3 earthCenter = vec3(0.0, baseY - R_EARTH, 0.0);
    float rBot = R_EARTH;
    float rTop = R_EARTH + CloudGeom.y;

    vec2 hitBot = stIntersectSphere(vec3(0.0), rd, earthCenter, rBot);
    vec2 hitTop = stIntersectSphere(vec3(0.0), rd, earthCenter, rTop);
    if (hitTop.y <= 0.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    float t0;
    float t1;
    if (baseY > 0.0) {
        // 相机在云底之下（最常见视角）
        t0 = max(0.0, hitBot.y);
        t1 = hitTop.y;
    } else if (topY > 0.0) {
        // 相机身处云层内部
        t0 = 0.0;
        t1 = hitTop.y;
    } else {
        // 相机飞跃至云顶之上俯瞰云海与云洞
        if (hitTop.x < 0.0) {
            fragColor = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
        t0 = hitTop.x;
        t1 = (hitBot.x > 0.0) ? hitBot.x : hitTop.y;
    }

    t1 = min(t1, 1550.0);
    if (t1 <= t0 + 1.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    // 2. 2×2 棋盘分块时域重投影（仅活跃 1/4 像素执行完整步进，其余 3/4 走 5-tap Catmull-Rom 历史重建）
    bool historyValid = DeltaCam.w > 0.5;
    bool useChecker = (CloudMeta.y > 0.5) && historyValid && (openProg > 0.10);
    ivec2 pix = ivec2(gl_FragCoord.xy);
    int subIdx = (pix.x & 1) + ((pix.y & 1) * 2);
    int checkerPhase = int(CloudMeta.z + 0.5) & 3;
    bool activeSample = (!useChecker) || (subIdx == checkerPhase);

    vec4 reprojected = vec4(0.0, 0.0, 0.0, 1.0);
    bool reprojOk = false;
    if (historyValid) {
        float tMid = mix(t0, t1, 0.36);
        vec3 pPrevRel = rd * tMid + DeltaCam.xyz;
        vec4 prevClip = PrevViewProj * vec4(pPrevRel, 1.0);
        if (prevClip.w > 0.1) {
            vec2 prevUv = (prevClip.xy / prevClip.w) * 0.5 + 0.5;
            if (prevUv.x >= 0.004 && prevUv.x <= 0.996 && prevUv.y >= 0.004 && prevUv.y <= 0.996) {
                reprojected = sampleCatmullRom5(Sampler0, prevUv, max(OutSize, vec2(2.0)));
                reprojOk = true;
            }
        }
    }

    // 非活跃棋盘格像素且重投影有效 → 直接 0 步进返回锐利历史云结果（省下 75% 光线步进算力！）
    if (!activeSample && reprojOk) {
        fragColor = vec4(max(stSanitize(reprojected.rgb), vec3(0.0)), clamp(reprojected.a, 0.0, 1.0));
        return;
    }

    // 3. 完整 3 八度 Beer-Powder 体积云洞光线步进（粗细双速跳空 + 蓝噪抖动 + 4-tap 指数阴影）
    int steps = clamp(int(CloudMeta.x + 0.5), 8, 32);
    float bn = stBlueNoise(Sampler3, gl_FragCoord.xy, FrameMeta.x).r;
    float openEase = 1.0 - pow(1.0 - openProg, 2.3);
    float activeHoleR = mix(4.5, max(10.0, CloudCenter.w), openEase);
    float wallOuterR = max(activeHoleR * 1.42, CloudGeom.z);
    float wallBoost = CloudStyle.x;
    float seed = CloudStyle.y;
    float phase = stSaturate(CloudLightCol.a);
    // Step 7.5：CloudStyle.z < 0 时编码 L4 持续云洞伤疤的日光过渡系数 (0=夜幕风暴云墙 → 1=自然冷银积云伤疤)
    float scarDay = (CloudStyle.z < -0.001) ? stSaturate(-CloudStyle.z) : 0.0;

    vec3 lightPos = CloudLightPos.xyz;
    float lightStr = CloudLightPos.w;
    vec3 lightCol = max(CloudLightCol.rgb, vec3(0.05));
    // 纯正极夜深空蓝青银边 × 自然冷银积云过渡（彻底移除粉紫绯红偏移）
    vec3 silverTint = mix(lightCol, mix(stPhaseNebulaCyan(phase), stPhaseStarWhite(phase), 0.56), 0.45);
    silverTint = mix(silverTint, vec3(0.84, 0.92, 1.00), scarDay * 0.65);
    vec3 goldRim = stPhaseAstroGold(phase);
    vec3 nightBelly = mix(vec3(0.010, 0.022, 0.064), vec3(0.016, 0.036, 0.095), phase * 0.45);
    vec3 nightTop   = mix(vec3(0.028, 0.082, 0.195), vec3(0.048, 0.135, 0.295), phase * 0.50);
    vec3 nightGnd   = mix(vec3(0.014, 0.068, 0.132), vec3(0.024, 0.105, 0.195), phase * 0.45);
    vec3 bellyAmbient = mix(nightBelly, vec3(0.14, 0.18, 0.28), scarDay);
    vec3 topSkyFill   = mix(nightTop,   vec3(0.50, 0.58, 0.74), scarDay);
    vec3 groundBounce = mix(nightGnd,   vec3(0.11, 0.16, 0.24), scarDay);

    float rayLen = t1 - t0;
    float baseDt = rayLen / float(steps);
    float t = t0 + baseDt * bn;

    vec3 accumLight = vec3(0.0);
    float transmittance = 1.0;

    for (int i = 0; i < 32; i++) {
        if (i >= steps || t >= t1 || transmittance < 0.025) {
            break;
        }
        vec3 p = rd * t;
        float distEarth = length(p - earthCenter);
        float hNorm = clamp((distEarth - rBot) / max(CloudGeom.y, 1.0), 0.0, 1.0);

        float wallFactor = 0.0;
        float coarseD = evalCloudDensity(p, hNorm, activeHoleR, wallOuterR, openProg, wallBoost, seed, true, wallFactor);
        if (coarseD <= 0.005) {
            // 空白区粗跳空加速 1.55×
            t += baseDt * 1.55;
            continue;
        }

        float dens = evalCloudDensity(p, hNorm, activeHoleR, wallOuterR, openProg, wallBoost, seed, false, wallFactor);
        if (dens > 0.004) {
            // 4-tap 指向天顶奇点/洞心的指数间距自阴影步进
            vec3 toLight = lightPos - p;
            float lDist = max(length(toLight), 1.0);
            vec3 lDir = toLight / lDist;
            float cosTheta = dot(rd, lDir);
            float phaseVal = evalCloudPhase(cosTheta);

            float tauLight = 0.0;
            float shadowSteps[4] = float[4](4.0, 11.5, 25.0, 52.0);
            for (int s = 0; s < 4; s++) {
                float sl = min(shadowSteps[s], lDist * 0.85);
                vec3 sp = p + lDir * sl;
                float sH = clamp((length(sp - earthCenter) - rBot) / max(CloudGeom.y, 1.0), 0.0, 1.0);
                float unusedW;
                float sd = evalCloudDensity(sp, sH, activeHoleR, wallOuterR, openProg, wallBoost, seed, true, unusedW);
                tauLight += sd * (sl * 0.045);
            }

            // 3 八度多散射 Beer-Powder 糖粉银边（令洞缘积雨云墙每一朵翻滚边缘绽放冷冽星辉！）
            float multiScatter = 0.0;
            float msAmp = 1.0;
            float msExt = 1.0;
            float msPh = 1.0;
            for (int oct = 0; oct < 3; oct++) {
                multiScatter += msAmp * exp(-tauLight * msExt) * mix(0.32, phaseVal, msPh);
                msAmp *= 0.52;
                msExt *= 0.50;
                msPh *= 0.55;
            }

            float stepSigma = dens * 0.048 * baseDt;
            float powder = 1.0 - exp(-stepSigma * 2.6);
            float distAtten = 1.0 / (1.0 + (lDist * lDist) / max(activeHoleR * activeHoleR * 4.8, 1200.0));
            // 洞壁正对奇点面强银边，云腹背光面深邃压暗立住体积层次
            float silverBoost = (0.45 + 1.45 * wallFactor) * (0.35 + 0.65 * powder) * distAtten * lightStr;

            vec3 directLit = mix(silverTint, goldRim, stSaturate(wallFactor * 0.14 * (1.0 - hNorm) * (1.0 - scarDay))) * (multiScatter * silverBoost * 2.25);
            vec3 ambientLit = mix(bellyAmbient + groundBounce * (1.0 - hNorm), topSkyFill, hNorm) * (0.65 + 0.35 * (1.0 - dens * 0.45));

            // 远方地平线指数空气透视柔化，消除硬切边
            float airFog = exp(-t * 0.00145);
            vec3 stepCol = mix(bellyAmbient * 1.15, directLit + ambientLit, airFog);

            float stepTrans = exp(-stepSigma);
            accumLight += transmittance * stepCol * (1.0 - stepTrans);
            transmittance *= stepTrans;
        }
        t += baseDt;
    }

    // 水平边缘及开场 alpha 软融合
    float horizonFade = smoothstep(0.0, 0.09, rd.y);
    float finalAlpha = alpha * horizonFade;
    float outTrans = mix(1.0, clamp(transmittance, 0.0, 1.0), finalAlpha);
    vec3 outLit = max(stSanitize(accumLight * finalAlpha), vec3(0.0));

    // 对活跃步进像素施加轻度时域抗闪烁混合（严守贴合当前追踪值防鬼影）
    if (useChecker && reprojOk) {
        vec4 curr = vec4(outLit, outTrans);
        vec4 diff = abs(reprojected - curr);
        float maxDiff = max(max(diff.r, diff.g), max(diff.b, diff.a));
        float histWeight = 0.28 * (1.0 - smoothstep(0.12, 0.42, maxDiff));
        vec4 blended = mix(curr, reprojected, histWeight);
        fragColor = vec4(max(stSanitize(blended.rgb), vec3(0.0)), clamp(blended.a, 0.0, 1.0));
    } else {
        fragColor = vec4(outLit, outTrans);
    }
}
