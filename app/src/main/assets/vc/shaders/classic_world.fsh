#version 300 es
precision mediump float;
uniform sampler2D u_atlas;
uniform vec3 u_fogColor;
uniform vec2 u_fogRange;
uniform float u_alpha;
uniform float u_time;
uniform float u_brightness;
uniform vec4 u_handLight;
in vec2 v_uv;
in float v_light;
in float v_dist;
in float v_block;
in float v_burn;
in vec3 v_world;
out vec4 o_color;
void main() {
    vec4 c = texture(u_atlas, v_uv);
    if (u_alpha >= 1.0 && c.a < 0.5) discard;
    // 4.0.0: burnt blocks (1), blocks burning inside (2) and ash (3), from the block's own texture.
    float ember = 0.0, bh = 0.0;
    if (v_burn > 0.5) {
        float l = dot(c.rgb, vec3(0.3, 0.59, 0.11));
        bh = fract(sin(dot(floor(v_uv * 512.0), vec2(12.9898, 78.233))) * 43758.5453);
        if (v_burn > 2.5) c.rgb = vec3(0.36 + l * 0.42) * vec3(1.0, 0.98, 0.95);
        else {
            c.rgb = vec3(0.07 + l * 0.27, 0.055 + l * 0.22, 0.045 + l * 0.18);
            if (bh > 0.955) c.rgb = vec3(0.45, 0.44, 0.42);
            if (v_burn > 1.5 && (l < 0.34 || bh < 0.05)) ember = 1.0;
        }
    }
    float fog = clamp((v_dist - u_fogRange.x) / (u_fogRange.y - u_fogRange.x), 0.0, 1.0);
    // A torch in the hand lights the blocks around the player.
    float hand = u_handLight.w * pow(clamp(1.0 - distance(v_world, u_handLight.xyz) / 11.0, 0.0, 1.0), 1.4);
    float block = max(v_block, hand);
    // The sky's light dims at night; lamps and lava keep their warm light.
    vec3 lit = max(vec3(v_light * u_brightness), vec3(block, block * 0.9, block * 0.72));
    vec3 lc = min(c.rgb * lit, vec3(1.0));
    if (ember > 0.5) lc = vec3(1.0, 0.42 + 0.3 * fract(bh * 7.0), 0.07) * (0.85 + 0.15 * sin(u_time * 7.0 + bh * 20.0));
    o_color = vec4(mix(lc, u_fogColor, fog), c.a * u_alpha);
}