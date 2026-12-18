package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.List;

/** Photon owns the window, curves and material. The tracked entity supplies one segment per tick. */
final class ProjectileRibbon extends TrailEmitter {
    private static final boolean PROBE = Boolean.getBoolean("motionprobe.photon");
    private final FXRuntime effect;
    private final PhotonFXRenderPass pass;
    private final Vec3 origin;
    private Vec3 start, end;
    private Vec3 launchOffset = Vec3.ZERO;
    private Vec3 worldForward;
    private boolean reported, handPass, launched;

    static ProjectileRibbon create(ResourceLocation id, ClientLevel level, Vec3 origin) {
        var fx = FXHelper.getFX(id);
        if (fx == null) throw new IllegalArgumentException("Missing trail " + id);
        var data = fx.getFxData();
        if (data.objects().size() != 1 || !(data.objects().getFirst() instanceof TrailEmitter template)
                || !data.timeline().isEmpty() || template.config.getLifetimeMode() != TrailLifetimeMode.Window
                || template.config.getTime() < 1 || template.config.getStartDelay() != 0
                || template.config.renderer.getMaterials().isEmpty())
            throw new IllegalArgumentException("Expected one Window trail emitter with positive time, zero delay, a material and no timeline");
        return new ProjectileRibbon(template.config, id, level, origin);
    }

    private ProjectileRibbon(TrailConfig config, ResourceLocation id, ClientLevel level, Vec3 origin) {
        super(config);
        this.origin = start = end = origin;
        setName(id.toString());
        pass = new PhotonFXRenderPass(config.defaultRenderRuntime, VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.BLOCK) {
            private final SocketBurst.LocalCamera local = new SocketBurst.LocalCamera();
            private final TrailParticleRenderer renderer = new TrailParticleRenderer(config);

            // Each ribbon has its own double-precision origin. Never batch across origins.
            @Override public boolean isSortByDistance() { return true; }
            @Override protected boolean useInstancing() { return false; }
            @Override public void clearInstance() { renderer.dispose(); }

            @Override
            protected void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partial) {
                local.relativeTo(camera, origin);
                renderer.renderQueue(buffer, particles, local, partial);
                if (PROBE && !reported && trailParticle.getRenderTails().size() >= 2) {
                    reported = true;
                    LogUtils.getLogger().info("Photon drew trail {}", id);
                }
            }
        };
        effect = new FXRuntime(new FXData(List.of(this)));
        effect.emit(() -> level);
        runtime().time.set(Math.min(config.getTime(), 16));
        trailParticle = new TrailParticle(this, config) {
            @Override public Vector3f getHeadPosition(float partial) {
                return visualPosition(partial).subtract(origin).toVector3f();
            }
            @Override protected void updateLight() {}
            @Override public int getRealLight(float partial) {
                return runtime.lights.isEnable() ? super.getRealLight(partial)
                        : LevelRenderer.getLightColor(level, BlockPos.containing(visualPosition(partial)));
            }
        };
    }

    // FXRuntime also ticks the emitter. Only advance history when a fresh segment arrives.
    @Override protected void onTickBegin() {}
    @Override protected void update(float dt) {}
    @Override public PhotonFXRenderPass effectiveRenderPass() { return pass; }

    @Override public void prepareRenderPass(RenderPassPipeline buffer) {
        if (!handPass) super.prepareRenderPass(buffer);
    }

    boolean launched() { return launched; }
    void setHandPass(boolean handPass) { this.handPass = handPass; }

    // In third person the displayed barrel can tilt away from the camera's look vector.
    // Start along socket-local -Z. Ease the tangent toward the tracked path, then remove
    // the remaining displacement gradually so the ribbon never jumps to eye height.
    private Vec3 visualPosition(float partial) {
        Vec3 point = start.lerp(end, partial);
        if (launchOffset == Vec3.ZERO) return point;
        Vec3 travel = point.subtract(origin);
        double distance = travel.length();
        if (distance >= 32) return point;
        Vec3 offset = launchOffset;
        if (worldForward != null && distance > 0) {
            // Integrate a direction blend from 3 to 9 blocks. Its slope is 1 at 3 and 0 at 9.
            double blend = Math.clamp(distance - 3, 0, 6);
            double along = Math.min(distance, 9) - blend * blend / 12;
            offset = offset.add(worldForward.subtract(travel.scale(1 / distance)).scale(along));
        }
        double t = Math.max(0, (distance - 8) / 24);
        return point.add(offset.scale(1 - t * t * (3 - 2 * t)));
    }

    void anchorLaunch(Vec3 socket, Vec3 forward) {
        if (!(socket.distanceToSqr(origin) < 64)) return;
        launchOffset = socket.subtract(origin);
        worldForward = forward != null && forward.lengthSqr() > .99 ? forward : null;
        trailParticle.clearHistory();
        advance();
        if (!handPass && !launched) {
            launched = true;
            if (PROBE) LogUtils.getLogger().info("Photon anchored world trail at {}", socket);
        }
    }

    // Minecraft draws particles before it supplies the aligned hand matrix. Draw this first segment
    // with the same Photon pass in the hand draw, mapping camera-relative vertices back to level clip space.
    void drawLaunch(FirstPersonEffects.View view, String socket) {
        if (!handPass || view.worldToClip() == null || !alive()) return;
        var pose = view.world(socket, new Vec3(0, 0, -1));
        if (pose != null) anchorLaunch(pose.position(), null);
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try (var sorting = new ByteBufferBuilder(256)) {
            var pipeline = new RenderPassPipeline(sorting);
            float partial = view.frame().time().partialTick();
            stack.set(RenderSystem.getProjectionMatrix()).invert().mul(view.worldToClip());
            RenderSystem.applyModelViewMatrix();
            pipeline.setupRenderingState(camera, partial);
            pass.prepareStatus(pipeline);
            try {
                boolean drew = pass.drawParticles(pipeline, List.of(trailParticle), camera, partial);
                if (!drew || launched || pose == null) return;
                launched = true;
                if (PROBE) {
                    var tails = trailParticle.getRenderTails();
                    // Photon trims the tail once it has travelled beyond the authored length.
                    var tail = config.getMaxLength() > 0 && partial * start.distanceTo(end) > config.getMaxLength()
                            ? trailParticle.getHeadPosition(0) : tails.getPosition(0);
                    tail.add(origin.subtract(camera.getPosition()).toVector3f());
                    var projection = RenderSystem.getProjectionMatrix();
                    var actual = new Matrix4f(projection).mul(RenderSystem.getModelViewMatrix()).transformProject(tail);
                    var expected = projection.transformProject(view.eye(socket).origin().toVector3f());
                    if (!(expected.distance(actual) < .001f))
                        throw new AssertionError("Projected trail missed " + socket + " by " + expected.distance(actual));
                    LogUtils.getLogger().info("Photon aligned hand trail {} at yaw {} pitch {}", socket, camera.getYRot(), camera.getXRot());
                }
            } finally {
                pass.releaseStatus(pipeline);
            }
        } finally {
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    void sample(Vec3 position) {
        start = end;
        end = position;
        advance();
    }

    private void advance() {
        trailParticle.syncOrigin();
        trailParticle.updateTick(1);
        if (PROBE) {
            int count = trailParticle.getHistory().size();
            for (int frame = 1; frame <= 6; frame++) {
                float partial = frame / 6f;
                trailParticle.prepareForRender(partial);
                var points = trailParticle.getRenderTails();
                if (points.size() == 0 || points.getPosition(points.size() - 1)
                        .distance(trailParticle.getHeadPosition(partial)) > .001f)
                    throw new AssertionError("Trail head missed interpolated position at " + partial + " on " + start + " to " + end);
                if (launchOffset != Vec3.ZERO) {
                    Vec3 travel = start.lerp(end, partial).subtract(origin);
                    Vec3 visual = visualPosition(partial).subtract(origin).subtract(launchOffset);
                    if (worldForward != null && travel.length() <= 3
                            && visual.distanceTo(worldForward.scale(travel.length())) > .0001)
                        throw new AssertionError("World trail left the socket axis");
                    if (worldForward == null && travel.length() <= 8 && visual.distanceTo(travel) > .0001)
                        throw new AssertionError("Hand trail lost the socket offset");
                }
            }
            if (count != trailParticle.getHistory().size() || count > runtime().time.get() + 2)
                throw new AssertionError("Trail history exceeded its tick window");
        }
    }

    Vec3 head() { return end; }

    Vec3 trackedHead(Vec3 tracked) {
        // A repeated spawn position is not a return to the muzzle.
        return tracked.distanceToSqr(origin) < 1e-6 ? end : tracked;
    }
    boolean alive() { return effect.isTracked() && !effect.isFinished(); }
    void stop() {
        effect.destroy(true);
        if (PROBE && reported) LogUtils.getLogger().info("Photon released trail {}", getName());
    }
}
