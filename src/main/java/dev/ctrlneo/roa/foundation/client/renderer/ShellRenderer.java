package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;

/** Batched world-space mesh drawn alongside entities, before the hand depth clear. */
final class ShellRenderer {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final float[] X = {1, .7071f, 0, -.7071f, -1, -.7071f, 0, .7071f};
    private static final float[] Z = {0, .7071f, 1, .7071f, 0, -.7071f, -1, -.7071f};
    private static final int[] BRASS = {0xffba752b, 0xffffda76, 0xffedb44f, 0xffc88837,
            0xff915523, 0xffca8d39, 0xffffe094, 0xffdf9d43};

    private ShellRenderer() {}

    static void render(Shells shells, double now, PoseStack poses, Vec3 camera, int limit, ResourceLocation texture) {
        if (shells.active.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        shells.advance(now, camera, (from, to) -> trace(level, from, to), limit);
        if (shells.active.isEmpty()) return;
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.entityCutoutNoCull(texture == null ? WHITE : texture);
        var vertices = buffers.getBuffer(type);
        for (var shell : shells.active) {
            Vec3 p = shell.position(now);
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
            poses.pushPose();
            try {
                poses.translate(p.x - camera.x, p.y - camera.y, p.z - camera.z);
                poses.mulPose(new Quaternionf().rotationYXZ(shell.yaw(), shell.tumble(now), 0));
                float radius = (float) Shells.RADIUS * shell.scale(now);
                poses.scale(radius, radius, radius);
                mesh(vertices, poses.last(), light, texture != null);
            } finally {
                poses.popPose();
            }
        }
        buffers.endBatch(type);
    }

    private static Shells.Contact trace(ClientLevel level, Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return null;
        return new Shells.Contact(hit.getLocation(), Vec3.atLowerCornerOf(hit.getDirection().getNormal()));
    }

    private static void mesh(VertexConsumer out, PoseStack.Pose pose, int light, boolean textured) {
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            float nx = (X[i] + X[j]) * .541196f, nz = (Z[i] + Z[j]) * .541196f;
            // One faceted body with a dark band and a bright lip.
            if (textured) {
                side(out, pose, light, i, j, nx, nz, -2.35f, 2.35f, 0xffffffff);
            } else {
                side(out, pose, light, i, j, nx, nz, -2.35f, -1.99f, 0xffffce69);
                side(out, pose, light, i, j, nx, nz, -1.99f, -1.74f, 0xff794121);
                side(out, pose, light, i, j, nx, nz, -1.74f, 2.35f, BRASS[i]);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                float y = sign * 2.35f;
                int color = sign == 1 ? 0xff533122 : 0xffd69740;
                vertex(out, pose, light, color, 0, y, 0, 0, sign, 0);
                vertex(out, pose, light, color, X[i], y, Z[i], 0, sign, 0);
                vertex(out, pose, light, color, X[j], y, Z[j], 0, sign, 0);
                vertex(out, pose, light, color, 0, y, 0, 0, sign, 0);
            }
        }
    }

    private static void side(VertexConsumer out, PoseStack.Pose pose, int light, int i, int j,
                             float nx, float nz, float bottom, float top, int color) {
        vertex(out, pose, light, color, X[i], bottom, Z[i], nx, 0, nz);
        vertex(out, pose, light, color, X[i], top, Z[i], nx, 0, nz);
        vertex(out, pose, light, color, X[j], top, Z[j], nx, 0, nz);
        vertex(out, pose, light, color, X[j], bottom, Z[j], nx, 0, nz);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, int light, int color,
                               float x, float y, float z, float nx, float ny, float nz) {
        out.addVertex(pose, x, y, z).setColor(color).setUv(.5f + x * .49f, .5f + y * .208f).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }
}
