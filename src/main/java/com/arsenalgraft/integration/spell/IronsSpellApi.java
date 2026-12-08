package com.arsenalgraft.integration.spell;

import com.arsenalgraft.integration.spell.IronsSpellsCompat.SpellEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Iron's Spells 反射访问边界。
 *
 * <p>统一封装可选模组类的反射定位、法术注册表查询、魔力读写与冷却事件挂载，
 * 避免未安装 Iron's Spells 时触发类加载异常。</p>
 */
final class IronsSpellApi {

    private static final Logger LOGGER = LoggerFactory.getLogger(IronsSpellsCompat.class);
    private static final String SPELL_CONTAINER_CLASS = "io.redspace.ironsspellbooks.api.spells.ISpellContainer";
    private static final String ABSTRACT_SPELL_CLASS = "io.redspace.ironsspellbooks.api.spells.AbstractSpell";
    private static final String CAST_SOURCE_CLASS = "io.redspace.ironsspellbooks.api.spells.CastSource";
    private static final String CAST_RESULT_CLASS = "io.redspace.ironsspellbooks.api.spells.CastResult";
    private static final String MAGIC_DATA_CLASS = "io.redspace.ironsspellbooks.api.magic.MagicData";
    private static final String SPELL_PRE_CAST_EVENT_CLASS = "io.redspace.ironsspellbooks.api.events.SpellPreCastEvent";
    private static final String SPELL_REGISTRY_CLASS = "io.redspace.ironsspellbooks.api.registry.SpellRegistry";
    private static final String COOLDOWN_PRE_EVENT_CLASS =
            "io.redspace.ironsspellbooks.api.events.SpellCooldownAddedEvent$Pre";
    static final boolean STATIC_API_AVAILABLE = isClassPresent(SPELL_CONTAINER_CLASS)
            && isClassPresent(ABSTRACT_SPELL_CLASS);

    private static Method GET_PLAYER_MAGIC_DATA;
    private static volatile boolean reflectionResolved = false;

    private IronsSpellApi() {}

    static void verifyCoreClasses() throws ClassNotFoundException {
        Class.forName(ABSTRACT_SPELL_CLASS);
        Class.forName(MAGIC_DATA_CLASS);
        Class.forName(SPELL_CONTAINER_CLASS);
    }

    @Nullable
    static Object getSpell(ResourceLocation spellId) throws ReflectiveOperationException {
        Class<?> registryClass = Class.forName(SPELL_REGISTRY_CLASS);
        Method getSpell = registryClass.getMethod("getSpell", ResourceLocation.class);
        return getSpell.invoke(null, spellId);
    }

    static Class<?> spellContainerClass() throws ClassNotFoundException {
        return Class.forName(SPELL_CONTAINER_CLASS);
    }

    @Nullable
    static Boolean isSpellContainer(Class<?> containerClass, ItemStack stack) throws ReflectiveOperationException {
        Method isContainer = findMethod(containerClass, "isSpellContainer", ItemStack.class);
        if (isContainer == null) {
            return null;
        }
        return (boolean) isContainer.invoke(null, stack);
    }

    @Nullable
    static Object getSpellContainer(Class<?> containerClass, ItemStack stack) throws ReflectiveOperationException {
        return containerClass.getMethod("get", ItemStack.class).invoke(null, stack);
    }

    static int getSpellIndex(Class<?> containerClass, Object container, Object spell)
            throws ReflectiveOperationException {
        Method getIndex = containerClass.getMethod("getIndexForSpell", Class.forName(ABSTRACT_SPELL_CLASS));
        return (int) getIndex.invoke(container, spell);
    }

    @Nullable
    static Object getSpellAtIndex(Class<?> containerClass, Object container, int index)
            throws ReflectiveOperationException {
        return containerClass.getMethod("getSpellAtIndex", int.class).invoke(container, index);
    }

    static int getSpellLevel(Object spellData) throws ReflectiveOperationException {
        return (int) spellData.getClass().getMethod("getLevel").invoke(spellData);
    }

    static int getSpellCooldown(ResourceLocation spellId) {
        try {
            Object spell = getSpell(spellId);

            if (spell != null) {
                Method getCooldownMethod = spell.getClass().getMethod(
                        "getSpellCooldown");
                return (int) getCooldownMethod.invoke(spell);
            }
        } catch (Exception e) {
            LOGGER.debug("获取 Iron's Spells 冷却失败: {}", e.getMessage());
        }
        return 100;
    }

    static int readSpellManaCost(ResourceLocation spellId) {
        try {
            Object spell = getSpell(spellId);

            if (spell != null) {
                Method getManaCostMethod = spell.getClass().getMethod(
                        "getManaCost", int.class);
                return (int) getManaCostMethod.invoke(spell, 1);
            }
        } catch (Exception e) {
            LOGGER.debug("获取 Iron's Spells 魔力消耗失败: {}", e.getMessage());
        }
        return 10;
    }

    static float readPlayerMana(Object magicData) throws ReflectiveOperationException {
        return (float) magicData.getClass().getMethod("getMana").invoke(magicData);
    }

    static boolean isOnCooldown(Player player, ResourceLocation spellId) {
        try {
            Object magicData = playerMagicData(player);
            if (magicData != null) {
                Method getCooldownsMethod = magicData.getClass().getMethod(
                        "getPlayerCooldowns");
                Object cooldowns = getCooldownsMethod.invoke(magicData);

                Object spell = getSpell(spellId);

                if (cooldowns != null && spell != null) {
                    Class<?> abstractSpellClass = Class.forName(ABSTRACT_SPELL_CLASS);
                    Method isOnCooldownMethod = cooldowns.getClass().getMethod(
                            "isOnCooldown", abstractSpellClass);
                    return (boolean) isOnCooldownMethod.invoke(cooldowns, spell);
                }
            }
        } catch (Exception e) {
            LOGGER.debug("检查 Iron's Spells 冷却失败: {}", e.getMessage());
        }
        return false;
    }

    private static void resolveReflection() {
        synchronized (IronsSpellsCompat.class) {
            if (reflectionResolved) {
                return;
            }
            reflectionResolved = true;
            try {
                Class<?> magicDataClass = Class.forName(MAGIC_DATA_CLASS);
                GET_PLAYER_MAGIC_DATA = magicDataClass.getMethod("getPlayerMagicData", LivingEntity.class);
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("缓存 Iron's Spells 反射方法失败: {}", e.toString());
            }
        }
    }

    @Nullable
    static Object playerMagicData(Player player) throws ReflectiveOperationException {
        resolveReflection();
        if (GET_PLAYER_MAGIC_DATA == null) {
            throw new ReflectiveOperationException("Iron's MagicData 反射未解析");
        }
        return GET_PLAYER_MAGIC_DATA.invoke(null, player);
    }

    static void addCastListeners(Consumer<Object> cooldown, Consumer<Object> mana) throws ReflectiveOperationException {
        Class<?> onCast = Class.forName("io.redspace.ironsspellbooks.api.events.SpellOnCastEvent");
        Class<?> preCooldown = Class.forName(COOLDOWN_PRE_EVENT_CLASS);
        Method register = IEventBus.class.getMethod("addListener", Class.class, Consumer.class);
        register.invoke(NeoForge.EVENT_BUS, preCooldown, cooldown);
        register.invoke(NeoForge.EVENT_BUS, onCast, mana);
    }

    static boolean matchesManaEvent(Object event, String spellId) throws ReflectiveOperationException {
        return spellId.equals(event.getClass().getMethod("getSpellId").invoke(event))
                && "SPELLBOOK".equals(((Enum<?>) event.getClass().getMethod("getCastSource").invoke(event)).name());
    }

    static boolean castingFrom(Player player, String slot) throws ReflectiveOperationException {
        Object data = playerMagicData(player);
        return data != null
                && (boolean) data.getClass().getMethod("isCasting").invoke(data)
                && slot.equals(data.getClass().getMethod("getCastingEquipmentSlot").invoke(data));
    }

    static void scaleManaCost(Object event, float modifier) throws ReflectiveOperationException {
        int cost = (int) event.getClass().getMethod("getManaCost").invoke(event);
        event.getClass().getMethod("setManaCost", int.class).invoke(event, Math.max(0, Math.round(cost * modifier)));
    }

    @Nullable
    static Player getCooldownEventPlayer(Object event) throws ReflectiveOperationException {
        return (Player) event.getClass().getMethod("getEntity").invoke(event);
    }

    static int getEffectiveCooldown(Object event) throws ReflectiveOperationException {
        return (int) event.getClass().getMethod("getEffectiveCooldown").invoke(event);
    }

    static void setEffectiveCooldown(Object event, int cooldown) throws ReflectiveOperationException {
        event.getClass().getMethod("setEffectiveCooldown", int.class).invoke(event, cooldown);
    }

    private static Object enumConstant(Class<?> enumClass, String name) {
        Object[] constants = enumClass.getEnumConstants();
        if (constants == null) {
            return null;
        }
        for (Object constant : constants) {
            if (constant instanceof Enum<?> value && value.name().equals(name)) {
                return constant;
            }
        }
        return null;
    }

    @Nullable
    static Object castSource(String castSourceName) throws ClassNotFoundException {
        return enumConstant(Class.forName(CAST_SOURCE_CLASS), castSourceName);
    }

    static CastGate canBeCastedBy(Object spell, int spellLevel, Object castSource,
                                 Object magicData, Player player) throws ReflectiveOperationException {
        Method canBeCastedBy = Class.forName(ABSTRACT_SPELL_CLASS).getMethod(
                "canBeCastedBy",
                int.class,
                Class.forName(CAST_SOURCE_CLASS),
                Class.forName(MAGIC_DATA_CLASS),
                Player.class
        );
        Object result = canBeCastedBy.invoke(spell, spellLevel, castSource, magicData, player);
        Method isSuccess = Class.forName(CAST_RESULT_CLASS).getMethod("isSuccess");
        boolean success = result != null && (boolean) isSuccess.invoke(result);
        return new CastGate(success, success ? "success" : castResultDescription(result));
    }

    private static String castResultDescription(@Nullable Object result) {
        if (result == null) {
            return "CastResult=null";
        }
        try {
            Object type = result.getClass().getField("type").get(result);
            Object message = result.getClass().getField("message").get(result);
            String text = message instanceof Component component ? component.getString() : String.valueOf(message);
            return "type=" + type + ", message=" + text;
        } catch (ReflectiveOperationException e) {
            return result.toString();
        }
    }

    static String manaSnapshot(Object magicData) {
        try {
            Method getMana = magicData.getClass().getMethod("getMana");
            return String.valueOf(getMana.invoke(magicData));
        } catch (ReflectiveOperationException e) {
            return "unknown";
        }
    }

    static boolean checkPreCastConditions(Object spell, Level level, int spellLevel,
                                          Player player, Object magicData) throws ReflectiveOperationException {
        Method check = Class.forName(ABSTRACT_SPELL_CLASS).getMethod(
                "checkPreCastConditions",
                Level.class,
                int.class,
                LivingEntity.class,
                Class.forName(MAGIC_DATA_CLASS)
        );
        return (boolean) check.invoke(spell, level, spellLevel, player, magicData);
    }

    static boolean isPreCastCanceled(Player player, SpellEntry spellEntry, int spellLevel,
                                     Object castSource) throws ReflectiveOperationException {
        Class<?> eventClass = Class.forName(SPELL_PRE_CAST_EVENT_CLASS);
        Object event = eventClass.getConstructor(
                Player.class,
                String.class,
                int.class,
                Class.forName("io.redspace.ironsspellbooks.api.spells.SchoolType"),
                Class.forName(CAST_SOURCE_CLASS)
        ).newInstance(player, spellIdString(spellEntry), spellLevel, readSchoolObject(spellEntry.spell()), castSource);
        NeoForge.EVENT_BUS.post((Event) event);
        Method isCanceled = eventClass.getMethod("isCanceled");
        return (boolean) isCanceled.invoke(event);
    }

    static boolean invokeAttemptInitiateCast(Object spell, ItemStack castStack, int spellLevel,
                                             Level level, Player player, String castSourceName,
                                             boolean triggerCooldown, String equipmentSlot)
            throws ReflectiveOperationException {
        Class<?> abstractSpellClass = Class.forName(ABSTRACT_SPELL_CLASS);
        Class<?> castSourceClass = Class.forName(CAST_SOURCE_CLASS);
        Object castSource = enumConstant(castSourceClass, castSourceName);
        if (castSource == null) {
            LOGGER.warn("Iron's Spells: CastSource.{} 未找到，拒绝施法", castSourceName);
            return false;
        }

        Method attemptCast = abstractSpellClass.getMethod(
                "attemptInitiateCast",
                ItemStack.class, int.class,
                Level.class,
                Player.class, castSourceClass,
                boolean.class, String.class);

        return (boolean) attemptCast.invoke(spell, castStack, spellLevel, level,
                player, castSource, triggerCooldown, equipmentSlot);
    }

    static void invokeImmediateCast(Object spell, int spellLevel, ServerPlayer player, Object castSource)
            throws ReflectiveOperationException {
        Method castSpell = Class.forName(ABSTRACT_SPELL_CLASS).getMethod(
                "castSpell", Level.class, int.class, ServerPlayer.class, Class.forName(CAST_SOURCE_CLASS), boolean.class);
        castSpell.invoke(spell, player.level(), spellLevel, player, castSource, true);
    }

    @Nullable
    static Object readSchoolObject(Object spell) {
        return firstNonNull(invokeNoArg(spell, "getSchoolType"), invokeNoArg(spell, "schoolType"));
    }

    private static String spellIdString(SpellEntry spellEntry) {
        Object id = invokeNoArg(spellEntry.spell(), "getSpellId");
        return id instanceof String text ? text : spellEntry.spellId().toString();
    }

    @Nullable
    static ResourceLocation readResourceLocation(Object target, String... methodNames) {
        for (String methodName : methodNames) {
            Object value = invokeNoArg(target, methodName);
            if (value instanceof ResourceLocation id) {
                return id;
            }
            if (value instanceof String text) {
                return ResourceLocation.tryParse(text);
            }
        }
        return null;
    }

    @Nullable
    static Object invokeNoArg(@Nullable Object target, String methodName) {
        if (target == null) {
            return null;
        }
        try {
            Method method = target.getClass().getMethod(methodName);
            return method.invoke(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    @Nullable
    static Method findMethod(Class<?> owner, String name, Class<?>... parameters) {
        try {
            return owner.getMethod(name, parameters);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    @Nullable
    static Object firstNonNull(@Nullable Object first, @Nullable Object second) {
        return first != null ? first : second;
    }

    static int intValue(@Nullable Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className);
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    record CastGate(boolean success, String reason) {
    }
}
