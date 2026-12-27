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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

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
}