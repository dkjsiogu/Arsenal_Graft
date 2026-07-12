package com.arsenalgraft.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@OnlyIn(Dist.CLIENT)
final class MechanicalArmPartTemplate {
    private final List<Cuboid> cuboids;

    private MechanicalArmPartTemplate(List<Cuboid> cuboids) {
        this.cuboids = List.copyOf(cuboids);
    }

    static Map<String, MechanicalArmPartTemplate> parse(JsonObject root) {
        JsonObject templates = root.getAsJsonObject("templates");
        if (templates == null) {
            throw new IllegalArgumentException("missing templates object");
        }
        Map<String, MechanicalArmPartTemplate> parsed = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : templates.entrySet()) {
            JsonArray cuboids = entry.getValue().getAsJsonArray();
            List<Cuboid> specs = new ArrayList<>();
            for (JsonElement element : cuboids) {
                specs.add(parseCuboid(element.getAsJsonObject()));
            }
            parsed.put(entry.getKey(), new MechanicalArmPartTemplate(specs));
        }
        return Map.copyOf(parsed);
    }

    static Variables variables() {
        return SHARED_VARIABLES.reset();
    }

    /**
     * 渲染线程单线程:变量名是固定小集合,复用同一可清空实例,消除每帧多次
     * new HashMap(P1)。调用方模式为 variables().set(...)*→render(...),
     * 每次链在下一次 variables() 前用完,不存在并存实例。
     */
    private static final Variables SHARED_VARIABLES = new Variables();

    int cuboidCount() {
        return cuboids.size();
    }

    void validate(Variables variables) {
        for (Cuboid cuboid : cuboids) {
            cuboid.x.resolve(variables);
            cuboid.y.resolve(variables);
            cuboid.z.resolve(variables);
            float sx = cuboid.sx.resolve(variables);
            float sy = cuboid.sy.resolve(variables);
            float sz = cuboid.sz.resolve(variables);
            if (!Float.isFinite(sx) || !Float.isFinite(sy) || !Float.isFinite(sz)
                    || sx <= 0.0f || sy <= 0.0f || sz <= 0.0f) {
                throw new IllegalArgumentException("invalid cuboid size: " + sx + ", " + sy + ", " + sz);
            }
        }
    }

    void render(MechanicalArmCuboidRenderer boxes, Variables variables) {
        for (Cuboid cuboid : cuboids) {
            float x = cuboid.x.resolve(variables);
            float y = cuboid.y.resolve(variables);
            float z = cuboid.z.resolve(variables);
            float sx = cuboid.sx.resolve(variables);
            float sy = cuboid.sy.resolve(variables);
            float sz = cuboid.sz.resolve(variables);
            if (cuboid.fullBright) {
                boxes.boxAt(MechanicalArmCuboidRenderer.FULL_BRIGHT, cuboid.color, x, y, z, sx, sy, sz);
            } else {
                boxes.boxAt(cuboid.color, x, y, z, sx, sy, sz);
            }
        }
    }

    private static Cuboid parseCuboid(JsonObject json) {
        JsonArray at = json.getAsJsonArray("at");
        JsonArray size = json.getAsJsonArray("size");
        if (at == null || at.size() != 3 || size == null || size.size() != 3) {
            throw new IllegalArgumentException("cuboid needs at[3] and size[3]");
        }
        return new Cuboid(
                color(json.get("color").getAsString()),
                json.has("light") && "full_bright".equals(json.get("light").getAsString()),
                scalar(at.get(0)), scalar(at.get(1)), scalar(at.get(2)),
                scalar(size.get(0)), scalar(size.get(1)), scalar(size.get(2)));
    }

    private static Scalar scalar(JsonElement element) {
        if (element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isNumber()) {
                return new PxScalar(primitive.getAsFloat());
            }
            return new VariableScalar(primitive.getAsString(), 1.0f);
        }
        if (element.isJsonArray()) {
            List<Scalar> terms = new ArrayList<>();
            for (JsonElement term : element.getAsJsonArray()) {
                terms.add(scalar(term));
            }
            return new SumScalar(terms);
        }
        JsonObject object = element.getAsJsonObject();
        float scale = object.has("scale") ? object.get("scale").getAsFloat() : 1.0f;
        if (object.has("var")) {
            return new VariableScalar(object.get("var").getAsString(), scale);
        }
        if (object.has("px")) {
            return new PxScalar(object.get("px").getAsFloat() * scale);
        }
        throw new IllegalArgumentException("unknown scalar expression: " + element);
    }

    private static int color(String name) {
        return switch (name) {
            case "forge_iron" -> MechanicalArmCuboidRenderer.FORGE_IRON;
            case "iron_dark" -> MechanicalArmCuboidRenderer.IRON_DARK;
            case "ochre" -> MechanicalArmCuboidRenderer.OCHRE;
            case "ochre_hi" -> MechanicalArmCuboidRenderer.OCHRE_HI;
            case "steel" -> MechanicalArmCuboidRenderer.STEEL;
            case "ember" -> MechanicalArmCuboidRenderer.EMBER;
            default -> throw new IllegalArgumentException("unknown cuboid color: " + name);
        };
    }

    static final class Variables {
        private final Map<String, Float> values = new HashMap<>();

        /** 清空后复用(见 {@link #variables()});返回自身便于链式调用。 */
        Variables reset() {
            values.clear();
            return this;
        }

        Variables set(String name, float value) {
            values.put(name, value);
            return this;
        }

        float get(String name) {
            Float value = values.get(name);
            if (value == null) {
                throw new IllegalArgumentException("missing part template variable: " + name);
            }
            return value;
        }
    }

    private interface Scalar {
        float resolve(Variables variables);
    }

    private record Cuboid(int color, boolean fullBright,
                          Scalar x, Scalar y, Scalar z,
                          Scalar sx, Scalar sy, Scalar sz) {}

    private record PxScalar(float pixels) implements Scalar {
        @Override
        public float resolve(Variables variables) {
            return MechanicalArmRenderUnits.px(pixels);
        }
    }

    private record VariableScalar(String name, float scale) implements Scalar {
        @Override
        public float resolve(Variables variables) {
            return variables.get(name) * scale;
        }
    }

    private record SumScalar(List<Scalar> terms) implements Scalar {
        @Override
        public float resolve(Variables variables) {
            float value = 0.0f;
            for (Scalar term : terms) {
                value += term.resolve(variables);
            }
            return value;
        }
    }
}
