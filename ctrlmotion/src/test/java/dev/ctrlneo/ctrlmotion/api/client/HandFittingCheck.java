package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mod.azure.azurelib.common.animation.AzAnimationContext;
import mod.azure.azurelib.common.animation.AzAnimationTimer;
import mod.azure.azurelib.common.animation.AzAnimatorConfig;
import mod.azure.azurelib.common.animation.cache.AzBoneCache;
import mod.azure.azurelib.common.animation.pose.AzPoseModifierRegistry;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.model.AzBoneMetadata;
import mod.azure.azurelib.common.util.client.RenderUtils;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/** Compare AzureLib's solver with the actual render matrices on a segmented test arm. */
public final class HandFittingCheck {
    private static AzBone bone(AzBone parent, String name, float x, float y, float z) {
        var bone = new AzBone(new AzBoneMetadata(false, 0., false, name, parent, false));
        if (parent != null) parent.getChildBones().add(bone);
        bone.updatePivot(x, y, z);
        bone.saveInitialSnapshot();
        return bone;
    }

    private static AzBakedModel rig(boolean target) {
        var root = bone(null, "root", 0, 0, 0);
        var upper = bone(root, "upper", 0, 6, 0);
        bone(upper, "forearm", 0, 0, 0);
        bone(root, "rigid", 1, 2, 3);
        var carrier = bone(root, "carrier", 0, 1, 0);
        if (target) bone(carrier, "goal", 4, -1, -3);
        return new AzBakedModel(List.of(root));
    }

    private static Vector3f point(AzBakedModel model, Vec3 offset, String... path) {
        var poses = new PoseStack();
        for (var name : path) RenderUtils.prepMatrixForBone(poses, model.getBoneOrNull(name));
        RenderUtils.translateToPivotPoint(poses, model.getBoneOrNull(path[path.length - 1]));
        return poses.last().pose().transformPosition(offset.toVector3f().div(16)).mul(16);
    }

    private static void near(Vector3f a, Vector3f b) {
        if (!(a.distance(b) < .002f)) throw new AssertionError(a + " != " + b);
    }

    public static void run() {
        var config = AzAnimatorConfig.defaultConfig();
        var cache = new AzBoneCache();
        var layer = new AzAnimationContext<String>(cache, config, new AzAnimationTimer(config)).poseLayer();
        var registry = new AzPoseModifierRegistry<String>();
        var wrist = new Vec3(.25, 2, -.5);
        var end = new Vec3(0, -6, 0);
        registry.add("fit", HandFitting.rigid("rigid", "goal", wrist));
        registry.add("ik", HandFitting.twoBone("upper", "forearm", "goal", end, new Vec3(-8, 1, -1)));
        for (boolean present : new boolean[]{true, false, true}) {
            cache.setActiveModel(rig(present));
            var model = cache.getBakedModel();
            var root = model.getBoneOrNull("root");
            var carrier = model.getBoneOrNull("carrier");
            var rigid = model.getBoneOrNull("rigid");
            root.updateRotation(.25f, -.4f, .1f);
            rigid.updateRotation(.3f, .6f, -.2f);
            var authored = point(model, wrist, "root", "rigid");
            var straight = point(model, end, "root", "upper", "forearm");
            for (float weight : new float[]{0, .5f, 1, 1, .5f, 0}) {
                layer.restore();
                carrier.updateRotation(.1f, weight * .6f, -.2f);
                var target = present ? point(model, Vec3.ZERO, "root", "carrier", "goal") : authored;
                layer.setWeight("fit", weight);
                layer.setWeight("ik", weight);
                layer.apply(registry, "test", 0);
                near(point(model, wrist, "root", "rigid"), authored.lerp(target, weight, new Vector3f()));
                var tip = point(model, end, "root", "upper", "forearm");
                // AzureLib's analytic rotations round-trip through Euler angles.
                if (present && weight == 1 && !(tip.distance(target) < .01f))
                    throw new AssertionError("IK missed by " + tip.distance(target) + " pixels");
                if (present && weight == .5f && (tip.distance(straight) < .01f || tip.distance(target) < .01f))
                    throw new AssertionError("IK did not blend");
                if (!present || weight == 0) near(tip, straight);
                if (!tip.isFinite() || rigid.getRotX() != .3f) throw new AssertionError("Corrupt arm pose");
            }
            if (!present) continue;
            layer.restore();
            carrier.updatePosition(80, 0, 0);
            layer.setWeight("ik", 1);
            layer.apply(registry, "test", 0);
            var shoulder = point(model, Vec3.ZERO, "root", "upper");
            var tip = point(model, end, "root", "upper", "forearm");
            if (!(Math.abs(shoulder.distance(tip) - 12) < .01f)) throw new AssertionError("Overreach " + tip);
            layer.restore();
            root.updateScale(1.1f, .8f, .2f);
            layer.setWeight("ik", 0);
            layer.setWeight("fit", 1);
            layer.apply(registry, "test", 0);
            near(point(model, wrist, "root", "rigid"), point(model, Vec3.ZERO, "root", "carrier", "goal"));
        }
    }
}
