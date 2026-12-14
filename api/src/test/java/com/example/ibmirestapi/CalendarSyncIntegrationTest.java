package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CalendarSyncIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void syncWritesCalendarRowsWithRules() throws Exception {
        String writer = userLogin("ADMIN", "123");
        String payload = objectMapper.writeValueAsString(Map.of(
                "from", "2026-01-01",
                "to", "2026-01-07",
                "includeWeekends", false,
                "holidays", List.of(Map.of("date", "2026-01-01", "name", "元旦")),
                "lunar", Map.of("2026-01-01", "冬月十三")));

        mockMvc.perform(post("/api/v1/servers/US400CND/calendar/sync")
                        .header("Authorization", bearer(writer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.holidays").value(1));

        mockMvc.perform(get("/api/v1/servers/US400CND/calendar?from=2026-01-01&to=2026-01-07")
                        .header("Authorization", bearer(writer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(5)))
                .andExpect(jsonPath("$.data[0].dayType").value("HOLIDAY"))
                .andExpect(jsonPath("$.data[0].holidayName").value("元旦"))
                .andExpect(jsonPath("$.data[0].lunarDate").value("冬月十三"));

        // Idempotent: syncing the same range again replaces instead of duplicating.
        mockMvc.perform(post("/api/v1/servers/US400CND/calendar/sync")
                        .header("Authorization", bearer(writer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/servers/US400CND/calendar?from=2026-01-01&to=2026-01-07")
                        .header("Authorization", bearer(writer)))
                .andExpect(jsonPath("$.data", hasSize(5)));

        // A manually added event survives a later sync of the same range.
        mockMvc.perform(post("/api/v1/servers/US400CND/calendar/event")
                        .header("Authorization", bearer(writer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-01-05",
                                "note", "月度结账"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventNote").value("月度结账"));

        mockMvc.perform(post("/api/v1/servers/US400CND/calendar/sync")
                        .header("Authorization", bearer(writer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/servers/US400CND/calendar?from=2026-01-05&to=2026-01-05")
                        .header("Authorization", bearer(writer)))
                .andExpect(jsonPath("$.data[0].eventNote").value("月度结账"));

        String reader = userLogin("USER1", "user-pass");
        mockMvc.perform(post("/api/v1/servers/US400CND/calendar/sync")
                        .header("Authorization", bearer(reader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }

    private String userLogin(String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", user,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
