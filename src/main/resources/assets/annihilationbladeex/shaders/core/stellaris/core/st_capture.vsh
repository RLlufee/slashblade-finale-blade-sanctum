#version 150

// 星穹引擎三轨世界捕获顶点着色器（匹配 DefaultVertexFormat.BLOCK，用于原版 VBO / Embeddium 自建网格 / 实体分桶）
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler1; // 原版 16x16 光照图（LightTexture）
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;   // sectionOrigin - captureCenter（消除大坐标浮点抖动）
uniform vec4 CaptureParams; // x=alphaCutoff, y=isTranslucent(>0.5), z=useLightmap(>0.5), w=isEntity(>0.5)

out vec3 vRelPos;
out vec4 vColor;
out vec2 vTexCoord;
out vec3 vLight;
out vec3 vNormal;

void main() {
    vec3 relPos = Position + ChunkOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(relPos, 1.0);
    vRelPos = relPos;
    vColor = Color;
    vTexCoord = UV0;
    vNormal = Normal;

    if (CaptureParams.z > 0.5) {
        vec2 lmUv = clamp(vec2(UV2) * (1.0 / 256.0) + (0.5 / 16.0), vec2(0.03125), vec2(0.96875));
        vLight = texture(Sampler1, lmUv).rgb;
    } else {
        vLight = vec3(1.0);
    }
}
