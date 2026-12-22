#version 150

#moj_import <annihilationbladeex:ab_chunk_light_compat.glsl>
#moj_import <annihilationbladeex:ab_chunk_fog_compat.glsl>

// 单 Pass 原版区块蓝图覆写顶点着色器（Track A；100% 同构 DefaultVertexFormat.BLOCK）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform int FogShape;

uniform vec4 VoidDome;   // xyz = 相机相对球心, w = outerR
uniform vec4 VoidWave;   // x = voidR, y = frontR, z = restoreR, w = weight
uniform vec4 VoidOrigin; // xyz = camMod16, w = phase
uniform vec4 VoidMeta;   // x = alphaCutoff, y = isTranslucent, z = timeSec, w = reserved

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out vec3 vNormal;
out vec3 vRelPos;
out vec3 vWorldMod;
out float vLightLuma;

void main() {
    vec3 relPos = Position + ChunkOffset;
    // 波前扫过瞬间极克制 2cm 垂直解构微震（零破坏、零穿模）
    float dist = length(relPos - VoidDome.xyz);
    float frontR = VoidWave.y;
    if (VoidOrigin.w > 1.5 && VoidOrigin.w < 2.5 && frontR > 0.1) {
        float band = exp(-abs(dist - frontR) * 6.5) * VoidWave.w;
        float h = fract(sin(dot(floor(relPos + VoidOrigin.xyz), vec3(12.9898, 78.233, 37.719))) * 43758.5453);
        relPos.y += (h - 0.5) * 0.045 * band;
    }

    gl_Position = ProjMat * ModelViewMat * vec4(relPos, 1.0);
    vertexDistance = fog_distance(relPos, FogShape);
    vec4 lm = minecraft_sample_lightmap(Sampler2, UV2);
    vertexColor = Color * lm;
    texCoord0 = UV0;
    vNormal = Normal;
    vRelPos = relPos;
    vWorldMod = relPos + VoidOrigin.xyz;
    vLightLuma = dot(lm.rgb, vec3(0.299, 0.587, 0.114));
}
