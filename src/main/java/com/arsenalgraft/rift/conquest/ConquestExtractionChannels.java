package com.arsenalgraft.rift.conquest;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static com.arsenalgraft.rift.conquest.ConquestSavedData.EXTRACT_LIMIT;
import static com.arsenalgraft.rift.conquest.ConquestSavedData.EXTRACT_WINDOW_QUOTA;
import static com.arsenalgraft.rift.conquest.ConquestSavedData.EXTRACT_WINDOW_TICKS;

/**
 * 玩家主动抽取通道的状态、窗口额度与 NBT 序列化。
 *
 * <p>每名玩家同一时刻只绑定一个未凝结且持有产权的世界，改绑前先结清旧世界未结算分段；
 * 窗口额度按全服模拟时钟切分，切换世界或读档都不会重置本窗已用额度。</p>
 */
final class ConquestExtractionChannels {
    private final ConquestSavedData data;
    private final Map<UUID, ResourceLocation> channels = new LinkedHashMap<>();
    private final Map<UUID, Pull> pulls = new LinkedHashMap<>();

    ConquestExtractionChannels(ConquestSavedData data) {
        this.data = data;
    }

    private static final class Pull {
        private long window;
        private long used;
        private long delivered;
        private String refusal = "";
        private String detail = "";

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Window", window);
            tag.putLong("Used", used);
            tag.putLong("Delivered", delivered);
            tag.putString("Refusal", refusal);
            tag.putString("Detail", detail);
            return tag;
        }

        static Pull load(CompoundTag tag) {
            Pull pull = new Pull();
            pull.window = tag.getLong("Window");
            pull.used = tag.getLong("Used");
            pull.delivered = tag.getLong("Delivered");
            pull.refusal = tag.getString("Refusal");
            pull.detail = tag.getString("Detail");
            return pull;
        }
    }

    ResourceLocation channel(UUID owner) { return channels.get(owner); }

    ConquestSavedData.Channel channelState(UUID owner) {
        ResourceLocation world = channels.get(owner);
        Pull pull = pulls.get(owner);
        if (pull == null || pull.window != data.clock() / EXTRACT_WINDOW_TICKS) {
            return new ConquestSavedData.Channel(world, 0L, pull == null ? 0L : pull.delivered,
                    pull == null ? "" : pull.refusal, pull == null ? "" : pull.detail);
        }
        return new ConquestSavedData.Channel(world, pull.used, pull.delivered, pull.refusal, pull.detail);
    }

    boolean bindChannel(UUID owner, ResourceLocation world) {
        if (owner == null || world == null) return false;
        DimensionConquest target = data.known(world);
        if (target == null || target.condensed() || target.heldUnits(owner) <= 0) return false;
        ResourceLocation previous = channels.get(owner);
        if (world.equals(previous)) {
            data.setDirty();
            return true;
        }
        DimensionConquest old = previous == null ? null : data.known(previous);
        if (old != null) data.settle(old);
        data.settle(target);
        channels.put(owner, world);
        data.setDirty();
        return true;
    }

    long pull(ResourceLocation world, UUID owner, ResourceLocation resource, long amount) {
        if (owner == null || world == null || resource == null) return 0L;
        Pull state = pulls.computeIfAbsent(owner, ignored -> new Pull());
        state.refusal = "";
        state.detail = "";
        if (amount <= 0L || amount > EXTRACT_LIMIT) {
            return refuse(state, "over_limit", "单次上限 " + EXTRACT_LIMIT + " 份");
        }
        if (!world.equals(channels.get(owner))) return refuse(state, "unbound", "抽取通道未绑定这个世界");
        DimensionConquest dimension = data.known(world);
        if (dimension == null) return refuse(state, "unbound", "这个世界没有登记储量");
        if (dimension.condensed()) return refuse(state, "condensed", "世界已凝结，不再产出");
        if (dimension.heldUnits(owner) <= 0) return refuse(state, "share", "已不再持有这个世界的产权");
        ConquestCatalog.Source match = null;
        for (ConquestCatalog.Source source : dimension.sources()) {
            if (source.resource().equals(resource)) {
                match = source;
                break;
            }
        }
        if (match == null) return refuse(state, "unknown", "该世界不产出这份材料");
        data.settle(dimension);
        long window = data.clock() / EXTRACT_WINDOW_TICKS;
        if (state.window != window) {
            state.window = window;
            state.used = 0L;
        }
        if (state.used + amount > EXTRACT_WINDOW_QUOTA) {
            return refuse(state, "quota", "本窗额度 " + EXTRACT_WINDOW_QUOTA + " 份已用 " + state.used + " 份");
        }
        String site = "channel:" + world + ":" + owner + ":" + window + ":" + state.used;
        long granted = data.extract(world, owner, resource, site, amount);
        if (granted <= 0L) {
            boolean depleted = dimension.reserve().ensure(match.category()).remaining() <= 0L;
            return refuse(state, depleted ? "empty" : "site",
                    depleted ? "这个世界该池已抽空" : "本次请求已被结算");
        }
        dimension.noteChannelSite(site + ":" + match.category().name());
        state.used = Math.addExact(state.used, granted);
        state.delivered = granted;
        data.setDirty();
        return granted;
    }

    private long refuse(Pull state, String reason, String detail) {
        state.refusal = reason;
        state.detail = detail;
        data.setDirty();
        return 0L;
    }

    void save(CompoundTag tag) {
        ListTag channelTags = new ListTag();
        channels.forEach((owner, world) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            entry.putString("World", world.toString());
            channelTags.add(entry);
        });
        tag.put("ExtractChannels", channelTags);
        ListTag pullTags = new ListTag();
        pulls.forEach((owner, pull) -> {
            CompoundTag entry = pull.save();
            entry.putUUID("Owner", owner);
            pullTags.add(entry);
        });
        tag.put("ExtractPulls", pullTags);
    }

    void load(CompoundTag tag) {
        for (Tag value : tag.getList("ExtractChannels", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            channels.put(entry.getUUID("Owner"), ResourceLocation.parse(entry.getString("World")));
        }
        for (Tag value : tag.getList("ExtractPulls", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            pulls.put(entry.getUUID("Owner"), Pull.load(entry));
        }
    }
}
