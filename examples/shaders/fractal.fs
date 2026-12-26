#version 330 core
in vec3 v_color;
out vec4 fragColor;

void main() {
    vec2 point = gl_PointCoord * 2.0 - 1.0;
    float radiusSquared = dot(point, point);
    if (radiusSquared > 1.0) discard;

    // Procedural glow replaces the original Egg2D GlowImage texture.
    float glow = exp(-radiusSquared * 5.0);
    float edge = 1.0 - smoothstep(0.0, 1.0, radiusSquared);
    float alpha = glow * edge * 0.42;
    fragColor = vec4(v_color * (0.82 + 0.18 * glow), alpha);
}
