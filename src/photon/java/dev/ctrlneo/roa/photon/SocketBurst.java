package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.List;

/** Keep the burst near zero in Photon. Absolute float coordinates can lose an entire block. */
final class SocketBurst extends ParticleEmitter {
    private final Vec3 origin;
    private final ParticleConfig.RenderPass pass;

    SocketBurst(ParticleConfig config, Vec3 origin) {
        super(config);
        this.origin = origin;
        pass = config.new RenderPass(config.defaultRenderRuntime) {
            private final LocalCamera local = new LocalCamera();
            private boolean reported;

            // Photon otherwise merges identical material queues, losing each burst's own origin.
            @Override public boolean isSortByDistance() { return true; }
            @Override protected boolean useInstancing() { return false; }

            @Override
            protected void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partial) {
                local.relativeTo(camera, origin);
                super.renderQueue(buffer, particles, local, partial);
                if (!reported && !particles.isEmpty() && Boolean.getBoolean("motionprobe.photon")) {
                    reported = true;
                    LogUtils.getLogger().info("Rattler Photon drew {} particles at {}", particles.size(), origin);
                }
            }
        };
    }

    void play(ClientLevel level) {
        var fx = new FXRuntime(new FXData(List.of(this)));
        fx.emit(() -> level);
        // Sample light at the real socket, not the simulation origin.
        var light = runtime().lights;
        if (!light.isEnable()) {
            var block = BlockPos.containing(origin);
            light.enable.set(true);
            light.skyLight.set(NumberFunction.constant(level.getBrightness(LightLayer.SKY, block)));
            light.blockLight.set(NumberFunction.constant(level.getBrightness(LightLayer.BLOCK, block)));
        }
    }

    @Override public ParticleConfig.RenderPass effectiveRenderPass() { return pass; }

    private static final class LocalCamera extends Camera {
        void relativeTo(Camera camera, Vec3 origin) {
            setPosition(camera.getPosition().subtract(origin));
            setRotation(camera.getYRot(), camera.getXRot(), camera.getRoll());
        }
    }
}
