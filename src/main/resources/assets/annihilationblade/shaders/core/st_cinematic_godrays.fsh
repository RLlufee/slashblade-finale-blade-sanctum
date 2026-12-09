#version 150

#moj_import <annihilationblade:st_common.glsl>

// =================================================================================================
// 星穹电影管线 Step 10.0：专属穿隙径向体积光 Pass（对标 star_rays.fsh，线性 HDR 域无损计算）
//   - Sampler0: 过场主 Pass 线性 HDR 缓冲（RGB = 物理线性辐射度，Alpha = 透光遮挡掩码：0=金属/实体遮挡, 1=天空/光源可透光）
//   - Sampler1: 64×64 Void-and-Cluster 蓝噪声（40 步随机抖动彻底消除径向步进条纹）
//   - 让中心奇点/星系核/爆发闪点的万丈丁达尔光束真实穿过浑天圣殿镂空桁架、散热百叶与残骸缝隙！
// =================================================================================================

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

uniform vec2 OutSize;
uniform vec4 FrameMeta;  // x=frameIdx, y=steps(24..48), z=threshold(默认0.38), w=timeSec
uniform vec4 RayLight0;  // xy=主光源屏幕UV, z=强度(0..3), w=步进衰减decay(0.90..0.985)
uniform vec4 RayTint0;   // rgb=主光束染色, a=步进跨度reach(0.35..1.0)
uniform vec4 RayLight1;  // xy=副光源屏幕UV, z=强度(0..3), w=步进衰减decay
uniform vec4 RayTint1;   // rgb=副光束染色, a=步进跨度reach

in vec2 texCoord;
out vec4 fragColor;

vec3 traceCinemaShafts(vec2 uv, vec2 lightUv, float reach, float decay, float threshold, int steps, float jitter) {
    vec2 toLight = lightUv - uv;
    float dist = length(toLight);
    if (dist < 1.0e-5) {
        return vec3(0.0);
    }
    vec2 delta = toLight * (reach / float(steps));
    vec2 curUv = uv + delta * jitter;
    vec3 acc = vec3(0.0);
    float w = 1.0;

    for (int i = 0; i < 48; i++) {
        if (i >= steps) {
            break;
        }
        curUv += delta;
        if (curUv.x < 0.001 || curUv.x > 0.999 || curUv.y < 0.001 || curUv.y > 0.999) {
            break;
        }
        vec4 s = stSanitize4(textureLod(Sampler0, curUv, 0.0));
        float occMask = stSaturate(s.a);
        if (occMask > 0.004) {
            vec3 c = max(s.rgb, vec3(0.0));
            float l = stLuma(c);
            if (l > threshold) {
                // 软压缩极端高能点源防止单像素炸穿光柱，同时保留清晰明暗镂空对比
                float energy = (l - threshold) / (1.0 + l * 0.28);
                vec3 normC = c * (energy / max(l, 1.0e-4));
                acc += normC * (occMask * w);
            }
        }
        w *= decay;
    }
    // 距离衰减包络避免屏幕远角出现突兀光斑
    float radialAtten = 1.0 / (1.0 + dist * dist * 1.15);
    return (acc / float(steps)) * radialAtten;
}

void main() {
    vec2 uv = texCoord;
    vec4 base = stSanitize4(textureLod(Sampler0, uv, 0.0));
    vec3 col = max(base.rgb, vec3(0.0));

    int steps = clamp(int(FrameMeta.y + 0.5), 20, 48);
    float threshold = max(FrameMeta.z, 0.12);
    vec4 bn = stBlueNoise(Sampler1, gl_FragCoord.xy, FrameMeta.x);

    if (RayLight0.z > 0.002) {
        float reach0 = clamp(RayTint0.a, 0.25, 1.05);
        float decay0 = clamp(RayLight0.w, 0.86, 0.988);
        vec3 s0 = traceCinemaShafts(uv, RayLight0.xy, reach0, decay0, threshold, steps, bn.r);
        col += s0 * RayTint0.rgb * RayLight0.z;
    }

    if (RayLight1.z > 0.002) {
        float reach1 = clamp(RayTint1.a, 0.25, 1.05);
        float decay1 = clamp(RayLight1.w, 0.86, 0.988);
        vec3 s1 = traceCinemaShafts(uv, RayLight1.xy, reach1, decay1, threshold * 0.85, steps, bn.g);
        col += s1 * RayTint1.rgb * RayLight1.z;
    }

    fragColor = vec4(max(stSanitize(col), vec3(0.0)), base.a);
}
