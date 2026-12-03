// 无尽贪婪（Avaritia / Re-Avaritia）视角跟随星空纯 GLSL 复刻库（零外部贴图 · GLSL 150）
// 完整还原 16 层随机轴旋转球面投影、16×16 像素风星芒/星系位掩码图集、呼吸深空底色与相机视角耦合。

#define ST_AV_PI 3.14159265358979323846
#define ST_AV_TAU 6.28318530717958647692

// 将 Avaritia 10 张 16×16 星空精灵图（cosmic_0 ~ cosmic_9）首帧量化为 2-bit 亮度（每行 1 个 uint）
const uint ST_AVARITIA_SPRITES[160] = uint[160](
    // cosmic_0: 小十字星
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000800u, 0x00000c00u, 0x0000bf80u, 0x00000c00u,
    0x00000800u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    // cosmic_1: 三点散星
    0x00000000u, 0x00000000u, 0x00000000u, 0x03000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000c00u,
    0x00000000u, 0x00000000u, 0x000c0000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    // cosmic_2: 八芒微星
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00040000u, 0x01041000u, 0x00484000u, 0x002a0000u,
    0x016a5000u, 0x002a0000u, 0x00484000u, 0x01081000u, 0x00040000u, 0x00040000u, 0x00000000u, 0x00000000u,
    // cosmic_3: 四点散星
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000030u, 0x00000000u, 0x00000000u, 0x00c00000u, 0x000000c0u,
    0x00000000u, 0x00000000u, 0x00003000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    // cosmic_4: 小斜叉星
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00808000u,
    0x00220000u, 0x000c0000u, 0x00220000u, 0x00808000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    // cosmic_5: 三点远星
    0x00000000u, 0x00000000u, 0x00000000u, 0x03000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    0x00000000u, 0x00300000u, 0x00000000u, 0x00000030u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    // cosmic_6: 双臂螺旋星系
    0x00000000u, 0x00000000u, 0x00140000u, 0x00060000u, 0x00028000u, 0x0003d010u, 0x001be050u, 0x00bffe80u,
    0x02bffe00u, 0x050be400u, 0x0407c000u, 0x00028000u, 0x00009000u, 0x00001400u, 0x00000000u, 0x00000000u,
    // cosmic_7: 大八芒十字星芒
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00002000u, 0x00002000u, 0x00083080u, 0x00033300u,
    0x00003000u, 0x00afffe8u, 0x00003000u, 0x00033300u, 0x00083080u, 0x00002000u, 0x00002000u, 0x00000000u,
    // cosmic_8: 双点微星
    0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000c00u, 0x00000000u,
    0x000c0000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u, 0x00000000u,
    // cosmic_9: 四臂涡旋星系
    0x00014000u, 0x00009000u, 0x0190a040u, 0x06aa2490u, 0x000ff8a0u, 0x01aff890u, 0x1affff80u, 0x68ffff81u,
    0x42ffff29u, 0x02ffffa4u, 0x062ffa40u, 0x0a2ff000u, 0x0618aa90u, 0x010a0640u, 0x00060000u, 0x00014000u
);

float stAvaritiaCosmicSprite(int symbol, vec2 tileUv) {
    int sym = clamp(symbol, 0, 9);
    int px = clamp(int(floor(tileUv.x * 16.0)), 0, 15);
    int py = clamp(int(floor(tileUv.y * 16.0)), 0, 15);
    uint row = ST_AVARITIA_SPRITES[sym * 16 + py];
    uint q = (row >> uint(px * 2)) & 3u;
    if (q == 0u) {
        return 0.0;
    }
    if (q == 1u) {
        return 0.30;
    }
    if (q == 2u) {
        return 0.64;
    }
    return 1.0;
}

mat3 stAvaritiaRotMat3(vec3 axis, float angle) {
    vec3 a = normalize(axis);
    float s = sin(angle);
    float c = cos(angle);
    float oc = 1.0 - c;
    return mat3(
        oc * a.x * a.x + c,        oc * a.x * a.y - a.z * s,  oc * a.z * a.x + a.y * s,
        oc * a.x * a.y + a.z * s,  oc * a.y * a.y + c,        oc * a.y * a.z - a.x * s,
        oc * a.z * a.x - a.y * s,  oc * a.y * a.z + a.x * s,  oc * a.z * a.z + c
    );
}

// 构造随相机视角平滑转动（含原地转头无万向节锁）+ 3D 视差偏移的球面采样方向
vec3 stAvaritiaViewRay(vec3 worldRd, mat4 invView, float viewCouple, vec3 parallaxOffset) {
    vec3 dir = normalize(worldRd + parallaxOffset);

    // 用相机右向轴 camRight.xz 提取偏航角，即使垂直 -90° 俯视地面陨坑也绝无万向节奇点
    vec3 camRight = (invView * vec4(1.0, 0.0, 0.0, 0.0)).xyz;
    vec3 camFwd   = (invView * vec4(0.0, 0.0, -1.0, 0.0)).xyz;
    float camYaw = stSafeAtan(camRight.z, camRight.x) * viewCouple;
    float camPitch = asin(clamp(camFwd.y, -1.0, 1.0)) * viewCouple;

    float sb = sin(camPitch);
    float cb = cos(camPitch);
    dir = normalize(vec3(dir.x, dir.y * cb - dir.z * sb, dir.y * sb + dir.z * cb));

    float sa = sin(-camYaw);
    float ca = cos(-camYaw);
    dir = normalize(vec3(dir.z * sa + dir.x * ca, dir.y, dir.z * ca - dir.x * sa));
    return dir;
}

// 复刻 Avaritia / Re-Avaritia 16 层随机轴旋转球面星空，拆分线性深空底色（outBgLin）与高能星图前景（outStarsLin）
void stEvalAvaritiaCosmic(
    vec3 cosmicDir,
    float timeSec,
    float externalScale,
    float phase,
    float starGain,
    out vec3 outBgLin,
    out vec3 outStarsLin
) {
    vec3 dir = normalize(cosmicDir);
    float avTime = timeSec * 20.0;
    float safeScale = max(externalScale, 0.05);
    float oneOverScale = 1.0 / safeScale;
    int uvtiles = 16;

    // 深邃极夜星渊底色（400 tick 呼吸脉动，纯正深空靛蓝，彻底压除浅绿灰雾感）
    float pulse = mod(avTime, 400.0) / 400.0;
    vec3 bgSrgb = vec3(
        0.012 + 0.014 * phase,
        0.042 + 0.022 * sin(pulse * ST_AV_TAU),
        0.135 + 0.038 * cos(pulse * ST_AV_TAU)
    );
    outBgLin = stSrgbToLinear(stSaturate3(bgSrgb)) * 0.65;
    outStarsLin = vec3(0.0);

    vec3 cCyan   = stPhaseNebulaCyan(phase);
    vec3 cViolet = stPhaseNebulaViolet(phase);
    vec3 cGold   = stPhaseAstroGold(phase);
    vec3 cWhite  = stPhaseStarWhite(phase);

    for (int i = 0; i < 16; i++) {
        int mult = 16 - i;

        int j = i + 7;
        float rand1 = float(j * j * 4321 + j * 8) * 2.0;
        int k = j + 1;
        float rand2 = float(k * k * k * 239 + k * 37) * 3.6;
        float rand3 = rand1 * 347.4 + rand2 * 63.4;

        vec3 axis = normalize(vec3(sin(rand1), sin(rand2), cos(rand3)));
        vec3 ray = dir * stAvaritiaRotMat3(axis, mod(rand3, ST_AV_TAU));

        float rawu = 0.5 + (stSafeAtan(ray.z, ray.x) / ST_AV_TAU);
        float rawv = 0.5 + (asin(clamp(ray.y, -0.9999, 0.9999)) / ST_AV_PI);

        float scale = float(mult) * 0.5 + 2.75;
        float u = rawu * scale * safeScale;
        float v = (rawv + avTime * 0.0002 * oneOverScale) * scale * 0.6 * safeScale;

        int tu = int(mod(floor(u * float(uvtiles)), float(uvtiles)));
        int tv = int(mod(floor(v * float(uvtiles)), float(uvtiles)));

        // 继承 Re-Avaritia 整数位运算格子哈希，规避浮点 sin 跨显卡闪烁
        int position = ((171 * tu) + (489 * tv) + (303 * (i + 31)) + 17209) ^ 10;
        int symbol = int(mod(float(abs(position)), 101.0));

        if (symbol >= 0 && symbol < 10) {
            int rotation = (tu * tu + tu + 3 + tv * i) & 7;
            bool flip = false;
            if (rotation >= 4) {
                rotation -= 4;
                flip = true;
            }

            float ru = clamp(fract(u) * float(uvtiles) - float(tu), 0.0, 1.0);
            float rv = clamp(fract(v) * float(uvtiles) - float(tv), 0.0, 1.0);
            if (flip) {
                ru = 1.0 - ru;
            }

            float oru = ru;
            float orv = rv;
            if (rotation == 1) {
                oru = 1.0 - rv;
                orv = ru;
            } else if (rotation == 2) {
                oru = 1.0 - ru;
                orv = 1.0 - rv;
            } else if (rotation == 3) {
                oru = rv;
                orv = 1.0 - ru;
            }

            float texVal = stAvaritiaCosmicSprite(symbol, vec2(oru, orv));
            if (texVal > 0.001) {
                float poleFade = 1.0 - smoothstep(0.15, 0.48, abs(rawv - 0.5));
                float shimmer = 0.86 + 0.14 * sin(timeSec * 2.8 + float(tu * 7 + tv * 13 + i * 5));
                float depthWeight = 0.45 + (1.0 / float(mult));
                float a = texVal * depthWeight * poleFade * shimmer;

                // 校准为无尽星空纯正色板（皇家深蓝 / 切伦科夫冰青 / 炽星白 / 极少量前景星金），彻底剔除浅绿灰紫
                float huePick = mod(rand1 * 0.37 + rand2 * 0.19, 1.0);
                vec3 starLin = mix(cViolet, cCyan, smoothstep(0.15, 0.72, huePick));
                starLin = mix(starLin, cWhite, smoothstep(0.55, 0.96, texVal * (0.6 + 0.4 * (1.0 - float(i) / 15.0))));
                if (i <= 2 && huePick > 0.88) {
                    starLin = mix(starLin, cGold, 0.45);
                }
                outStarsLin += starLin * (a * starGain);
            }
        }
    }

    outStarsLin = max(stSanitize(outStarsLin), vec3(0.0));
}
