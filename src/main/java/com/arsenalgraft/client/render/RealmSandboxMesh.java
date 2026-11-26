package com.arsenalgraft.client.render;

import com.arsenalgraft.client.SandboxClientCache;
import com.arsenalgraft.client.renderer.EnergyRenderTypes;
import com.arsenalgraft.network.RealmSandboxPacket;
import com.arsenalgraft.realm.RealmSurvey;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import java.util.Arrays;
import java.util.List;

/**
 * 门框里的世界沙盘：门洞里是一片**属于门里那个世界的天**（{@link #curtain}，随它的昼夜与天气变，见 {@link SandboxSky}），
 * 天里浮着一座**有厚度、缓慢自转、整体朝观察者前倾**的微缩世界（每格一根方块柱：柱顶按高度铺出连续地表，
 * 柱与柱之间的落差画成崖面）。天空那一层是整幅不透明的，把门后真实世界整个挡住；地块那一趟再压进
 * 「门洞平面之前的一小段深度」里（{@link #nearBand}），于是门后的树与山也永远穿不出模型。
 *
 * <p>用户口径（2026-09-25 第二轮）：模型要**浮在门洞画面的中间**，而且从门外平视就要看得清地形——
 * 上一版地块躺在门洞下缘、只看得到侧棱。所以整座岛按**包围盒居中**抬到门洞中部（{@link #PLATE_CENTER_Y}）、
 * 并朝观察者前倾 {@link #TILT_DEGREES}；门里那片天也不再是一块平面色板：地平线以下换成那个世界自己的天雾、
 * 地平线上有暖光、云带会飘、太阳／月亮按那个世界的时刻挂在天上、夜里出星、门洞四角是共享角点的软暗角
 * （见 {@link #curtain}）。岛还在天雾上投一团软影——「浮」要有落地参照。</p>
 *
 * <p>「一眼认出是哪个世界」靠三件事：①高度用<b>绝对尺度</b>加软拐点，平地就是平的（不再按窗内极差归一化）；
 * ②树叶／原木单独成一层<b>离地树冠</b>，森林读得出树；③地形的大气雾由该世界自己的统计推出来，
 * 门里那片天由该世界实时的时刻与天气推出来，换世界两边都跟着换。</p>
 *
 * <p>用户口径（2026-09-25 第三轮）：「明显渲染的不对，画面都渲染到地底了」「这个 3D 模型也不精致」。
 * 前半句是**越界**——那片天原先是铺在门洞平面<b>之前</b>三厘米、比门框还大一圈的卡纸，下缘一直挂到门框底座之外
 * （门外地面与门框外皮上出现了门里的天）；现在它严格铺在门洞平面上，四边收进「门框材料盖得住」的范围，
 * 另加两道闸门：观察者站在门后整趟不画、模型的包围盒证不出整个投影落在门洞轮廓之内就只留那片天
 * （凸体的投影＝顶点投影的凸包，所以「门里的像素出不了门洞」是可证明的）。后半句是观感：地形现在画成
 * **实心子柱**——每一格再切成 {@link #SUB_MAX}×{@link #SUB_MAX} 根子柱，柱顶取格心高度场的双线性采样，
 * 柱与柱之间照画崖面（{@link #subTops}／{@link #subRisers}），于是起伏读起来是细台阶而不是一排大平板。
 * 2026-09-26 走过另一条路：柱顶直接改成「相邻格共用格角」的连续斜面，却在**行合并**的网格上取错了层级——
 * 同一绘制行里上下两个取样行算出的角高不同，两块四边形在同一处重叠、朝向还不一样，起伏大的世界（23–25 种材质）
 * 直接炸成一堆乱插的板子，被用户截图当场打回、已如实回退。子柱这条路把高度场钉在**一个层级**上（格心取样、
 * 跨格共享同一条边），面与面严丝合缝，才不会重蹈覆辙。这一轮同时留下的还有：格宽与纵深同尺（不再横向拉伸
 * 1.78 倍）、雾上限下调、岛底在 {@link #FLOOR_Y} 以下收成岩台与岩尖
 * （上段必须竖直，否则岛缘裙边会露成一排板子，本类踩过两次）。</p>
 *
 * <p>柱顶取方块正上方贴图（草方块给草皮而不是泥土）、柱身取侧面贴图下半段并压暗、水面半透明加波光、
 * 发光格满亮度；未勘测格铺暗底网格、已勘测空列铺暗底板，两者都不冒充地形。</p>
 *
 * <p>几何只在快照或展开度变化时重建一次，逐帧只提交顶点；开门动画把整座岛从门底升起来、同时把倾角长到位。</p>
 */
public final class RealmSandboxMesh {
    /** 门框内净宽（两侧立柱内缘之间）。 */
    public static final float OPENING_WIDTH = 4.06f;
    /** 门框内净高：沙盘与天空幕布的上沿，正好顶到门楣下缘。 */
    public static final float OPENING_HEIGHT = 2.90f;
    /** 近沿所在的门框局部深度（反算世界坐标用）。 */
    private static final float NEAR_Z = -0.30f;
    /**
     * 地块边长（格）：横向与纵深都是它，所以自转时外接圆不随角度变；边长 ×√2÷2 就是它扫过的半径。
     *
     * <p>2.28 是「浮在画面中间」倒推出来的：扫过的半径只到门洞半宽的八成，四周各留两成以上的天，
     * 岛才读成**浮**在天里而不是把门洞塞满；再小就认不出是哪个世界了。</p>
     */
    private static final float PLATE_SPAN = 2.28f;
    /** 整幅地图往后铺多远（＝地块纵深）。 */
    private static final float DEPTH = PLATE_SPAN;
    /** 地块自转扫过的半径（外接圆半径）：四角转到哪个角都跑不出这个圆。 */
    private static final float PLATE_SWEEP = PLATE_SPAN * 0.70711f;
    /** 自转／倾斜的中心：往后放到「扫过的圆正好不越过门洞平面」，四角转过来也伸不出门口。 */
    private static final float SPIN_CENTER_Z = NEAR_Z - PLATE_SWEEP - 0.03f;
    /** 地块近沿行所在的深度：整块地都在门洞平面之后，中心即自转轴。 */
    private static final float PLATE_NEAR_Z = SPIN_CENTER_Z + DEPTH * 0.5f;
    /**
     * 整幅地图近沿到远沿的高差：**0＝完全水平**——地块自己的平面始终是水平的。
     *
     * <p>「看得到地形顶面」不再靠把地平反过来，而是靠 {@link #TILT_DEGREES} 那条整体倾角：
     * 地平（{@code BAND}＝0）让自转只在屏幕内转，倾角再把这整块地端到观察者眼前。</p>
     */
    private static final float BAND = 0f;
    /** 地块自转的转速（度/刻）：0.6 ⇒ 约 30 秒一圈，看得出在转又不晃眼。 */
    private static final float SPIN_DEGREES_PER_TICK = 0.6f;
    /** 地形起伏相对「地图平面」最多抬多少（软拐点之后的上限）。2026-09-26 用户点名「太丑」，0.62→0.78：山要立得起来。 */
    private static final float MAX_RELIEF = 0.78f;
    /**
     * 1 格起伏对应多少沙盘单位：**绝对尺度**。
     *
     * <p>旧版按「窗内最高减最低」归一化，于是 3 格的平原也被拉到满幅假山、60 格的山地反被压平——
     * 每个世界都恰好占满同一档高度，看谁都一样。绝对的尺度下，平地就该是平的。
     * 2026-09-26 用户点名「起伏读不出来」，0.055→0.062：同样 8 格起伏，屏幕上多出约一成半的立体感。</p>
     */
    private static final float RELIEF_PER_BLOCK = 0.062f;
    /** 软拐点：起伏超过这么多格之后按指数压，高山压成宽台地而不是顶满整个门洞。 */
    private static final float KNEE_BLOCKS = 8f;
    private static final float KNEE_COMPRESS = 0.55f;
    /**
     * 坡度明暗：顶面按「这一根子柱有多陡」压暗／提亮（陡的暗、平的亮），山才读得出形体。
     *
     * <p>不写死光向而是用坡度大小，是因为地块在自转——固定光向会跟着转，看着像灯装在模型上。
     * 上下限压在 0.80–1.06：只给形体，不许把山谷压成黑块。</p>
     */
    private static final float SLOPE_SHADE = 0.20f;
    private static final float SLOPE_MIN = 0.80f;
    private static final float SLOPE_MAX = 1.06f;
    /** 一行台地合并几个取样行：24 行取样画成 12 行台地，每行在屏幕上更厚，「横条纹」感消失。 */
    private static final int ROW_MERGE = 2;
    /**
     * 一格再切几刀：每格切成 {@code subDiv × subDiv} 根**子柱**，柱与柱之间照画崖面，整块地形仍是实心的。
     *
     * <p>2026-09-26 那次翻车的教训：把柱顶换成「相邻格共用格角」的连续斜面、却在行合并的网格上取错了层级，
     * 同一绘制行里上下两个取样行算出的角高不同，两块四边形在同一处重叠、朝向还不一样，起伏大的世界直接
     * 炸成一堆乱插的板子（用户截图当场打回）。子柱走的是另一条路：**高度场只认一个层级**——把「每绘制格
     * 一份高度」当成格心上的取样，子柱顶取这份高度场的双线性插值。格心那根子柱就是本格真高（峰值不会被
     * 抹平），跨格那条边两侧取到的是同一个值（面与面严丝合缝），所以不存在两层各画各的。</p>
     */
    private static final int SUB_MAX = 3;
    /** 子柱总数的预算：子柱顶点是逐帧重发的，格数多的大窗自动降档（见 {@link #subDivFor}）。 */
    private static final int SUB_BUDGET = 6000;
    private static final float BASE_Y = 0.14f;
    /** 地块底面：低于门洞下沿挺深一段，于是这块地有实实在在的厚度。 */
    private static final float FLOOR_Y = BASE_Y - 0.70f;
    /**
     * 天空幕布所在的深度：**就是门洞平面本身**，一厘米都不许往前挪。
     *
     * <p>用户口径（2026-09-25 第三轮）：「明显渲染的不对，画面都渲染到地底了」＝门里的画面漏到了门框外／门外地面上。
     * 根因是这张幕布原先是铺在门洞平面**之前** 3 厘米的一张比门框还大的卡纸（比门洞宽 5 厘米、向下多出 66 厘米，
     * 而门框底座的前脸只盖到 −0.52 格）：它的下缘挂到了门框底座之下、掠射角还会探出门洞轮廓，
     * 门外地面与门框外皮上因此出现了门里的天。现在幕布严格铺在门洞平面上，四边都收进「门框材料盖得住」的范围。</p>
     */
    private static final float CURTAIN_Z = NEAR_Z;
    /** 幕布半宽：门洞半宽 2.03 再外放 2 厘米，仍落在门框内沿 2.07 之内（那 2 厘米是门框自己露出的门洞侧壁）。 */
    private static final float CURTAIN_HALF_W = OPENING_WIDTH * 0.5f + 0.02f;
    /** 幕布下沿：压在门槛之下、底座前脸（−0.52 到 0.14）之后，绝不挂到门外地面。 */
    private static final float CURTAIN_BOT = 0.05f;
    /** 幕布上沿：压在门楣之下（门楣下沿 2.94 起）。 */
    private static final float CURTAIN_TOP = OPENING_HEIGHT + 0.02f;
    /** 地块自身的竖直中心（网格坐标）：自转与倾斜都绕它转。 */
    private static final float PLATE_MID_Y = (BASE_Y + FLOOR_Y) * 0.5f;
    /** 地块相对水平面的倾角（度）：整座岛朝观察者前倾，站着平视也看得清地形顶面。 */
    private static final float TILT_DEGREES = 22f;
    /** 倾斜后地块在竖直方向上离中心多远：半幅地块的投影 ＋ 半厚度。 */
    private static final float PLATE_HALF_TILT = (float) (PLATE_SPAN * 0.5 * Math.sin(Math.toRadians(TILT_DEGREES))
            + (BASE_Y - FLOOR_Y) * 0.5 * Math.cos(Math.toRadians(TILT_DEGREES)));
    /** 岛底那块收口岩体的高度：从地块底面再往下这么高、收成一块岩石尖，岛才读成「浮」着的而不是一盒蛋糕。 */
    private static final float ROCK_TIP = 0.40f;
    /** 岩壁轮廓采多少个点：40 个点看不出多边形棱角，顶点数也压得住（一圈 40 片 × 三级）。 */
    private static final int HULL_POINTS = 40;
    /** 岩壁轮廓往外放的余量：要盖住暗格那圈的外沿（约半个绘制格的对角线）。 */
    private static final float HULL_MARGIN = 0.10f;
    /**
     * 岛缘形状：四角收进去的「超椭圆」——{@code |x/a|^p + |z/b|^p ≤ 1 + 噪声}。
     *
     * <p>p＝4 的方圆形只切掉四个角（约一成格子），边线再叠一条低频角度噪声，轮廓就不再是直边。
     * 掩掉的格按暗格画（见 {@link #islandMask}），所以岛缘是「地形退成暗底」＋外侧岩壁，不是空洞。</p>
     */
    private static final float ISLAND_POWER = 4f;
    private static final float ISLAND_WOBBLE = 0.26f;
    /** 暗板自检的比例：格心乘上它还在岛内，才认为这块板子整块都压在岩壁之内（约合回收 0.09 格）。 */
    private static final float PLATE_FIT = 1.09f;
    /** 岛的包围盒上沿离地块中心多远：地形起伏沿地块法线抬，竖直分量按倾角打折。 */
    private static final float PLATE_TOP_ABOVE = PLATE_HALF_TILT
            + (float) (MAX_RELIEF * Math.cos(Math.toRadians(TILT_DEGREES)));
    /** 岛的包围盒下沿离地块中心多远：地块下沿 ＋ 底下那块岩体，同样按倾角打折。 */
    private static final float PLATE_BOTTOM_BELOW = PLATE_HALF_TILT
            + (float) (ROCK_TIP * Math.cos(Math.toRadians(TILT_DEGREES)));
    /**
     * 岛心高度：把「包围盒上沿 ＋ 下沿」的中点放在门洞正中的高度。
     *
     * <p>用户口径（2026-09-25）：模型要浮在传送门画面的中间。上一版地块躺在门洞下缘、顶面只到门洞高度的一成，
     * 站在门外平视只剩一条侧棱——「浮在中间」的全部含义就是这条式子，倾角、厚度与底下的岩体都算进去了。</p>
     */
    private static final float PLATE_CENTER_Y = OPENING_HEIGHT * 0.5f - (PLATE_TOP_ABOVE - PLATE_BOTTOM_BELOW) * 0.5f;
    /** 天空幕布横带数：24 条渐变，比 16 条更看不出台阶。 */
    private static final int SKY_BANDS = 24;
    /** 地平线（天与天雾的交界）在门框局部的高度：压在岛的下沿之下，岛才读成浮在天雾之上。 */
    private static final float HORIZON_Y = 0.30f;
    /**
     * 太阳／月亮的取景水平半角（度）：门洞是扇窄窗，按真实透视角几乎永远看不见太阳，所以放宽到整个前半球
     * （±90°），方位角越靠边、盘越贴门洞侧沿——太阳与月亮反相，所以天上总有一个看得见。
     */
    private static final float SUN_AZIMUTH = 90f;
    /** 太阳／月亮的取景高度上限（度）：到这个高度就压在幕布靠上的位置（正午的太阳也看得见）。 */
    private static final float SUN_ALTITUDE = 42f;
    private static final float SUN_RADIUS = 0.13f;
    private static final float MOON_RADIUS = 0.10f;
    /** 星空：夜里撒这么多颗，位置由维度名散列，所以每个世界的星空是固定的。 */
    private static final int STAR_COUNT = 56;
    /**
     * 地块那一趟的「近深度带」：整块地的深度被压到天空幕布之前这么薄的一层里（见 {@link #nearBand}）。
     *
     * <p>带宽要够宽，带内才分得出先后：整块地真实深度跨度换算成窗口深度约 5e-3，压进 6e-4 之后还剩约一成，
     * 岛自己的岩体、裙边与暗格之间差几厘米也排得开（软件 GL 的深度缓冲精度低，1.2e-4 时这些面会互相穿插）。
     *   又必须够窄：门的能量帘在幕布之前 0.57 格（约 1.4e-3 窗口深度），带宽压在它之下，帘子才不会被岛吃掉。      </p>
     */
    private static final float BAND_WIDTH = 6.0e-4f;
    /** 带的上沿离门洞平面留的缝隙：留一线，免得和幕布、门框在同一个深度上打架。 */
    private static final float BAND_GAP = 2.0e-5f;
    /** 崖面相对柱顶的亮度：落差面要压暗，起伏才读得出来。 */
    private static final float SIDE_SHADE = 0.62f;
    /** 落差面分段平铺的段高（沙盘单位，≈一格的绝对高度尺度）：落差一高，侧壁不再是一整条被拉长的侧贴图。 */
    private static final float RISER_TILE = 0.11f;
    /** 一段落差最多分几段：大窗逐帧提交的顶点数不至于暴发。 */
    private static final int RISER_SEG_MAX = 6;
    /** 柱身只取侧面贴图偏下的一段：草方块那类「上缘一圈草」不该被拉成整面墙的花纹。 */
    private static final float BODY_V0 = 0.30f;
    /** 大气雾上限：旧版远排 0.62、外圈 0.92，把半幅画面洗成灰蓝、对比度全丢。 */
    private static final float HAZE_MAX = 0.20f;
    private static final float HAZE_POW = 1.2f;
    /** 外圈按几格宽度收边：只收边，不再把外圈两格整片洗白。 */
    private static final float EDGE_FADE = 0.9f;
    /** 外沿额外兑的那一点点雾。 */
    private static final float EDGE_AIR = 0.28f;
    /** 高度场轻度平滑的档位：一次轻平滑（旧版两次重平滑会把树冠与河岸一起抹平）。 */
    private static final int SMOOTH_PASSES = 1;
    private static final float SMOOTH_SELF = 0.72f;
    /** 树冠离地小盒的高度范围。 */
    private static final float CANOPY_MIN = 0.10f;
    private static final float CANOPY_MAX = 0.28f;
    /** 外沿切面（沙盘侧面与近沿）压到这个暗色上：切面读成阴影，不要读成一堵绿墙。 */
    private static final int SKIRT_SHADE = 0x0B0F14;
    private static final int DARK_BASE = 0x161C25;
    private static final int DARK_TILE = 0x2B3644;
    private static final int EMPTY_TILE = 0x20262F;
    private static final int WATER_TINT = 0x3F76E4;
    /** 水岸亮边：水面挨着陆地时往这个色提一档，水面与岸线才分得开。 */
    private static final int SHORE_TINT = 0xEAF4FF;
    /** 水岸判定的四个方向。 */
    private static final int[][] SHORE_STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int MIN_LIGHT = 4;
    private static final RandomSource QUAD_RANDOM = RandomSource.create(42L);
    private static final Vector3f NORMAL_SCRATCH = new Vector3f();

    private static SandboxClientCache.Snapshot cachedSnapshot;
    private static Mesh cachedMesh;
    private static ResourceLocation cachedDimension;
    private static Plan pending;
    private static int pendingFrames;
    private static int builds;
    private static int lastSliceCells;
    private static int maxSliceCells;
    private static int maxRebuildFrames;
    /** 一帧里最多铺多少绘制格：整块重建按它分片推进，开门动画与数据更新都不会把重建压进一帧。 */
    private static final int REBUILD_CELLS_PER_FRAME = 256;
    /** 当帧各层的几何计数：实机验收用「层数阈值」盯住崖面／水面／树冠／地台侧面有没有悄悄不画。 */
    private static int cliffFaces, waterSurfaces, canopyBoxes, hullQuads;
    private static int renders;
    private static float spin;
    private static float spinTotal, lastSpinTime;
    /** 可见性闸门的计帐（实机断言用）：正常画出来的帧、站在门后没画的帧、被洞口矩形判掉模型只留天的帧。 */
    private static int modelFrames, behindFrames, clippedFrames;
    /** 实机验收的「门洞不漏」像素探针：临时整幅不画（造「不画门内模型」那一态）。 */
    private static boolean probeHidden;
    /** 上一帧门洞轮廓投到屏幕上的四边形（NDC，左下→右下→右上→左上）：探针按它判「轮廓之外」。 */
    private static float[] probeQuad;
    /** 本帧门里那片天的颜色：由**门里那个世界**发下来的时刻／雨／雷算出来（{@link SandboxSky}）。 */
    private static SandboxSky.Grade grade = SandboxSky.compute(6000, 0f, 0f, false);
    /** 本帧读到的那份天色原文（实机断言「天的来源就是门里那个世界」用）。 */
    private static RealmSandboxPacket.Sky sky = RealmSandboxPacket.Sky.DAY;
    /** 本帧铺出去的天空幕布面数／累计铺过多少帧（实机断言「门里真的铺了天」用）。 */
    private static int curtainQuads, curtains;
    /** 本帧门洞平面的深度缓冲值、地块那一段的宽度、压过多少次「近深度带」（实机断言用）。 */
    private static float mouthDepth, bandWidth, bandHigh, curtainNear;
    private static int bandPushes;
    /** 本帧太阳／月亮盘画出去没有、画在哪（门框局部坐标）、画的是太阳还是月亮（实机断言用）。 */
    private static boolean sunDrawn, sunIsSun;
    private static float sunX, sunY;
    private static int sunQuads;

    private RealmSandboxMesh() {}

    /** 指定维度当前缓存里的方块柱数量（自检与实机断言用）。 */
    public static int cachedCells(ResourceLocation dimension) {
        return cachedMesh != null && dimension != null && dimension.equals(cachedDimension) ? cachedMesh.cells : 0;
    }

    /** 已缓存快照里的已勘测格数（自检与实机断言用）。 */
    public static int cachedSurveyed() { return cachedMesh == null ? 0 : cachedMesh.surveyed; }

    /** 门框里画成「未勘测暗网格」的格数（实机断言用）。 */
    public static int cachedDark(ResourceLocation dimension) {
        return cachedMesh != null && dimension != null && dimension.equals(cachedDimension) ? cachedMesh.dark : 0;
    }

    /** 门框里画成「已勘测但为空」的格数（实机断言用）。 */
    public static int cachedEmpty(ResourceLocation dimension) {
        return cachedMesh != null && dimension != null && dimension.equals(cachedDimension) ? cachedMesh.empty : 0;
    }

    /** 最近一次建好几何的是哪个维度（实机断言要把读数对回具体世界）。 */
    public static String cachedDimension() { return cachedDimension == null ? null : cachedDimension.toString(); }

    /** 门内画出来的树冠层格数（实机断言「森林里有树」用）。 */
    public static int cachedCanopy() { return cachedMesh == null ? 0 : cachedMesh.canopyCount; }

    /** 门内台地起伏的极差（沙盘单位）：判「平坦世界就该是平的、不再按窗内极差归一化」。 */
    public static float cachedReliefRange() { return cachedMesh == null ? 0f : cachedMesh.reliefRange; }

    /** 门内大气雾的最大值：判「不再把半幅画面洗白」。 */
    public static float cachedHazeMax() { return cachedMesh == null ? 0f : cachedMesh.hazeMax; }

    /** 门内台地行数（24 行取样按 2 行合并 ⇒ 12 行）。 */
    public static int cachedRows() { return cachedMesh == null ? 0 : cachedMesh.rows; }

    /** 门里地形每一格切成几刀（{@code subDiv × subDiv} 根子柱）。 */
    public static int cachedSubDiv() { return cachedMesh == null ? 0 : cachedMesh.subDiv; }

    /** 门里画出来的子柱根数（＝绘制格数 × 切分²）。 */
    public static int cachedSubColumns() {
        return cachedMesh == null ? 0 : cachedMesh.drawnCells * cachedMesh.subDiv * cachedMesh.subDiv;
    }

    /** 门内起伏极差折回「格」（软拐点以上是下限）：实机判「这个世界够不够起伏」时读它。 */
    public static float cachedReliefBlocks() {
        return cachedMesh == null ? 0f : cachedMesh.reliefRange / RELIEF_PER_BLOCK;
    }

    /** 子柱网格自检：覆盖不重不漏、顶高不越界、相邻落差有界（防「两层各画各的」那种乱插板子复发）。 */
    public static boolean cachedSubGridOk() { return cachedMesh != null && cachedMesh.subGridOk(); }

    /** 子柱网格的读数：红的时候直接读它，看是哪一项不成立。 */
    public static String cachedSubGridDetail() { return cachedMesh == null ? "还没有几何" : cachedMesh.subGridDetail(); }

    /** 门里那片天的天顶色：由**门里那个世界**的时刻与天气算出来（换世界、换昼夜、换天气都会变）。 */
    public static int cachedSkyTop() { return grade.top(); }

    /** 门里那片天的地平线色。 */
    public static int cachedSkyHorizon() { return grade.horizon(); }

    /** 门里那片天的外沿暗边色。 */
    public static int cachedSkyRim() { return grade.rim(); }

    /** 本帧那片天的时刻（当天第几刻）与雨／雷强度：实机断言「天的来源就是门里那个世界」。 */
    public static int skyTime() { return sky.timeOfDay(); }

    public static float skyRain() { return sky.rain(); }

    public static float skyThunder() { return sky.thunder(); }

    /** 门里那个维度有没有天空（洞穴／下界那类没有天顶的维度整幅压成暗底）。 */
    public static boolean skyCeiling() { return sky.ceiling(); }

    /** 本帧铺出去的天空幕布面数：0 就说明门里那片天又漏了。 */
    public static int curtainQuads() { return curtainQuads; }

    /** 累计铺过多少帧天空幕布（整轮跑完应等于渲染帧数量级）。 */
    public static int curtains() { return curtains; }

    /** 整座岛真的画出来的帧数（不是「有快照」的帧数）：可见性闸门有没有误伤，全看它。 */
    public static int modelFrames() { return modelFrames; }

    /** 因为观察者站在门后而整趟没画的帧数：从背后看门洞本该透到对面，这些帧一条门里像素都不该有。 */
    public static int behindFrames() { return behindFrames; }

    /** 模型包围盒证不出落在门洞轮廓内、只留了那片天的帧数：正常机位应该是 0。 */
    public static int clippedFrames() { return clippedFrames; }

    /** 门框洞口（含内沿侧壁）在门框局部坐标里的范围：幕布四边必须收在这之内，否则就漏到门框外。 */
    private static final float HOLE_HALF_W = OPENING_WIDTH * 0.5f + 0.04f;
    /** 门框底座前脸盖到的最低一道：幕布下沿低过它就是挂到门外地面上（用户口径里的「渲染到地底」）。 */
    private static final float HOLE_BOTTOM = -0.52f;
    private static final float HOLE_TOP = OPENING_HEIGHT + 0.04f;

    /** 门里画面整幅都收在门洞轮廓之内的护栏判据（实机断言直接读它，防以后又把幕布放大出去）。 */
    public static boolean sandboxWithinOpening() {
        float low = PLATE_CENTER_Y - PLATE_BOTTOM_BELOW;
        float high = PLATE_CENTER_Y + PLATE_TOP_ABOVE;
        return CURTAIN_HALF_W <= HOLE_HALF_W && CURTAIN_BOT >= HOLE_BOTTOM && CURTAIN_TOP <= HOLE_TOP
                && CURTAIN_Z <= NEAR_Z && PLATE_SWEEP <= OPENING_WIDTH * 0.5f
                && low >= CURTAIN_BOT && high <= CURTAIN_TOP;
    }

    /** 上面那条判据的读数：门框局部坐标里四个边各自到哪儿了。 */
    public static String sandboxBounds() {
        return "幕布 半宽 " + CURTAIN_HALF_W + "≤" + HOLE_HALF_W + "、下沿 " + CURTAIN_BOT + "≥" + HOLE_BOTTOM
                + "、上沿 " + CURTAIN_TOP + "≤" + HOLE_TOP + "、深度 " + CURTAIN_Z + "≤" + NEAR_Z
                + "；岛 扫过半径 " + PLATE_SWEEP + "≤" + (OPENING_WIDTH * 0.5f)
                + "、包围盒 y " + (PLATE_CENTER_Y - PLATE_BOTTOM_BELOW) + "–" + (PLATE_CENTER_Y + PLATE_TOP_ABOVE);
    }

    /**
     * 实机验收用：临时把门里这一整幅画面（幕布＋岛＋暗网格＋光点）停掉，一帧都不画。
     *
     * <p>「门洞不漏」的像素探针拿它造「不画门内模型」那一态：门洞轮廓之外的像素在这两态之间不该有
     * 任何可见差异。它只改画不画，不动几何、取景与任何计数口径。</p>
     */
    public static void probeHidden(boolean hidden) { probeHidden = hidden; }

    /** 实机验收用：上一帧门洞轮廓投到屏幕上的四边形（NDC，左下→右下→右上→左上）；还没画过则为 null。 */
    public static float[] probeOpeningQuad() { return probeQuad == null ? null : probeQuad.clone(); }

    /** 本帧门洞平面在深度缓冲里的值（0=近、1=远）：地块那一段是以它为基准压出来的。 */
    public static float cachedMouthDepth() { return mouthDepth; }

    /** 本帧地块那一段的深度宽度：越小越贴近门洞平面，门后世界越压不过它。 */
    public static float cachedBandWidth() { return bandWidth; }

    /** 累计压过多少次「近深度带」（地块每画一帧就压一次）。 */
    public static int bandPushes() { return bandPushes; }

    /** 本帧近深度带的上沿（最远的那一头）与幕布最近一角的深度：判「地块永远压在整幅幕布之前」。 */
    public static float cachedBandHigh() { return bandHigh; }

    public static float cachedCurtainNear() { return curtainNear; }

    /** 几何重建次数与提交次数：同一份快照被多扇门共用时，重建次数不随门数增长（实机共享缓存断言用）。 */
    public static int builds() { return builds; }

    /** 一次重建每帧最多铺多少绘制格（分片预算）：实机断言「重建没有整块压进一帧」。 */
    public static int rebuildCellBudget() { return REBUILD_CELLS_PER_FRAME; }

    /** 还在分片重建中（此刻画的是上一份网格）：实机断言先等它落定再读几何。 */
    public static boolean rebuildPending() { return pending != null; }

    /** 单次重建跨过的最大帧数（>1 即证明重建真的被切成了几帧）。 */
    public static int maxRebuildFrames() { return maxRebuildFrames; }

    /** 单帧最多铺过多少绘制格：超过 {@link #rebuildCellBudget()} 就是分片被绕过了。 */
    public static int maxSliceCells() { return maxSliceCells; }

    /** 当帧铺了多少绘制格。 */
    public static int lastSliceCells() { return lastSliceCells; }

    /** 当帧画出的崖面（子柱落差面）数：0 说明地形起伏一层都没立起来。 */
    public static int cliffFaces() { return cliffFaces; }

    /** 当帧画出的水面数：模型里有水却为 0，说明水面那一趟没画。 */
    public static int waterSurfaces() { return waterSurfaces; }

    /** 当帧画出的树冠层数：模型里有树冠却为 0，说明树冠那一层掉了。 */
    public static int canopyBoxes() { return canopyBoxes; }

    /** 当前这份网格自己的窗里有多少格树叶／原木（与 {@link #cachedCanopy()} 同源成对）。 */
    public static int cachedLeafyCells() { return cachedMesh == null ? 0 : cachedMesh.leafyCells; }

    /** 当前这份网格里带水标记的绘制格数（与 {@link #waterSurfaces()} 同源成对）。 */
    public static int cachedWaterCells() { return cachedMesh == null ? 0 : cachedMesh.waterCells; }

    /** 当帧画出的地台侧面（岩壁）数：0 说明岛的身子没包出来。 */
    public static int hullQuads() { return hullQuads; }

    public static int renders() { return renders; }

    /** 地块自转扫过的半径（格）：判「四角转到哪都不越出门洞」。 */
    public static float plateSweep() { return PLATE_SWEEP; }

    /** 当帧地块的旋转角（度）：实机断言「它真的在转」用。 */
    public static float spinDegrees() { return spin; }

    /** 这个会话里地块累计转过的角度（度）：比「当帧角度非零」结实，能挡住「角度写死」的实现。 */
    public static float spunDegrees() { return spinTotal; }

    /** 地块相对水平面的倾角（度）：22 度是用户口径「前倾 20–30 度」的中值，验机判据直接读它。 */
    public static float plateTiltDegrees() { return TILT_DEGREES; }

    /** 地块边长（格）：横向与纵深都是它。 */
    public static float plateSpan() { return PLATE_SPAN; }

    /** 地块厚度（格）：顶面基准到地块底面。 */
    public static float plateThickness() { return BASE_Y - FLOOR_Y; }

    /** 岛心高度（门框局部）：判「浮在门洞正中」用的就是它。 */
    public static float plateCenterY() { return PLATE_CENTER_Y; }

    /** 岛包围盒的上沿高度（含地形起伏）：判「转起来也顶不到门楣」。 */
    public static float plateTopY() { return PLATE_CENTER_Y + PLATE_TOP_ABOVE; }

    /** 岛包围盒的下沿高度：判「转起来也掉不出门槛」。 */
    public static float plateBottomY() { return PLATE_CENTER_Y - PLATE_BOTTOM_BELOW; }

    /** 当帧太阳／月亮盘画出去没有。 */
    public static boolean sunDrawn() { return sunDrawn; }

    /** 当帧画的是太阳（true）还是月亮（false）。 */
    public static boolean sunIsSun() { return sunIsSun; }

    /** 当帧太阳／月亮盘落在门框局部坐标的哪儿。 */
    public static float sunX() { return sunX; }

    /** 当帧太阳／月亮盘的高度（门框局部）。 */
    public static float sunY() { return sunY; }

    /** 当帧太阳／月亮盘用掉几个面（0＝这帧没画天盘）。 */
    public static int sunQuads() { return sunQuads; }

    /**
     * 天上那个盘该落在门框局部多高：渲染与实机断言同源，免得两边各写一份换算。
     *
     * <p>取高度角的绝对值——太阳与月亮反相，太阳在地平线以下时画的是月亮，两者离地平线一样远。</p>
     */
    public static float discY(double altitudeDegrees) {
        return HORIZON_Y + Mth.clamp((float) Math.abs(altitudeDegrees) / SUN_ALTITUDE, 0f, 1f)
                * (OPENING_HEIGHT - 0.20f - HORIZON_Y);
    }

    /**
     * 地块的「近深度带」：把整块地（含自转扫过的范围）的深度压到**天空幕布之前的一小段**里。
     *
     * <p>为什么非这么做不可：地块画在幕布之后，而门后真实世界的树与山也在那之后——按深度比远近，
     * 门后的东西会从模型里穿出来（这是「门里看到背后的东西」的第二个来源，第一个是整幅背景）。
     * 压到幕布之前以后：门后世界（深度都大于幕布）永远压不过地块，而门框与门外的东西
     * （深度都小于幕布）永远压得住它——于是「天空铺满、模型浮在天里、门后什么都不露、四角被门框自然裁掉」
     * 这四件事同时成立，而且都不需要额外的裁剪或模板缓冲。</p>
     *
     * <p>锚点必须取**幕布四角里最近的那一个**，不能取幕布中心：幕布是一整片斜着看的平面，
     * 斜机位下它的近角比中心近得多（四格宽的门洞、四十来度的机位，差出好几个百分点的窗口深度，
     * 远大于带宽本身）。锚在中心时，靠得近的那半幅幕布会反过来把地块盖掉——实机症状就是
     * 「正面看不见没问题、一侧身走两步门里的模型整个不见了」。地块的四角与厚度都在门洞矩形之内
     * （见 {@link #plateSweep()} 与 {@link #plateTopY()}），所以压到最近一角之前也不会顶掉门框。</p>
     *
     * <p>带宽只取 {@link #BAND_WIDTH}（几厘米）：幕布之前那么薄一层里的东西才可能与地块抢深度，
     * 所以不会把门框、门槛或脚下的地形顶掉；带内仍保留上千级深度，柱顶与崖面的先后关系照旧。
     *  观察者已经穿到门里时投影会退化，那时干脆不压（返回默认的 {@code [0,1]}），照旧画。</p>
     */
    private static float[] nearBand(Matrix4f mvp) {
        float mouth = Float.MAX_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            float x = (corner & 1) == 0 ? -CURTAIN_HALF_W : CURTAIN_HALF_W;
            float y = (corner & 2) == 0 ? CURTAIN_BOT : CURTAIN_TOP;
            mouth = Math.min(mouth, windowDepth(mvp, x, y, CURTAIN_Z));
        }
        float near = Float.MAX_VALUE;
        float far = -Float.MAX_VALUE;
        float bottom = PLATE_CENTER_Y - PLATE_BOTTOM_BELOW - 0.20f;
        float top = PLATE_CENTER_Y + PLATE_TOP_ABOVE + 0.90f;
        for (int corner = 0; corner < 8; corner++) {
            float x = (corner & 1) == 0 ? -PLATE_SWEEP : PLATE_SWEEP;
            float y = (corner & 2) == 0 ? bottom : top;
            float z = (corner & 4) == 0 ? SPIN_CENTER_Z - PLATE_SWEEP : SPIN_CENTER_Z + PLATE_SWEEP;
            float depth = windowDepth(mvp, x, y, z);
            near = Math.min(near, depth);
            far = Math.max(far, depth);
        }
        float low = mouth - BAND_WIDTH;
        float high = mouth - BAND_GAP;
        float span = far - near;
        if (!(mouth > 0.02f && mouth < 1f) || !(span > 1e-5f)) return new float[]{0f, 1f};
        float slope = (high - low) / span;
        float base = low - slope * near;
        mouthDepth = mouth;
        bandWidth = high - low;
        bandHigh = high;
        curtainNear = mouth;
        return new float[]{base, base + slope};
    }

    /** 门框局部坐标里的一个点投到深度缓冲上的值（0=近、1=远；默认 {@code glDepthRange(0,1)} 下的窗口深度）。 */
    private static float windowDepth(Matrix4f mvp, float x, float y, float z) {
        Vector4f point = new Vector4f(x, y, z, 1f).mul(mvp);
        return (point.z() / point.w()) * 0.5f + 0.5f;
    }

    /**
     * 观察者是不是站在门洞**前面**（门外那一侧）。
     *
     * <p>站在门后时门洞就是一个洞，本来就该透到对面去；门里这套画面只属于「从门外看进来」的那一眼——
     * 从背后看过去是一块浮在空中的缩略世界，那是实打实的越界（用户口径：画面渲染到门框外），所以直接不画。</p>
     */
    private static boolean cameraInFront(PoseStack pose) {
        Matrix4f toLocal = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose()).invert();
        return toLocal.transformPosition(new Vector3f()).z > NEAR_Z + 0.02f;
    }

    /** 门框局部坐标 → NDC：可见性判定与近深度带共用同一份矩阵，免得两处各算一遍还各错一处。 */
    private static Matrix4f mouthMvp(PoseStack pose) {
        Matrix4f mvp = new Matrix4f(RenderSystem.getProjectionMatrix());
        mvp.mul(RenderSystem.getModelViewMatrix());
        mvp.mul(pose.last().pose());
        return mvp;
    }

    /**
     * 整座岛（含自转扫过的四角、树冠与起伏封顶）的八个包围盒角，是不是**全都**落在门洞轮廓之内。
     *
     * <p>凸体的投影就是它顶点投影的凸包：八个角都进了门洞这块凸四边形，整座岛的像素就一个也出不去。
     * 证不出来的时候（贴着门框侧后方站着看）就不画模型、只留那片天——天铺在门洞平面上，任何角度都跑不出门洞。
     * 这条闸门守的就是用户点名的那条口径：门里的画面绝不许渲染到门框外。</p>
     */
    private static boolean modelInsideOpening(Matrix4f mvp) {
        float[] quad = openingQuad(mvp);
        if (quad == null) return false;
        float half = PLATE_SWEEP + 0.06f;
        float low = PLATE_CENTER_Y - PLATE_BOTTOM_BELOW - 0.06f;
        float high = PLATE_CENTER_Y + PLATE_TOP_ABOVE + 0.06f;
        for (int corner = 0; corner < 8; corner++) {
            float x = (corner & 1) == 0 ? -half : half;
            float y = (corner & 2) == 0 ? low : high;
            float z = (corner & 4) == 0 ? SPIN_CENTER_Z - half : SPIN_CENTER_Z + half;
            Vector4f point = new Vector4f(x, y, z, 1f).mul(mvp);
            if (point.w() <= 1.0e-4f) return false;
            if (!insideQuad(quad, point.x() / point.w(), point.y() / point.w())) return false;
        }
        return true;
    }

    /** 门洞轮廓投到屏幕上的四边形（NDC，左下→右下→右上→左上，外放 4% 当容差）；有角落到相机背后就返回 null。 */
    private static float[] openingQuad(Matrix4f mvp) {
        float[] quad = new float[8];
        for (int corner = 0; corner < 4; corner++) {
            boolean right = corner == 1 || corner == 2;
            boolean top = corner >= 2;
            Vector4f point = new Vector4f(right ? CURTAIN_HALF_W : -CURTAIN_HALF_W, top ? CURTAIN_TOP : CURTAIN_BOT,
                    CURTAIN_Z, 1f).mul(mvp);
            if (point.w() <= 1.0e-4f) return null;
            quad[corner * 2] = point.x() / point.w();
            quad[corner * 2 + 1] = point.y() / point.w();
        }
        float cx = (quad[0] + quad[2] + quad[4] + quad[6]) * 0.25f;
        float cy = (quad[1] + quad[3] + quad[5] + quad[7]) * 0.25f;
        for (int i = 0; i < 8; i += 2) {
            quad[i] = cx + (quad[i] - cx) * 1.04f;
            quad[i + 1] = cy + (quad[i + 1] - cy) * 1.04f;
        }
        return quad;
    }

    /** 点是否落在凸四边形里：按给定环绕方向，四条边的叉积必须同号。 */
    private static boolean insideQuad(float[] quad, float x, float y) {
        boolean positive = false, negative = false;
        for (int i = 0; i < 4; i++) {
            float ax = quad[i * 2], ay = quad[i * 2 + 1];
            float bx = quad[(i + 1) % 4 * 2], by = quad[(i + 1) % 4 * 2 + 1];
            float cross = (bx - ax) * (y - ay) - (by - ay) * (x - ax);
            if (cross > 0f) positive = true;
            else if (cross < 0f) negative = true;
        }
        return !(positive && negative);
    }

    /** 采样格在沙盘局部坐标里的横向落点：0 在地块中心，与「采样点即格心」的换算一致。 */
    public static float cellLocalX(int cellX, int size) {
        return (cellX - (size - 1) * 0.5f) * (PLATE_SPAN / size);
    }

    /** 采样格地基在沙盘局部坐标里的纵向落点：行号越大越靠近玩家的近沿（地块整块都在门洞平面之后）。 */
    public static float cellLocalZ(int cellZ, int size) {
        return PLATE_NEAR_Z - (size - 1 - cellZ) * (DEPTH / size);
    }

    /** 采样格地基带在沙盘局部坐标里的纵向落点（光点站着的那条带的底边）。 */
    public static float baseY(int cellZ, int size) {
        return BASE_Y + ((size - 1 - cellZ) / ROW_MERGE) * (BAND / size) * ROW_MERGE;
    }

    /** 单格横向宽度（世界格 → 地块局部单位）。 */
    public static float cellUnitX(int size) { return PLATE_SPAN / size; }

    /** 单格进深（世界格 → 沙盘局部单位）。 */
    public static float cellUnitZ(int size) { return DEPTH / size; }

    /** 单格行带的屏幕高度。 */
    public static float cellUnitY(int size) { return BAND / size; }

    /** 地块近沿行所在的门框局部深度（世界坐标 → 沙盘 → 世界坐标 的反算都用它，必须与 {@link #PLATE_NEAR_Z} 同源）。 */
    public static float nearZ() { return PLATE_NEAR_Z; }

    /** 世界 X 精确映射到地块局部 X（不做格心吸附，光点误差只来自采样本身）。 */
    public static float localX(SandboxClientCache.Snapshot snapshot, double worldX) {
        double cell = (worldX - snapshot.originX()) / snapshot.step();
        return (float) ((cell - (snapshot.size() - 1) * 0.5) * (PLATE_SPAN / snapshot.size()));
    }

    /** 世界 Z 精确映射到沙盘局部 Z（同一条换算，门内外的地形与光点共用）。 */
    public static float localZ(SandboxClientCache.Snapshot snapshot, double worldZ) {
        double cell = (worldZ - snapshot.originZ()) / snapshot.step();
        return (float) (PLATE_NEAR_Z - ((snapshot.size() - 1) - cell) * (DEPTH / snapshot.size()));
    }

    /** 丢掉缓存几何，强制下一次渲染重建（实机断言「此刻真的画在门框里」用）。 */
    public static void forget() { cachedMesh = null; cachedSnapshot = null; cachedDimension = null; pending = null; }

    public static void render(PoseStack pose, MultiBufferSource buffers, String dimension, float unfold, float time) {
        if (probeHidden) return;
        if (dimension == null || dimension.isEmpty()) return;
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        if (id == null) return;
        SandboxClientCache.Snapshot snapshot = SandboxClientCache.get(id);
        if (snapshot == null) return;
        float open = Mth.clamp(unfold, 0f, 1f);
        sky = snapshot.sky();
        grade = SandboxSky.compute(sky.timeOfDay(), sky.rain(), sky.thunder(), sky.ceiling());
        Mesh mesh = mesh(snapshot, id);
        if (mesh == null) return;
        RealmSandboxMarkers.reset();
        if (mesh.cells == 0 && mesh.dark == 0) return;
        if (!cameraInFront(pose)) { behindFrames++; return; }
        renders++;
        spin = (time * SPIN_DEGREES_PER_TICK) % 360f;
        float spinDelta = time - lastSpinTime;
        if (spinDelta > 0f && spinDelta < 40f) spinTotal += spinDelta * SPIN_DEGREES_PER_TICK;
        lastSpinTime = time;
        curtain(pose, buffers, mesh, time, id);
        Matrix4f mvp = mouthMvp(pose);
        probeQuad = openingQuad(mvp);
        // 注入（R10 C3 必红对照）：临时关掉「包围盒证不出落在门洞轮廓内就不画」这道可见性闸门
        if (!modelInsideOpening(mvp)) { clippedFrames++; return; }
        modelFrames++;
        float[] band = nearBand(mvp);
        float lift = Mth.lerp(open, PLATE_MID_Y, PLATE_CENTER_Y);
        pose.pushPose();
        pose.translate(0f, lift, SPIN_CENTER_Z);
        pose.mulPose(Axis.XP.rotationDegrees(TILT_DEGREES * open));
        pose.mulPose(Axis.YP.rotationDegrees(spin));
        pose.translate(0f, -PLATE_MID_Y, -SPIN_CENTER_Z);
        GL11.glDepthRange(band[0], band[1]);
        bandPushes++;
        terrain(pose, buffers, mesh, open, time);
        plateHull(pose, buffers, mesh);
        dark(pose, buffers, mesh, open);
        RealmSandboxMarkers.render(pose, buffers, snapshot, mesh, time);
        GL11.glDepthRange(0.0, 1.0);
        pose.popPose();
    }

    /**
     * 门里那片天：**就铺在门洞平面上**、四边严格收在 {@link #CURTAIN_HALF_W}／{@link #CURTAIN_BOT}／{@link #CURTAIN_TOP}
     * 之内，颜色取**门里那个世界**此刻的天色。
     *
     * <p>这一层是不透明的整幅，而且**写深度**（{@link EnergyRenderTypes#FLAT}）：门后真实世界的一切——
     * 连半透明的水也算上——都被它整幅挡住，从任何角度看都不会再漏出门后的东西。它又正好铺在门洞平面那一层
     * 深度上，所以门框、门槛与门外的东西照样把它盖住，该被遮的地方一处不漏。</p>
     *
     * <p>「一眼看得出是真天，不是贴上去的色板」全靠后面那几趟半透明层（{@link EnergyRenderTypes#VEIL}）：
     * 地平线以下换成那个世界自己的天雾、地平线上一圈暖光、三条会飘的云带、按那个世界时刻挂上去的太阳／月亮、
     * 夜里的星，最外面一圈 6×6 共享角点的软暗角（不再是四条常数透明度的直边——那会读成「天上一块矩形」）。
     * 岛还在天雾上投一团软影（{@link #groundShadow}），「浮」才有落地参照。</p>
     */
    private static void curtain(PoseStack pose, MultiBufferSource buffers, Mesh mesh, float time,
                                ResourceLocation dimension) {
        PoseStack.Pose entry = pose.last();
        float halfW = CURTAIN_HALF_W;
        float yBot = CURTAIN_BOT;
        float yTop = CURTAIN_TOP;
        VertexConsumer sky = buffers.getBuffer(EnergyRenderTypes.FLAT);
        curtainQuads = 0;
        skyBands(sky, entry, halfW, yBot, yTop, mesh.grade.haze());
        curtains++;
        VertexConsumer veil = buffers.getBuffer(EnergyRenderTypes.VEIL);
        groundShadow(veil, entry, halfW);
        horizonGlow(veil, entry, HORIZON_Y, SandboxSky.at(grade, 0.22f));
        stars(veil, entry, halfW, yTop, dimension);
        sunAndMoon(veil, entry, halfW);
        clouds(veil, entry, halfW, yBot, yTop, time);
        vignette(veil, entry, halfW, yBot, yTop);
    }

    /** 幕布本体：{@link #SKY_BANDS} 条横带拼出「地平线 → 中段 → 天顶」，地平线以下换成那个世界自己的天雾色。 */
    private static void skyBands(VertexConsumer out, PoseStack.Pose entry, float halfW, float yBot, float yTop,
                                 int haze) {
        for (int i = 0; i < SKY_BANDS; i++) {
            float y0 = Mth.lerp(i / (float) SKY_BANDS, yBot, yTop);
            float y1 = Mth.lerp((i + 1) / (float) SKY_BANDS, yBot, yTop);
            flatQuad(out, entry, -halfW, y0, CURTAIN_Z, halfW, y0, CURTAIN_Z,
                    halfW, y1, CURTAIN_Z, -halfW, y1, CURTAIN_Z,
                    skyColor(y0, yBot, yTop, haze), skyColor(y1, yBot, yTop, haze));
            curtainQuads++;
        }
    }

    /** 幕布上某个高度该是什么天光：地平线以上按「地平线 → 中段 → 天顶」插值，以下换成那个世界的天雾。 */
    private static int skyColor(float y, float yBot, float yTop, int haze) {
        if (y <= HORIZON_Y) {
            float down = Mth.clamp((y - yBot) / (HORIZON_Y - yBot), 0f, 1f);
            return SandboxSky.mix(haze, grade.horizon(), down * down);
        }
        float up = Mth.clamp((y - HORIZON_Y) / (yTop - HORIZON_Y), 0f, 1f);
        return SandboxSky.at(grade, 0.34f + up * 0.66f);
    }

    /** 岛在天雾上投的一团软影：压在幕布下沿附近，让「浮」有落地参照。 */
    private static void groundShadow(VertexConsumer out, PoseStack.Pose entry, float halfW) {
        float y = HORIZON_Y * 0.60f;
        cloudBlob(out, entry, -halfW * 0.62f, y - 0.10f, halfW * 0.62f, y + 0.12f, 0x05070C, 0.20f);
    }

    /** 夜里的星：位置由维度名散列，所以同一个世界的星空是固定的；白昼系数一高就整体收掉。 */
    private static void stars(VertexConsumer out, PoseStack.Pose entry, float halfW, float yTop,
                              ResourceLocation dimension) {
        float night = 1f - SandboxSky.daylight(sky.timeOfDay());
        if (sky.ceiling() || dimension == null || night <= 0.05f) return;
        RandomSource random = RandomSource.create(dimension.hashCode() * 31L + 7L);
        float yBot = HORIZON_Y + 0.12f;
        for (int i = 0; i < STAR_COUNT; i++) {
            float x = (random.nextFloat() * 2f - 1f) * halfW * 0.94f;
            float y = yBot + random.nextFloat() * Math.max(0.05f, yTop - yBot);
            float size = 0.008f + random.nextFloat() * 0.013f;
            float alpha = night * (0.30f + random.nextFloat() * 0.55f);
            softQuad(out, entry, x - size, y - size, x + size, y + size, 0xFFF6E4, alpha, alpha, alpha, alpha);
        }
    }

    /**
     * 太阳／月亮盘：方向取**门里那个世界**的时刻（世界坐标里东升西落），再转到门框局部坐标取方位角与高度角。
     *
     * <p>方向与观察者站在哪儿无关——远景物本来就不随走动滑动，这正是「门里的天不是贴在门上的色板」的关键。
     * 门洞是一扇窄窗，按真实透视角几乎永远看不见太阳，所以取景放宽到 ±{@link #SUN_AZIMUTH}°／{@link #SUN_ALTITUDE}°；
     * 太阳在地平线以下就换成反相的月亮，门里那个世界的昼夜因此一眼读得出来。</p>
     */
    private static void sunAndMoon(VertexConsumer out, PoseStack.Pose entry, float halfW) {
        sunDrawn = false;
        sunIsSun = false;
        sunQuads = 0;
        if (sky.ceiling()) return;
        float[] sun = SandboxSky.sunDirection(sky.timeOfDay());
        Vector3f local = new Matrix4f(entry.pose()).invert()
                .transformDirection(new Vector3f(sun[0], sun[1], sun[2])).normalize();
        float azimuth = (float) Math.toDegrees(Math.atan2(local.x, -local.z));
        float altitude = (float) Math.toDegrees(Math.atan2(local.y, Math.hypot(local.x, local.z)));
        boolean day = altitude >= 0f;
        if (!day) {
            azimuth = Mth.wrapDegrees(azimuth + 180f);
            altitude = -altitude;
        }
        if (Math.abs(azimuth) > SUN_AZIMUTH) return;
        sunX = Mth.clamp(azimuth / SUN_AZIMUTH, -1f, 1f) * halfW * 0.86f;
        sunY = discY(altitude);
        sunDrawn = true;
        sunIsSun = day;
        if (day) {
            softDisc(out, entry, sunX, sunY, SUN_RADIUS * 2.6f, 0xFFE9A8, 0.16f);
            softDisc(out, entry, sunX, sunY, SUN_RADIUS, 0xFFF3C4, 0.92f);
            softDisc(out, entry, sunX, sunY, SUN_RADIUS * 0.45f, 0xFFFDF0, 1f);
            sunQuads = 27;
        } else {
            softDisc(out, entry, sunX, sunY, MOON_RADIUS * 3.0f, 0xCFE0FF, 0.14f);
            softDisc(out, entry, sunX, sunY, MOON_RADIUS, 0xE8F0FF, 0.80f);
            sunQuads = 18;
        }
    }

    /** 门洞四周的暗角：6×6 片共享角点透明度的软网格，边缘最浓、往里三成收到 0，因此看不到任何直线边界。 */
    private static void vignette(VertexConsumer out, PoseStack.Pose entry, float halfW, float yBot, float yTop) {
        int cells = 6;
        int rgb = grade.rim();
        for (int row = 0; row < cells; row++) for (int col = 0; col < cells; col++) {
            float x0 = Mth.lerp(col / (float) cells, -halfW, halfW);
            float x1 = Mth.lerp((col + 1) / (float) cells, -halfW, halfW);
            float y0 = Mth.lerp(row / (float) cells, yBot, yTop);
            float y1 = Mth.lerp((row + 1) / (float) cells, yBot, yTop);
            softQuad(out, entry, x0, y0, x1, y1, rgb,
                    edgeAlpha(x0, y0, halfW, yBot, yTop), edgeAlpha(x1, y0, halfW, yBot, yTop),
                    edgeAlpha(x0, y1, halfW, yBot, yTop), edgeAlpha(x1, y1, halfW, yBot, yTop));
        }
    }

    /** 暗角强度：两条轴各自「离边缘多近」的平方衰减取大者，最边上 0.42、往里三成收到 0。 */
    private static float edgeAlpha(float x, float y, float halfW, float yBot, float yTop) {
        float ax = Math.abs(x) / halfW;
        float ay = Math.abs((y - (yBot + yTop) * 0.5f) / ((yTop - yBot) * 0.5f));
        float edge = Math.max(ax, ay);
        float t = edge <= 0.62f ? 0f : (edge - 0.62f) / 0.38f;
        return 0.42f * t * t;
    }

    /** 天幕里的云带：三条极淡的云随刻数缓慢横移，越高的越淡越小，给「里面是另一个世界的天」一点活的层次。 */
    private static void clouds(VertexConsumer out, PoseStack.Pose entry, float halfW, float yBot, float yTop,
                               float time) {
        int cloud = SandboxSky.mix(grade.top(), 0xFFFFFF, 0.40f);
        float span = yTop - yBot;
        for (int band = 0; band < 3; band++) {
            float center = yBot + span * (0.84f + band * 0.07f);
            float height = span * (0.045f - band * 0.008f);
            float slide = (float) Math.sin(time * 0.004f + band * 2.1f) * (0.50f - band * 0.10f);
            float half = halfW * (0.72f - band * 0.12f);
            cloudBlob(out, entry, -half + slide, center - height, half + slide, center + height,
                    cloud, 0.26f - band * 0.06f);
        }
    }

    /** 一片软云：3 列 × 2 行的四角透明度，四周收到 0、中间最亮，因此看不到任何硬边。 */
    private static void cloudBlob(VertexConsumer out, PoseStack.Pose entry, float x0, float yBot, float x1, float yTop,
                                  int rgb, float peak) {
        float span = x1 - x0;
        float[] xs = {x0, x0 + span * 0.28f, x0 + span * 0.72f, x1};
        float[] wa = {0f, 1f, 1f, 0f};
        float mid = (yBot + yTop) * 0.5f;
        for (int col = 0; col < 3; col++) {
            float left = peak * wa[col] * 0.9f, right = peak * wa[col + 1] * 0.9f;
            softQuad(out, entry, xs[col], yBot, xs[col + 1], mid, rgb, 0f, 0f, left, right);
            softQuad(out, entry, xs[col], mid, xs[col + 1], yTop, rgb, left, right, 0f, 0f);
        }
    }

    /** 一个软圆盘：3 列 × 3 行共享角点透明度，中心最亮、外圈收到 0，用在天上的太阳与月亮。 */
    private static void softDisc(VertexConsumer out, PoseStack.Pose entry, float cx, float cy, float radius,
                                 int rgb, float peak) {
        float[] xs = {cx - radius, cx - radius * 0.34f, cx + radius * 0.34f, cx + radius};
        float[] ys = {cy - radius, cy - radius * 0.34f, cy + radius * 0.34f, cy + radius};
        float[] wa = {0f, 1f, 1f, 0f};
        for (int col = 0; col < 3; col++) for (int row = 0; row < 3; row++) {
            softQuad(out, entry, xs[col], ys[row], xs[col + 1], ys[row + 1], rgb,
                    peak * wa[col] * wa[row], peak * wa[col + 1] * wa[row],
                    peak * wa[col] * wa[row + 1], peak * wa[col + 1] * wa[row + 1]);
        }
    }

    /**
     * 岛的底体：一圈**跟着岛缘轮廓走**的竖直暗色岩壁（{@link #islandRing} 采 {@link #HULL_POINTS} 个点）＋ 底面，
     * 底下再收一块岩石尖（{@link #ROCK_TIP}），把整块地包住。
     *
     * <p>地块自转、又朝观察者前倾之后，底下是看得见的。旧实现底下只有「每格各自的裙边与暗格前壁」，
     * 从侧面看它们是一排彼此分离的竖板，岛读成一只空笼子（实机「标记」截图里就是一排挂着的板）。
     * 岩壁必须**竖直**、不许往下收口：地块自己的裙边就是从地块边线一路垂到 {@link #FLOOR_Y} 的，
     * 一旦收口，靠近下沿的那截裙边就会露到岩体外面，仍旧是一排板子（这是本类踩过的第二次）。
     * 收口的那一块单独放在竖直岩壁**之下**（岩尖），岛才读成一块浮空的岩台而不是一盒蛋糕。</p>
     */
    private static void plateHull(PoseStack pose, MultiBufferSource buffers, Mesh mesh) {
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.FLAT);
        PoseStack.Pose entry = pose.last();
        hullQuads = 0;
        float[] ring = islandRing();
        int rockTop = mix(SKIRT_SHADE, mesh.grade.haze(), 0.38f);
        int rockMid = mix(SKIRT_SHADE, mesh.grade.haze(), 0.20f);
        int rockBottom = mix(SKIRT_SHADE, mesh.grade.haze(), 0.06f);
        int tipRgb = mix(SKIRT_SHADE, mesh.grade.haze(), 0.04f);
        // 岛缘岩台先铺：它是**底板之下**的一圈暗底，把「暗板外沿到岩壁之间那条缝」盖住（同一层高度上不该透出天）。
        // 压到 BASE_Y 之下、颜色取暗底：这样它既不会盖住岛缘那圈地形（地形的顶面都在底板之上），
        // 也不会读成一圈灰岩唇——第一版铺在底板之上、用了岩石灰，正面看就是一个「灰碗」，地形全被压在碗底。
        hullRim(out, entry, islandRing(-0.34f), ring, BASE_Y - 0.02f, mix(DARK_BASE, EMPTY_TILE, 0.35f));
        hullRing(out, entry, ring, 5, 1f, 1f, BASE_Y, FLOOR_Y, rockTop, rockBottom);
        float shelfY = FLOOR_Y - ROCK_TIP * 0.50f;
        hullRing(out, entry, ring, 2, 1f, 0.74f, FLOOR_Y, shelfY, rockBottom, rockMid);
        float tipY = FLOOR_Y - ROCK_TIP;
        hullRing(out, entry, ring, 2, 0.74f, 0.34f, shelfY, tipY, rockMid, tipRgb);
        hullCap(out, entry, ring, 0.34f, tipY, tipRgb);
    }

    /**
     * 一圈岩壁：同一圈轮廓按 {@code topScale}／{@code bottomScale} 缩到两档，两档之间每条边分 {@code bands} 层
     * 四边形——层与层之间明暗一跳，光溜溜的一圈灰土就读成凿出来的岩层理。
     *
     * <p>上段两档同比例＝竖直；收口只做在 {@link #FLOOR_Y} **以下**（本类踩过两次的病史：
     * 上段一收口，岛缘那截竖直裙边就露到岩体外面，岛底又是一排板子）。</p>
     */
    private static void hullRing(VertexConsumer out, PoseStack.Pose entry, float[] ring, int bands,
                                 float topScale, float bottomScale, float topY, float bottomY,
                                 int topRgb, int bottomRgb) {
        int count = ring.length / 2;
        float span = topY - bottomY;
        for (int k = 0; k < count; k++) {
            int next = (k + 1) % count;
            float around = 1f + 0.05f * (float) Math.sin(k * 0.9f + 1.2f);
            for (int b = 0; b < bands; b++) {
                hullQuads++;
                float t0 = (float) b / bands, t1 = (float) (b + 1) / bands;
                float s0 = bottomScale + (topScale - bottomScale) * t0;
                float s1 = bottomScale + (topScale - bottomScale) * t1;
                float lit = around * (0.90f + 0.16f * hullNoise(b));
                flatQuad(out, entry,
                        ring[k * 2] * s1, bottomY + span * t1, SPIN_CENTER_Z - ring[k * 2 + 1] * s1,
                        ring[next * 2] * s1, bottomY + span * t1, SPIN_CENTER_Z - ring[next * 2 + 1] * s1,
                        ring[next * 2] * s0, bottomY + span * t0, SPIN_CENTER_Z - ring[next * 2 + 1] * s0,
                        ring[k * 2] * s0, bottomY + span * t0, SPIN_CENTER_Z - ring[k * 2 + 1] * s0,
                        shade(mix(bottomRgb, topRgb, t1), lit), shade(mix(bottomRgb, topRgb, t0), lit));
            }
        }
    }

    /**
     * 岩壁的横向层理噪声（0–1）：按「竖直第几带」取定值——同一条带整圈同色（相邻两段不会裂出色缝），
     * 带与带之间明暗一跳，光溜溜的灰碗就读成一层层凿出来的岩面（同层带的半径不变，也不会裂出天空缝）。
     */
    private static float hullNoise(int band) {
        float v = (float) Math.sin(band * 78.233f + 12.9898f) * 43758.5453f;
        return v - (float) Math.floor(v);
    }

    /** 岩尖底面：以轮廓中心为扇心盖住收口那一圈，不然从底下往上看是个洞。 */
    private static void hullCap(VertexConsumer out, PoseStack.Pose entry, float[] ring, float scale,
                                float y, int rgb) {
        int count = ring.length / 2;
        for (int k = 0; k < count; k++) {
            hullQuads++;
            int next = (k + 1) % count;
            float ax = ring[k * 2] * scale, az = ring[k * 2 + 1] * scale;
            float bx = ring[next * 2] * scale, bz = ring[next * 2 + 1] * scale;
            flatQuad(out, entry, 0f, y, SPIN_CENTER_Z, ax, y, SPIN_CENTER_Z - az,
                    bx, y, SPIN_CENTER_Z - bz, 0f, y, SPIN_CENTER_Z, rgb, rgb);
        }
    }

    /**
     * 岛缘岩台：把暗板那圈的外沿与岩壁顶圈之间的缝盖住——同一层高度上不该透出天。
     *
     * <p>暗板只画到「离岛缘小半格」的地方（见 {@link #PLATE_FIT}），从斜上方看，暗板外沿到岩壁之间
     * 本来会露出一条透天的缝；这一圈岩台从暗板底下伸出去、与岩壁顶圈对齐，缝就没了。</p>
     */
    private static void hullRim(VertexConsumer out, PoseStack.Pose entry, float[] inner, float[] outer,
                                float y, int rgb) {
        int count = inner.length / 2;
        for (int k = 0; k < count; k++) {
            hullQuads++;
            int next = (k + 1) % count;
            flatQuad(out, entry, inner[k * 2], y, SPIN_CENTER_Z - inner[k * 2 + 1],
                    inner[next * 2], y, SPIN_CENTER_Z - inner[next * 2 + 1],
                    outer[next * 2], y, SPIN_CENTER_Z - outer[next * 2 + 1],
                    outer[k * 2], y, SPIN_CENTER_Z - outer[k * 2 + 1], rgb, rgb);
        }
    }

    /**
     * 岛缘掩码：每绘制格一个布尔——不在岛上的格按暗格画（{@link Mesh#addDark}），不留空洞。
     *
     * <p>树冠格豁免（调用方判）：森林被切角会让「窗里树叶数 ＝ 门内画出的树冠数」对不上，
     * 而树的语义本来就是「长在岛缘也认得出」。</p>
     */
    private static boolean[] islandMask(int size, int rows, float unitZ) {
        boolean[] island = new boolean[rows * size];
        float span = unitZ * ROW_MERGE;
        for (int drawn = 0; drawn < rows; drawn++) {
            float pz = (drawn - (rows - 1) * 0.5f) * span;
            for (int gx = 0; gx < size; gx++) island[drawn * size + gx] = onIsland(cellLocalX(gx, size), pz, 1f);
        }
        return island;
    }

    /**
     * 这一格在不在岛上；{@code scale} 把点推远（等价于把岛缘收小）——掩掉的格再用一次
     * {@link #PLATE_FIT} 判「它那块暗板会不会伸到岩壁外面」，会伸出去的就干脆不画（宁可少一块暗板，
     * 也不许有悬在岩壁外的板子）。
     */
    private static boolean onIsland(float px, float pz, float scale) {
        return islandQ(px * scale, pz * scale) <= 1f + islandWobble(px, pz);
    }

    private static float islandQ(float px, float pz) {
        float nx = Math.abs(px) / (PLATE_SPAN * 0.5f), nz = Math.abs(pz) / (DEPTH * 0.5f);
        return (float) (Math.pow(nx, ISLAND_POWER) + Math.pow(nz, ISLAND_POWER));
    }

    /** 边线的低频起伏：三条与五条波瓣各占一份，轮廓读起来是「天然岛」而不是圆角矩形。 */
    private static float islandWobble(float px, float pz) {
        float theta = (float) Math.atan2(pz, px);
        return ISLAND_WOBBLE * (0.62f * (float) Math.sin(theta * 3f + 0.7f)
                + 0.38f * (float) Math.sin(theta * 5f - 1.3f));
    }

    /**
     * 岩壁轮廓：把 {@link #onIsland} 的边界按角度采 {@link #HULL_POINTS} 个点（同一套公式解出半径），
     * 再往外放 {@link #HULL_MARGIN}——暗格那圈的外沿因此压在岩壁里面，不会露出悬空的暗板。
     */
    private static float[] islandRing() { return islandRing(HULL_MARGIN); }

    private static float[] islandRing(float margin) {
        float[] ring = new float[HULL_POINTS * 2];
        float ax = Math.max(0.06f, PLATE_SPAN * 0.5f + margin), az = Math.max(0.06f, DEPTH * 0.5f + margin);
        for (int k = 0; k < HULL_POINTS; k++) {
            double theta = k * 2.0 * Math.PI / HULL_POINTS;
            float cos = (float) Math.cos(theta), sin = (float) Math.sin(theta);
            float q = (float) (Math.pow(Math.abs(cos), ISLAND_POWER) / Math.pow(ax, ISLAND_POWER)
                    + Math.pow(Math.abs(sin), ISLAND_POWER) / Math.pow(az, ISLAND_POWER));
            float radius = (float) Math.pow((1f + islandWobble(cos, sin)) / Math.max(1e-6f, q),
                    1.0 / ISLAND_POWER);
            ring[k * 2] = radius * cos;
            ring[k * 2 + 1] = radius * sin;
        }
        return ring;
    }

    /**
     * 地形本体：每格再切成 {@code subDiv × subDiv} 根**子柱**，子柱顶铺地表、柱间落差画崖面；
     * 水面整格保持水平（切了反而把水面拉成斜坡）。
     *
     * <p>提交纪律：{@code MultiBufferSource} 里每取一个「共享」渲染类型都会立刻收口上一个共享缓冲，
     * 所以同一趟里只写一个渲染类型——不透明地形整趟写完，才切到水面那一趟，否则手里的顶点流会失效
     * （实机症状：{@code IllegalStateException: Not building!}）。</p>
     */
    private static void terrain(PoseStack pose, MultiBufferSource buffers, Mesh mesh, float open, float time) {
        VertexConsumer solid = buffers.getBuffer(EnergyRenderTypes.TERRAIN);
        cliffFaces = 0;
        waterSurfaces = 0;
        canopyBoxes = 0;
        boolean water = false;
        for (int i = 0; i < mesh.cells; i++) {
            boolean fluid = (mesh.flags[i] & RealmSurvey.WATER) != 0;
            if (!fluid) subTops(solid, pose.last(), mesh, i, open);
            subRisers(solid, pose.last(), mesh, i, open);
            if (mesh.canopy[i] > 0f) canopyBox(solid, pose.last(), mesh, i, open);
            water |= fluid;
        }
        if (!water) return;
        VertexConsumer fluid = buffers.getBuffer(RenderType.translucent());
        for (int i = 0; i < mesh.cells; i++) {
            if ((mesh.flags[i] & RealmSurvey.WATER) != 0) cellTop(fluid, pose.last(), mesh, i, open, time);
        }
    }

    /**
     * 水面那一格的柱顶：水是平的，所以整格一块平板——不切子柱（切了会把水面拉成斜坡），
     *
     * <p>库里的弯路见 {@link #subTops}：柱顶不能按「四个格角各取邻近格均值」去画——那种画法在**行合并**
     * （{@link #ROW_MERGE}）的网格上会取错层级，同一绘制行里上下两个取样行算出的角高不同，两块四边形在
     *  同一处重叠、朝向还不一样，起伏大的世界直接炸成一堆乱插的板子。水面只走整格平板这条路，图的是「水是平的」。</p>
     */
    private static void cellTop(VertexConsumer out, PoseStack.Pose entry, Mesh mesh, int i, float open, float time) {
        waterSurfaces++;
        TextureAtlasSprite cap = mesh.sprites[mesh.sprite[i]];
        TextureAtlasSprite side = mesh.sprites[mesh.sideSprite[i]];
        if (cap == null) cap = side;
        if (cap == null) return;
        float half = mesh.unitU * 0.5f;
        float lift = mesh.lift[i] * open;
        int flags = mesh.flags[i];
        boolean glow = (flags & RealmSurvey.GLOW) != 0;
        float factor = glow ? 1.26f : 0.86f + 0.14f * mesh.lightLevel[i];
        if (mesh.canopy[i] > 0f) factor *= 0.62f;
        if ((flags & RealmSurvey.WATER) != 0) factor *= waterGlint(mesh.gx[i], mesh.gz[i], time);
        int rgb = haze(mesh.color[i], factor, mesh.haze[i], mesh.grade);
        topQuad(out, entry, cap, mesh.light[i], rgb, mesh.x[i] - half, mesh.x[i] + half,
                mesh.zN[i], mesh.zF[i], mesh.baseN[i] + lift, mesh.baseF[i] + lift,
                (flags & RealmSurvey.WATER) != 0);
    }

    /**
     * 一格地表的**子柱顶**：每根子柱一块小平板，高度取该格高度场的子柱中心采样（见 {@link #SUB_MAX}）。
     *
     * <p>贴图按子柱在格内的位置切一块 UV，于是整格顶面读起来还是同一张地表贴图，只是多了细台阶；相邻子柱
     * 之间的落差交给 {@link #subRisers} 画成崖面，所以整块地形始终是实心的。峰值不会被抹平——格心那根子柱
     * 取到的就是本格真高（见 {@link Mesh#latticeAt}），跨格那条边两侧取到的是同一个值，面与面严丝合缝。</p>
     */
    private static void subTops(VertexConsumer out, PoseStack.Pose entry, Mesh mesh, int i, float open) {
        TextureAtlasSprite cap = mesh.sprites[mesh.sprite[i]];
        TextureAtlasSprite side = mesh.sprites[mesh.sideSprite[i]];
        if (cap == null) cap = side;
        if (cap == null) return;
        float half = mesh.unitU * 0.5f;
        int flags = mesh.flags[i];
        boolean glow = (flags & RealmSurvey.GLOW) != 0;
        float factor = glow ? 1.26f : 0.86f + 0.14f * mesh.lightLevel[i];
        if (mesh.canopy[i] > 0f) factor *= 0.62f;
        int rgb = haze(mesh.color[i], factor, mesh.haze[i], mesh.grade);
        int light = mesh.light[i];
        int sub = mesh.subDiv;
        float subW = mesh.unitU / sub;
        float subZ = (mesh.zN[i] - mesh.zF[i]) / sub;
        float u0 = cap.getU(0f), u1 = cap.getU(1f);
        float vN = cap.getV(0f), vF = cap.getV(1f);
        int row0 = mesh.subRow0(i), col0 = mesh.subCol0(i);
        for (int b = 0; b < sub; b++) for (int a = 0; a < sub; a++) {
            float y = mesh.subH[(row0 + b) * mesh.subCols + col0 + a] * open;
            float x0 = mesh.x[i] - half + a * subW, x1 = x0 + subW;
            float zn = mesh.zN[i] - b * subZ, zf = zn - subZ;
            float steep = steepness(mesh, col0 + a, row0 + b, subW, subZ);
            int shaded = shade(rgb, Mth.clamp(1.05f - SLOPE_SHADE * steep, SLOPE_MIN, SLOPE_MAX));
            subQuad(out, entry, light, shaded, x0, x1, zn, zf, y,
                    u0 + (u1 - u0) * a / sub, u0 + (u1 - u0) * (a + 1) / sub,
                    vN + (vF - vN) * b / sub, vN + (vF - vN) * (b + 1) / sub);
        }
    }

    /** 子柱顶面：一块水平小四边形，UV 只取整格贴图里属于这根子柱的那一小块。 */
    private static void subQuad(VertexConsumer out, PoseStack.Pose entry, int light, int rgb,
                                float x0, float x1, float zN, float zF, float y,
                                float u0, float u1, float vN, float vF) {
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(0f, DEPTH, BAND)).normalize();
        vertex(out, entry, x0, y, zN, u0, vN, rgb, 0xFF, light, normal);
        vertex(out, entry, x1, y, zN, u1, vN, rgb, 0xFF, light, normal);
        vertex(out, entry, x1, y, zF, u1, vF, rgb, 0xFF, light, normal);
        vertex(out, entry, x0, y, zF, u0, vF, rgb, 0xFF, light, normal);
    }

    /**
     * 水面的波光：每个格按自己的格号取一条慢正弦，幅度压在 ±9% 以内——相邻两帧的差远小于像素比较阈值，
     * 因此既有粼粼的反光，又不会把「同一姿态连拍两帧」的噪声基准抬起来。
     */
    private static float waterGlint(int cellX, int cellZ, float time) {
        float phase = cellX * 0.73f + cellZ * 1.31f;
        float slow = (float) Math.sin(time * 0.035f + phase);
        float fast = (float) Math.sin(time * 0.011f + phase * 0.5f);
        return 1f + 0.055f * slow + 0.035f * fast;
    }

    /**
     * 子柱四周的落差面：前（含近沿裙边）／后（含远沿裙边）／左（含外侧裙边）／右，只在真的比邻柱高时才画。
     *
     * <p>四条边的裙边一条都不能少：岛抬到门洞正中并前倾之后，从门外斜着看能一直看到岛底下，
     * 远沿那条裙边要是没画，整片天就从模型底下透出来（实机斜机位截图里岛被切成两块）。
     * 每根子柱只跟**同一层高度场**里的四邻比高低，高的那根画、矮的那根不画——同一处绝不会画出两块面。</p>
     */
    private static void subRisers(VertexConsumer out, PoseStack.Pose entry, Mesh mesh, int i, float open) {
        TextureAtlasSprite side = mesh.sprites[mesh.sideSprite[i]];
        if (side == null) return;
        int sub = mesh.subDiv;
        float half = mesh.unitU * 0.5f;
        float subW = mesh.unitU / sub;
        float zN = mesh.zN[i], zF = mesh.zF[i];
        float subZ = (zN - zF) / sub;
        int light = mesh.light[i];
        int flags = mesh.flags[i];
        boolean glow = (flags & RealmSurvey.GLOW) != 0;
        int rgb = haze(mesh.color[i], glow ? 1.00f : SIDE_SHADE, mesh.haze[i], mesh.grade);
        int skirtRgb = mix(rgb, SKIRT_SHADE, 0.55f);
        float edge = 0.004f;
        int row0 = mesh.subRow0(i), col0 = mesh.subCol0(i);
        for (int b = 0; b < sub; b++) for (int a = 0; a < sub; a++) {
            int sx = col0 + a, sz = row0 + b;
            float y = mesh.subH[sz * mesh.subCols + sx] * open;
            float x0 = mesh.x[i] - half + a * subW, x1 = x0 + subW;
            float zn = zN - b * subZ, zf = zn - subZ;
            boolean nearEdge = sz - 1 < 0;
            float yNear = nearEdge ? FLOOR_Y : mesh.subAt(sx, sz - 1) * open;
            if (nearEdge || y > yNear + edge) {
                cliffFaces++;
                riser(out, entry, side, light, nearEdge ? skirtRgb : rgb, x0, x1, zn,
                        nearEdge ? FLOOR_Y : yNear, y, 0f, 0f, 1f);
            }
            boolean farEdge = sz + 1 >= mesh.subRows;
            float yFar = farEdge ? FLOOR_Y : mesh.subAt(sx, sz + 1) * open;
            if (farEdge || y > yFar + edge) {
                cliffFaces++;
                riser(out, entry, side, light, farEdge ? skirtRgb : rgb, x0, x1, zf,
                        farEdge ? FLOOR_Y : yFar, y, 0f, 0f, -1f);
            }
            boolean leftEdge = sx - 1 < 0;
            float yLeft = leftEdge ? FLOOR_Y : mesh.subAt(sx - 1, sz) * open;
            if (leftEdge || y > yLeft + edge) {
                cliffFaces++;
                riserSpan(out, entry, side, light, leftEdge ? skirtRgb : rgb, x0, zn, zf,
                        yLeft, yLeft, y, y, -1f, 0f, 0f);
            }
            boolean rightEdge = sx + 1 >= mesh.subCols;
            float yRight = rightEdge ? FLOOR_Y : mesh.subAt(sx + 1, sz) * open;
            if (rightEdge || y > yRight + edge) {
                cliffFaces++;
                riserSpan(out, entry, side, light, rightEdge ? skirtRgb : rgb, x1, zn, zf,
                        yRight, yRight, y, y, 1f, 0f, 0f);
            }
        }
    }

    /**
     * 暗格：未勘测＝暗底板＋一块更亮的方形内嵌（读作网格），已勘测的空列＝单块暗底板（读作已知的虚空）。
     *
     * <p>只铺水平的那一块，**不再往下挂前壁**：岛抬到门洞正中以后，那些从 {@link #FLOOR_Y} 往上立的前壁
     * 从侧面看就是一排挂在岛底下的小板（实机原图）。岛的身子是 {@link #plateHull} 一次性包出来的，
     * 暗格只负责「上面那层底板」这一件事。</p>
     */
    private static void dark(PoseStack pose, MultiBufferSource buffers, Mesh mesh, float open) {
        if (mesh.dark == 0) return;
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.FLAT);
        PoseStack.Pose entry = pose.last();
        float half = mesh.unitU * 0.5f;
        for (int i = 0; i < mesh.dark; i++) {
            float x = mesh.dx[i];
            float zN = mesh.darkZ[i], zF = mesh.darkZF[i];
            float baseN = mesh.darkY[i], baseF = mesh.darkYF[i];
            int top = mesh.darkKind[i] == 1 ? DARK_BASE : EMPTY_TILE;
            int bottom = mesh.darkKind[i] == 1 ? DARK_TILE : EMPTY_TILE;
            if (mesh.darkKind[i] == 1) {
                float inset = half * 0.72f, insetN = baseN + (baseF - baseN) * 0.22f;
                float insetF = baseF - (baseF - baseN) * 0.22f;
                flatQuad(out, entry, x - inset, insetN, zN, x + inset, insetN, zN, x + inset, insetF, zF,
                        x - inset, insetF, zF, bottom, bottom);
            }
            flatQuad(out, entry, x - half, baseN, zN, x + half, baseN, zN, x + half, baseF, zF,
                    x - half, baseF, zF, top, top);
        }
    }

    /**
     * 树冠层：离地一层小盒，森林才会读成「树」而不是一片起伏的绿疙瘩。
     *
     * <p>盒底离地 0.045 格：既看得出树是「站」在地上的，也不会因为贴地而和地形糊成一块。
     * 光走的仍是地形那一趟（同一个 TERRAIN 渲染类型），跨类型会让共享缓冲被提前收口。</p>
     */
    private static void canopyBox(VertexConsumer out, PoseStack.Pose entry, Mesh mesh, int i, float open) {
        canopyBoxes++;
        TextureAtlasSprite cap = mesh.sprites[mesh.sprite[i]];
        TextureAtlasSprite side = mesh.sprites[mesh.sideSprite[i]];
        if (cap == null) cap = side;
        if (side == null) return;
        float half = mesh.unitU * 0.5f;
        float x0 = mesh.x[i] - half, x1 = mesh.x[i] + half;
        float top = mesh.baseN[i] + mesh.lift[i] * open + 0.045f + mesh.canopy[i] * open;
        // 叶板落到「本格与四邻的最低顶面」上，并补一块**底面**：落差大的地方它原来悬在半空、
        // 从底下能看到天（实机放大图里读成破洞）。仍是叶板，只是不再浮空透天。
        float bottom = Math.min(mesh.baseN[i] + mesh.lift[i] * open, canopyFloor(mesh, i)) + 0.012f;
        int lit = haze(mesh.color[i], 0.94f, mesh.haze[i], mesh.grade);
        int shaded = haze(mesh.color[i], 0.62f, mesh.haze[i], mesh.grade);
        topQuad(out, entry, cap, mesh.light[i], lit, x0, x1, mesh.zN[i], mesh.zF[i], top, top, false);
        bottomQuad(out, entry, cap, mesh.light[i], shaded, x0, x1, mesh.zN[i], mesh.zF[i], bottom);
        riser(out, entry, side, mesh.light[i], shaded, x0, x1, mesh.zN[i], bottom, top, 0f, 0f, 1f);
        riser(out, entry, side, mesh.light[i], shaded, x0, x1, mesh.zF[i], bottom, top, 0f, 0f, -1f);
        riserSpan(out, entry, side, mesh.light[i], shaded, x0, mesh.zN[i], mesh.zF[i],
                bottom, bottom, top, top, -1f, 0f, 0f);
        riserSpan(out, entry, side, mesh.light[i], shaded, x1, mesh.zN[i], mesh.zF[i],
                bottom, bottom, top, top, 1f, 0f, 0f);
    }

    /** 四邻里最低的柱顶（本格自己也参与比较）：叶板落到这个高度上，落差大的地方就不再悬空透天。 */
    private static float canopyFloor(Mesh mesh, int i) {
        float low = mesh.baseN[i] + mesh.lift[i];
        int gx = mesh.gx[i], gz = mesh.gz[i];
        for (int[] step : SHORE_STEPS) {
            int x = gx + step[0], z = gz + step[1];
            if (x < 0 || z < 0 || x >= mesh.width || z >= mesh.width) continue;
            low = Math.min(low, mesh.topAt(x, z));
        }
        return low;
    }

    /** 树冠底板：与 {@link #topQuad} 同一块面、反着绕，朝下——不然从岛底下往上看是个空洞。 */
    private static void bottomQuad(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light,
                                   int rgb, float x0, float x1, float zN, float zF, float y) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vN = sprite.getV(0f), vF = sprite.getV(1f);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(0f, -DEPTH, BAND)).normalize();
        vertex(out, entry, x1, y, zN, u1, vN, rgb, 0xFF, light, normal);
        vertex(out, entry, x0, y, zN, u0, vN, rgb, 0xFF, light, normal);
        vertex(out, entry, x0, y, zF, u0, vF, rgb, 0xFF, light, normal);
        vertex(out, entry, x1, y, zF, u1, vF, rgb, 0xFF, light, normal);
    }

    /** 一格柱顶：随行带前倾（近沿低、远沿高）的四边形，铺出连续地表。 */
    private static void topQuad(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light,
                                int rgb, float x0, float x1, float zN, float zF, float yN, float yF, boolean water) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vN = sprite.getV(0f), vF = sprite.getV(1f);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(0f, DEPTH, BAND)).normalize();
        vertex(out, entry, x0, yN, zN, u0, vN, rgb, water ? 0xE0 : 0xFF, light, normal);
        vertex(out, entry, x1, yN, zN, u1, vN, rgb, water ? 0xE0 : 0xFF, light, normal);
        vertex(out, entry, x1, yF, zF, u1, vF, rgb, water ? 0xE0 : 0xFF, light, normal);
        vertex(out, entry, x0, yF, zF, u0, vF, rgb, water ? 0xE0 : 0xFF, light, normal);
    }

    /** 一道横向崖面：沿 z 平面从 bottom 拉到 top，用于前后落差与近沿／外侧裙边。 */
    private static void riser(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light, int rgb,
                              float x0, float x1, float z, float bottom, float top, float nx, float ny, float nz) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vBottom = sprite.getV(1f), vTop = sprite.getV(BODY_V0);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(nx, ny, nz)).normalize();
        int seg = riserSegments(top - bottom);
        for (int k = 0; k < seg; k++) {
            float y0 = bottom + (top - bottom) * k / seg;
            float y1 = bottom + (top - bottom) * (k + 1) / seg;
            vertex(out, entry, x0, y0, z, u0, vBottom, rgb, 0xFF, light, normal);
            vertex(out, entry, x1, y0, z, u1, vBottom, rgb, 0xFF, light, normal);
            vertex(out, entry, x1, y1, z, u1, vTop, rgb, 0xFF, light, normal);
            vertex(out, entry, x0, y1, z, u0, vTop, rgb, 0xFF, light, normal);
        }
    }

    /** 一道纵向崖面：沿 x 平面，上缘与下缘各自随行带前倾（相邻两列的落差面）。 */
    private static void riserSpan(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light,
                                  int rgb, float x, float zN, float zF, float bottomN, float bottomF,
                                  float topN, float topF, float nx, float ny, float nz) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vBottom = sprite.getV(1f), vTop = sprite.getV(BODY_V0);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(nx, ny, nz)).normalize();
        int seg = riserSegments(Math.max(topN, topF) - Math.min(bottomN, bottomF));
        for (int k = 0; k < seg; k++) {
            float f0 = (float) k / seg, f1 = (float) (k + 1) / seg;
            float ybN = bottomN + (topN - bottomN) * f0, ybF = bottomF + (topF - bottomF) * f0;
            float ytN = bottomN + (topN - bottomN) * f1, ytF = bottomF + (topF - bottomF) * f1;
            vertex(out, entry, x, ybN, zN, u0, vBottom, rgb, 0xFF, light, normal);
            vertex(out, entry, x, ybF, zF, u1, vBottom, rgb, 0xFF, light, normal);
            vertex(out, entry, x, ytF, zF, u1, vTop, rgb, 0xFF, light, normal);
            vertex(out, entry, x, ytN, zN, u0, vTop, rgb, 0xFF, light, normal);
        }
    }

    /**
     * 落差面的分段数：每段约 {@link #RISER_TILE} 高、铺一幅完整的侧面贴图。
     *
     * <p>旧版一面一整条贴图（{@link #BODY_V0} 到贴图下沿）铺满整段落差，落差一高侧壁就成了又高又长的竖条纹
     * （2026-09-26 看图暴露）。分段后同一条贴图按格高重复，长崖面读起来是成层的地层而不是被拉长的条纹；
     * 段数封顶 {@link #RISER_SEG_MAX}，大窗不至于逐帧提交太多顶点。</p>
     */
    private static int riserSegments(float height) {
        return Mth.clamp((int) Math.ceil(Math.abs(height) / RISER_TILE), 1, RISER_SEG_MAX);
    }

    /**
     * 地平线暖光：4×4 片四角插值的软光带，四周收到 0 透明度、中心最亮。
     *
     * <p>旧版是四个上下叠放的梯形四边形，各片一个常数透明度——天幕被雾洗干净时看不出来，
     * 一旦天幕干净了，那几条直边就会读成「天上一块浅色矩形」（实机像素扫描：左边界正好落在外圈梯形的边上）。</p>
     */
    private static void horizonGlow(VertexConsumer out, PoseStack.Pose entry, float horizon, int rgb) {
        float halfW = OPENING_WIDTH * 0.5f + 0.05f;
        float[] xs = {-halfW, -halfW * 0.45f, 0f, halfW * 0.45f, halfW};
        float[] wa = {0f, 0.60f, 1f, 0.60f, 0f};
        float[] ys = {horizon - 0.34f, horizon - 0.14f, horizon + 0.02f, horizon + 0.18f, horizon + 0.36f};
        float[] ya = {0f, 0.70f, 1f, 0.50f, 0f};
        float peak = 0.30f;
        for (int row = 0; row < 4; row++) for (int col = 0; col < 4; col++) {
            softQuad(out, entry, xs[col], ys[row], xs[col + 1], ys[row + 1], rgb,
                    peak * wa[col] * ya[row], peak * wa[col + 1] * ya[row],
                    peak * wa[col] * ya[row + 1], peak * wa[col + 1] * ya[row + 1]);
        }
    }

    /** 一片四角各带透明度的薄雾：四角插值，因此片与片之间看不到拼缝；都贴在幕布之前一线。 */
    private static void softQuad(VertexConsumer out, PoseStack.Pose entry, float x0, float y0, float x1, float y1,
                                 int rgb, float a00, float a10, float a01, float a11) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        out.addVertex(entry.pose(), x0, y0, CURTAIN_Z + 0.01f).setColor(r, g, b, a00);
        out.addVertex(entry.pose(), x1, y0, CURTAIN_Z + 0.01f).setColor(r, g, b, a10);
        out.addVertex(entry.pose(), x1, y1, CURTAIN_Z + 0.01f).setColor(r, g, b, a11);
        out.addVertex(entry.pose(), x0, y1, CURTAIN_Z + 0.01f).setColor(r, g, b, a01);
    }

    private static void flatQuad(VertexConsumer out, PoseStack.Pose entry,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 float x2, float y2, float z2, float x3, float y3, float z3, int c0, int c1) {
        flatVertex(out, entry, x0, y0, z0, c0);
        flatVertex(out, entry, x1, y1, z1, c0);
        flatVertex(out, entry, x2, y2, z2, c1);
        flatVertex(out, entry, x3, y3, z3, c1);
    }

    private static void flatVertex(VertexConsumer out, PoseStack.Pose entry, float x, float y, float z, int rgb) {
        out.addVertex(entry.pose(), x, y, z)
                .setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1f);
    }

    private static int haze(int rgb, float factor, float amount, SandboxPalette.Grade grade) {
        return mix(shade(rgb, factor), grade.haze(), amount);
    }

    /**
     * 取当前该画的网格：**数据没变就一格不重铺**，数据变了也**不在一帧里整块重铺**——按
     * {@link #REBUILD_CELLS_PER_FRAME} 每帧推进若干行（分片限时），建好之前先接着画上一份。
     *
     * <p>首帧还没有上一份可顶：这时返回 null（调用方跳过这一帧），**不画半份网格**——半份网格的子柱
     * 高度场还没铺（{@code subdivide} 只在收尾跑），照着画会越界。</p>
     */
    private static long lastSliceNanos = 0L;

    private static Mesh mesh(SandboxClientCache.Snapshot snapshot, ResourceLocation dimension) {
        if (snapshot == cachedSnapshot && cachedMesh != null) return cachedMesh;
        long nowNanos = System.nanoTime();
        long minIntervalNanos = 1_000_000_000L / Math.max(5, com.arsenalgraft.config.ArsenalConfig.sandboxMaxRefreshFps());
        if (cachedMesh != null && nowNanos - lastSliceNanos < minIntervalNanos) {
            return cachedMesh;
        }
        lastSliceNanos = nowNanos;
        if (pending == null || pending.snapshot != snapshot) {
            pending = prepare(snapshot);
            pendingFrames = 0;
        }
        int visited = 0;
        while (pending.row < pending.size
                && (visited == 0 || visited + pending.size <= REBUILD_CELLS_PER_FRAME)) {
            emit(pending, pending.row, pending.row + 1);
            pending.row++;
            visited += pending.size;
        }
        lastSliceCells = visited;
        maxSliceCells = Math.max(maxSliceCells, visited);
        pendingFrames++;
        maxRebuildFrames = Math.max(maxRebuildFrames, pendingFrames);
        if (pending.row >= pending.size) {
            finish(pending);
            cachedMesh = pending.mesh;
            cachedSnapshot = pending.snapshot;
            cachedDimension = dimension;
            builds++;
            pending = null;
        }
        return cachedMesh;
    }

    /** 重建的准备阶段（分类／台地／降噪／岛缘掩膜）：逐帧往前推的是后面的逐格铺面，见 {@link #emit}。 */
    private static Plan prepare(SandboxClientCache.Snapshot snapshot) {
        RealmSurvey.Grid grid = snapshot.grid();
        List<BlockState> palette = snapshot.palette();
        int size = grid.size(), step = snapshot.step();
        /** 横向一格画多宽：**与纵深同尺**（{@link #PLATE_SPAN} ÷ 取样边长），沙盘才是等比缩小的世界；
         *  旧版这里用门洞宽度，横向被拉宽 1.78 倍，地形看着就是一片糊开的马赛克。 */
        float unitU = PLATE_SPAN / size;
        float unitZ = DEPTH / size;
        float unitY = BAND / size;

        // ① 分类：树叶／原木算「树冠」，不参与地形高度，否则森林会被画成一片起伏的绿疙瘩。
        float[] ground = new float[size * size];
        boolean[] canopy = new boolean[size * size];
        int[] tints = new int[16];
        float water = 0f, snow = 0f, sand = 0f, tree = 0f, lightSum = 0f;
        int total = 0;
        int leafy = 0;
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int at = gz * size + gx;
            int cell = grid.cell(gx, gz);
            if (!RealmSurvey.sampled(cell) || RealmSurvey.empty(cell)) { ground[at] = Float.NaN; continue; }
            total++;
            int material = RealmSurvey.material(cell);
            BlockState state = material < 0 || material >= palette.size() ? null : palette.get(material);
            boolean leaves = state != null && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS));
            canopy[at] = leaves;
            if (leaves) leafy++;
            ground[at] = leaves ? Float.NaN : RealmSurvey.height(cell);
            tints[RealmSurvey.tint(cell) & 15]++;
            lightSum += Math.max(MIN_LIGHT, Math.min(15, RealmSurvey.light(cell))) / 15f;
            if ((RealmSurvey.flags(cell) & RealmSurvey.WATER) != 0) water++;
            else if (state != null && (state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.ICE))) snow++;
            else if (state != null && (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND))) sand++;
            if (leaves) tree++;
        }
        fillGround(ground, size);
        float minH = Float.MAX_VALUE;
        for (float value : ground) if (!Float.isNaN(value)) minH = Math.min(minH, value);
        if (minH == Float.MAX_VALUE) minH = 0f;
        float[] lift = new float[size * size];
        for (int i = 0; i < lift.length; i++) {
            if (Float.isNaN(ground[i])) { ground[i] = minH; lift[i] = 0f; }
            else lift[i] = reliefFor(ground[i] - minH);
        }
        smooth(lift, grid, size);

        // ② 台地：每 ROW_MERGE 行取样画成一行，取组内均值写回组里每一格。
        float[] terrace = mergeRows(lift, size);
        float inverse = total == 0 ? 0f : 1f / total;
        SandboxPalette.Grade grade = SandboxPalette.grade(water * inverse, snow * inverse, sand * inverse,
                tree * inverse, total == 0 ? 0.5f : lightSum * inverse, dominantTint(tints));

        // ②b 顶面降噪（用户 2026-09-26 点名「太丑」的第一条）：材质先按「地形类」聚成六类，再逐格做一次
        //     3×3 多数表决——少数派的格改用邻域里多数派的材质贴图与染色，高度、光照、水面与树冠仍归各格自己。
        //     保留原版贴图，只把「一格一块拼出来的百衲被」抹平。
        int[] appearance = voteAppearance(grid, palette, canopy, size);

        Mesh mesh = new Mesh(unitU, unitZ, unitY, terrace, size, grade);
        mesh.leafyCells = leafy;
        mesh.sprites = new TextureAtlasSprite[Math.max(1, palette.size()) * 2 + 1];
        mesh.canopy = new float[size * size];
        // ③ 岛缘（用户 2026-09-26 点名「太丑」的第二条）：四角收进去的有机轮廓。掩掉的绘制格按暗格画，
        //    不留空洞；树冠格豁免——森林被切角会让「窗里树叶数 ＝ 门内画出的树冠数」这条机检对不上。
        boolean[] island = islandMask(size, mesh.rows, unitZ);
        /** 每绘制格一份高度（真格才有值）：子柱高度场就从它插出来，缺格留给 {@link Mesh#fillLattice} 就近补。 */
        float[] cellHeights = new float[size * mesh.rows];
        Arrays.fill(cellHeights, Float.NaN);
        boolean[] flatCell = new boolean[size * mesh.rows];
        return new Plan(snapshot, grid, palette, size, unitZ, unitY, canopy, appearance, island,
                cellHeights, flatCell, terrace, ground, mesh);
    }

    /** 铺绘制格：分片重建每帧只推若干行（{@link #REBUILD_CELLS_PER_FRAME}），建好之前接着画上一份。 */
    private static void emit(Plan plan, int fromRow, int toRow) {
        RealmSurvey.Grid grid = plan.grid;
        List<BlockState> palette = plan.palette;
        int size = plan.size;
        float unitZ = plan.unitZ;
        float unitY = plan.unitY;
        boolean[] canopy = plan.canopy;
        int[] appearance = plan.appearance;
        boolean[] island = plan.island;
        float[] cellHeights = plan.cellHeights;
        boolean[] flatCell = plan.flatCell;
        float[] terrace = plan.terrace;
        float[] ground = plan.ground;
        Mesh mesh = plan.mesh;
        for (int gz = fromRow; gz < toRow; gz++) for (int gx = 0; gx < size; gx++) {
            int cell = grid.cell(gx, gz);
            int at = gz * size + gx;
            int row = size - 1 - gz;
            int drawn = row / ROW_MERGE;
            float span = unitZ * ROW_MERGE;
            float band = unitY * ROW_MERGE;
            float x = cellLocalX(gx, size);
            float zN = PLATE_NEAR_Z - drawn * span, zF = zN - span;
            float baseN = BASE_Y + drawn * band, baseF = baseN + band;
            if (!island[drawn * size + gx] && !canopy[at]) {
                // 掩掉的格按暗格画（不留空洞）；但整块板子会伸到岩壁外面的那些干脆不画——宁可少一块暗板，
                // 也不许有悬在岩壁外的板子（岛缘岩台那一圈会把这条缝盖住，见 plateHull）。
                float pz = (drawn - (mesh.rows - 1) * 0.5f) * span;
                if (onIsland(x, pz, PLATE_FIT)) mesh.addDark(x, zN, zF, baseN, baseF, 0);
                continue;
            }
            int material = RealmSurvey.sampled(cell) ? RealmSurvey.material(cell) : -1;
            BlockState state = material < 0 || material >= palette.size() ? null : palette.get(material);
            if (state == null || state.isAir()) {
                mesh.addDark(x, zN, zF, baseN, baseF, cell == 0 ? 1 : 0);
                continue;
            }
            int flags = RealmSurvey.flags(cell);
            int stored = Math.max(MIN_LIGHT, Math.min(15, RealmSurvey.light(cell)));
            int packed = LightTexture.pack(stored, 15);
            int look = appearance[at] >= 0 ? appearance[at] : material;
            BlockState lookState = look >= 0 && look < palette.size() ? palette.get(look) : state;
            int capSprite = sprite(lookState, mesh.sprites, look * 2, true);
            int sideSprite = sprite(lookState, mesh.sprites, look * 2 + 1, false);
            float relief = terrace[at];
            if (canopy[at]) {
                float above = Math.max(0f, RealmSurvey.height(cell) - ground[at]);
                mesh.canopy[at] = Mth.clamp(above * RELIEF_PER_BLOCK * 2.2f, CANOPY_MIN, CANOPY_MAX);
                mesh.canopyCount++;
            }
            float depth = row / (float) Math.max(1, size - 1);
            int edge = Math.min(Math.min(gx, size - 1 - gx), Math.min(gz, size - 1 - gz));
            float valley = 1f - Math.min(1f, relief / Math.max(0.05f, MAX_RELIEF)) * 0.55f;
            float air = depth * valley + EDGE_AIR * Math.max(0f, 1f - edge / EDGE_FADE);
            int rgb = tint(lookState, RealmSurvey.tint(cell), flags);
            if ((flags & RealmSurvey.WATER) != 0 && shoreline(grid, gx, gz, size)) rgb = mix(rgb, SHORE_TINT, 0.22f);
            cellHeights[drawn * size + gx] = relief;
            flatCell[drawn * size + gx] = (flags & RealmSurvey.WATER) != 0;
            mesh.add(x, zN, zF, baseN, baseF, relief, packed, rgb, flags, stored / 15f, air,
                    capSprite, sideSprite, gx, gz);
        }
    }

    /** 重建收尾：子柱高度场与起伏读数只在整个网格铺完之后算一次。 */
    private static void finish(Plan plan) {
        plan.mesh.subdivide(plan.cellHeights, plan.flatCell);
        plan.mesh.reliefRange = plan.mesh.maxLift - plan.mesh.minLift;
    }

    /** 一次重建的中间状态：准备阶段算好的取样／分类结果，加上一个逐帧往前推的行游标。 */
    private static final class Plan {
        private final SandboxClientCache.Snapshot snapshot;
        private final RealmSurvey.Grid grid;
        private final List<BlockState> palette;
        private final int size;
        private final float unitZ;
        private final float unitY;
        private final boolean[] canopy;
        private final int[] appearance;
        private final boolean[] island;
        private final float[] cellHeights;
        private final boolean[] flatCell;
        private final float[] terrace;
        private final float[] ground;
        private final Mesh mesh;
        private int row;

        private Plan(SandboxClientCache.Snapshot snapshot, RealmSurvey.Grid grid, List<BlockState> palette, int size,
                     float unitZ, float unitY, boolean[] canopy, int[] appearance, boolean[] island,
                     float[] cellHeights, boolean[] flatCell, float[] terrace, float[] ground, Mesh mesh) {
            this.snapshot = snapshot;
            this.grid = grid;
            this.palette = palette;
            this.size = size;
            this.unitZ = unitZ;
            this.unitY = unitY;
            this.canopy = canopy;
            this.appearance = appearance;
            this.island = island;
            this.cellHeights = cellHeights;
            this.flatCell = flatCell;
            this.terrace = terrace;
            this.ground = ground;
            this.mesh = mesh;
        }
    }

    /**
     * 这一根子柱有多陡（0＝平，越大越陡）：左右／前后四邻的顶高差，按子柱自身的宽与深摊成坡度。
     *
     * <p>用它给顶面做「陡的压暗、平的提亮」——门里那座山才立得起来（用户 2026-09-26「太丑」里的第三条）。
     * 用坡度大小而不是固定光向，是因为地块在自转：固定光向会跟着转，看着像灯装在模型上。</p>
     */
    private static float steepness(Mesh mesh, int subX, int subZ, float stepX, float stepZ) {
        float h = mesh.subAt(subX, subZ);
        float dx = (h - mesh.subAt(subX - 1, subZ) + h - mesh.subAt(subX + 1, subZ)) * 0.5f / Math.max(1e-4f, stepX);
        float dz = (h - mesh.subAt(subX, subZ - 1) + h - mesh.subAt(subX, subZ + 1)) * 0.5f / Math.max(1e-4f, stepZ);
        return Math.min(1.4f, (float) Math.sqrt(dx * dx + dz * dz));
    }

    /**
     * 一格地表归到哪一「地形类」：0 草叶／1 土沙／2 石／3 雪冰／4 木／5 其他。
     *
     * <p>顶面降噪靠它——同一类里的不同方块（草、苔、蕨…）在缩微图上本来就读成一片，先把它们聚成六类，
     * 再让少数派的格跟着邻域的多数类走，百衲被才会散开。</p>
     */
    private static int terrainClass(BlockState state) {
        if (state == null) return -1;
        if (state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.ICE)
                || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE)) return 3;
        if (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY)) return 1;
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MOSS_BLOCK) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FLOWERS) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.TALL_GRASS) || state.is(Blocks.VINE)) return 0;
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS)) return 4;
        if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(Blocks.DEEPSLATE) || state.is(Blocks.CALCITE) || state.is(Blocks.TUFF)
                || state.is(Blocks.OBSIDIAN) || state.is(Blocks.BASALT) || state.is(Blocks.BLACKSTONE)) return 2;
        return 5;
    }

    /**
     * 每一格「顶面长什么样」的表决结果（{@link #terrainClass} 的 3×3 多数派）。
     *
     * <p>返回材质下标；-1＝这一格没有可用的邻居。水面、树冠、暗格一律不参与表决（它们的样子要留住）。
     * 表决只改贴图与染色，高度、光照、水面与树冠仍由各自的格决定——所以不会把山抹平，也不会把水填成草。</p>
     */
    private static int[] voteAppearance(RealmSurvey.Grid grid, List<BlockState> palette, boolean[] canopy, int size) {
        int[] klass = new int[size * size];
        int[] appearance = new int[size * size];
        Arrays.fill(klass, -1);
        Arrays.fill(appearance, -1);
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int cell = grid.cell(gx, gz);
            int at = gz * size + gx;
            if (!RealmSurvey.sampled(cell) || canopy[at]) continue;
            if ((RealmSurvey.flags(cell) & RealmSurvey.WATER) != 0) continue;
            int material = RealmSurvey.material(cell);
            if (material < 0 || material >= palette.size()) continue;
            klass[at] = terrainClass(palette.get(material));
            appearance[at] = material;
        }
        int[] weight = new int[6];
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int at = gz * size + gx;
            if (klass[at] < 0) continue;
            Arrays.fill(weight, 0);
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int x = gx + dx, z = gz + dz;
                if (x < 0 || z < 0 || x >= size || z >= size) continue;
                int found = klass[z * size + x];
                if (found < 0) continue;
                weight[found] += dx == 0 && dz == 0 ? 3 : 1;
            }
            int best = klass[at];
            for (int k = 0; k < weight.length; k++) if (weight[k] > weight[best]) best = k;
            if (best == klass[at]) continue;
            int near = -1;
            for (int span = 1; span <= 2 && near < 0; span++) {
                for (int dz = -span; dz <= span && near < 0; dz++) for (int dx = -span; dx <= span; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != span) continue;
                    int x = gx + dx, z = gz + dz;
                    if (x < 0 || z < 0 || x >= size || z >= size) continue;
                    int found = z * size + x;
                    if (klass[found] == best && appearance[found] >= 0) { near = appearance[found]; break; }
                }
            }
            if (near >= 0) appearance[at] = near;
        }
        return appearance;
    }

    /** 一格切几刀：格子少就切 {@link #SUB_MAX} 刀；格子多到子柱数要失控时自动降到 2、再降到 1（＝不切）。 */
    private static int subDivFor(int drawnCells) {
        if (drawnCells * SUB_MAX * SUB_MAX <= SUB_BUDGET) return SUB_MAX;
        return drawnCells * 4 <= SUB_BUDGET ? 2 : 1;
    }

    /** 沙盘单位的小数读数（直接进实机结果，红的时候一眼看出是哪一项不成立）。 */
    private static String fixed(float value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value);
    }

    /** 绝对尺度 + 软拐点：平的就是平的，高山压成宽台地而不是顶满门洞（实机断言直接读这条曲线）。 */
    public static float reliefFor(float blocks) {
        float linear = Math.min(blocks, KNEE_BLOCKS) * RELIEF_PER_BLOCK;
        float excess = Math.max(0f, blocks - KNEE_BLOCKS) * RELIEF_PER_BLOCK;
        float knee = Math.min(MAX_RELIEF, KNEE_BLOCKS * RELIEF_PER_BLOCK);
        return Math.min(MAX_RELIEF,
                linear + (MAX_RELIEF - knee) * (1f - (float) Math.exp(-excess * KNEE_COMPRESS)) * 0.999f);
    }

    /** 树冠格的地面高度：取半径 2 内地面格的中位，否则树冠会把地形整个顶起来。 */
    private static void fillGround(float[] ground, int size) {
        float[] copy = ground.clone();
        float[] near = new float[25];
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int at = gz * size + gx;
            if (!Float.isNaN(copy[at])) continue;
            int found = 0;
            for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                int x = gx + dx, z = gz + dz;
                if (x < 0 || z < 0 || x >= size || z >= size) continue;
                float value = copy[z * size + x];
                if (!Float.isNaN(value)) near[found++] = value;
            }
            if (found == 0) continue;
            Arrays.sort(near, 0, found);
            ground[at] = near[(found - 1) >> 1];
        }
    }

    /** 台地合并：每 ROW_MERGE 个取样行的起伏取均值写回组内每一格，画出来就是一行台地。 */
    private static float[] mergeRows(float[] lift, int size) {
        if (ROW_MERGE <= 1) return lift;
        float[] out = new float[lift.length];
        int rows = (size + ROW_MERGE - 1) / ROW_MERGE;
        for (int drawn = 0; drawn < rows; drawn++) {
            int from = drawn * ROW_MERGE, to = Math.min(size, from + ROW_MERGE);
            for (int gx = 0; gx < size; gx++) {
                float sum = 0f;
                for (int row = from; row < to; row++) sum += lift[row * size + gx];
                float value = sum / (to - from);
                for (int row = from; row < to; row++) out[row * size + gx] = value;
            }
        }
        return out;
    }

    /** 这一格水面是否挨着陆地：水岸亮边靠它。 */
    private static boolean shoreline(RealmSurvey.Grid grid, int gx, int gz, int size) {
        for (int[] direction : SHORE_STEPS) {
            int x = gx + direction[0], z = gz + direction[1];
            if (x < 0 || z < 0 || x >= size || z >= size) continue;
            int cell = grid.cell(x, z);
            if (!RealmSurvey.sampled(cell)) continue;
            if ((RealmSurvey.flags(cell) & RealmSurvey.WATER) == 0) return true;
        }
        return false;
    }

    /** 窗内出现最多的一档群系染色：世界自己的天顶色往它偏一点。 */
    private static int dominantTint(int[] tints) {
        int best = 0;
        for (int index = 1; index < tints.length; index++) if (tints[index] > tints[best]) best = index;
        return RealmSurvey.BIOME_TINTS[best];
    }

    /** 高度场轻度平滑：树冠那种单格尖刺会被抹成缓坡，微缩地形才读得出「地势」而不是一排针。 */
    private static void smooth(float[] lift, RealmSurvey.Grid grid, int size) {
        float[] copy = new float[lift.length];
        for (int pass = 0; pass < SMOOTH_PASSES; pass++) {
            System.arraycopy(lift, 0, copy, 0, lift.length);
            for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
                int idx = gz * size + gx;
                if (!RealmSurvey.sampled(grid.cell(gx, gz))) continue;
                float sum = 0f;
                int found = 0;
                if (gx > 0) { sum += copy[idx - 1]; found++; }
                if (gx < size - 1) { sum += copy[idx + 1]; found++; }
                if (gz > 0) { sum += copy[idx - size]; found++; }
                if (gz < size - 1) { sum += copy[idx + size]; found++; }
                if (found == 0) continue;
                lift[idx] = copy[idx] * SMOOTH_SELF + (sum / found) * (1f - SMOOTH_SELF);
            }
        }
    }

    private static int tint(BlockState state, int tint, int flags) {
        if ((flags & RealmSurvey.WATER) != 0) return WATER_TINT;
        boolean colored = state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FLOWERS) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.VINE) || state.is(Blocks.TALL_GRASS);
        return colored ? RealmSurvey.BIOME_TINTS[tint & 15] : 0xFFFFFF;
    }

    /** 材质贴图：柱顶取模型正上方的贴图（草方块给草皮而不是泥土），柱身取侧面贴图。 */
    private static int sprite(BlockState state, TextureAtlasSprite[] cache, int index, boolean up) {
        if (cache[index] != null) return index;
        BakedModel model = Minecraft.getInstance().getModelManager().getBlockModelShaper().getBlockModel(state);
        TextureAtlasSprite baked = null;
        if (up) {
            List<BakedQuad> quads = model.getQuads(state, Direction.UP, QUAD_RANDOM);
            if (!quads.isEmpty()) baked = quads.getFirst().getSprite();
        } else {
            for (Direction face : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                List<BakedQuad> quads = model.getQuads(state, face, QUAD_RANDOM);
                if (!quads.isEmpty()) { baked = quads.getFirst().getSprite(); break; }
            }
        }
        if (baked == null) baked = model.getParticleIcon();
        cache[index] = baked;
        return index;
    }

    private static int shade(int rgb, float factor) {
        return SandboxPalette.shade(rgb, factor);
    }

    private static int mix(int a, int b, float t) {
        return SandboxPalette.mix(a, b, t);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose entry, float x, float y, float z, float u, float v,
                               int rgb, int alpha, int light, Vector3f normal) {
        out.addVertex(entry.pose(), x, y, z)
                .setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, alpha / 255f)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(normal.x(), normal.y(), normal.z());
    }

    /** 重建好的静态几何：每格的柱位、柱高、贴图、染色与雾化，以及未勘测／空列格的位置。 */
    static final class Mesh {
        private final float unitU;
        private final float unitZ;
        private final float unitY;
        private final int width;
        private final float[] lift;
        private float[] x = new float[64], zN = new float[64], zF = new float[64];
        private float[] baseN = new float[64], baseF = new float[64];
        private int[] light = new int[64];
        private float[] lightLevel = new float[64];
        private float[] haze = new float[64];
        private int[] color = new int[64], flags = new int[64], sprite = new int[64], sideSprite = new int[64];
        private int[] gx = new int[64], gz = new int[64];
        private float[] dx = new float[64], darkZ = new float[64], darkZF = new float[64];
        private float[] darkY = new float[64], darkYF = new float[64];
        private int[] darkKind = new int[64];
        /** 每格的树冠层厚度（0 = 这一格没有树冠）。 */
        private float[] canopy = new float[0];
        private final SandboxPalette.Grade grade;
        private final int rows;

        /** 子柱网格：每格 {@code subDiv × subDiv} 根，高度场只有这一层（格心取样 → 双线性采样）。 */
        private int subDiv = 1;
        private int subCols, subRows;
        private float[] subH = new float[0];
        /** 子柱网格自检读数：覆盖面积、相邻子柱最大落差、相邻真格最大落差、顶高的上下界。 */
        private float subCovered, subStepMax, subStepCap;
        private float subMin = Float.MAX_VALUE;
        private float subMax = -Float.MAX_VALUE;

        private int canopyCount;
        /** 这份网格自己的取样窗里有多少格树叶／原木：与 {@link #canopyCount} **同一份网格**成对读数，
         *  免得判据拿"当前快照的树叶数"去比"上一份网格画出的树冠数"（那中间隔着一次数据更新，会假红）。 */
        private int leafyCells;
        /** 这份网格里带水标记的绘制格数：与当帧画出的水面数成对（同一份网格），判据据此判"该画的水画了没"。 */
        private int waterCells;
        private float hazeMax;
        private float minLift = Float.MAX_VALUE;
        private float maxLift = -Float.MAX_VALUE;
        private float reliefRange;
        private int cells;
        /** 真的画出几何的**绘制格**数：两行取样合成一行，所以它一般是 cells 的一半左右。 */
        private int drawnCells;
        private int surveyed;
        private int dark;
        private int empty;
        private int unknown;
        private TextureAtlasSprite[] sprites;
        private float peak = BASE_Y + BAND;

        private Mesh(float unitU, float unitZ, float unitY, float[] lift, int width, SandboxPalette.Grade grade) {
            this.unitU = unitU;
            this.unitZ = unitZ;
            this.unitY = unitY;
            this.lift = lift;
            this.width = width;
            this.grade = grade;
            this.rows = (width + ROW_MERGE - 1) / ROW_MERGE;
        }

        private void add(float px, float zNear, float zFar, float baseNear, float baseFar, float relief,
                         int packedLight, int rgb, int cellFlags, float level, float air,
                         int capSprite, int side, int cellX, int cellZ) {
            if (cells == x.length) grow();
            x[cells] = px; zN[cells] = zNear; zF[cells] = zFar;
            baseN[cells] = baseNear; baseF[cells] = baseFar; light[cells] = packedLight;
            haze[cells] = Math.min(HAZE_MAX, HAZE_MAX * (float) Math.pow(Math.max(0f, air), HAZE_POW));
            hazeMax = Math.max(hazeMax, haze[cells]);
            minLift = Math.min(minLift, relief);
            maxLift = Math.max(maxLift, relief);
            color[cells] = rgb; flags[cells] = cellFlags;
            if ((cellFlags & RealmSurvey.WATER) != 0) waterCells++;
            sprite[cells] = capSprite; sideSprite[cells] = side;
            gx[cells] = cellX; gz[cells] = cellZ;
            cells++;
            surveyed++;
            peak = Math.max(peak, baseNear + relief);
            lightLevel[cells - 1] = level;
        }

        private void addDark(float px, float zNear, float zFar, float baseNear, float baseFar, int kind) {
            if (dark == dx.length) {
                dx = Arrays.copyOf(dx, dark * 2);
                darkZ = Arrays.copyOf(darkZ, dark * 2); darkZF = Arrays.copyOf(darkZF, dark * 2);
                darkY = Arrays.copyOf(darkY, dark * 2); darkYF = Arrays.copyOf(darkYF, dark * 2);
                darkKind = Arrays.copyOf(darkKind, dark * 2);
            }
            dx[dark] = px; darkZ[dark] = zNear; darkZF[dark] = zFar;
            darkY[dark] = baseNear; darkYF[dark] = baseFar; darkKind[dark] = kind;
            dark++;
            if (kind == 1) unknown++; else empty++;
        }

        private void grow() {
            int next = x.length * 2;
            x = Arrays.copyOf(x, next); zN = Arrays.copyOf(zN, next); zF = Arrays.copyOf(zF, next);
            baseN = Arrays.copyOf(baseN, next); baseF = Arrays.copyOf(baseF, next);
            light = Arrays.copyOf(light, next); haze = Arrays.copyOf(haze, next);
            lightLevel = Arrays.copyOf(lightLevel, next);
            color = Arrays.copyOf(color, next); flags = Arrays.copyOf(flags, next);
            sprite = Arrays.copyOf(sprite, next); sideSprite = Arrays.copyOf(sideSprite, next);
            gx = Arrays.copyOf(gx, next); gz = Arrays.copyOf(gz, next);
        }

        /**
         * 把「每绘制格一份高度」铺成 {@code subDiv × subDiv} 的子柱网格。
         *
         * <p>高度只认一个层级：格心取样 → 双线性插值 → 子柱顶。格心那根子柱取到的仍是本格真高（峰值不抹平），
         * 跨格那条边两侧取到同一个值（面与面严丝合缝）。水面整格保持水平——切了会把水面拉成斜坡。</p>
         */
        private void subdivide(float[] cellHeights, boolean[] flat) {
            float[] lattice = fillLattice(cellHeights);
            subDiv = subDivFor(width * rows);
            subCols = width * subDiv;
            subRows = rows * subDiv;
            subH = new float[subCols * subRows];
            subStepCap = latticeStep(lattice, cellHeights);
            float subW = unitU / subDiv, subD = unitZ * ROW_MERGE / subDiv;
            for (int cj = 0; cj < rows; cj++) for (int ci = 0; ci < width; ci++) {
                int at = cj * width + ci;
                if (Float.isNaN(cellHeights[at])) continue;
                drawnCells++;
                int sx = ci * subDiv, sz = cj * subDiv;
                for (int b = 0; b < subDiv; b++) for (int a = 0; a < subDiv; a++) {
                    float h = flat[at] ? cellHeights[at]
                            : latticeAt(lattice, ci + (a + 0.5f) / subDiv, cj + (b + 0.5f) / subDiv);
                    subH[(sz + b) * subCols + sx + a] = h;
                    subCovered += subW * subD;
                    subMin = Math.min(subMin, h);
                    subMax = Math.max(subMax, h);
                    if (a > 0) {
                        subStepMax = Math.max(subStepMax, Math.abs(h - subH[(sz + b) * subCols + sx + a - 1]));
                    } else if (ci > 0 && !Float.isNaN(cellHeights[at - 1])) {
                        subStepMax = Math.max(subStepMax, Math.abs(h - subH[(sz + b) * subCols + sx - 1]));
                    }
                    if (b > 0) {
                        subStepMax = Math.max(subStepMax, Math.abs(h - subH[(sz + b - 1) * subCols + sx + a]));
                    } else if (cj > 0 && !Float.isNaN(cellHeights[at - width])) {
                        subStepMax = Math.max(subStepMax, Math.abs(h - subH[(sz - 1) * subCols + sx + a]));
                    }
                }
            }
        }

        /** 缺格（未勘测／空列）就近借真格的高度：不借的话，勘测边缘那一圈会被插值拉向地图平面、摊出假缓坡。 */
        private float[] fillLattice(float[] cellHeights) {
            float[] lattice = cellHeights.clone();
            for (int pass = 0; pass < 2; pass++) {
                for (int cj = 0; cj < rows; cj++) for (int ci = 0; ci < width; ci++) {
                    int at = cj * width + ci;
                    if (!Float.isNaN(lattice[at])) continue;
                    float sum = 0f;
                    int found = 0;
                    if (ci > 0 && !Float.isNaN(lattice[at - 1])) { sum += lattice[at - 1]; found++; }
                    if (ci < width - 1 && !Float.isNaN(lattice[at + 1])) { sum += lattice[at + 1]; found++; }
                    if (cj > 0 && !Float.isNaN(lattice[at - width])) { sum += lattice[at - width]; found++; }
                    if (cj < rows - 1 && !Float.isNaN(lattice[at + width])) { sum += lattice[at + width]; found++; }
                    if (found > 0) lattice[at] = sum / found;
                }
            }
            for (int i = 0; i < lattice.length; i++) if (Float.isNaN(lattice[i])) lattice[i] = 0f;
            return lattice;
        }

        /** 相邻两个真格之间的最大高差：子柱之间的落差上限，自检时拿它当尺。 */
        private float latticeStep(float[] lattice, float[] cellHeights) {
            float cap = 0f;
            for (int cj = 0; cj < rows; cj++) for (int ci = 0; ci < width; ci++) {
                int at = cj * width + ci;
                if (Float.isNaN(cellHeights[at])) continue;
                if (ci + 1 < width && !Float.isNaN(cellHeights[at + 1]))
                    cap = Math.max(cap, Math.abs(lattice[at] - lattice[at + 1]));
                if (cj + 1 < rows && !Float.isNaN(cellHeights[at + width]))
                    cap = Math.max(cap, Math.abs(lattice[at] - lattice[at + width]));
            }
            return cap;
        }

        /** 格心高度场的双线性采样：格心处取到本格真高，跨格那条边两侧取到同一个值。 */
        private float latticeAt(float[] lattice, float fx, float fz) {
            float bx = fx - 0.5f, bz = fz - 0.5f;
            int ix = (int) Math.floor(bx), iz = (int) Math.floor(bz);
            float tx = bx - ix, tz = bz - iz;
            float near = Mth.lerp(tx, cellAt(lattice, ix, iz), cellAt(lattice, ix + 1, iz));
            float far = Mth.lerp(tx, cellAt(lattice, ix, iz + 1), cellAt(lattice, ix + 1, iz + 1));
            return Mth.lerp(tz, near, far);
        }

        private float cellAt(float[] lattice, int ci, int cj) {
            return lattice[Mth.clamp(cj, 0, rows - 1) * width + Mth.clamp(ci, 0, width - 1)];
        }

        /** 子柱网格里的顶高：网格外按地图平面算（0）。 */
        private float subAt(int subX, int subZ) {
            if (subX < 0 || subZ < 0 || subX >= subCols || subZ >= subRows) return 0f;
            return subH[subZ * subCols + subX];
        }

        /** 这一格的子柱块在子柱网格里的行列起点。 */
        private int subRow0(int i) { return ((width - 1 - gz[i]) / ROW_MERGE) * subDiv; }

        private int subCol0(int i) { return gx[i] * subDiv; }

        /** 切分与覆盖的自检：覆盖面积不重不漏、顶高不越界、相邻落差有界（防「两层各画各的」复发）。 */
        private boolean subGridOk() {
            if (drawnCells == 0 || subH.length == 0) return false;
            float expected = drawnCells * unitU * (unitZ * ROW_MERGE);
            return Math.abs(subCovered - expected) <= expected * 1e-3f + 1e-6f
                    && subMin >= minLift - 1e-4f && subMax <= maxLift + 1e-4f
                    && subStepMax <= subStepCap + 1e-3f;
        }

        /** 子柱网格的读数：实机结果里直接读它，红的时候一眼看出是哪一项不成立。 */
        private String subGridDetail() {
            float expected = drawnCells * unitU * (unitZ * ROW_MERGE);
            return "绘制格 " + drawnCells + " 个（两行取样共用一处几何）×" + subDiv + "×" + subDiv + " ＝ "
                    + drawnCells * subDiv * subDiv + " 根子柱；"
                    + "覆盖面积 " + fixed(subCovered) + "／应为 " + fixed(expected) + "；"
                    + "相邻子柱最大落差 " + fixed(subStepMax) + " ≤ 相邻格最大落差 " + fixed(subStepCap) + "；"
                    + "子柱顶高 " + fixed(subMin) + "–" + fixed(subMax)
                    + "（真格 " + fixed(minLift) + "–" + fixed(maxLift) + "）";
        }

        /** 采样格柱顶在沙盘局部坐标里的高度；光点就站在它上面（取子柱面，跟画出来的地形一致）。 */
        float topAt(int cellX, int cellZ) {
            if (cellX < 0 || cellZ < 0 || cellX >= width || cellZ >= width) return BASE_Y;
            int drawn = (width - 1 - cellZ) / ROW_MERGE;
            float height = lift[cellZ * width + cellX];
            if (subH.length > 0) height = subH[(drawn * subDiv + subDiv / 2) * subCols + cellX * subDiv + subDiv / 2];
            return BASE_Y + drawn * unitY * ROW_MERGE + height + unitY * ROW_MERGE * 0.5f;
        }

        /** 整张沙盘最高的那根方块柱：光点的柱顶要高过它，才不会被前排地形挡住。 */
        float relief() { return peak; }
    }
}
