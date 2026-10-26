package com.arsenalgraft.client.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 只检查已合并的心形绘制链；此加载阶段不引用或初始化 Minecraft 类。 */
public final class HealthMixinCompatibility implements IMixinConfigPlugin {
    private static final Set<String> HEALTH_METHODS = Set.of("renderHealthLevel", "renderHearts", "renderHeart");

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!mixinClassName.endsWith(".CompactHealthMixin") || !hasForeignHealthRenderer(targetClass)) return;
        for (MethodNode method : targetClass.methods) {
            if (!method.name.equals("arsenalgraft$ownsHealthRenderer")) continue;
            method.instructions.clear();
            method.instructions.add(new InsnNode(Opcodes.ICONST_0));
            method.instructions.add(new InsnNode(Opcodes.IRETURN));
            method.tryCatchBlocks.clear();
            if (method.localVariables != null) method.localVariables.clear();
            method.maxStack = 1;
            method.maxLocals = 1;
        }
        com.arsenalgraft.client.VanillaHealthCompression.disableCustomVitals();
        System.getLogger("ArsenalGraft").log(System.Logger.Level.INFO, "检测到第三方血条 Mixin，停用自绘血条");
    }

    /** 覆盖、注入及参数修改都在合并后的方法或被调用的 handler 上携带所有权。 */
    public static boolean hasForeignHealthRenderer(ClassNode target) {
        var pending = new ArrayDeque<MethodNode>();
        target.methods.stream().filter(method -> HEALTH_METHODS.contains(method.name)).forEach(pending::add);
        var visited = new HashSet<MethodNode>();
        while (!pending.isEmpty()) {
            MethodNode method = pending.removeFirst();
            if (!visited.add(method)) continue;
            if (foreignOwner(method.visibleAnnotations) || foreignOwner(method.invisibleAnnotations)) return true;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call) || !call.owner.equals(target.name)) continue;
                target.methods.stream().filter(candidate -> candidate.name.equals(call.name) && candidate.desc.equals(call.desc))
                        .forEach(pending::add);
            }
        }
        return false;
    }

    private static boolean foreignOwner(List<AnnotationNode> annotations) {
        if (annotations == null) return false;
        for (var annotation : annotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;") || annotation.values == null) continue;
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if (annotation.values.get(i).equals("mixin")) {
                    return !annotation.values.get(i + 1).toString().startsWith("com.arsenalgraft.");
                }
            }
        }
        return false;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
