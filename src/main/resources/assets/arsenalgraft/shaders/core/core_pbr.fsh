#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

// CoreMaterial: x=metallicHint, y=specPow, z=rimSubtle, w=unused
uniform vec4 CoreMaterial;
// CoreExtra: x=mode (0=mech, 1=flesh, 2=magic), y=bounceScale, z=warmShadow, w=runeGlow
uniform vec4 CoreExtra;
uniform vec4 CoreLight0Pos; // xyz=camera-relative world pos, w=radius
uniform vec4 CoreLight0Col; // rgb=bounce color, a=active
uniform vec4 CoreLight1Pos; // xyz=camera-relative world pos, w=radius
uniform vec4 CoreLight1Col; // rgb=bounce color, a=active

in float vertexDistance;
in vec4 vertexColor;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;
in vec3 worldPos;
in vec3 worldNormal;
in vec3 viewVec;

out vec4 fragColor;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec4 texSample = texture(Sampler0, texCoord0);
    vec4 base = texSample * vertexColor * ColorModulator;
    if (base.a < 0.01) {
        discard;
    }

    vec3 N = normalize(worldNormal);
    if (!gl_FrontFacing) {
        N = -N;
    }
    vec3 V = normalize(viewVec);

    // 1. 以 Minecraft 原版实体方向光照 + 原版 Lightmap 为基底，确保白昼/黄昏/午夜/雨雾与脚下方块 100% 浑然一体！
    vec4 vanillaLit = minecraft_mix_light(Light0_Direction, Light1_Direction, N, base);
    vec3 rgb = vanillaLit.rgb * lightMapColor.rgb;

    float mode = CoreExtra.x;
    float bounceScale = CoreExtra.y;
    float special = CoreExtra.w;

    // 2. 克制的原版级核心内部动态点光回光（类似 MC 动态光源，让炉火/心核/星核自然照亮相邻的暗钢、骨肋与黑曜石！）
    vec3 bounceAccum = vec3(0.0);
    if (CoreLight0Col.a > 0.01) {
        vec3 L0 = CoreLight0Pos.xyz - worldPos;
        float d0 = length(L0);
        vec3 L0dir = L0 / max(d0, 0.001);
        float dn0 = d0 / max(CoreLight0Pos.w, 0.5);
        float att0 = 1.0 / (1.0 + dn0 * dn0 * 1.65);
        float wrap0 = clamp((dot(N, L0dir) + 0.35) / 1.35, 0.0, 1.0);
        bounceAccum += CoreLight0Col.rgb * (wrap0 * att0 * bounceScale);
    }
    if (CoreLight1Col.a > 0.01) {
        vec3 L1 = CoreLight1Pos.xyz - worldPos;
        float d1 = length(L1);
        vec3 L1dir = L1 / max(d1, 0.001);
        float dn1 = d1 / max(CoreLight1Pos.w, 0.5);
        float att1 = 1.0 / (1.0 + dn1 * dn1 * 1.75);
        float wrap1 = clamp((dot(N, L1dir) + 0.35) / 1.35, 0.0, 1.0);
        bounceAccum += CoreLight1Col.rgb * (wrap1 * att1 * bounceScale * 0.85);
    }
    rgb += base.rgb * bounceAccum;

    // 3. 极克制的原版和谐质感修饰（零塑料清漆反光、零冷蓝塑料高光！）
    if (mode < 0.5) {
        // 机械锻铁/黄铜：仅在受光面给极柔和的哑光锻造金属微辉（绝不成塑料镜面）
        vec3 keyDir = normalize(Light0_Direction + vec3(0.001));
        vec3 H = normalize(keyDir + V);
        float matteSheen = pow(max(0.0, dot(N, H)), CoreMaterial.y) * CoreMaterial.x;
        rgb += base.rgb * lightMapColor.rgb * (matteSheen * 0.32);
    } else if (mode > 1.5) {
        // 魔法黑曜石上雕刻的亮色符文像素在暗处保留克制微亮
        float hC = luma(texSample.rgb);
        float sat = max(texSample.r, max(texSample.g, texSample.b)) - min(texSample.r, min(texSample.g, texSample.b));
        float isRune = smoothstep(0.34, 0.56, hC) * smoothstep(0.12, 0.30, sat);
        rgb += base.rgb * (isRune * special * 0.72);
    }

    // 柔和防裁切，避免近距离点光过曝发白
    rgb = rgb / (vec3(1.0) + max(vec3(0.0), rgb - vec3(0.88)) * 0.65);
    rgb = clamp(rgb, 0.0, 1.0);

    vec4 outColor = vec4(mix(overlayColor.rgb, rgb, overlayColor.a), base.a);
    fragColor = linear_fog(outColor, vertexDistance, FogStart, FogEnd, FogColor);
}
