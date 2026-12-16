package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import dev.ctrlneo.roa.RoaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.function.Consumer;
import java.util.function.Function;

/** One local playback's transient visuals. Capture after alignment, submit after AzureLib finishes its buffer. */
public final class FirstPersonEffects {
    private static final double LIFETIME = 1.65; // game ticks
    private static final ResourceLocation GLOW = ResourceLocation.withDefaultNamespace("textures/particle/flash.png");
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    /** Optional first-person backend. An active profile owns the entire marker set, including omissions. */
    public interface Style {
        boolean update(MotionFrame<?> frame);
        boolean needsWorld();
        void anchor(View view);
        void submit(MultiBufferSource buffers);
        void clear();
        int activeCartridges();
        int cartridgesEmitted();
        int flashFrames();
        int smokeRequests();
    }

    public record WorldPose(Vec3 position, Vec3 direction) {}

    /** Shared hand-to-world projection for every socket in one aligned hand draw. */
    public record View(MotionFrame<?> frame, Matrix4fc modelToEye, Matrix4fc worldToClip) {
        public SocketTransform eye(String name) {
            var socket = frame.sockets().get(name);
            if (socket == null) return null;
            var pose = socket.inSpace(modelToEye);
            var origin = pose.origin();
            return origin.z < -.05 && origin.toVector3f().isFinite() ? pose : null;
        }

        public WorldPose world(String name, Vec3 axis) {
            var pose = eye(name);
            if (pose == null || worldToClip == null) return null;
            // Unproject two points so the axes follow mirroring, alignment and zoom.
            var eye = pose.origin().toVector3f();
            var projection = RenderSystem.getProjectionMatrix();
            var origin = worldOffset(eye, projection, worldToClip);
            if (!origin.isFinite() || origin.lengthSquared() >= 64) return null;
            var tip = worldOffset(eye.fma(.05f, pose.direction(axis).toVector3f()), projection, worldToClip);
            var direction = tip.sub(origin);
            if (!direction.isFinite() || direction.lengthSquared() < 1e-8f) return null;
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            return new WorldPose(camera.add(origin.x, origin.y, origin.z), new Vec3(direction.normalize()));
        }
    }

    private static Function<ItemStack, Style> factory = stack -> null;
    public static void setStyleFactory(Function<ItemStack, Style> provider) { factory = provider; }
    private Style style;
    private boolean initialized, custom, anchored;
    public Style style() { return style; }
    private String socket, preview, eject;
    private double started;
    private long sequence, ejectRun;
    private boolean smoke;
    private MotionFrame.Time sampled, drawn;
    private Matrix4f worldToClip;
    private Consumer<View> viewRequest;
    private Vector3f center;
    private int flashes, puffs;
    private final Shells shells = new Shells();

    public void previewSmoke(String socket) { preview = socket; }

    public void update(MotionFrame<?> frame, ItemStack stack) {
        if (sampled == frame.time()) return;
        sampled = frame.time();
        anchored = false;
        center = null;
        worldToClip = null;
        viewRequest = null;
        eject = null;
        if (frame.sockets().isEmpty()) {
            clear();
            return;
        }
        if (!initialized) {
            style = factory.apply(stack);
            initialized = true;
        }
        custom = style != null && style.update(frame);
        if (custom) {
            socket = preview = null;
            smoke = false;
            shells.clear();
            return;
        }
        for (var hit : frame.markers()) {
            var marker = hit.marker();
            if (!hit.layer().equals("fire") || marker.socket() == null) continue;
            if (marker.name().equals("shell_eject")) {
                eject = marker.socket();
                ejectRun = hit.run();
            } else if (marker.name().equals("action_start")) {
                started = sampled.now();
                sequence = hit.run();
                socket = marker.socket();
                smoke = true;
            }
        }
        if (socket != null && (sampled.now() - started >= LIFETIME || sampled.now() < started
                || !frame.sockets().containsKey(socket))) {
            socket = null;
            smoke = false;
        }
    }

    public void clear() {
        if (style != null) style.clear();
        style = null;
        initialized = custom = false;
        shells.clear();
        preview = eject = socket = null;
        smoke = false;
        worldToClip = null;
        viewRequest = null;
        center = null;
    }

    /** Request this frame's aligned hand view, independently of animation marker timing. */
    public void requestView(Consumer<View> request) {
        viewRequest = viewRequest == null ? request : viewRequest.andThen(request);
    }

    public void world(Matrix4fc projection, Matrix4fc view) {
        if (viewRequest != null || (custom ? style.needsWorld() : smoke || preview != null || eject != null))
            worldToClip = new Matrix4f(projection).mul(view);
    }

    public void anchor(MotionFrame<?> frame, Matrix4fc modelToHand) {
        if (sampled != frame.time() || drawn == sampled || anchored) return;
        anchored = true;
        if (viewRequest == null && !custom && socket == null && preview == null && eject == null) return;
        var view = new View(frame, new Matrix4f(RenderSystem.getModelViewMatrix()).mul(modelToHand), worldToClip);
        if (viewRequest != null) {
            viewRequest.accept(view);
            viewRequest = null;
        }
        if (custom) {
            style.anchor(view);
            return;
        }
        if (eject != null && shellLimit() > 0) {
            var pose = view.world(eject, new Vec3(1, .87 + .14 * Math.cos(ejectRun), -.28));
            if (pose != null) shells.spawn(pose.position(), pose.direction(), sampled.now(), ejectRun, shellLimit());
        }
        var target = socket != null ? socket : preview;
        if (target == null) return;
        var pose = view.eye(target);
        if (pose != null) center = pose.origin().toVector3f();
    }

    private int shellLimit() {
        if (!RoaConfig.CLIENT.firstPersonShells.get()) return 0;
        return switch (Minecraft.getInstance().options.particles().get()) {
            case MINIMAL -> 0;
            case DECREASED -> Shells.LIMIT / 3;
            default -> Shells.LIMIT;
        };
    }

    public void renderShells(PoseStack poses, Vec3 camera) {
        if (sampled != null && !shells.active.isEmpty())
            ShellRenderer.render(shells, sampled.now(), poses, camera, shellLimit(), null);
    }

    public int shellCount() { return shells.active.size() + (style == null ? 0 : style.activeCartridges()); }
    public int shellsEmitted() { return shells.emittedCount() + (style == null ? 0 : style.cartridgesEmitted()); }

    /** Preserve screen position through Minecraft's different hand and level projections. */
    public static Vector3f worldOffset(Vector3f eye, Matrix4fc handProjection, Matrix4fc worldToClip) {
        var ndc = handProjection.transformProject(new Vector3f(eye));
        return new Matrix4f(worldToClip).invert().transformProject(ndc);
    }

    public void submit(MultiBufferSource buffers) {
        if (custom) {
            if (anchored && drawn != sampled) {
                drawn = sampled;
                style.submit(buffers);
            }
            return;
        }
        boolean previewing = preview != null;
        preview = null;
        if (center == null || drawn == sampled) return;
        drawn = sampled;
        var mc = Minecraft.getInstance();
        if ((smoke || previewing) && worldToClip != null && mc.level != null && RoaConfig.CLIENT.firstPersonSmoke.get()) {
            var offset = worldOffset(center, RenderSystem.getProjectionMatrix(), worldToClip);
            if (offset.isFinite() && offset.lengthSquared() < 64) {
                Vec3 pos = mc.gameRenderer.getMainCamera().getPosition().add(offset.x, offset.y, offset.z);
                mc.level.addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0, .018, 0);
                puffs++;
            }
        }
        smoke = false;
        if (socket == null) return;
        float alpha = RoaConfig.CLIENT.flashStrength.get().floatValue();
        if (alpha <= 0) return;
        float age = (float) (sampled.now() - started);
        float t = (float) (age / LIFETIME);
        alpha *= (1 - t) * (1 - t);
        float radius = .185f * (1 + .35f * t);
        var billboard = new Matrix4f(RenderSystem.getModelViewMatrix()).invert().translate(center)
                .rotateZ((float) ((sequence % 17) * 2.4)).scale(radius);
        // Use vanilla sprites so packs can change the bloom. Short square rays keep the pixel silhouette.
        var glow = buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW, false));
        quad(glow, billboard, -1.75f, -1.75f, 1.75f, 1.75f, 0xff9633, alpha * .85f);
        var pixels = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE, false));
        for (int ray = 0; ray < 4; ray++) {
            quad(pixels, billboard, .3f, -.12f, ray == 0 ? 1 : .78f, .12f, 0xffb53b, alpha);
            quad(pixels, billboard, .32f, -.06f, .6f, .06f, 0xffef97, alpha);
            billboard.rotateZ((float) Math.PI / 2);
        }
        quad(pixels, billboard, -.36f, -.36f, .36f, .36f, 0xffefae, alpha);
        flashes++;
    }

    private static void quad(VertexConsumer out, Matrix4f matrix, float x, float y, float x2, float y2, int rgb, float opacity) {
        int color = rgb | (Math.round(255 * opacity) << 24);
        vertex(out, matrix, x, y, 0, 1, color);
        vertex(out, matrix, x2, y, 1, 1, color);
        vertex(out, matrix, x2, y2, 1, 0, color);
        vertex(out, matrix, x, y2, 0, 0, color);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, float x, float y, float u, float v, int color) {
        out.addVertex(matrix, x, y, 0).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
    }

    public int flashFrames() { return flashes + (style == null ? 0 : style.flashFrames()); }
    public int smokeRequests() { return puffs + (style == null ? 0 : style.smokeRequests()); }
}
