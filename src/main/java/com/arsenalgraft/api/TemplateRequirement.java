package com.arsenalgraft.api;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Extra item gate required before a survival player can install a template. */
public record TemplateRequirement(ResourceLocation itemId, int count) {
    private static final int MAX_COUNT = 99;

    public TemplateRequirement {
        if (count <= 0) {
            throw new IllegalArgumentException("Template requirement count must be positive");
        }
        count = Math.min(count, MAX_COUNT);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(itemId);
        buf.writeVarInt(count);
    }

    public static TemplateRequirement read(FriendlyByteBuf buf) {
        ResourceLocation itemId = buf.readResourceLocation();
        int count = buf.readVarInt();
        if (count <= 0 || count > MAX_COUNT) {
            throw new DecoderException("Invalid template requirement count: " + count);
        }
        return new TemplateRequirement(itemId, count);
    }

    public int encodedTextChars() {
        return itemId.toString().length();
    }
}
