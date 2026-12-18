package dev.ctrlneo.motionprobe;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import dev.ctrlneo.ctrlmotion.api.client.AnimationLayer;
import dev.ctrlneo.ctrlmotion.api.client.MotionItemRenderer;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.RoaRigProfiles;
import dev.ctrlneo.roa.foundation.client.renderer.AimSockets;
import mod.azure.azurelib.common.animation.AzAnimationContext;
import mod.azure.azurelib.common.animation.AzAnimationTimer;
import mod.azure.azurelib.common.animation.AzAnimatorConfig;
import mod.azure.azurelib.common.animation.cache.AzBakedAnimationCache;
import mod.azure.azurelib.common.animation.cache.AzBoneCache;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.cache.AzBakedModelCache;
import mod.azure.azurelib.common.render.item.AzItemRendererRegistry;
import mod.azure.azurelib.common.util.client.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Run after the initial loading overlay and again after a full resource reload. */
@EventBusSubscriber(modid = "motionprobe", value = Dist.CLIENT)
public final class ClientCheck {
    private static CompletableFuture<Void> reload;
    private static final Map<String, BlendProbe> held = new HashMap<>();
    private static boolean finished;
    private static float pitch, yaw, roll;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeCamera(ViewportEvent.ComputeCameraAngles event) {
        pitch = event.getPitch();
        yaw = event.getYaw();
        roll = event.getRoll();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterCamera(ViewportEvent.ComputeCameraAngles event) {
        if (PeerRun.enabled())
            PeerClient.camera(event.getPitch() - pitch, event.getYaw() - yaw, event.getRoll() - roll);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeInput(PlayerTickEvent.Post event) {
        if (PeerRun.enabled() && event.getEntity() == Minecraft.getInstance().player && PeerClient.sprinting())
            event.getEntity().setSprinting(true);
    }

    @SubscribeEvent
    public static void captureFrame(RenderFrameEvent.Post event) {
        if (PeerRun.enabled()) PeerClient.captureFrame();
    }

    @SubscribeEvent
    public static void playerRendered(RenderPlayerEvent.Post event) {
        if (PeerRun.enabled()) PeerClient.checkArms(event);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (finished || !"client".equals(MotionProbe.MODE)) return;
        var mc = Minecraft.getInstance();
        if (!mc.isGameLoadFinished() || mc.getOverlay() != null) return;
        if (PeerRun.enabled()) {
            PeerClient.tick(mc);
            return;
        }
        if (reload != null && !reload.isDone()) return;
        if (reload != null) reload.join();
        verify("kettle", true);
        verify("rattler", false);
        verifyItems(mc);
        if (reload == null) {
            // Force one handle back to legacy defaults. Both existing renderer factories
            // must see their resource profiles again once the listener has run.
            RoaRigProfiles.handle("kettle").reset();
            reload = mc.reloadResourcePacks();
        } else {
            finished = true;
            MotionProbe.passed();
            mc.stop();
        }
    }

    private static void verifyItems(Minecraft mc) {
        String[] names = {"heavy_ammo", "medium_ammo", "light_ammo", "energy_clip", "launcher_ammo", "shotgun_ammo"};
        for (String name : names) {
            var stack = BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow().getDefaultInstance();
            var model = mc.getItemRenderer().getModel(stack, null, null, 0);
            var renderer = Objects.requireNonNull(AzItemRendererRegistry.getOrNull(stack.getItem()), name + " renderer");
            var geometry = id("geo/item/ammo/" + name + ".geo.json");
            var texture = id("textures/item/ammo/" + name + ".png");
            if (!model.isCustomRenderer() || !geometry.equals(renderer.config().modelLocation(stack))
                    || !texture.equals(renderer.config().textureLocation(stack)))
                throw new AssertionError("Wrong AzureLib item binding for " + name);
            var baked = Objects.requireNonNull(AzBakedModelCache.getInstance().getNullable(geometry), name + " geometry");
            Objects.requireNonNull(baked.getBoneOrNull("transform"), name + " root");
            if (baked.getBonesByName().values().stream().noneMatch(bone -> !bone.getMeshes().isEmpty()))
                throw new AssertionError("Missing cartridge or cell meshes for " + name);
            try (var stream = mc.getResourceManager().open(texture);
                 var image = NativeImage.read(stream)) {
                if (image.getWidth() > 64 || image.getHeight() > 64)
                    throw new AssertionError("Ammo texture exceeds 64x64 for " + name);
            } catch (IOException e) {
                throw new AssertionError("Cannot read " + texture, e);
            }
        }
        renderItemPreview(mc, names, "ammo", 370);
        // Allow the ends of long barrels to extend a little beyond the slot.
        renderItemPreview(mc, new String[]{"kettle", "rattler", "ferro"}, "weapons", 300);
    }

    private static void verifyDisplay(Minecraft mc, String folder, String name, ItemStack stack) throws IOException {
        var model = mc.getItemRenderer().getModel(stack, null, null, 0);
        try (var reader = mc.getResourceManager().openAsReader(id("geo/item/" + folder + "/" + name + ".bbmodel"))) {
            var display = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("display");
            for (var view : ItemDisplayContext.values()) {
                if (view == ItemDisplayContext.NONE) continue;
                var slot = display.getAsJsonObject(view.getSerializedName());
                // Minecraft inherits the opposite hand when a left-hand slot is absent.
                if (slot == null && (view == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                        || view == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) continue;
                var translation = slot == null ? null : slot.getAsJsonArray("translation");
                float expected = translation == null ? 0 : translation.get(1).getAsFloat();
                float actual = model.getTransforms().getTransform(view).translation.y() * 16;
                if (Math.abs(expected - actual) > .0051f)
                    throw new AssertionError(name + " " + view + " Y expected " + expected + ", got " + actual);
            }
        }
    }

    private static void renderItemPreview(Minecraft mc, String[] names, String folder, int slotSize) {
        var target = new TextureTarget(1200, 400 * ((names.length + 2) / 3), true, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        try {
            target.setClearColor(0.125f, 0.14f, 0.16f, 1);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, target.width, target.height, 0, -10000, 10000),
                    VertexSorting.ORTHOGRAPHIC_Z);
            var buffers = mc.renderBuffers().bufferSource();
            for (int i = 0; i < names.length; i++) {
                var stack = BuiltInRegistries.ITEM.getOptional(id(names[i])).orElseThrow().getDefaultInstance();
                verifyDisplay(mc, folder, names[i], stack);
                var pose = new PoseStack();
                pose.translate(200 + 400 * (i % 3), 200 + 400 * (i / 3), 0);
                pose.scale(slotSize, -slotSize, slotSize);
                mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, pose, buffers, null, 0);
            }
            buffers.endBatch();
            if (reload != null) {
                try (var snap = Screenshot.takeScreenshot(target)) {
                    snap.writeToFile(new File(folder + ".png"));
                }
            }
        } catch (IOException e) {
            throw new AssertionError("Cannot verify the " + folder + " display", e);
        } finally {
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void verify(String name, boolean kettle) {
        var profile = RoaRigProfiles.handle(name).get();
        if (profile.layer("fire").mask().size() != 1 || profile.hands().size() != (kettle ? 0 : 1))
            throw new AssertionError(name + " did not load the resource pack profile");
        var item = BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow();
        var renderer = Objects.requireNonNull(AzItemRendererRegistry.getOrNull(item), name + " renderer");
        if (!(renderer.config().createAnimator() instanceof GunAzItemAnimator animator) || animator.profile() != profile)
            throw new AssertionError(name + " renderer factory has a stale rig");
        for (var display : ItemDisplayContext.values()) {
            if (renderer.config().shouldAnimateInContext(display) != display.firstPerson())
                throw new AssertionError("Unexpected animation context " + display);
        }
        var model = Objects.requireNonNull(AzBakedModelCache.getInstance()
                .getNullable(id("geo/item/weapons/" + name + ".geo.json")), name + " model");
        Objects.requireNonNull(model.getBoneOrNull("transform"), name + " root");
        Objects.requireNonNull(model.getBoneOrNull("roa_camera"), name + " camera track");
        Objects.requireNonNull(model.getBoneOrNull("roa_aim"), name + " aim socket");
        var sockets = dev.ctrlneo.ctrlmotion.api.client.AnimatedSockets.sample(model, profile.rig());
        if (profile.markers().stream().noneMatch(m -> m.name().equals("action_start")
                && "muzzle".equals(m.socket()) && sockets.containsKey(m.socket())))
            throw new AssertionError(name + " failed to resolve the effect marker");
        if (profile.markers().stream().noneMatch(m -> m.name().equals("shell_eject")
                && "eject".equals(m.socket()) && sockets.containsKey(m.socket())))
            throw new AssertionError(name + " failed to resolve the shell marker");
        if (kettle) {
            if (profile.markers().stream().noneMatch(m -> m.clip().equals("weapon.reload")
                    && m.name().equals("bottle_release") && "bottle_nozzle".equals(m.socket())
                    && sockets.containsKey(m.socket())))
                throw new AssertionError("Missing Kettle bottle release marker or socket");
        } else {
            checkRattlerHand(model, item.getDefaultInstance());
        }
        for (boolean left : new boolean[]{false, true})
            checkSockets(name, model, item.getDefaultInstance(), left, kettle ? "weaponbody" : "parent");
        var animations = Objects.requireNonNull(AzBakedAnimationCache.getInstance()
                .getNullable(id("animations/item/weapons/" + name + ".animation.json")), name + " animations");
        for (String clip : new String[]{"weapon.idle", "weapon.aim", "weapon.fire", "weapon.sprinting"})
            Objects.requireNonNull(animations.getAnimation(clip), name + " " + clip);
        if (kettle) {
            for (String clip : new String[]{"weapon.unholster", "weapon.reload"})
                Objects.requireNonNull(animations.getAnimation(clip), name + " " + clip);
        }
        held.computeIfAbsent(name, BlendProbe::new).check(model, kettle ? "weaponbody" : "parent");
    }

    // Keep the same controller queues alive across the real resource pack reload.
    // Sampling at a fixed time isolates the layer weights from clip progression.
    private static final class BlendProbe extends GunAzItemAnimator {
        private final ItemStack stack;
        private final AnimationLayer<ItemStack> idle, sprint;

        BlendProbe(String name) {
            super(name);
            stack = BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow().getDefaultInstance();
            getOrCreateContext(UUID.randomUUID(), stack);
            idle = new AnimationLayer<>(this, getAnimationControllerContainer(), "idle");
            sprint = new AnimationLayer<>(this, getAnimationControllerContainer(), "sprint");
        }

        @Override protected void preAnimationSetup(ItemStack stack, double time, float partialTick) {}
        @Override public void setCustomAnimations(ItemStack stack, float partialTick) {}

        void check(AzBakedModel model, String bone) {
            var cache = context().boneCache();
            if (cache.getTemplateModel() == model) throw new AssertionError("Expected a fresh model after reload");
            cache.setActiveModel(model);
            double rest = sample(bone, 0);
            double full = sample(bone, 1);
            double half = sample(bone, .5f);
            if (!(Math.abs(full - rest) > .01 && Math.abs(half - (full + rest) / 2) < .001))
                throw new AssertionError(bone + " sprint blend " + rest + " / " + half + " / " + full);
        }

        double sample(String bone, float weight) {
            idle.loop(stack, "weapon.idle", 1);
            sprint.loop(stack, "weapon.sprinting", weight);
            animate(stack, 0, false);
            return context().boneCache().getBakedModel().getBoneOrNull(bone).getRotZ();
        }
    }

    private static Vector3f anchor(AzBakedModel model, float offsetY, String... path) {
        var poses = new PoseStack();
        for (String name : path) RenderUtils.prepMatrixForBone(poses, model.getBoneOrNull(name));
        RenderUtils.translateToPivotPoint(poses, model.getBoneOrNull(path[path.length - 1]));
        return poses.last().pose().transformPosition(new Vector3f(0, offsetY / 16, 0)).mul(16);
    }

    private static void checkRattlerHand(AzBakedModel template, ItemStack stack) {
        var config = AzAnimatorConfig.defaultConfig();
        var cache = new AzBoneCache();
        cache.setActiveModel(template);
        var model = cache.getBakedModel();
        var layer = new AzAnimationContext<ItemStack>(cache, config, new AzAnimationTimer(config)).poseLayer();
        var modifiers = new GunAzItemAnimator(RoaRigProfiles.handle("rattler").get()).getPoseModifiers();
        var arm = model.getBoneOrNull("leftArm");
        // Reference idle pose from the original Rattler export.
        arm.updatePosition(-2.35031f, -2.78949f, -15.8518f);
        arm.updateRotation((float) Math.toRadians(-98.61775), (float) Math.toRadians(34.05444),
                (float) Math.toRadians(164.85629));
        var authored = anchor(model, 2, "transform", "parent", "leftArm");
        var goal = anchor(model, 0, "transform", "parent", "weapon", "roa_left_hand");
        if (!(authored.distance(goal) < .001f)) throw new AssertionError("Rattler wrist mismatch " + authored + " " + goal);
        model.getBoneOrNull("weapon").updatePosition(1, -2, .5f);
        goal = anchor(model, 0, "transform", "parent", "weapon", "roa_left_hand");
        for (float weight : new float[]{0, .5f, 1, 0}) {
            layer.setWeight("leftHand", weight);
            layer.apply(modifiers, stack, 0);
            var actual = anchor(model, 2, "transform", "parent", "leftArm");
            if (!(actual.distance(authored.lerp(goal, weight, new Vector3f())) < .001f))
                throw new AssertionError("Rattler hand fit at " + weight + " was " + actual);
        }
    }

    private static void checkSockets(String name, AzBakedModel model, ItemStack stack, boolean left, String parent) {
        var rig = GunAzItemAnimator.defaultRig(name);
        model = model.deepCopy();
        var animated = model.getBoneOrNull(parent);
        animated.updateRotation(.04f, .1f, .75f);
        animated.updatePosition(3, 2.45f, 0);
        var poses = new PoseStack();
        poses.translate(left ? -.56 : .56, -.52, -.72);
        var view = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        Minecraft.getInstance().getItemRenderer().getModel(stack, null, null, 0)
                .getTransforms().getTransform(view).apply(left, poses);
        var original = new Matrix4f(poses.last().pose());
        checkTurns(name, model, stack, original);
        poses.pushPose();
        boolean fitted = AimSockets.fit(poses, model, rig, stack, 1);
        var base = new Matrix4f(poses.last().pose());
        poses.popPose();
        if (!fitted) throw new AssertionError(name + " missing pivot");
        var parts = ServerCheck.attachments();
        stack.set(RoaDataComponents.GUN_ATTACHMENTS.get(), parts);
        checkTurns(name, model, stack, original);
        var absent = AzBakedModel.getDefault();
        if (AimSockets.fit(poses, absent, rig, stack, 1) || !original.equals(poses.last().pose()))
            throw new AssertionError("Unresolved optic moved the authored pose");

        var pivot = model.getBoneOrNull("roa_aim");
        poses.pushPose();
        poses.last().pose().set(base);
        RenderUtils.prepMatrixForBone(poses, model.getBoneOrNull(rig.root()));
        RenderUtils.prepMatrixForBone(poses, model.getBoneOrNull(parent));
        RenderUtils.translateToPivotPoint(poses, pivot);
        if (Math.hypot(poses.last().pose().m30(), poses.last().pose().m31()) > 1e-5)
            throw new AssertionError("Animated pivot missed screen center");
        poses.popPose();
        stack.set(RoaDataComponents.AIM_SOCKET.get(), new SocketBinding("roa_aim"));
        poses.pushPose();
        if (!AimSockets.fit(poses, model, rig, stack, 1)) throw new AssertionError("No attachment fit");
        var equipped = new Matrix4f(poses.last().pose());
        poses.popPose();
        poses.pushPose();
        if (!MotionItemRenderer.fitSocket(poses, model, pivot, ServerCheck.OPTIC, 1)
                || !equipped.equals(poses.last().pose(), 1e-5f)) throw new AssertionError("Override lost priority");
        poses.popPose();

        parts.optic().set(RoaDataComponents.AIM_SOCKET.get(), new SocketBinding("missing"));
        poses.pushPose();
        AimSockets.fit(poses, model, rig, stack, 1);
        var fallback = new Matrix4f(poses.last().pose());
        poses.popPose();
        MotionItemRenderer.fitSocket(poses, model, pivot, new SocketBinding("roa_aim"), 1);
        if (!fallback.equals(poses.last().pose(), 1e-5f) || fallback.equals(equipped, 1e-5f))
            throw new AssertionError("Missing attachment did not restore the base socket");
    }

    // Reproduce GameRenderer's split camera rotation. A fixed authored frame must
    // have the same final transform at every yaw/pitch, including a partial blend.
    private static void checkTurns(String name, AzBakedModel model, ItemStack stack, Matrix4f hand) {
        var rig = GunAzItemAnimator.defaultRig(name);
        for (float weight : new float[]{0, .5f, 1}) {
            var expected = new PoseStack();
            expected.mulPose(hand);
            AimSockets.fit(expected, model, rig, stack, weight);
            for (float yaw : new float[]{-3.14f, -1.57f, .6f, 1.57f, 3.14f}) {
                for (float pitch : new float[]{-1.55f, 0, .55f, 1.55f}) {
                    var camera = new Matrix4f().rotationXYZ(pitch, yaw, .07f);
                    var poses = new PoseStack();
                    poses.mulPose(new Matrix4f(camera).invert());
                    poses.mulPose(hand);
                    AimSockets.fitInView(poses, camera, model, rig, stack, weight);
                    var result = new Matrix4f(camera).mul(poses.last().pose());
                    var normals = new Matrix3f(camera).mul(poses.last().normal());
                    if (!result.equals(expected.last().pose(), 1e-5f)
                            || !normals.equals(expected.last().normal(), 1e-5f))
                        throw new AssertionError(name + " moved with camera at " + yaw + ", " + pitch);
                }
            }
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("roa", path);
    }
}
