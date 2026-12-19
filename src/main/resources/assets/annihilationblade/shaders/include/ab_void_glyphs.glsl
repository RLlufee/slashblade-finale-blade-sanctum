// 湮灭之刃 3.0 SE 6「虚无权域」零嵌套矢量 SDF 工业等宽字形库（OpenGL 3.2 Core / GLSL 150）
// 零纹理、零 fwidth 动态分支 UB，未安装 Modern UI 时仍保持印刷级锐利矢量字形。
// 单字局部坐标系：x ∈ [-0.34, 0.34], y ∈ [-0.50, 0.50]（字距步进推荐 0.92）。

float abGlyphSeg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1.0e-6), 0.0, 1.0);
    return length(pa - ba * h);
}

float abGlyphBox(vec2 p, vec2 b) {
    vec2 q = abs(p) - b;
    return length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0);
}

// 字符编码：
//   0..9   -> '0'..'9'
//   10..35 -> 'A'..'Z'
//   36='['  37=']'  38='-'  39='/'  40=':'  41='.'  42=' '  43='∅'
float abGlyphDist(vec2 p, int ch) {
    float d = 1.0e4;
    if (ch == 42 || abs(p.x) > 0.56 || abs(p.y) > 0.72) {
        return d;
    }
    const float w = 0.28;
    const float h = 0.46;
    if (ch == 0 || ch == 24) { // 0, O
        d = abs(abGlyphBox(p, vec2(w, h)) );
        if (ch == 0) d = min(d, abGlyphSeg(p, vec2(-w * 0.65, -h * 0.65), vec2(w * 0.65, h * 0.65)));
    } else if (ch == 1) { // 1
        d = abGlyphSeg(p, vec2(0.02, -h), vec2(0.02, h));
        d = min(d, abGlyphSeg(p, vec2(-0.18, h * 0.62), vec2(0.02, h)));
        d = min(d, abGlyphSeg(p, vec2(-0.20, -h), vec2(0.22, -h)));
    } else if (ch == 2) { // 2
        d = abGlyphSeg(p, vec2(-w, h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(w, 0.0), vec2(-w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(-w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
    } else if (ch == 3) { // 3
        d = abGlyphSeg(p, vec2(-w, h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w * 0.7, 0.0), vec2(w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
    } else if (ch == 4) { // 4
        d = abGlyphSeg(p, vec2(-w, h), vec2(-w, 0.0));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(w * 0.65, h), vec2(w * 0.65, -h)));
    } else if (ch == 5 || ch == 28) { // 5, S
        d = abGlyphSeg(p, vec2(w, h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(-w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(w, 0.0), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(w, -h), vec2(-w, -h)));
    } else if (ch == 6) { // 6
        d = abGlyphSeg(p, vec2(w, h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(-w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(w, -h), vec2(w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(w, 0.0)));
    } else if (ch == 7) { // 7
        d = abGlyphSeg(p, vec2(-w, h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(-0.04, -h)));
    } else if (ch == 8) { // 8
        d = abs(abGlyphBox(p, vec2(w, h)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(w, 0.0)));
    } else if (ch == 9) { // 9
        d = abGlyphSeg(p, vec2(-w, h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(-w, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(w, 0.0)));
    } else if (ch == 10) { // A
        d = abGlyphSeg(p, vec2(-w, -h), vec2(0.0, h));
        d = min(d, abGlyphSeg(p, vec2(0.0, h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w * 0.62, -0.06), vec2(w * 0.62, -0.06)));
    } else if (ch == 11) { // B
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w * 0.68, h)));
        d = min(d, abGlyphSeg(p, vec2(w * 0.68, h), vec2(w * 0.88, h * 0.48)));
        d = min(d, abGlyphSeg(p, vec2(w * 0.88, h * 0.48), vec2(w * 0.55, 0.02)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.02), vec2(w * 0.65, 0.02)));
        d = min(d, abGlyphSeg(p, vec2(w * 0.65, 0.02), vec2(w, -h * 0.46)));
        d = min(d, abGlyphSeg(p, vec2(w, -h * 0.46), vec2(w * 0.68, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w * 0.68, -h)));
    } else if (ch == 12) { // C
        d = abGlyphSeg(p, vec2(w, h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(-w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
    } else if (ch == 13) { // D
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w * 0.52, h)));
        d = min(d, abGlyphSeg(p, vec2(w * 0.52, h), vec2(w, h * 0.42)));
        d = min(d, abGlyphSeg(p, vec2(w, h * 0.42), vec2(w, -h * 0.42)));
        d = min(d, abGlyphSeg(p, vec2(w, -h * 0.42), vec2(w * 0.52, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w * 0.52, -h)));
    } else if (ch == 14) { // E
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w, h)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.0), vec2(w * 0.72, 0.0)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
    } else if (ch == 15) { // F
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w, h)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.04), vec2(w * 0.72, 0.04)));
    } else if (ch == 16) { // G
        d = abGlyphSeg(p, vec2(w, h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(-w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(w, -h), vec2(w, -0.02)));
        d = min(d, abGlyphSeg(p, vec2(0.02, -0.02), vec2(w, -0.02)));
    } else if (ch == 18) { // I
        d = abGlyphSeg(p, vec2(0.0, -h), vec2(0.0, h));
        d = min(d, abGlyphSeg(p, vec2(-0.18, h), vec2(0.18, h)));
        d = min(d, abGlyphSeg(p, vec2(-0.18, -h), vec2(0.18, -h)));
    } else if (ch == 19) { // J
        d = abGlyphSeg(p, vec2(w * 0.65, h), vec2(w * 0.65, -h));
        d = min(d, abGlyphSeg(p, vec2(w * 0.65, -h), vec2(-w * 0.65, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w * 0.65, -h), vec2(-w * 0.65, -0.10)));
    } else if (ch == 21) { // L
        d = abGlyphSeg(p, vec2(-w, h), vec2(-w, -h));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
    } else if (ch == 22) { // M
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(0.0, -0.06)));
        d = min(d, abGlyphSeg(p, vec2(0.0, -0.06), vec2(w, h)));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(w, -h)));
    } else if (ch == 23) { // N
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(w, -h), vec2(w, h)));
    } else if (ch == 25) { // P
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w, h)));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(w, 0.02)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.02), vec2(w, 0.02)));
    } else if (ch == 27) { // R
        d = abGlyphSeg(p, vec2(-w, -h), vec2(-w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w, h)));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(w, 0.04)));
        d = min(d, abGlyphSeg(p, vec2(-w, 0.04), vec2(w, 0.04)));
        d = min(d, abGlyphSeg(p, vec2(-0.02, 0.04), vec2(w, -h)));
    } else if (ch == 29) { // T
        d = abGlyphSeg(p, vec2(-w, h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(0.0, h), vec2(0.0, -h)));
    } else if (ch == 30) { // U
        d = abGlyphSeg(p, vec2(-w, h), vec2(-w, -h));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
        d = min(d, abGlyphSeg(p, vec2(w, -h), vec2(w, h)));
    } else if (ch == 31) { // V
        d = abGlyphSeg(p, vec2(-w, h), vec2(0.0, -h));
        d = min(d, abGlyphSeg(p, vec2(0.0, -h), vec2(w, h)));
    } else if (ch == 33) { // X
        d = abGlyphSeg(p, vec2(-w, -h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(-w, h), vec2(w, -h)));
    } else if (ch == 34) { // Y
        d = abGlyphSeg(p, vec2(-w, h), vec2(0.0, 0.04));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(0.0, 0.04)));
        d = min(d, abGlyphSeg(p, vec2(0.0, 0.04), vec2(0.0, -h)));
    } else if (ch == 35) { // Z
        d = abGlyphSeg(p, vec2(-w, h), vec2(w, h));
        d = min(d, abGlyphSeg(p, vec2(w, h), vec2(-w, -h)));
        d = min(d, abGlyphSeg(p, vec2(-w, -h), vec2(w, -h)));
    } else if (ch == 36) { // [
        d = abGlyphSeg(p, vec2(-0.12, -h * 1.08), vec2(-0.12, h * 1.08));
        d = min(d, abGlyphSeg(p, vec2(-0.12, h * 1.08), vec2(0.18, h * 1.08)));
        d = min(d, abGlyphSeg(p, vec2(-0.12, -h * 1.08), vec2(0.18, -h * 1.08)));
    } else if (ch == 37) { // ]
        d = abGlyphSeg(p, vec2(0.12, -h * 1.08), vec2(0.12, h * 1.08));
        d = min(d, abGlyphSeg(p, vec2(-0.18, h * 1.08), vec2(0.12, h * 1.08)));
        d = min(d, abGlyphSeg(p, vec2(-0.18, -h * 1.08), vec2(0.12, -h * 1.08)));
    } else if (ch == 38) { // -
        d = abGlyphSeg(p, vec2(-0.22, 0.0), vec2(0.22, 0.0));
    } else if (ch == 39) { // /
        d = abGlyphSeg(p, vec2(-0.22, -h), vec2(0.22, h));
    } else if (ch == 40) { // :
        d = min(length(p - vec2(0.0, 0.22)), length(p - vec2(0.0, -0.22))) - 0.02;
    } else if (ch == 41) { // .
        d = length(p - vec2(0.0, -h * 0.88)) - 0.025;
    } else if (ch == 43) { // ∅
        d = abs(length(p) - 0.34);
        d = min(d, abGlyphSeg(p, vec2(-0.32, -0.44), vec2(0.32, 0.44)));
    }
    return d;
}

float abStrokeGlyph(float dist, float strokeHalf, float aaPx) {
    float aa = max(aaPx, 0.012);
    return 1.0 - smoothstep(strokeHalf - aa * 0.35, strokeHalf + aa, dist);
}

// 绘制 "[REDACTED]"（10 字符居中，总宽 ~9.2，高 ~1.0）
float abWordRedacted(vec2 p, float strokeHalf, float aaPx) {
    const int chars[10] = int[10](36, 27, 14, 13, 10, 12, 29, 14, 13, 37);
    const float pitch = 0.88;
    float shifted = p.x / pitch + 5.0;
    int idx = int(floor(shifted));
    if (idx < 0 || idx >= 10) return 0.0;
    vec2 lp = vec2((fract(shifted) - 0.5) * pitch, p.y);
    return abStrokeGlyph(abGlyphDist(lp, chars[idx]), strokeHalf, aaPx);
}

// 绘制 "VOID // NULL"（12 字符居中）
float abWordVoidNull(vec2 p, float strokeHalf, float aaPx) {
    const int chars[12] = int[12](31, 24, 18, 13, 42, 39, 39, 42, 23, 30, 21, 21);
    const float pitch = 0.88;
    float shifted = p.x / pitch + 6.0;
    int idx = int(floor(shifted));
    if (idx < 0 || idx >= 12) return 0.0;
    vec2 lp = vec2((fract(shifted) - 0.5) * pitch, p.y);
    return abStrokeGlyph(abGlyphDist(lp, chars[idx]), strokeHalf, aaPx);
}

// 绘制 "FORMAT // PURGED"（16 字符居中）
float abWordFormatPurged(vec2 p, float strokeHalf, float aaPx) {
    const int chars[16] = int[16](15, 24, 27, 22, 10, 29, 42, 39, 39, 42, 25, 30, 27, 16, 14, 13);
    const float pitch = 0.88;
    float shifted = p.x / pitch + 8.0;
    int idx = int(floor(shifted));
    if (idx < 0 || idx >= 16) return 0.0;
    vec2 lp = vec2((fract(shifted) - 0.5) * pitch, p.y);
    return abStrokeGlyph(abGlyphDist(lp, chars[idx]), strokeHalf, aaPx);
}

// 绘制 "OBJ-XX // 0.XX"（14 字符居中，id ∈ [0..99], sec ∈ [0..9.99]）
float abWordObjCountdown(vec2 p, int id, float sec, float strokeHalf, float aaPx) {
    int safeId = clamp(id, 0, 99);
    int cs = clamp(int(floor(sec * 100.0 + 0.5)), 0, 999);
    int d0 = cs / 100;
    int d1 = (cs / 10) % 10;
    int d2 = cs % 10;
    const float pitch = 0.84;
    float shifted = p.x / pitch + 7.0;
    int idx = int(floor(shifted));
    if (idx < 0 || idx >= 14) return 0.0;
    int ch = 42;
    if (idx == 0) ch = 24;
    else if (idx == 1) ch = 11;
    else if (idx == 2) ch = 19;
    else if (idx == 3) ch = 38;
    else if (idx == 4) ch = safeId / 10;
    else if (idx == 5) ch = safeId % 10;
    else if (idx == 7) ch = 39;
    else if (idx == 8) ch = 39;
    else if (idx == 10) ch = d0;
    else if (idx == 11) ch = 41;
    else if (idx == 12) ch = d1;
    else if (idx == 13) ch = d2;
    vec2 lp = vec2((fract(shifted) - 0.5) * pitch, p.y);
    return abStrokeGlyph(abGlyphDist(lp, ch), strokeHalf, aaPx);
}

// 程序化机密条形码条纹（u ∈ [0, 1]）
float abBarcodeStrip(float u, float seedVal, float bars) {
    float cell = floor(u * bars);
    float f = fract(u * bars);
    float h = fract(sin(cell * 127.1 + seedVal * 311.7) * 43758.5453);
    float thick = 0.28 + 0.52 * step(0.55, h);
    float present = step(0.22, h);
    return present * step(abs(f - 0.5), thick * 0.5);
}
