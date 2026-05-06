package com.storage;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.*;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "storage.root-path=/tmp/file-storage-test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FileStorageTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeAll
    static void cleanTestDir() throws Exception {
        Path root = Path.of("/tmp/file-storage-test");
        if (Files.exists(root)) {
            try (var walk = Files.walk(root)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try { Files.delete(p); } catch (Exception ignored) {}
                });
            }
        }
        Files.createDirectories(root);
    }

    @Test
    @Order(1)
    void uploadNewFile_returns201() throws Exception {
        mockMvc.perform(put("/docs/hello.txt")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("Hello, World!"))
                .andExpect(status().isCreated());
    }

    @Test
    @Order(2)
    void overwriteExistingFile_returns204() throws Exception {
        mockMvc.perform(put("/docs/hello.txt")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("Updated content"))
                .andExpect(status().isNoContent());
    }

    @Test
    @Order(3)
    void uploadNestedFile_createsParentDirectories() throws Exception {
        mockMvc.perform(put("/docs/sub/deep/file.txt")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("Deep file"))
                .andExpect(status().isCreated());
    }

    @Test
    @Order(4)
    void downloadFile_returnsContent() throws Exception {
        MvcResult result = mockMvc.perform(get("/docs/hello.txt"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("hello.txt")))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEqualTo("Updated content");
    }

    @Test
    @Order(5)
    void downloadMissingFile_returns404() throws Exception {
        mockMvc.perform(get("/docs/nonexistent.txt"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(6)
    void listDirectory_returnsJsonListing() throws Exception {
        MvcResult result = mockMvc.perform(get("/docs/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("totalEntries").asInt()).isGreaterThanOrEqualTo(2);

        JsonNode entries = body.get("entries");
        boolean hasHello = false;
        for (JsonNode entry : entries) {
            if ("hello.txt".equals(entry.get("name").asText())) {
                hasHello = true;
                assertThat(entry.get("type").asText()).isEqualTo("FILE");
                assertThat(entry.get("sizeBytes").asLong()).isGreaterThan(0);
            }
        }
        assertThat(hasHello).isTrue();
    }

    @Test
    @Order(7)
    void headFile_returnsMetadataHeaders() throws Exception {
        mockMvc.perform(head("/docs/hello.txt"))
                .andExpect(status().isOk())
                .andExpect(header().exists("Content-Length"))
                .andExpect(header().exists("Last-Modified"))
                .andExpect(header().string("X-File-Type", "FILE"));
    }

    @Test
    @Order(8)
    void headMissingFile_returns404() throws Exception {
        mockMvc.perform(head("/docs/missing.txt"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(9)
    void copyFile_returns201() throws Exception {
        mockMvc.perform(put("/docs/hello-copy.txt")
                        .header("X-Copy-From", "/docs/hello.txt"))
                .andExpect(status().isCreated());
    }

    @Test
    @Order(10)
    void copyFile_destinationHasSameContent() throws Exception {
        MvcResult result = mockMvc.perform(get("/docs/hello-copy.txt"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).isEqualTo("Updated content");
    }

    @Test
    @Order(11)
    void copyFromMissingSource_returns404() throws Exception {
        mockMvc.perform(put("/docs/nowhere.txt")
                        .header("X-Copy-From", "/does/not/exist.txt"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(12)
    void deleteFile_returns204() throws Exception {
        mockMvc.perform(delete("/docs/hello-copy.txt"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/docs/hello-copy.txt"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(13)
    void deleteDirectory_removesTreeRecursively() throws Exception {
        mockMvc.perform(put("/to-delete/a/b.txt")
                        .content("bye").contentType(MediaType.TEXT_PLAIN))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/to-delete"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/to-delete/"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(14)
    void deleteMissingResource_returns404() throws Exception {
        mockMvc.perform(delete("/does/not/exist.txt"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(15)
    void pathTraversalAttempt_returns400() throws Exception {
        mockMvc.perform(get("/../../etc/passwd"))
                .andExpect(status().isBadRequest());
    }
}