package org.linlinjava.litemall.core.storage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 对象存储文件类型策略单元测试：
 * 支持常见文档/压缩包/音视频及任意普通文件（默认二进制流），拒绝 SVG/HTML/脚本/可执行文件等高风险类型。
 */
public class StorageFileTypesTest {

    @Test
    public void imagesAndVideosUseDedicatedLimits() {
        StorageFileTypes.FileType png = StorageFileTypes.detect("a.PNG");
        assertNotNull(png);
        assertEquals("image/png", png.getContentType());
        assertEquals(StorageFileTypes.MAX_IMAGE_SIZE, png.getMaxSize());
        assertTrue(png.isImage());

        StorageFileTypes.FileType mp4 = StorageFileTypes.detect("clip.mp4");
        assertNotNull(mp4);
        assertEquals("video/mp4", mp4.getContentType());
        assertEquals(StorageFileTypes.MAX_VIDEO_SIZE, mp4.getMaxSize());
        assertFalse(mp4.isImage());
    }

    @Test
    public void commonDocumentsAndArchivesAreSupported() {
        assertEquals("application/pdf", StorageFileTypes.detect("report.pdf").getContentType());
        assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                StorageFileTypes.detect("contract.docx").getContentType());
        assertEquals("application/zip", StorageFileTypes.detect("data.zip").getContentType());
        assertEquals("audio/mpeg", StorageFileTypes.detect("song.mp3").getContentType());
        assertEquals("text/plain", StorageFileTypes.detect("note.txt").getContentType());
        assertEquals(StorageFileTypes.MAX_FILE_SIZE, StorageFileTypes.detect("report.pdf").getMaxSize());
    }

    @Test
    public void arbitraryOrExtensionlessFilesFallbackToOctetStream() {
        StorageFileTypes.FileType unknown = StorageFileTypes.detect("package.xyz");
        assertNotNull(unknown);
        assertEquals(StorageFileTypes.DEFAULT_CONTENT_TYPE, unknown.getContentType());
        assertEquals(StorageFileTypes.MAX_FILE_SIZE, unknown.getMaxSize());

        StorageFileTypes.FileType noExt = StorageFileTypes.detect("README");
        assertNotNull(noExt);
        assertNull(noExt.getExtension());
        assertEquals(StorageFileTypes.DEFAULT_CONTENT_TYPE, noExt.getContentType());
    }

    @Test
    public void activeContentAndExecutableTypesAreRejected() {
        assertNull(StorageFileTypes.detect("xss.html"));
        assertNull(StorageFileTypes.detect("xss.HTM"));
        assertNull(StorageFileTypes.detect("icon.svg"));
        assertNull(StorageFileTypes.detect("script.js"));
        assertNull(StorageFileTypes.detect("shell.jsp"));
        assertNull(StorageFileTypes.detect("shell.php"));
        assertNull(StorageFileTypes.detect("payload.exe"));
        assertNull(StorageFileTypes.detect("payload.jar"));
    }

    @Test
    public void safeContentTypeIsDerivedFromKeyExtension() {
        assertEquals("image/png", StorageFileTypes.safeContentType("abc123.png"));
        assertEquals("application/pdf", StorageFileTypes.safeContentType("abc123.pdf"));
        // 伪造或未知扩展名统一回退为二进制流
        assertEquals(StorageFileTypes.DEFAULT_CONTENT_TYPE, StorageFileTypes.safeContentType("abc123.html"));
        assertEquals(StorageFileTypes.DEFAULT_CONTENT_TYPE, StorageFileTypes.safeContentType("abc123"));
        assertEquals(StorageFileTypes.DEFAULT_CONTENT_TYPE, StorageFileTypes.safeContentType("abc123.xyz"));
    }

    @Test
    public void mappedMimeTypesFitStorageTypeColumn() {
        // litemall_storage.type 为 varchar(127)，所有映射出的 MIME 长度必须可存入
        String[] samples = {"a.pdf", "a.docx", "a.xlsx", "a.pptx", "a.mp4", "a.mp3", "a.zip", "a.xyz"};
        for (String sample : samples) {
            StorageFileTypes.FileType fileType = StorageFileTypes.detect(sample);
            assertNotNull(fileType);
            assertTrue(fileType.getContentType().length() <= 127, sample + " MIME too long");
        }
    }

    @Test
    public void onlyMediaTypesAreInlineSafe() {
        assertTrue(StorageFileTypes.isInlineSafe("image/png"));
        assertTrue(StorageFileTypes.isInlineSafe("video/mp4"));
        assertTrue(StorageFileTypes.isInlineSafe("audio/mpeg"));
        assertFalse(StorageFileTypes.isInlineSafe("application/pdf"));
        assertFalse(StorageFileTypes.isInlineSafe("text/html"));
        assertFalse(StorageFileTypes.isInlineSafe(StorageFileTypes.DEFAULT_CONTENT_TYPE));
        assertFalse(StorageFileTypes.isInlineSafe(null));
    }
}
