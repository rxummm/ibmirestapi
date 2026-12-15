package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Physical IBM i table names for the business entities. Entities declare a
 * logical name (for example {@code ORDERS}); the MyBatis-Plus dynamic table
 * interceptor rewrites it to the configured physical name.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.tables")
public class TableProperties {

    private String orders = "ORDERLIB.ORDERS";
    private String customers = "CUSTLIB.CUSTOMERS";
    private String calendar = "ORDERLIB.CALENDAR";
    private String orderHistory = "ORDERLIB.ORDER_HISTORY";
    private String orderAttachment = "ORDERLIB.ORDER_ATTACHMENT";

    /**
     * @return logical (entity) name to physical table name, keys uppercase
     */
    public Map<String, String> logicalToPhysical() {
        Map<String, String> tables = new LinkedHashMap<>();
        tables.put("ORDERS", orders);
        tables.put("CUSTOMERS", customers);
        tables.put("CALENDAR", calendar);
        tables.put("ORDER_HISTORY", orderHistory);
        tables.put("ORDER_ATTACHMENT", orderAttachment);
        return tables;
    }
}
