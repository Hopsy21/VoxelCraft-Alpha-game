#version 300 es
precision mediump float;
uniform sampler2D u_atlas;
uniform vec3 u_fogColor;
uniform vec2 u_fogRange;
uniform float u_alpha;
uniform float u_brightness;
uniform float u_time;
uniform vec2 u_screen;
uniform float u_saturation;
uniform float u_contrast;
uniform float u_warmth;
uniform float u_vignette;
uniform float u_glow;
uniform vec3 u_shade;
uniform float u_fogStrength;
uniform highp sampler2DShadow u_shadowMap;
uniform float u_shadowStrength;
uniform vec4 u_handLight;
in vec3 v_world;
in vec2 v_uv;
in float v_light;
in float v_dist;
in float v_block;
in float v_burn;
in vec4 v_shadow;
in float v_kind;
out vec4 o_color;
// 1.5.5: how much sun reaches this pixel (1 lit, 0 in the shadow of a block), soft-edged.
float sunVisible() {
    if (u_shadowStrength <= 0.0) return 1.0;
    vec3 sp = v_shadow.xyz / v_shadow.w * 0.5 + 0.5;
    float edge = max(abs(sp.x - 0.5), abs(sp.y - 0.5)) * 2.0;
    if (edge >= 1.0 || sp.z >= 1.0) return 1.0;
    const float t = 1.0 / 1024.0;
    float z = sp.z - 0.0012;
    float s = texture(u_shadowMap, vec3(sp.xy + vec2(-0.6, -0.6) * t, z)) + texture(u_shadowMap, vec3(sp.xy + vec2(0.6, -0.6) * t, z))
            + texture(u_shadowMap, vec3(sp.xy + vec2(-0.6, 0.6) * t, z)) + texture(u_shadowMap, vec3(sp.xy + vec2(0.6, 0.6) * t, z));
    return mix(s * 0.25, 1.0, smoothstep(0.8, 1.0, edge));
}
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
    // Shadows only matter where the sky reaches: caves are dark already.
    // Leaves let some light through: they are shaded less by the leaves above them.
    float leaf = v_kind > 0.5 && v_kind < 1.5 ? 0.45 : 1.0;
    float sunVis = mix(1.0, sunVisible(), u_shadowStrength * leaf * smoothstep(0.35, 0.75, v_light));
    float sun = v_light * u_brightness * (0.58 + 0.42 * sunVis);
    // Out of the sun the light turns cool; in full sunlight it warms up.
    vec3 sky = vec3(sun) * mix(u_shade, vec3(1.0), smoothstep(0.25, 0.9, v_light) * sunVis);
    sky *= mix(vec3(1.0), vec3(1.0 + u_warmth, 1.0 + u_warmth * 0.35, 1.0 - u_warmth * 0.45), smoothstep(0.7, 1.0, v_light));
    // Lamps, lava and torches: a warm light that softly flickers.
    float flicker = 1.0 + 0.04 * sin(u_time * 7.0 + v_dist * 0.7);
    float hand = u_handLight.w * pow(clamp(1.0 - distance(v_world, u_handLight.xyz) / 11.0, 0.0, 1.0), 1.4);
    float block = max(v_block, hand);
    vec3 lamp = vec3(block, block * 0.86, block * 0.62) * flicker;
    vec3 col = c.rgb * max(sky, lamp) + c.rgb * lamp * u_glow * (1.0 - v_light);
    float g = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(g), col, u_saturation);
    col = (col - 0.5) * u_contrast + 0.5;
    col = clamp(col, 0.0, 1.0);
    if (ember > 0.0) col = mix(vec3(1.0, 0.36, 0.05), vec3(1.0, 0.86, 0.32), ember * (0.75 + 0.25 * sin(u_time * 6.0 + bh * 30.0)));
    float fog = clamp((v_dist - u_fogRange.x) / (u_fogRange.y - u_fogRange.x) * u_fogStrength, 0.0, 1.0);
    fog = fog * fog * (3.0 - 2.0 * fog);
    col = mix(col, u_fogColor, fog);
    vec2 q = gl_FragCoord.xy / u_screen - 0.5;
    col *= 1.0 - u_vignette * dot(q, q) * 1.6;
    o_color = vec4(col, c.a * u_alpha);
}