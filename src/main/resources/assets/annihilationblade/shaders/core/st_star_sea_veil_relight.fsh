#version 150

#moj_import <annihilationblade:st_common.glsl>
#moj_import <annihilationblade:st_optics.glsl>

// =================================================================================================
// 立体星海光幕实时世界表面重打光与星海焦散 Pass（Step 3.8 · P5 挂入 Stage 4 SCENE）
//   - 复用 st_optics.glsl 现成的 stWorldRelight + stReconstructNormal3x3，同时照亮地面、崖壁、墙面、树木与水面；
//   - 天空像素（depth >= 0.9999）首行 0 开销直通；受光范围外像素跳过 3x3 法线重建；
//   - 最多 8 组星海光幕/织梭头/连斩星结光源由 Java 端 GL20.glUniform4fv 批量上传。
// =================================================================================================
uniform sampler2D Sampler0; // 线性 HDR 当前场景
uniform sampler2D Sampler1; // R32F 纯净场景深度

uniform mat4 InvProj;
uniform mat4 InvView;
uniform float StTime;
uniform vec2 OutSize;
uniform vec4 RelightMeta;     // x=lightCount(0..8), y=causticAmount, z=bladePhase, w=0
uniform vec4 LightPosRad[8];  // xyz=光源相对相机坐标, w=影响半径(m)
uniform vec4 LightColInt[8];  // rgb=线性星海光色, a=强度

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    vec3 worldCol = max(stSanitize(texture(Sampler0, uv).rgb), vec3(0.0));
    int count = clamp(int(RelightMeta.x + 0.5), 0, 8);
    if (count <= 0) {
        fragColor = vec4(worldCol, 1.0);
        return;
    }

    float depth = texture(Sampler1, uv).r;
    if (depth >= 0.9999) {
        fragColor = vec4(worldCol, 1.0);
        return;
    }

    vec3 wp = stReconstructWorldRel(depth, uv, InvProj, InvView);

    // 粗距离包围球快筛：仅在至少 1 盏星海光源 2.2*R 范围内才执行 3x3 最小斜率法线重建
    bool anyNear = false;
    for (int i = 0; i < 8; i++) {
        if (i >= count) {
            break;
        }
        float maxD = LightPosRad[i].w * 2.2;
        vec3 d = LightPosRad[i].xyz - wp;
        if (dot(d, d) < maxD * maxD) {
            anyNear = true;
            break;
        }
    }
    if (!anyNear) {
        fragColor = vec4(worldCol, 1.0);
        return;
    }

    vec3 normal = stReconstructNormal3x3(Sampler1, uv, OutSize, InvProj, InvView);
    float causticAmt = max(RelightMeta.y, 0.0);
    vec3 relightSum = vec3(0.0);

    for (int i = 0; i < 8; i++) {
        if (i >= count) {
            break;
        }
        relightSum += stWorldRelight(
            wp, normal,
            LightPosRad[i].xyz,
            LightColInt[i].rgb,
            max(LightPosRad[i].w, 2.0),
            max(LightColInt[i].a, 0.0),
            causticAmt,
            StTime
        );
    }

    // 柔和膝盖限制多盏光幕重叠，防止白昼草地被过曝洗白，同时暗夜与草地阴影绽放清晰星海流光与焦散波纹
    vec3 relight = stSoftKneeClamp(relightSum, 0.36);
    vec3 lit = worldCol + worldCol * relight * 1.32 + relight * 0.095;
    fragColor = vec4(max(stSanitize(lit), vec3(0.0)), 1.0);
}
