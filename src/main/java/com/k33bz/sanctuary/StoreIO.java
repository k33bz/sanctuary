package com.k33bz.sanctuary;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * The one way this mod writes a store file. No Minecraft types, so {@code StoreIOTest} covers it.
 *
 * <p><b>Atomic:</b> the text goes to a {@code .tmp} sibling first and is then moved over the real
 * file, so a crash mid-write leaves the previous version instead of a truncated one.
 *
 * <p><b>Encodes leniently:</b> {@code Files.writeString} throws on text that is not valid UTF-16
 * (half of an emoji's surrogate pair). One such character in one anchor name used to make every
 * later save of the shared file fail, silently, until the restart rolled everything back.
 * {@code getBytes} writes a {@code ?} for the broken character and saves the rest.
 */
public final class StoreIO {
    private StoreIO() {
    }

    public static void writeAtomic(Path target, String text) throws IOException {
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        Files.write(tmp, text.getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
