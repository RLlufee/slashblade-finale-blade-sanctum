#version 150

// 无尽星空刀体视觉顶点着色器（匹配 DefaultVertexFormat.NEW_ENTITY，0 Mixin）
// 输出精确 OBJ 局部坐标 vObjPos 与世界无极点视线方向 vWorldViewDir，供多阶 POM 刃槽与 3D 星渊腔体使用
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
uniform vec4 BladeConfig;   // x=mode(0刃身/1发光层/2刀鞘/3物品图标), y=pomSteps, z=isGui(>0.5), w=passMode(0正常/1HDR/2光影延迟本体)
uniform vec4 BladeLight;    // xy=延迟本体自定义光照图UV, z=是否启用自定义光照UV(>0.5), w=预留

out vec4 vertexColor;
out vec2 texCoord0;
out vec3 vObjPos;
out vec3 vViewPos;
out vec3 vViewNormal;
out vec3 vWorldViewDir;
out vec3 vLight;
out float vViewDist;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vertexColor = Color;
    texCoord0 = UV0;
    vObjPos = Position;
    vViewPos = viewPos.xyz;
    vViewDist = max(-viewPos.z, 0.01);

    mat3 normMat = mat3(ModelViewMat);
    vec3 vn = normMat * Normal;
    float nLen2 = dot(vn, vn);
    vViewNormal = (nLen2 > 1.0e-8) ? (vn * inversesqrt(nLen2)) : vec3(0.0, 0.0, 1.0);

    // 3D 透视下锁定在真实宇宙天球；2D GUI 施加柔和虚拟透视视向以呈现水晶纵深
    vec3 viewDirInCam;
    if (BladeConfig.z > 0.5) {
        viewDirInCam = normalize(vec3(Position.x * 0.012, Position.y * 0.012, -1.0));
    } else {
        float vpLen2 = dot(viewPos.xyz, viewPos.xyz);
        viewDirInCam = (vpLen2 > 1.0e-8) ? (viewPos.xyz * inversesqrt(vpLen2)) : vec3(0.0, 0.0, -1.0);
    }
    vec3 worldDir = (InvViewRot * vec4(viewDirInCam, 0.0)).xyz;
    float wLen2 = dot(worldDir, worldDir);
    vWorldViewDir = (wLen2 > 1.0e-8) ? (worldDir * inversesqrt(wLen2)) : vec3(0.0, 0.0, -1.0);

    bool isHdrPass = (BladeConfig.w > 0.5 && BladeConfig.w < 1.5);
    bool isDeferredBody = (BladeConfig.w > 1.5);
    if (BladeConfig.z > 0.5 || isHdrPass || (BladeConfig.x > 0.5 && BladeConfig.x < 1.5)) {
        vLight = vec3(1.0);
    } else if (isDeferredBody && BladeLight.z > 0.5) {
        vec2 lmUv = clamp(BladeLight.xy, vec2(0.03125), vec2(0.96875));
        vLight = texture(Sampler2, lmUv).rgb;
    } else {
        vec2 lmUv = clamp(vec2(UV2) * (1.0 / 256.0) + (0.5 / 16.0), vec2(0.03125), vec2(0.96875));
        vLight = texture(Sampler2, lmUv).rgb;
    }
}
