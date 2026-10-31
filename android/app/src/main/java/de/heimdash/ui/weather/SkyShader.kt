package de.heimdash.ui.weather

import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import de.heimdash.data.Condition

/**
 * Himmel als AGSL-Shader: Verlauf, Wolken aus fraktalem Rauschen in zwei Ebenen mit hellen Oberseiten,
 * Sonne mit Lichtschein und langsam wandernden Strahlen, funkelnde Sterne, Nebel und das Aufleuchten bei
 * Blitzen, nachts Sterne und Mondschein. Pro Bild ändern sich nur `time`, `flash` und `res`; der Rest steht je Wetterlage fest.
 */
private const val SKY_AGSL = """
uniform float2 res;
uniform float time;
uniform float flash;
uniform half4 top;
uniform half4 bottom;
uniform float cover;
uniform float dark;
uniform float sun;
uniform float stars;
uniform float fog;
uniform float night;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), u.x), mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.03 + float2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 fc) {
    float2 uv = fc / res;
    float aspect = res.x / res.y;
    half3 col = mix(top.rgb, bottom.rgb, half(uv.y));

    if (sun > 0.0) {
        float2 sp = float2(0.16, 0.1);
        float2 d2 = (uv - sp) * float2(aspect, 1.0);
        float d = length(d2);
        col += half3(1.0, 0.95, 0.82) * half((0.45 * exp(-d * 2.6) + 0.6 * exp(-d * 16.0)) * sun);
        float ang = atan(d2.y, d2.x);
        float rays = 0.5 + 0.5 * sin(ang * 11.0 + time * 0.07) * sin(ang * 6.0 - time * 0.045);
        col += half3(1.0, 0.96, 0.86) * half(rays * exp(-d * 1.8) * 0.16 * sun);
        col = mix(col, half3(1.0, 0.99, 0.95), half(smoothstep(0.045, 0.035, d) * sun));
    }

    if (stars > 0.0) {
        float2 g = fc / (res.y * 0.018);
        float2 id = floor(g);
        float h = hash(id);
        if (h > 0.96) {
            float2 c = fract(g) - 0.5 - (float2(hash(id + 3.1), hash(id + 7.7)) - 0.5) * 0.6;
            float tw = 0.55 + 0.45 * sin(time * (1.2 + h * 3.0) + h * 60.0);
            float s = smoothstep(0.13, 0.0, length(c)) * (0.6 + 0.6 * h) * tw * clamp(1.1 - uv.y * 1.3, 0.0, 1.0);
            col += half(s * stars);
        }
        // Mondschein oben rechts, nur als weiches Leuchten.
        float md = length((uv - float2(0.84, 0.12)) * float2(aspect, 1.0));
        col += half3(0.75, 0.82, 1.0) * half((0.18 * exp(-md * 4.0) + 0.5 * exp(-md * 40.0)) * stars);
        col = mix(col, half3(0.93, 0.95, 1.0), half(smoothstep(0.03, 0.024, md) * stars));
    }

    if (cover > 0.0) {
        float2 p = float2(uv.x * aspect, uv.y) * 2.0;
        float2 drift1 = float2(time * 0.012, 0.0);
        float2 drift2 = float2(time * 0.026, 2.7);
        float c1 = fbm(p + drift1);
        float c2 = fbm(p * 1.8 + drift2);
        float shape = c1 * 0.62 + c2 * 0.38;
        float edge = 0.78 - cover * 0.5;
        float density = smoothstep(edge, edge + 0.28, shape) * mix(1.0, 0.6, uv.y);
        // Dichte Stellen und die feinere Ebene dunkeln die Unterseiten ab; ohne dritte Rauschabfrage.
        float shade = clamp(density * 0.9 + (0.5 - c2) * 0.7 + uv.y * 0.25, 0.0, 1.0);
        half3 cloud = mix(half3(0.97, 0.98, 1.0), half3(0.6, 0.64, 0.72), half(shade));
        cloud = mix(cloud, cloud * 0.42, half(dark));
        cloud = mix(cloud, cloud * half3(0.5, 0.54, 0.66), half(night));
        col = mix(col, cloud, half(density * 0.92));
        col += half3(0.8, 0.86, 1.0) * half(flash * (0.25 + 0.75 * density));
    }

    if (fog > 0.0) {
        float f = fbm(float2(uv.x * aspect * 1.3 + time * 0.018, uv.y * 3.0 - time * 0.004));
        float band = smoothstep(0.15, 0.95, uv.y + (f - 0.5) * 0.6);
        col = mix(col, mix(half3(0.86, 0.89, 0.93), half3(0.3, 0.33, 0.4), half(night)), half(fog * band * 0.8));
    }
    return half4(col, 1.0);
}
"""

@RequiresApi(33)
internal fun skyShader(condition: Condition, night: Boolean, sky: Sky): RuntimeShader = RuntimeShader(SKY_AGSL).apply {
    fun color(name: String, c: Color) = setFloatUniform(name, c.red, c.green, c.blue, c.alpha)
    color("top", sky.top)
    color("bottom", sky.bottom)
    setFloatUniform("res", 1f, 1f)
    setFloatUniform("time", 0f)
    setFloatUniform("flash", 0f)
    // Bedeckung nach Wetterlage, unabhängig von der Tageszeit (die Himmelsfarben dämpfen nachts schon genug).
    setFloatUniform(
        "cover",
        when (condition) {
            Condition.Clear -> 0f
            Condition.PartlyCloudy -> 0.45f
            Condition.Fog -> 0.35f
            Condition.Drizzle -> 0.65f
            Condition.Snow -> 0.7f
            Condition.Rain -> 0.75f
            Condition.Cloudy -> 0.8f
            Condition.HeavyRain -> 0.85f
            Condition.Thunder -> 0.9f
        },
    )
    setFloatUniform("dark", if (condition == Condition.Thunder) 0.8f else if (condition == Condition.HeavyRain) 0.45f else if (condition == Condition.Rain) 0.25f else 0f)
    setFloatUniform("sun", if (!night && (condition == Condition.Clear || condition == Condition.PartlyCloudy)) 1f else 0f)
    setFloatUniform("stars", if (night && (condition == Condition.Clear || condition == Condition.PartlyCloudy)) 1f else 0f)
    setFloatUniform("fog", if (condition == Condition.Fog) 1f else 0f)
    setFloatUniform("night", if (night) 1f else 0f)
}
