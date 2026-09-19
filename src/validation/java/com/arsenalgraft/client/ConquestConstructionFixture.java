package com.arsenalgraft.client;

import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.CoreBuilder;
import net.minecraft.server.level.ServerPlayer;

/** 固定场地的受控施工夹具；持续按住的真实玩家入口由侵占及自然生存场景验证。 */
final class ConquestConstructionFixture {
    private ConquestConstructionFixture() {}

    static void build(ServerPlayer player) {
        var core = ConquestRuntime.core(player);
        CoreBuilder.restart(core);
        core.approveDestruction();
        core.begin();
        ConquestSavedData.get(player.server).setDirty();
        ConquestRuntime.sync(player);
    }
}
