package dev.ctrlneo.motionprobe;

import dev.ctrlneo.ctrlmotion.api.PoseBlend;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.data.event.GatherDataEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** A separate consumer loaded from the verification mods folder. */
@Mod("motionprobe")
public final class MotionProbe {
    static final String MODE = System.getProperty("motionprobe.mode");

    public MotionProbe(IEventBus bus) {
        if ("data".equals(MODE)) bus.addListener((GatherDataEvent event) -> passed());
    }

    static void passed() {
        var list = ModList.get();
        for (String id : new String[]{"ctrlmotion", "azurelib", "photon", "ldlib2", "kilagraph", "motionprobe", "roa"}) {
            long count = list.getMods().stream().filter(info -> id.equals(info.getModId())).count();
            if (count != 1) throw new AssertionError("Found " + count + " copies of " + id);
        }
        var blend = new PoseBlend();
        blend.advance(0, true, .2);
        if (Math.abs(blend.sample(4) - .98) > .001) throw new AssertionError("Unexpected blend");
        var version = ModList.get().getModContainerById("ctrlmotion").orElseThrow()
                .getModInfo().getVersion().toString();
        if (!version.equals(System.getProperty("motionprobe.version")))
            throw new AssertionError("Unexpected CtrlMotion version " + version);
        try {
            Files.writeString(Path.of("verified.txt"), MODE + " " + version, java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
