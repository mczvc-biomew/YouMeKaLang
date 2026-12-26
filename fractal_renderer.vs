#version 330 core
layout(location = 0) in vec2 a_position;
uniform float u_time;
out vec3 v_color;

const float PI = 3.14159265358979323846;
const float PHI = 1.61803398874989484820;

void main() {
    gl_Position = vec4(a_position, 0.0, 1.0);
    gl_PointSize = 32.0;

    // Port of the source expression:
    // Color::createHue(cos(cos(i) - sin(t * PHI * PHI * PHI))).
    // A smooth cyclic RGB mapping substitutes for the missing pbcolor.hpp.
    float i = float(gl_VertexID);
    float hueInput = cos(cos(i) - sin(u_time * PHI * PHI * PHI));
    float hue = (hueInput + 1.0) * 0.5;
    v_color = vec3(
        0.5 + 0.5 * cos(2.0 * PI * hue),
        0.5 + 0.5 * cos(2.0 * PI * (hue - 1.0 / 3.0)),
        0.5 + 0.5 * cos(2.0 * PI * (hue - 2.0 / 3.0))
    );
}
