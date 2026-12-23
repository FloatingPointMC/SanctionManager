package io.github.floatingpointmc.sanctionmanager.api.credential;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CredentialTest {
    @Test
    void zerosTemporaryCopyOnNormalCompletion() {
        char[] source = "secret".toCharArray();
        AtomicReference<char[]> captured = new AtomicReference<char[]>();
        try (Credential credential = new Credential("user", source)) {
            credential.usePassword(temp -> {
                captured.set(temp);
                assertArrayEquals("secret".toCharArray(), temp);
            });
            assertArrayEquals(new char[source.length], captured.get());
            assertThrows(IllegalStateException.class, () -> credential.usePassword(temp -> {}));
            // Idempotent close
            credential.close();
        }
        assertEquals("secret", new String(source));
    }

    @Test
    void zerosTemporaryCopyWhenCallbackThrows() {
        char[] source = "secret".toCharArray();
        AtomicReference<char[]> captured = new AtomicReference<char[]>();
        try (Credential credential = new Credential("user", source)) {
            IllegalStateException boom = assertThrows(IllegalStateException.class, () ->
                    credential.usePassword(temp -> {
                        captured.set(temp);
                        throw new IllegalStateException("boom");
                    }));
            assertEquals("boom", boom.getMessage());
            assertArrayEquals(new char[source.length], captured.get());
            assertThrows(IllegalStateException.class, () -> credential.usePassword(temp -> {}));
            credential.close();
        }
    }
}
