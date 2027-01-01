package org.linlinjava.litemall.core.qcode;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商品分享图加载器 SSRF 防护回归测试（issue #513）。
 */
public class SafeImageLoaderTest {

    private static byte[] pngBytes() throws IOException {
        BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    public void allowsFileOnlyInsideStorageRoot() throws IOException {
        Path root = Files.createTempDirectory("safe-image-root-");
        Path allowed = root.resolve("goods.png");
        Files.write(allowed, pngBytes());
        SafeImageLoader loader = new SafeImageLoader("http://localhost:8080/wx/storage/fetch/", root.toString());

        assertNotNull(loader.load(allowed.toUri().toString()));
        assertThrows(IOException.class, () -> loader.load("file:///etc/passwd"));
        assertThrows(IOException.class, () -> loader.load("file:///C:/Windows/win.ini"));
    }

    @Test
    public void blocksUnsafeSchemesAndTraversal() throws IOException {
        SafeImageLoader loader = new SafeImageLoader("http://localhost:8080/wx/storage/fetch/", "");

        assertThrows(IOException.class, () -> loader.load("gopher://127.0.0.1:6379/_INFO"));
        assertThrows(IOException.class, () -> loader.load("jar:file:///etc/passwd!/"));
        assertThrows(IOException.class, () -> loader.load("http://169.254.169.254/latest/meta-data/"));
        assertThrows(IOException.class, () -> loader.load("http://[::1]/"));
        assertThrows(IOException.class, () -> loader.load("http://user:pass@example.com/a.png"));
        assertThrows(IOException.class, () -> loader.load("http://localhost:8080/wx/storage/fetch/../admin/auth/info"));
        assertThrows(IOException.class, () -> loader.load("http://localhost:8080/wx/storage/fetch/%2e%2e/admin"));
    }

    @Test
    public void trustedOriginRequiresExactSchemeHostAndPort() throws Exception {
        SafeImageLoader loader = new SafeImageLoader("https://cdn.example.com", "");
        assertTrue(loader.isTrustedStorageUrl(new URL("https://cdn.example.com/goods.png")));
        assertFalse(loader.isTrustedStorageUrl(new URL("https://cdn.example.com.evil.com/goods.png")));
        assertFalse(loader.isTrustedStorageUrl(new URL("http://cdn.example.com/goods.png")));
        assertFalse(loader.isTrustedStorageUrl(new URL("https://cdn.example.com:8443/goods.png")));
    }

    @Test
    public void allowsOnlyTrustedOriginOnLoopback() throws IOException {
        byte[] png = pngBytes();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/wx/storage/fetch/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, png.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(png);
            }
        });
        server.createContext("/admin/", exchange -> {
            byte[] body = "<html><script>alert(1)</script></html>".getBytes("UTF-8");
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            SafeImageLoader loader = new SafeImageLoader(base + "/wx/storage/fetch/", "");

            assertNotNull(loader.load(base + "/wx/storage/fetch/ok.png"));
            assertThrows(IOException.class, () -> loader.load(base + "/admin/auth/info"));
        } finally {
            server.stop(0);
        }
    }
}
