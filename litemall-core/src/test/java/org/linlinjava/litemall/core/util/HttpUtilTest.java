package org.linlinjava.litemall.core.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 出站 HTTP 调用超时契约：上游接受连接但迟迟不响应时，必须在有界时间内返回；
 * 上游正常响应时完整读取响应体。
 */
public class HttpUtilTest {

    private ServerSocket serverSocket;
    private ExecutorService executor;

    @BeforeEach
    public void setUp() throws Exception {
        serverSocket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        executor = Executors.newSingleThreadExecutor();
    }

    @AfterEach
    public void tearDown() throws Exception {
        if (serverSocket != null) {
            serverSocket.close();
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private String url() {
        return "http://127.0.0.1:" + serverSocket.getLocalPort() + "/express/query";
    }

    @Test
    public void readTimeoutReturnsWithinBound() throws Exception {
        Future<?> acceptTask = executor.submit(() -> {
            try (Socket socket = serverSocket.accept()) {
                // 接受连接后保持沉默，迫使客户端等待读取超时
                Thread.sleep(10000);
            } catch (Exception ignored) {
                // 清理阶段连接或线程被关闭属预期
            }
        });
        // 留出 accept 完成的窗口，确保测到的是读超时而非连接超时
        Thread.sleep(100);

        long start = System.currentTimeMillis();
        String result = HttpUtil.sendPost(url(), Collections.singletonMap("param", "{}"), 1000, 300);
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(result.isEmpty(), "读超时应按调用失败处理并返回空串");
        assertTrue(elapsed < 3000, "读超时必须在有界时间内返回，实际耗时 " + elapsed + "ms");
        acceptTask.cancel(true);
    }

    @Test
    public void returnsResponseBodyOnSuccess() throws Exception {
        executor.submit(() -> {
            try (Socket socket = serverSocket.accept()) {
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null && !line.isEmpty()) {
                    // 读到请求头结束即可响应，请求体不参与断言
                }
                byte[] body = "{\"result\":true}".getBytes(StandardCharsets.UTF_8);
                OutputStream out = socket.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                        + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(body);
                out.flush();
            } catch (Exception ignored) {
            }
        });

        String result = HttpUtil.sendPost(url(), Collections.singletonMap("param", "{}"), 1000, 2000);

        assertEquals("{\"result\":true}", result);
    }
}
