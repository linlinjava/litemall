package org.linlinjava.litemall.admin.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.storage.StorageService;
import org.linlinjava.litemall.db.domain.LitemallStorage;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 管理端对象存储上传单元测试：
 * 任意文件类型可上传、MIME 按扩展名映射不信任客户端类型、高风险扩展名拒绝、超出大小限制拒绝。
 */
public class AdminStorageControllerTest {

    private static class StubStorageService extends StorageService {
        String contentType;
        String fileName;
        long contentLength;

        @Override
        public LitemallStorage store(InputStream inputStream, long contentLength, String contentType, String fileName) {
            this.contentType = contentType;
            this.fileName = fileName;
            this.contentLength = contentLength;
            LitemallStorage storage = new LitemallStorage();
            storage.setName(fileName);
            storage.setType(contentType);
            storage.setSize((int) contentLength);
            storage.setKey("test-key");
            return storage;
        }
    }

    private AdminStorageController controller;
    private StubStorageService storageService;

    @BeforeEach
    public void setUp() {
        controller = new AdminStorageController();
        storageService = new StubStorageService();
        ReflectionTestUtils.setField(controller, "storageService", storageService);
    }

    @SuppressWarnings("unchecked")
    private static int errno(Object response) {
        return (Integer) ((Map<String, Object>) response).get("errno");
    }

    @Test
    public void documentUploadUsesServerMappedMimeType() throws Exception {
        // 客户端伪造 Content-Type 为 text/html，服务端应按扩展名映射为 application/pdf
        MockMultipartFile file = new MockMultipartFile("file", "report.pdf", "text/html", new byte[]{1, 2, 3});

        Object response = controller.create(file);

        assertEquals(0, errno(response));
        assertEquals("application/pdf", storageService.contentType);
        assertEquals("report.pdf", storageService.fileName);
    }

    @Test
    public void unknownExtensionIsStoredAsOctetStream() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "package.xyz", "application/octet-stream", new byte[]{1});

        Object response = controller.create(file);

        assertEquals(0, errno(response));
        assertEquals("application/octet-stream", storageService.contentType);
    }

    @Test
    public void dangerousExtensionIsRejected() throws Exception {
        Object response = controller.create(
                new MockMultipartFile("file", "xss.html", "image/png", new byte[]{1}));
        assertEquals(402, errno(response));
        assertNull(storageService.contentType);

        response = controller.create(
                new MockMultipartFile("file", "icon.svg", "image/svg+xml", new byte[]{1}));
        assertEquals(402, errno(response));
        assertNull(storageService.contentType);
    }

    @Test
    public void oversizedFileIsRejected() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "big.pdf", "application/pdf", new byte[]{1}) {
            @Override
            public long getSize() {
                return 21L * 1024 * 1024;
            }
        };

        Object response = controller.create(file);

        assertEquals(402, errno(response));
        assertNull(storageService.contentType);
    }
}
