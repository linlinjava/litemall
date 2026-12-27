package org.linlinjava.litemall.core;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.storage.LocalStorage;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.StreamUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地对象存储：写入、读取、URL 生成与删除的完整闭环。
 * 存储目录指向 target 下的测试专用路径，避免污染工作目录。
 */
@H2SpringBootTest
@TestPropertySource(properties = {
        "litemall.storage.local.storagePath=target/test-storage",
        "litemall.storage.local.address=http://localhost:8080/wx/storage/fetch/"
})
public class LocalStorageTest {

    @Autowired
    private LocalStorage localStorage;

    @Test
    public void storeLoadUrlAndDelete() throws IOException {
        byte[] data;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("litemall.png")) {
            assertNotNull(in, "测试图片资源应存在");
            data = StreamUtils.copyToByteArray(in);
        }

        localStorage.store(new ByteArrayInputStream(data), data.length, "image/png", "litemall-test.png");

        Resource resource = localStorage.loadAsResource("litemall-test.png");
        assertNotNull(resource, "写入后应能读取");
        assertEquals(data.length, resource.contentLength(), "读取内容长度应与写入一致");
        assertEquals("http://localhost:8080/wx/storage/fetch/litemall-test.png",
                localStorage.generateUrl("litemall-test.png"));

        localStorage.delete("litemall-test.png");
        assertNull(localStorage.loadAsResource("litemall-test.png"), "删除后不应再读取到");
    }

    /**
     * 路径穿越防护：构造 ../ 穿越键与根目录外绝对路径，
     * 均不得读取、写入或删除存储根目录之外的文件。
     */
    @Test
    public void pathTraversalKeysAreRejected() throws IOException {
        // 在存储根目录（target/test-storage）之外放置哨兵文件
        Path victim = Paths.get("target", "test-storage-victim.txt").toAbsolutePath().normalize();
        Files.createDirectories(victim.getParent());
        Files.write(victim, "sentinel".getBytes(StandardCharsets.UTF_8));
        try {
            String traversalKey = "../" + victim.getFileName();

            assertNull(localStorage.loadAsResource(traversalKey), "穿越键不应读取到根目录外文件");
            assertNull(localStorage.loadAsResource("a/../../" + victim.getFileName()),
                    "多级穿越键同样应被拒绝");
            assertThrows(IllegalArgumentException.class, () -> localStorage.load(traversalKey),
                    "load 对穿越键应显式拒绝");

            localStorage.delete(traversalKey);
            assertTrue(Files.exists(victim), "穿越键不得删除根目录外文件");

            assertThrows(IllegalArgumentException.class, () -> localStorage.store(
                            new ByteArrayInputStream(new byte[]{1}), 1, "image/png", traversalKey),
                    "穿越键不得向根目录外写入");

            assertNull(localStorage.loadAsResource(victim.toString()),
                    "根目录外绝对路径应被拒绝");
        } finally {
            Files.deleteIfExists(victim);
        }
    }
}