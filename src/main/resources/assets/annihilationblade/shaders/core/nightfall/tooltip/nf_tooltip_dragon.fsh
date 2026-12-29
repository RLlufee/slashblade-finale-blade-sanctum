#version 150

#moj_import <annihilationblade:st_common.glsl>

// 魔龙夜陨 Tooltip 3.0 双东方盘龙专用片元着色器（预乘 Alpha 输出）
// Sampler0 = nf_dragon_scale.png（R=菱形龙鳞高度浮雕, G=法线nx, B=法线ny, A=鳞缝凹槽掩码）
uniform sampler2D Sampler0;

// x=kGold(0..1), y=fPurple(0..1), z=elapsedSec, w=hasScaleTex(>0.5)
uniform vec4 DragonState;
// x=lightDirX, y=lightDirY, z=transitionPulse(0..1), w=scale
uniform vec4 DragonLight;

in vec4 vMeta; // r=partCode, g=isGoldenTwin, b=depthLightMul, a=localAlpha
in vec2 vUv;

out vec4 fragColor;

float sdSeg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-5), 0.0, 1.0);
    return length(pa - ba * h);
}

// 柔和并集，使骨甲棘刺与颅骨主干自然融合不生硬
float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / max(k, 1.0e-4), 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

// 弯曲锥形骨棘距离场（用于外展颊甲刺与后颅冠棘）
float sdCurvedSpike(vec2 p, vec2 baseP, vec2 tipP, float curveY, float baseHalfW) {
    vec2 ab = tipP - baseP;
    float len2 = max(dot(ab, ab), 1.0e-5);
    float t = clamp(dot(p - baseP, ab) / len2, 0.0, 1.0);
    vec2 proj = baseP + ab * t + vec2(0.0, curveY * 4.0 * t * (1.0 - t));
    float w = baseHalfW * pow(max(1.0 - t, 0.0), 0.88);
    return length(p - proj) - w;
}

// 三态与双龙角色统一黑曜色板（以深炭黑曜为底对齐中央大魔龙首，仅在棱脊/鳞缝/眼瞳/锋尖赋能）
void evalDragonPalette(
    float kGold, float fPurple, float isGoldTwin,
    out vec3 obsBase, out vec3 accentCol, out vec3 secondaryCol, out vec3 eyeCol, out vec3 rimCol
) {
    // 一态：深炭冷黑曜 + 暗渊电紫，不含暖金
    vec3 base1 = vec3(0.030, 0.020, 0.052);
    vec3 acc1  = vec3(0.58, 0.20, 0.96);
    vec3 sec1  = vec3(0.42, 0.14, 0.80);
    vec3 eye1  = vec3(0.86, 0.44, 1.00);
    vec3 rim1  = vec3(0.48, 0.24, 0.86);

    // 二态主龙（深黑曜紫嵌微金）vs 二态副龙（焦黑曜基底 + 炽熔金缝脉与锋棱）
    vec3 base2P = vec3(0.034, 0.022, 0.056);
    vec3 acc2P  = vec3(0.66, 0.24, 1.00);
    vec3 sec2P  = vec3(0.92, 0.62, 0.18);
    vec3 eye2P  = vec3(0.90, 0.48, 1.00);
    vec3 rim2P  = vec3(0.60, 0.28, 0.94);

    vec3 base2G = vec3(0.036, 0.021, 0.016);
    vec3 acc2G  = vec3(1.00, 0.64, 0.12);
    vec3 sec2G  = vec3(0.86, 0.34, 0.04);
    vec3 eye2G  = vec3(1.00, 0.86, 0.36);
    vec3 rim2G  = vec3(0.96, 0.68, 0.20);

    vec3 base2 = mix(base2P, base2G, isGoldTwin);
    vec3 acc2  = mix(acc2P,  acc2G,  isGoldTwin);
    vec3 sec2  = mix(sec2P,  sec2G,  isGoldTwin);
    vec3 eye2  = mix(eye2P,  eye2G,  isGoldTwin);
    vec3 rim2  = mix(rim2P,  rim2G,  isGoldTwin);

    // 三态：深暗黑曜帝王紫主体 + 眉棱角尖古金点睛
    vec3 base3 = vec3(0.028, 0.017, 0.050);
    vec3 acc3  = vec3(0.66, 0.22, 1.00);
    vec3 sec3  = vec3(0.96, 0.74, 0.28);
    vec3 eye3  = vec3(0.94, 0.56, 1.00);
    vec3 rim3  = vec3(0.62, 0.28, 0.96);

    obsBase      = mix(mix(base1, base2, kGold), base3, fPurple);
    accentCol    = mix(mix(acc1,  acc2,  kGold), acc3,  fPurple);
    secondaryCol = mix(mix(sec1,  sec2,  kGold), sec3,  fPurple);
    eyeCol       = mix(mix(eye1,  eye2,  kGold), eye3,  fPurple);
    rimCol       = mix(mix(rim1,  rim2,  kGold), rim3,  fPurple);
}

// 精雕魔龙首对称有符号距离场（负值在头骨内部；无平切后边，后颅以三叉冠棘与双层外张颊刺自然融颈）
// 坐标系：p.x in [-1,+1]（后颅->吻尖），p.y in [-1,+1]（左右对称）
float evalDragonHeadSdf(vec2 p) {
    vec2 q = vec2(p.x, abs(p.y));

    // 1. 颅-吻主干（菱形颧骨、收束龙吻与后颅弧收，避免后缘平切）
    float dSkull = length(vec2((q.x + 0.06) / 0.54, q.y / 0.38)) - 1.0;
    // 修长有力的龙吻：从 x=0.05 延伸至吻尖 x=0.92，鼻翼微扩，吻尖微钝有力不似针尖蛇嘴
    float snoutU = clamp((q.x - 0.02) / 0.90, 0.0, 1.0);
    float flare = 0.036 * exp(-pow((snoutU - 0.72) / 0.16, 2.0));
    float snoutW = (0.31 * pow(max(1.0 - snoutU * 0.88, 0.0), 0.78) + flare) * (1.0 - smoothstep(0.86, 1.0, snoutU));
    float dSnout = max(q.y - snoutW, max(0.02 - q.x, q.x - 0.92));
    // 颈部圆滑连接带（平滑渐隐接入龙颈）
    float dNeck = length(vec2((q.x + 0.52) / 0.36, q.y / 0.24)) - 1.0;
    float dCore = smin(smin(dSkull, dSnout, 0.09), dNeck, 0.08);

    // 2. 两对宽阔外张的凌厉腮甲骨棘（对齐中央精绘魔龙首双颊外展翼棘轮廓）
    float dCheekMain  = sdCurvedSpike(q, vec2(-0.04, 0.25), vec2(-0.58, 0.72), 0.04, 0.145);
    float dCheekFront = sdCurvedSpike(q, vec2( 0.14, 0.23), vec2(-0.28, 0.62), 0.03, 0.115);
    float dCheekRear  = sdCurvedSpike(q, vec2(-0.24, 0.22), vec2(-0.76, 0.54), 0.02, 0.105);

    // 3. 后颅三叉龙冠骨棘（中央主冠棘 + 两侧副冠棘，自然覆于颈背之上）
    float dCrownMid   = sdCurvedSpike(q, vec2(-0.22, 0.00), vec2(-0.92, 0.00), 0.00, 0.125);
    float dCrownSide  = sdCurvedSpike(q, vec2(-0.26, 0.13), vec2(-0.82, 0.30), 0.02, 0.088);

    float dSpikes = min(min(dCheekMain, dCheekFront), min(dCheekRear, min(dCrownMid, dCrownSide)));
    return smin(dCore, dSpikes, 0.035);
}

void main() {
    float kGold = stSaturate(DragonState.x);
    float fPurple = stSaturate(DragonState.y);
    float timeSec = DragonState.z;
    float hasScale = DragonState.w;

    float lx = DragonLight.x;
    float ly = DragonLight.y;
    float pulse = stSaturate(DragonLight.z);

    float partRaw = vMeta.r;
    float isGoldTwin = stSaturate(vMeta.g);
    float depthMul = vMeta.b;
    float localAlpha = vMeta.a;

    // 顶层一致控制流：先采样龙鳞纹理（鳞尖顺尾指向 -u）
    vec2 bodyScaleUv = vec2(fract(vUv.y * 0.90 + 0.5), fract((1.0 - vUv.x) * 11.2));
    vec2 headScaleUv = vec2(fract(vUv.y * 1.10 + 0.5), fract((1.0 - vUv.x) * 1.25));
    vec4 bodyScaleSamp = (hasScale > 0.5) ? textureLod(Sampler0, bodyScaleUv, 0.0) : vec4(0.65, 0.5, 0.5, 0.5);
    vec4 headScaleSamp = (hasScale > 0.5) ? textureLod(Sampler0, headScaleUv, 0.0) : vec4(0.65, 0.5, 0.5, 0.5);

    if (localAlpha <= 0.004) {
        discard;
    }

    vec3 obsBase, accentCol, secondaryCol, eyeCol, rimCol;
    evalDragonPalette(kGold, fPurple, isGoldTwin, obsBase, accentCol, secondaryCol, eyeCol, rimCol);

    vec3 lightDir = normalize(vec3(lx * 0.65 + 0.25, -ly * 0.55 + 0.38, 0.78));
    float breath = 0.84 + 0.16 * sin(timeSec * 2.6 + isGoldTwin * 2.1);

    // ── PART 0 (partRaw < 0.08)：偏移柔化投射阴影 ──
    if (partRaw < 0.08) {
        float edge = 1.0 - smoothstep(0.14, 1.0, abs(vUv.y));
        float endFade = smoothstep(0.0, 0.05, vUv.x) * (1.0 - smoothstep(0.95, 1.0, vUv.x));
        float a = edge * edge * endFade * localAlpha * 0.66;
        if (a <= 0.003) discard;
        fragColor = vec4(vec3(0.006, 0.002, 0.016) * a, a);
        return;
    }

    // ── PART 1 (0.08..0.22)：深黑曜叠瓦鳞甲龙躯（柱面 3D 受光 + 清晰菱鳞 + 腹甲横板 + 鳞缝流脉） ──
    if (partRaw < 0.22) {
        float u = stSaturate(vUv.x);
        float v = clamp(vUv.y, -1.0, 1.0);
        float absV = abs(v);
        float edgeAA = 1.0 - smoothstep(0.84, 1.0, absV);
        float tailFade = smoothstep(0.0, 0.02, u);
        float a = edgeAA * tailFade * localAlpha;
        if (a <= 0.004) discard;

        float nz = sqrt(max(1.0 - v * v, 0.04));
        vec3 cylN = normalize(vec3(v * 0.88, -0.15 * (1.0 - absV), nz));
        vec2 scNxy = (bodyScaleSamp.gb * 2.0 - vec2(1.0)) * 0.56;
        float scH = bodyScaleSamp.r;
        float scGroove = smoothstep(0.22, 0.86, 1.0 - stSaturate(bodyScaleSamp.a));
        vec3 N = normalize(cylN + vec3(scNxy.x, scNxy.y, 0.0) * (0.46 + 0.35 * smoothstep(-0.30, 0.25, v)));

        // 腹甲区（v < -0.28）：暗黑曜横叠腹板
        float bellyMask = smoothstep(-0.22, -0.62, v);
        float bellyWave = 0.5 + 0.5 * sin(u * 112.0);
        float bellySeg = smoothstep(0.24, 0.86, bellyWave);
        float bellyGroove = 1.0 - smoothstep(0.0, 0.22, bellyWave);

        vec3 scaleAlbedo = obsBase * (0.58 + 0.80 * scH);
        vec3 bellyAlbedo = mix(obsBase * 0.85, secondaryCol * 0.22, 0.40) * (0.68 + 0.50 * bellySeg);
        vec3 albedo = mix(scaleAlbedo, bellyAlbedo, bellyMask);

        float ndl = stSaturate(dot(N, lightDir));
        vec3 H = normalize(lightDir + vec3(0.0, 0.0, 1.0));
        float spec = stSafePow(stSaturate(dot(N, H)), mix(36.0, 56.0, 1.0 - bellyMask));
        float fresnel = stSafePow(1.0 - nz, 2.8);

        vec3 col = albedo * (0.34 + 1.05 * ndl);
        vec3 specTint = mix(vec3(0.72, 0.64, 0.96), vec3(1.00, 0.82, 0.40), max(isGoldTwin, fPurple * 0.45));
        col += specTint * spec * (0.26 + 0.42 * scH) * (1.0 - bellyMask * 0.55);

        float veinFlow = 0.32 + 0.68 * stSafePow(0.5 + 0.5 * sin(u * 13.0 + timeSec * 3.2 - isGoldTwin * 1.9), 2.8);
        float scaleEmit = scGroove * (1.0 - bellyMask) * (0.22 + 0.44 * veinFlow) * (0.65 + 0.45 * smoothstep(0.12, 0.92, u));
        col += accentCol * scaleEmit * (0.48 + 0.32 * pulse);
        col += secondaryCol * (bellyGroove * bellyMask * 0.15 * breath);

        float dorsalRidge = exp(-pow((v - 0.50) / 0.13, 2.0)) * (0.45 + 0.55 * scH);
        vec3 ridgeCol = mix(accentCol, secondaryCol, smoothstep(0.45, 0.92, scH) * (0.28 + 0.52 * max(kGold, fPurple)));
        col += ridgeCol * dorsalRidge * (0.34 + 0.22 * veinFlow);
        col += rimCol * fresnel * (0.32 + 0.20 * (1.0 - bellyMask));
        col += accentCol * (1.0 - smoothstep(0.0, 0.10, u)) * 0.22;

        col *= depthMul;
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── PART 2 (0.22..0.38)：解析距离场东方魔龙首（黑曜骨甲 + 翼状颊棘 + 立体眉弓 + 狭长凤眼） ──
    if (partRaw < 0.38) {
        vec2 p = vUv;
        vec2 q = vec2(p.x, abs(p.y));
        float dHead = evalDragonHeadSdf(p);
        float bodyMask = 1.0 - smoothstep(-0.020, 0.020, dHead);
        float a = bodyMask * localAlpha;
        if (a <= 0.004) discard;

        // 1. 立体骨甲分块与解剖棱脊（深黑曜铠甲板质感，不用密网盖脸）
        float edgeDepth = stSaturate(-dHead / 0.24);
        float dome = sqrt(max(edgeDepth * (2.0 - edgeDepth), 0.06));

        // 中央双坡鼻梁骨脊（额心至鼻端，顶部加 3 枚微隆鼻骨节）
        float noseHalf = mix(0.052, 0.028, smoothstep(-0.18, 0.85, q.x));
        float noseBridge = exp(-pow(q.y / noseHalf, 2.0)) * smoothstep(-0.42, -0.06, q.x) * (1.0 - smoothstep(0.82, 0.92, q.x));
        float noseNodes = (0.72 + 0.28 * sin(q.x * 26.0)) * noseBridge;
        // 吻侧立体上颌骨棱线（收束至鼻端两侧）
        float jawRidge = exp(-pow(sdSeg(q, vec2(0.16, 0.26), vec2(0.84, 0.085)) / 0.044, 2.0));
        // 雄浑怒挑眉骨弓（自鼻梁内角 (0.24, 0.065) 挑向太阳穴 (-0.18, 0.34)）
        float browArch = exp(-pow(sdSeg(q, vec2(0.24, 0.068), vec2(-0.18, 0.34)) / 0.056, 2.0));
        // 颊甲外张骨棘中脊（呼应中央精绘魔龙首）
        float cheekSpine = max(
            exp(-pow(sdSeg(q, vec2(-0.04, 0.25), vec2(-0.56, 0.70)) / 0.044, 2.0)),
            max(
                exp(-pow(sdSeg(q, vec2( 0.14, 0.23), vec2(-0.27, 0.60)) / 0.038, 2.0)),
                exp(-pow(sdSeg(q, vec2(-0.24, 0.22), vec2(-0.74, 0.52)) / 0.036, 2.0))
            )
        );
        // 后颅三叉冠棘中脊
        float crownSpine = max(
            exp(-pow(sdSeg(q, vec2(-0.22, 0.00), vec2(-0.90, 0.00)) / 0.042, 2.0)),
            exp(-pow(sdSeg(q, vec2(-0.26, 0.13), vec2(-0.80, 0.29)) / 0.034, 2.0))
        );

        // 2. 深陷眼窝 + 34 度斜挑狭长发光龙眸（位于眉骨弓下方）
        vec2 eyePos = vec2(0.08, 0.185);
        vec2 de = q - eyePos;
        float uEye = de.x * (-0.829) + de.y * 0.559;
        float vEye = de.x * 0.559 + de.y * 0.829;
        float eyeT = abs(uEye) / 0.122;
        float eyeHalfH = 0.037 * pow(max(1.0 - eyeT * eyeT, 0.0), 0.78);
        float eyeSocket = exp(-pow(length(vec2(uEye / 0.16, vEye / 0.082)), 2.0));
        float eyeFill = (1.0 - smoothstep(eyeHalfH * 0.52, eyeHalfH + 0.009, abs(vEye))) * step(eyeT, 1.0);
        float eyeCore = exp(-pow(uEye / 0.034, 2.0) - pow(vEye / 0.016, 2.0)) * eyeFill;
        float eyeWing = smoothstep(0.05, 0.13, uEye) * (1.0 - smoothstep(0.13, 0.27, uEye)) * exp(-pow(vEye / 0.018, 2.0));

        // 吻端双鼻孔与微燃鼻缝（x ≈ 0.76, y ≈ 0.068）
        vec2 dn = q - vec2(0.76, 0.068);
        float nostril = exp(-pow(length(vec2(dn.x / 0.058, dn.y / 0.022)), 2.0));

        // 3. 立体法线与黑曜铠甲光照（低振幅微鳞浮雕与骨甲高光）
        float sideS = (p.y >= 0.0) ? 1.0 : -1.0;
        float nxSlope = sideS * (0.72 * (1.0 - edgeDepth) + noseBridge * 0.48 + browArch * 0.34);
        float nySlope = -0.24 + browArch * 0.42 - eyeSocket * 0.62 + smoothstep(0.55, 0.90, q.x) * 0.26;
        vec2 scN = (headScaleSamp.gb * 2.0 - vec2(1.0)) * 0.18;
        vec3 N = normalize(vec3(nxSlope + scN.x, nySlope + scN.y, max(0.34, dome)));

        float ndl = stSaturate(dot(N, lightDir));
        vec3 H = normalize(lightDir + vec3(0.0, 0.0, 1.0));
        float spec = stSafePow(stSaturate(dot(N, H)), 52.0);

        // 深炭黑曜甲壳基底（只取极柔和的微浮雕明暗，消除网格涂脸感）
        float armorTex = 0.80 + 0.36 * headScaleSamp.r;
        vec3 shellCol = obsBase * armorTex * (0.50 + 1.18 * ndl);
        // 骨甲深缝暗沟：将眉骨内侧与面颊下陷处压黑增强立体雕刻感
        float cheekShadow = exp(-pow(sdSeg(q, vec2(0.04, 0.30), vec2(-0.28, 0.38)) / 0.09, 2.0));
        shellCol *= (1.0 - eyeSocket * 0.86) * (1.0 - nostril * 0.78) * (1.0 - cheekShadow * 0.42);

        // 骨甲棱脊亮线（冷银紫/古金镶棱，集中在窄骨脊区域）
        vec3 ridgeTint = mix(
            mix(vec3(0.68, 0.50, 0.96), vec3(1.00, 0.78, 0.30), max(kGold, fPurple * 0.82)),
            vec3(1.00, 0.84, 0.38),
            isGoldTwin
        );
        float bevelSum = stSaturate(browArch * 0.92 + noseNodes * 0.78 + cheekSpine * 0.86 + crownSpine * 0.74 + jawRidge * 0.60);
        shellCol += ridgeTint * (bevelSum * (0.16 + 0.36 * ndl) + spec * (0.26 + 0.48 * bevelSum));

        // 细微鳞缝反光（低权重保留暗曜装甲面）
        float scGroove = smoothstep(0.32, 0.90, 1.0 - stSaturate(headScaleSamp.a));
        shellCol += accentCol * scGroove * (1.0 - eyeSocket) * 0.11;

        // 额心狭长菱形龙晶印（x ≈ -0.06, y = 0）
        float gemD = abs((q.x + 0.06) * 0.52) + q.y * 1.72;
        float gemMask = 1.0 - smoothstep(0.030, 0.062, gemD);
        float gemCore = 1.0 - smoothstep(0.0, 0.028, gemD);
        vec3 gemCol = mix(accentCol, secondaryCol, 0.45 + 0.45 * max(kGold, fPurple));
        shellCol = mix(shellCol, gemCol * (1.12 + 0.28 * breath) + vec3(1.0, 0.96, 0.92) * gemCore * 0.48, gemMask);

        // 鼻孔深处微火星
        shellCol += accentCol * nostril * (0.34 * breath);

        // 4. 狭长发光凤眼（深眼眶 + 高饱和虹膜 + 针芒白芯 + 外眼角灵气眼尾）
        float eyeHalo = exp(-pow(length(vec2(uEye / 0.16, vEye / 0.09)), 2.0)) * (0.50 + 0.22 * breath + 0.25 * pulse);
        shellCol += eyeCol * eyeHalo * 0.62;
        shellCol = mix(shellCol, eyeCol * (1.38 + 0.24 * breath), eyeFill);
        shellCol += vec3(1.0, 0.98, 1.0) * (eyeCore * 0.82);
        shellCol += eyeCol * (eyeWing * 0.68 * breath);

        // 5. 外轮廓冷钢/古金钩边（在后颈融合区平滑淡出，使龙首自然衔接入颈部龙鳞不出现贴片断边）
        float neckBlend = smoothstep(-0.84, -0.34, p.x);
        float outlineRim = exp(-pow(dHead / 0.028, 2.0)) * bodyMask * neckBlend;
        shellCol += mix(rimCol, ridgeTint, 0.48) * (outlineRim * 0.54);

        // 后颈末端轻度渐隐融入颈鳞
        float headAlpha = a * smoothstep(-0.92, -0.58, p.x);
        if (headAlpha <= 0.004) discard;
        shellCol *= depthMul;
        fragColor = vec4(stSanitize(shellCol) * headAlpha, headAlpha);
        return;
    }

    // ── PART 3 (0.38..0.52)：立体 S 弯魔龙角（柱面光影 + 骨节环纹 + 锋脊渐亮角尖） ──
    if (partRaw < 0.52) {
        float u = stSaturate(vUv.x);
        float v = clamp(vUv.y, -1.0, 1.0);
        float edgeAA = 1.0 - smoothstep(0.76, 1.0, abs(v));
        float a = edgeAA * localAlpha;
        if (a <= 0.004) discard;

        float nz = sqrt(max(1.0 - v * v, 0.08));
        float ringWave = 0.5 + 0.5 * sin(u * 34.0);
        float ringBump = smoothstep(0.22, 0.85, ringWave) * (1.0 - u * 0.52);
        vec3 N = normalize(vec3(v * 0.82, (ringBump - 0.5) * 0.36, nz));
        float ndl = stSaturate(dot(N, lightDir));
        vec3 H = normalize(lightDir + vec3(0.0, 0.0, 1.0));
        float spec = stSafePow(stSaturate(dot(N, H)), 46.0);

        vec3 hornRoot = obsBase * 1.45 + rimCol * 0.10;
        vec3 hornMid  = mix(vec3(0.24, 0.16, 0.38), vec3(0.46, 0.30, 0.14), max(kGold, fPurple * 0.68));
        vec3 hornTip  = mix(mix(vec3(0.76, 0.44, 1.00), vec3(1.00, 0.82, 0.36), max(kGold, fPurple)), vec3(1.00, 0.86, 0.42), isGoldTwin);
        vec3 baseC = mix(hornRoot, hornMid, smoothstep(0.0, 0.42, u));
        baseC = mix(baseC, hornTip, smoothstep(0.40, 0.96, u));

        vec3 col = baseC * (0.48 + 0.80 * ndl) * (0.86 + 0.24 * ringBump);
        float crest = exp(-pow((v - 0.34) / 0.26, 2.0));
        col += hornTip * (spec * 0.54 + crest * (0.18 + 0.26 * u) + smoothstep(0.68, 1.0, u) * 0.24 * breath);
        col *= depthMul;
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── PART 4a (0.52..0.60)：锋锐后掠骨棘 × 弧凹半透膜连贯背鳍带（vUv.x=沿龙身0..1, vUv.y=鳍根0..鳍缘1） ──
    if (partRaw < 0.60) {
        float u = stSaturate(vUv.x);
        float h = stSaturate(vUv.y);
        // 沿龙脊向后斜掠的骨刺坐标（越往鳍尖越向尾方向 -u 偏移，呈现猎猎后掠流线感）
        float sweptPhase = u * 34.0 + h * 1.15;
        float cell = fract(sweptPhase);
        float cellId = floor(sweptPhase);
        // 高低错落的有机背棘高度变化（打破单调机械锯齿感）
        float vary = 0.78 + 0.22 * sin(cellId * 1.73 + 0.5) + 0.14 * sin(u * 13.0 - timeSec * 3.8 + isGoldTwin * 2.0);
        float envEnd = smoothstep(0.015, 0.12, u) * (1.0 - smoothstep(0.84, 0.965, u));

        // 骨刺尖锋（集中在 cell≈0.18）+ 刺间向内弧凹的薄翼鳍膜
        float spineCore = exp(-pow((cell - 0.18) / mix(0.11, 0.045, h), 2.0));
        float spineH = clamp(vary * envEnd, 0.0, 1.0);
        // 刺间薄膜呈弧形下凹（蝙蝠/魔龙鳍状弯月弧）
        float webArc = 0.34 + 0.66 * pow(abs(cell - 0.58) / 0.42, 1.65);
        float webH = clamp(spineH * webArc * 0.78, 0.0, 1.0);

        float spineMask = spineCore * (1.0 - smoothstep(spineH - 0.08, spineH + 0.03, h)) * smoothstep(0.0, 0.06, h);
        float webMask = (1.0 - smoothstep(webH - 0.10, webH + 0.03, h)) * smoothstep(0.0, 0.08, h);
        float a = stSaturate(max(spineMask * 0.96, webMask * (0.56 - h * 0.28))) * localAlpha;
        if (a <= 0.004) discard;

        vec3 rootCol = obsBase * 1.25;
        vec3 tipCol = mix(accentCol, secondaryCol, smoothstep(0.28, 0.92, h) * (0.28 + 0.62 * max(kGold, fPurple)));
        vec3 webCol = mix(rootCol, tipCol * 0.72, smoothstep(0.05, 0.80, h));
        vec3 spineCol = mix(obsBase * 1.6 + rimCol * 0.25, tipCol * (1.12 + 0.22 * breath), smoothstep(0.18, 0.88, h));
        vec3 col = mix(webCol, spineCol, stSaturate(spineMask * 1.15));
        // 薄膜弧凹外缘极微细亮边
        float webRim = exp(-pow((h - webH * 0.92) / 0.08, 2.0)) * webMask;
        col += tipCol * webRim * 0.32;
        col *= depthMul;
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── PART 4b (0.60..0.68)：独立流焰羽簇（腮后火焰鬃毛 / 肘毛 / 三叉尾鳍） ──
    if (partRaw < 0.68) {
        float u = stSaturate(vUv.x);
        float absV = abs(clamp(vUv.y, -1.0, 1.0));
        float featherShape = 1.0 - smoothstep(0.40, 1.0, absV + u * 0.24);
        float tipSoft = 1.0 - smoothstep(0.72, 1.0, u);
        float a = featherShape * tipSoft * localAlpha;
        if (a <= 0.004) discard;

        float spineAxis = exp(-pow(absV / 0.22, 2.0));
        float shimmer = 0.72 + 0.28 * sin(u * 10.0 - timeSec * 4.0 + isGoldTwin * 2.0);
        vec3 rootCol = obsBase * 1.40;
        vec3 tipCol = mix(accentCol, secondaryCol, smoothstep(0.32, 0.92, u) * (0.28 + 0.58 * max(kGold, fPurple)));
        vec3 col = mix(rootCol, tipCol * (0.94 + 0.24 * shimmer), smoothstep(0.10, 0.80, u));
        col += tipCol * spineAxis * (0.36 + 0.22 * breath);
        col *= depthMul;
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── PART 5 (0.68..0.82)：飘逸灵气龙须 & 尾流光丝（绸缎核亮 + 柔光外晕） ──
    if (partRaw < 0.82) {
        float u = stSaturate(vUv.x);
        float absV = abs(clamp(vUv.y, -1.0, 1.0));
        float core = exp(-pow(absV / 0.28, 2.0));
        float halo = exp(-pow(absV / 0.76, 2.0)) * 0.36;
        float lenFade = smoothstep(0.0, 0.05, u) * (1.0 - smoothstep(0.45, 1.0, u));
        float a = stSaturate((core + halo) * lenFade * localAlpha);
        if (a <= 0.004) discard;

        vec3 baseWh = mix(accentCol, secondaryCol, 0.30 + 0.52 * max(kGold, fPurple));
        vec3 col = mix(baseWh, vec3(1.0, 0.96, 1.0), core * 0.44) * (0.92 + 0.18 * breath);
        col *= depthMul;
        fragColor = vec4(stSanitize(col) * a, a);
        return;
    }

    // ── PART 6 (>= 0.82)：柔和解析圆形龙烬微火 ──
    {
        vec2 p = vUv * 2.0 - vec2(1.0);
        float d = length(p);
        if (d >= 1.0) discard;
        float fall = (1.0 - d);
        float glow = fall * fall;
        float core = exp(-d * d * 8.0);
        float a = glow * localAlpha;
        if (a <= 0.004) discard;
        vec3 baseC = mix(accentCol, secondaryCol, isGoldTwin);
        vec3 col = mix(baseC, vec3(1.0, 0.97, 0.90), core * 0.65) * 1.15;
        fragColor = vec4(stSanitize(col) * a, a);
    }
}
