package com.example.ibmirestapi.web;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.http.HttpServletRequest;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class TraceFilterTest {

    private final TraceFilter filter = new TraceFilter();

    @Test
    void validToolHeaderBecomesAttributeAndMdcEntry() throws Exception {
        MockHttpServletRequest request = request("orders.create");
        AtomicReference<String> attribute = new AtomicReference<>();
        AtomicReference<String> mdc = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            attribute.set((String) ((HttpServletRequest) req).getAttribute(TraceFilter.MCP_TOOL_ATTRIBUTE));
            mdc.set(MDC.get(TraceFilter.MCP_TOOL_MDC_KEY));
        });

        assertThat(attribute.get()).isEqualTo("orders.create");
        assertThat(mdc.get()).isEqualTo("orders.create");
        assertThat(MDC.get(TraceFilter.MCP_TOOL_MDC_KEY)).isNull();
    }

    @Test
    void invalidToolHeadersAreIgnored() throws Exception {
        String tooLong = "a".repeat(41);
        for (String header : new String[]{"", "bad tool", "bad/tool", "工具", tooLong}) {
            MockHttpServletRequest request = request(header);
            AtomicReference<String> attribute = new AtomicReference<>("unchanged");
            AtomicReference<String> mdc = new AtomicReference<>("unchanged");

            filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
                attribute.set((String) ((HttpServletRequest) req).getAttribute(TraceFilter.MCP_TOOL_ATTRIBUTE));
                mdc.set(MDC.get(TraceFilter.MCP_TOOL_MDC_KEY));
            });

            assertThat(attribute.get()).as("attribute for header '%s'", header).isNull();
            assertThat(mdc.get()).as("MDC for header '%s'", header).isNull();
        }
    }

    @Test
    void missingToolHeaderIsIgnored() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/servers");
        AtomicReference<String> mdc = new AtomicReference<>("unchanged");

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> mdc.set(MDC.get(TraceFilter.MCP_TOOL_MDC_KEY)));

        assertThat(mdc.get()).isNull();
    }

    private MockHttpServletRequest request(String toolHeader) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/servers/US400CND/orders");
        request.addHeader(TraceFilter.MCP_TOOL_HEADER, toolHeader);
        return request;
    }
}
