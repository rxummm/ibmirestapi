package com.example.ibmirestapi;

import com.example.ibmirestapi.config.ServerContext;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.module.orders.OrderQuery;
import com.example.ibmirestapi.module.orders.OrdersMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The same MyBatis mapper must hit the table configured for the current
 * server. Two mock servers map the logical ORDERS entity to different schemas.
 */
@SpringBootTest(properties = {
        "app.servers.US400CND.tables.orders=ORDERLIB.ORDERS",
        "app.servers.US400HKD.tables.orders=HKORDERLIB.ORDERS"
})
class PerServerTableMappingIntegrationTest {

    @Autowired
    private OrdersMapper ordersMapper;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ServerProperties serverProperties;

    @AfterEach
    void clearServer() {
        ServerContext.clear();
    }

    @Test
    void sameMapperUsesTheTableOfTheCurrentServer() {
        assertThat(serverProperties.getServers().get("US400HKD").getTables())
                .containsEntry("orders", "HKORDERLIB.ORDERS");

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        try {
            ServerContext.set("US400HKD");
            jdbc.execute("DROP SCHEMA IF EXISTS HKORDERLIB CASCADE");
            jdbc.execute("CREATE SCHEMA HKORDERLIB");
            jdbc.execute("CREATE TABLE HKORDERLIB.ORDERS ("
                    + " ORDER_ID INT PRIMARY KEY, CUSTOMER_ID INT NOT NULL,"
                    + " STATUS VARCHAR(20) NOT NULL, AMOUNT DECIMAL(12, 2) NOT NULL,"
                    + " CREATED_AT TIMESTAMP DEFAULT CURRENT_TIMESTAMP, VERSION INT DEFAULT 0)");
            jdbc.update("INSERT INTO HKORDERLIB.ORDERS (ORDER_ID, CUSTOMER_ID, STATUS, AMOUNT)"
                    + " VALUES (9001, 501, 'OPEN', 10.00)");

            assertThat(ordersMapper.countOrders(new OrderQuery())).isEqualTo(1);

            ServerContext.set("US400CND");
            assertThat(ordersMapper.countOrders(new OrderQuery())).isEqualTo(4);
        } finally {
            ServerContext.set("US400HKD");
            jdbc.execute("DROP SCHEMA IF EXISTS HKORDERLIB CASCADE");
        }
    }
}
