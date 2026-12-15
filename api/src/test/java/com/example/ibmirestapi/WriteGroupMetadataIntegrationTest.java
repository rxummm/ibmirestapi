package com.example.ibmirestapi;

import com.example.ibmirestapi.service.MenuService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class WriteGroupMetadataIntegrationTest {

    @Autowired
    private MenuService menuService;

    @Test
    void writeActionsAreMarkedInMenuMetadata() {
        Set<String> writeRequired = menuService.writeRequiredMenus();

        assertThat(writeRequired).contains(
                "ORDERS.EDIT", "ORDERS.DELETE", "ORDERS.IMPORT", "ORDERS.EXPORT",
                "CALENDAR.SYNC", "CALENDAR.EVENT");
        assertThat(writeRequired).doesNotContain("ORDERS.LIST", "CALENDAR.MANAGE", "CORE.HOME");
    }
}
