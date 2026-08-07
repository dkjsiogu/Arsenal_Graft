package com.arsenalgraft.integration.spell;

import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * IronsSpellsCompat - Iron's Spells n Spellbooks 法术系统兼容
 *
 * 通过反射调用 Iron's Spells API，避免硬依赖
 *
 * 关键 API：
 * - AbstractSpell.attemptInitiateCast() - 尝试施法
 * - MagicData.getPlayerMagicData() - 获取玩家数据
 * - ISpellContainer - 法术容器
 */
public class IronsSpellsCompat implements ISpellCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger(IronsSpellsCompat.class);
    private static final String SPELL_CONTAINER_CLASS = "io.redspace.ironsspellbooks.api.spells.ISpellContainer";
    private static final String ABSTRACT_SPELL_CLASS = "io.redspace.ironsspellbooks.api.spells.AbstractSpell";
    private static final String CAST_SOURCE_CLASS = "io.redspace.ironsspellbooks.api.spells.CastSource";
    private static final String CAST_RESULT_CLASS = "io.redspace.ironsspellbooks.api.spells.CastResult";
    private static final String MAGIC_DATA_CLASS = "io.redspace.ironsspellbooks.api.magic.MagicData";
    private static final String SPELL_PRE_CAST_EVENT_CLASS = "io.redspace.ironsspellbooks.api.events.SpellPreCastEvent";
    private static final String SPELL_REGISTRY_CLASS = "io.redspace.ironsspellbooks.api.registry.SpellRegistry";
    private static final String DEFAULT_VOID_ASPECT_SLOT = "arsenalgraft:void_aspect";
    private static final boolean STATIC_API_AVAILABLE = isClassPresent(SPELL_CONTAINER_CLASS)
            && isClassPresent(ABSTRACT_SPELL_CLASS);

    private boolean apiAvailable = false;

    public record SpellEntry(Object spell, ResourceLocation spellId, int level, @Nullable ResourceLocation schoolId) {}

    public IronsSpellsCompat() {
        try {
            // 尝试加载 Iron's Spells 的核心类
            Class.forName(ABSTRACT_SPELL_CLASS);
            Class.forName("io.redspace.ironsspellbooks.api.magic.MagicData");
            Class.forName(SPELL_CONTAINER_CLASS);
            apiAvailable = true;
            LOGGER.debug("Iron's Spells API 类加载成功");
        } catch (ClassNotFoundException e) {
            LOGGER.warn("Iron's Spells API 类未找到: {}", e.getMessage());
            apiAvailable = false;
        }
    }

    @Override
    @Nonnull
    public String getModId() {
        return "irons_spellbooks";
    }

    @Override
    public boolean isSpellFocus(@Nonnull ItemStack stack) {
        if (!apiAvailable || stack.isEmpty()) return false;

        try {
            Class<?> containerClass = Class.forName(SPELL_CONTAINER_CLASS);
            Method isContainer = findMethod(containerClass, "isSpellContainer", ItemStack.class);
            if (isContainer != null) {
                return (boolean) isContainer.invoke(null, stack);
            }
            Method getMethod = containerClass.getMethod("get", ItemStack.class);
            return getMethod.invoke(null, stack) != null;
        } catch (Exception e) {
            LOGGER.debug("检查 Iron's Spells 施法物品失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public boolean canCastSpell(@Nonnull Player player,
                                 @Nonnull ResourceLocation spellId,
                                 @Nonnull CastingConduit conduit) {
        if (!apiAvailable) return false;

        // 魔力修正:只改门槛判断,不碰 Iron's 真实扣费。系数<1 允许用更少魔力施法。
        return !isOnCooldown(player, spellId)
                && hasEnoughMana(player, spellId, conduit.getManaModifier());
    }

    @Override
    public boolean castSpell(@Nonnull Player player,
                              @Nullable ItemStack spellSource,
                              @Nonnull ResourceLocation spellId,
                              @Nonnull CastingConduit conduit) {
        if (!apiAvailable) return false;
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false; // 只能在服务端施法
        }
        if (spellSource == null || spellSource.isEmpty()) {
            LOGGER.debug("Iron's Spells: 未提供法术来源物品，拒绝按 {} 使用 COMMAND 施法源", spellId);
            return false;
        }

        try {
            // 获取法术注册表
            Class<?> spellRegistryClass = Class.forName(SPELL_REGISTRY_CLASS);
            java.lang.reflect.Method getSpellMethod = spellRegistryClass.getMethod(
                    "getSpell", ResourceLocation.class);
            Object spell = getSpellMethod.invoke(null, spellId);

            if (spell == null) {
                LOGGER.debug("Iron's Spells: 法术 {} 未找到", spellId);
                return false;
            }

            // 获取法术等级（默认为1）
            int spellLevel = 1;

            // 如果有法术来源物品，从中获取等级
            if (spellSource != null && !spellSource.isEmpty()) {
                spellLevel = getSpellLevelFromItem(spellSource, spell);
            }

            SpellOvercastHelper.OvercastLevel overcast = SpellOvercastHelper.calculate(player, conduit, spellLevel);
            boolean result = invokeAttemptInitiateCast(spell, spellSource, overcast.finalLevel(), player.level(),
                    player, "SPELLBOOK", true, DEFAULT_VOID_ASPECT_SLOT);

            if (result) {
                PlayerBodySignalRuntime.recordHexCoreOvercast((ServerPlayer) player,
                        overcast.bonus(), spellId.toString());
                applyCooldownModifier(player, spellId, conduit);
                LOGGER.info("Iron's Spells: 成功施放法术 {} Lv.{}{}",
                        spellId,
                        overcast.finalLevel(),
                        overcast.bonus() > 0 ? " (超限 +" + overcast.bonus() + ")" : "");
            }

            return result;
        } catch (Exception e) {
            LOGGER.warn("Iron's Spells 施法失败: {}", e.getMessage());
            return false;
        }
    }

    public static boolean castSpellEntry(@Nonnull Player player, @Nonnull ItemStack bookStack,
                                         @Nonnull SpellEntry spellEntry,
                                         @Nonnull CastingConduit conduit,
                                         @Nonnull String castingEquipmentSlot) {
        if (!(player instanceof ServerPlayer) || bookStack.isEmpty()) {
            return false;
        }
        try {
            SpellOvercastHelper.OvercastLevel overcast = SpellOvercastHelper.calculate(player, conduit, spellEntry.level());
            boolean result = invokeAttemptInitiateCast(spellEntry.spell(), bookStack, overcast.finalLevel(),
                    player.level(), player, "SPELLBOOK", true, castingEquipmentSlot);
            if (result) {
                PlayerBodySignalRuntime.recordHexCoreOvercast((ServerPlayer) player,
                        overcast.bonus(), spellEntry.spellId().toString());
                applyCooldownModifier(player, spellEntry.spellId(), conduit);
                LOGGER.info("Iron's Spells: 法术书释放 {} Lv.{}{} via {}",
                        spellEntry.spellId(),
                        overcast.finalLevel(),
                        overcast.bonus() > 0 ? " (超限 +" + overcast.bonus() + ")" : "",
                        castingEquipmentSlot);
            }
            return result;
        } catch (Exception e) {
            LOGGER.warn("Iron's Spells 法术书施法失败: {}", e.getMessage());
            return false;
        }
    }

    public static boolean castSpellEntryImmediate(@Nonnull Player player, @Nonnull ItemStack bookStack,
                                                  @Nonnull SpellEntry spellEntry,
                                                  @Nonnull CastingConduit conduit) {
        if (!(player instanceof ServerPlayer serverPlayer) || bookStack.isEmpty()) {
            return false;
        }
        try {
            SpellOvercastHelper.OvercastLevel overcast = SpellOvercastHelper.calculate(player, conduit, spellEntry.level());
            Object castSource = castSource("SPELLBOOK");
            Object magicData = playerMagicData(player);
            if (castSource == null || magicData == null) {
                LOGGER.warn("Iron's Spells 虚相追加通道施法失败: spell={} castSource={} magicData={}",
                        spellEntry.spellId(), castSource, magicData);
                return false;
            }
            CastGate castGate = canBeCastedBy(spellEntry.spell(), overcast.finalLevel(), castSource, magicData, player);
            if (!castGate.success()) {
                LOGGER.debug("Iron's Spells 虚相追加通道前置失败: spell={} level={} reason={} mana={}",
                        spellEntry.spellId(), overcast.finalLevel(), castGate.reason(), manaSnapshot(magicData));
                return false;
            }
            if (!checkPreCastConditions(spellEntry.spell(), player.level(), overcast.finalLevel(), player, magicData)) {
                LOGGER.debug("Iron's Spells 虚相追加通道施法条件失败: spell={} level={} mana={}",
                        spellEntry.spellId(), overcast.finalLevel(), manaSnapshot(magicData));
                return false;
            }
            if (isPreCastCanceled(player, spellEntry, overcast.finalLevel(), castSource)) {
                LOGGER.debug("Iron's Spells 虚相追加通道事件被取消: spell={} level={}",
                        spellEntry.spellId(), overcast.finalLevel());
                return false;
            }
            Method castSpell = Class.forName(ABSTRACT_SPELL_CLASS).getMethod(
                    "castSpell",
                    Level.class,
                    int.class,
                    ServerPlayer.class,
                    Class.forName(CAST_SOURCE_CLASS),
                    boolean.class
            );
            castSpell.invoke(spellEntry.spell(), player.level(), overcast.finalLevel(), serverPlayer, castSource, true);
            PlayerBodySignalRuntime.recordHexCoreOvercast(serverPlayer,
                    overcast.bonus(), spellEntry.spellId().toString());
            applyCooldownModifier(player, spellEntry.spellId(), conduit);
            LOGGER.debug("Iron's Spells: 虚相追加通道释放 {} Lv.{}{}",
                    spellEntry.spellId(),
                    overcast.finalLevel(),
                    overcast.bonus() > 0 ? " (超限 +" + overcast.bonus() + ")" : "");
            return true;
        } catch (Exception e) {
            LOGGER.warn("Iron's Spells 虚相追加通道施法失败: spell={} error={}",
                    spellEntry.spellId(), e.toString());
            return false;
        }
    }

    @Nullable
    public static SpellEntry getSpellEntry(@Nonnull ItemStack stack, int index) {
        List<SpellEntry> entries = getSpellEntries(stack);
        if (entries.isEmpty()) {
            return null;
        }
        int safeIndex = Math.max(0, Math.min(index, entries.size() - 1));
        return entries.get(safeIndex);
    }

    @Nonnull
    public static List<SpellEntry> getSpellEntries(@Nonnull ItemStack stack) {
        List<SpellEntry> entries = new ArrayList<>();
        if (stack.isEmpty() || !STATIC_API_AVAILABLE) {
            return entries;
        }
        try {
            Class<?> containerClass = Class.forName(SPELL_CONTAINER_CLASS);
            Method getMethod = containerClass.getMethod("get", ItemStack.class);
            Object container = getMethod.invoke(null, stack);
            if (container == null) {
                return entries;
            }

            Object activeSpells = invokeNoArg(container, "getActiveSpells");
            if (activeSpells instanceof Iterable<?> iterable) {
                for (Object spellSlot : iterable) {
                    SpellEntry entry = spellEntryFromSlot(spellSlot);
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                return entries;
            }
            if (activeSpells != null && activeSpells.getClass().isArray()) {
                int length = java.lang.reflect.Array.getLength(activeSpells);
                for (int i = 0; i < length; i++) {
                    SpellEntry entry = spellEntryFromSlot(java.lang.reflect.Array.get(activeSpells, i));
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                return entries;
            }

            Object spellSlots = invokeNoArg(container, "getAllSpells");
            if (spellSlots instanceof Iterable<?> iterable) {
                for (Object spellSlot : iterable) {
                    SpellEntry entry = spellEntryFromSlot(spellSlot);
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                return entries;
            }

            Method getSpellAtIndex = findMethod(container.getClass(), "getSpellAtIndex", int.class);
            if (getSpellAtIndex != null) {
                for (int i = 0; i < 64; i++) {
                    Object slot = getSpellAtIndex.invoke(container, i);
                    SpellEntry entry = spellEntryFromSlot(slot);
                    if (entry != null) {
                        entries.add(entry);
                    } else if (i > 8 && entries.isEmpty()) {
                        break;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("读取 Iron's Spells 法术容器失败: {}", e.getMessage());
        }
        return entries;
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className);
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    /**
     * 从物品获取法术等级
     */
    private int getSpellLevelFromItem(ItemStack stack, Object spell) {
        try {
            Class<?> containerClass = Class.forName(SPELL_CONTAINER_CLASS);
            java.lang.reflect.Method getMethod = containerClass.getMethod("get", ItemStack.class);
            Object container = getMethod.invoke(null, stack);

            if (container != null) {
                Class<?> abstractSpellClass = Class.forName(ABSTRACT_SPELL_CLASS);
                java.lang.reflect.Method getIndexMethod = containerClass.getMethod(
                        "getIndexForSpell", abstractSpellClass);
                int index = (int) getIndexMethod.invoke(container, spell);

                if (index >= 0) {
                    java.lang.reflect.Method getSpellAtIndex = containerClass.getMethod(
                            "getSpellAtIndex", int.class);
                    Object spellData = getSpellAtIndex.invoke(container, index);

                    if (spellData != null) {
                        java.lang.reflect.Method getLevelMethod = spellData.getClass().getMethod(
                                "getLevel");
                        return (int) getLevelMethod.invoke(spellData);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("获取法术等级失败: {}", e.getMessage());
        }
        return 1;
    }

    @Override
    public int getSpellCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        try {
            Class<?> spellRegistryClass = Class.forName(SPELL_REGISTRY_CLASS);
            java.lang.reflect.Method getSpellMethod = spellRegistryClass.getMethod(
                    "getSpell", ResourceLocation.class);
            Object spell = getSpellMethod.invoke(null, spellId);

            if (spell != null) {
                java.lang.reflect.Method getCooldownMethod = spell.getClass().getMethod(
                        "getSpellCooldown");
                return (int) getCooldownMethod.invoke(spell);
            }
        } catch (Exception e) {
            LOGGER.debug("获取 Iron's Spells 冷却失败: {}", e.getMessage());
        }
        return 100;
    }

    @Override
    public int getSpellManaCost(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        try {
            Class<?> spellRegistryClass = Class.forName(SPELL_REGISTRY_CLASS);
            java.lang.reflect.Method getSpellMethod = spellRegistryClass.getMethod(
                    "getSpell", ResourceLocation.class);
            Object spell = getSpellMethod.invoke(null, spellId);

            if (spell != null) {
                java.lang.reflect.Method getManaCostMethod = spell.getClass().getMethod(
                        "getManaCost", int.class);
                return (int) getManaCostMethod.invoke(spell, 1);
            }
        } catch (Exception e) {
            LOGGER.debug("获取 Iron's Spells 魔力消耗失败: {}", e.getMessage());
        }
        return 10;
    }

    @Override
    public boolean hasEnoughMana(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return hasEnoughMana(player, spellId, 1.0f);
    }

    boolean hasEnoughMana(@Nonnull Player player, @Nonnull ResourceLocation spellId, float manaModifier) {
        try {
            Class<?> magicDataClass = Class.forName(
                    "io.redspace.ironsspellbooks.api.magic.MagicData");
            java.lang.reflect.Method getDataMethod = magicDataClass.getMethod(
                    "getPlayerMagicData",
                    net.minecraft.world.entity.LivingEntity.class);
            Object magicData = getDataMethod.invoke(null, player);

            if (magicData != null) {
                java.lang.reflect.Method getManaMethod = magicData.getClass().getMethod("getMana");
                float currentMana = (float) getManaMethod.invoke(magicData);
                return currentMana >= getSpellManaCost(player, spellId) * manaModifier;
            }
        } catch (Exception e) {
            LOGGER.debug("检查 Iron's Spells 魔力失败: {}", e.getMessage());
        }
        return false;
    }

    @Override
    public boolean isOnCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        try {
            Class<?> magicDataClass = Class.forName(
                    "io.redspace.ironsspellbooks.api.magic.MagicData");
            java.lang.reflect.Method getDataMethod = magicDataClass.getMethod(
                    "getPlayerMagicData",
                    net.minecraft.world.entity.LivingEntity.class);
            Object magicData = getDataMethod.invoke(null, player);

            if (magicData != null) {
                java.lang.reflect.Method getCooldownsMethod = magicData.getClass().getMethod(
                        "getPlayerCooldowns");
                Object cooldowns = getCooldownsMethod.invoke(magicData);

                Class<?> spellRegistryClass = Class.forName(SPELL_REGISTRY_CLASS);
                java.lang.reflect.Method getSpellMethod = spellRegistryClass.getMethod(
                        "getSpell", ResourceLocation.class);
                Object spell = getSpellMethod.invoke(null, spellId);

                if (cooldowns != null && spell != null) {
                    Class<?> abstractSpellClass = Class.forName(ABSTRACT_SPELL_CLASS);
                    java.lang.reflect.Method isOnCooldownMethod = cooldowns.getClass().getMethod(
                            "isOnCooldown", abstractSpellClass);
                    return (boolean) isOnCooldownMethod.invoke(cooldowns, spell);
                }
            }
        } catch (Exception e) {
            LOGGER.debug("检查 Iron's Spells 冷却失败: {}", e.getMessage());
        }
        return false;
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
    private static Object castSource(String castSourceName) throws ClassNotFoundException {
        return enumConstant(Class.forName(CAST_SOURCE_CLASS), castSourceName);
    }

    @Nullable
    private static Object playerMagicData(Player player) throws ReflectiveOperationException {
        Class<?> magicDataClass = Class.forName(MAGIC_DATA_CLASS);
        Method getDataMethod = magicDataClass.getMethod(
                "getPlayerMagicData",
                net.minecraft.world.entity.LivingEntity.class);
        return getDataMethod.invoke(null, player);
    }

    /**
     * 施法成功后覆盖 Iron's 的完整冷却为 修正后 的冷却。
     * 用 Iron's 自身的 PlayerCooldowns.addCooldown 正规 API,不破坏内部一致性。
     */
    private static void applyCooldownModifier(Player player, ResourceLocation spellId, CastingConduit conduit) {
        try {
            float modifier = conduit.getCooldownModifier();
            if (modifier >= 1.0f) {
                return;
            }
            Object magicData = playerMagicData(player);
            if (magicData == null) {
                return;
            }
            Object cooldowns = magicData.getClass().getMethod("getPlayerCooldowns").invoke(magicData);
            if (cooldowns == null) {
                return;
            }
            Class<?> cooldownInstanceClass = Class.forName(
                    "io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns");
            int baseCooldown = readSpellCooldownTicks(spellId);
            int shortened = Math.max(1, (int) (baseCooldown * modifier));
            cooldownInstanceClass.getMethod("removeCooldown", String.class)
                    .invoke(cooldowns, spellId.toString());
            cooldownInstanceClass.getMethod("addCooldown", String.class, int.class)
                    .invoke(cooldowns, spellId.toString(), shortened);
        } catch (Exception e) {
            LOGGER.debug("应用 Iron's Spells 冷却修正失败: {}", e.getMessage());
        }
    }

    private static int readSpellCooldownTicks(ResourceLocation spellId) {
        try {
            Class<?> spellRegistryClass = Class.forName(SPELL_REGISTRY_CLASS);
            java.lang.reflect.Method getSpellMethod = spellRegistryClass.getMethod(
                    "getSpell", ResourceLocation.class);
            Object spell = getSpellMethod.invoke(null, spellId);
            if (spell != null) {
                java.lang.reflect.Method getCooldownMethod = spell.getClass().getMethod("getSpellCooldown");
                return (int) getCooldownMethod.invoke(spell);
            }
        } catch (Exception e) {
            LOGGER.debug("读取 Iron's Spells 冷却失败: {}", e.getMessage());
        }
        return 100;
    }

    private static CastGate canBeCastedBy(Object spell, int spellLevel, Object castSource,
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

    private static String manaSnapshot(Object magicData) {
        try {
            Method getMana = magicData.getClass().getMethod("getMana");
            return String.valueOf(getMana.invoke(magicData));
        } catch (ReflectiveOperationException e) {
            return "unknown";
        }
    }

    private static boolean checkPreCastConditions(Object spell, Level level, int spellLevel,
                                                  Player player, Object magicData) throws ReflectiveOperationException {
        Method check = Class.forName(ABSTRACT_SPELL_CLASS).getMethod(
                "checkPreCastConditions",
                Level.class,
                int.class,
                net.minecraft.world.entity.LivingEntity.class,
                Class.forName(MAGIC_DATA_CLASS)
        );
        return (boolean) check.invoke(spell, level, spellLevel, player, magicData);
    }

    private static boolean isPreCastCanceled(Player player, SpellEntry spellEntry, int spellLevel,
                                             Object castSource) throws ReflectiveOperationException {
        Class<?> eventClass = Class.forName(SPELL_PRE_CAST_EVENT_CLASS);
        Object event = eventClass.getConstructor(
                Player.class,
                String.class,
                int.class,
                Class.forName("io.redspace.ironsspellbooks.api.spells.SchoolType"),
                Class.forName(CAST_SOURCE_CLASS)
        ).newInstance(player, spellIdString(spellEntry), spellLevel, readSchoolObject(spellEntry.spell()), castSource);
        NeoForge.EVENT_BUS.post((net.neoforged.bus.api.Event) event);
        Method isCanceled = eventClass.getMethod("isCanceled");
        return (boolean) isCanceled.invoke(event);
    }

    private static boolean invokeAttemptInitiateCast(Object spell, ItemStack castStack, int spellLevel,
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

    @Nullable
    private static SpellEntry spellEntryFromSlot(@Nullable Object spellSlot) {
        if (spellSlot == null) {
            return null;
        }
        try {
            Object spell = firstNonNull(
                    invokeNoArg(spellSlot, "getSpell"),
                    invokeNoArg(spellSlot, "spell"));
            if (spell == null) {
                Object data = invokeNoArg(spellSlot, "getSpellData");
                if (data != null) {
                    spell = firstNonNull(invokeNoArg(data, "getSpell"), invokeNoArg(data, "spell"));
                    spellSlot = data;
                }
            }
            if (spell == null) {
                return null;
            }
            int level = Math.max(1, intValue(firstNonNull(
                    invokeNoArg(spellSlot, "getLevel"),
                    invokeNoArg(spellSlot, "level")), 1));
            ResourceLocation spellId = readResourceLocation(spell, "getSpellId", "getId", "getRegistryName");
            if (spellId == null) {
                spellId = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "unknown");
            }
            return new SpellEntry(spell, spellId, level, readSchoolId(spell));
        } catch (Exception e) {
            LOGGER.debug("解析 Iron's Spells 法术槽失败: {}", e.getMessage());
            return null;
        }
    }

    @Nullable
    private static ResourceLocation readSchoolId(Object spell) {
        Object school = readSchoolObject(spell);
        if (school == null) {
            return null;
        }
        ResourceLocation id = readResourceLocation(school, "getId", "id");
        if (id != null) {
            return id;
        }
        if (school instanceof Enum<?> enumValue) {
            return ResourceLocation.fromNamespaceAndPath("irons_spellbooks", enumValue.name().toLowerCase());
        }
        return null;
    }

    @Nullable
    private static Object readSchoolObject(Object spell) {
        return firstNonNull(invokeNoArg(spell, "getSchoolType"), invokeNoArg(spell, "schoolType"));
    }

    private static String spellIdString(SpellEntry spellEntry) {
        Object id = invokeNoArg(spellEntry.spell(), "getSpellId");
        return id instanceof String text ? text : spellEntry.spellId().toString();
    }

    @Nullable
    private static ResourceLocation readResourceLocation(Object target, String... methodNames) {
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
    private static Object invokeNoArg(@Nullable Object target, String methodName) {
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
    private static Method findMethod(Class<?> owner, String name, Class<?>... parameters) {
        try {
            return owner.getMethod(name, parameters);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    @Nullable
    private static Object firstNonNull(@Nullable Object first, @Nullable Object second) {
        return first != null ? first : second;
    }

    private static int intValue(@Nullable Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private record CastGate(boolean success, String reason) {
    }
}
