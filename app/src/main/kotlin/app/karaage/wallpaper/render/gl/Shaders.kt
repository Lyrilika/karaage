package app.karaage.wallpaper.render.gl

object Shaders {
    const val MAX_STOPS = 16

    const val LAYER_VERTEX = """#version 300 es
layout(location = 0) in vec4 aPlace;
uniform mat4 uMatrix;
uniform vec4 uArea;
uniform vec2 uPad;
out vec2 vLocal;
out vec2 vUv;
invariant gl_Position;
void main() {
    vec2 push = aPlace.zw * uPad;
    vLocal = uArea.xy + aPlace.xy * uArea.zw + push;
    vUv = aPlace.xy + push / uArea.zw;
    gl_Position = uMatrix * vec4(vLocal, 0.0, 1.0);
    gl_Position.z = 0.0;
}"""

    const val INNER = 1
    const val GRADIENT = 2
    const val GROUP = 4
    const val SMOOTH = 8
    const val IMAGE = 16
    const val FETCH = 32
    const val FETCH_ARM = 64

    fun blending(code: Int): Int = code shl BLEND_SHIFT

    fun layerFragment(variant: Int): String = buildString {
        append("#version 300 es\n")
        if (variant and FETCH != 0) append("#extension GL_EXT_shader_framebuffer_fetch : require\n#define FETCH\n")
        if (variant and FETCH_ARM != 0) append("#extension GL_ARM_shader_framebuffer_fetch : require\n#define FETCH_ARM\n")
        append("precision highp float;\nprecision highp int;\n")
        if (variant shr BLEND_SHIFT != 0) append("#define BLEND ${variant shr BLEND_SHIFT}\n")
        if (variant and INNER != 0) append("#define INNER\n")
        if (variant and GRADIENT != 0) append("#define GRADIENT\n")
        if (variant and GROUP != 0) append("#define GROUP\n")
        if (variant and SMOOTH != 0) append("#define SMOOTH\n")
        if (variant and IMAGE != 0) append("#define IMAGE\n")
        append("#define MAX_STOPS $MAX_STOPS\n")
        append(LAYER_FRAGMENT)
    }

    private const val BLEND_SHIFT = 8

    private const val LAYER_FRAGMENT = """
in vec2 vLocal;
in vec2 vUv;
#ifdef FETCH
layout(location = 0) inout vec4 fragment;
#else
layout(location = 0) out vec4 fragment;
#endif
uniform vec4 uBounds;
uniform vec2 uViewport;
uniform ivec2 uShift;
uniform vec4 uBackground;
uniform vec4 uBorderColor;
uniform float uBorderWidth;
uniform float uRadius;
uniform float uOpacity;
uniform int uMask;
uniform int uHasTexture;
uniform vec4 uTextureRect;
uniform float uFlip;
uniform float uMirror;
uniform sampler2D uTexture;
uniform int uHasColorMatrix;
uniform mat4 uColorMatrix;
uniform vec4 uColorBias;

#ifdef INNER
#define coverage(point, rect, radius) 1.0
#else
float coverage(vec2 point, vec4 rect, float radius) {
    vec2 halfSize = rect.zw * 0.5;
    float r = min(radius, min(halfSize.x, halfSize.y));
    vec2 q = abs(point - rect.xy - halfSize) - halfSize + r;
    float d = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    float g = max(length(vec2(dFdx(d), dFdy(d))), 1e-6);
    return clamp(0.5 - d / g, 0.0, 1.0);
}
#endif

#ifdef GRADIENT
uniform int uGradientType;
uniform int uStopCount;
uniform vec4 uStops[MAX_STOPS];
uniform float uLocations[MAX_STOPS];
uniform vec4 uGradientLine;

vec4 gradient(vec2 unit) {
    vec2 start = uGradientLine.xy;
    vec2 delta = uGradientLine.zw - start;
    float t;
    if (uGradientType == 1) {
        t = length((unit - start) / max(abs(delta), vec2(1e-5)));
    } else if (uGradientType == 2) {
        vec2 v = unit - start;
        t = fract((atan(v.y, v.x) - atan(delta.y, delta.x)) / 6.28318530718);
    } else {
        t = dot(unit - start, delta) / max(dot(delta, delta), 1e-8);
    }
    vec4 color = uStops[0];
    for (int i = 1; i < uStopCount; i++) {
        float span = max(uLocations[i] - uLocations[i - 1], 1e-6);
        color = mix(color, uStops[i], clamp((t - uLocations[i - 1]) / span, 0.0, 1.0));
    }
    return color;
}
#endif

#ifdef BLEND
uniform sampler2D uBackdrop;

float lum(vec3 c) { return dot(c, vec3(0.3, 0.59, 0.11)); }
float sat(vec3 c) { return max(max(c.r, c.g), c.b) - min(min(c.r, c.g), c.b); }

vec3 clipColor(vec3 c) {
    float l = lum(c);
    float n = min(min(c.r, c.g), c.b);
    float x = max(max(c.r, c.g), c.b);
    if (n < 0.0) c = l + (c - l) * l / max(l - n, 1e-6);
    if (x > 1.0) c = l + (c - l) * (1.0 - l) / max(x - l, 1e-6);
    return c;
}

vec3 setLum(vec3 c, float l) { return clipColor(c + (l - lum(c))); }

vec3 setSat(vec3 c, float s) {
    float n = min(min(c.r, c.g), c.b);
    float x = max(max(c.r, c.g), c.b);
    return x > n ? (c - n) * s / (x - n) : vec3(0.0);
}

vec3 hardLight(vec3 b, vec3 s) {
    return mix(2.0 * b * s, 1.0 - 2.0 * (1.0 - b) * (1.0 - s), step(0.5, s));
}

vec3 dodge(vec3 b, vec3 s) {
    return mix(mix(min(vec3(1.0), b / max(1.0 - s, 1e-5)), vec3(1.0), step(1.0, s)), vec3(0.0), step(b, vec3(0.0)));
}

vec3 burn(vec3 b, vec3 s) {
    return mix(mix(1.0 - min(vec3(1.0), (1.0 - b) / max(s, 1e-5)), vec3(0.0), step(s, vec3(0.0))), vec3(1.0), step(vec3(1.0), b));
}

vec3 softLight(vec3 b, vec3 s) {
    vec3 d = mix(((16.0 * b - 12.0) * b + 4.0) * b, sqrt(b), step(0.25, b));
    return mix(b - (1.0 - 2.0 * s) * b * (1.0 - b), b + (2.0 * s - 1.0) * (d - b), step(0.5, s));
}

vec3 blend(vec3 b, vec3 s) {
#if BLEND == 1
    return b * s;
#elif BLEND == 2
    return b + s - b * s;
#elif BLEND == 3
    return hardLight(s, b);
#elif BLEND == 4
    return min(b, s);
#elif BLEND == 5
    return max(b, s);
#elif BLEND == 6
    return dodge(b, s);
#elif BLEND == 7
    return burn(b, s);
#elif BLEND == 8
    return softLight(b, s);
#elif BLEND == 9
    return hardLight(b, s);
#elif BLEND == 10
    return abs(b - s);
#elif BLEND == 11
    return b + s - 2.0 * b * s;
#elif BLEND == 12
    return setLum(setSat(s, sat(b)), lum(b));
#elif BLEND == 13
    return setLum(setSat(b, sat(s)), lum(b));
#elif BLEND == 14
    return setLum(s, lum(b));
#elif BLEND == 15
    return setLum(b, lum(s));
#elif BLEND == 16
    return max(b + s - 1.0, 0.0);
#else
    return s;
#endif
}
#endif

void main() {
#ifdef IMAGE
    fragment = texture(uTexture, vUv) * uOpacity;
#else
#ifdef GROUP
#ifdef SMOOTH
    vec4 color = texture(uTexture, (gl_FragCoord.xy + vec2(uShift)) / uViewport);
#else
    vec4 color = texelFetch(uTexture, ivec2(gl_FragCoord.xy) + uShift, 0);
#endif
    if (uMask == 1) color *= coverage(vLocal, uBounds, uRadius);
#else
    float shape = coverage(vLocal, uBounds, uRadius);
#ifdef GRADIENT
    vec4 color = gradient((vLocal - uBounds.xy) / uBounds.zw) * shape;
#else
    vec4 color = uBackground * shape;
#endif
    if (uHasTexture == 1) {
#ifdef INNER
        vec2 uv = vUv;
#else
        vec2 uv = (vLocal - uTextureRect.xy) / uTextureRect.zw;
        uv.y = mix(uv.y, 1.0 - uv.y, uFlip);
        uv.x = mix(uv.x, 1.0 - uv.x, uMirror);
#endif
        vec4 image = texture(uTexture, clamp(uv, 0.0, 1.0)) * coverage(vLocal, uTextureRect, 0.0);
        if (uMask == 1) image *= shape;
        color = image + color * (1.0 - image.a);
    }
#ifndef INNER
    if (uBorderWidth > 0.0) {
        vec4 inner = vec4(uBounds.xy + uBorderWidth, uBounds.zw - 2.0 * uBorderWidth);
        float hole = inner.z > 0.0 && inner.w > 0.0 ? coverage(vLocal, inner, max(uRadius - uBorderWidth, 0.0)) : 0.0;
        vec4 border = uBorderColor * max(shape - hole, 0.0);
        color = border + color * (1.0 - border.a);
    }
#endif
#endif
    if (uHasColorMatrix == 1 && color.a > 0.0) {
        vec4 straight = vec4(color.rgb / color.a, color.a);
        straight = clamp(uColorMatrix * straight + uColorBias, 0.0, 1.0);
        color = vec4(straight.rgb * straight.a, straight.a);
    }
    color *= uOpacity;
#ifdef BLEND
#if defined(FETCH)
    vec4 backdrop = fragment;
#elif defined(FETCH_ARM)
    vec4 backdrop = gl_LastFragColorARM;
#else
    vec4 backdrop = texelFetch(uBackdrop, ivec2(gl_FragCoord.xy), 0);
#endif
    vec3 cs = color.a > 0.0 ? color.rgb / color.a : vec3(0.0);
    vec3 cb = backdrop.a > 0.0 ? backdrop.rgb / backdrop.a : vec3(0.0);
    vec3 mixed = clamp(blend(clamp(cb, 0.0, 1.0), clamp(cs, 0.0, 1.0)), 0.0, 1.0);
    color = vec4(
        color.rgb * (1.0 - backdrop.a) + backdrop.rgb * (1.0 - color.a) + mixed * color.a * backdrop.a,
        color.a + backdrop.a * (1.0 - color.a));
#endif
    fragment = color;
#endif
}"""

    const val PARTICLE_VERTEX = """#version 300 es
layout(location = 0) in vec2 aPosition;
layout(location = 1) in vec2 aUv;
layout(location = 2) in vec4 aColor;
uniform mat4 uMatrix;
out vec2 vUv;
out vec4 vColor;
void main() {
    vUv = aUv;
    vColor = aColor;
    gl_Position = uMatrix * vec4(aPosition, 0.0, 1.0);
    gl_Position.z = 0.0;
}"""

    const val PARTICLE_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
in vec4 vColor;
out vec4 fragment;
uniform sampler2D uTexture;
void main() {
    vec4 image = texture(uTexture, vUv);
    fragment = vec4(image.rgb * vColor.rgb, image.a) * vColor.a;
}"""

    const val BLUR_VERTEX = """#version 300 es
layout(location = 0) in vec2 aPosition;
out vec2 vUv;
void main() {
    vUv = aPosition;
    gl_Position = vec4(aPosition * 2.0 - 1.0, 0.0, 1.0);
}"""

    const val BLUR_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragment;
uniform sampler2D uTexture;
uniform vec2 uStep;
uniform float uSigma;
void main() {
    vec4 sum = texture(uTexture, vUv);
    float total = 1.0;
    if (uSigma > 0.0) {
        for (int i = 1; i <= 14; i++) {
            float d = float(i);
            float w = exp(-0.5 * d * d / (uSigma * uSigma));
            sum += w * (texture(uTexture, vUv + uStep * d) + texture(uTexture, vUv - uStep * d));
            total += 2.0 * w;
        }
    }
    fragment = sum / total;
}"""
}
