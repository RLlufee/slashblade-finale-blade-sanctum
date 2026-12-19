// =================================================================================================
// 湮灭之刃 3.0 终极 SA「空间破碎·万象裂隙」公共 GLSL 数学与色板库（OpenGL 3.2 Core / GLSL 150）
// 约定：零 #moj_import 嵌套，需由调用方先引入 st_common.glsl。
// 严格遵循原画 annihilation_blade.png 100% 冷靛宇宙色板（0% 暖金）与纯黑瓷白蓝图色域分治。
// =================================================================================================

// ─── 100% 原画冷靛宇宙色板（线性 HDR 空间） ───
const vec3 AB_SA_ABYSS      = vec3(0.004, 0.010, 0.036); // #03081C 极夜渊蓝
const vec3 AB_SA_ROYAL      = vec3(0.028, 0.145, 0.560); // #123EA8 皇家深空蓝
const vec3 AB_SA_INDIGO     = vec3(0.160, 0.055, 0.780); // #5C2EE8 电光靛紫
const vec3 AB_SA_CYAN       = vec3(0.045, 0.780, 1.000); // #32E6FF 空间冰青
const vec3 AB_SA_SILVER     = vec3(0.620, 0.800, 1.000); // #C8E2FF 铂银冷星白
const vec3 AB_SA_MAGENTA    = vec3(0.840, 0.060, 0.680); // #E83CD8 极克制裂界洋红
const vec3 AB_SA_STAR_WHITE = vec3(0.950, 0.985, 1.000); // 炽冷星白

// ─── 100% 纯黑白蓝图色板（0% 杂色 / 0% 色散） ───
const vec3 AB_SA_BP_INK     = vec3(0.002, 0.002, 0.003); // 纯黑墨底
const vec3 AB_SA_BP_PAPER   = vec3(0.945, 0.972, 1.000); // 瓷白线稿
const vec3 AB_SA_BP_SILVER  = vec3(0.460, 0.540, 0.660); // 苍银刻线

vec2 abSaHash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

vec3 abSaHash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

// 2D 精确 Voronoi 碎镜拓扑：返回 x=到最近碎镜边界距离, y=细胞哈希ID, zw=当前碎镜中心偏移
vec4 abSaVoronoiShards(vec2 p, float jitter) {
    vec2 n = floor(p);
    vec2 f = fract(p);

    vec2 mr = vec2(0.0);
    vec2 mg = vec2(0.0);
    float md = 8.0;
    float bestId = 0.0;

    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 o = 0.5 + (abSaHash22(n + g) - 0.5) * jitter;
            vec2 r = g + o - f;
            float d = dot(r, r);
            if (d < md) {
                md = d;
                mr = r;
                mg = g;
                bestId = fract(sin(dot(n + g, vec2(127.1, 311.7))) * 43758.5453);
            }
        }
    }

    float edgeDist = 8.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = mg + vec2(float(i), float(j));
            vec2 o = 0.5 + (abSaHash22(n + g) - 0.5) * jitter;
            vec2 r = g + o - f;
            vec2 diff = r - mr;
            float len2 = dot(diff, diff);
            if (len2 > 1.0e-5) {
                edgeDist = min(edgeDist, dot(0.5 * (mr + r), diff * inversesqrt(len2)));
            }
        }
    }
    return vec4(edgeDist, bestId, mr.x, mr.y);
}

// 3D 空间刚体 Voronoi 划分（供多块地形浮空错位与碎星岩块求值）：返回 x=边界距, y=块ID, z=中心距
vec3 abSaVoronoi3D(vec3 p) {
    vec3 n = floor(p);
    vec3 f = fract(p);
    vec3 mr = vec3(0.0);
    vec3 mg = vec3(0.0);
    float md = 8.0;
    float id = 0.0;
    for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec3 g = vec3(float(x), float(y), float(z));
                vec3 o = 0.14 + 0.72 * abSaHash33(n + g);
                vec3 r = g + o - f;
                float d = dot(r, r);
                if (d < md) {
                    md = d;
                    mr = r;
                    mg = g;
                    id = abSaHash33(n + g + vec3(7.13, 19.7, 3.31)).x;
                }
            }
        }
    }
    float edge = 8.0;
    for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec3 g = mg + vec3(float(x), float(y), float(z));
                vec3 o = 0.14 + 0.72 * abSaHash33(n + g);
                vec3 r = g + o - f;
                vec3 diff = r - mr;
                float len2 = dot(diff, diff);
                if (len2 > 1.0e-5) {
                    edge = min(edge, dot(0.5 * (mr + r), diff * inversesqrt(len2)));
                }
            }
        }
    }
    return vec3(edge, id, sqrt(max(md, 0.0)));
}

// 3×2 WorldCapture 立方图集高精度方向采样（严格对齐 WorldCapture.java 布局 + 半纹素防渗边）
vec4 abSaSampleWorldCapture(sampler2D atlas, vec3 dir, float faceSize) {
    vec3 d = normalize(dir + vec3(1.0e-6));
    vec3 a = abs(d);
    vec2 localUv;
    int faceIdx;
    if (a.x >= a.y && a.x >= a.z) {
        if (d.x > 0.0) {
            faceIdx = 0; // +X
            localUv = vec2(-d.z, d.y) / max(a.x, 1.0e-5);
        } else {
            faceIdx = 1; // -X
            localUv = vec2(d.z, d.y) / max(a.x, 1.0e-5);
        }
    } else if (a.y >= a.x && a.y >= a.z) {
        if (d.y > 0.0) {
            faceIdx = 2; // +Y
            localUv = vec2(d.x, -d.z) / max(a.y, 1.0e-5);
        } else {
            faceIdx = 3; // -Y
            localUv = vec2(d.x, d.z) / max(a.y, 1.0e-5);
        }
    } else {
        if (d.z > 0.0) {
            faceIdx = 4; // +Z
            localUv = vec2(d.x, d.y) / max(a.z, 1.0e-5);
        } else {
            faceIdx = 5; // -Z
            localUv = vec2(-d.x, d.y) / max(a.z, 1.0e-5);
        }
    }
    vec2 uv01 = localUv * 0.5 + 0.5;
    float pad = 0.75 / max(faceSize, 16.0);
    uv01 = clamp(uv01, vec2(pad), vec2(1.0 - pad));
    float col = float(faceIdx % 3);
    float row = float(faceIdx / 3);
    vec2 atlasUv = vec2((col + uv01.x) / 3.0, (row + uv01.y) / 2.0);
    return stSanitize4(textureLod(atlas, atlasUv, 0.0));
}

// 线段 2D 最短距离
float abSaSegDist2D(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

// 4D 超立方体（Tesseract）2D 屏幕投影线框场：返回 (最近棱距, W轴桥接棱掩码)
vec2 abSaTesseractField(vec2 p, float t, float scale) {
    float a1 = t * 0.62;
    float a2 = t * 0.43;
    float a3 = t * 0.29;
    float c1 = cos(a1), s1 = sin(a1);
    float c2 = cos(a2), s2 = sin(a2);
    float c3 = cos(a3), s3 = sin(a3);

    vec2 proj[16];
    for (int i = 0; i < 16; i++) {
        vec4 v = vec4(
            ((i & 1) != 0) ? 1.0 : -1.0,
            ((i & 2) != 0) ? 1.0 : -1.0,
            ((i & 4) != 0) ? 1.0 : -1.0,
            ((i & 8) != 0) ? 1.0 : -1.0
        );
        // XW 平面 4D 旋转
        vec2 xw = vec2(v.x * c1 - v.w * s1, v.x * s1 + v.w * c1);
        v.x = xw.x; v.w = xw.y;
        // YZ 平面旋转
        vec2 yz = vec2(v.y * c2 - v.z * s2, v.y * s2 + v.z * c2);
        v.y = yz.x; v.z = yz.y;
        // XZ 慢旋
        vec2 xz = vec2(v.x * c3 - v.z * s3, v.x * s3 + v.z * c3);
        v.x = xz.x; v.z = xz.y;

        float wPersp = 1.0 / (2.55 - v.w * 0.62);
        vec3 p3 = v.xyz * wPersp;
        float zPersp = 1.0 / (2.75 - p3.z * 0.55);
        proj[i] = p3.xy * (zPersp * scale);
    }

    float minD = 9.0;
    float minW = 9.0;
    for (int i = 0; i < 16; i++) {
        if ((i & 1) == 0) minD = min(minD, abSaSegDist2D(p, proj[i], proj[i | 1]));
        if ((i & 2) == 0) minD = min(minD, abSaSegDist2D(p, proj[i], proj[i | 2]));
        if ((i & 4) == 0) minD = min(minD, abSaSegDist2D(p, proj[i], proj[i | 4]));
        if ((i & 8) == 0) {
            float dw = abSaSegDist2D(p, proj[i], proj[i | 8]);
            minD = min(minD, dw);
            minW = min(minW, dw);
        }
    }
    float wMask = 1.0 - smoothstep(0.0, 0.008, minW - minD);
    return vec2(minD, wMask);
}

// 极夜冷靛深空针尖星海（0% 暖金，保留深渊负空间呼吸感）
vec3 abSaDeepStarfield(vec3 dir, float timeSec) {
    vec3 d = normalize(dir + vec3(1.0e-6));
    vec3 col = AB_SA_ABYSS * 0.85;

    // 柔和极夜银河冷靛尘带
    float band = exp(-pow(d.y * 1.4 + d.x * 0.55, 2.0) * 3.8);
    float n1 = stFbm2(vec2(atan(d.z, d.x) * 2.2, d.y * 4.5) + vec2(timeSec * 0.015, 0.0));
    float n2 = stFbm2(vec2(atan(d.z, d.x) * 5.0 + n1 * 1.4, d.y * 8.0 - n1));
    col += mix(AB_SA_ROYAL, AB_SA_INDIGO, n2) * (band * smoothstep(0.32, 0.85, n1) * 0.24);

    // 双层稀疏针尖锐星
    vec3 p1 = floor(d * 110.0);
    vec3 h1 = abSaHash33(p1);
    if (h1.x > 0.968) {
        vec3 f1 = fract(d * 110.0) - (0.2 + 0.6 * h1);
        float star = exp(-dot(f1, f1) * 145.0);
        float tw = 0.72 + 0.28 * sin(timeSec * (2.5 + h1.y * 4.0) + h1.z * 31.4);
        vec3 sCol = mix(AB_SA_CYAN, AB_SA_SILVER, h1.y);
        col += sCol * (star * tw * 1.85);
    }

    vec3 p2 = floor(d * 48.0);
    vec3 h2 = abSaHash33(p2 + vec3(13.7));
    if (h2.x > 0.985) {
        vec3 f2 = fract(d * 48.0) - (0.25 + 0.5 * h2);
        float star = exp(-dot(f2, f2) * 190.0);
        vec3 sCol = mix(AB_SA_SILVER, AB_SA_STAR_WHITE, h2.z);
        col += sCol * (star * 2.60);
    }
    return col;
}
