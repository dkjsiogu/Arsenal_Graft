package com.arsenalgraft.integration.spell;

import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Iron's Spells 软依赖适配层。
 *
 * <p>负责法术书施法、虚相追加通道即刻施法、超限施法等级联动、施法费用与冷却缩减监听；
 * 底层反射调用与法术书槽位解析分别下沉至 {@link IronsSpellApi} 和 {@link IronsSpellbookAccess}。</p>
 */
public class IronsSpellsCompat implements ISpellCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger(IronsSpellsCompat.class);
    private static final String DEFAULT_VOID_ASPECT_SLOT = "arsenalgraft:void_aspect";
    private static final boolean STATIC_API_AVAILABLE = IronsSpellApi.STATIC_API_AVAILABLE;

    private static volatile boolean cooldownListenerRegistered = false;

    private record ConduitCast(String spellId, @Nullable String slot, float modifier) {}
    private static final Map<UUID, ConduitCast> CASTS = new HashMap<>();

    private boolean apiAvailable = false;

    public record SpellEntry(Object spell, ResourceLocation spellId, int level, @Nullable ResourceLocation schoolId) {}

    public IronsSpellsCompat() {
        try {
            IronsSpellApi.verifyCoreClasses();
            apiAvailable = true;
            registerCooldownModifierListener();
            SpellDamageAmplifier.registerIfPresent();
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
        return apiAvailable && IronsSpellbookAccess.isSpellFocus(stack);
    }

    @Override
    public boolean canCastSpell(@Nonnull Player player,
                                 @Nonnull ResourceLocation spellId,
                                 @Nonnull CastingConduit conduit) {
        if (!apiAvailable) return false;

        return !isOnCooldown(player, spellId)
                && hasEnoughMana(player, spellId, Math.max(1.0f, conduit.getManaModifier()));
    }

    @Override
    public boolean castSpell(@Nonnull Player player,
                              @Nullable ItemStack spellSource,
                              @Nonnull ResourceLocation spellId,
                              @Nonnull CastingConduit conduit) {
        if (!apiAvailable) return false;
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        if (spellSource == null || spellSource.isEmpty()) {
            LOGGER.debug("Iron's Spells: 未提供法术来源物品，拒绝按 {} 使用 COMMAND 施法源", spellId);
            return false;
        }

        try {
            Object spell = IronsSpellApi.getSpell(spellId);

            if (spell == null) {
                LOGGER.debug("Iron's Spells: 法术 {} 未找到", spellId);
                return false;
            }

            int spellLevel = IronsSpellbookAccess.getSpellLevelFromItem(spellSource, spell);

            SpellOvercastHelper.OvercastLevel overcast = SpellOvercastHelper.calculate(player, conduit, spellLevel);
            boolean result = IronsSpellApi.invokeAttemptInitiateCast(spell, spellSource, overcast.finalLevel(),
                    player.level(), player, "SPELLBOOK", true, DEFAULT_VOID_ASPECT_SLOT);

            if (result) {
                PlayerBodySignalRuntime.recordHexCoreOvercast(serverPlayer,
                        overcast.bonus(), spellId.toString());
                CASTS.put(player.getUUID(), new ConduitCast(spellId.toString(),
                        DEFAULT_VOID_ASPECT_SLOT, conduit.getManaModifier()));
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
            boolean result = IronsSpellApi.invokeAttemptInitiateCast(spellEntry.spell(), bookStack, overcast.finalLevel(),
                    player.level(), player, "SPELLBOOK", true, castingEquipmentSlot);
            if (result) {
                PlayerBodySignalRuntime.recordHexCoreOvercast((ServerPlayer) player,
                        overcast.bonus(), spellEntry.spellId().toString());
                CASTS.put(player.getUUID(), new ConduitCast(spellEntry.spellId().toString(),
                        castingEquipmentSlot, conduit.getManaModifier()));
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
            Object castSource = IronsSpellApi.castSource("SPELLBOOK");
            Object magicData = IronsSpellApi.playerMagicData(player);
            if (castSource == null || magicData == null) {
                LOGGER.warn("Iron's Spells 虚相追加通道施法失败: spell={} castSource={} magicData={}",
                        spellEntry.spellId(), castSource, magicData);
                return false;
            }
            IronsSpellApi.CastGate castGate = IronsSpellApi.canBeCastedBy(
                    spellEntry.spell(), overcast.finalLevel(), castSource, magicData, player);
            if (!castGate.success()) {
                LOGGER.debug("Iron's Spells 虚相追加通道前置失败: spell={} level={} reason={} mana={}",
                        spellEntry.spellId(), overcast.finalLevel(), castGate.reason(),
                        IronsSpellApi.manaSnapshot(magicData));
                return false;
            }
            if (!IronsSpellApi.checkPreCastConditions(
                    spellEntry.spell(), player.level(), overcast.finalLevel(), player, magicData)) {
                LOGGER.debug("Iron's Spells 虚相追加通道施法条件失败: spell={} level={} mana={}",
                        spellEntry.spellId(), overcast.finalLevel(), IronsSpellApi.manaSnapshot(magicData));
                return false;
            }
            if (IronsSpellApi.isPreCastCanceled(player, spellEntry, overcast.finalLevel(), castSource)) {
                LOGGER.debug("Iron's Spells 虚相追加通道事件被取消: spell={} level={}",
                        spellEntry.spellId(), overcast.finalLevel());
                return false;
            }
            UUID id = player.getUUID();
            ConduitCast previous = CASTS.put(id, new ConduitCast(spellEntry.spellId().toString(), null, conduit.getManaModifier()));
            try {
                IronsSpellApi.invokeImmediateCast(spellEntry.spell(), overcast.finalLevel(), serverPlayer, castSource);
            } finally {
                if (previous == null) CASTS.remove(id);
                else CASTS.put(id, previous);
            }
            PlayerBodySignalRuntime.recordHexCoreOvercast(serverPlayer,
                    overcast.bonus(), spellEntry.spellId().toString());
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
        return IronsSpellbookAccess.getSpellEntry(stack, index);
    }

    @Nonnull
    public static List<SpellEntry> getSpellEntries(@Nonnull ItemStack stack) {
        return IronsSpellbookAccess.getSpellEntries(stack);
    }

    @Override
    public int getSpellCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return IronsSpellApi.getSpellCooldown(spellId);
    }

    @Override
    public int getSpellManaCost(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return IronsSpellApi.readSpellManaCost(spellId);
    }

    @Override
    public boolean hasEnoughMana(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return hasEnoughMana(player, spellId, 1.0f);
    }

    boolean hasEnoughMana(@Nonnull Player player, @Nonnull ResourceLocation spellId, float manaModifier) {
        try {
            Object magicData = IronsSpellApi.playerMagicData(player);

            if (magicData != null) {
                float currentMana = IronsSpellApi.readPlayerMana(magicData);
                return currentMana >= getSpellManaCost(player, spellId) * manaModifier;
            }
        } catch (Exception e) {
            LOGGER.debug("检查 Iron's Spells 魔力失败: {}", e.getMessage());
        }
        return false;
    }

    @Override
    public boolean isOnCooldown(@Nonnull Player player, @Nonnull ResourceLocation spellId) {
        return IronsSpellApi.isOnCooldown(player, spellId);
    }

    public static synchronized void registerCooldownModifierListener() {
        if (cooldownListenerRegistered || !STATIC_API_AVAILABLE) {
            return;
        }
        try {
            IronsSpellApi.addCastListeners(IronsSpellsCompat::applyCooldownModifierEvent, IronsSpellsCompat::applyManaModifierEvent);
            NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
                if (event.getEntity() instanceof ServerPlayer player) CASTS.remove(player.getUUID());
            });
            NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> CASTS.clear());
            cooldownListenerRegistered = true;
            LOGGER.debug("Iron's Spells 冷却修正监听已注册");
        } catch (Exception e) {
            LOGGER.warn("注册 Iron's Spells 冷却修正监听失败(冷却修正不可用): {}", e.toString());
        }
    }

    private static void applyCooldownModifierEvent(Object preEvent) {
        try {
            Player player = IronsSpellApi.getCooldownEventPlayer(preEvent);
            if (player == null || player.level().isClientSide()) {
                return;
            }
            float bestModifier = 1.0f;
            for (var conduit : activeConduits(player)) {
                bestModifier = Math.min(bestModifier, conduit.getCooldownModifier());
            }
            if (bestModifier >= 1.0f) {
                return;
            }
            int base = IronsSpellApi.getEffectiveCooldown(preEvent);
            int shortened = Math.max(1, (int) (base * bestModifier));
            IronsSpellApi.setEffectiveCooldown(preEvent, shortened);
        } catch (Exception e) {
            LOGGER.debug("应用 Iron's Spells 冷却修正失败: {}", e.toString());
        }
    }

    private static List<CastingConduit> activeConduits(Player player) {
        List<CastingConduit> conduits = new ArrayList<>();
        try {
            var data = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            for (var mod : data.getAllModifications()) {
                if (!mod.isActive()) {
                    continue;
                }
                for (var component : mod.getComponents().values()) {
                    if (component instanceof CastingConduit conduit) {
                        conduits.add(conduit);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("读取已装施法导管失败: {}", e.toString());
        }
        return conduits;
    }

    private static void applyManaModifierEvent(Object event) {
        try {
            Player player = IronsSpellApi.getCooldownEventPlayer(event);
            if (!(player instanceof ServerPlayer)) return;
            ConduitCast cast = CASTS.get(player.getUUID());
            if (cast == null || !IronsSpellApi.matchesManaEvent(event, cast.spellId())) return;
            if (cast.slot() != null && !IronsSpellApi.castingFrom(player, cast.slot())) return;
            IronsSpellApi.scaleManaCost(event, cast.modifier());
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("应用 Iron's Spells 导管魔力消耗修正失败", e);
        }
    }
}
