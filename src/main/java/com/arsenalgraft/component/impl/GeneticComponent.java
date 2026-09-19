package com.arsenalgraft.component.impl;

import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.google.gson.JsonObject;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** 人形基因器官保存代谢债务与恢复窗口，动作历史不跨世界或重开延续。 */
public final class GeneticComponent extends BaseComponent {
    public static final String TYPE = "genetic";
    public enum Kind { MUSCLE, INERTIA, RECONSTRUCTION }

    private Kind kind = Kind.MUSCLE;
    private float damage = 36;
    private float debt;
    private int cooldown;
    private int injuryTicks;
    private boolean fatigued;

    @Override public String getComponentType() { return TYPE; }
    public Kind kind() { return kind; }
    public float damage() { return damage; }
    public float debt() { return debt; }
    public int cooldown() { return cooldown; }
    public int injuryTicks() { return injuryTicks; }
    public boolean fatigued() { return fatigued; }

    /** 推进在线恢复；停服、存入仓库和关闭器官不会跳过债务。 */
    public void advance(boolean resting, boolean fed) {
        if (cooldown > 0) cooldown--;
        if (injuryTicks > 0) injuryTicks--;
        if (fed) debt = Math.max(0, debt - (resting && injuryTicks == 0 ? 0.25f : 0.015f));
        if (fatigued && debt <= 35) fatigued = false;
    }

    public boolean ready(int food) { return food > 6 && !fatigued && cooldown == 0; }

    /** 只在真实动作兑现时记账；达到上限后必须先恢复。 */
    public void spend(float strain, int recovery) {
        debt = Math.min(100, debt + strain);
        cooldown = Math.max(cooldown, recovery);
        if (debt >= 100) fatigued = true;
    }

    public void injured(float fraction) {
        injuryTicks = 100;
        if (kind == Kind.RECONSTRUCTION) spend(Math.min(6, Math.max(0, fraction) * 20), 0);
    }

    public float healingFraction(int level) {
        return injuryTicks > 0 ? 0.003f + level * 0.001f : 0.02f + level * 0.005f;
    }

    @Override public void tick(Player player) {
        if (player instanceof ServerPlayer serverPlayer) GeneticRuntime.tick(serverPlayer, this);
    }

    @Override public void onDeactivate(Player player) {
        if (player instanceof ServerPlayer serverPlayer) GeneticRuntime.deactivate(serverPlayer, this);
    }

    @Override public void onUninstall(Player player) { onDeactivate(player); }

    @Override public void deserializeFromJson(JsonObject json) {
        kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(java.util.Locale.ROOT));
        damage = Math.max(0, json.get("damage").getAsFloat());
    }

    @Override protected void saveAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        tag.putString("Kind", kind.name());
        tag.putFloat("Damage", damage);
        tag.putFloat("Debt", debt);
        tag.putInt("Cooldown", cooldown);
        tag.putInt("InjuryTicks", injuryTicks);
        tag.putBoolean("Fatigued", fatigued);
    }

    @Override protected void loadAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        kind = Kind.valueOf(tag.getString("Kind"));
        damage = Math.max(0, tag.getFloat("Damage"));
        debt = Math.clamp(tag.getFloat("Debt"), 0, 100);
        cooldown = Math.max(0, tag.getInt("Cooldown"));
        injuryTicks = Math.max(0, tag.getInt("InjuryTicks"));
        fatigued = tag.getBoolean("Fatigued");
    }

    @Override public IModificationComponent copy() {
        GeneticComponent copy = new GeneticComponent();
        copy.active = active;
        copy.kind = kind;
        copy.damage = damage;
        return copy;
    }
}
