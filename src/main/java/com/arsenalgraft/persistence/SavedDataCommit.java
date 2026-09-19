package com.arsenalgraft.persistence;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

/** 关键账本提交等待旧异步快照写完，强制落盘后才允许产生游戏收益。 */
public final class SavedDataCommit {
    private SavedDataCommit() {}

    public static void flush(MinecraftServer server, String name, SavedData data) {
        if (!server.isSameThread()) throw new IllegalStateException("账本提交只能在服务器线程执行");
        IOUtilities.waitUntilIOWorkerComplete();
        var target = server.getWorldPath(LevelResource.ROOT).resolve("data/" + name + ".dat");
        CompoundTag root = new CompoundTag();
        root.put("data", data.save(new CompoundTag(), server.registryAccess()));
        NbtUtils.addCurrentDataVersion(root);
        try {
            Files.createDirectories(target.getParent());
            IOUtilities.writeNbtCompressed(root, target);
            data.setDirty(false);
        } catch (IOException failure) {
            data.setDirty();
            throw new UncheckedIOException("账本提交失败: " + name, failure);
        }
    }
}
