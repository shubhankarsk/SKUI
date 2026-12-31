package com.example.glasslauncher

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush

/**
 * A pair of earbuds and their case, turning in the air. Nothing of this is a picture or a model from anywhere: the shapes are SKUI's own, worked out from
 * spheres, rounded slabs and sticks for every pixel, and lit by a soft box above and one on either side. With [chest] it is the case, otherwise the buds.
 * [turn] and [lean] are angles, and [night] is 1 on a dark card, where the edges need no shade to stand out.
 */
internal const val BUDS_SOURCE = """
uniform float2 size;
uniform float turn;
uniform float lean;
uniform float chest;
uniform float night;

const float REACH = 2.25;

float egg(float3 p, float3 r) {
    float a = length(p / r);
    float b = max(length(p / (r * r)), 0.0001);
    return a * (a - 1.0) / b;
}

float slab(float3 p, float3 h, float r) {
    float3 q = abs(p) - h + float3(r);
    return length(max(q, float3(0.0))) + min(max(q.x, max(q.y, q.z)), 0.0) - r;
}

float stick(float3 p, float3 a, float3 b, float r) {
    float3 along = b - a;
    float h = clamp(dot(p - a, along) / dot(along, along), 0.0, 1.0);
    return length(p - a - along * h) - r;
}

float melt(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float3 inBud(float3 p) {
    return float3(abs(p.x) - 1.02, p.y + 0.12, p.z);
}

float3 inTip(float3 q) {
    float3 t = q - float3(-0.40, 0.76, 0.62);
    float s = dot(t, float3(-0.555, -0.10, 0.826));
    float3 off = t - float3(-0.555, -0.10, 0.826) * s;
    return float3(length(off), s, 0.0);
}

float softTip(float3 q) {
    float3 t = inTip(q);
    float2 d = float2(t.x - 0.36 + 0.17 * smoothstep(-0.10, 0.30, t.y), abs(t.y - 0.09) - 0.17);
    return (min(max(d.x, d.y), 0.0) + length(max(d, float2(0.0))) - 0.06) * 0.8;
}

float shell(float3 q) {
    float head = egg(q - float3(0.06, 0.84, 0.0), float3(0.66, 0.70, 0.60));
    float neck = stick(q, float3(0.0, 0.84, 0.05), float3(-0.34, 0.77, 0.54), 0.31);
    float3 s = q - float3(0.28 + 0.06 * q.y, -0.42, -0.14);
    float stem = slab(s, float3(0.165, 0.98, 0.27), 0.16);
    return melt(melt(head, neck, 0.24), stem, 0.30);
}

float pebble(float3 p) {
    float box = slab(p, float3(1.62, 1.24, 0.70), 0.68);
    float bulb = egg(p, float3(1.86, 1.44, 0.79)) * 0.9;
    float d = -melt(-box, -bulb, 0.34);
    float seam = p.y - 0.36;
    return d + 0.030 * exp(-seam * seam * 1600.0);
}

float scene(float3 p) {
    if (chest > 0.5) return pebble(p);
    float3 q = inBud(p);
    return min(shell(q), softTip(q));
}

float3 slopeAt(float3 p) {
    float2 e = float2(0.004, -0.004);
    return normalize(
        float3(e.x, e.y, e.y) * scene(p + float3(e.x, e.y, e.y)) + float3(e.y, e.y, e.x) * scene(p + float3(e.y, e.y, e.x)) +
        float3(e.y, e.x, e.y) * scene(p + float3(e.y, e.x, e.y)) + float3(e.x, e.x, e.x) * scene(p + float3(e.x, e.x, e.x)));
}

float3 studio(float3 r) {
    float above = smoothstep(0.35, 0.95, r.y);
    float left = (1.0 - smoothstep(0.14, 0.30, abs(r.x + 0.62))) * (1.0 - smoothstep(0.45, 0.80, abs(r.y - 0.05))) * smoothstep(-0.1, 0.3, r.z);
    float right = (1.0 - smoothstep(0.06, 0.16, abs(r.x - 0.80))) * (1.0 - smoothstep(0.40, 0.75, abs(r.y))) * smoothstep(-0.4, 0.1, r.z);
    return float3(0.16) + float3(1.0, 0.99, 0.97) * (0.95 * above + 1.25 * left) + float3(0.55, 0.62, 0.75) * right;
}

half4 main(float2 place) {
    float unit = 4.05 / size.y;
    float2 at = (place - size * 0.5) * unit;
    float3 eye = float3(0.0, 0.0, 11.0);
    float3 ray = normalize(float3(at.x, -at.y, -11.0));
    float ct = cos(turn);
    float st = sin(turn);
    float cl = cos(lean);
    float sl = sin(lean);
    eye = float3(eye.x, eye.y * cl + eye.z * sl, eye.z * cl - eye.y * sl);
    ray = float3(ray.x, ray.y * cl + ray.z * sl, ray.z * cl - ray.y * sl);
    eye = float3(eye.x * ct - eye.z * st, eye.y, eye.x * st + eye.z * ct);
    ray = float3(ray.x * ct - ray.z * st, ray.y, ray.x * st + ray.z * ct);
    float mid = -dot(eye, ray);
    float miss = dot(eye, eye) - mid * mid;
    if (miss > REACH * REACH) return half4(0.0);
    float reach = sqrt(REACH * REACH - miss);
    float t = mid - reach;
    float far = mid + reach;
    float near = 1000.0;
    float best = t;
    for (int i = 0; i < 52; i++) {
        if (t < far && near > 0.0016) {
            float d = scene(eye + ray * t);
            if (d < near) {
                near = d;
                best = t;
            }
            t += max(d * 0.92, 0.0012);
        }
    }
    float cover = clamp(1.0 - (near - 0.0016) / (unit * 1.1), 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    best += scene(eye + ray * best) * 0.95;
    float3 p = eye + ray * best;
    float3 n = slopeAt(p);
    float open = 0.0;
    for (int i = 1; i < 4; i++) {
        float h = 0.13 * float(i);
        open += clamp(scene(p + n * h) / h, 0.0, 1.0);
    }
    open = 0.45 + 0.55 * open / 3.0;

    float3 paint = float3(0.965, 0.968, 0.975);
    float gloss = 0.05;
    float glow = 0.0;
    if (chest > 0.5) {
        float seam = p.y - 0.36;
        paint *= 1.0 - 0.55 * exp(-seam * seam * 5200.0);
        float hinge = slab(p - float3(0.0, 0.36, -0.74), float3(0.50, 0.105, 0.30), 0.09);
        float metal = (1.0 - smoothstep(-0.012, 0.012, hinge));
        paint = mix(paint, float3(0.66, 0.67, 0.69), metal);
        gloss = mix(gloss, 0.55, metal);
        float plug = slab(p - float3(0.0, -1.24, 0.0), float3(0.22, 0.2, 0.075), 0.07);
        paint = mix(paint, float3(0.08), (1.0 - smoothstep(-0.012, 0.012, plug)));
        float lamp = length(float2(p.x, p.y + 0.02)) - 0.040;
        glow = p.z > 0.0 ? (1.0 - smoothstep(-0.012, 0.012, lamp)) : 0.0;
    } else {
        float3 q = inBud(p);
        float tip = (1.0 - smoothstep(-0.010, 0.010, softTip(q) - shell(q)));
        paint = mix(paint, float3(0.70, 0.71, 0.73), tip);
        gloss = mix(gloss, 0.018, tip);
        float3 end = inTip(q);
        paint = mix(paint, float3(0.12), tip * smoothstep(0.26, 0.31, end.y) * (1.0 - smoothstep(0.12, 0.15, end.x)));
        float blade = slab(q - float3(0.45 + 0.06 * q.y, -0.50, -0.14), float3(0.05, 0.74, 0.16), 0.05);
        float metal = (1.0 - smoothstep(-0.012, 0.012, blade)) * (1.0 - tip);
        paint = mix(paint, float3(0.74, 0.75, 0.77), metal);
        gloss = mix(gloss, 0.34, metal);
        float slit = slab(q - float3(0.20, -1.42, -0.14), float3(0.07, 0.08, 0.15), 0.05);
        paint = mix(paint, float3(0.10), (1.0 - smoothstep(-0.012, 0.012, slit)));
        float eyelet = length((q - float3(0.16, 1.02, 0.60)) * float3(1.0, 0.72, 0.5)) - 0.085;
        paint = mix(paint, float3(0.09), (1.0 - smoothstep(-0.012, 0.012, eyelet)) * (1.0 - tip));
    }

    float3 look = float3(ray.x * ct + ray.z * st, ray.y, ray.z * ct - ray.x * st);
    look = float3(look.x, look.y * cl - look.z * sl, look.z * cl + look.y * sl);
    float3 up = float3(n.x * ct + n.z * st, n.y, n.z * ct - n.x * st);
    up = float3(up.x, up.y * cl - up.z * sl, up.z * cl + up.y * sl);
    float facing = clamp(-dot(up, look), 0.0, 1.0);
    float3 back = look + up * (2.0 * facing);
    float key = clamp(dot(up, normalize(float3(-0.45, 0.65, 0.62))), 0.0, 1.0);
    float fill = clamp(dot(up, normalize(float3(0.70, 0.05, 0.55))), 0.0, 1.0);
    float3 light = float3(0.50, 0.515, 0.54) * (0.78 + 0.22 * up.y) + float3(0.62, 0.615, 0.60) * key + float3(0.17, 0.18, 0.20) * fill;
    float mirror = gloss + (1.0 - gloss) * 0.55 * pow(1.0 - facing, 5.0);
    float3 color = paint * light * open * (1.0 - mirror * 0.6) + studio(back) * mirror * (0.35 + 0.65 * open);
    color *= mix(0.80 + 0.20 * smoothstep(0.0, 0.45, facing), 1.0, night);
    color = mix(color, float3(0.25, 0.95, 0.42), glow);
    color = color / (color * 0.22 + float3(0.80));
    color = pow(max(color, float3(0.0)), float3(0.92));
    return half4(half3(clamp(color, 0.0, 1.0) * cover), half(cover));
}
"""

/** Draws both of them. Each has a shader of its own, since a brush only remembers the last numbers it was given. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class BudsPainter {
    private val buds = RuntimeShader(BUDS_SOURCE)
    private val chest = RuntimeShader(BUDS_SOURCE)

    fun brush(case: Boolean, size: Size, turn: Float, lean: Float, night: Boolean): Brush = ShaderBrush(
        (if (case) chest else buds).apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("turn", turn)
            setFloatUniform("lean", lean)
            setFloatUniform("chest", if (case) 1f else 0f)
            setFloatUniform("night", if (night) 1f else 0f)
        }
    )
}
