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
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MetadataService {

    private static final Set<String> SYSTEM_SCHEMAS = Set.of(
            "INFORMATION_SCHEMA", "SYS", "SYSCAT", "SYSIBM", "SYSFUN", "SYSPROC", "SYSSTAT",
            "QSYS", "QSYS2", "QSYSINC", "QTCP", "QTEMP", "SQLJ");

    private final DataSource dataSource;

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

    public List<String> libraries() {
        try (Connection connection = dataSource.getConnection();
             ResultSet rs = connection.getMetaData().getSchemas()) {
            List<String> result = new ArrayList<>();
            while (rs.next()) {
                String name = rs.getString("TABLE_SCHEM");
                if (name != null && !SYSTEM_SCHEMAS.contains(name.toUpperCase())) {
                    result.add(name);
                }
            }
            Collections.sort(result);
            return result;
        } catch (SQLException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Unable to list libraries", e);
        }
    }

    public List<String> tables(String library) {
        try (Connection connection = dataSource.getConnection();
             ResultSet rs = connection.getMetaData()
                     .getTables(connection.getCatalog(), library.toUpperCase(), "%", null)) {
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
}
