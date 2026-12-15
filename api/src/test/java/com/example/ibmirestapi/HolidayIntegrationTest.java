package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HolidayIntegrationTest {

    private static final int TEST_YEAR = 2031;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        controlJdbcTemplate.update("DELETE FROM HOLIDAY WHERE YEAR(HOL_DATE) = ?", TEST_YEAR);
    }

    @Test
    void seededHolidaysCanBeListedByYear() throws Exception {
        String user = userLogin("USER1", "user-pass");

        mockMvc.perform(get("/api/v1/calendar/holidays?year=2026")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(39)))
                .andExpect(jsonPath("$.data[0].date").value("2026-01-01"))
                .andExpect(jsonPath("$.data[0].nameZh").value("元旦"))
                .andExpect(jsonPath("$.data[0].dayType").value("H"));
    }

    @Test
    void holidaysRequireLogin() throws Exception {
        mockMvc.perform(get("/api/v1/calendar/holidays?year=2026"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanCreateUpdateAndDeleteHolidays() throws Exception {
        String admin = adminLogin();

        mockMvc.perform(post("/api/v1/admin/calendar/holidays")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2031-01-01",
                                "nameZh", "测试节假日",
                                "nameEn", "Test holiday",
                                "dayType", "H"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.date").value("2031-01-01"))
                .andExpect(jsonPath("$.data.nameZh").value("测试节假日"));

        mockMvc.perform(get("/api/v1/admin/calendar/holidays?year=2031")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        // Posting the same date updates instead of duplicating it.
        mockMvc.perform(post("/api/v1/admin/calendar/holidays")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2031-01-01",
                                "nameZh", "更新后的名称",
                                "dayType", "W"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nameZh").value("更新后的名称"))
                .andExpect(jsonPath("$.data.dayType").value("W"));

        mockMvc.perform(delete("/api/v1/admin/calendar/holidays/2031-01-01")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/calendar/holidays?year=2031")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void adminCanDeleteHolidayWithDateQueryParameter() throws Exception {
        String admin = adminLogin();

        mockMvc.perform(post("/api/v1/admin/calendar/holidays")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2031-02-02",
                                "nameZh", "测试",
                                "dayType", "H"))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/admin/calendar/holidays?date=2031-02-02")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void adminEndpointsRejectUserTokenAndInvalidDayType() throws Exception {
        String user = userLogin("USER1", "user-pass");

        mockMvc.perform(get("/api/v1/admin/calendar/holidays?year=2026")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());

        String admin = adminLogin();
        mockMvc.perform(post("/api/v1/admin/calendar/holidays")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2031-03-03",
                                "dayType", "X"))))
                .andExpect(status().isBadRequest());
    }

    private String adminLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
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
