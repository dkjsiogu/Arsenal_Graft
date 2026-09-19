package com.arsenalgraft.component.impl;

import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import com.google.gson.JsonObject;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** 原生术式把恢复期保存在原改造实例中，本体与法身共用它。 */
public final class ArcaneArtComponent extends BaseComponent {
    public static final String TYPE = "arcane_art";
    public enum Kind {
        CATACLYSM("spell.arsenalgraft.cataclysm"),
        GRAVITY("spell.arsenalgraft.gravity"),
        INCARNATION("spell.arsenalgraft.incarnation");
        private final String translation;
        Kind(String translation) { this.translation = translation; }
        public String translationKey() { return translation; }
    }

    private Kind kind = Kind.CATACLYSM;
    private float damage = 72;
    private float mana = 70;
    private int recovery = 80;
    private int cooldown;

    @Override public String getComponentType() { return TYPE; }
    public Kind kind() { return kind; }
    public float damage() { return damage; }
    public float mana() { return mana; }
    public int recovery() { return recovery; }
    public int cooldown() { return cooldown; }
    public void syncCooldown(int ticks) { cooldown = Math.max(0, ticks); }
    public boolean ready() { return isActive() && cooldown == 0; }
    public void spend(int ticks) { cooldown = Math.max(cooldown, ticks); }

    @Override public void tick(Player player) {
        if (cooldown > 0) cooldown--;
    }

    @Override public void onDeactivate(Player player) {
        if (player instanceof ServerPlayer owner) {
            var entry = ArcaneArts.installed(owner, this);
            if (entry != null) ArcaneRuntime.clearSource(owner.getUUID(), entry.modification().getSlotId());
        }
    }

    @Override public void onUninstall(Player player) { onDeactivate(player); }

    @Override public void deserializeFromJson(JsonObject json) {
        kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(java.util.Locale.ROOT));
        damage = Math.max(0, json.get("damage").getAsFloat());
        mana = Math.max(0, json.get("mana").getAsFloat());
        recovery = Math.max(1, json.get("recovery").getAsInt());
    }

    @Override protected void saveAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        tag.putString("Kind", kind.name());
        tag.putFloat("Damage", damage);
        tag.putFloat("Mana", mana);
        tag.putInt("Recovery", recovery);
        tag.putInt("Cooldown", cooldown);
    }

    @Override protected void loadAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        kind = Kind.valueOf(tag.getString("Kind"));
        damage = Math.max(0, tag.getFloat("Damage"));
        mana = Math.max(0, tag.getFloat("Mana"));
        recovery = Math.max(1, tag.getInt("Recovery"));
        cooldown = Math.max(0, tag.getInt("Cooldown"));
    }

    @Override public IModificationComponent copy() {
        ArcaneArtComponent copy = new ArcaneArtComponent();
        copy.active = active; copy.kind = kind; copy.damage = damage;
        copy.mana = mana; copy.recovery = recovery;
        return copy;
    }
}
