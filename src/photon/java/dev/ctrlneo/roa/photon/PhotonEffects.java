package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import dev.ctrlneo.roa.photon.EffectProfiles.Binding;
import dev.ctrlneo.roa.photon.EffectProfiles.Type;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Mutable state is scoped to one equipped playback. Only the binding descriptions are shared. */
final class PhotonEffects implements FirstPersonEffects.Style {
    static boolean enabled = true;
    final ResourceLocation item;
    final List<Track> tracks;
    private final ArrayDeque<SocketBurst> cartridges = new ArrayDeque<>();
    private final List<Track> pending = new ArrayList<>();
    private int generation = FXHelper.generation();
    private double now;
    private int flashes, puffs, emitted;
    private long previewRun;

    PhotonEffects(ResourceLocation item, List<Binding> bindings) {
        this.item = item;
        tracks = bindings.stream().map(Track::new).toList();
    }

    @Override public int activeCartridges() { return cartridges.size(); }
    @Override public int cartridgesEmitted() { return emitted; }
    @Override public int smokeRequests() { return puffs; }
    @Override public int flashFrames() { return flashes; }

    private static int limit() {
        if (!RoaConfig.CLIENT.firstPersonShells.get()) return 0;
        return switch (Minecraft.getInstance().options.particles().get()) {
            case MINIMAL -> 0;
            case DECREASED -> 10;
            default -> 30;
        };
    }

    private void trim(int capacity) {
        while (cartridges.size() > capacity) cartridges.removeFirst().stopEffect(true);
    }

    @Override public void clear() {
        for (var track : tracks) track.reset(true);
        pending.clear();
        trim(0);
    }

    @Override public boolean update(MotionFrame<?> frame) {
        if (!enabled || frame.time().now() < now || generation != FXHelper.generation()) {
            clear();
            generation = FXHelper.generation();
        }
        if (!enabled) return false;
        now = frame.time().now();
        pending.clear();
        cartridges.removeIf(SocketBurst::finished);
        trim(limit());
        for (var track : tracks) {
            if (track.failed == generation) continue;
            if (!frame.sockets().containsKey(track.binding.socket())) {
                track.fail(new IllegalArgumentException("Unknown socket " + track.binding.socket()));
                continue;
            }
            if (!track.allowed()) {
                track.reset(true);
                continue;
            }
            track.eye = track.forward = null;
            if (track.preview) track.trigger(--previewRun, true);
            for (var hit : frame.markers()) {
                if (track.binding.matches(hit)) track.trigger(hit.run(), false);
            }
            track.advance();
        }
        return true;
    }

    @Override public boolean needsWorld() { return !pending.isEmpty(); }

    @Override public void anchor(FirstPersonEffects.View view) {
        for (var track : tracks) {
            if (track.flash == null) continue;
            var pose = view.eye(track.binding.socket());
            if (pose == null) continue;
            track.eye = pose.origin().toVector3f();
            track.forward = pose.direction(track.binding.direction()).toVector3f();
        }
        for (var track : pending) {
            if (track.failed == generation || !track.allowed()) continue;
            var pose = view.world(track.binding.socket(), track.binding.direction());
            if (pose == null) continue;
            try {
                track.emit(pose);
            } catch (RuntimeException bad) {
                track.fail(bad);
            }
        }
    }

    @Override public void submit(MultiBufferSource buffers) {
        float strength = RoaConfig.CLIENT.flashStrength.get().floatValue();
        for (var track : tracks) {
            if (track.flash == null || track.eye == null || !track.forward.isFinite() || track.forward.lengthSquared() < 1e-8f) continue;
            try {
                if (track.flash.render(buffers, track.eye, track.forward, (float) (now - track.start), strength, track.run)) flashes++;
            } catch (RuntimeException bad) {
                track.fail(bad);
            }
        }
    }

    final class Track {
        final Binding binding;
        boolean preview;
        int failed = -1;
        private boolean waiting, following, followed, manual;
        private long run;
        private double start, end;
        private SocketBurst plume;
        private HandFlash flash;
        private Vector3f eye, forward;

        Track(Binding binding) { this.binding = binding; }

        boolean allowed() {
            return switch (binding.type()) {
                case FLASH -> RoaConfig.CLIENT.flashStrength.get() > 0;
                case CARTRIDGE -> limit() > 0;
                case SMOKE, PARTICLE -> (binding.type() != Type.SMOKE || RoaConfig.CLIENT.firstPersonSmoke.get())
                        && Minecraft.getInstance().options.particles().get() != ParticleStatus.MINIMAL;
            };
        }

        void fail(RuntimeException bad) {
            reset(true);
            failed = generation;
            LogUtils.getLogger().warn("Disabling {} binding {} ({}) until resource reload", item, binding.name(), binding.fx(), bad);
        }

        void reset(boolean force) {
            if (plume != null) plume.stopEffect(force);
            if (flash != null) flash.clear();
            plume = null;
            flash = null;
            preview = waiting = following = followed = false;
        }

        private FX definition() {
            var fx = FXHelper.getFX(binding.fx());
            if (fx == null) throw new IllegalArgumentException("Missing Photon effect " + binding.fx());
            return fx;
        }

        void trigger(long sequence, boolean manual) {
            reset(false);
            this.manual = manual;
            run = sequence;
            start = now;
            if (binding.type() == Type.FLASH) {
                flash = new HandFlash(binding.fx());
                try {
                    end = start + flash.start(definition(), Minecraft.getInstance().level);
                } catch (RuntimeException bad) {
                    fail(bad);
                }
            } else if (binding.followTicks() > 0) {
                following = true;
                waiting = !manual && binding.releaseDelay() >= 0;
            } else {
                // Preserve separate bursts when a slow render frame crosses several markers.
                pending.add(this);
            }
        }

        void advance() {
            if (flash != null && now >= end) reset(false);
            if (!following) return;
            if (plume != null && !followed) {
                reset(true);
                return;
            }
            followed = false;
            boolean held = Minecraft.getInstance().options.keyAttack.isDown();
            if (waiting) {
                if (held) return;
                waiting = false;
                start = now + binding.releaseDelay();
            }
            if ((binding.releaseDelay() >= 0 && held) || now >= start + binding.followTicks()) reset(false);
            else if (now >= start) pending.add(this);
        }

        private Quaternionf rotation(FirstPersonEffects.WorldPose pose) {
            return switch (binding.orientation()) {
                case WORLD -> new Quaternionf();
                case CAMERA -> new Quaternionf(Minecraft.getInstance().gameRenderer.getMainCamera().rotation())
                        .rotateZ(binding.roll()).rotateX((float) Math.PI / 2);
                case SOCKET -> new Quaternionf().rotationTo(new Vector3f(0, 1, 0), pose.direction().toVector3f());
            };
        }

        void emit(FirstPersonEffects.WorldPose pose) {
            if (plume != null) {
                plume.moveTo(pose.position(), rotation(pose));
                followed = true;
                return;
            }
            var data = definition().getFxData();
            if (data.objects().size() != 1 || !(data.objects().getFirst() instanceof ParticleEmitter template)
                    || template.config.isLooping() || !data.timeline().isEmpty()
                    || template.config.trails.isEnable() || template.config.subEmitters.isEnable()
                    || template.config.getSimulationSpace() != ParticleConfig.Space.World) {
                throw new IllegalStateException("Expected one non-looping world-space particle emitter");
            }
            var burst = new SocketBurst(template, pose.position(), binding.fx().getPath(), rotation(pose), following);
            burst.play(Minecraft.getInstance().level);
            if (following) {
                plume = burst;
                followed = true;
            } else if (binding.type() == Type.CARTRIDGE) {
                trim(limit() - 1);
                cartridges.addLast(burst);
                if (!manual) emitted++;
            } else if (binding.type() == Type.SMOKE) {
                puffs++;
            }
        }
    }
}
