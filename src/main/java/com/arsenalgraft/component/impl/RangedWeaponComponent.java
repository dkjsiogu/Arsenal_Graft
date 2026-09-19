package com.arsenalgraft.component.impl;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.google.gson.JsonObject;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** 真实远程兵器的配置与收束、锁定、冷却状态，随改造实例保存。 */
public final class RangedWeaponComponent extends BaseComponent {
    public static final String TYPE = "ranged_weapon";
    public enum Kind { LASER, MISSILE }
    public enum State { IDLE, CHARGING, FIRING, COOLDOWN, POWER, AMMO, OVERHEATED, TARGET }

    private Kind kind = Kind.LASER;
    private int chargeTicks = 12;
    private int intervalTicks = 4;
    private double range = 40;
    private float damage = 26;
    private double powerCost = 2;
    private double heatPerShot = 6;
    private int charge;
    private int cooldown;
    private int lockedTarget = -1;
    private boolean overheated;
    private State state = State.IDLE;

    @Override public String getComponentType() { return TYPE; }
    public Kind kind() { return kind; }
    public State state() { return state; }
    public int charge() { return charge; }
    public int chargeTicks() { return chargeTicks; }
    public int cooldown() { return cooldown; }
    public double range() { return range; }
    public float damage() { return damage; }
    public double powerCost() { return powerCost; }
    public double heatPerShot() { return heatPerShot; }
    public BodySignal resource() { return kind == Kind.LASER ? BodySignal.CAPACITOR_CHARGE : BodySignal.STEAM_CHARGE; }
    public int ammunition() { return kind == Kind.MISSILE ? 3 : 0; }

    /** 根据本 tick 的真实输入与余额推进一次；返回本轮是否允许付款发射。 */
    public boolean advance(boolean held, int target, double power, int ammo, double heat) {
        if (cooldown > 0) cooldown--;
        if (heat >= 80) overheated = true;
        if (heat <= 45) overheated = false;
        if (overheated) return stop(State.OVERHEATED);
        if (!held) return stop(State.IDLE);
        if (kind == Kind.MISSILE && target < 0) return stop(State.TARGET);
        if (kind == Kind.MISSILE && target != lockedTarget) {
            charge = 0;
            lockedTarget = target;
        }
        if (power < powerCost) return stop(State.POWER);
        if (ammo < ammunition()) return stop(State.AMMO);
        if (cooldown > 0) {
            state = kind == Kind.LASER && charge >= chargeTicks ? State.FIRING : State.COOLDOWN;
            return false;
        }
        if (charge < chargeTicks) charge++;
        if (charge < chargeTicks) {
            state = State.CHARGING;
            return false;
        }
        state = State.FIRING;
        cooldown = intervalTicks;
        if (kind == Kind.MISSILE) charge = 0;
        return true;
    }

    private boolean stop(State next) {
        state = next;
        charge = 0;
        lockedTarget = -1;
        return false;
    }

    @Override public void tick(Player player) {
        if (player instanceof ServerPlayer serverPlayer) RangedWeaponRuntime.tick(serverPlayer, this);
    }

    @Override public void onDeactivate(Player player) {
        stop(State.IDLE);
        if (player instanceof ServerPlayer serverPlayer) RangedWeaponRuntime.syncIdle(serverPlayer, this);
    }

    @Override public void onUninstall(Player player) { onDeactivate(player); }

    @Override public void deserializeFromJson(JsonObject json) {
        kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(java.util.Locale.ROOT));
        chargeTicks = Math.max(1, json.get("chargeTicks").getAsInt());
        intervalTicks = Math.max(2, json.get("intervalTicks").getAsInt());
        range = Math.clamp(json.get("range").getAsDouble(), 4, 64);
        damage = Math.max(0, json.get("damage").getAsFloat());
        powerCost = Math.max(0.1, json.get("powerCost").getAsDouble());
        heatPerShot = Math.max(0, json.get("heat").getAsDouble());
    }

    @Override protected void saveAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        tag.putString("Kind", kind.name());
        tag.putInt("ChargeTicks", chargeTicks);
        tag.putInt("IntervalTicks", intervalTicks);
        tag.putDouble("Range", range);
        tag.putFloat("Damage", damage);
        tag.putDouble("PowerCost", powerCost);
        tag.putDouble("Heat", heatPerShot);
        tag.putInt("Cooldown", cooldown);
        tag.putBoolean("Overheated", overheated);
    }

    @Override protected void loadAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        kind = Kind.valueOf(tag.getString("Kind"));
        chargeTicks = Math.max(1, tag.getInt("ChargeTicks"));
        intervalTicks = Math.max(2, tag.getInt("IntervalTicks"));
        range = Math.clamp(tag.getDouble("Range"), 4, 64);
        damage = Math.max(0, tag.getFloat("Damage"));
        powerCost = Math.max(0.1, tag.getDouble("PowerCost"));
        heatPerShot = Math.max(0, tag.getDouble("Heat"));
        cooldown = Math.max(0, tag.getInt("Cooldown"));
        overheated = tag.getBoolean("Overheated");
        stop(State.IDLE);
    }

    @Override public IModificationComponent copy() {
        RangedWeaponComponent result = new RangedWeaponComponent();
        result.active = active;
        result.kind = kind;
        result.chargeTicks = chargeTicks;
        result.intervalTicks = intervalTicks;
        result.range = range;
        result.damage = damage;
        result.powerCost = powerCost;
        result.heatPerShot = heatPerShot;
        return result;
    }
}
