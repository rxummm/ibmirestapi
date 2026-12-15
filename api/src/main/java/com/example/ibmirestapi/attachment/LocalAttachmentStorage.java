package com.example.ibmirestapi.attachment;

import com.example.ibmirestapi.config.AttachmentProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * Filesystem storage for development and tests.
 */
@Component
@ConditionalOnProperty(prefix = "app.attachments", name = "storage", havingValue = "local")
public class LocalAttachmentStorage implements AttachmentStorage {

    private final Path baseDir;

    public LocalAttachmentStorage(AttachmentProperties properties) {
        this.baseDir = Paths.get(properties.getLocalDir()).toAbsolutePath().normalize();
    }

    @Override
    public String store(String filename, String contentType, byte[] data) {
        try {
            Files.createDirectories(baseDir);
            Path target = resolve(UUID.randomUUID() + "-" + safeName(filename));
            Files.write(target, data);
            return target.toString();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Unable to store attachment", e);
        }
    }

    @Override
    public byte[] load(String path) {
        try {
            return Files.readAllBytes(resolve(path));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Unable to read attachment", e);
        }
    }

    @Override
    public void delete(String path) {
        try {
            Files.deleteIfExists(resolve(path));
        } catch (IOException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Unable to delete attachment", e);
        }
    }

    private Path resolve(String name) {
        Path candidate = baseDir.resolve(name).normalize();
        if (!candidate.startsWith(baseDir)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid attachment path");
        }
        return candidate;
    }

    private String safeName(String filename) {
        String name = filename == null ? "attachment" : filename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[^A-Za-z0-9._-]", "_").trim();
        if (name.isEmpty()) {
            return "attachment";
        }
        return name.length() > 100 ? name.substring(name.length() - 100) : name;
    }
}
