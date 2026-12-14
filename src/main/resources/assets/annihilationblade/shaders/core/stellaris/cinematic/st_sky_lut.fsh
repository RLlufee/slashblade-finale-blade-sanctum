#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 星穹引擎 Step 8.1：物理球面行星大气 Sky-View LUT（256×192 RGBA16F · 电影级明暗精校版）
//   - Rayleigh 分子散射（H_R = 8.0 km）+ Cornette-Shanks Mie 气溶胶前向散射（H_M = 1.25 km, g = 0.80）
//     + 臭氧帐篷吸收层（25 km ± 15 km，赋予暮光/临边极清澈深蓝青）；
//   - 解析球面 Chapman 大气质量函数（mu >= 0 / mu < 0 左右 C1 连续，零嵌套光学深度循环）；
//   - 严格校准暗面多重散射上限：保证行星极夜暗半球保持深沉极夜靛黑（不洗白），
//     而晨昏线与日照新月边绽放极具冲击力的瑞利宝石蓝与前向米氏银白日珥！
// =================================================================================================

uniform vec2 OutSize;
uniform vec4 SkyPlanetParams;    // x=camAltKm, y=planetRadiusKm(6360), z=atmoHeightKm(100), w=envVariant(0..3)
uniform vec4 SkySunDir;          // xyz=局部子午面太阳方向(Y=当地天顶余弦), w=太阳照度强度
uniform vec4 SkyAtmosphereStyle; // x=deepSpaceBluePull(0..1), y=stepCount(16..28), z=bladePhase(0..1), w=timeSec

in vec2 texCoord;
out vec4 fragColor;

const float ST_HALF_PI = 1.57079632679;
const float ST_SKY_LUT_POW = 2.2;

float chapmanPositive(float xParam, float muPos) {
    float k = sqrt(1.57079632679 * max(xParam, 1.0));
    float denom = muPos + 1.0 / max(k * (1.0 + k * muPos), 1.0e-4);
    return 1.0 / max(denom, 1.0e-4);
}

float chapmanOpticalDepth(float rKm, float planetR, float scaleHeightKm, float mu) {
    float h = max(rKm - planetR, 0.0);
    float rho = exp(-h / scaleHeightKm);
    float xParam = rKm / scaleHeightKm;
    if (mu >= 0.0) {
        return rho * scaleHeightKm * chapmanPositive(xParam, mu);
    }
    float sinChi = sqrt(max(1.0 - mu * mu, 0.0));
    float rMin = rKm * sinChi;
    float hMin = max(rMin - planetR, 0.0);
    float rhoMin = exp(-hMin / scaleHeightKm);
    float xMin = max(rMin, planetR) / scaleHeightKm;
    float depthTangent = 2.0 * rhoMin * scaleHeightKm * chapmanPositive(xMin, 0.0);
    float depthAbove = rho * scaleHeightKm * chapmanPositive(xParam, -mu);
    return max(depthTangent - depthAbove, 0.0);
}

float ozoneOpticalDepth(float rKm, float planetR, float mu) {
    float h = max(rKm - planetR, 0.0);
    float rO3Lo = planetR + 10.0;
    float rO3Hi = planetR + 40.0;
    vec3 ro = vec3(0.0, rKm, 0.0);
    vec3 rd = vec3(sqrt(max(1.0 - mu * mu, 0.0)), mu, 0.0);
    vec2 hitHi = stIntersectSphere(ro, rd, vec3(0.0), rO3Hi);
    if (hitHi.y <= 0.0) {
        return 0.0;
    }
    float t0 = max(0.0, hitHi.x);
    float t1 = hitHi.y;
    vec2 hitLo = stIntersectSphere(ro, rd, vec3(0.0), rO3Lo);
    float pathKm = max(t1 - t0, 0.0);
    if (hitLo.y > 0.0) {
        float l0 = max(t0, max(0.0, hitLo.x));
        float l1 = min(t1, hitLo.y);
        pathKm = max(pathKm - max(l1 - l0, 0.0), 0.0);
    }
    float midPeak = 0.48 + 0.16 * max(0.0, 1.0 - abs(h - 25.0) / 15.0);
    return pathKm * midPeak;
}

float phaseCornetteShanks(float cosTheta, float g) {
    float g2 = g * g;
    float num = 3.0 * (1.0 - g2) * (1.0 + cosTheta * cosTheta);
    float denom = 8.0 * ST_PI * (2.0 + g2) * stSafePow(1.0 + g2 - 2.0 * g * cosTheta, 1.5);
    return num / max(denom, 1.0e-5);
}

float phaseRayleigh(float cosTheta) {
    return (3.0 / (16.0 * ST_PI)) * (1.0 + cosTheta * cosTheta);
}

void main() {
    float camAltKm = clamp(SkyPlanetParams.x, 0.15, 4200.0);
    float planetR = max(SkyPlanetParams.y, 1000.0);
    float atmoH = max(SkyPlanetParams.z, 20.0);
    float atmoR = planetR + atmoH;
    int envVariant = int(SkyPlanetParams.w + 0.5);

    float rCam = planetR + camAltKm;
    float betaH = acos(clamp(planetR / rCam, 0.0, 1.0));
    float horizonElev = -betaH;

    vec2 uv = clamp(texCoord, vec2(0.0), vec2(1.0));
    float elev;
    if (uv.y < 0.5) {
        float s = 1.0 - 2.0 * uv.y;
        elev = horizonElev - stSafePow(s, ST_SKY_LUT_POW) * max(ST_HALF_PI - betaH, 1.0e-3);
    } else {
        float s = 2.0 * uv.y - 1.0;
        elev = horizonElev + stSafePow(s, ST_SKY_LUT_POW) * (ST_HALF_PI + betaH);
    }
    elev = clamp(elev, -ST_HALF_PI + 1.0e-4, ST_HALF_PI - 1.0e-4);

    float az = uv.x * ST_PI;
    float cosE = cos(elev);
    vec3 rd = normalize(vec3(cosE * cos(az), sin(elev), cosE * sin(az)));

    vec3 sunIn = normalize(SkySunDir.xyz + vec3(1.0e-6, 0.0, 0.0));
    float sunY = clamp(sunIn.y, -0.999, 0.999);
    vec3 sunLocal = normalize(vec3(sqrt(max(1.0 - sunY * sunY, 0.0)), sunY, 0.0));
    float sunPower = max(SkySunDir.w, 1.0);

    vec3 ro = vec3(0.0, rCam, 0.0);
    vec2 hitAtmo = stIntersectSphere(ro, rd, vec3(0.0), atmoR);
    if (hitAtmo.y <= 0.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    vec2 hitPlanet = stIntersectSphere(ro, rd, vec3(0.0), planetR);
    float tStart = max(0.0, hitAtmo.x);
    float tEnd = (hitPlanet.x > 0.0) ? min(hitPlanet.x, hitAtmo.y) : hitAtmo.y;
    if (tEnd <= tStart + 1.0e-3) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    // 精校深空蓝青物理大气系数（高饱和宝石瑞利蓝 + 锐利臭氧深靛，绝不灰白发粉）
    float bluePull = stSaturate(SkyAtmosphereStyle.x);
    vec3 betaRayleigh = mix(
        vec3(4.60e-3, 12.60e-3, 33.10e-3),
        vec3(3.10e-3, 13.80e-3, 38.50e-3),
        bluePull
    );
    vec3 betaMieScat = vec3(2.85e-3, 3.35e-3, 3.95e-3);
    vec3 betaMieExt  = vec3(5.80e-3, 6.40e-3, 7.10e-3);
    vec3 betaOzone   = vec3(0.72e-3, 1.92e-3, 0.085e-3);
    float hRayleigh = 8.0;
    float hMie = 1.25;
    float mieG = 0.80;
    vec3 sunTint = mix(vec3(1.00, 0.96, 0.90), vec3(0.84, 0.95, 1.00), bluePull * 0.45);
    vec3 nightAirglow = vec3(0.002, 0.022, 0.092);

    if (envVariant == 2) {
        betaRayleigh = vec3(3.60e-3, 10.20e-3, 28.50e-3);
        betaMieScat = vec3(4.40e-3, 3.90e-3, 3.10e-3);
        betaMieExt  = vec3(8.60e-3, 7.90e-3, 7.10e-3);
        hMie = 2.1;
        mieG = 0.74;
        sunTint = vec3(1.00, 0.88, 0.68);
        nightAirglow = vec3(0.010, 0.038, 0.088);
    } else if (envVariant == 3) {
        betaRayleigh = vec3(1.40e-3, 7.20e-3, 19.50e-3);
        betaMieScat = vec3(1.10e-3, 1.85e-3, 2.45e-3);
        betaMieExt  = vec3(2.30e-3, 3.20e-3, 4.00e-3);
        hRayleigh = 10.5;
        hMie = 2.4;
        mieG = 0.82;
        sunTint = vec3(0.68, 0.94, 1.00);
        nightAirglow = vec3(0.006, 0.048, 0.115);
    }

    float cosTheta = dot(rd, sunLocal);
    float pR = phaseRayleigh(cosTheta);
    float pM = phaseCornetteShanks(cosTheta, mieG);

    int steps = clamp(int(SkyAtmosphereStyle.y + 0.5), 16, 28);
    float invSteps = 1.0 / float(steps);
    float rayLen = tEnd - tStart;

    vec3 inScatter = vec3(0.0);
    vec3 transmittance = vec3(1.0);
    float prevF = 0.0;

    for (int i = 0; i < 28; i++) {
        if (i >= steps) {
            break;
        }
        float nextF = stSafePow(float(i + 1) * invSteps, 1.60);
        float t0 = tStart + rayLen * prevF;
        float t1 = tStart + rayLen * nextF;
        float ds = max(t1 - t0, 1.0e-4);
        float tMid = 0.5 * (t0 + t1);
        prevF = nextF;

        vec3 p = ro + rd * tMid;
        float r = length(p);
        float h = max(r - planetR, 0.0);
        vec3 up = p / max(r, 1.0);
        float muSun = dot(up, sunLocal);

        float rhoR = exp(-h / hRayleigh);
        float rhoM = exp(-h / hMie);
        float rhoO = max(0.0, 1.0 - abs(h - 25.0) / 15.0);

        vec3 sigmaS_R = betaRayleigh * rhoR;
        vec3 sigmaS_M = betaMieScat * rhoM;
        vec3 sigmaT = sigmaS_R + betaMieExt * rhoM + betaOzone * rhoO;

        float sinSun = sqrt(max(1.0 - muSun * muSun, 0.0));
        float rMinSun = (muSun >= 0.0) ? r : (r * sinSun);
        float planetVis = smoothstep(planetR - 4.0, planetR + 2.5, rMinSun);

        vec3 sunTrans = vec3(0.0);
        if (planetVis > 0.001) {
            float odR = chapmanOpticalDepth(r, planetR, hRayleigh, muSun);
            float odM = chapmanOpticalDepth(r, planetR, hMie, muSun);
            float odO = ozoneOpticalDepth(r, planetR, muSun);
            vec3 tauSun = betaRayleigh * odR + betaMieExt * odM + betaOzone * odO;
            sunTrans = exp(-min(tauSun, vec3(40.0))) * planetVis;
        }

        // 克制暗面多重散射且剔除暗面灰白米氏雾，确保低空破云呈深邃宝石靛蓝而非灰青雾霾！
        vec3 singleScat = (sigmaS_R * pR + sigmaS_M * pM) * sunTrans * sunPower * sunTint;
        float dayFill = smoothstep(-0.16, 0.36, muSun);
        vec3 multiScat = (sigmaS_R * 0.24 + sigmaS_M * (0.015 + 0.12 * dayFill)) * (0.010 + 0.28 * dayFill) * sunPower * 0.058 * sunTint;
        float airglowBand = exp(-stSafePow((h - 32.0) / 16.0, 2.0));
        vec3 airglow = nightAirglow * (airglowBand * 0.010 + rhoR * 0.0014);

        vec3 S = singleScat + multiScat + airglow;
        vec3 stepTrans = exp(-min(sigmaT * ds, vec3(40.0)));
        vec3 safeSigma = max(sigmaT, vec3(1.0e-5));
        vec3 intStep = (S - S * stepTrans) / safeSigma;
        inScatter += transmittance * intStep;
        transmittance *= stepTrans;
    }

    float meanTrans = clamp(dot(transmittance, vec3(0.25, 0.50, 0.25)), 0.0, 1.0);
    fragColor = vec4(max(stSanitize(inScatter), vec3(0.0)), meanTrans);
}
