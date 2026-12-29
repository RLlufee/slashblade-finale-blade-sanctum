#version 150

// 魔龙夜陨刀体 3.0 顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY，供 nf_blade_pbr 与 nf_blade_hdr 共用）
// Color 通道编码：R=partCode(0主体/鞘/图标, 1逆鳞, 2锁链) / 255，G=segIndex / 255，B=单节逆鳞抬升比或锁链序号归一化值，A=锁链透明度
// GPU 静态 VBO 通道（SpineLiftC.w > 0.5）依据 SpineLiftA/B/C 与 ChainDir/ChainCenter 同步执行逆鳞外推与锁链崩飞
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2; // 原版 16x16 光照图
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 InvViewRot;
uniform vec4 BladeConfig;   // x=mode(0刃身, 1逆鳞/锁链, 2刀鞘, 3物品图标), y=pomSteps, z=isGui(>0.5), w=passMode(0正常, 1HDR, 2光影延迟本体)
uniform vec4 BladeLight;    // xy=延迟本体光照UV, z=启用自定义光照(>0.5), w=HDR通道采用世界共享精确深度裁剪(>0.5)
uniform vec4 SpineLiftA;    // 逆鳞 0..3 外推偏移（OBJ 单位，通常 0.0 / -1.45 / -3.80）
uniform vec4 SpineLiftB;    // 逆鳞 4..7 外推偏移
uniform vec4 SpineLiftC;    // x=逆鳞 8 外推偏移, y=chainBurst01(0..1), z=chainHeat01(0..1), w=gpuAnimEnable(>0.5)
uniform vec4 ChainDir[24];    // xyz=各锁链环崩飞合成方向, w=环序起爆延迟(0..0.28)
uniform vec4 ChainCenter[24]; // xyz=各锁链环质心（用于局部自旋）, w=自旋相位种子

out vec4 vPartInfo;     // x=partCode(0/1/2), y=segIndex, z=单节逆鳞抬升比或锁链序号, w=chainAlpha(0..1)
out vec2 texCoord0;
out vec3 vViewPos;
out vec3 vViewNormal;
out vec3 vLight;
out float vViewDist;

float sampleSpineLift(int idx) {
    if (idx <= 0) return SpineLiftA.x;
    if (idx == 1) return SpineLiftA.y;
    if (idx == 2) return SpineLiftA.z;
    if (idx == 3) return SpineLiftA.w;
    if (idx == 4) return SpineLiftB.x;
    if (idx == 5) return SpineLiftB.y;
    if (idx == 6) return SpineLiftB.z;
    if (idx == 7) return SpineLiftB.w;
    return SpineLiftC.x;
}

vec3 rotateRodrigues(vec3 v, vec3 axis, float angle) {
    float c = cos(angle);
    float s = sin(angle);
    return v * c + cross(axis, v) * s + axis * (dot(axis, v) * (1.0 - c));
}

void main() {
    // 兼容 SlashBlade 默认白色顶点色 (255,255,255,255)：仅 1=逆鳞、2=锁链，其余值均归为 0(主体/鞘/图标)
    float rawPart = floor(Color.r * 255.0 + 0.5);
    float partCode = (rawPart > 0.5 && rawPart < 1.5) ? 1.0 : ((rawPart > 1.5 && rawPart < 2.5) ? 2.0 : 0.0);
    int segIdx = int(floor(Color.g * 255.0 + 0.5));
    float partAux = Color.b;

    vec3 localPos = Position;
    float onLen2 = dot(Normal, Normal);
    vec3 localNorm = (onLen2 > 1.0e-8) ? (Normal * inversesqrt(onLen2)) : vec3(0.0, 1.0, 0.0);
    float chainAlpha = (SpineLiftC.w > 0.5) ? 1.0 : Color.a;

    // 静态 VBO 通道（HandPostPass / hdrGeo / Iris 延迟本体）开启 GPU 顶点变形，与 CPU 通道数学公式一致
    if (SpineLiftC.w > 0.5) {
        if (partCode > 0.5 && partCode < 1.5) {
            float lift = sampleSpineLift(clamp(segIdx, 0, 8));
            localPos.y += lift;
            partAux = clamp(abs(lift) / 3.80, 0.0, 1.0);
        } else if (partCode > 1.5 && partCode < 2.5) {
            float burst = clamp(SpineLiftC.y, 0.0, 1.0);
            if (burst > 0.001) {
                int cIdx = clamp(segIdx, 0, 23);
                vec4 cd = ChainDir[cIdx];
                vec4 cc = ChainCenter[cIdx];
                float delay = cd.w;
                float u = clamp((burst - delay) / max(1.0 - delay, 0.08), 0.0, 1.0);
                // 0..0.18 阶段锁链微震发烫，0.18..1.0 阶段沿外法线与切向崩断飞散并翻滚消隐
                float fly = clamp((u - 0.18) / 0.82, 0.0, 1.0);
                float easeOut = 1.0 - (1.0 - fly) * (1.0 - fly);
                float shiver = sin(u * 46.0 + cc.w * 19.0) * (1.0 - fly) * 0.42 * clamp(u * 4.0, 0.0, 1.0);

                vec3 spinAxis = normalize(vec3(
                    sin(cc.w * 17.3 + 0.7),
                    cos(cc.w * 23.1 - 1.1),
                    sin(cc.w * 11.7 + 2.2)
                ));
                float spinAngle = fly * (5.2 + 3.6 * fract(cc.w * 7.3));
                vec3 rel = localPos - cc.xyz;
                rel = rotateRodrigues(rel, spinAxis, spinAngle);
                localNorm = rotateRodrigues(localNorm, spinAxis, spinAngle);

                vec3 disp = cd.xyz * (easeOut * 44.0 + shiver) + vec3(0.0, -fly * fly * 18.0, 0.0);
                float shrink = 1.0 - smoothstep(0.68, 1.0, fly) * 0.55;
                localPos = cc.xyz + rel * shrink + disp;
                chainAlpha = 1.0 - smoothstep(0.62, 0.98, fly);
            }
        }
    }

    vec4 viewPos = ModelViewMat * vec4(localPos, 1.0);
    gl_Position = ProjMat * viewPos;

    // 物品图标模式复用 partAux 传递前后层深度权重（0=后景刀鞘 Z<=12.8，1=前景主刀 Z>=14.5），不受外部缩放影响
    if (BladeConfig.x > 2.5) {
        partAux = smoothstep(12.9, 14.2, localPos.z);
    }

    vPartInfo = vec4(partCode, float(segIdx), partAux, chainAlpha);
    texCoord0 = UV0;
    vViewPos = viewPos.xyz;
    vViewDist = max(-viewPos.z, 0.01);

    // 伴随矩阵法线变换：同时修正非均匀缩放 scale(1.2,1.0,1.0) 且避免小缩放尺度下 inverse() 行列式下溢
    mat3 mv3 = mat3(ModelViewMat);
    vec3 c0 = mv3[0];
    vec3 c1 = mv3[1];
    vec3 c2 = mv3[2];
    float det3 = dot(c0, cross(c1, c2));
    mat3 cofMat = mat3(cross(c1, c2), cross(c2, c0), cross(c0, c1));
    vec3 vn = ((det3 < 0.0) ? -1.0 : 1.0) * (cofMat * localNorm);
    float nLen2 = dot(vn, vn);
    vViewNormal = (nLen2 > 1.0e-20) ? (vn * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);

    bool isHdrOrMaskPass = (BladeConfig.w > 0.5 && BladeConfig.w < 1.5) || (BladeConfig.w > 2.5);
    bool isDeferredBody = (BladeConfig.w > 1.5 && BladeConfig.w < 2.5);
    if (BladeConfig.z > 0.5 || isHdrOrMaskPass) {
        vLight = vec3(1.0);
    } else if (isDeferredBody && BladeLight.z > 0.5) {
        vec2 lmUv = clamp(BladeLight.xy, vec2(0.03125), vec2(0.96875));
        vLight = texture(Sampler2, lmUv).rgb;
    } else {
        vec2 lmUv = clamp(vec2(UV2) * (1.0 / 256.0) + (0.5 / 16.0), vec2(0.03125), vec2(0.96875));
        vLight = texture(Sampler2, lmUv).rgb;
    }
}
