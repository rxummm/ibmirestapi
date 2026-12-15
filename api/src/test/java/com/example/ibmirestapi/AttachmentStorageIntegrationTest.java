package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Attachment round trip with {@code app.attachments.storage=local}: the bytes
 * go to the filesystem instead of the ORDER_ATTACHMENT BLOB.
 */
@SpringBootTest(properties = {
        "app.attachments.storage=local",
        "app.attachments.local-dir=target/test-attachments"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AttachmentStorageIntegrationTest {

    private static final Path STORAGE = Paths.get("target/test-attachments");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterAll
    static void cleanUp() throws IOException {
        deleteRecursively(STORAGE);
    }

    @Test
    void uploadDownloadDeleteRoundTripUsesLocalStorage() throws Exception {
        deleteRecursively(STORAGE);
        String token = login("ADMIN", "123");
        byte[] bytes = "local attachment".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "roundtrip.txt", "text/plain", bytes);

        MvcResult uploaded = mockMvc.perform(
                        multipart("/api/v1/servers/US400CND/orders/1002/attachments")
                                .file(file)
                                .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.filename").value("roundtrip.txt"))
                .andExpect(jsonPath("$.data.content").doesNotExist())
                .andReturn();
        String attachmentId = objectMapper.readTree(uploaded.getResponse().getContentAsString())
                .get("data").get("id").asText();

        try (Stream<Path> files = Files.list(STORAGE)) {
            assertThat(files.count()).isEqualTo(1);
        }

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1002/attachments/" + attachmentId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(bytes))
                .andExpect(header().string("Content-Type", containsString("text/plain")))
                .andExpect(header().string("Content-Disposition", containsString("roundtrip.txt")));

        mockMvc.perform(delete("/api/v1/servers/US400CND/orders/1002/attachments/" + attachmentId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(1));

        try (Stream<Path> files = Files.list(STORAGE)) {
            assertThat(files.count()).isZero();
        }

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1002/attachments/" + attachmentId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
    }

    private static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            for (Path entry : paths) {
                Files.deleteIfExists(entry);
            }
        }
    }

    private String login(String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", user, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
