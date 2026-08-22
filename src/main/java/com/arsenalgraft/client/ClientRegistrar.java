package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ModificationComponentScreen;
import com.arsenalgraft.client.gui.ModificationIcons;
import com.arsenalgraft.client.gui.SkillIcons;
import com.arsenalgraft.client.model.GraftItemModel;
import com.arsenalgraft.client.renderer.MechanicalArmRenderCaches;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.Map;

/** 客户端专用注册。 */
public final class ClientRegistrar {

    private ClientRegistrar() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ClientRegistrar::registerScreens);
        modEventBus.addListener(ClientRegistrar::modifyBakingResult);
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ArsenalGraft.MODIFICATION_COMPONENT_MENU.get(), ModificationComponentScreen::new);
    }

    /** 替换 graft 物品模型为随机帧模型 */
    private static void modifyBakingResult(ModelEvent.ModifyBakingResult event) {
        MechanicalArmRenderCaches.clearAfterModelReload();
        ModificationIcons.invalidate();
        SkillIcons.invalidate();
        ModelResourceLocation graftLocation = ModelResourceLocation.inventory(
                ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "graft"));
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        BakedModel original = models.get(graftLocation);
        if (original != null) {
            models.put(graftLocation, new GraftItemModel(original));
        }
    }
}
