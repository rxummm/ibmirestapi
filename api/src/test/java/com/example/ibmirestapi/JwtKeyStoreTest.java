package com.example.ibmirestapi;

import com.example.ibmirestapi.security.JwtKeyStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The persisted JWT key must be reused after a restart, otherwise every
 * restart would invalidate all issued tokens.
 */
class JwtKeyStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void reusesTheSameKeyAcrossRestarts() throws Exception {
        String location = tempDir.resolve("nested/jwt-key.pem").toString();
        JwtKeyStore store = new JwtKeyStore();

        KeyPair first = store.loadOrCreate(location);
        assertThat(Files.exists(Path.of(location))).isTrue();

        // A second "startup" reads the file instead of generating a new key.
        KeyPair second = new JwtKeyStore().loadOrCreate(location);

        assertThat(((RSAPrivateKey) second.getPrivate()).getModulus())
                .isEqualTo(((RSAPrivateKey) first.getPrivate()).getModulus());
        assertThat(((RSAPublicKey) second.getPublic()).getModulus())
                .isEqualTo(((RSAPublicKey) first.getPublic()).getModulus());
    }

    @Test
    void keepsMultipleKidsAcrossRestarts() throws Exception {
        String location = tempDir.resolve("keys/jwt.properties").toString();
        JwtKeyStore store = new JwtKeyStore();

        KeyPair first = store.loadOrCreate(location, "k1");
        KeyPair second = store.loadOrCreate(location, "k2");

        Map<String, KeyPair> reloaded = new JwtKeyStore().readAll(Path.of(location));
        assertThat(reloaded).containsOnlyKeys("k1", "k2");
        assertThat(((RSAPublicKey) reloaded.get("k1").getPublic()).getModulus())
                .isEqualTo(((RSAPublicKey) first.getPublic()).getModulus());
        assertThat(((RSAPublicKey) reloaded.get("k2").getPublic()).getModulus())
                .isEqualTo(((RSAPublicKey) second.getPublic()).getModulus());
    }

    @Test
    void generatedKeyIsKeptOwnerOnlyWhereSupported() throws Exception {
        String location = tempDir.resolve("jwt-key.pem").toString();
        new JwtKeyStore().loadOrCreate(location);

        Path file = Path.of(location);
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            assertThat(Files.getPosixFilePermissions(file).toString()).isEqualTo("rw-------");
        } else {
            assertThat(Files.isReadable(file)).isTrue();
        }
    }
}
