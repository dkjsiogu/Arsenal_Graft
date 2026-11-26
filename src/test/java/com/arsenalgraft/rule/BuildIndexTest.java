package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 构筑计数层。这是让"装了什么"本身成为数值来源的地基——
 * 主干共振、鱼缸式反堆叠、玫瑰肌肉式自指计数全部从这里取数。
 */
class BuildIndexTest {

    @Test
    void emptyBuildCountsNothing() {
        BuildIndex index = BuildIndex.EMPTY;

        assertEquals(0, index.organsWired(BodySignal.STORED_IMPACT));
        assertEquals(0, index.distinctSignals());
        assertEquals(0, index.organCount());
        assertEquals(0, index.organsWithTag("kinetic"));
    }

    @Test
    void listeningAndOutputtingAreCountedSeparately() {
        BuildIndex index = new BuildIndex(List.of(
                profile(List.of(BodySignal.STORED_IMPACT), List.of()),
                profile(List.of(), List.of(BodySignal.STORED_IMPACT)),
                profile(List.of(BodySignal.STORED_IMPACT), List.of())
        ), List.of());

        assertEquals(2, index.organsListening(BodySignal.STORED_IMPACT));
        assertEquals(1, index.organsOutputting(BodySignal.STORED_IMPACT));
    }

    @Test
    void wiredCountsAnOrganOnceEvenIfItBothListensAndOutputs() {
        // 主干宽度问的是"有几个器官挂在这条线上",既听又发的器官是一个器官,不是两个。
        BuildIndex index = new BuildIndex(List.of(
                profile(List.of(BodySignal.HEAT), List.of(BodySignal.HEAT))
        ), List.of());

        assertEquals(1, index.organsWired(BodySignal.HEAT));
        assertEquals(1, index.organsListening(BodySignal.HEAT));
        assertEquals(1, index.organsOutputting(BodySignal.HEAT));
    }

    @Test
    void duplicateSignalDeclarationsInOneProfileCountOnce() {
        // 同一个 profile 里重复声明同一条信号不该把自己数成两个器官。
        BuildIndex index = new BuildIndex(List.of(
                profile(List.of(BodySignal.HEAT, BodySignal.HEAT), List.of())
        ), List.of());

        assertEquals(1, index.organsListening(BodySignal.HEAT));
        assertEquals(1, index.organsWired(BodySignal.HEAT));
    }

    @Test
    void distinctSignalsIsTheAntiStackDenominator() {
        // 专精构筑:很多器官,只有两条信号 → 分母小 → 鱼缸乘区大。
        BuildIndex focused = new BuildIndex(List.of(
                profile(List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT)),
                profile(List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT)),
                profile(List.of(BodySignal.HEAT), List.of(BodySignal.STORED_IMPACT))
        ), List.of());

        // 全能构筑:器官一样多,但信号摊开 → 分母大 → 乘区小。
        BuildIndex scattered = new BuildIndex(List.of(
                profile(List.of(BodySignal.STORED_IMPACT), List.of(BodySignal.HEAT)),
                profile(List.of(BodySignal.BLOOD_RESERVE), List.of(BodySignal.REJECTION)),
                profile(List.of(BodySignal.PHASE_CHARGE), List.of(BodySignal.ARCANE_PRESSURE))
        ), List.of());

        assertEquals(2, focused.distinctSignals());
        assertEquals(6, scattered.distinctSignals());
        assertEquals(focused.organCount(), scattered.organCount());
    }

    @Test
    void tagsCountPerInstallNotPerDistinctTag() {
        // 玫瑰肌肉式自指计数的前提:重复标签必须数成多个,否则退化成布尔判断。
        BuildIndex index = new BuildIndex(List.of(), List.of("rose", "rose", "rose", "kinetic"));

        assertEquals(3, index.organsWithTag("rose"));
        assertEquals(1, index.organsWithTag("kinetic"));
        assertEquals(0, index.organsWithTag("arcane"));
    }

    @Test
    void tagLookupIsCaseInsensitive() {
        BuildIndex index = new BuildIndex(List.of(), List.of("Rose", " KINETIC "));

        assertEquals(1, index.organsWithTag("rose"));
        assertEquals(1, index.organsWithTag("Kinetic"));
    }

    @Test
    void amplifierEntriesCarryInstalledLevelsIntoSolver() {
        ModificationBodyProfile amp = new ModificationBodyProfile(
                BodyRoute.MECHANICAL, BodyStage.MID, BodyOrganRole.SUPPORT,
                Map.of(), Map.of(), List.of(), List.of(), List.of(),
                Map.of("attack", 0.5D), "kinetic");
        BuildIndex lv1 = BuildIndex.fromInstalled(List.of(new BuildIndex.InstalledProfile(amp, 1)), List.of());
        BuildIndex lv3 = BuildIndex.fromInstalled(List.of(new BuildIndex.InstalledProfile(amp, 3)), List.of());

        assertEquals(1, lv1.amplifierEntries().getFirst().level());
        assertEquals(3, lv3.amplifierEntries().getFirst().level());
        double mult1 = com.arsenalgraft.body.AmplifierSolver.solve(lv1.amplifierEntries()).get("attack");
        double mult3 = com.arsenalgraft.body.AmplifierSolver.solve(lv3.amplifierEntries()).get("attack");
        org.junit.jupiter.api.Assertions.assertTrue(mult3 > mult1,
                "三阶放大器求解乘区应高于一阶: lv1=" + mult1 + " lv3=" + mult3);
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(BodyRoute.GENERAL, BodyStage.MID, BodyOrganRole.SUPPORT,
                Map.<BodyResource, Integer>of(), Map.<BodyPressure, Integer>of(), listens, outputs);
    }
}
