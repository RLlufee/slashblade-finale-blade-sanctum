// MC 26.1.2 self-contained GLSL 150 lightmap compatibility shim for archived Track-A chunk shaders.
vec4 minecraft_sample_lightmap(sampler2D lightMap, ivec2 uv) {
    return texture(lightMap, clamp(uv / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
}
