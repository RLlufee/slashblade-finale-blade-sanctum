// 输入为有符号距离，平方保留中心两侧的对称性。
float nfSquare(float d) {
    return d * d;
}

// 退化向量可能来自插值抵消、相机与顶点重合或视线与光线反向。
vec3 nfUnit(vec3 direction, vec3 fallback) {
    float l2 = dot(direction, direction);
    if (l2 > 1.0e-14 && l2 < 1.0e30) {
        return direction * inversesqrt(l2);
    }
    return fallback;
}

// 用纹素空间较长的屏幕轴确定采样层，允许 UV 在一个或两个方向上恒定。
float nfMip(vec2 dx, vec2 dy, vec2 sizePx) {
    vec2 a = dx * sizePx;
    vec2 b = dy * sizePx;
    return 0.5 * log2(clamp(max(dot(a, a), dot(b, b)), 1.0, 65536.0));
}

// 经法线投影后重建副切线，镜像 UV 通过原始副切线保留手性。
void nfUvBasis(vec3 n, vec3 px, vec3 py, vec2 uvx, vec2 uvy, out vec3 t, out vec3 b) {
    float det = uvx.x * uvy.y - uvx.y * uvy.x;
    vec3 rawT = px * uvy.y - py * uvx.y;
    vec3 rawB = py * uvx.x - px * uvy.x;
    rawT -= n * dot(n, rawT);
    vec3 crossB = cross(n, rawT);
    float l2 = dot(rawT, rawT);
    float hand = dot(crossB, rawB);
    if (abs(det) > 1.0e-12 && l2 > 1.0e-20 && l2 < 1.0e30 && abs(hand) > 1.0e-20) {
        float scale = sign(det) * inversesqrt(l2);
        t = rawT * scale;
        b = crossB * (scale * sign(hand));
    } else {
        stSafeOrthoBasis(n, t, b);
    }
}

// 半屏高度为半径单位。近距时让出准星中心，贴近镜头时扩大柔化范围。
float nfReticleVisibility(vec2 pixel, vec2 sizePx, float depth, float visibility) {
    if (visibility >= 0.99) return 1.0;
    vec2 delta = (2.0 * pixel - sizePx) / max(sizePx.y, 1.0);
    float nearWeight = 1.0 - smoothstep(0.72, 0.99, visibility);
    float approach = 1.0 - smoothstep(0.18, 0.78, depth);
    float innerR = mix(0.055, 0.13, approach);
    float outerR = mix(0.185, 0.42, approach);
    float aperture = smoothstep(innerR, outerR, length(delta));
    float fade = mix(1.0, aperture * (1.0 - 0.48 * approach), nearWeight);
    return fade < 0.001 ? 0.0 : fade;
}
