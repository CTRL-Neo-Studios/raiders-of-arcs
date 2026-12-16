package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailLifetimeMode;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TrailParticleRenderer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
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
    private boolean reported;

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
                return start.lerp(end, partial).subtract(origin).toVector3f();
            }
            @Override protected void updateLight() {}
            @Override public int getRealLight(float partial) {
                return runtime.lights.isEnable() ? super.getRealLight(partial)
                        : LevelRenderer.getLightColor(level, BlockPos.containing(start.lerp(end, partial)));
            }
        };
    }

    // FXRuntime also ticks the emitter. Only advance history when a fresh segment arrives.
    @Override protected void onTickBegin() {}
    @Override protected void update(float dt) {}
    @Override public PhotonFXRenderPass effectiveRenderPass() { return pass; }

    void sample(Vec3 position) {
        start = end;
        end = position;
        trailParticle.syncOrigin();
        trailParticle.updateTick(1);
        if (PROBE) {
            int count = trailParticle.getHistory().size();
            for (int frame = 1; frame <= 6; frame++) {
                float partial = frame / 6f;
                trailParticle.prepareForRender(partial);
                var points = trailParticle.getRenderTails();
                if (points.size() < 2 || points.getPosition(points.size() - 1)
                        .distance(trailParticle.getHeadPosition(partial)) > .001f)
                    throw new AssertionError("Trail head missed interpolated position at " + partial);
            }
            if (count != trailParticle.getHistory().size() || count > runtime().time.get() + 2)
                throw new AssertionError("Trail history exceeded its tick window");
        }
    }

    Vec3 head() { return end; }
    boolean alive() { return effect.isTracked() && !effect.isFinished(); }
    void stop() {
        effect.destroy(true);
        if (PROBE && reported) LogUtils.getLogger().info("Photon released trail {}", getName());
    }
}
