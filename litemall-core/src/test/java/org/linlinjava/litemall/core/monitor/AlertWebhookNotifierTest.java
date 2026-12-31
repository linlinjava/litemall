package org.linlinjava.litemall.core.monitor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 告警 Webhook 推送测试：用 JDK 自带 HttpServer 充当接收端，覆盖
 * text 消息体与 JSON 转义、未配置静默跳过、失败吞掉不抛、钉钉加签参数、超长截断、
 * 异步不阻塞调用线程、HTTP 200 里的业务码判定与关闭后的行为。
 */
public class AlertWebhookNotifierTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long AWAIT_TIMEOUT_MILLIS = 5000L;

    private HttpServer server;
    private final List<Capture> captures = new ArrayList<Capture>();
    private String sendUrl;
    private String failUrl;
    private String slowUrl;
    private String rejectUrl;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/robot/send", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                capture(exchange);
                respond(exchange, 200, "{\"errcode\":0,\"errmsg\":\"ok\"}");
            }
        });
        server.createContext("/robot/fail", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                capture(exchange);
                respond(exchange, 500, "{\"errcode\":500,\"errmsg\":\"internal error\"}");
            }
        });
        server.createContext("/robot/slow", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                capture(exchange);
                sleepQuietly(800L);
                respond(exchange, 200, "{\"errcode\":0,\"errmsg\":\"ok\"}");
            }
        });
        server.createContext("/robot/reject", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                capture(exchange);
                respond(exchange, 200, "{\"errcode\":310000,\"errmsg\":\"sign not match\"}");
            }
        });
        server.start();
        int port = server.getAddress().getPort();
        sendUrl = "http://127.0.0.1:" + port + "/robot/send";
        failUrl = "http://127.0.0.1:" + port + "/robot/fail";
        slowUrl = "http://127.0.0.1:" + port + "/robot/slow";
        rejectUrl = "http://127.0.0.1:" + port + "/robot/reject";
    }

    @AfterEach
    public void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    public void postsTextMessageWithJsonEscapedContent() throws Exception {
        String content = "JVM 堆内存 \"告警\"\n第二行\t\\尾部\u0001控制符";
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(sendUrl, "");

        notifier.send(content);
        notifier.shutdown();

        awaitCaptures(1);
        Capture capture = captures.get(0);
        assertEquals("POST", capture.method);
        assertNotNull(capture.contentType);
        assertTrue(capture.contentType.contains("application/json"), capture.contentType);

        // 接收端拿到的 body 必须是合法 JSON，且转义前后内容一致
        JsonNode root = MAPPER.readTree(capture.body);
        assertEquals("text", root.get("msgtype").asText());
        assertEquals(content, root.get("text").get("content").asText());
        assertTrue(capture.body.contains("\\\"告警\\\""), "引号应被转义");
        assertTrue(capture.body.contains("\\n"), "换行应被转义");
    }

    @Test
    public void blankOrMissingUrlIsDisabledAndSendsNothing() {
        String[] disabled = {null, "", "   ", "\t\n"};
        for (String url : disabled) {
            AlertWebhookNotifier notifier = new AlertWebhookNotifier(url, "ignored-secret");
            assertDoesNotThrow(() -> notifier.send("不应发送"));
            assertDoesNotThrow(() -> notifier.sendAppeared("rule", "critical", "消息"));
            assertDoesNotThrow(() -> notifier.sendRecovered("rule", "critical", "消息"));
        }
        assertTrue(captures.isEmpty(), "未配置 webhook-url 时不得发起任何请求");
    }

    @Test
    public void non2xxAndUnreachableDoNotThrowAndWorkerKeepsRunning() throws Exception {
        AlertWebhookNotifier failing = new AlertWebhookNotifier(failUrl, "");
        assertDoesNotThrow(() -> failing.send("失败响应不应抛出"));
        awaitCaptures(1);
        // 上一条已经失败，后续消息仍应被同一发送线程处理
        assertDoesNotThrow(() -> failing.send("失败后的下一条仍应发送"));
        awaitCaptures(2);

        int closedPort = unusedPort();
        AlertWebhookNotifier unreachable = new AlertWebhookNotifier(
                "http://127.0.0.1:" + closedPort + "/robot/send", "");
        assertDoesNotThrow(() -> unreachable.send("端口不可达不应抛出"));
        unreachable.shutdown();

        AlertWebhookNotifier malformed = new AlertWebhookNotifier("not-a-valid-url", "");
        assertDoesNotThrow(() -> malformed.send("非法 URL 不应抛出"));
        malformed.shutdown();
    }

    @Test
    public void sendReturnsImmediatelyWhileEndpointIsSlow() {
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(slowUrl, "");
        long started = System.nanoTime();
        notifier.send("慢端点不应阻塞调用线程");
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertTrue(elapsedMillis < 500,
                "推送应异步执行，send 立即返回；实际阻塞 " + elapsedMillis + " ms");
        notifier.shutdown();
        awaitCaptures(1);
    }

    @Test
    public void businessErrorCodeIsDetectedInHttp200Response() throws Exception {
        AlertWebhookNotifier rejecting = new AlertWebhookNotifier(rejectUrl, "");
        assertDoesNotThrow(() -> rejecting.send("业务码失败不应抛出"));
        awaitCaptures(1);

        // 钉钉/企业微信业务失败：HTTP 200 + errcode/code 非 0
        assertFalse(AlertWebhookNotifier.isBusinessSuccess("{\"errcode\":310000,\"errmsg\":\"sign not match\"}"));
        assertFalse(AlertWebhookNotifier.isBusinessSuccess("{\"code\":40001,\"msg\":\"invalid token\"}"));
        assertFalse(AlertWebhookNotifier.isBusinessSuccess("{\"errcode\":\"310000\"}"));
        // 业务成功
        assertTrue(AlertWebhookNotifier.isBusinessSuccess("{\"errcode\":0,\"errmsg\":\"ok\"}"));
        assertTrue(AlertWebhookNotifier.isBusinessSuccess("{\"code\":0}"));
        assertTrue(AlertWebhookNotifier.isBusinessSuccess("{\"errcode\":\"0\"}"));
        // 无业务码可判定时以 HTTP 状态为准
        assertTrue(AlertWebhookNotifier.isBusinessSuccess(""));
        assertTrue(AlertWebhookNotifier.isBusinessSuccess(null));
        assertTrue(AlertWebhookNotifier.isBusinessSuccess("<html>ok</html>"));
        assertTrue(AlertWebhookNotifier.isBusinessSuccess("{\"errmsg\":\"ok\"}"));
    }

    @Test
    public void shutdownStopsAcceptingMessagesWithoutThrowing() {
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(sendUrl, "");
        notifier.shutdown();
        assertTrue(notifier.isShutdown());
        assertDoesNotThrow(() -> notifier.send("发送器关闭后不应抛出"));
        assertDoesNotThrow(notifier::shutdown);
        assertTrue(captures.isEmpty());
    }

    @Test
    public void signsRequestWhenSecretConfigured() throws Exception {
        String secret = "SEC0123456789abcdef";
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(sendUrl, secret);

        notifier.send("带签名的消息");
        awaitCaptures(1);
        String rawQuery = captures.get(0).rawQuery;
        assertNotNull(rawQuery, "配置加签密钥后 URL 必须带 timestamp 与 sign 参数");
        Map<String, String> params = parseQuery(rawQuery);
        assertNotNull(params.get("timestamp"));
        assertNotNull(params.get("sign"));
        String timestamp = params.get("timestamp");
        String sign = params.get("sign");
        assertTrue(Long.parseLong(timestamp) > 0L);

        // 独立复算 HmacSHA256(timestamp + "\n" + secret)，确认签名值可被钉钉侧校验
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = mac.doFinal((timestamp + "\n" + secret).getBytes(StandardCharsets.UTF_8));
        assertEquals(Base64.getEncoder().encodeToString(expected), sign);
        assertEquals(32, Base64.getDecoder().decode(sign).length);

        // 未配置 secret（企业微信机器人）：URL 不带加签参数
        AlertWebhookNotifier unsigned = new AlertWebhookNotifier(sendUrl, "");
        unsigned.send("无签名消息");
        awaitCaptures(2);
        assertNull(captures.get(1).rawQuery, "secret 为空时不应追加 timestamp/sign");
    }

    @Test
    public void urlWithExistingQueryUsesAmpersandForSignature() throws Exception {
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(sendUrl + "?debug=1", "secret-xyz");
        notifier.send("已有查询参数的地址");
        awaitCaptures(1);
        String rawQuery = captures.get(0).rawQuery;
        assertNotNull(rawQuery);
        assertTrue(rawQuery.startsWith("debug=1&timestamp="), rawQuery);
        assertTrue(rawQuery.contains("&sign="), rawQuery);
        Map<String, String> params = parseQuery(rawQuery);
        assertEquals("1", params.get("debug"));
        assertTrue(params.containsKey("timestamp"));
        assertTrue(params.containsKey("sign"));
    }

    @Test
    public void truncatesOverlongContent() throws Exception {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            builder.append('a');
        }
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(sendUrl, "");

        notifier.send(builder.toString());
        awaitCaptures(1);
        JsonNode root = MAPPER.readTree(captures.get(0).body);
        String content = root.get("text").get("content").asText();
        assertTrue(content.endsWith("…"), "超长内容应追加省略号");
        String kept = content.substring(0, content.length() - 1);
        assertTrue(kept.length() <= AlertWebhookNotifier.MAX_CONTENT_CHARS,
                "截断后的正文不应超过 " + AlertWebhookNotifier.MAX_CONTENT_CHARS + " 字符");
        assertEquals(AlertWebhookNotifier.MAX_CONTENT_CHARS, kept.length());
        assertFalse(kept.contains("…"));
    }

    @Test
    public void appearedAndRecoveredMessagesUseSpecifiedFormat() throws Exception {
        AlertWebhookNotifier notifier = new AlertWebhookNotifier(sendUrl, "");

        notifier.sendAppeared("heap_high", "critical", "JVM 堆内存使用率 0.96");
        notifier.sendRecovered("heap_high", "critical", "JVM 堆内存使用率 0.60");

        awaitCaptures(2);
        JsonNode appeared = MAPPER.readTree(captures.get(0).body);
        assertEquals("[告警][critical] litemall：JVM 堆内存使用率 0.96（rule=heap_high）",
                appeared.get("text").get("content").asText());
        JsonNode recovered = MAPPER.readTree(captures.get(1).body);
        assertEquals("[恢复][critical] litemall 告警已恢复：JVM 堆内存使用率 0.60（rule=heap_high）",
                recovered.get("text").get("content").asText());
    }

    // ---------- 辅助 ----------

    /** 等待异步推送被接收端捕获到至少 expected 条（最多等 AWAIT_TIMEOUT_MILLIS） */
    private void awaitCaptures(int expected) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(AWAIT_TIMEOUT_MILLIS);
        synchronized (captures) {
            while (captures.size() < expected) {
                long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (remaining <= 0L) {
                    break;
                }
                try {
                    captures.wait(Math.min(50L, remaining));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            assertEquals(expected, captures.size(), "等待异步推送请求超时");
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void capture(HttpExchange exchange) throws IOException {
        Capture capture = new Capture();
        capture.method = exchange.getRequestMethod();
        capture.contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        capture.rawQuery = exchange.getRequestURI().getRawQuery();
        capture.body = readFully(exchange.getRequestBody());
        synchronized (captures) {
            captures.add(capture);
            captures.notifyAll();
        }
    }

    private static void respond(HttpExchange exchange, int status, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        OutputStream out = exchange.getResponseBody();
        try {
            out.write(body);
        } finally {
            out.close();
        }
    }

    private static String readFully(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        int read;
        while ((read = stream.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        stream.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseQuery(String rawQuery) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        for (String pair : rawQuery.split("&")) {
            int index = pair.indexOf('=');
            if (index < 0) {
                params.put(URLDecoder.decode(pair, "UTF-8"), "");
            } else {
                params.put(URLDecoder.decode(pair.substring(0, index), "UTF-8"),
                        URLDecoder.decode(pair.substring(index + 1), "UTF-8"));
            }
        }
        return params;
    }

    private static int unusedPort() throws IOException {
        ServerSocket socket = new ServerSocket(0);
        try {
            return socket.getLocalPort();
        } finally {
            socket.close();
        }
    }

    private static final class Capture {
        private String method;
        private String contentType;
        private String rawQuery;
        private String body;
    }
}
