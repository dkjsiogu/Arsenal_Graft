package com.arsenalgraft.api;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Extra item gate required before a survival player can install a template. */
public record TemplateRequirement(ResourceLocation itemId, long count) {

    public TemplateRequirement {
        if (count <= 0) {
            throw new IllegalArgumentException("Template requirement count must be positive");
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(itemId);
        buf.writeVarLong(count);
    }

    public static TemplateRequirement read(FriendlyByteBuf buf) {
        ResourceLocation itemId = buf.readResourceLocation();
        long count = buf.readVarLong();
        if (count <= 0) {
            throw new DecoderException("Invalid template requirement count: " + count);
        }
        return new TemplateRequirement(itemId, count);
    }

    public int encodedTextChars() {
        return itemId.toString().length();
    }
}
