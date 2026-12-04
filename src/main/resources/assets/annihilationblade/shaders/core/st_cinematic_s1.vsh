#version 150

// =================================================================================================
// 星穹引擎 Step 8.1：S1 破云俯瞰七星星球专属顶点着色器（精校自动曝光版）
//   - 零 Compute Shader 顶点级 7-tap 物理 Sky-View LUT 自动曝光（全帧仅 21 次采样）；
//   - 低空云层与耀眼大气日珥自动收紧曝光守住深靛暗腹，冲出平流层进入太空轨道自然开瞳显露深空银河！
// =================================================================================================

in vec3 Position;

uniform sampler2D Sampler0;   // 256×192 RGBA16F Chapman Sky-View LUT
uniform vec4 SkyPlanetParams; // x=camRadialAltKm, y=planetRadiusKm, z=atmoHeightKm, w=envVariant
uniform vec4 SkySunDir;       // xyz=太阳方向(行星世界坐标), w=照度强度
uniform vec4 CamPosLocalKm;   // xyz=相对施法极点(0, R_p, 0)的相机3D位置(km)
uniform vec4 CamRight;        // xyz=右基, w=tanHalfFov
uniform vec4 CamUp;           // xyz=上基, w=aspect
uniform vec4 CamForward;      // xyz=前基, w=s1Progress(0..1)
uniform vec4 CinematicState;  // x=opacity, y=envVariant, z=seed01, w=timeSec

out vec2 texCoord;
flat out float vExposure;
flat out float vScotopic;

const float ST_V_PI = 3.14159265359;
const float ST_V_HALF_PI = 1.57079632679;
const float ST_V_INV_POW = 1.0 / 2.2;

vec2 computeSkyLutUv(vec3 dir, vec3 localUp, vec3 sunDir, float betaH) {
    float elev = asin(clamp(dot(dir, localUp), -1.0, 1.0));
    float horizonElev = -betaH;
    float alpha = elev - horizonElev;
    float v;
    if (alpha < 0.0) {
        float denom = max(ST_V_HALF_PI - betaH, 1.0e-3);
        float s = pow(clamp(-alpha / denom, 0.0, 1.0), ST_V_INV_POW);
        v = 0.5 - 0.5 * s;
    } else {
        float denom = ST_V_HALF_PI + betaH;
        float s = pow(clamp(alpha / denom, 0.0, 1.0), ST_V_INV_POW);
        v = 0.5 + 0.5 * s;
    }

    vec3 dh = dir - localUp * dot(dir, localUp);
    vec3 sh = sunDir - localUp * dot(sunDir, localUp);
    float dLen = length(dh);
    float sLen = length(sh);
    float cosAz = (dLen > 1.0e-5 && sLen > 1.0e-5) ? clamp(dot(dh, sh) / (dLen * sLen), -1.0, 1.0) : 1.0;
    float u = acos(cosAz) / ST_V_PI;
    return clamp(vec2(u, v), vec2(0.002, 0.003), vec2(0.998, 0.997));
}

float sampleLutLuma(vec3 dir, vec3 localUp, vec3 sunDir, float betaH) {
    vec3 rgb = max(textureLod(Sampler0, computeSkyLutUv(dir, localUp, sunDir, betaH), 0.0).rgb, vec3(0.0));
    return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    texCoord = Position.xy * 0.5 + 0.5;

    float planetR = max(SkyPlanetParams.y, 1000.0);
    vec3 ro = vec3(CamPosLocalKm.x, planetR + CamPosLocalKm.y, CamPosLocalKm.z);
    float rCam = max(length(ro), planetR + 0.15);
    float camAltKm = rCam - planetR;
    vec3 localUp = ro / rCam;
    float betaH = acos(clamp(planetR / rCam, 0.0, 1.0));

    vec3 fwd = normalize(CamForward.xyz + vec3(0.0, 0.0, -1.0e-5));
    vec3 right = normalize(CamRight.xyz + vec3(1.0e-5, 0.0, 0.0));
    vec3 up = normalize(CamUp.xyz + vec3(0.0, 1.0e-5, 0.0));
    vec3 sunDir = normalize(SkySunDir.xyz + vec3(1.0e-5, 0.0, 0.0));

    float l0 = sampleLutLuma(fwd, localUp, sunDir, betaH);
    float l1 = sampleLutLuma(normalize(fwd + up * 0.40), localUp, sunDir, betaH);
    float l2 = sampleLutLuma(normalize(fwd - up * 0.40), localUp, sunDir, betaH);
    float l3 = sampleLutLuma(normalize(fwd - right * 0.52), localUp, sunDir, betaH);
    float l4 = sampleLutLuma(normalize(fwd + right * 0.52), localUp, sunDir, betaH);
    float l5 = sampleLutLuma(normalize(fwd * 0.65 + localUp * 0.76), localUp, sunDir, betaH);
    float l6 = sampleLutLuma(normalize(mix(fwd, sunDir, 0.52)), localUp, sunDir, betaH);

    float avgLuma = l0 * 0.28 + (l1 + l2) * 0.14 + (l3 + l4) * 0.11 + (l5 + l6) * 0.11;
    if (isnan(avgLuma) || isinf(avgLuma)) {
        avgLuma = 0.22;
    }

    // 精准电影曝光曲线：高亮大气区收稳在 0.68~0.92 守住深海与云影，进入轨道暗空平滑开瞳至 1.08~1.26
    float altSpace = smoothstep(22.0, 320.0, camAltKm);
    float rawExp = 0.34 / max(avgLuma + 0.28, 0.28);
    float photopicExp = clamp(rawExp, 0.58, 0.98);
    float scotopicExp = clamp(rawExp * 1.12, 0.88, 1.24);
    vExposure = mix(photopicExp, scotopicExp, altSpace * 0.72);

    // 浦肯野夜视暗适应度
    float darkDrive = smoothstep(0.45, 0.03, avgLuma);
    vScotopic = clamp(darkDrive * 0.58 + altSpace * 0.48, 0.0, 1.0);
}
