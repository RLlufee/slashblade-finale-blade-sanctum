#version 150

// =================================================================================================
// 星穹引擎 Step 8.2：S2 超光速光行差跃迁 × S3 银河黑洞喷流俯冲回场 顶点着色器
//   - 全屏大三角形零额外开销；
//   - 顶点期按幕次能量与抵近度平滑计算基准电影曝光因子 vExposure，守住深空极夜暗底与高能吸积盘动态范围。
// =================================================================================================

in vec3 Position;

uniform vec4 WarpParams; // x=s2Weight, y=beta(0..0.94), z=warpTravelPhase, w=capturePull(0..1)
uniform vec4 BhPose;     // xyz=相机相对黑洞中心位置(以基准半径R=1计), w=s3Weight(0..1)
uniform vec4 BhDiveMeta; // x=bhAwaken(0..1), y=bhDive(0..1), z=ringUnlock(0..1), w=jetSurge(0..1)

out vec2 texCoord;
flat out float vExposure;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    texCoord = Position.xy * 0.5 + 0.5;

    float s2W = clamp(WarpParams.x, 0.0, 1.0);
    float beta = clamp(WarpParams.y, 0.0, 0.96);
    float s3W = clamp(BhPose.w, 0.0, 1.0);
    float dive = clamp(BhDiveMeta.y, 0.0, 1.0);

    // S2 高速跃迁段轻收曝光防蓝移星钻洗白；S3 黑洞苏醒段开瞳显露深空银河，极速贴近喷流时平稳压控高光
    float expS2 = mix(1.06, 0.90, beta * 0.78);
    float expS3 = mix(1.08, 0.92, dive * 0.65);
    float wSum = max(s2W + s3W, 1.0e-4);
    vExposure = clamp((expS2 * s2W + expS3 * s3W) / wSum, 0.84, 1.14);
}
