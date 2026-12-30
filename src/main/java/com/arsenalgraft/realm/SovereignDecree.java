package com.arsenalgraft.realm;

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
     * 法令与群系创世统一权限矩阵（多人绝对安全）：
     * <ul>
     *   <li>{@link RealmRecord.Kind#HOME}：仅所有者或授权建设者可调，未获授权的访客绝不回落至单人/产权分支；</li>
     *   <li>{@link RealmRecord.Kind#MANIFESTATION}：仅建设者可调，且需创造模式或本维已达 S1+；</li>
     *   <li>原生维度（{@code record == null}）：仅允许单人存档或唯一产权人，且需本维已达 S1+。</li>
     * </ul>
     */
    public static boolean canIssue(boolean isHomeOwnerOrBuilder, boolean isSingleplayer,
                                   boolean isSoleOwner, int dimensionStage) {
        if (isHomeOwnerOrBuilder) {
            return true;
        }
        return (isSingleplayer || isSoleOwner) && dimensionStage >= 1;
    }

    public static boolean canIssueInDimension(boolean alive, boolean spectator, boolean creative,
                                              @Nullable RealmRecord.Kind realmKind, boolean mayBuildRealm,
                                              boolean isSingleplayer, boolean isSoleOwner, int dimensionStage) {
        if (!alive || spectator) {
            return false;
        }
        if (realmKind == RealmRecord.Kind.HOME) {
            return mayBuildRealm;
        }
        if (realmKind == RealmRecord.Kind.MANIFESTATION) {
            return mayBuildRealm && (creative || dimensionStage >= 1);
        }
        return canIssue(false, isSingleplayer, isSoleOwner, dimensionStage);
    }
}
