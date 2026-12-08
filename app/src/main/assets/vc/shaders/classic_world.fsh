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
        vec3 lw = vec3(0.3, 0.59, 0.11);
        float l = dot(c.rgb, lw);
        bh = fract(sin(dot(floor(v_uv * 512.0), vec2(12.9898, 78.233))) * 43758.5453);
        // The pixels around (inside the same tile): grooves and cracks are darker than their neighbours.
        vec2 t0 = floor(v_uv * 32.0) / 32.0, lo = t0 + 0.5 / 512.0, hi = t0 + 1.0 / 32.0 - 0.5 / 512.0;
        float a = 0.25 * (dot(texture(u_atlas, clamp(v_uv + vec2(1.0 / 512.0, 0.0), lo, hi)).rgb, lw) +
                          dot(texture(u_atlas, clamp(v_uv - vec2(1.0 / 512.0, 0.0), lo, hi)).rgb, lw) +
                          dot(texture(u_atlas, clamp(v_uv + vec2(0.0, 1.0 / 512.0), lo, hi)).rgb, lw) +
                          dot(texture(u_atlas, clamp(v_uv - vec2(0.0, 1.0 / 512.0), lo, hi)).rgb, lw));
        float rel = clamp(0.5 + (l - a) * 3.0 + (l - 0.45) * 0.5, 0.0, 1.0);
        if (v_burn > 2.5) c.rgb = vec3(0.34 + rel * 0.4) * vec3(1.0, 0.98, 0.95);  // ash
        else {
            // Charred wood: the block's own grain, dark brown-black, with grey ash specks.
            c.rgb = vec3(0.075, 0.06, 0.05) + vec3(0.22, 0.175, 0.14) * rel;
            if (bh > 0.96) c.rgb = vec3(0.47, 0.46, 0.44);
            if (v_burn > 1.5) {
                c.rgb += vec3(0.05, 0.012, 0.0);  // warm from within
                float groove = clamp((a - l) * 7.0 - 0.1, 0.0, 1.0);
                if (bh < 0.05) groove = max(groove, 0.6);
                ember = groove > 0.2 ? groove : 0.0;
            }
        }
    }
    float fog = clamp((v_dist - u_fogRange.x) / (u_fogRange.y - u_fogRange.x), 0.0, 1.0);
    // A torch in the hand lights the blocks around the player.
    float hand = u_handLight.w * pow(clamp(1.0 - distance(v_world, u_handLight.xyz) / 11.0, 0.0, 1.0), 1.4);
    float block = max(v_block, hand);
    // The sky's light dims at night; lamps and lava keep their warm light.
    vec3 lit = max(vec3(v_light * u_brightness), vec3(block, block * 0.9, block * 0.72));
    vec3 lc = min(c.rgb * lit, vec3(1.0));
    if (ember > 0.0) lc = mix(vec3(1.0, 0.36, 0.05), vec3(1.0, 0.86, 0.32), ember * (0.75 + 0.25 * sin(u_time * 6.0 + bh * 30.0)));
    o_color = vec4(mix(lc, u_fogColor, fog), c.a * u_alpha);
}