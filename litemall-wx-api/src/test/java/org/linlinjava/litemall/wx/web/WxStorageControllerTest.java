package org.linlinjava.litemall.wx.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.storage.StorageService;
import org.linlinjava.litemall.db.domain.LitemallStorage;
import org.linlinjava.litemall.db.service.LitemallStorageService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 小程序端对象存储上传/访问单元测试：
 * 任意文件可上传且 MIME 由扩展名映射；高风险类型拒绝；仅媒体文件内联响应，其余强制附件下载。
 */
public class WxStorageControllerTest {

    private static class StubStorageService extends StorageService {
        String contentType;
        String fileName;

        @Override
        public LitemallStorage store(InputStream inputStream, long contentLength, String contentType, String fileName) {
            this.contentType = contentType;
            this.fileName = fileName;
            LitemallStorage storage = new LitemallStorage();
            storage.setName(fileName);
            storage.setType(contentType);
            storage.setKey("test-key");
            return storage;
        }

        @Override
        public Resource loadAsResource(String keyName) {
            return new ByteArrayResource(new byte[]{1, 2, 3});
        }
    }

    private static class StubLitemallStorageService extends LitemallStorageService {
        LitemallStorage storage;

        @Override
        public LitemallStorage findByKey(String key) {
            return storage;
        }
    }

    private WxStorageController controller;
    private StubStorageService storageService;
    private StubLitemallStorageService litemallStorageService;

    @BeforeEach
    public void setUp() {
        controller = new WxStorageController();
        storageService = new StubStorageService();
        litemallStorageService = new StubLitemallStorageService();
        ReflectionTestUtils.setField(controller, "storageService", storageService);
        ReflectionTestUtils.setField(controller, "litemallStorageService", litemallStorageService);
    }

    @SuppressWarnings("unchecked")
    private static int errno(Object response) {
        return (Integer) ((Map<String, Object>) response).get("errno");
    }

    private LitemallStorage storage(String key, String name, String type) {
        LitemallStorage storage = new LitemallStorage();
        storage.setKey(key);
        storage.setName(name);
        storage.setType(type);
        return storage;
    }

    @Test
    public void uploadSupportsDocumentsAndUnknownFiles() throws Exception {
        Object response = controller.upload(
                new MockMultipartFile("file", "manual.docx", "text/html", new byte[]{1}));
        assertEquals(0, errno(response));
        assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                storageService.contentType);

        response = controller.upload(
                new MockMultipartFile("file", "data.bin", "application/octet-stream", new byte[]{1}));
        assertEquals(0, errno(response));
        assertEquals("application/octet-stream", storageService.contentType);
    }

    @Test
    public void uploadRejectsDangerousFile() throws Exception {
        Object response = controller.upload(
                new MockMultipartFile("file", "evil.svg", "image/svg+xml", new byte[]{1}));
        assertEquals(402, errno(response));
        assertNull(storageService.contentType);
    }

    @Test
    public void fetchServesImagesInlineWithDerivedMediaType() {
        // 即使数据库中的 type 被篡改为 text/html，仍按 key 扩展名推导为 image/png 且内联展示
        litemallStorageService.storage = storage("abc.png", "a.png", "text/html");

        ResponseEntity<Resource> response = controller.fetch("abc.png");

        assertEquals("image/png", response.getHeaders().getContentType().toString());
        assertNull(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
    }

    @Test
    public void fetchForcesAttachmentForNonMediaAndTamperedKey() {
        litemallStorageService.storage = storage("doc.pdf", "doc.pdf", "text/html");
        ResponseEntity<Resource> pdfResponse = controller.fetch("doc.pdf");
        assertEquals("application/pdf", pdfResponse.getHeaders().getContentType().toString());
        String disposition = pdfResponse.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertNotNull(disposition);
        assertEquals(true, disposition.startsWith("attachment"));

        litemallStorageService.storage = storage("legacy.html", "legacy.html", "text/html");
        ResponseEntity<Resource> legacyResponse = controller.fetch("legacy.html");
        assertEquals("application/octet-stream", legacyResponse.getHeaders().getContentType().toString());
        assertNotNull(legacyResponse.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
    }

    @Test
    public void downloadAlwaysUsesAttachment() {
        litemallStorageService.storage = storage("pic.png", "商品图.png", "image/png");

        ResponseEntity<Resource> response = controller.download("pic.png");

        assertEquals("image/png", response.getHeaders().getContentType().toString());
        String disposition = response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertNotNull(disposition);
        assertEquals(true, disposition.startsWith("attachment"));
    }
}
