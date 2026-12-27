package com.cbsm.skuassigner;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:sku_test;DB_CLOSE_DELAY=-1",
        "skuassigner.storage-root=./target/test-storage"
})
class SkuAssignerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SkuAssignerService service;

    @BeforeEach
    void cleanTestDir() throws Exception {
        Path dir = service.getCatalogRoot().resolve("MS/MS91");
        if (Files.exists(dir)) {
            try (var w = Files.walk(dir)) {
                w.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
            }
        }
    }

    private byte[] pngBytes() throws Exception {
        BufferedImage img = new BufferedImage(12, 12, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }

    private String loginAndGetToken() throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Admin@123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andReturn();
        return objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }

    @Test
    void quickAssignSimpleRenameDetectExplorerAndImageProcessWork() throws Exception {
        // Verify protected endpoint rejects unauthenticated requests
        mockMvc.perform(get("/api/sku-studio/explorer"))
                .andExpect(status().is4xxClientError());

        String token = loginAndGetToken();
        String authHeader = "Bearer " + token;

        byte[] png = pngBytes();
        MockMultipartFile f1 = new MockMultipartFile("files", "Gemini_001.png", "image/png", png);
        MockMultipartFile f2 = new MockMultipartFile("files", "Gemini_002.png", "image/png", png);

        // 1. Quick Assign preserves original .png extension
        MvcResult res = mockMvc.perform(multipart("/api/sku-studio/preview/quick-assign")
                        .file(f1).file(f2)
                        .header("Authorization", authHeader)
                        .param("mainCategory", "MS")
                        .param("folderNumber", "MS91")
                        .param("productId", "MS101")
                        .param("colourCode", "BRWN")
                        .param("startView", "1")
                        .param("includeOg", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].newFilename").value("MS101_V1_BRWN.png"))
                .andExpect(jsonPath("$.data.items[1].newFilename").value("MS101_OG_BRWN.png"))
                .andReturn();

        long batchId = objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("batch").path("id").asLong();

        mockMvc.perform(post("/api/sku-studio/execute/" + batchId)
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batch.status").value("EXECUTED"));

        assertTrue(Files.exists(service.getCatalogRoot().resolve("MS/MS91/MS101_V1_BRWN.png")));

        // Verify ZIP download works
        MvcResult zipRes = mockMvc.perform(get("/api/sku-studio/batches/" + batchId + "/download")
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=sku_batch_" + batchId + ".zip"))
                .andReturn();
        assertTrue(zipRes.getResponse().getContentAsByteArray().length > 0);

        // 2. Auto-detect & Explorer
        mockMvc.perform(get("/api/sku-studio/folders/detect?category=MS")
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedNextProductId").value("MS102"));

        mockMvc.perform(get("/api/sku-studio/explorer?path=MS/MS91")
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files.length()").value(2));

        // 3. Separate Image Processing (stamp SKU + convert MS101_V1_BRWN.png -> jpg)
        mockMvc.perform(post("/api/sku-studio/images/stamp-sku")
                        .header("Authorization", authHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paths\":[\"MS/MS91/MS101_V1_BRWN.png\"],\"position\":\"BOTTOM_RIGHT\",\"baseSkuOnly\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].stampedText").value("MS101_V1_BRWN"));

        mockMvc.perform(post("/api/sku-studio/images/process")
                        .header("Authorization", authHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paths\":[\"MS/MS91/MS101_V1_BRWN.png\"],\"targetFormat\":\"jpg\",\"quality\":0.85,\"maxWidth\":1600}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].outputFile").value("MS/MS91/MS101_V1_BRWN.jpg"));

        // 4. Simple Rename (no SKU)
        MvcResult sr = mockMvc.perform(post("/api/sku-studio/preview/simple-rename")
                        .header("Authorization", authHeader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceFolder\":\"MS/MS91\",\"prefix\":\"PRE_\",\"addSequence\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batch.operationType").value("SIMPLE_RENAME"))
                .andReturn();

        long srId = objectMapper.readTree(sr.getResponse().getContentAsString())
                .path("data").path("batch").path("id").asLong();

        mockMvc.perform(post("/api/sku-studio/execute/" + srId)
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batch.status").value("EXECUTED"));

        mockMvc.perform(post("/api/sku-studio/undo/" + srId)
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batch.status").value("UNDONE"));
    }
}
