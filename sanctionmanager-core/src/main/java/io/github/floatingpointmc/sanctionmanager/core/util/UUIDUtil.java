package io.github.floatingpointmc.sanctionmanager.core.util;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.util.UUID;

/**
 * Converts UUIDs to the fixed-width, big-endian binary format used by SQL storage.
 */
public class UUIDUtil {
    /**
     * Writes the most significant 64 bits followed by the least significant 64 bits.
     *
     * @param uuid the UUID to encode
     * @return a new 16-byte array
     */
    public static byte[] uuidToBytes(@NotNull UUID uuid) {
        return ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits())
                .array();
    }

    /**
     * Decodes a value written by {@link #uuidToBytes(UUID)}.
     *
     * @param bytes the binary UUID
     * @return the decoded UUID
     * @throws IllegalArgumentException if the array length is not 16
     */
    public static @NotNull UUID bytesToUuid(byte @NotNull [] bytes) {
        if (bytes.length != 16) {
            throw new IllegalArgumentException("UUID must be exactly 16 bytes");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
