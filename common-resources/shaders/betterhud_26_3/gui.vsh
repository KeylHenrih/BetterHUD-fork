#version 330
#extension GL_ARB_separate_shader_objects : require

// Can't moj_import in things used during startup, when resource packs don't exist.
// This is a copy of dynamicimports.glsl and projection.glsl, as in vanilla gui.vsh.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

#ifndef gl_VertexID
#define gl_VertexID gl_VertexIndex
#endif

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 screenPos;
layout(location = 2) out vec2 quadUV;
layout(location = 3) out vec2 guiScreen;

void main() {
    int corner = int(gl_VertexID) & 3;
    // Arbitrary one-to-one corner labeling. The fragment shader reconstructs
    // the quad bounds through the full 2x2 screen/quadUV Jacobian, so it does
    // not depend on a particular corner order or orientation.
    quadUV = vec2((corner == 2 || corner == 3) ? 1.0 : 0.0, (corner == 1 || corner == 2) ? 1.0 : 0.0);
    guiScreen = ceil(2.0 / vec2(ProjMat[0][0], -ProjMat[1][1]));

    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    screenPos = Position.xy;
}
