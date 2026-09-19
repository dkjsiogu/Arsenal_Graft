package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * 统一友方判定：误伤不能变成夺权。
 *
 * <p>覆盖三处关系，任一成立即为友方：同一计分板队伍、共同镇守同一个来源世界、
 * 私人世界的访问关系。队伍身份不能只看服务器 {@code pvp} 开关或某一个临时列表。</p>
 *
 * <p>服务器 {@code pvp} 开关只控制战斗许可，不参与友方判定，也不自动代表同意经济夺权。</p>
 */
public final class ConquestRelations {
    private ConquestRelations() {}

    /** 同一计分板队伍。 */
    public static boolean sameTeam(MinecraftServer server, UUID a, UUID b) {
        ServerPlayer pa = server.getPlayerList().getPlayer(a);
        ServerPlayer pb = server.getPlayerList().getPlayer(b);
        if (pa == null || pb == null) return false;
        var team = pa.getTeam();
        return team != null && team == pb.getTeam();
    }

    /** 共同镇守：两人在同一来源世界都持有产权。 */
    public static boolean coGuard(MinecraftServer server, UUID a, UUID b) {
        for (DimensionConquest dimension : ConquestSavedData.get(server).dimensions()) {
            if (dimension.heldUnits(a) > 0 && dimension.heldUnits(b) > 0) return true;
        }
        return false;
    }

    /** 世界权限：一方拥有／可建设的私人世界，另一方有权访问。 */
    public static boolean sharesRealmAccess(MinecraftServer server, UUID a, UUID b) {
        for (RealmRecord record : RealmSavedData.get(server).worlds()) {
            if (record.mayVisit(a) && record.mayBuild(b)) return true;
            if (record.mayVisit(b) && record.mayBuild(a)) return true;
        }
        return false;
    }

    /** 任一关系成立即为友方；自己永远算友方。 */
    public static boolean friendly(MinecraftServer server, UUID a, UUID b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        return sameTeam(server, a, b) || coGuard(server, a, b) || sharesRealmAccess(server, a, b);
    }
}
