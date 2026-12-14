package dev.ctrlneo.ctrlmotion.api.client;

import mod.azure.azurelib.common.animation.pose.AzBoneChain;
import mod.azure.azurelib.common.animation.pose.AzPoseContext;
import mod.azure.azurelib.common.animation.pose.AzPoseModifier;
import mod.azure.azurelib.common.animation.pose.ik.AzIkChain;
import mod.azure.azurelib.common.animation.pose.ik.AzIkSolvers;
import mod.azure.azurelib.common.animation.pose.ik.AzIkTargets;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Register each hand as its own AzureLib pose modifier. Vector arguments use
 * Blockbench pixels. AzureLib's pose layer supplies weight and pose restoration.
 */
public final class HandFitting {
    private HandFitting() {}

    /** Move a one-piece arm without changing the artist's rotation or scale. */
    public static <T> AzPoseModifier<T> rigid(String arm, String target, Vec3 wrist) {
        checkOffset(wrist);
        var goal = AzIkTargets.<T>bone(target);
        return context -> {
            if (!independent(context, arm, target)) return;
            var bone = context.bone(arm);
            if (!bone.exists() || !bone.isWritable()) return;
            var parent = bone.bone().getParent();
            var state = context.state(() -> new RigidState(parent == null
                    ? AzBoneChain.resolve(context, arm)
                    : AzBoneChain.resolve(context, parent.getName(), arm)));
            var chain = state.chain;
            if (chain == null) return;
            chain.reset();
            // pointOnBone accepts Bedrock X, the inverse of Blockbench X.
            chain.pointOnBone(chain.size() - 1, -(float) wrist.x, (float) wrist.y, (float) wrist.z, state.hand);
            if (!goal.resolve(context, state.hand, state.delta)) return;
            var delta = state.delta.sub(state.hand);
            if (parent == null) {
                delta.mul(-16, 16, 16);
            } else {
                // One pixel along each parent axis, including animated nonuniform scale.
                // Normalized directions would lose the scale needed for translation.
                chain.joint(0, state.origin);
                var basis = state.basis;
                basis.setColumn(0, chain.pointOnBone(0, 1, 0, 0, state.axis).sub(state.origin));
                basis.setColumn(1, chain.pointOnBone(0, 0, 1, 0, state.axis).sub(state.origin));
                basis.setColumn(2, chain.pointOnBone(0, 0, 0, 1, state.axis).sub(state.origin));
                if (Math.abs(basis.determinant()) < 1e-10f) return;
                basis.invert().transform(delta);
            }
            if (delta.isFinite()) bone.translate(delta.x, delta.y, delta.z);
        };
    }

    /** Solve two rotating segments. Wrist is local to the forearm. Pole is a model-space point. */
    public static <T> AzPoseModifier<T> twoBone(String upper, String forearm, String target,
                                               Vec3 wrist, Vec3 pole) {
        checkOffset(wrist);
        checkOffset(pole);
        if (wrist.lengthSqr() == 0 || upper.equals(forearm))
            throw new IllegalArgumentException("A two-bone arm needs two joints and a nonzero wrist offset");
        var chain = AzIkChain.<T>builder(upper, forearm)
                .effector(-(float) wrist.x, (float) wrist.y, (float) wrist.z)
                .target(AzIkTargets.bone(target))
                .solver(AzIkSolvers.twoBone().pole(-(float) pole.x, (float) pole.y, (float) pole.z))
                .build();
        return context -> {
            if (independent(context, upper, target) && context.bone(upper).isWritable()
                    && context.bone(forearm).isWritable()) chain.apply(context);
        };
    }

    private static boolean independent(AzPoseContext<?> context, String arm, String target) {
        var goal = context.bone(target);
        if (!goal.exists()) return false;
        for (var node = goal.bone(); node != null; node = node.getParent()) {
            if (node.getName().equals(arm)) return false;
        }
        return true;
    }

    private static void checkOffset(Vec3 offset) {
        if (!offset.toVector3f().isFinite()) throw new IllegalArgumentException("Non-finite hand fitting vector");
    }

    private static final class RigidState {
        final AzBoneChain chain;
        final Vector3f hand = new Vector3f(), delta = new Vector3f(), origin = new Vector3f(), axis = new Vector3f();
        final Matrix3f basis = new Matrix3f();

        RigidState(AzBoneChain chain) {
            this.chain = chain;
        }
    }
}
