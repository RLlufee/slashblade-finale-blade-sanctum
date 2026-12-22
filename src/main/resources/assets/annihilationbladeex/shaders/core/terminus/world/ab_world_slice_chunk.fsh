#version 150

#moj_import <annihilationbladeex:ab_chunk_fog_compat.glsl>

// 非破坏真实世界 3D 区块空间切片片元着色器（精修版：激光手术刀级切锋 + 蓝图纯黑瓷白 CAD）
uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

uniform vec4 SliceSectorAxis;  // w = sign0 (+1 / -1)
uniform vec4 SlicePassMeta;    // x = sign1 (0/+-1), y = alphaCutoff, z = edgeGlow, w = blueprintMix
uniform vec4 SliceTimeMeta;    // x = timeSec, y = sliceProgress, z = planeCount

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in vec3 vNormal;
in vec3 vLocalToAnchor;
in float vSd0;
in float vSd1;
in float vEnvelope;

out vec4 fragColor;

void main() {
    float signed0 = vSd0 * SliceSectorAxis.w;
    if (signed0 < -0.002) {
        discard;
    }
    float minCutDist = max(signed0, 0.0);
    if (SliceTimeMeta.z > 1.5 && abs(SlicePassMeta.x) > 0.5) {
        float signed1 = vSd1 * SlicePassMeta.x;
        if (signed1 < -0.002) {
            discard;
        }
        minCutDist = min(minCutDist, max(signed1, 0.0));
    }

    vec4 tex = texture(Sampler0, texCoord0);
    vec4 color = tex * vertexColor * ColorModulator;
    if (SlicePassMeta.y > 0.001 && color.a < SlicePassMeta.y) {
        discard;
    }

    // 激光手术刀级 6cm 极锐切锋（紧贴断口深渊压暗 + 1.5px 冰青冷白锋线，绝不晕染整块石砖）
    float glowAmt = SlicePassMeta.z * vEnvelope;
    if (glowAmt > 0.005 && minCutDist < 0.09) {
        float coreEdge = exp(-minCutDist * 88.0);
        float darkShore = exp(-minCutDist * 26.0);
        float pulse = 0.90 + 0.10 * sin(SliceTimeMeta.x * 16.0 + dot(vLocalToAnchor, vec3(2.4, 3.1, 2.7)));

        vec3 voidTint = vec3(0.012, 0.032, 0.11);
        vec3 iceCyan = vec3(0.18, 0.88, 1.00);
        vec3 starWhite = vec3(0.86, 0.96, 1.00);

        color.rgb = mix(color.rgb, voidTint, darkShore * 0.68 * clamp(glowAmt, 0.0, 1.0));
        color.rgb += mix(iceCyan, starWhite, coreEdge) * (coreEdge * 1.15 * glowAmt * pulse);
    }

    // 虚无权域蓝图球壳联动：100% 纯黑墨底 × 极锐瓷白建筑测绘线稿（雾色同步归纯黑零蓝偏）
    float bp = clamp(SlicePassMeta.w, 0.0, 1.0);
    vec4 effFogColor = FogColor;
    if (bp > 0.005) {
        float lum = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
        float cutLine = exp(-minCutDist * 75.0) * vEnvelope;
        vec3 gridP = abs(fract(vLocalToAnchor + 0.0005) - 0.5);
        float blockLine = smoothstep(0.465, 0.495, max(gridP.x, max(gridP.y, gridP.z)));
        float cadInk = clamp(cutLine * 1.15 + blockLine * 0.38 + lum * 0.08, 0.0, 1.0);
        vec3 bpRgb = mix(vec3(0.012), vec3(0.955, 0.975, 1.0), cadInk);
        color.rgb = mix(color.rgb, bpRgb, bp);
        effFogColor = mix(FogColor, vec4(0.010, 0.012, 0.016, FogColor.a), bp);
    }

    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, effFogColor);
}
