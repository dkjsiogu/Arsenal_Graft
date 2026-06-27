package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.component.impl.HexCoreComponent;
import com.arsenalgraft.integration.spell.SpellBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ArsNouveauAutoShot {
    private static final boolean ENABLED = Boolean.getBoolean("arsenalgraft.arsNouveauAutoShot");
    private static final String QUICK_PLAY_WORLD = System.getProperty("arsenalgraft.quickPlaySingleplayer", "");
    private static final ResourceLocation CURRENT =
            ResourceLocation.fromNamespaceAndPath("ars_nouveau", "current");
    private static final ResourceLocation PROJECTILE =
            ResourceLocation.fromNamespaceAndPath("ars_nouveau", "glyph_projectile");
    private static final ResourceLocation LIGHT =
            ResourceLocation.fromNamespaceAndPath("ars_nouveau", "glyph_light");

    private static int menuTicks = 0;
    private static int ticks = -1;
    private static boolean done = false;
    private static boolean worldOpenRequested = false;
    private static boolean optionCaptured = false;
    private static TutorialSteps originalTutorialStep = TutorialSteps.MOVEMENT;
    private static CompletableFuture<Boolean> validationFuture = null;
    private static int validationStartTick = -1;

    private ArsNouveauAutoShot() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            if (optionCaptured) {
                finish(mc);
            }
            confirmExperimentalPrompt(mc);
            requestWorldOpen(mc);
            return;
        }
        try {
            captureOptions(mc);
            ticks++;
            if (ticks == 20 && validationFuture == null) {
                validationStartTick = ticks;
                validationFuture = startServerCastValidation(mc);
            }
            if (validationFuture != null) {
                if (validationFuture.isDone()) {
                    boolean success = validationFuture.join();
                    if (!success) {
                        throw new IllegalStateException("[arsNouveauAutoShot] real Ars Nouveau cast returned false");
                    }
                    ArsenalGraft.LOGGER.info("[arsNouveauAutoShot] real Ars Nouveau spell bridge cast succeeded");
                    finish(mc);
                    return;
                }
            }
            if (validationStartTick >= 0 && ticks - validationStartTick > 100) {
                throw new IllegalStateException("[arsNouveauAutoShot] timed out");
            }
        } catch (RuntimeException e) {
            ArsenalGraft.LOGGER.error("[arsNouveauAutoShot] validation failed", e);
            finish(mc);
        }
    }

    private static void requestWorldOpen(Minecraft mc) {
        if (worldOpenRequested || QUICK_PLAY_WORLD.isBlank() || !mc.isGameLoadFinished()) {
            return;
        }
        menuTicks++;
        if (menuTicks < 20 || mc.getOverlay() != null) {
            return;
        }
        if (!mc.getLevelSource().levelExists(QUICK_PLAY_WORLD)) {
            throw new IllegalStateException("[arsNouveauAutoShot] world '" + QUICK_PLAY_WORLD + "' does not exist");
        }
        worldOpenRequested = true;
        ArsenalGraft.LOGGER.info("[arsNouveauAutoShot] opening world '{}'", QUICK_PLAY_WORLD);
        mc.createWorldOpenFlows().openWorld(QUICK_PLAY_WORLD, () -> mc.setScreen(new TitleScreen()));
    }

    private static void confirmExperimentalPrompt(Minecraft mc) {
        if (!worldOpenRequested || mc.screen == null) {
            return;
        }
        for (GuiEventListener child : mc.screen.children()) {
            if (child instanceof Button button && isExperimentalConfirmButton(button)) {
                ArsenalGraft.LOGGER.info("[arsNouveauAutoShot] confirming experimental world prompt");
                button.onPress();
                return;
            }
        }
    }

    private static boolean isExperimentalConfirmButton(Button button) {
        String message = button.getMessage().getString();
        return message.contains("I know what") || message.contains("知道");
    }

    private static CompletableFuture<Boolean> startServerCastValidation(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            throw new IllegalStateException("[arsNouveauAutoShot] singleplayer server is not available");
        }
        UUID playerId = mc.player.getUUID();
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        server.execute(() -> {
            try {
                result.complete(runServerCastValidation(server, playerId));
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    private static boolean runServerCastValidation(MinecraftServer server, UUID playerId) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            throw new IllegalStateException("[arsNouveauAutoShot] server player is not available");
        }
        ItemStack spellBook = createSpellBook(PROJECTILE, LIGHT);
        if (spellBook.isEmpty()) {
            throw new IllegalStateException("[arsNouveauAutoShot] failed to create real Ars Nouveau spellbook");
        }
        GameType originalMode = player.gameMode.getGameModeForPlayer();
        int selectedSlot = player.getInventory().selected;
        ItemStack originalSelected = player.getInventory().items.get(selectedSlot).copy();
        try {
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().items.set(selectedSlot, spellBook.copy());
            HexCoreComponent conduit = HexCoreComponent.createArcaneHand();
            boolean focus = SpellBridge.isSpellFocus(spellBook);
            boolean ready = focus && SpellBridge.canCastSpell(player, CURRENT, conduit);
            ArsenalGraft.LOGGER.info("[arsNouveauAutoShot] focus={}, canCastCurrent={}, creative={}, item='{}'",
                    focus, ready, player.isCreative(), spellBook.getHoverName().getString());
            if (!ready) {
                return false;
            }
            return SpellBridge.castSpell(player, spellBook, CURRENT, conduit);
        } finally {
            player.getInventory().items.set(selectedSlot, originalSelected);
            player.getInventory().setChanged();
            player.setGameMode(originalMode);
        }
    }

    private static ItemStack createSpellBook(ResourceLocation... glyphIds) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("ars_nouveau", "novice_spell_book"));
        if (item == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        Object caster = readCaster(stack);
        Object spell = createSpell(glyphIds);
        if (caster == null || spell == null) {
            return ItemStack.EMPTY;
        }
        try {
            Class<?> casterClass = Class.forName("com.hollingsworth.arsnouveau.api.spell.AbstractCaster");
            Method setSpell = casterClass.getMethod("setSpell",
                    Class.forName("com.hollingsworth.arsnouveau.api.spell.Spell"));
            Method saveToStack = casterClass.getMethod("saveToStack", ItemStack.class);
            Object updated = setSpell.invoke(caster, spell);
            saveToStack.invoke(updated, stack);
            ArsenalGraft.LOGGER.info("[arsNouveauAutoShot] seeded Ars spellbook with glyphs {}", List.of(glyphIds));
            return stack;
        } catch (ReflectiveOperationException e) {
            ArsenalGraft.LOGGER.warn("[arsNouveauAutoShot] failed to write Ars spellbook: {}", e.getMessage());
            return ItemStack.EMPTY;
        }
    }

    @Nullable
    private static Object readCaster(ItemStack stack) {
        try {
            Class<?> registryClass = Class.forName("com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry");
            Method from = registryClass.getMethod("from", ItemStack.class);
            return from.invoke(null, stack);
        } catch (ReflectiveOperationException e) {
            ArsenalGraft.LOGGER.warn("[arsNouveauAutoShot] failed to read Ars caster: {}", e.getMessage());
            return null;
        }
    }

    @Nullable
    private static Object createSpell(ResourceLocation... glyphIds) {
        try {
            Class<?> spellClass = Class.forName("com.hollingsworth.arsnouveau.api.spell.Spell");
            List<Object> glyphs = resolveGlyphs(glyphIds);
            return spellClass.getConstructor(List.class).newInstance(glyphs);
        } catch (ReflectiveOperationException e) {
            ArsenalGraft.LOGGER.warn("[arsNouveauAutoShot] failed to create Ars spell: {}", e.getMessage());
            return null;
        }
    }

    private static List<Object> resolveGlyphs(ResourceLocation... glyphIds) {
        try {
            Class<?> registryClass = Class.forName("com.hollingsworth.arsnouveau.api.registry.GlyphRegistry");
            Method getSpellPart = registryClass.getMethod("getSpellPart", ResourceLocation.class);
            List<Object> glyphs = new java.util.ArrayList<>();
            for (ResourceLocation id : glyphIds) {
                Object glyph = getSpellPart.invoke(null, id);
                if (glyph == null) {
                    throw new IllegalStateException("[arsNouveauAutoShot] missing glyph " + id);
                }
                glyphs.add(glyph);
            }
            return glyphs;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("[arsNouveauAutoShot] glyph registry unavailable", e);
        }
    }

    private static void captureOptions(Minecraft mc) {
        if (optionCaptured || mc.player == null) {
            return;
        }
        originalTutorialStep = mc.options.tutorialStep;
        optionCaptured = true;
        mc.options.tutorialStep = TutorialSteps.NONE;
        mc.getTutorial().setStep(TutorialSteps.NONE);
    }

    private static void finish(Minecraft mc) {
        done = true;
        validationFuture = null;
        validationStartTick = -1;
        if (optionCaptured) {
            mc.options.tutorialStep = originalTutorialStep;
            mc.getTutorial().setStep(originalTutorialStep);
        }
        mc.execute(mc::stop);
    }
}
