package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.gui.ModificationComponentScreen;
import com.arsenalgraft.client.gui.ModificationIcons;
import com.arsenalgraft.api.GraftTier;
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
        event.register(ArsenalGraft.EQUIPMENT_GRAFT_MENU.get(), com.arsenalgraft.client.gui.EquipmentGraftScreen::new);
    }

    /**
     * 把三级移植芯片的物品模型都换成随机帧模型。
     *
     * <p>共鸣/公理芯片的贴图是基础芯片那张 448 帧序列图的重着色版本,帧布局完全一致,
     * 所以能共用 {@link GraftItemModel} 的选帧逻辑。必须三级都套上——只套基础芯片会让
     * 品级越高的芯片看起来越平淡(高级的是死图、基础的会动),观感与品级正好相反。</p>
     */
    private static void modifyBakingResult(ModelEvent.ModifyBakingResult event) {
        MechanicalArmRenderCaches.clearAfterModelReload();
        ModificationIcons.invalidate();
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        for (GraftTier tier : GraftTier.values()) {
            ModelResourceLocation location = ModelResourceLocation.inventory(
                    ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, tier.itemName()));
            BakedModel original = models.get(location);
            if (original != null) {
                models.put(location, new GraftItemModel(original));
            }
        }
    }
}
