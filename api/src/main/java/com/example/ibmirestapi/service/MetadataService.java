package com.example.ibmirestapi.service;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class MetadataService {

    private static final Set<String> SYSTEM_SCHEMAS = Set.of(
            "INFORMATION_SCHEMA", "SYS", "SYSCAT", "SYSIBM", "SYSFUN", "SYSPROC", "SYSSTAT",
            "QSYS", "QSYS2", "QSYSINC", "QTCP", "QTEMP", "SQLJ");

    /** Metadata changes rarely; a short TTL keeps catalog lookups off every request. */
    private static final long CACHE_TTL_MILLIS = 60_000L;

    private final DataSource dataSource;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public Map<String, Object> systemInfo(String serverId) {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("serverId", serverId);
            info.put("databaseProduct", meta.getDatabaseProductName());
            info.put("databaseVersion", meta.getDatabaseProductVersion());
            info.put("driver", meta.getDriverName());
            info.put("driverVersion", meta.getDriverVersion());
            return info;
        } catch (SQLException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Unable to read system information", e);
        }
    }

    public List<String> libraries(String serverId) {
        return cached("libraries:" + serverKey(serverId), this::loadLibraries);
    }

    public List<String> tables(String serverId, String library) {
        String lib = library == null ? "" : library.toUpperCase(Locale.ROOT);
        return cached("tables:" + serverKey(serverId) + ":" + lib, () -> loadTables(lib));
    }

    /**
     * Drops the cached metadata for one server (for example after a deployment
     * changed its schema).
     */
    public void invalidate(String serverId) {
        String prefix = serverKey(serverId);
        cache.keySet().removeIf(key -> key.endsWith(":" + prefix)
                || key.contains(":" + prefix + ":"));
    }

    private List<String> loadLibraries() {
        try (Connection connection = dataSource.getConnection();
             ResultSet rs = connection.getMetaData().getSchemas()) {
            List<String> result = new ArrayList<>();
            while (rs.next()) {
                String name = rs.getString("TABLE_SCHEM");
                if (name != null && !SYSTEM_SCHEMAS.contains(name.toUpperCase(Locale.ROOT))) {
                    result.add(name);
                }
            }
            Collections.sort(result);
            return result;
        } catch (SQLException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Unable to list libraries", e);
        }
    }

    private List<String> loadTables(String library) {
        try (Connection connection = dataSource.getConnection();
             ResultSet rs = connection.getMetaData()
                     .getTables(connection.getCatalog(), library, "%", null)) {
            List<String> result = new ArrayList<>();
            while (rs.next()) {
                result.add(rs.getString("TABLE_NAME"));
            }
            Collections.sort(result);
            return result;
        } catch (SQLException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Unable to list tables for library " + library, e);
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Supplier<T> loader) {
        long now = System.currentTimeMillis();
        CacheEntry entry = cache.get(key);
        if (entry != null && entry.expiresAt > now) {
            return (T) entry.value;
        }
        T value = loader.get();
        cache.put(key, new CacheEntry(value, now + CACHE_TTL_MILLIS));
        return value;
    }

    private String serverKey(String serverId) {
        return serverId == null ? "default" : serverId.toUpperCase(Locale.ROOT);
    }

    private static final class CacheEntry {
        private final Object value;
        private final long expiresAt;

        private CacheEntry(Object value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }
}
