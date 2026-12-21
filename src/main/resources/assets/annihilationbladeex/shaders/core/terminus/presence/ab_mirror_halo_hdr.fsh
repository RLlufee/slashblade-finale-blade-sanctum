#version 150

#moj_import <annihilationbladeex:st_common.glsl>
#moj_import <annihilationbladeex:st_optics.glsl>
#moj_import <annihilationbladeex:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃背后常驻奇观「多层空间破裂」五层 HDR & 精确深度 Warp Pass（OpenGL 3.2 Core）
//   - 精准对接 st_bloom_down (threshold=0.92) 的四阶 HDR 能量分布：
//       * 大面积暗体（裂口深腔、主碎镜暗面、暗曜轨道本体）保持 0~0.25 严格不进泛光；
//       * 裂口近视角主锋刃、标志宽主弧脉冲头、双生微裂缝、小碎晶尖端稳过 1.5~3.8 出冷冽真泛光；
//       * 拔刀撕裂峰值与纳刀合缝冷白终结线冲上 4.5~6.5 触发变形水平星芒！
//   - 修复 Warp Pass 深度通道编码：严格输出 (uvDelta.x, uvDelta.y, vViewDist * weight, weight)，
//     完美对接 st_warp_apply.fsh 的 arcDist = B / A 防前景鬼影护卫，让后景 3 片透明折射薄片
//     与中心裂口真正切出干净刚性的空间错位与柯西棱镜色散！
// =================================================================================================
uniform sampler2D Sampler0; // R32F 主世界深度
uniform sampler3D Noise3D;  // GL_TEXTURE12

uniform mat4 ProjMat;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 HaloParams;    // x=1(hdr), y=warpMode(>0.5), z=depthBiasNdc, w=globalAlpha
uniform vec4 PhaseState;    // x=liberationPhase, y=blueprintPhase, z=combatEnergy, w=hasNoise3D
uniform vec4 CaptureMeta;   // x=hasWorldCapture, y=faceSize, z=arcSweepBoost, w=riftOpenness
uniform vec4 SubPassParams; // x=subPassMode, y=unsheatheTear, z=sheatheSeal, w=anticipation

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRelPos;
in vec3 vWorldNormal;
in vec3 vViewNormal;
in vec3 vViewPos;
in float vViewDist;
in vec3 vPack;
flat in int vPartType;
flat in int vItemIdx;

out vec4 fragColor;

float evalImpactCrackHdr(vec2 uv, float seed) {
    vec2 p = uv - 0.5;
    float impAng = seed * ST_TAU * 1.618 + 0.42;
    vec2 impact = vec2(cos(impAng), sin(impAng)) * 0.36;
    vec2 rel = p - impact;

    float dirAng = impAng + ST_PI + (fract(seed * 7.31) - 0.5) * 0.66;
    vec2 fwd = vec2(cos(dirAng), sin(dirAng));
    vec2 lat = vec2(-fwd.y, fwd.x);
    float along = dot(rel, fwd);
    float perp = dot(rel, lat);
    float inFront = smoothstep(-0.015, 0.020, along);

    float bendAt = 0.21 + 0.14 * fract(seed * 5.17);
    float bendSlope = (fract(seed * 11.3) > 0.5) ? 0.36 : -0.36;
    float mainAxis = max(0.0, along - bendAt) * bendSlope;
    float mainWidth = mix(0.0052, 0.0018, clamp(along / 0.58, 0.0, 1.0));
    float mainCrack = exp(-pow(abs(perp - mainAxis) / mainWidth, 2.0)) * (1.0 - smoothstep(0.28, 0.58, along)) * inFront;

    float br1Along = along - (0.10 + 0.06 * fract(seed * 3.91));
    float br1Crack = exp(-pow(abs(perp + br1Along * bendSlope * 1.48) / 0.0028, 2.0))
        * smoothstep(0.0, 0.022, br1Along) * (1.0 - smoothstep(0.14, 0.28, br1Along)) * 0.68;
    return stSaturate(mainCrack + br1Crack);
}

void main() {
    ivec2 depthDim = textureSize(Sampler0, 0);
    ivec2 depthPx = clamp(ivec2(gl_FragCoord.xy), ivec2(0), depthDim - ivec2(1));
    float sceneDepth = texelFetch(Sampler0, depthPx, 0).r;
    if (sceneDepth < 0.9999) {
        float ndc = sceneDepth * 2.0 - 1.0;
        float sceneLinear = ProjMat[3][2] / (ndc + ProjMat[2][2]);
        if (vViewDist > sceneLinear + 0.06) {
            discard;
        }
    }

    float seed = vColor.r;
    float auxW = vColor.g;
    float energyW = vColor.b * 4.0;
    float alpha = stSaturate(vColor.a * HaloParams.w);
    if (alpha <= 0.004) {
        discard;
    }

    bool warpMode = HaloParams.y > 0.5;
    float phase = stSaturate(PhaseState.x);
    float blueprint = stSaturate(PhaseState.y);
    float combat = stSaturate(PhaseState.z);
    float tear = stSaturate(SubPassParams.y);

    vec3 viewDirWorld = normalize(-vWorldRelPos + vec3(0.0, 0.0, 1.0e-6));
    vec3 Nraw = normalize(vWorldNormal + vec3(0.0, 1.0e-6, 0.0));
    float facingSign = dot(Nraw, viewDirWorld);
    vec3 N = (facingSign >= 0.0) ? Nraw : -Nraw;
    float ndv = stSaturate(dot(N, viewDirWorld));
    float fresnel = stSafePow(1.0 - ndv, 3.0);

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    // Warp Pass：精确 B = vViewDist * weight 编码（完全兼容 st_warp_apply.fsh 防前景鬼影护卫！）
    // ═══════════════════════════════════════════════════════════════════════════════════════════
    if (warpMode) {
        if (vPartType == 6) {
            // 裂口后方 3 片透明折射薄片：精准控制偏移幅值与权重，切出干脆块状错位同时彻底杜绝彩虹脏色条！
            float edgeDist = vPack.x;
            float feather = 1.0 - smoothstep(0.84, 0.995, edgeDist);
            if (feather <= 0.005) {
                discard;
            }
            float ang = vPack.z * ST_TAU;
            float warpGain = clamp(auxW * 2.22, 0.85, 1.65);
            vec2 blockDir = vec2(cos(ang), sin(ang));
            vec2 microSwirl = vec2(-(vUv.y - 0.5), vUv.x - 0.5) * 0.16;
            vec2 warpVec = (blockDir + microSwirl) * (0.0092 * warpGain * feather * alpha);
            float weight = stSaturate(0.30 * feather * alpha);
            fragColor = vec4(stSanitize(vec3(warpVec.x, warpVec.y, vViewDist * weight)), weight);
            return;
        } else if (vPartType == 1) {
            // 中心裂口紧贴切锋的切向空间撕裂剪切（严格控权杜绝彩虹拉丝）
            float tipEnv = smoothstep(0.0, 0.10, vUv.y) * (1.0 - smoothstep(0.90, 1.0, vUv.y));
            float cutBand = exp(-pow(vUv.x / 0.30, 2.0)) * tipEnv;
            float openW = vPack.y;
            float str = (0.0048 + 0.0085 * openW + 0.0065 * combat + 0.0110 * tear) * cutBand * alpha;
            if (str <= 0.0005) {
                discard;
            }
            float dirSign = (vItemIdx == 0) ? 1.0 : -1.0;
            vec2 warpVec = vec2(0.28, 0.96) * (dirSign * str);
            float weight = stSaturate(cutBand * alpha * 0.34);
            fragColor = vec4(stSanitize(vec3(warpVec.x, warpVec.y, vViewDist * weight)), weight);
            return;
        } else if (vPartType == 7 || vPartType == 8) {
            // 拔刀空间波纹环 & 斜向空间切痕激波扭曲
            float radial = abs(vUv.y - 0.5) * 2.0;
            float axial = (vPartType == 7) ? 1.0 : (1.0 - abs(vUv.x - 0.5) * 2.0);
            float env = smoothstep(0.0, 0.20, axial) * (1.0 - smoothstep(0.18, 0.96, radial));
            if (env <= 0.005) {
                discard;
            }
            float shearSign = (vUv.y >= 0.5) ? 1.0 : -1.0;
            vec2 warpVec = vec2(cos(seed * ST_TAU), sin(seed * ST_TAU)) * (shearSign * 0.022 * env * alpha * clamp(energyW * 0.5, 0.5, 2.0));
            float weight = stSaturate(env * alpha * 0.85);
            fragColor = vec4(stSanitize(vec3(warpVec.x, warpVec.y, vViewDist * weight)), weight);
            return;
        }
        discard;
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    // HDR 自发光 Pass（严格四阶能量分布，精准越过 st_bloom_down 0.92 泛光阈值同时守护暗体深邃）
    // ═══════════════════════════════════════════════════════════════════════════════════════════
    vec3 cRoyal = abPhaseRoyalBlue(phase);
    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cSilver = abPhaseSilver(phase);
    vec3 cMagenta = abPhaseMagenta(phase);
    vec3 cWhite = abPhaseIceWhite(phase);

    vec3 emit = vec3(0.0);

    if (vPartType == 0) {
        // 中心裂口内腔：保持深黑，仅极稀疏针尖星芒与蓄力/拔刀深腔微脉冲
        float starCell = stHash12(floor(vec2(vUv.x * 18.0, vUv.y * 44.0 + StTime * 0.20)));
        vec2 starF = fract(vec2(vUv.x * 18.0, vUv.y * 44.0 + StTime * 0.20)) - 0.5;
        float pin = smoothstep(0.958, 0.996, starCell) * exp(-dot(starF, starF) * 56.0);
        float tipEnv = smoothstep(0.0, 0.09, vUv.y) * (1.0 - smoothstep(0.91, 1.0, vUv.y));
        emit = cSilver * (pin * (1.45 + 0.85 * combat) * tipEnv)
            + cIndigo * (smoothstep(0.80, 1.0, abs(vUv.x - 0.5) * 2.0) * (0.35 + 0.55 * tear) * tipEnv);
    } else if (vPartType == 1) {
        // 中心裂口翻折锋唇与 3 条不等长分叉：外翻锋刃稳入 2.2..4.8 出冷冽真泛光，拔刀瞬间燃起洋红过载
        float distOut = vUv.x;
        float tipEnv = smoothstep(0.0, 0.08, vUv.y) * (1.0 - smoothstep(0.92, 1.0, vUv.y));
        float rimBright = vPack.x;
        bool isBranch = (vItemIdx == 2);
        float isFrontGeo = vPack.z;
        float nearViewerLayer = isBranch ? 0.88 : ((facingSign >= 0.0) ? isFrontGeo : (1.0 - isFrontGeo));

        float razor = exp(-pow(distOut / 0.16, 2.0));
        float sheath = exp(-distOut * 4.2);
        float flow = 0.84 + 0.16 * sin(vUv.y * 16.0 - StTime * (2.6 + combat * 4.2));
        // 严格门控洋红：待机保持纯粹冷蓝×冰青白，拔刀峰值/高解放态精准点燃裂界冷洋红
        float magGate = stSaturate(tear * 1.45 + phase * 0.65 + (isBranch ? (0.04 + 0.22 * combat) : 0.0));

        vec3 nearEmit = cCyan * (razor * 2.10 + sheath * 0.48) * rimBright
            + cWhite * (razor * (1.35 + 0.78 * combat + 1.15 * tear) * rimBright)
            + cRoyal * (sheath * 0.36)
            + cMagenta * (razor * magGate * 2.45 * rimBright + sheath * magGate * 0.65);
        // 远层/暗唇仅在拔刀/高战意下燃起克制电蓝/冷洋红，待机不再发亮紫框！
        vec3 farEmit = cRoyal * (razor * 0.72 + sheath * 0.24) * (0.45 + 0.45 * rimBright)
            + cIndigo * (razor * (0.28 + 0.58 * combat) * rimBright)
            + cMagenta * (razor * magGate * 1.45);

        emit = mix(farEmit, nearEmit, nearViewerLayer) * (tipEnv * flow * clamp(energyW * 0.76, 0.82, 3.0));
    } else if (vPartType == 2) {
        // 八片主碎镜主面：大面积压暗不发灰，仅迎裂局部极细切锋、双生裂边与少数冷白尖点入真泛光！
        float edgeDist = vPack.x;
        float dirRim = vPack.y;
        float affinity = vPack.z;
        float isSplitSide = smoothstep(0.88, 0.99, auxW);

        float razorEdge = smoothstep(0.948, 0.998, edgeDist);
        float localGate = max(isSplitSide * 0.85, smoothstep(0.42, 0.92, dirRim + fresnel * 0.24 + affinity * 0.16));
        float hotSpark = smoothstep(0.78, 0.98, dirRim) * smoothstep(0.962, 0.999, edgeDist);
        float crackHdr = evalImpactCrackHdr(vUv, seed) * (0.12 + 0.56 * fresnel + 0.50 * combat + 0.42 * affinity);
        float magGate = stSaturate(phase * 0.72 + tear * 0.95);

        emit = cCyan * (razorEdge * localGate * (1.45 + 0.95 * combat + 0.75 * affinity) + crackHdr * 0.75)
            + cWhite * (hotSpark * (1.95 + 1.15 * combat + 0.95 * affinity) + isSplitSide * razorEdge * 0.85 + crackHdr * fresnel * 0.72)
            + cIndigo * (razorEdge * (1.0 - localGate) * 0.18)
            + cMagenta * (razorEdge * localGate * magGate * 1.05);
    } else if (vPartType == 3) {
        // 厚晶精细斜倒角侧壁 & 双生微裂缝隙：只在中线微切棱和双生缝透出冷青/电紫高光，绝不整条泛白！
        float wallRim = vPack.y;
        float affinity = vPack.z;
        bool isTwinGapWall = (auxW > 0.90);
        float centerEdge = exp(-pow((vUv.y - 0.5) / 0.24, 2.0));
        float gate = isTwinGapWall ? 0.92 : smoothstep(0.46, 0.92, wallRim + fresnel * 0.38 + affinity * 0.16);
        float spec = isTwinGapWall ? (0.68 * centerEdge) : (stSafePow(fresnel, 2.6) * centerEdge);

        emit = mix(cCyan, cIndigo, isTwinGapWall ? 0.20 : 0.40) * (spec * gate * (1.35 + 0.80 * combat + 0.68 * affinity))
            + cWhite * (spec * gate * (isTwinGapWall ? 0.82 : 0.52))
            + cMagenta * (spec * gate * (phase * 0.60 + tear * 0.92));
    } else if (vPartType == 4) {
        // 「精密神构 × 断界厚晶」大背轮 HDR 泛光（黑曜主铠脊克制暗底，内悬浮晶轨/镂空导丝/断口截面/铂银刻标与脉冲精准入 Bloom！）
        float uLocal = vUv.x;
        float vAcross = vUv.y;
        float uGlobal = vPack.x;
        float pulsePos = vPack.y;
        float tierCode = vPack.z;
        float isHero = smoothstep(0.75, 0.90, tierCode);
        float isCross = smoothstep(0.42, 0.58, tierCode) * (1.0 - isHero);
        float ignite = clamp((energyW - 0.65) * 0.72, 0.0, 2.0);

        float endDist = min(uLocal, 1.0 - uLocal);
        float endTip = (1.0 - smoothstep(0.0, 0.072, endDist)) * (0.45 + 0.55 * isHero);
        float dPulse = abs(fract(uGlobal - pulsePos + 0.5) - 0.5);
        float flowPulse = exp(-pow(dPulse / (0.052 + 0.026 * isHero), 2.0));

        if (isHero > 0.5 && auxW < 0.34) {
            // 镂空槽悬浮能量导丝：非脉冲区保持冷邃低辉，脉冲掠过与拔刀爆发强冰青/冷洋红真泛光！
            float pulseAmp = 1.35 + 1.05 * ignite + 1.15 * CaptureMeta.z;
            emit = cCyan * (0.36 + flowPulse * pulseAmp * 1.10 + ignite * 0.34)
                + cIndigo * (0.28 + ignite * 0.28)
                + cWhite * (flowPulse * (1.10 + 0.85 * ignite))
                + cMagenta * (flowPulse * (phase * 0.95 + tear * 1.85) + tear * 0.75);
        } else if (isHero > 0.5 && auxW >= 0.54 && auxW < 0.70) {
            // 内侧错层悬浮厚晶轨：高反差巡游脉冲入 Bloom，保深海皇家蓝底绝不整条发白！
            float crystalStream = stSafePow(0.5 + 0.5 * sin(uLocal * 24.0 - vAcross * 5.0 - StTime * 2.2), 3.4);
            float ridge = exp(-pow((vAcross - 0.55) / 0.15, 2.0));
            float pulseAmp = 1.35 + 1.05 * ignite + 1.10 * CaptureMeta.z;
            emit = cCyan * (ridge * (0.24 + 0.38 * ignite) + crystalStream * (0.18 + 0.26 * ignite) + flowPulse * pulseAmp)
                + cIndigo * (0.16 + 0.24 * ignite)
                + cWhite * (flowPulse * ridge * (1.15 + 0.90 * ignite))
                + cMagenta * (flowPulse * (phase * 0.88 + tear * 1.65) + ridge * tear * 0.55);
        } else if (isHero > 0.5 && auxW >= 0.34 && auxW < 0.54) {
            // 镂空槽精密斜肋桥：仅中心铆接能量节点微辉
            float rivet = exp(-pow((vAcross - 0.55) / 0.14, 2.0));
            emit = cCyan * (rivet * (0.55 + 0.85 * flowPulse + 0.72 * ignite))
                + cWhite * (rivet * flowPulse * 0.75);
        } else if (isHero > 0.5) {
            // 外层黑曜蓝钢立体主铠脊：实体暗底不溢光，仅 45° 断口切面 + 极克制铂银断界刻标 + 外切锐锋与流光脉冲入 Bloom！
            bool isCutCap = (auxW >= 0.87 && auxW < 0.91);
            bool isArmorFace = (auxW >= 0.91);
            float seg3 = fract(uLocal * 3.0 + 0.18);
            float twinTick = (exp(-pow((seg3 - 0.50) / 0.010, 2.0)) + exp(-pow((seg3 - 0.545) / 0.008, 2.0)))
                * smoothstep(0.32, 0.44, vAcross) * (1.0 - smoothstep(0.76, 0.86, vAcross)) * (isArmorFace ? 1.0 : 0.0);
            float outerRidge = smoothstep(0.86, 0.995, vAcross);
            float innerLip = 1.0 - smoothstep(0.06, 0.24, vAcross);
            float pulseAmp = 1.35 + 1.35 * ignite + 1.30 * CaptureMeta.z;

            vec3 cutEmit = isCutCap
                ? (cCyan * (1.55 + 1.35 * ignite) + cWhite * (1.10 + 1.25 * ignite) + cMagenta * (0.35 + 1.15 * phase + 1.85 * tear))
                : vec3(0.0);
            emit = cutEmit
                + cSilver * (outerRidge * (0.36 + 0.48 * ignite) + twinTick * (0.65 + 0.95 * ignite + 0.85 * flowPulse))
                + cCyan * (flowPulse * pulseAmp * (0.45 + 0.75 * max(outerRidge, innerLip)) + endTip * (0.85 + 1.15 * flowPulse + 0.95 * ignite) + twinTick * 0.55)
                + cWhite * (flowPulse * outerRidge * (1.20 + 1.15 * ignite + 1.05 * CaptureMeta.z) + endTip * flowPulse * 1.10)
                + cMagenta * ((flowPulse * outerRidge + endTip * 0.75) * (phase * 0.82 + tear * 1.40));
        } else {
            // 纤锐交叉副环与近裂口引信短弧
            float outerRidge = smoothstep(0.82, 0.995, vAcross);
            float pulseAmp = (1.25 + 1.30 * ignite + 1.25 * CaptureMeta.z) * (0.55 + 0.30 * isCross);
            emit = cIndigo * (outerRidge * isCross * (0.38 + 0.55 * ignite))
                + cCyan * (flowPulse * pulseAmp * (0.60 + 0.70 * outerRidge) + endTip * (0.68 + 1.05 * flowPulse + 0.88 * ignite))
                + cWhite * (flowPulse * outerRidge * (1.00 + 1.05 * ignite))
                + cMagenta * (flowPulse * (phase * 0.72 + tear * 1.12));
        }
    } else if (vPartType == 5) {
        // 16 枚小型尖锐 3D 碎晶：高饱和冰青/电紫锋芒 + 晶尖冷白亮点（控能绝不整颗烧成死白点！）
        float tipFactor = vPack.x;
        float flashBoost = vPack.y;
        float tipSharp = smoothstep(0.62, 1.0, tipFactor);
        emit = cCyan * ((0.48 + 1.35 * tipSharp + 0.65 * fresnel) * (0.85 + 0.55 * combat + 0.72 * flashBoost))
            + cIndigo * (0.38 * (1.0 - tipSharp))
            + cWhite * ((tipSharp * 0.72 + flashBoost * 0.65) * (0.55 + 0.45 * fresnel))
            + cMagenta * (tipSharp * (phase * 0.55 + tear * 1.05));
    } else if (vPartType == 6) {
        // 后景透明折射薄片：极克制微光（彻底杜绝 L 形发光线框！）
        float edgeDist = vPack.x;
        float rimMask = vPack.y;
        float softBand = smoothstep(0.88, 0.965, edgeDist) * (1.0 - smoothstep(0.97, 1.0, edgeDist));
        float hairEdge = softBand * smoothstep(0.36, 0.72, rimMask) * 0.35;
        emit = mix(cRoyal, cCyan, 0.65) * (hairEdge * (0.28 + 0.26 * combat));
    } else if (vPartType == 7) {
        // 拔刀微倾空间波纹环（真断裂空间冲击弧段 × 前锐后拖激波断面）
        float theta = vUv.x * ST_TAU;
        float rBand = abs(vUv.y - 0.5) * 2.0;
        float outerGap = smoothstep(0.08, 0.42, cos(theta * 2.0 + 0.65) + 0.62 * sin(theta * 3.0 - 0.40));
        float innerGap = smoothstep(0.16, 0.52, sin(theta * 2.0 - 1.10) + 0.55 * cos(theta * 3.0 + 0.85));
        float dOut = rBand - 0.76;
        float outerWidth = (dOut >= 0.0) ? 0.032 : 0.095;
        float outerBlade = exp(-pow(dOut / outerWidth, 2.0)) * outerGap;
        float innerBlade = exp(-pow((rBand - 0.34) / 0.036, 2.0)) * innerGap * 0.42;
        emit = (cCyan * (outerBlade * 1.95 + innerBlade * 0.85)
            + cWhite * (outerBlade * 1.35)
            + cIndigo * (innerBlade * 0.52)
            + cMagenta * (outerBlade * (0.72 + 1.15 * phase + 0.78 * tear))) * clamp(energyW * 0.64, 0.5, 2.4);
    } else if (vPartType == 8) {
        // 拔刀斜向空间切痕 (vItemIdx==0) / 纳刀极锐合缝冷白封刃线 (vItemIdx==1)
        float axial = 1.0 - abs(vUv.x - 0.5) * 2.0;
        float radial = abs(vUv.y - 0.5) * 2.0;
        float tipFade = smoothstep(0.0, 0.14, axial);
        if (vItemIdx == 1) {
            // 纳刀合缝冷白终结线：像素级极锐冷白核 + 中段冷银星芒焦点（稳稳拉出电影级水平变形星芒！）
            float needle = exp(-pow(radial / 0.115, 2.0));
            float aura = exp(-pow(radial / 0.36, 2.0));
            float midGlint = exp(-pow((vUv.x - 0.5) / 0.10, 2.0)) * exp(-pow(radial / 0.34, 2.0));
            emit = (cWhite * (needle * 5.60 + midGlint * 5.20)
                + cCyan * (aura * 2.45 + midGlint * 3.10)
                + cIndigo * (aura * 0.78)
                + cMagenta * (aura * phase * 0.85))
                * (tipFade * clamp(energyW * 0.62, 0.85, 2.4));
        } else {
            float slitW = stSafePow(max(axial, 0.0), 1.35);
            float normR = radial / max(slitW, 0.002);
            float edge = exp(-pow(normR / 0.22, 2.0)) * (1.0 - smoothstep(0.76, 1.0, normR));
            float magWing = exp(-pow((normR - 0.38) / 0.18, 2.0)) * (1.0 - smoothstep(0.78, 1.0, normR));
            emit = (cWhite * (edge * 2.85) + cCyan * (edge * 2.30) + cMagenta * (magWing * (1.45 + 1.30 * phase) + edge * 0.65))
                * (tipFade * clamp(energyW * 0.60, 0.6, 2.4));
        }
    } else {
        // 方案 C 主碎镜拖尾带 HDR 通道：严格压暗墨影带身（0 溢光！），仅极锐 0.016/0.014 上下锋尖发丝入真 Bloom，且洋红严格受 magGate 门控！
        float uAlong = stSaturate(vUv.x);
        float vAcross = stSaturate(vUv.y);
        float overcharge = auxW;
        float spdNorm = vPack.x;

        float headSoft = smoothstep(0.0, 0.040, uAlong);
        float tailFade = stSafePow(max(1.0 - uAlong, 0.0), 1.75);
        float headBoost = exp(-pow(uAlong / 0.22, 2.0));

        float dTop = 1.0 - vAcross;
        float upperWire = exp(-pow(dTop / 0.016, 2.0));
        float lowerWire = exp(-pow(vAcross / 0.014, 2.0)) * 0.52;
        float wireSum = (upperWire + lowerWire) * headSoft * tailFade;
        float magGate = stSaturate(overcharge * 0.88 + tear * 1.05 + phase * 0.28);
        float magWire = exp(-pow((dTop - 0.032) / 0.020, 2.0)) * headSoft * tailFade * magGate;

        float amp = (0.48 + 0.54 * spdNorm + 0.52 * overcharge + 0.32 * headBoost) * clamp(energyW * 0.38, 0.36, 1.45);
        emit = (cCyan * (wireSum * 1.15)
            + cWhite * (upperWire * headSoft * tailFade * (0.28 + 0.48 * headBoost + 0.32 * overcharge))
            + cIndigo * (wireSum * 0.22)
            + cMagenta * ((upperWire * headSoft * tailFade * 0.50 * magGate + magWire * 1.15) * (0.65 + 0.65 * headBoost))) * amp;
    }

    // 态 III 蓝图态纯瓷白高亮（0 杂色）
    if (blueprint > 0.004) {
        float mono = max(emit.r, max(emit.g, emit.b));
        vec3 bpEmit = vec3(0.965, 0.982, 1.0) * (mono * 0.86);
        emit = mix(emit, bpEmit, blueprint);
    }

    // 宽松保色相软膝盖（0.14 -> 峰值允许自然达 ~6.5 触发真 Bloom 与星芒，同时永不爆白发灰）
    vec3 outHdr = stSoftKneeClamp(emit * alpha, 0.14);
    fragColor = vec4(stSanitize(outHdr), 1.0);
}
