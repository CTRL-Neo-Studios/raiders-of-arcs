package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import net.minecraft.resources.ResourceLocation;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.model.AzBoneMetadata;
import mod.azure.azurelib.common.util.client.RenderUtils;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;

public final class SocketCheck {
    public static void run() {
        var poses = new PoseStack();
        poses.translate(.4f, -.5f, -1f);
        var body = new AzBone(new AzBoneMetadata(false, 0., false, "body", null, false));
        body.updatePivot(0, 6, 0);
        body.updatePosition(3, 2, 0);
        body.updateRotation(.05f, .1f, .75f);
        var socket = new AzBone(new AzBoneMetadata(false, 0., false, "roa_aim", body, false));
        socket.updatePivot(6, 12, -4);
        float initialX = 0, initialY = 0;
        for (float weight : new float[]{0, .5f, 1}) {
            poses.pushPose();
            var base = poses.last().pose();
            float x = base.m30(), z = base.m32();
            MotionItemRenderer.centerSocket(poses, socket, weight);
            if (base.m32() != z || (weight == 0 && base.m30() != x)) throw new AssertionError("Socket drift");
            RenderUtils.prepMatrixForBone(poses, body);
            RenderUtils.translateToPivotPoint(poses, socket);
            if (weight == 0) {
                initialX = base.m30();
                initialY = base.m31();
            }
            if (Math.hypot(base.m30() - initialX * (1 - weight), base.m31() - initialY * (1 - weight)) > 1e-5)
                throw new AssertionError("Socket missed center");
            poses.popPose();
        }

        socket.updateRotation(.15f, -.2f, .07f);
        socket.updatePosition(.2f, .5f, -.3f);
        var binding = new SocketBinding("roa_aim", new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                new Vec3(.5, -1, 2));
        for (int hand : new int[]{1, -1}) {
            var view = new PoseStack();
            view.translate(.4 * hand, -.5, -2);
            view.mulPose(new Quaternionf().rotationXYZ(.1f, -.3f * hand, .2f));
            view.scale(hand, 1, 1);
            checkFit(view, body, socket, binding);
            body.updateRotation(.1f, -.1f, .4f);
            checkFit(view, body, socket, binding);
        }

        // In AzureLib 3.2.11 the copy retains the template's parent metadata.
        // Move only the live parent and compare against the actual render path.
        body.getChildBones().add(socket);
        var live = new AzBakedModel(List.of(body)).deepCopy();
        var liveBody = live.getBoneOrNull("body");
        var liveSocket = live.getBoneOrNull("roa_aim");
        liveBody.updateRotation(.5f, -.3f, -.8f);
        liveBody.updatePosition(-2, 4, 1);
        poses.pushPose();
        MotionItemRenderer.centerSocket(poses, live, liveSocket, 1);
        var centered = frame(poses, liveBody, liveSocket);
        if (Math.hypot(centered.m30(), centered.m31()) > 1e-5) throw new AssertionError("Stale pivot parent");
        poses.popPose();
        poses.pushPose();
        if (!MotionItemRenderer.fitSocket(poses, live, liveSocket, binding, 1))
            throw new AssertionError("Rejected copied socket");
        var fitted = frame(poses, liveBody, liveSocket);
        var eye = fitted.transformPosition(binding.eyeOffset().toVector3f().mul(1f / 16));
        if (Math.hypot(eye.x, eye.y) > 1e-5 || fitted.transformDirection(binding.forward().toVector3f())
                .distance(0, 0, -1) > 1e-5) throw new AssertionError("Stale oriented parent");
        poses.popPose();

        var id = ResourceLocation.parse("example:tool");
        var rig = new RigDefinition(id, id, id, id, "body", Map.of("sensor", "roa_aim", "unknown", "missing"));
        liveBody.updateScale(2, .5f, 1);
        var sockets = AnimatedSockets.sample(live, rig);
        var sensor = sockets.get("sensor");
        if (sensor == null || sockets.size() != 1) throw new AssertionError("Invalid socket selection");
        var expected = frame(poses, liveBody, liveSocket);
        var view = sensor.inSpace(poses.last().pose());
        var point = new Vec3(expected.transformPosition(0, 1, 0, new Vector3f()));
        if (!view.matrix().equals(expected, 1e-5f) || view.point(new Vec3(0, 16, 0)).distanceTo(point) > 1e-5
                || view.direction(new Vec3(0, 1, 0)).distanceTo(point.subtract(view.origin()).normalize()) > 1e-5)
            throw new AssertionError("Incorrect socket frame");
        view.matrix().identity();
        liveBody.updatePosition(9, 0, 0);
        if (!view.matrix().equals(expected, 1e-5f) || AnimatedSockets.sample(live, rig).get("sensor").origin().equals(sensor.origin()))
            throw new AssertionError("Leaked mutable transform");
        liveSocket.updateScale(0, 0, 0);
        if (!AnimatedSockets.sample(live, rig).isEmpty()) throw new AssertionError("Collapsed socket");

        var before = new Matrix4f(poses.last().pose());
        var invalid = new SocketBinding("roa_aim", SocketBinding.UP, SocketBinding.UP, Vec3.ZERO);
        if (MotionItemRenderer.fitSocket(poses, socket, invalid, 1)) throw new AssertionError("Parallel axes");
        if (MotionItemRenderer.fitSocket(poses, socket, binding, Float.NaN)) throw new AssertionError("NaN blend");
        socket.updateScale(0, 0, 0);
        if (MotionItemRenderer.fitSocket(poses, socket, binding, 1)) throw new AssertionError("Collapsed socket");
        if (!poses.last().pose().equals(before)) throw new AssertionError("Invalid fit changed pose");
    }

    private static Matrix4f frame(PoseStack view, AzBone body, AzBone socket) {
        view.pushPose();
        RenderUtils.prepMatrixForBone(view, body);
        RenderUtils.prepMatrixForBone(view, socket);
        RenderUtils.translateToPivotPoint(view, socket);
        var result = new Matrix4f(view.last().pose());
        view.popPose();
        return result;
    }

    private static void checkFit(PoseStack view, AzBone body, AzBone socket, SocketBinding binding) {
        var original = frame(view, body, socket);
        var offset = binding.eyeOffset().toVector3f().mul(1f / 16);
        var initial = original.transformPosition(new Vector3f(offset));
        for (float weight : new float[]{0, .5f, 1}) {
            view.pushPose();
            if (!MotionItemRenderer.fitSocket(view, socket, binding, weight))
                throw new AssertionError("Unexpected socket fallback");
            var pose = view.last();
            if (!pose.normal().equals(new Matrix3f(pose.pose()), 1e-5f)) throw new AssertionError("Normal drift");
            var result = frame(view, body, socket);
            view.popPose();
            if (weight == 0 && !original.equals(result)) throw new AssertionError("Zero weight changed pose");
            if (original.determinant() * result.determinant() <= 0) throw new AssertionError("Hand flipped");
            var point = result.transformPosition(new Vector3f(offset));
            var expected = new Vector3f(initial).lerp(new Vector3f(0, 0, original.m32()), weight);
            if (point.distance(expected) > 1e-5f) throw new AssertionError("Offset drift " + point);
            if (weight != 1) continue;
            var forward = result.transformDirection(binding.forward().toVector3f());
            var up = result.transformDirection(binding.up().toVector3f());
            if (forward.distance(0, 0, -1) > 1e-5f || up.distance(0, 1, 0) > 1e-5f)
                throw new AssertionError("Incorrect socket orientation " + forward + " / " + up);
            for (float aspect : new float[]{4f / 3, 16f / 9, 21f / 9}) {
                var projection = new Matrix4f().perspective((float) Math.toRadians(70), aspect, .05f, 100);
                var projected = projection.transformProject(new Vector3f(point));
                if (!projected.isFinite() || Math.hypot(projected.x, projected.y) > 1e-5)
                    throw new AssertionError("Missed center at aspect " + aspect);
            }
        }
    }
}
