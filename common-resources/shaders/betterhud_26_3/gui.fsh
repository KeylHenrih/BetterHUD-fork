#version 330
#extension GL_ARB_separate_shader_objects : require

// Can't moj_import in things used during startup, when resource packs don't exist.
// This is a copy of dynamicimports.glsl, as in vanilla gui.fsh.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

#TabSettings

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 screenPos;
layout(location = 2) in vec2 quadUV;
layout(location = 3) in vec2 guiScreen;

layout(location = 0) out vec4 fragColor;

float aspectMod(float x, float m) {
    return x - m * floor(x / m);
}

// Signed distance to the corner circle; clamp to a one-pixel antialiasing band.
float cornerCoverage(vec2 p, vec2 center, float radius, float px) {
    float d = length(p - center) - radius;
    return clamp(0.5 - d / px, 0.0, 1.0);
}

void main() {
    vec4 color = vertexColor;
    if (color.a == 0.0) {
        discard;
    }

    // Reconstruct this quad's bounds in GUI pixels from its own surface.
    // Each GUI fill is a single axis-aligned quad drawn in its own draw call.
    // The full 2x2 Jacobian works for any corner labeling (rotation/reflection):
    // gl_VertexID alignment can differ between first- and third-person HUD layouts.
    vec2 screenDx = dFdx(screenPos);
    vec2 screenDy = dFdy(screenPos);
    vec2 uvDx = dFdx(quadUV);
    vec2 uvDy = dFdy(quadUV);
    mat2 uvJ = mat2(uvDx, uvDy);
    float uvDet = determinant(uvJ);
    if (abs(uvDet) < 1e-12) {
        fragColor = color * ColorModulator;
        return;
    }
    mat2 screenJ = mat2(screenDx, screenDy);
    mat2 J = screenJ * inverse(uvJ);

    vec2 corner00 = screenPos - J * quadUV;
    vec2 corner10 = corner00 + J[0];
    vec2 corner01 = corner00 + J[1];
    vec2 corner11 = corner10 + J[1];
    float x0 = min(min(corner00.x, corner10.x), min(corner01.x, corner11.x));
    float x1 = max(max(corner00.x, corner10.x), max(corner01.x, corner11.x));
    float y0 = min(min(corner00.y, corner10.y), min(corner01.y, corner11.y));
    float y1 = max(max(corner00.y, corner10.y), max(corner01.y, corner11.y));
    float quadWidth = x1 - x0;
    float quadHeight = y1 - y0;

    // Vanilla tab panel background: 0x80000000, centered horizontally.
    bool panelColor = color.r < 0.004 && color.g < 0.004 && color.b < 0.004
        && abs(color.a - 0.5019608) < 0.0059;
    bool centered = abs((x0 + x1) - 2.0 * floor(guiScreen.x * 0.5)) < 0.75;

#if TAB_REMOVE_ROW_BACKGROUND
    // Per-row tab list backgrounds: exactly 8 px tall, drawn on the 9 px row
    // grid starting at y=10 (no header) or y=11+9*lines (with header). The
    // color is either 0x20FFFFFF or black with chat background opacity.
    if (quadHeight > 7.75 && quadHeight < 8.25 && y0 > 9.5) {
        bool defaultRowColor = color.r > 0.996 && color.g > 0.996 && color.b > 0.996
            && abs(color.a - 0.1254902) < 0.0059;
        bool blackRowColor = color.r < 0.004 && color.g < 0.004 && color.b < 0.004;
        float rowRem = aspectMod(y0 - 10.0, 9.0);
        bool onRowGrid = rowRem < 0.25 || rowRem > 8.75 || abs(rowRem - 1.0) < 0.25;
        if ((defaultRowColor || blackRowColor) && onRowGrid) {
            discard;
        }
    }
#endif

#if TAB_ROUNDED_CORNERS
    bool tabPanel = panelColor && centered && quadHeight >= 9.5 && y0 >= 8.5;
    if (tabPanel) {
        float radius = min(TAB_CORNER_RADIUS, 0.5 * min(quadWidth, quadHeight));
        float px = max(fwidth(screenPos.x), fwidth(screenPos.y));
        float coverage = 1.0;
        // Top edge of the tab panel is always y=9.
        if (y0 < 9.5) {
            float top = y0;
            if (screenPos.y < top + radius) {
                if (screenPos.x < x0 + radius) {
                    coverage = min(coverage, cornerCoverage(screenPos, vec2(x0 + radius, top + radius), radius, px));
                }
                if (screenPos.x > x1 - radius) {
                    coverage = min(coverage, cornerCoverage(screenPos, vec2(x1 - radius, top + radius), radius, px));
                }
            }
        }
        // Only the last tab panel fill (footer) gets rounded bottom corners:
        // y0 = 11 + 9*(header lines + rows).
        float footerRem = aspectMod(y0 - 11.0, 9.0);
        bool footerQuad = y0 >= 10.5 && (footerRem < 0.25 || footerRem > 8.75);
        if (footerQuad) {
            float bottom = y1;
            if (screenPos.y > bottom - radius) {
                if (screenPos.x < x0 + radius) {
                    coverage = min(coverage, cornerCoverage(screenPos, vec2(x0 + radius, bottom - radius), radius, px));
                }
                if (screenPos.x > x1 - radius) {
                    coverage = min(coverage, cornerCoverage(screenPos, vec2(x1 - radius, bottom - radius), radius, px));
                }
            }
        }
        if (coverage <= 0.001) {
            discard;
        }
        fragColor = vec4(color.rgb, color.a * coverage) * ColorModulator;
        return;
    }
#endif

    fragColor = color * ColorModulator;
}
