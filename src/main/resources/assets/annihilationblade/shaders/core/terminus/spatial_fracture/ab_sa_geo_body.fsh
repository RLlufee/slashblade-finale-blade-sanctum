#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_sa_common.glsl>

// 湮灭之刃 3.0 SA 实景 3D 几何暗部本体层（写入共享 D24 硬件深度自遮挡）
// partId 分区：
//   0 = 10 顶点斜切倒角厚壁黑曜蓝钢双主炮环（含 45° 机械断口亮端盖与 72/12 铂银刻度）
//   1 = 4 组 3D 机械黑曜棱晶卡钳与尖端过载脉络
//   2 = 双环间外暗内透空间吸积隧道与重墨黑曜螺旋导轨
//   3 = 暗曜墨芯 × 冰青双锋空间断裂主光束与加速压环
//   4 = 炮口/爆心绝对漆黑史瓦西奇点核（仅外缘薄光子环，0 洗白）
//   5 = 次元之花 10 道黑曜暗芯巨型 3D 刀弧与星晶
//   6 = 3D 实景折射厚晶碎镜片（消费 WorldCapture + 单侧迎光倒角）
//   7 = 余韵中心高耸主空间裂隙（内透冷蓝碎星与 4D 线框，预留 Step T5.5 入口）

uniform sampler2D Sampler0; // 当前线性场景色（或占位）
uniform sampler2D Sampler1; // 世界深度 R32F
uniform sampler2D Sampler2; // WorldCapture 3×2 立方图集
uniform sampler3D Noise3D;  // 64³ 体积噪声（GL_TEXTURE12）

uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;
uniform vec4 CaptureMeta; // x=faceSize, y=captureReady(0/1), z=blueprintGlobal, w=0

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in float vSeed;
in float vExtra;
in float vAuxA;
in float vAuxB;
flat in int vPartId;

out vec4 fragColor;

float linearDepthFromR32F(vec2 uv) {
    float rawD = textureLod(Sampler1, clamp(uv, vec2(0.001), vec2(0.999)), 0.0).r;
    if (rawD >= 0.9999) {
        return 1.0e5;
    }
    vec4 ndc = vec4(uv * 2.0 - 1.0, rawD * 2.0 - 1.0, 1.0);
    vec4 viewP = InvProj * ndc;
    return length(viewP.xyz / max(abs(viewP.w), 1.0e-5));
}

void main() {
    // 均匀控制流顶层预计算导数，严格规避 GLSL 150 动态分支内 fwidth 风险
    vec2 fwUv = max(fwidth(vUv), vec2(1.0e-4));

    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float worldDist = linearDepthFromR32F(screenUv);
    if (vViewDist > worldDist + 0.08) {
        discard;
    }

    float overload = clamp(vColor.r, 0.0, 1.0);
    float bpMix = clamp(max(vColor.g, CaptureMeta.z), 0.0, 1.0);
    float tone = clamp(vColor.b, 0.0, 1.0);
    float alpha = clamp(vColor.a, 0.0, 1.0);
    if (alpha <= 0.004) {
        discard;
    }

    vec3 viewDir = normalize(-vWorldRel + vec3(1.0e-5));
    vec3 wN = normalize(vWorldNorm + vec3(1.0e-5));
    float ndv = abs(dot(wN, viewDir));
    float fresnel = pow(1.0 - ndv, 3.0);

    vec3 n3 = textureLod(Noise3D, vWorldRel * 0.14 + vec3(0.0, AbTime * 0.06, vSeed), 0.0).rgb;
    vec3 col = AB_SA_ABYSS;
    float outA = alpha;

    if (vPartId == 0) {
        // 八角斜切厚壁黑曜重钢主炮环（彻底剔除 72 格太阳能光伏板横纹与惨白端盖！压深 88% 黑曜暗钢，仅勾勒双侧极细冷银冰青折棱）
        float isCap = step(0.82, vAuxA);
        if (isCap > 0.5) {
            // 45° 机械断口端盖：膛芯深黑内凹（vAuxB < 0.80），仅最外圈 1.5px 金属切框（vAuxB >= 0.82）锐亮
            float capRim = smoothstep(0.78, 0.93, vAuxB);
            float innerGroove = smoothstep(0.32, 0.38, vAuxB) * (1.0 - smoothstep(0.38, 0.45, vAuxB));
            col = AB_SA_ABYSS * 0.25
                + AB_SA_ROYAL * (innerGroove * 0.35)
                + mix(AB_SA_CYAN, AB_SA_SILVER, 0.45) * (capRim * 0.72);
            outA = clamp(alpha * 0.99, 0.0, 1.0);
        } else {
            float brush = sin(vUv.x * 28.0 + n3.r * 2.4) * 0.5 + 0.5;
            // 仅在八角倒角折棱处（vUv.y ~ 0.14 与 0.86）走极细 1.5px 精密冷棱，每段弧仅点缀 3 枚稀疏锚槽刻标
            float bevelEdge = exp(-abs(vUv.y - 0.14) * 58.0) + exp(-abs(vUv.y - 0.86) * 58.0);
            float sparseNotch = smoothstep(0.985, 0.998, abs(cos(vUv.x * 3.0 * ST_PI))) * (1.0 - smoothstep(0.18, 0.42, abs(vUv.y - 0.5)));
            vec3 obsidian = mix(AB_SA_ABYSS * 0.32, AB_SA_ROYAL * 0.22, brush * 0.35 + fresnel * 0.50);
            vec3 accent = mix(AB_SA_CYAN, AB_SA_SILVER, tone);
            col = obsidian + accent * (bevelEdge * 0.52 + sparseNotch * 0.38) + AB_SA_CYAN * (fresnel * 0.18);
            outA = clamp(alpha * 0.98, 0.0, 1.0);
        }
    } else if (vPartId == 1) {
        // 精悍黑曜磁轨卡尺导叶：哑光黑曜装甲 + 清晰的冷银结构棱边 + 内侧高能冰青导轨刃
        float innerRazor = smoothstep(0.76, 0.98, vUv.x);
        float outerBevel = exp(-min(vUv.x, abs(vUv.y - 0.45)) * 28.0) * 0.45;
        float armorFacet = pow(fresnel, 1.5) * 0.42;
        col = mix(AB_SA_ABYSS * 0.35, AB_SA_ROYAL * 0.32, armorFacet + n3.g * 0.16);
        col += AB_SA_SILVER * (outerBevel * 0.55) + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.42) * (innerRazor * 0.92);
        outA = clamp(alpha * 0.99, 0.0, 1.0);
    } else if (vPartId == 2) {
        // 紧绷纤细准星导能丝与光束缠绕电弧
        float vAbs = abs(vUv.y - 0.5) * 2.0;
        float laserCore = exp(-vAbs * vAbs * 5.2);
        vec3 arcTint = (tone > 0.85) ? mix(AB_SA_CYAN, AB_SA_MAGENTA, 0.55) : mix(AB_SA_CYAN, AB_SA_INDIGO, 0.35);
        col = mix(arcTint * 0.72, AB_SA_STAR_WHITE, laserCore * 0.82);
        outA = alpha * clamp(laserCore * 0.95, 0.0, 0.98);
    } else if (vPartId == 3) {
        // 立体空间撕裂主光束：中心 8% 极细白炽激光丝 + 60% 高不透明极夜渊黑×电光靛紫吸光暗柱（白昼强反差压场！）+ 外沿冰青撕裂锋
        float vAbs = abs(vUv.y - 0.5) * 2.0;
        float flowA = textureLod(Noise3D, vec3(vUv.x * 6.5 - AbTime * 5.4, vUv.y * 2.5, vSeed), 0.0).r;
        float flowB = textureLod(Noise3D, vec3(vUv.x * 14.0 - AbTime * 8.8, vUv.y * 4.0, vSeed + 0.37), 0.0).g;
        float jagV = vAbs + (flowA - 0.5) * 0.09 + (flowB - 0.5) * 0.05;

        float needleCore = 1.0 - smoothstep(0.02, 0.085, vAbs);
        float abyssSheath = smoothstep(0.05, 0.14, vAbs) * (1.0 - smoothstep(0.64, 0.76, jagV));
        float tearRim = smoothstep(0.60, 0.74, jagV) * (1.0 - smoothstep(0.78, 0.96, jagV));

        vec3 darkVoidCore = mix(vec3(0.002, 0.005, 0.020), AB_SA_INDIGO * 0.28, flowA * 0.45);
        col = darkVoidCore * abyssSheath
            + AB_SA_STAR_WHITE * (needleCore * 0.98)
            + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.35) * (tearRim * 0.92);
        outA = alpha * clamp(needleCore + abyssSheath * 0.98 + tearRim * 0.92, 0.0, 0.995);
    } else if (vPartId == 4) {
        // 绝对漆黑史瓦西奇点核
        float photonRim = pow(1.0 - ndv, 6.2);
        col = vec3(0.001, 0.002, 0.008) + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, overload * 0.5) * (photonRim * 0.92);
        outA = clamp(alpha * 0.995, 0.0, 1.0);
    } else if (vPartId == 5) {
        // 实景舒展弯月剃刀空间裂痕：高不透明极夜空间黑缝 + 电光靛紫内唇 + 刺破白昼的冰青恒星白外锋！
        float headCut = smoothstep(vExtra - 0.05, vExtra, vUv.x);
        float tailCut = 1.0 - smoothstep(vAuxB, vAuxB + 0.07, vUv.x);
        float spanMask = (1.0 - headCut) * (1.0 - tailCut);
        if (spanMask <= 0.01) {
            discard;
        }
        float tipTaper = sin(clamp((vUv.x - vAuxB) / max(vExtra - vAuxB, 0.04), 0.0, 1.0) * ST_PI);
        float darkSlit = smoothstep(0.06, 0.26, vUv.y) * (1.0 - smoothstep(0.74, 0.92, vUv.y));
        float innerVein = exp(-pow((vUv.y - 0.68) * 11.0, 2.0));
        float razorEdge = exp(-pow((vUv.y - 0.86) * 14.0, 2.0));
        col = vec3(0.002, 0.004, 0.016) * darkSlit
            + mix(AB_SA_ROYAL, AB_SA_INDIGO, 0.6) * (innerVein * 0.65)
            + mix(AB_SA_CYAN, AB_SA_STAR_WHITE, 0.62) * (razorEdge * 1.05);
        outA = alpha * spanMask * tipTaper * clamp(darkSlit * 0.96 + razorEdge * 0.99, 0.0, 0.99);
    } else if (vPartId == 6) {
        // 3D 实景折射厚晶碎镜片（采样 WorldCapture / 实景 + 去绿冷靛化 + 单侧迎光倒角）
        float edgeDist = vAuxA;
        float litSide = vAuxB;
        vec3 reflDir = reflect(-viewDir, wN);
        vec3 mirrorCol;
        if (CaptureMeta.y > 0.5) {
            vec3 cap = abSaSampleWorldCapture(Sampler2, reflDir, CaptureMeta.x).rgb;
            float luma = stLuma(cap);
            mirrorCol = mix(vec3(luma) * AB_SA_ROYAL * 1.45, cap * vec3(0.55, 0.72, 1.18), 0.42);
        } else {
            vec2 refrUv = clamp(screenUv + vViewNorm.xy * 0.045, vec2(0.002), vec2(0.998));
            vec3 sc = textureLod(Sampler0, refrUv, 0.0).rgb;
            float luma = stLuma(sc);
            mirrorCol = mix(vec3(luma) * AB_SA_ROYAL * 1.35, sc * vec3(0.50, 0.68, 1.15), 0.38);
        }
        vec3 starDeep = abSaDeepStarfield(reflDir, AbTime);
        float crack = smoothstep(0.06, 0.0, abs(n3.r - 0.52)) * 0.45;
        float bevel = (1.0 - smoothstep(0.0, 0.14, edgeDist)) * (0.18 + 0.82 * litSide);
        col = mix(starDeep, mirrorCol, 0.48) * 0.78 + AB_SA_CYAN * (bevel * 0.65 + crack * 0.35 + fresnel * 0.22);
        outA = clamp(alpha * 0.94, 0.0, 0.98);
    } else {
        // partId == 7：余韵中心高耸主空间裂隙（极暗深渊视窗 + 4D 线框 + 碎星）
        vec2 p = (vUv - 0.5) * vec2(1.4, 2.2);
        float mask = 1.0 - smoothstep(0.52, 0.88, length(p * vec2(1.55, 0.82)) + (n3.r - 0.5) * 0.26);
        if (mask <= 0.02) {
            discard;
        }
        vec3 starDir = normalize(vec3(p.x * 0.65, p.y * 0.65, -1.0) + viewDir * 0.35);
        vec3 abyss = abSaDeepStarfield(starDir, AbTime);
        vec2 tess = abSaTesseractField(p * 1.25, AbTime * 0.85 + vSeed * 6.28, 0.68);
        float wire = exp(-tess.x * 58.0);
        float rim = smoothstep(0.45, 0.72, 1.0 - mask);
        col = abyss * 0.85 + mix(AB_SA_CYAN, AB_SA_SILVER, tess.y) * (wire * 0.80 + rim * 0.50);
        outA = alpha * mask * 0.98;
    }

    // 蓝图域覆写：100% 纯黑墨底 × 极锐瓷白 CAD 轮廓线（0% 杂色）
    if (bpMix > 0.005) {
        float wire = max(
            1.0 - smoothstep(0.0, fwUv.x * 2.0 + 0.015, min(vUv.x, 1.0 - vUv.x)),
            1.0 - smoothstep(0.0, fwUv.y * 2.0 + 0.015, min(vUv.y, 1.0 - vUv.y))
        );
        vec3 bpCol = mix(AB_SA_BP_INK, AB_SA_BP_PAPER, clamp(wire * 0.85 + fresnel * 0.28, 0.0, 1.0));
        col = mix(col, bpCol, bpMix);
    }

    vec3 safeCol = max(stSanitize(col), vec3(0.0));
    fragColor = vec4(safeCol * outA, clamp(outA, 0.0, 1.0));
}
