#version 150
#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:ab_spatial_refraction.glsl>

// =================================================================================================
// 湮灭之刃 3.0 SE 4「归墟回响」极夜黑曜多面空间晶盾 × 撞击玻璃裂纹（HDR Emit Pass · T4.1c）
//   - 严格只点亮：受击放射玻璃裂纹 + 迎光 1~2 条单侧晶盾锋刃 + 稀疏星仪断续刻标（压暗 75% 镜面！）
// =================================================================================================
uniform sampler2D Sampler1; // SceneDepthTex (R32F)
uniform sampler3D Noise3D;  // GL_TEXTURE12
uniform mat4 InvProj;
uniform vec2 OutSize;
uniform float AbTime;

in vec4 vColor;
in vec2 vUv;
in vec3 vWorldRel;
in vec3 vWorldNorm;
in vec3 vViewNorm;
in float vViewDist;
in vec3 vMeta;
flat in int vPartId;
flat in float vExtraPhase;

out vec4 outColor;

float evalImpactGlassCracksHdr(vec2 uv, float seed, float crackGrow) {
    vec2 imp = vec2(cos(seed * 9.1), sin(seed * 7.3)) * 0.14;
    vec2 rel = uv - imp;
    float accum = 0.0;
    for (int k = 0; k < 4; k++) {
        float fk = float(k);
        float ang = seed * ST_TAU + fk * 1.57079 + sin(fk * 3.7 + seed * 11.0) * 0.34;
        vec2 fwd = vec2(cos(ang), sin(ang));
        vec2 lat = vec2(-fwd.y, fwd.x);
        float along = dot(rel, fwd);
        float perp = dot(rel, lat);
        float bendAt = 0.24 + 0.14 * fract(seed * 5.3 + fk * 0.41);
        float bendSlope = (mod(fk, 2.0) < 0.5 ? 0.34 : -0.30);
        float mainAxis = max(0.0, along - bendAt) * bendSlope;
        float mainDist = abs(perp - mainAxis);
        float maxLen = (0.52 + 0.34 * fract(seed * 3.1 + fk * 0.67)) * crackGrow;
        float width = mix(0.0068, 0.0018, clamp(along / max(maxLen, 0.05), 0.0, 1.0));
        float mask = smoothstep(-0.01, 0.02, along) * (1.0 - smoothstep(maxLen * 0.68, maxLen, along));
        float mainC = exp(-pow(mainDist / width, 2.0)) * mask;

        float brAlong = along - bendAt;
        float brDist = abs(perp + brAlong * (-bendSlope * 1.45));
        float brMask = smoothstep(0.0, 0.02, brAlong) * (1.0 - smoothstep(0.18 * crackGrow, 0.34 * crackGrow, brAlong));
        float brC = exp(-pow(brDist / 0.0030, 2.0)) * brMask * 0.72;
        accum = max(accum, max(mainC, brC));
    }
    float impPin = exp(-dot(rel, rel) * 420.0) * 0.65 * crackGrow;
    return stSaturate(accum + impPin);
}

void main() {
    vec2 screenUv = gl_FragCoord.xy / max(OutSize, vec2(1.0));
    float rawDepth = textureLod(Sampler1, screenUv, 0.0).r;
    float r = length(vUv);
    float dR = max(fwidth(r), 0.002);
    float dLine = max(max(fwidth(vUv.x), fwidth(vUv.y)), 0.002);
    float dV = max(fwidth(vUv.y), 0.002);

    float alphaIn = vColor.a;
    if (alphaIn <= 0.004) {
        discard;
    }
    float sceneDist = stSceneDistance(rawDepth, screenUv, InvProj);
    if (rawDepth < 0.9999 && vViewDist > sceneDist + 0.08) {
        discard;
    }

    float phase = clamp(vColor.r, 0.0, 1.0);
    float ripplePulse = clamp(vColor.g, 0.0, 1.0);
    float bp = clamp(vColor.b, 0.0, 1.0);
    float seed = vMeta.x;
    float energy = vMeta.y;
    float rimW = vMeta.z;

    vec3 cIndigo = abPhaseElectricIndigo(phase);
    vec3 cCyan = abPhaseCyan(phase);
    vec3 cWhite = abPhaseIceWhite(phase);
    vec3 cMag = abPhaseMagenta(phase);

    float nearFade = smoothstep(0.55, 1.25, vViewDist);
    float centerHole = mix(smoothstep(0.16, 0.52, r), 1.0, nearFade);
    vec3 emitCol = vec3(0.0);

    if (vPartId == 0) {
        vec2 mUv = vUv * 1.18;
        float hexEdge = max(abs(mUv.x), abs(mUv.x) * 0.5 + abs(mUv.y) * 0.8660254);
        float insideMask = 1.0 - smoothstep(0.97 - dR, 1.0, hexEdge);
        if (insideMask <= 0.002) {
            discard;
        }
        vec2 light2d = normalize(vec2(0.72, 0.69));
        float litSide = smoothstep(0.10, 0.90, dot(normalize(mUv + vec2(1.0e-4)), light2d));
        float rimThin = smoothstep(0.935, 0.992, hexEdge) * (0.06 + 0.94 * litSide);

        float crackGrow = clamp(0.45 + 0.65 * (1.0 - ripplePulse * 0.4), 0.45, 1.05);
        float cracks = evalImpactGlassCracksHdr(mUv, seed, crackGrow);
        float triA = max(mUv.y * 0.5 + abs(mUv.x) * 0.8660254, -mUv.y);
        float triB = max(-mUv.y * 0.5 + abs(mUv.x) * 0.8660254, mUv.y);
        float microHex = clamp(
            (1.0 - smoothstep(0.002, 0.005 + dLine * 0.7, abs(triA - 0.47)))
          + (1.0 - smoothstep(0.002, 0.005 + dLine * 0.7, abs(triB - 0.47))),
            0.0, 1.0
        );

        emitCol = (mix(cCyan, cWhite, cracks * 0.55) * (cracks * (1.55 + 1.35 * ripplePulse))
                 + mix(cCyan, cWhite, 0.40) * (rimThin * 1.45)
                 + cIndigo * (microHex * (0.28 + 0.45 * litSide))
                 + cMag * (cracks * ripplePulse * 0.55))
                * insideMask * centerHole * (0.65 + 0.65 * energy);
        vec3 bpEmit = vec3(0.965, 0.985, 1.0) * (microHex * 1.05 + rimThin * 1.25 + cracks * 1.15) * insideMask;
        emitCol = mix(emitCol, bpEmit, bp);
    } else if (vPartId == 1) {
        // 仅迎光 2 棱的外沿 1px 燃起高冷金属 HDR 反光，背光 4 棱 0 Bloom！
        float lit = smoothstep(0.22, 0.90, dot(normalize(vWorldNorm), normalize(vec3(0.62, 0.72, 0.32))));
        float dVc = clamp(dV, 0.002, 0.12);
        float outerRidge = exp(-pow((vUv.y - 0.93) / max(0.032, dVc * 0.45), 2.0)) * smoothstep(0.76, 0.93, vUv.y);
        float sharpEdge = outerRidge * lit * (0.45 + 0.55 * rimW);
        emitCol = mix(cCyan, cWhite, sharpEdge * 0.55) * (sharpEdge * (0.75 + 0.85 * energy))
                + cMag * (sharpEdge * ripplePulse * 0.25);
        emitCol = mix(emitCol, vec3(0.965, 0.985, 1.0) * outerRidge * 1.05, bp);
    } else {
        float u = clamp(vUv.x, 0.0, 1.0);
        float v = clamp(vUv.y, 0.0, 1.0);
        float dVc = clamp(dV, 0.002, 0.14);
        float tipSharp = smoothstep(0.0, 0.06, u) * smoothstep(0.0, 0.06, 1.0 - u);
        float razor = exp(-pow((v - 0.91) / max(0.036, dVc * 0.45), 2.0)) * smoothstep(0.74, 0.92, v);
        float tipGlint = pow(max(1.0 - u * 5.0, 0.0), 2.2) + pow(max(1.0 - (1.0 - u) * 5.0, 0.0), 2.2);
        emitCol = mix(cCyan, cWhite, tipGlint * 0.50) * (razor * tipSharp * (0.35 + 1.05 * tipGlint) * energy);
        emitCol = mix(emitCol, vec3(0.965, 0.985, 1.0) * razor * tipSharp, bp);
    }

    emitCol = stSanitize(emitCol) * alphaIn;
    outColor = vec4(emitCol, 0.0);
}
