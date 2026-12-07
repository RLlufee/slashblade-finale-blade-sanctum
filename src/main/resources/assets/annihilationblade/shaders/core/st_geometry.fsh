#version 150

#moj_import <annihilationblade:st_common.glsl>

// 星穹引擎原生线性 HDR 几何着色器（与旧 fx_world.fsh 彻底解耦，17/17 全 FxGeometry.Style 完整覆盖）：
//  - 顶点色经精确 IEC stSrgbToLinear 转入线性空间，彻底消灭双重 Gamma 导致的暗部浮灰与冰青/电紫洗白；
//  - 支持 HDR 加法发光层（FxBlendMode = 0）与预乘 Alpha 深空暗部本体层（FxBlendMode = 1）；
//  - 全部 pow/atan/normalize 严格走安全封装，导数均在 discard 之前求取，杜绝 NaN 与驱动未定义行为。
uniform sampler2D Sampler0; // 共享 R32F 场景深度
uniform sampler2D Sampler1; // 无缝流场噪声贴图（R=fBm云雾, G=Worley脊线, BA=旋度偏移）
uniform sampler2D Sampler2; // 3D 物理浮雕法阵 RGBA32F ReliefMeta（r=最近命中距离, g=透射率）
uniform mat4 ProjMat;
uniform vec2 FxOutSize;
uniform vec4 FxReliefParams; // xy=reliefUvMax, z=hasRelief(>0.5), w=0
uniform float FxStyle;
uniform float FxEmission;
uniform float FxSoft;
uniform float FxTime;
uniform vec4 FxParams;
uniform vec4 FxOccluder;
uniform vec4 FxGeoCenter;
uniform float FxBlendMode;

in vec4 vertexColor;
in vec2 texCoord0;
in float viewDistance;
in vec3 relativePos;

out vec4 fragColor;

vec3 gFaceNormal = vec3(0.0, 1.0, 0.0);
float gRadialWidth = 0.002;
float gCurtainWidth = 0.01;
vec3 gLinColor = vec3(1.0);

float stLinearDepth(float depth) {
    float ndc = depth * 2.0 - 1.0;
    return ProjMat[3][2] / (ndc + ProjMat[2][2]);
}

float stDepthMask() {
    ivec2 dim = textureSize(Sampler0, 0);
    ivec2 coord = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dim - ivec2(1));
    float depth = texelFetch(Sampler0, coord, 0).r;
    float scene = depth >= 0.9999 ? 1.0e6 : stLinearDepth(depth);
    float diff = scene - viewDistance;
    if (FxSoft <= 0.0) {
        return diff > -(0.03 + viewDistance * 0.002) ? 1.0 : 0.0;
    }
    return clamp(diff / FxSoft, 0.0, 1.0);
}

// 3D 物理浮雕法阵真实前后穿孔遮挡：光柱/剑气位于立体管壁后方时自动按透射率淡隐
float stReliefMask() {
    if (FxReliefParams.z < 0.5) {
        return 1.0;
    }
    vec2 screenUv = clamp(gl_FragCoord.xy / max(FxOutSize, vec2(1.0)), vec2(0.0005), vec2(0.9995));
    vec2 safeMax = clamp(FxReliefParams.xy, vec2(0.05), vec2(1.0));
    vec2 rUv = clamp(screenUv * safeMax, vec2(0.0005), max(vec2(0.0005), safeMax - vec2(0.0005)));
    vec4 meta = texture(Sampler2, rUv);
    if (meta.r >= 5.0e5) {
        return 1.0;
    }
    float fragDist = length(relativePos);
    float behind = smoothstep(meta.r - 0.12, meta.r + 0.16, fragDist);
    return mix(1.0, stSaturate(meta.g), behind);
}

float stOccluderMask() {
    if (FxOccluder.w <= 0.0) {
        return 1.0;
    }
    float fragDist = length(relativePos);
    vec3 rd = relativePos / max(fragDist, 1.0e-4);
    float tc = dot(FxOccluder.xyz, rd);
    if (tc <= 0.0) {
        return 1.0;
    }
    float dRay = length(FxOccluder.xyz - rd * tc);
    float r = FxOccluder.w;
    float entry = tc - sqrt(max(r * r - dRay * dRay, 0.0));
    if (fragDist <= entry) {
        return 1.0;
    }
    return smoothstep(r * 0.96, r * 1.03, dRay);
}

vec3 stSurfaceNormal() {
    if (FxGeoCenter.w > 0.5) {
        vec3 delta = relativePos - FxGeoCenter.xyz;
        float len2 = dot(delta, delta);
        if (len2 > 1.0e-10) {
            return delta * inversesqrt(len2);
        }
    }
    return gFaceNormal;
}

vec3 stSafeViewDir(vec3 relPos) {
    float len2 = dot(relPos, relPos);
    return len2 > 1.0e-8 ? (-relPos * inversesqrt(len2)) : vec3(0.0, 0.0, -1.0);
}

vec2 stSampleFlow(vec2 uv, float speed) {
    float t = FxTime * speed;
    vec4 fastSample = texture(Sampler1, fract(vec2(uv.x * 2.0 + t * 0.42, uv.y * 0.85 - t * 0.65)));
    vec4 slowSample = texture(Sampler1, fract(vec2(uv.x * 1.0 - t * 0.18, uv.y * 1.45 - t * 0.28)));
    vec2 v1 = fastSample.ba * 2.0 - 1.0;
    vec2 v2 = slowSample.ba * 2.0 - 1.0;
    return v1 * 0.085 + v2 * 0.055;
}

float stAaLine(float dist, float halfWidth, float aa) {
    return 1.0 - smoothstep(halfWidth, halfWidth + aa, abs(dist));
}

float stSeg2(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

float stDot2(vec2 v) {
    return dot(v, v);
}

float stSdHeart(vec2 p) {
    p.x = abs(p.x);
    if (p.y + p.x > 1.0) {
        return sqrt(stDot2(p - vec2(0.25, 0.75))) - 0.35355339;
    }
    return sqrt(min(stDot2(p - vec2(0.0, 1.0)), stDot2(p - 0.5 * max(p.x + p.y, 0.0)))) * sign(p.x - p.y);
}

float stSdStar5(vec2 p, float r, float rf) {
    const vec2 k1 = vec2(0.809016994375, -0.587785252292);
    const vec2 k2 = vec2(-0.809016994375, -0.587785252292);
    p.x = abs(p.x);
    p -= 2.0 * max(dot(k1, p), 0.0) * k1;
    p -= 2.0 * max(dot(k2, p), 0.0) * k2;
    p.x = abs(p.x);
    p.y -= r;
    vec2 ba = rf * vec2(-k1.y, k1.x) - vec2(0.0, 1.0);
    float h = clamp(dot(p, ba) / max(dot(ba, ba), 1.0e-6), 0.0, r);
    return length(p - ba * h) * sign(p.y * ba.x - p.x * ba.y);
}

float stSdPolygon(vec2 p, float r, float n, float phase) {
    float a = stSafeAtan(p.y, p.x) + phase;
    float sector = ST_TAU / max(n, 3.0);
    float local = mod(a + sector * 0.5, sector) - sector * 0.5;
    float apothem = r * cos(ST_PI / max(n, 3.0));
    return length(p) * cos(local) - apothem;
}

float stFilamentWave(float coord, float width, float feather) {
    float d = abs(fract(coord) - 0.5);
    float core = 1.0 - smoothstep(width, width + feather, d);
    float halo = 1.0 - smoothstep(width * 2.4, width * 2.4 + feather * 2.2, d);
    return max(core, halo * 0.36);
}

float stRuneGlyph(vec2 local, float h, float aa) {
    float strokes = 0.0;
    vec2 grid[9] = vec2[9](
        vec2(-1.0, -1.0), vec2(0.0, -1.0), vec2(1.0, -1.0),
        vec2(-1.0,  0.0), vec2(0.0,  0.0), vec2(1.0,  0.0),
        vec2(-1.0,  1.0), vec2(0.0,  1.0), vec2(1.0,  1.0)
    );
    for (int i = 0; i < 3; i++) {
        float ha = stHash11(h * 91.7 + float(i) * 13.1);
        float hb = stHash11(h * 37.3 + float(i) * 7.9 + 1.0);
        int ia = int(ha * 8.999);
        int ib = (ia + 1 + int(hb * 7.999)) % 9;
        float d = stSeg2(local, grid[ia], grid[ib]);
        strokes = max(strokes, stAaLine(d, 0.16, aa * 6.0));
    }
    return strokes;
}

float stRuneBand(float angle, float r, float inner, float outer, float count, float seed, float aa) {
    if (r < inner || r > outer) {
        return 0.0;
    }
    float t = angle / ST_TAU * count;
    float sector = floor(t);
    float sa = fract(t) * 2.0 - 1.0;
    float rb = (r - inner) / max(outer - inner, 1.0e-4) * 2.0 - 1.0;
    float h = stHash12(vec2(sector, seed));
    if (h < 0.12) {
        return 0.0;
    }
    vec2 local = vec2(sa * 1.45, rb * 1.45);
    if (abs(local.x) > 1.15 || abs(local.y) > 1.15) {
        return 0.0;
    }
    return stRuneGlyph(local, h, aa);
}

// 0. GLOW：针尖星核 + 柔晕 + 可选横向星芒 + Step 7.5 韦布 8 芒衍射星芒（FxParams.w > 0.5 启用，100% 向下兼容）

#moj_import <annihilationblade:st_geometry_styles.glsl>

void main() {
    // 全部导数必须在任何 discard 之前求取，并用无偏长度平方判零杜绝退化三角面 NaN
    vec3 rawN = cross(dFdx(relativePos), dFdy(relativePos));
    float rawLen2 = dot(rawN, rawN);
    gFaceNormal = (rawLen2 > 1.0e-12) ? (rawN * inversesqrt(rawLen2)) : vec3(0.0, 1.0, 0.0);
    gRadialWidth = fwidth(length(texCoord0));
    gCurtainWidth = fwidth(texCoord0.x);
    gLinColor = stSrgbToLinear(vertexColor.rgb);

    float mask = stDepthMask() * stOccluderMask() * stReliefMask();
    if (mask <= 0.0 || vertexColor.a <= 0.0) {
        discard;
    }

    int styleId = int(floor(FxStyle + 0.5));
    vec4 res;
    if (styleId == 0)       res = stStyleGlow(texCoord0);
    else if (styleId == 1)  res = stStyleRibbon(texCoord0);
    else if (styleId == 2)  res = stStyleRune(texCoord0);
    else if (styleId == 3)  res = stStyleRing(texCoord0);
    else if (styleId == 4)  res = stStyleBeam(texCoord0);
    else if (styleId == 5)  res = stStyleCurtain(texCoord0);
    else if (styleId == 6)  res = stStyleDisk(texCoord0);
    else if (styleId == 7)  res = stStyleShield(texCoord0);
    else if (styleId == 8)  res = stStyleSprite(texCoord0);
    else if (styleId == 9)  res = stStylePlasmaBeam(texCoord0);
    else if (styleId == 10) res = stStyleReentry(texCoord0);
    else if (styleId == 11) res = stStyleSlashArc(texCoord0);
    else if (styleId == 12) res = stStyleShockCone(texCoord0);
    else if (styleId == 13) res = stStyleCorona(texCoord0);
    else if (styleId == 14) res = stStyleAfterimage(texCoord0);
    else if (styleId == 15) res = stStyleVoidSlit(texCoord0);
    else                    res = stStyleCrystalShard(texCoord0);

    vec3 safeRgb = max(stSanitize(res.rgb), vec3(0.0));
    float safeA = (isnan(res.a) || isinf(res.a)) ? 0.0 : res.a;
    if (FxBlendMode > 0.5) {
        float outAlpha = stSaturate(safeA * vertexColor.a * mask);
        if (outAlpha <= 0.002) {
            discard;
        }
        fragColor = vec4(safeRgb * FxEmission * outAlpha, outAlpha);
    } else {
        fragColor = vec4(safeRgb * vertexColor.a * FxEmission * mask, 1.0);
    }
}
