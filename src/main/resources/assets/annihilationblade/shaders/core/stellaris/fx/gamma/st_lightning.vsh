#version 150

// 可复用 3D 体积分形闪电 Far-Face-Only 代理盒顶点着色器（Step 9.3 性能优化升级版）
// 1. 输入全局静态 36 顶点单位立方体 [-1, +1]³，构造严格右手正交基 (uAxis, axis, vAxis) 保证 GL_FRONT 剔除穿行安全；
// 2. 将 2~4 条真实 3D 分叉焊点/方向/长度的预计算从 4800 万片元上移至仅 36 顶点的顶点着色器，每帧直降十亿次哈希计算！
in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 BoltStart; // xyz=起点相对相机坐标 A, w=主干物理半径(m)
uniform vec4 BoltEnd;   // xyz=终点相对相机坐标 B, w=主干最大摆幅(m)
uniform vec4 BoltBox;   // x=横向半包络盒宽(m), y=两端延伸安全边距(m), z=invFocalPx, w=branchCount
uniform vec4 BoltState; // x=seed(0..100), y=stepBudget, z=leaderProg(0..1), w=alpha(0..1)

out vec3 vRelPos;
flat out vec3 vUAxis;
flat out vec3 vAxis;
flat out vec3 vVAxis;
flat out vec4 vBrOrigS[4];   // xyz=分叉局部焊点原点, w=分叉起始进度 s0
flat out vec4 vBrDirLen[4];  // xyz=分叉局部单位方向, w=分叉物理长度(<=0 表示禁用)

float boltHash12V(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 boltHash2V(float id, float salt) {
    return vec2(
        boltHash12V(vec2(id, salt)) * 2.0 - 1.0,
        boltHash12V(vec2(id + 31.7, salt + 19.3)) * 2.0 - 1.0
    );
}

void buildRightHandedBoltBasis(vec3 axis, out vec3 uAxis, out vec3 vAxis) {
    vec3 upRef = (abs(axis.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    uAxis = normalize(cross(upRef, axis));
    // 关键：cross(uAxis, axis) 保证 det(uAxis, axis, vAxis) = +1 严格右手系，绝不反转 GL_FRONT 剔除！
    vAxis = cross(uAxis, axis);
}

// 与片元着色器严格同源的 5 八度主干焊点求值（仅在 36 顶点运行，零片元重复开销）
vec2 evalTrunkOffsetVert(float yL, float len, float swayAmp, float seed, float pxWorld) {
    float s = clamp(yL / len, 0.0, 1.0);
    float pin = smoothstep(0.0, 0.085, s) * (1.0 - smoothstep(0.90, 1.0, s));
    vec2 outOff = vec2(0.0);
    float freq = 3.2;
    float amp = swayAmp;
    for (int k = 0; k < 5; k++) {
        float lodW = smoothstep(pxWorld * 0.65, pxWorld * 2.25, amp);
        if (lodW > 0.002) {
            float salt = seed * 17.3 + float(k) * 11.7;
            float u = s * freq + seed * (5.3 + float(k) * 3.1);
            float id = floor(u);
            float fr = u - id;
            vec2 p0 = boltHash2V(id, salt);
            vec2 p1 = boltHash2V(id + 1.0, salt);
            outOff += mix(p0, p1, fr) * (amp * lodW * pin);
        }
        freq *= 2.08;
        amp *= 0.47;
    }
    return outOff;
}

void main() {
    vec3 delta = BoltEnd.xyz - BoltStart.xyz;
    float len = max(length(delta), 0.15);
    vec3 basisAxis = delta / len;

    vec3 basisU;
    vec3 basisV;
    buildRightHandedBoltBasis(basisAxis, basisU, basisV);

    float halfW = max(BoltBox.x, 0.65);
    float endPad = max(BoltBox.y, 0.35);
    float halfLen = 0.5 * len + endPad;
    vec3 mid = 0.5 * (BoltStart.xyz + BoltEnd.xyz);

    vec3 relPos = mid
        + basisU    * (Position.x * halfW)
        + basisAxis * (Position.y * halfLen)
        + basisV    * (Position.z * halfW);

    vRelPos = relPos;
    vUAxis = basisU;
    vAxis = basisAxis;
    vVAxis = basisV;

    // 预计算最多 4 条真实 3D 分叉的焊点、方向与长度，避免片元阶段每像素重复求解
    int branchCount = clamp(int(BoltBox.w + 0.5), 0, 4);
    float swayAmp = max(BoltEnd.w, 0.35);
    float seed = BoltState.x;
    float invFocalPx = max(BoltBox.z, 0.0003);
    float midPxEst = max(max(length(mid), 0.5) * invFocalPx, 0.003);

    for (int b = 0; b < 4; b++) {
        if (b >= branchCount) {
            vBrOrigS[b] = vec4(0.0);
            vBrDirLen[b] = vec4(0.0, 1.0, 0.0, 0.0);
            continue;
        }
        float fb = float(b);
        float s0 = 0.14 + 0.62 * boltHash12V(vec2(seed * 23.1, fb * 13.7 + 1.3));
        vec2 trunkAtS0 = evalTrunkOffsetVert(s0 * len, len, swayAmp, seed, midPxEst);
        vBrOrigS[b] = vec4(trunkAtS0.x, s0 * len, trunkAtS0.y, s0);

        float azim = boltHash12V(vec2(seed * 41.3 + fb * 7.9, 5.1)) * 6.28318530718;
        float spreadSin = 0.44 + 0.34 * boltHash12V(vec2(seed * 19.7, fb * 29.3 + 2.7));
        float downCos = sqrt(max(0.15, 1.0 - spreadSin * spreadSin));
        vec3 dir = normalize(vec3(cos(azim) * spreadSin, downCos, sin(azim) * spreadSin));
        float bLen = len * (0.19 + 0.17 * boltHash12V(vec2(fb * 17.1, seed * 37.9)));
        vBrDirLen[b] = vec4(dir, bLen);
    }

    gl_Position = ProjMat * (ModelViewMat * vec4(relPos, 1.0));
}
