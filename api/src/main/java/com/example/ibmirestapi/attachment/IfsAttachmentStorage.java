package com.example.ibmirestapi.attachment;

import com.example.ibmirestapi.config.AttachmentProperties;
import com.example.ibmirestapi.config.ServerContext;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.ibmi.IbmConnectionFactory;
import com.example.ibmirestapi.ibmi.Jt400Call;
import com.ibm.as400.access.AS400;
import com.ibm.as400.access.AS400SecurityException;
import com.ibm.as400.access.IFSFile;
import com.ibm.as400.access.IFSFileInputStream;
import com.ibm.as400.access.IFSFileOutputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;

/**
 * Stores attachments in an IFS directory on IBM i using jt400. The connection
 * reuses the host and account of a server registry entry: either
 * {@code app.attachments.ifs-server} or the server of the current request.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.attachments", name = "storage", havingValue = "ifs")
public class IfsAttachmentStorage implements AttachmentStorage {

    private static final int BUFFER_SIZE = 8192;

    private final AttachmentProperties properties;
    private final ServerProperties serverProperties;
    private final IbmConnectionFactory ibmConnectionFactory;

    @Override
    public String store(String filename, String contentType, byte[] data) {
        String serverId = resolveServerId();
        AS400 system = ibmConnectionFactory.open(serverId);
        try {
            return Jt400Call.call("ifs.store", serverId, () -> {
                try {
                    String dir = directory();
                    IFSFile directory = new IFSFile(system, dir);
                    if (!directory.exists() && !directory.mkdirs()) {
                        throw new ApiException(ErrorCode.IBM_I_ERROR,
                                "Unable to create IFS directory " + dir);
                    }
                    String name = UUID.randomUUID() + "-" + safeName(filename);
                    IFSFile file = new IFSFile(system, dir, name);
                    try (IFSFileOutputStream out = new IFSFileOutputStream(file)) {
                        out.write(data, 0, data.length);
                        out.flush();
                    }
                    return dir + "/" + name;
                } catch (IOException | AS400SecurityException e) {
                    throw new ApiException(ErrorCode.IBM_I_ERROR,
                            "Unable to store attachment on IFS", e);
                }
            });
        } finally {
            system.disconnectAllServices();
        }
    }

    @Override
    public byte[] load(String path) {
        String serverId = resolveServerId();
        AS400 system = ibmConnectionFactory.open(serverId);
        try {
            IFSFile file = file(system, path);
            return Jt400Call.call("ifs.load", serverId, () -> {
                try (IFSFileInputStream in = new IFSFileInputStream(file)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[BUFFER_SIZE];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    return out.toByteArray();
                } catch (IOException | AS400SecurityException e) {
                    throw new ApiException(ErrorCode.IBM_I_ERROR,
                            "Unable to read attachment from IFS", e);
                }
            });
        } finally {
            system.disconnectAllServices();
        }
    }

    @Override
    public void delete(String path) {
        String serverId = resolveServerId();
        AS400 system = ibmConnectionFactory.open(serverId);
        try {
            IFSFile file = file(system, path);
            Jt400Call.call("ifs.delete", serverId, () -> {
                try {
                    if (file.exists() && !file.delete()) {
                        throw new ApiException(ErrorCode.IBM_I_ERROR,
                                "Unable to delete IFS file " + path);
                    }
                    return null;
                } catch (IOException e) {
                    throw new ApiException(ErrorCode.IBM_I_ERROR,
                            "Unable to delete attachment from IFS", e);
                }
            });
        } finally {
            system.disconnectAllServices();
        }
    }

    private IFSFile file(AS400 system, String path) {
        String dir = directory();
        if (!StringUtils.hasText(path) || !path.startsWith(dir + "/")
                || path.contains("/../") || path.endsWith("/..")) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid attachment path");
        }
        return new IFSFile(system, path);
    }

    private String resolveServerId() {
        String serverId = StringUtils.hasText(properties.getIfsServer())
                ? properties.getIfsServer().trim().toUpperCase() : ServerContext.get();
        ServerProperties.ServerDef server = serverId == null
                ? null : serverProperties.getServers().get(serverId);
        if (server == null || !StringUtils.hasText(server.getHost())) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND,
                    "No IBM i server with a host is available for IFS storage");
        }
        return serverId;
    }

    private String directory() {
        String dir = StringUtils.hasText(properties.getIfsDir())
                ? properties.getIfsDir().trim() : "/home/ibmiapi/attachments";
        while (dir.endsWith("/") && dir.length() > 1) {
            dir = dir.substring(0, dir.length() - 1);
        }
        return dir;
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
