package dev.ctrlneo.motionprobe;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Synchronize the test script only. All game state travels through Minecraft. */
final class PeerRun {
    static final String ROLE = System.getProperty("motionprobe.role", "");

    static final String BENCHMARK = System.getProperty("motionprobe.benchmark");

    static boolean enabled() { return !ROLE.isEmpty(); }

    private static Path path(String signal) {
        return Path.of(System.getProperty("motionprobe.dir"), signal + ".signal");
    }

    static String read(String signal) {
        try {
            return Files.exists(path(signal)) ? Files.readString(path(signal)) : "";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void signal(String name, String value) {
        try {
            var tmp = path(name + "-tmp");
            Files.writeString(tmp, value);
            Files.move(tmp, path(name), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
