package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/** Local Photon sheets rendered in the active pass. Only the hand pass drives screen exposure. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class FlashLayers {
    private final ResourceLocation effect;

    private final int exposureColor;

    FlashLayers(ResourceLocation effect, int exposureColor) {
        this.effect = effect;
        this.exposureColor = exposureColor;
    }
    private record Layer(ParticleEmitter emitter, TileParticleRenderer renderer, RenderType pass) {}

    static RenderType unlit(ResourceLocation sprite) {
        return RenderType.create("roa_photon_additive", DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS, 256, RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(sprite, false, false))
                        .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    private static int exposureRed, exposureGreen, exposureBlue;
    private final Camera local = new Camera();
    private final List<Layer> layers = new ArrayList<>();
    private int duration;
    private float elapsed;
    private boolean reported;

    // A normal Photon world emitter would draw behind the hand and miss the first render frame.
    // Keep the cloned local hierarchy, advancing it on CtrlMotion's fractional game clock.
    int start(FX fx, ClientLevel level) {
        clear();
        var runtime = fx.createRuntime();
        if (!runtime.fxData.timeline().isEmpty()) throw new IllegalArgumentException("Timeline unsupported in hand pass");
        for (var object : runtime.fxData.objects()) {
            if (!(object instanceof ParticleEmitter emitter)) throw new IllegalArgumentException("Expected particle layer");
            var config = emitter.config;
            if (config.isLooping() || config.getSimulationSpace() != ParticleConfig.Space.Local
                    || config.physics.isEnable() || config.subEmitters.isEnable() || config.trails.isEnable()
                    || config.renderer.getRenderMode() != ParticleRendererSetting.Mode.Vertical
                    || config.renderer.getMaterials().size() != 1
                    || !(config.renderer.getMaterials().getFirst().getMaterial() instanceof TextureMaterial material)) {
                throw new IllegalArgumentException("Expected non-looping local flash sheets with one texture each");
            }
            emitter.setEffect(() -> level);
            emitter.setLevel(level);
            duration = Math.max(duration, config.getDuration());
            layers.add(new Layer(emitter, new TileParticleRenderer(config, config.defaultRenderRuntime), unlit(material.getTexture())));
        }
        if (duration <= 0) throw new IllegalArgumentException("Empty flash");
        return duration;
    }

    void clear() {
        for (var layer : layers) layer.renderer.dispose();
        layers.clear();
        duration = 0;
        elapsed = 0;
        reported = false;
    }

    boolean render(MultiBufferSource buffers, Matrix4f base, float age, float strength, boolean world) {
        if (layers.isEmpty()) return false;
        float time = Math.max(.001f, age);
        int visible = 0;
        for (var layer : layers) {
            var emitter = layer.emitter;
            if (time > elapsed) emitter.simulate(time - elapsed, elapsed == 0);
            var particles = emitter.getParticles().get(emitter.config.particleRenderType);
            if (particles == null || particles.isEmpty()) continue;
            var out = buffers.getBuffer(layer.pass);
            var hand = new FlashVertices(out, base, strength, world);
            layer.renderer.renderQueue(hand, particles, local, 1);
            if (hand.visible) visible++;
        }
        elapsed = time;
        if (visible > 0 && !reported && Boolean.getBoolean("motionprobe.photon")) {
            reported = true;
            LogUtils.getLogger().info("Photon drew {}{} with {} layers", world ? "world/" : "", effect.getPath(), visible);
        }
        return true;
    }

    // Photon supplies the geometry, UVs and colors. Adapt them to the unlit draw pass.
    private final class FlashVertices implements VertexConsumer {
        private final VertexConsumer out;
        private final Matrix4f pose;
        private final float strength;
        private final boolean world;
        private boolean visible;

        FlashVertices(VertexConsumer out, Matrix4f pose, float strength, boolean world) {
            this.world = world;
            this.out = out;
            this.pose = pose;
            this.strength = strength;
        }
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            out.addVertex(pose, x, y, z);
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            int alpha = Math.round(a * strength);
            visible |= alpha > 0;
            if (!world) {
                float gain = alpha / 255f * RoaConfig.CLIENT.exposureStrength.get().floatValue();
                exposureRed = Math.max(exposureRed, Math.round((exposureColor >> 16) * gain));
                exposureGreen = Math.max(exposureGreen, Math.round(((exposureColor >> 8) & 255) * gain));
                exposureBlue = Math.max(exposureBlue, Math.round((exposureColor & 255) * gain));
            }
            out.setColor(r, g, b, alpha);
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) { out.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    // Multiply the resolved scene by 1 + a short per-channel gain before the HUD. Preserve black and alpha.
    private static final RenderType EXPOSURE = RenderType.create("roa_flash_exposure", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 256, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(new RenderStateShard.TransparencyStateShard("roa_exposure", () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ONE);
                    }, () -> {
                        RenderSystem.defaultBlendFunc();
                        RenderSystem.disableBlend();
                    })).createCompositeState(false));

    @SubscribeEvent
    public static void begin(RenderFrameEvent.Pre event) { exposureRed = exposureGreen = exposureBlue = 0; }

    @SubscribeEvent
    public static void expose(RenderGuiEvent.Pre event) {
        if ((exposureRed | exposureGreen | exposureBlue) == 0) return;
        var gui = event.getGuiGraphics();
        int color = 0xff000000 | (exposureRed << 16) | (exposureGreen << 8) | exposureBlue;
        gui.fill(EXPOSURE, 0, 0, gui.guiWidth(), gui.guiHeight(), color);
        gui.flush();
        exposureRed = exposureGreen = exposureBlue = 0;
    }
}
