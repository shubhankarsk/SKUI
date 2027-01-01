package com.example.glasslauncher

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush

/**
 * A pair of earbuds in their case, which opens and can be turned all the way round. Nothing of this is a picture or a model from anywhere: the shapes are SKUI's own,
 * put together from rounded slabs, eggs and sticks after the owner's video of his, and worked out for every pixel, twice for each so that every edge is clean, or once
 * where [fine] is 0. [turn] and [lean] are angles, [swing] is how far the lid is open, from 0 to [BUDS_OPEN], [night] is 1 on a dark card, [grain] is how much of the
 * model one pixel covers, and [dawn] is how far the light has gone over it.
 *
 * It stands in a dark studio: a large soft lamp above and two tall ones beside it, which are seen in the plastic, the metal of the stems and the clear lid. The ray
 * first looks for what cannot be seen through. Then it goes the same way once more for the lid alone, and lays what that adds over it.
 */
internal const val BUDS_SOURCE = """
uniform float2 size;
uniform float turn;
uniform float lean;
uniform float night;
uniform float grain;
uniform float fine;
uniform float dawn;
uniform float swing;

const float LIFT = 0.62;

float slab(float3 p, float3 h, float r) {
    float3 q = abs(p) - h + float3(r);
    return length(max(q, float3(0.0))) + min(max(q.x, max(q.y, q.z)), 0.0) - r;
}

float egg(float3 p, float3 r) {
    float a = length(p / r);
    float b = max(length(p / (r * r)), 0.0001);
    return a * (a - 1.0) / b;
}

float melt(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float plan(float2 p) {
    float2 c = abs(p) - float2(1.55) + float2(0.92);
    return length(max(c, float2(0.0))) + min(max(c.x, c.y), 0.0) - 0.92;
}

float loaf(float rim, float y, float half1, float r) {
    float2 w = float2(rim, abs(y) - half1) + float2(r);
    return length(max(w, float2(0.0))) + min(max(w.x, w.y), 0.0) - r;
}

float3 inBud(float3 p) {
    float3 q = float3(abs(p.x) - 0.63, p.y - 0.03, p.z + 0.02);
    float c = 0.9950;
    float s = 0.0998;
    return float3(q.x, q.y * c + q.z * s, q.z * c - q.y * s);
}

float blade(float3 q) {
    return slab(q - float3(-0.05, 0.150, 0.33), float3(0.205, 0.060, 0.86), 0.052);
}

float bud(float3 q) {
    float head = egg(q - float3(0.0, 0.07, -0.60), float3(0.485, 0.420, 0.500));
    float stem = slab(q - float3(-0.05, 0.05, 0.31), float3(0.198, 0.115, 0.85), 0.100);
    return melt(head, stem, 0.20);
}

float body(float3 p) {
    float rim = plan(float2(p.x, p.z));
    float d = loaf(rim, p.y + 0.62, 0.58, 0.36);
    float3 q = inBud(p);
    float bay = max(rim + 0.115, -0.150 - p.y);
    d = -melt(-d, bay, 0.035);
    float well = egg(q - float3(0.0, 0.07, -0.60), float3(0.565, 0.60, 0.580));
    float slot = slab(q - float3(-0.05, 0.05, 0.31), float3(0.255, 0.18, 0.91), 0.13);
    d = -melt(-d, min(well, slot), 0.04);
    return d;
}

float3 inLid(float3 p) {
    float3 q = p - float3(0.0, -0.02, -1.50);
    float c = cos(swing);
    float s = sin(swing);
    return float3(q.x, q.y * c - q.z * s, q.z * c + q.y * s);
}

float band(float3 l) {
    float rim = plan(float2(l.x, l.z - 1.50));
    float2 w = abs(float2(rim + 0.050, l.y - 0.055)) - float2(0.050, 0.055) + float2(0.030);
    return length(max(w, float2(0.0))) + min(max(w.x, w.y), 0.0) - 0.030;
}

float clear(float3 l) {
    float rim = plan(float2(l.x, l.z - 1.50));
    float d = loaf(rim + 0.015, l.y, 0.60, 0.42);
    return max(abs(d + 0.035) - 0.030, 0.10 - l.y);
}

float hinge(float3 p) {
    return slab(p - float3(0.0, -0.03, -1.50), float3(0.62, 0.075, 0.075), 0.07);
}

float scene(float3 p) {
    float3 q = inBud(p);
    return min(min(body(p), bud(q)), min(min(blade(q), hinge(p)), band(inLid(p))));
}

float3 slopeAt(float3 p) {
    float2 e = float2(0.0050, -0.0050);
    return normalize(
        float3(e.x, e.y, e.y) * scene(p + float3(e.x, e.y, e.y)) + float3(e.y, e.y, e.x) * scene(p + float3(e.y, e.y, e.x)) +
        float3(e.y, e.x, e.y) * scene(p + float3(e.y, e.x, e.y)) + float3(e.x, e.x, e.x) * scene(p + float3(e.x, e.x, e.x)));
}

float3 slopeOf(float3 p) {
    float2 e = float2(0.0060, -0.0060);
    return normalize(
        float3(e.x, e.y, e.y) * clear(inLid(p + float3(e.x, e.y, e.y))) + float3(e.y, e.y, e.x) * clear(inLid(p + float3(e.y, e.y, e.x))) +
        float3(e.y, e.x, e.y) * clear(inLid(p + float3(e.y, e.x, e.y))) + float3(e.x, e.x, e.x) * clear(inLid(p + float3(e.x, e.x, e.x))));
}

float within(float d) {
    return 1.0 - smoothstep(-0.010, 0.010, d);
}

float3 toRoom(float3 v) {
    float ct = cos(turn);
    float st = sin(turn);
    float cl = cos(lean);
    float sl = sin(lean);
    float3 a = float3(v.x * ct + v.z * st, v.y, v.z * ct - v.x * st);
    return float3(a.x, a.y * cl - a.z * sl, a.z * cl + a.y * sl);
}

float3 toThing(float3 v) {
    float ct = cos(turn);
    float st = sin(turn);
    float cl = cos(lean);
    float sl = sin(lean);
    float3 a = float3(v.x, v.y * cl + v.z * sl, v.z * cl - v.y * sl);
    return float3(a.x * ct - a.z * st, a.y, a.x * st + a.z * ct);
}

float studio(float3 r) {
    float above = smoothstep(0.30, 0.95, r.y);
    float tall = 1.0 - smoothstep(0.45, 0.95, abs(r.y - 0.10));
    float left = 1.0 - smoothstep(0.10, 0.26, abs(r.x + 0.68));
    float right = 1.0 - smoothstep(0.03, 0.14, abs(r.x - 0.78));
    return 0.75 * above + tall * (0.9 * left + 0.7 * right) * smoothstep(-0.75, -0.25, r.z);
}

half4 look(float2 at) {
    float3 heart = float3(0.0, LIFT, 0.0);
    float3 eye = toThing(float3(0.0, 0.0, 24.0)) + heart;
    float3 ray = toThing(normalize(float3(at.x, -at.y, -24.0)));
    float3 from = eye - heart;
    float mid = -dot(from, ray);
    float miss = dot(from, from) - mid * mid;
    float ball = 3.35;
    if (miss > ball * ball) return half4(0.0);
    float reach = sqrt(ball * ball - miss);
    float start = mid - reach;
    float far = mid + reach;
    float t = start;
    float near = 1000.0;
    float best = t;
    for (int i = 0; i < 60; i++) {
        if (t < far && near > 0.0020) {
            float d = scene(eye + ray * t);
            if (d < near) {
                near = d;
                best = t;
            }
            t += max(d * 0.86, 0.0020);
        }
    }
    float solid = near < 0.0070 ? 1.0 : 0.0;
    float3 color = float3(0.0);
    if (solid > 0.5) {
        float3 p = eye + ray * best;
        float3 n = slopeAt(p);
        float open = 0.0;
        for (int i = 1; i < 5; i++) {
            float h = 0.09 * float(i);
            open += clamp(scene(p + n * h) / h, 0.0, 1.0);
        }
        open = open / 4.0;
        float3 lamp = toThing(normalize(float3(0.34, 0.80, 0.42)));
        float shade = 1.0;
        float s = 0.06;
        for (int i = 0; i < 14; i++) {
            float d = scene(p + n * 0.012 + lamp * s);
            shade = min(shade, 9.0 * d / s);
            s += clamp(d, 0.045, 0.30);
        }
        shade = clamp(shade, 0.0, 1.0);
        float3 up = toRoom(n);
        float3 sight = toRoom(ray);
        float facing = clamp(-dot(up, sight), 0.0, 1.0);
        float3 back = sight + up * (2.0 * facing);
        float direct = clamp(dot(n, lamp), 0.0, 1.0) * shade;
        float sky = 0.55 + 0.45 * up.y;

        float3 q = inBud(p);
        float3 paint = float3(0.900, 0.845, 0.780);
        float gloss = 0.16;
        float metal = 0.0;
        float glow = 0.0;
        float budly = bud(q) < body(p) ? 1.0 : 0.0;
        paint = mix(paint, float3(0.945, 0.915, 0.870), budly);
        gloss = mix(gloss, 0.30, budly);
        metal = blade(q) < 0.006 ? 1.0 : 0.0;
        float mesh = slab(q - float3(-0.05, 0.52, -0.42), float3(0.060, 0.20, 0.120), 0.055);
        paint = mix(paint, float3(0.10), budly * within(mesh) * (1.0 - metal));
        float rimmed = band(inLid(p)) < 0.006 ? 1.0 : 0.0;
        metal = max(metal, 0.85 * rimmed);
        float plug = slab(p - float3(0.0, -0.66, -1.55), float3(0.21, 0.075, 0.12), 0.07);
        paint = mix(paint, float3(0.05), within(plug) * (1.0 - budly));
        float light = slab(p - float3(0.0, -0.60, 1.55), float3(0.034, 0.034, 0.12), 0.033);
        glow = within(light);

        float edge = pow(1.0 - facing, 5.0);
        float room = studio(back);
        color = paint * (0.60 * sky * (0.30 + 0.70 * open) + 0.56 * direct + 0.12 * open);
        color += float3(room * (0.045 + 0.55 * edge) * (0.4 + gloss * 3.0) * (0.3 + 0.7 * open));
        float grainy = 0.97 + 0.03 * sin(q.x * 260.0) * sin(q.x * 97.0 + 1.0);
        float3 steel = float3(0.86, 0.79, 0.70) * (0.20 + 0.16 * sky + 0.95 * room + 0.22 * direct) * grainy;
        color = mix(color, steel * (0.45 + 0.55 * open), metal);
        color = mix(color, float3(0.30, 0.95, 0.45), glow);
    }
    float cover = solid;

    float stop = solid > 0.5 ? best : far;
    float u = start;
    float4 pane = float4(0.0);
    for (int i = 0; i < 46; i++) {
        if (u < stop && pane.a < 0.97) {
            float3 g = eye + ray * u;
            float d = clear(inLid(g));
            if (d < 0.0035) {
                float3 n = slopeOf(g);
                float face = abs(dot(n, ray));
                float3 up = toRoom(dot(n, ray) > 0.0 ? -n : n);
                float3 sight = toRoom(ray);
                float3 back = sight - up * (2.0 * dot(sight, up));
                float rimlight = pow(1.0 - face, 3.0);
                float shine = clamp(studio(back) * (0.17 + 0.85 * rimlight), 0.0, 0.9);
                float a = 0.17 + 0.60 * rimlight;
                float3 tint = float3(0.86, 0.745, 0.705) * (0.55 + 0.45 * clamp(up.y * 0.5 + 0.5, 0.0, 1.0));
                float4 here = float4(tint * a * (1.0 - shine) + float3(shine), a + shine * (1.0 - a));
                pane = pane + here * (1.0 - pane.a);
                u += 0.10 / max(face, 0.30);
            } else {
                u += max(d * 0.9, 0.012);
            }
        }
    }
    float a = pane.a + cover * (1.0 - pane.a);
    float3 all = pane.rgb + clamp(color, 0.0, 1.0) * cover * (1.0 - pane.a);
    float ahead = dawn * 1.9 - ((at.x + 3.0) / 6.0 * 0.62 + (at.y + 3.0) / 6.0 * 0.38) - 0.12;
    float day = smoothstep(0.0, 0.42, ahead);
    all = all * mix(0.06, 1.0, day);
    all = mix(all, all * (0.80 + 0.20 * all), night);
    return half4(float4(clamp(all, 0.0, 1.0), clamp(a, 0.0, 1.0)));
}

half4 main(float2 place) {
    float2 at = (place - size * 0.5) * grain;
    if (fine < 0.5) return look(at);
    float2 off = float2(0.27, 0.13) * grain;
    return (look(at + off) + look(at - off)) * 0.5;
}
"""

/** How far the lid opens, a little more than upright. */
internal const val BUDS_OPEN = 1.763f

/** From how far above one looks at them, and how much of the model the square shows that it is drawn in. */
private const val BUDS_LEAN = 0.40f
private const val BUDS_ACROSS = 6.4f

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class BudsPainter {
    private val shader = RuntimeShader(BUDS_SOURCE)

    fun brush(size: Size, turn: Float, swing: Float, dawn: Float, night: Boolean, fine: Boolean): Brush = ShaderBrush(
        shader.apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("turn", turn)
            setFloatUniform("lean", BUDS_LEAN)
            setFloatUniform("swing", swing)
            setFloatUniform("dawn", dawn)
            setFloatUniform("night", if (night) 1f else 0f)
            setFloatUniform("grain", BUDS_ACROSS / size.height)
            setFloatUniform("fine", if (fine) 1f else 0f)
        }
    )
}
