package com.example.ibmirestapi;

import com.example.ibmirestapi.module.orders.Order;
import com.example.ibmirestapi.module.orders.OrderAttachmentService;
import com.example.ibmirestapi.module.orders.OrderHistoryService;
import com.example.ibmirestapi.module.orders.OrdersController;
import com.example.ibmirestapi.module.orders.OrdersMapper;
import com.example.ibmirestapi.service.OrdersExcelService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Controller-level check for the export truncation response header.
 */
@ExtendWith(MockitoExtension.class)
class OrdersControllerExportTest {

    @Mock
    private OrdersMapper ordersMapper;

    @Mock
    private OrdersExcelService ordersExcelService;

    @Mock
    private OrderHistoryService orderHistoryService;

    @Mock
    private OrderAttachmentService orderAttachmentService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new OrdersController(ordersMapper, ordersExcelService,
                        orderHistoryService, orderAttachmentService))
                .build();
        when(ordersMapper.selectOrders(any())).thenReturn(List.of(new Order()));
    }

    @Test
    void exportSetsTruncatedHeaderWhenLimitIsReached() throws Exception {
        when(ordersExcelService.export(anyList()))
                .thenReturn(new OrdersExcelService.ExportResult(new byte[]{1, 2}, true, 10000));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/export"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Export-Truncated", "true"));
    }

    @Test
    void exportOmitsTruncatedHeaderForSmallResult() throws Exception {
        when(ordersExcelService.export(anyList()))
                .thenReturn(new OrdersExcelService.ExportResult(new byte[]{1, 2}, false, 1));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/export"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Export-Truncated"));
    }
}
