#version 150

// Step 7.2：SA A4 七星星矢共享 D24 双通道（body / hdr）顶点着色器
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;  // r=energyEnv, g=areaComp, b=seed01, a=alpha
out vec2 vUv;          // x=环向/径向 u, y=沿矛轴 along(0=矛尖/接地, 1=天顶起点)
out vec3 vRelPos;
out vec3 vWorldNormal;
flat out int vRole;    // 0=实心矛体, 1=八面晶锋, 2=螺旋能量带, 3=切地激波环, 4=瞄准引导针, 5=天顶聚能环
out float vPinch;      // 0..1 捏缩/波环进度
out float vFeather;    // 0..1 末端羽化
flat out int vSubIdx;  // 0..2 螺旋带/激波环序号

void main() {
    gl_Position = ProjMat * (ModelViewMat * vec4(Position, 1.0));
    vertexColor = Color;
    vUv = UV0;
    vRelPos = Position;

    float nLen2 = dot(Normal, Normal);
    vWorldNormal = (nLen2 > 1.0e-8) ? (Normal * inversesqrt(nLen2)) : vec3(0.0, 1.0, 0.0);

    vRole = UV1.x;
    vPinch = clamp(float(UV1.y), 0.0, 30000.0) * (1.0 / 30000.0);
    vFeather = clamp(float(UV2.x), 0.0, 30000.0) * (1.0 / 30000.0);
    vSubIdx = UV2.y;
}
