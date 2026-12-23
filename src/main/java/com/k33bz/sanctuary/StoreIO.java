package com.k33bz.sanctuary;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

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
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private StoreIO() {
    }

    /**
     * Set a file that could not be read aside as {@code <name>.corrupt-<time>} so the next save does
     * not write defaults over it. Loaders call this before they continue empty. Returns the new path,
     * or null when there was nothing to move or the move failed (then the caller must not save).
     */
    public static Path quarantine(Path file) {
        if (!Files.exists(file)) {
            return null;
        }
        String base = file.getFileName() + ".corrupt-" + LocalDateTime.now().format(STAMP);
        Path to = file.resolveSibling(base);
        for (int i = 2; Files.exists(to); i++) {
            to = file.resolveSibling(base + "-" + i);
        }
        try {
            return Files.move(file, to);
        } catch (IOException e) {
            return null;
        }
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
