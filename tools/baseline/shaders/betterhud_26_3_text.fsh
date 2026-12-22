#version 330
#extension GL_ARB_separate_shader_objects : require

#define HUD_USE_LOCATION



#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

uniform sampler2D Sampler0;

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

#if defined(VULKAN) || defined(HUD_USE_LOCATION)
layout(location = 5) in vec2 hudFill;
layout(location = 6) in vec2 hudQuadUV;
layout(location = 7) in float hudCornerRadius;
layout(location = 8) in vec2 hudScreenPos;
#else
in vec2 hudFill;
in vec2 hudQuadUV;
in float hudCornerRadius;
in vec2 hudScreenPos;
#endif
bool shouldDiscard(vec2 uv, float fill, int splitType) {
    if (fill <= 0.0) return true;
    if (fill >= 1.0) return false;
    if (splitType == 0) return uv.x > fill;
    if (splitType == 1) return uv.x < (1.0 - fill);
    if (splitType == 2) return uv.y < (1.0 - fill);
    if (splitType == 3) return uv.y > fill;
    float PI = 3.1415926535;
    float d = -(atan(uv.y - 0.5, uv.x - 0.5) + PI / 2.0);
    if (splitType == 5) d = -d;
    if (d < 0.0) d += 2.0 * PI;
    if (d > 2.0 * PI) d -= 2.0 * PI;
    return d > (fill * 2.0 * PI);
}

vec4 calculateFinalColor(vec4 color) {
#ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
#endif

#if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)

#ifdef OIT_ACCUMULATE
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
#else
    vec4 fogColor = FogColor;
#endif

    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);
    #endif

    return color;
}

void main() {
#ifdef IS_GRAYSCALE
    vec4 texColor = texture(Sampler0, texCoord0).rrrr;
#else
    vec4 texColor = texture(Sampler0, texCoord0);
#endif

    vec4 color = texColor * vertexColor * ColorModulator;

    if (hudFill.x >= 0.0) {
    if (shouldDiscard(hudQuadUV, hudFill.x, int(hudFill.y + 0.5))) {
        discard;
    }
}
if (hudCornerRadius > 0.0) {
    vec2 hsx = dFdx(hudScreenPos);
    vec2 hsy = dFdy(hudScreenPos);
    vec2 hux = dFdx(hudQuadUV);
    vec2 huy = dFdy(hudQuadUV);
    mat2 huvJ = mat2(hux, huy);
    if (abs(determinant(huvJ)) >= 1e-12) {
        mat2 hJ = mat2(hsx, hsy) * inverse(huvJ);
        vec2 hc00 = hudScreenPos - hJ * hudQuadUV;
        vec2 hc10 = hc00 + hJ[0];
        vec2 hc01 = hc00 + hJ[1];
        vec2 hc11 = hc10 + hJ[1];
        vec2 hpmin = min(min(hc00, hc10), min(hc01, hc11));
        vec2 hpmax = max(max(hc00, hc10), max(hc01, hc11));
        vec2 hrmin = hpmin;
        vec2 hrmax = hpmax;
        if (hudFill.x >= 0.0) {
            float hfill = clamp(hudFill.x, 0.0, 1.0);
            int hsplit = int(hudFill.y + 0.5);
            if (hsplit == 0) hrmax.x = mix(hpmin.x, hpmax.x, hfill);
            else if (hsplit == 1) hrmin.x = mix(hpmax.x, hpmin.x, hfill);
            else if (hsplit == 2) hrmin.y = mix(hpmax.y, hpmin.y, hfill);
            else if (hsplit == 3) hrmax.y = mix(hpmin.y, hpmax.y, hfill);
        }
        float hw = hrmax.x - hrmin.x;
        float hh = hrmax.y - hrmin.y;
        float hfullH = hpmax.y - hpmin.y;
        float hr = clamp(hudCornerRadius * hfullH, 0.0, 0.5 * min(hw, hh));
        if (hr > 0.0) {
            vec2 hhalf = 0.5 * (hrmax - hrmin);
            vec2 hq = abs(hudScreenPos - 0.5 * (hrmin + hrmax)) - (hhalf - vec2(hr));
            float hd = length(max(hq, 0.0)) + min(max(hq.x, hq.y), 0.0) - hr;
            float hpx = max(fwidth(hudScreenPos.x), fwidth(hudScreenPos.y));
            color.a *= clamp(0.5 - hd / hpx, 0.0, 1.0);
        }
    }
}

    if (color.a < 0.1) {
        discard;
    }

#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
#else
    fragColor = calculateFinalColor(color);
#endif
}