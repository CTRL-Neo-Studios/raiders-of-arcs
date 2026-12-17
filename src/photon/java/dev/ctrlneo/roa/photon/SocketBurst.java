package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.collision.BlockBoxSource;
import com.lowdragmc.photon.client.collision.BoxBuffer;
import com.lowdragmc.photon.client.collision.CollisionEvent;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.Collection;
import java.util.List;

/** Keep the burst near zero in Photon. Absolute float coordinates can lose an entire block. */
final class SocketBurst extends ParticleEmitter {
    private final Vec3 origin;
    private final ParticleConfig.RenderPass pass;

    private final FXRuntime effect;
    private static final boolean PROBE = Boolean.getBoolean("motionprobe.photon");
    private final boolean residual;
    private boolean verifiedMove, verifiedBirth;

    SocketBurst(ParticleEmitter template, Vec3 origin, String name, Quaternionf rotation, boolean following) {
        super(template.config);
        copyTransformFrom(template);
        this.origin = origin;
        setName(name);
        residual = following;
        effect = new FXRuntime(new FXData(List.of(this)));
        effect.root.updateRotation(rotation);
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
                if (!reported && !particles.isEmpty() && PROBE) {
                    for (var particle : particles) {
                        if (particle instanceof TileParticle tile) {
                            var p = tile.getWorldPos(partial);
                            var pos = BlockPos.containing(origin.add(p.x, p.y, p.z));
                            if (tile.getRealLight(partial) != LevelRenderer.getLightColor(SocketBurst.this.getLevel(), pos))
                                throw new AssertionError("Photon particle missed world light at " + pos);
                        }
                    }
                    reported = true;
                    LogUtils.getLogger().info("Photon drew {} with {} particles at {}", name, particles.size(), origin);
                }
            }
        };
    }

    static ParticleEmitter template(FXData data, ResourceLocation id) {
        if (data.objects().size() != 1 || !(data.objects().getFirst() instanceof ParticleEmitter template)
                || template.config.isLooping() || !data.timeline().isEmpty()
                || template.config.trails.isEnable() || template.config.subEmitters.isEnable()
                || template.config.getSimulationSpace() != ParticleConfig.Space.World)
            throw new IllegalStateException("Expected one non-looping world-space particle emitter for " + id);
        return template;
    }

    void play(ClientLevel level) {
        if (config.physics.isEnable()) {
            runtime().parallelUpdate.set(false);
            if (PROBE) addCollisionListener((emitter, particle, event) -> {
                if (event.type() == CollisionEvent.Type.IMPACT) {
                    LogUtils.getLogger().info("Photon cartridge impact at {}", BlockPos.of(event.key()));
                }
            });
        }
        runtime().lights.enable.set(false);
        runtime().lightEmission.enable.set(false);
        effect.emit(() -> level);
    }

    // Photon would sample blocks around (0,0,0) in our rebased simulation. Restore the double
    // origin before flooring and use the interpolated position, including after a bounce.
    @Override protected TileParticle createNewParticle() { return createNewParticle(null); }

    @Override protected TileParticle createNewParticle(EmitParams params) {
        return new TileParticle(this, config, params) {
            @Override protected void updateLight() {} // Sample in the render pass, never on a worker.
            @Override public int getRealLight(float partial) {
                var p = getWorldPos(partial);
                var block = BlockPos.containing(origin.x + p.x, origin.y + p.y, origin.z + p.z);
                return LevelRenderer.getLightColor(SocketBurst.this.getLevel(), block);
            }
        };
    }

    boolean finished() { return effect.isFinished() || !effect.isTracked(); }

    // Photon simulates in a frame relative to the socket at birth. Query actual block shapes and
    // return their boxes in that same frame so the solver never rounds large absolute coordinates.
    @Override public CollisionScene collisionScene() {
        var scene = super.collisionScene();
        if (scene == null || scene.blocks == null) return null;
        var level = getLevel();
        return new CollisionScene((x0, y0, z0, x1, y1, z1, mask, filter, out) -> {
            if ((mask & BlockBoxSource.BLOCKS) == 0) return true;
            var min = BlockPos.containing(origin.add(x0, y0, z0)).below();
            var max = BlockPos.containing(origin.add(x1, y1, z1));
            for (var pos : BlockPos.betweenClosed(min, max)) {
                if (!level.hasChunkAt(pos)) continue;
                var state = level.getBlockState(pos);
                if (state.isAir() || filter != null && !filter.test(state)) continue;
                double x = pos.getX() - origin.x, y = pos.getY() - origin.y, z = pos.getZ() - origin.z;
                state.getCollisionShape(level, pos).forAllBoxes((a, b, c, d, e, f) ->
                        out.add(x + a, y + b, z + c, x + d, y + e, z + f, BoxBuffer.BLOCK, pos.asLong(), state));
            }
            return true;
        }, scene.blockMask, scene.blockFilter, CollisionScene.NO_ENTITIES, CollisionScene.NO_COLLIDERS, scene.stats);
    }

    void moveTo(Vec3 position, Quaternionf rotation) {
        // The origin used for drawing stays fixed. World-space simulation bakes this offset at birth.
        var offset = position.subtract(origin).toVector3f();
        if (PROBE && !verifiedMove && offset.distanceSquared(transform().position()) > .0001f) {
            var queue = particles.get(config.particleRenderType);
            if (queue != null && queue.peek() instanceof TileParticle older) {
                var before = older.getWorldPos();
                effect.root.updatePos(offset);
                if (older.getWorldPos().distance(before) > .00001f) throw new AssertionError("Smoke followed emitter");
                verifiedMove = true;
                LogUtils.getLogger().info("Photon retained world particle after socket motion");
            }
        }
        effect.root.updatePos(offset);
        effect.root.updateRotation(rotation);
        if (PROBE && !verifiedBirth && offset.lengthSquared() > .16f) {
            var queue = particles.get(config.particleRenderType);
            if (queue != null) for (var particle : queue) {
                if (particle instanceof TileParticle tile && tile.getWorldPos().distance(offset) < .06f) {
                    verifiedBirth = true;
                    LogUtils.getLogger().info("Photon emitted at displaced socket");
                    break;
                }
            }
        }
    }

    void stopEffect(boolean force) {
        effect.destroy(force);
        if (PROBE && residual) LogUtils.getLogger().info("Photon stopped residual force={}", force);
    }

    @Override public ParticleConfig.RenderPass effectiveRenderPass() { return pass; }

    static final class LocalCamera extends Camera {
        void relativeTo(Camera camera, Vec3 origin) {
            setPosition(camera.getPosition().subtract(origin));
            setRotation(camera.getYRot(), camera.getXRot(), camera.getRoll());
        }
    }
}
