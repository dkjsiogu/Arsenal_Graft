package com.arsenalgraft.realm;

import com.arsenalgraft.body.WillSovereignty;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * 维度主权法令数据模型（持久化于 ConquestSavedData，绝不篡改原版持久化 GameRules）。
 */
public final class SovereignDecree {

    public enum SkyMode {
        NATURAL,
        ETERNAL_DAY,
        ETERNAL_NIGHT,
        CLEAR,
        STORM;

        public String translationKey() {
            return switch (this) {
                case NATURAL -> "gui.arsenalgraft.decree.sky.natural";
                case ETERNAL_DAY -> "gui.arsenalgraft.decree.sky.day";
                case ETERNAL_NIGHT -> "gui.arsenalgraft.decree.sky.night";
                case CLEAR -> "gui.arsenalgraft.decree.sky.clear";
                case STORM -> "gui.arsenalgraft.decree.sky.storm";
            };
        }

        @Nonnull
        public static SkyMode parse(@Nullable String raw) {
            if (raw != null) {
                for (SkyMode mode : values()) {
                    if (mode.name().equalsIgnoreCase(raw)) return mode;
                }
            }
            return NATURAL;
        }
    }

    public enum GravityMode {
        NORMAL,
        LOW_GRAVITY,
        STRIDER;

        public String translationKey() {
            return switch (this) {
                case NORMAL -> "gui.arsenalgraft.decree.gravity.normal";
                case LOW_GRAVITY -> "gui.arsenalgraft.decree.gravity.low";
                case STRIDER -> "gui.arsenalgraft.decree.gravity.strider";
            };
        }

        @Nonnull
        public static GravityMode parse(@Nullable String raw) {
            if (raw != null) {
                for (GravityMode mode : values()) {
                    if (mode.name().equalsIgnoreCase(raw)) return mode;
                }
            }
            return NORMAL;
        }
    }

    public record Decree(SkyMode sky, GravityMode gravity, boolean sanctuary) {
        public static final Decree DEFAULT = new Decree(SkyMode.NATURAL, GravityMode.NORMAL, false);

        public Decree {
            if (sky == null) sky = SkyMode.NATURAL;
            if (gravity == null) gravity = GravityMode.NORMAL;
        }

        public boolean isDefault() {
            return sky == SkyMode.NATURAL && gravity == GravityMode.NORMAL && !sanctuary;
        }

        public CompoundTag save(ResourceLocation dimension) {
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", dimension.toString());
            tag.putString("Sky", sky.name());
            tag.putString("Gravity", gravity.name());
            tag.putBoolean("Sanctuary", sanctuary);
            return tag;
        }

        public static Decree load(CompoundTag tag) {
            return new Decree(
                    SkyMode.parse(tag.getString("Sky")),
                    GravityMode.parse(tag.getString("Gravity")),
                    tag.getBoolean("Sanctuary"));
        }
    }

    private SovereignDecree() {}

    /**
     * 法令权限边界（多人绝对安全）：
     * <ul>
     *   <li>自有 HOME 维度：所有者或授权建设者始终可调；</li>
     *   <li>原生维度：仅允许单人存档或唯一产权人（soleOwner），且需 S1+ 或意志主权 III 阶+。</li>
     * </ul>
     */
    public static boolean canIssue(boolean isHomeOwnerOrBuilder, boolean isSingleplayer,
                                   boolean isSoleOwner, int dimensionStage,
                                   WillSovereignty.WillTier willTier) {
        if (isHomeOwnerOrBuilder) {
            return true;
        }
        boolean ownerAllowed = isSingleplayer || isSoleOwner;
        boolean progressionAllowed = dimensionStage >= 1
                || (willTier != null && willTier.rank() >= WillSovereignty.WillTier.TIER_3.rank());
        return ownerAllowed && progressionAllowed;
    }
}
