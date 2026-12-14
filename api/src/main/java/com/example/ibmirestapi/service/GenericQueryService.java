package com.example.ibmirestapi.service;

import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GenericQueryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final DataSource dataSource;
    private final ServerProperties serverProperties;

    public PageResult query(String serverId, String library, String table, int page, int size) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }

        String qualified = library.toUpperCase() + "." + table.toUpperCase();
        boolean allowed = server.getAllowedTables().stream().anyMatch(t -> t.equalsIgnoreCase(qualified));
        if (!allowed) {
            throw new ApiException(ErrorCode.TABLE_NOT_ALLOWED, "Table is not allowed: " + qualified);
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int offset = safePage * safeSize;

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String sql = "SELECT * FROM " + qualified
                + " OFFSET " + offset + " ROWS FETCH NEXT " + safeSize + " ROWS ONLY";

        try {
            Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + qualified, Long.class);
            long total = count == null ? 0 : count;
            return jdbc.query(sql, rs -> {
                ResultSetMetaData meta = rs.getMetaData();
                int columnCount = meta.getColumnCount();
                List<String> columns = new ArrayList<>();
                for (int i = 1; i <= columnCount; i++) {
                    columns.add(meta.getColumnLabel(i));
                }
                List<List<Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>();
                    for (int i = 1; i <= columnCount; i++) {
                        row.add(rs.getObject(i));
                    }
                    rows.add(row);
                }
                return new PageResult(columns, rows, safePage, safeSize, total);
            });
        } catch (DataAccessException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR,
                    "Query failed: " + e.getMostSpecificCause().getMessage(), e);
        }
    }
}
