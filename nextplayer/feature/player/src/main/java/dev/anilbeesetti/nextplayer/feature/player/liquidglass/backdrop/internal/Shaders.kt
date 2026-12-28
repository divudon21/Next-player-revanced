/*
 * Copyright 2025 Kyant0 (Kyant0/backdrop), Apache License 2.0
 */
/*
   Copyright 2025 Kyant

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
 */

package dev.anilbeesetti.nextplayer.feature.player.liquidglass.backdrop.internal

import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val RoundedRectSDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}"""

@Language("AGSL")
private const val ApplySaturation = """
half4 applySaturation(half4 c, float saturation) {
    if (saturation == 1.0) return c;
    half lum = dot(c.rgb, half3(0.213, 0.715, 0.072));
    return half4(
        clamp(mix(half3(lum), c.rgb, half(saturation)), half3(0.0), half3(c.a)),
        c.a
    );
}"""

@Language("AGSL")
internal const val RoundedRectRefractionShaderString = """
uniform shader content;

uniform float2 halfSize;
uniform float minHalf;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform int circleMapMode;
uniform float saturation;

$RoundedRectSDF
$ApplySaturation

float circleMap(float x) {
    if (circleMapMode == 1) {
        return x * x;
    }
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(coord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return applySaturation(content.eval(coord), saturation);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, minHalf);
    float2 gradBase = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 grad;
    if (depthEffect > 0.5) {
        grad = normalize(gradBase + normalize(centeredCoord));
    } else {
        grad = gradBase;
    }
    float2 refractedCoord = coord + d * grad;
    return applySaturation(content.eval(refractedCoord), saturation);
}"""

@Language("AGSL")
internal const val FastRoundedRectRefractionShaderString = """
uniform shader content;

uniform float2 halfSize;
uniform float minHalf;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float saturation;

$RoundedRectSDF
$ApplySaturation

half4 main(float2 coord) {
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(coord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return applySaturation(content.eval(coord), saturation);
    }
    sd = min(sd, 0.0);

    float t = 1.0 - -sd / refractionHeight;
    float d = (t * t) * refractionAmount;
    float gradRadius = min(radius * 1.5, minHalf);
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    return applySaturation(content.eval(coord + d * grad), saturation);
}"""

@Language("AGSL")
internal const val FastCircleRefractionShaderString = """
uniform shader content;

uniform float2 halfSize;
uniform float2 offset;
uniform float cornerRadius;
uniform float gradRadius;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float saturation;

$RoundedRectSDF
$ApplySaturation

half4 main(float2 coord) {
    float2 centeredCoord = (coord + offset) - halfSize;

    float sd = sdRoundedRect(centeredCoord, halfSize, cornerRadius);
    if (-sd >= refractionHeight) {
        return applySaturation(content.eval(coord), saturation);
    }
    sd = min(sd, 0.0);

    float t = 1.0 - -sd / refractionHeight;
    float d = (t * t) * refractionAmount;
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    return applySaturation(content.eval(coord + d * grad), saturation);
}"""

internal const val MultiRefractionMaxShapes = 8

@Language("AGSL")
internal val MultiRefractionShaderString = """
uniform shader content;

uniform float4 rects[$MultiRefractionMaxShapes];
uniform float4 radii[$MultiRefractionMaxShapes];
uniform float4 lens[$MultiRefractionMaxShapes];
uniform int count;

$RoundedRectSDF

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 settle(half4 c, float pull) {
    float l = dot(float3(c.rgb), float3(0.2126, 0.7152, 0.0722));
    if (pull >= 0.0) return half4(c.rgb * half(1.0 - pull * smoothstep(0.3, 0.9, l)), c.a);
    return half4(mix(c.rgb, half3(c.a), half(-pull * (1.0 - smoothstep(0.15, 0.75, l)))), c.a);
}

half4 main(float2 coord) {
    for (int i = 0; i < $MultiRefractionMaxShapes; i++) {
        if (i >= count) break;
        float4 r = rects[i];
        if (coord.x >= r.x && coord.y >= r.y && coord.x <= r.z && coord.y <= r.w) {
            float2 halfSize = (r.zw - r.xy) * 0.5;
            float2 centeredCoord = coord - (r.xy + halfSize);
            float radius = radiusAt(centeredCoord, radii[i]);
            float refractionHeight = lens[i].x;
            float sd = sdRoundedRect(centeredCoord, halfSize, radius);
            if (-sd >= refractionHeight) {
                return settle(content.eval(coord), lens[i].w);
            }
            sd = min(sd, 0.0);
            float d = circleMap(1.0 - -sd / refractionHeight) * lens[i].y;
            float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
            float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
            if (lens[i].z > 0.5) {
                grad = normalize(grad + normalize(centeredCoord));
            }
            return settle(content.eval(coord + d * grad), lens[i].w);
        }
    }
    return content.eval(coord);
}"""

@Language("AGSL")
internal val RoundedRectRefractionWithDispersionShaderString = """
uniform shader content;

uniform float2 halfSize;
uniform float minHalf;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;
uniform int circleMapMode;
uniform float saturation;

$RoundedRectSDF
$ApplySaturation

float circleMap(float x) {
    if (circleMapMode == 1) {
        return x * x;
    }
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(coord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return applySaturation(content.eval(coord), saturation);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, minHalf);
    float2 gradBase = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 grad;
    if (depthEffect > 0.5) {
        grad = normalize(gradBase + normalize(centeredCoord));
    } else {
        grad = gradBase;
    }
    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration *
        ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 refr = content.eval(refractedCoord);
    half4 refrRed = content.eval(refractedCoord + dispersedCoord);
    half4 refrBlue = content.eval(refractedCoord - dispersedCoord);
    return applySaturation(half4(refrRed.r, refr.g, refrBlue.b, refr.a), saturation);
}"""

@Language("AGSL")
internal const val DefaultHighlightShaderString = """
uniform float2 halfSize;
uniform float minHalf;
uniform float4 cornerRadii;
layout(color) uniform half4 color;
layout(color) uniform half4 shade;
uniform float2 lightDir;
uniform float falloff;

$RoundedRectSDF

half4 main(float2 coord) {
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(coord, cornerRadii);

    float gradRadius = min(radius * 1.5, minHalf);
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float d = dot(grad, lightDir);
    float intensity = pow(abs(d), falloff);
    return mix(color, shade, half(smoothstep(-0.35, 0.35, d))) * intensity;
}"""

@Language("AGSL")
internal const val AmbientHighlightShaderString = """
uniform float2 halfSize;
uniform float minHalf;
uniform float4 cornerRadii;
uniform float2 lightDir;
uniform float falloff;

$RoundedRectSDF

half4 main(float2 coord) {
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(coord, cornerRadii);

    float gradRadius = min(radius * 1.5, minHalf);
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float d = dot(grad, lightDir);
    float intensity = pow(abs(d), falloff);
    float t = step(0.0, d);
    return half4(t, t, t, 1.0) * intensity;
}"""
