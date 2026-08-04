package com.arsenalgraft.rift;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 镇守仪式的存档载体。
 *
 * <p>仪式运行时状态原先只活在一个静态 map 里,玩家登出或服务器重启就整份消失。
 * 在仪式还是命令驱动的演示时这无所谓,但它现在是要投入 graft 芯片的生存产线,
 * 而且 {@code extractionNodes} 里存着被抽空方块的原始状态——那份数据一丢,
 * RETURNING 就再也还不回地形,损伤变成永久的。
 *
 * <p>这里只负责"按玩家存一份 NBT",条目本身的字段编解码留在
 * {@link RiftRitualRuntime} 内部,因为 RuntimeEntry 是它的私有实现细节。
 */
public final class RiftRitualSavedData extends SavedData {
    private static final String FILE_ID = ArsenalGraft.MODID + "_rift_ritual";
    private static final String KEY_ENTRIES = "Entries";
    private static final String KEY_PLAYER = "Player";
    private static final String KEY_STATE = "State";

    private final Map<UUID, CompoundTag> entries = new LinkedHashMap<>();

    public static SavedData.Factory<RiftRitualSavedData> factory() {
        return new SavedData.Factory<>(RiftRitualSavedData::new, RiftRitualSavedData::load, null);
    }

    /**
     * 取存档实例。始终挂在主世界上:仪式条目按玩家索引,自身记录祭坛维度,
     * 因此不需要(也不应该)按维度分片存储。
     */
    public static RiftRitualSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), FILE_ID);
    }

    private static RiftRitualSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        RiftRitualSavedData data = new RiftRitualSavedData();
        ListTag list = tag.getList(KEY_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag element = list.getCompound(i);
            if (!element.hasUUID(KEY_PLAYER)) {
                continue;
            }
            data.entries.put(element.getUUID(KEY_PLAYER), element.getCompound(KEY_STATE));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        entries.forEach((playerId, state) -> {
            CompoundTag element = new CompoundTag();
            element.putUUID(KEY_PLAYER, playerId);
            element.put(KEY_STATE, state);
            list.add(element);
        });
        tag.put(KEY_ENTRIES, list);
        return tag;
    }

    public CompoundTag entry(UUID playerId) {
        return entries.get(playerId);
    }

    public void put(UUID playerId, CompoundTag state) {
        entries.put(playerId, state);
        setDirty();
    }

    public void remove(UUID playerId) {
        if (entries.remove(playerId) != null) {
            setDirty();
        }
    }
}
