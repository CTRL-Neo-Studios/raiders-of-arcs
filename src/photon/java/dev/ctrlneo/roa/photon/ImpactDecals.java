package dev.ctrlneo.roa.photon;

import dev.ctrlneo.roa.RoaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** The opaque world is already drawn. Project two pixel masks onto the actual collision face. */
final class ImpactDecals {
    private int lastChunkLimit = Integer.MAX_VALUE;
    private final ArrayList<Mark> active = new ArrayList<>();
    private final Map<ResourceLocation, RenderType> glowPasses = new HashMap<>();

    private record Mark(BlockPos block, BlockState state, long chunk, Direction face, Vec3 point,
                        Vec3 right, Vec3 up, float left, float bottom, float width, float height,
                        ImpactProfiles.Decal style, long born) {}

    int size() { return active.size(); }
    void clear() {
        active.clear();
        glowPasses.clear();
    }
    void unload(ChunkPos chunk) { active.removeIf(mark -> mark.chunk == chunk.toLong()); }

    void tick(ClientLevel level) {
        long now = level.getGameTime();
        double scale = RoaConfig.CLIENT.decalLifetimeScale.get();
        active.removeIf(mark -> now - mark.born >= mark.style.lifetime() * scale || !level.hasChunkAt(mark.block)
                || level.getBlockState(mark.block) != mark.state);
        int chunkLimit = RoaConfig.CLIENT.maxDecalsPerChunk.get();
        if (chunkLimit < lastChunkLimit && active.size() > chunkLimit) {
            var counts = new HashMap<Long, Integer>();
            for (int i = active.size() - 1; i >= 0; i--)
                if (counts.merge(active.get(i).chunk, 1, Integer::sum) > chunkLimit) active.remove(i);
        }
        lastChunkLimit = chunkLimit;
        trim(RoaConfig.CLIENT.maxDecals.get());
    }

    private void trim(int limit) {
        if (active.size() > limit) active.subList(0, active.size() - limit).clear();
    }

    void add(ClientLevel level, BlockHitResult hit, BlockState state, ImpactProfiles.Decal style) {
        int chunkLimit = RoaConfig.CLIENT.maxDecalsPerChunk.get();
        int total = RoaConfig.CLIENT.maxDecals.get();
        if (total == 0 || chunkLimit == 0) return;
        var pos = hit.getBlockPos();
        var face = hit.getDirection();
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var right = face.getAxis().isVertical() ? new Vec3(1, 0, 0) : new Vec3(normal.z, 0, -normal.x);
        var up = normal.cross(right);
        var local = hit.getLocation().subtract(Vec3.atLowerCornerOf(pos));
        // Clip UVs as well as geometry at edges, including slab tops and stair risers.
        for (var box : state.getCollisionShape(level, pos).toAabbs()) {
            if (!box.inflate(.0001).contains(local) || box.contains(local.add(normal.scale(.0001)))) continue;
            Vec3 center = box.getCenter().subtract(local);
            double u = center.dot(right), v = center.dot(up);
            double halfU = (right.x != 0 ? box.getXsize() : box.getZsize()) * .5;
            double halfV = (up.y != 0 ? box.getYsize() : box.getZsize()) * .5;
            float left = uv(u - halfU, style), bottom = uv(v - halfV, style);
            float width = uv(u + halfU, style) - left, height = uv(v + halfV, style) - bottom;
            if (width <= 0 || height <= 0) continue;
            long chunk = ChunkPos.asLong(pos);
            int count = 0;
            for (int i = active.size() - 1; i >= 0; i--) {
                var other = active.get(i);
                if (other.chunk != chunk) continue;
                if (other.face == face && other.point.distanceToSqr(hit.getLocation()) < .0004) active.remove(i);
                else if (++count >= chunkLimit) active.remove(i);
            }
            trim(total - 1);
            active.add(new Mark(pos, state, chunk, face, hit.getLocation(), right, up, left, bottom, width, height,
                    style, level.getGameTime()));
            return;
        }
    }

    private static float uv(double offset, ImpactProfiles.Decal style) {
        return Mth.clamp(.5f + (float) offset / style.size(), 0, 1);
    }

    void draw(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var buffers = mc.renderBuffers().bufferSource();
        var camera = event.getCamera().getPosition();
        double now = mc.level.getGameTime() + (double) event.getPartialTick().getGameTimeDeltaPartialTick(true);
        var pose = event.getPoseStack().last();
        float scale = RoaConfig.CLIENT.decalLifetimeScale.get().floatValue();
        float glow = RoaConfig.CLIENT.impactGlowStrength.get().floatValue();
        // The glow is a separate mask over the world-lit scorch. Stop submitting it at the end of cooling.
        for (int pass = 0; pass < 2; pass++) {
            boolean hot = pass == 1;
            if (hot && glow == 0) break;
            for (var mark : active) {
                var style = mark.style;
                float age = Math.max(0, (float)(now - mark.born));
                if (age >= style.lifetime() * scale || (hot && (age >= style.cooling() || style.glow() == null))) continue;
                var normal = mark.face.getNormal();
                var point = mark.point.subtract(camera);
                if (point.lengthSqr() > 48 * 48 || point.get(mark.face.getAxis()) * mark.face.getAxisDirection().getStep() >= 0) continue;
                float opacity = style.fade() == 0 ? 1 : Math.min(1, (style.lifetime() - age / scale) / style.fade());
                int color = 0xffffff;
                int light = 0;
                RenderType type;
                if (hot) {
                    float t = age / style.cooling();
                    color = mix(style.hot(), style.ember(), Math.min(1, t * 1.8f));
                    float fade = Math.max(0, (t - .32f) / .68f);
                    opacity *= glow * (1 - fade * fade * (3 - 2 * fade));
                    // Entity emissive shaders still apply directional shading. Keep the initial glow
                    // equally bright on ceilings, floors and walls, without driving screen exposure.
                    type = glowPasses.computeIfAbsent(style.glow(), FlashLayers::unlit);
                } else {
                    light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(mark.point.relative(mark.face, .01)));
                    type = RenderType.entityTranslucent(style.texture(), false);
                }
                int argb = (Math.round(255 * opacity) << 24) | color;
                var out = buffers.getBuffer(type);
                var origin = point.relative(mark.face, hot ? .0025 : .0015);
                for (int i = 0; i < 4; i++) {
                    float u = mark.left + (i == 1 || i == 2 ? mark.width : 0);
                    float v = mark.bottom + (i >= 2 ? mark.height : 0);
                    var p = origin.add(mark.right.scale((u - .5) * style.size())).add(mark.up.scale((v - .5) * style.size()));
                    out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(argb).setUv(u, 1 - v);
                    if (!hot) out.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                            .setNormal(pose, normal.getX(), normal.getY(), normal.getZ());
                }
            }
            buffers.endLastBatch();
        }
    }

    private static int mix(int a, int b, float t) {
        return Math.round(Mth.lerp(t, a >> 16, b >> 16)) << 16
                | Math.round(Mth.lerp(t, a >> 8 & 255, b >> 8 & 255)) << 8
                | Math.round(Mth.lerp(t, a & 255, b & 255));
    }
}
