package dev.ctrlneo.motionprobe;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("motionprobe")
@PrefixGameTestTemplate(false)
public final class ServerCheck {
    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 3000)
    public static void verifyRegistrations(GameTestHelper helper) {
        for (String name : new String[]{"kettle", "rattler"}) {
            var id = ResourceLocation.fromNamespaceAndPath("roa", name);
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "Missing item " + id);
        }
        if (PeerRun.enabled()) {
            new PeerHost(helper).start();
        } else {
            MotionProbe.passed();
            helper.succeed();
        }
    }
}
