#version 150

#moj_import <annihilationbladeex:st_common.glsl>

// 星穹引擎三轨世界捕获片元着色器（输出至 3x2 RGBA16F 立方体图集）：
//  - 不透明 Pass（CaptureParams.y < 0.5）：输出线性 HDR RGB，并在 Alpha 通道写入真实线性命中距离 length(vRelPos)；
//  - 半透明 Pass（CaptureParams.y >= 0.5）：配合 Java 端 glBlendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ZERO, ONE)，
//    输出线性 HDR RGB 与纹理透明度，只参与 RGB 染色而绝不覆写 Alpha 通道中的不透明真实距离！
uniform sampler2D Sampler0; // 方块图集或当前实体贴图
uniform vec4 CaptureParams; // x=alphaCutoff, y=isTranslucent(>0.5), z=useLightmap(>0.5), w=isEntity(>0.5)

in vec3 vRelPos;
in vec4 vColor;
in vec2 vTexCoord;
in vec3 vLight;
in vec3 vNormal;

out vec4 fragColor;

void main() {
    vec4 tex = texture(Sampler0, vTexCoord);
    float alpha = tex.a * vColor.a;
    if (CaptureParams.x > 0.0 && alpha < CaptureParams.x) {
        discard;
    }

    vec3 srgb = tex.rgb * vColor.rgb * vLight;
    if (CaptureParams.w > 0.5) {
        // 实体几何缺少预烘焙方块面 AO，补充柔和方向明暗以保持立体辨识度
        float nLen2 = dot(vNormal, vNormal);
        vec3 n = (nLen2 > 1.0e-5) ? (vNormal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);
        float shade = 0.66 + 0.34 * stSaturate(n.y * 0.5 + 0.5);
        srgb *= shade;
    }

    vec3 linearRgb = stSrgbToLinear(srgb);
    if (CaptureParams.y > 0.5) {
        fragColor = vec4(stSanitize(linearRgb), stSaturate(alpha));
    } else {
        float linearDist = clamp(length(vRelPos), 0.05, 59999.0);
        fragColor = vec4(stSanitize(linearRgb), linearDist);
    }
}
