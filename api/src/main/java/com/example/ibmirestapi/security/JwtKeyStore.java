package com.example.ibmirestapi.security;

import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Persists the JWT RSA key pairs so that tokens survive a restart.
 *
 * <p>When {@code app.security.jwt.key-store} points at a file the keys are
 * read from it on startup, or generated and saved (owner read/write only) when
 * the file (or a requested kid) does not exist yet. The file holds one entry
 * per kid; the legacy single PEM format is still read as kid {@code default}.
 * Without a key store an ephemeral key is used.
 */
@Slf4j
public class JwtKeyStore {

    private static final String KID_PREFIX = "kid.";
    private static final String PRIVATE_SUFFIX = ".private";
    private static final String PUBLIC_SUFFIX = ".public";

    private static final String PRIVATE_BEGIN = "-----BEGIN PRIVATE KEY-----";
    private static final String PRIVATE_END = "-----END PRIVATE KEY-----";
    private static final String PUBLIC_BEGIN = "-----BEGIN PUBLIC KEY-----";
    private static final String PUBLIC_END = "-----END PUBLIC KEY-----";

    /**
     * Loads the key pair for {@code kid} from {@code location}, creating and
     * persisting a new one when it is missing.
     */
    public KeyPair loadOrCreate(String location, String kid) throws Exception {
        Path path = Paths.get(location);
        Map<String, KeyPair> keys = Files.exists(path) ? readAll(path) : new LinkedHashMap<>();
        KeyPair existing = keys.get(kid);
        if (existing != null) {
            return existing;
        }
        KeyPair keyPair = generate();
        keys.put(kid, keyPair);
        writeAll(path, keys);
        log.info("Generated a new JWT RSA key pair for kid '{}' and stored it in {}", kid, path.toAbsolutePath());
        return keyPair;
    }

    /** Backwards-compatible single-key entry point (kid {@code default}). */
    public KeyPair loadOrCreate(String location) throws Exception {
        return loadOrCreate(location, JwtKeyRing.DEFAULT_KID);
    }

    public KeyPair generate() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    /** Reads every kid stored in the file (legacy PEM files become {@code default}). */
    public Map<String, KeyPair> readAll(Path path) throws Exception {
        String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        if (content.trim().startsWith(PRIVATE_BEGIN)) {
            Map<String, KeyPair> legacy = new LinkedHashMap<>();
            legacy.put(JwtKeyRing.DEFAULT_KID, fromPem(content));
            return legacy;
        }
        Properties properties = new Properties();
        properties.load(new StringReader(content));
        Map<String, KeyPair> keys = new LinkedHashMap<>();
        for (String name : properties.stringPropertyNames()) {
            if (!name.startsWith(KID_PREFIX) || !name.endsWith(PRIVATE_SUFFIX)) {
                continue;
            }
            String kid = name.substring(KID_PREFIX.length(), name.length() - PRIVATE_SUFFIX.length());
            String publicKey = properties.getProperty(KID_PREFIX + kid + PUBLIC_SUFFIX);
            if (publicKey != null) {
                keys.put(kid, toKeyPair(properties.getProperty(name), publicKey));
            }
        }
        return keys;
    }

    public void writeAll(Path path, Map<String, KeyPair> keys) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties properties = new Properties();
        keys.forEach((kid, keyPair) -> {
            properties.setProperty(KID_PREFIX + kid + PRIVATE_SUFFIX, encode(keyPair.getPrivate().getEncoded()));
            properties.setProperty(KID_PREFIX + kid + PUBLIC_SUFFIX, encode(keyPair.getPublic().getEncoded()));
        });
        StringWriter writer = new StringWriter();
        properties.store(writer, "JWT RSA key pairs, one entry per kid");
        Files.write(path, writer.toString().getBytes(StandardCharsets.UTF_8));
        restrictPermissions(path.toFile());
    }

    /** Backwards-compatible single-key read (kid {@code default}, else the first key). */
    public KeyPair read(Path path) throws Exception {
        Map<String, KeyPair> keys = readAll(path);
        KeyPair keyPair = keys.get(JwtKeyRing.DEFAULT_KID);
        if (keyPair == null && !keys.isEmpty()) {
            keyPair = keys.values().iterator().next();
        }
        if (keyPair == null) {
            throw new IllegalArgumentException("Key store contains no RSA key pair: " + path);
        }
        return keyPair;
    }

    /** Backwards-compatible single-key write (kid {@code default}). */
    public void write(Path path, KeyPair keyPair) throws IOException {
        Map<String, KeyPair> keys = new LinkedHashMap<>();
        keys.put(JwtKeyRing.DEFAULT_KID, keyPair);
        writeAll(path, keys);
    }

    private KeyPair fromPem(String content) throws Exception {
        KeyFactory factory = KeyFactory.getInstance("RSA");
        PrivateKey privateKey = factory.generatePrivate(
                new PKCS8EncodedKeySpec(decode(pemBlock(content, PRIVATE_BEGIN, PRIVATE_END))));
        PublicKey publicKey = factory.generatePublic(
                new X509EncodedKeySpec(decode(pemBlock(content, PUBLIC_BEGIN, PUBLIC_END))));
        return new KeyPair(publicKey, privateKey);
    }

    private KeyPair toKeyPair(String privateKey, String publicKey) throws Exception {
        KeyFactory factory = KeyFactory.getInstance("RSA");
        PrivateKey privateValue = factory.generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey)));
        PublicKey publicValue = factory.generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)));
        return new KeyPair(publicValue, privateValue);
    }

    /**
     * Least privilege: owner read/write only. POSIX permissions are used where
     * supported (IBM i / Linux), otherwise the file is made owner-only.
     */
    private void restrictPermissions(File file) {
        try {
            Files.setPosixFilePermissions(file.toPath(),
                    PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException e) {
            boolean ignored = file.setReadable(false, false)
                    & file.setWritable(false, false)
                    & file.setExecutable(false, false)
                    & file.setReadable(true, true)
                    & file.setWritable(true, true);
            if (!ignored) {
                log.warn("Could not restrict permissions on JWT key store {}", file.getAbsolutePath());
            }
        }
    }

    private String pemBlock(String content, String begin, String end) {
        int start = content.indexOf(begin);
        int stop = content.indexOf(end);
        if (start < 0 || stop < 0 || stop <= start) {
            throw new IllegalArgumentException("Key store is missing a " + begin + " block");
        }
        return content.substring(start + begin.length(), stop);
    }

    private String encode(byte[] value) {
        return Base64.getEncoder().encodeToString(value);
    }

    private byte[] decode(String pem) {
        return Base64.getMimeDecoder().decode(pem.replaceAll("\\s", ""));
    }
}
