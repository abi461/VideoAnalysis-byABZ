package com.taktik.app.render

object ChromaKeyShader {

    const val VERTEX_SHADER: String = """#version 300 es
layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aTexCoord;
out vec2 vTexCoord;

void main() {
    vTexCoord = aTexCoord;
    gl_Position = vec4(aPosition, 0.0, 1.0);
}
"""

    const val FRAGMENT_SHADER: String = """#version 300 es
precision mediump float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uVideoTex;
uniform sampler2D uUnderLayerTex;
uniform int uEnabled;
uniform float uHueCenter;
uniform float uHueRange;
uniform float uSatMin;
uniform float uShadowSoftness;

vec3 rgbToHsv(vec3 c) {
    vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
    vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
    vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
    float d = q.x - min(q.w, q.y);
    float e = 1.0e-10;
    return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
}
"""
    const val FRAGMENT_MAIN: String = """
void main() {
    vec4 videoCol = texture(uVideoTex, vTexCoord);
    vec4 underCol = texture(uUnderLayerTex, vTexCoord);

    if (uEnabled == 0 || underCol.a <= 0.001) {
        fragColor = videoCol;
        return;
    }

    vec3 hsv = rgbToHsv(videoCol.rgb);
    float hueDeg = hsv.x * 360.0;
    float hueDiff = abs(hueDeg - uHueCenter);
    hueDiff = min(hueDiff, 360.0 - hueDiff);

    float hueMask = 1.0 - smoothstep(uHueRange * 0.65, uHueRange, hueDiff);
    float satMask = smoothstep(uSatMin * 0.6, uSatMin, hsv.y);
    float shadowMask = smoothstep(0.06, 0.06 + max(uShadowSoftness, 0.05), hsv.z);

    float grassMask = clamp(hueMask * satMask * shadowMask, 0.0, 1.0);
    vec3 blended = mix(videoCol.rgb, underCol.rgb, underCol.a * grassMask);
    fragColor = vec4(blended, 1.0);
}
"""

    fun fullFragmentSource(): String = FRAGMENT_SHADER + FRAGMENT_MAIN
}
