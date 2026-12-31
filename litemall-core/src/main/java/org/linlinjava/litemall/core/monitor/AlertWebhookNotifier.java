package org.linlinjava.litemall.core.monitor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 告警主动提醒：把告警文案推送到企业微信/钉钉群机器人 Webhook。
 *
 * <p>行为约定：
 * <ul>
 * <li>{@code litemall.monitor.alert.webhook-url} 为空/空白时视为未启用：直接返回，不发请求、不打日志；</li>
 * <li>请求体为双方都兼容的 text 消息 {@code {"msgtype":"text","text":{"content":"..."}}}，
 * content 超过 500 字符时截断并追加 {@code …}（企业微信 text 上限 2048 字节）；</li>
 * <li>{@code webhook-secret} 非空时按钉钉「加签」规则在 URL 追加 timestamp 与 sign 参数
 * （HmacSHA256 + Base64 + URL 编码）；企业微信机器人不需要，留空即可；</li>
 * <li>异步推送：{@link #send(String)} 只把消息放进本类内部的单线程有界队列（容量 100）后立即返回，
 * 不占用调用方线程（尤其不占用 {@code @Scheduled} 调度线程）；队列满或已关闭时丢弃并记 warn；</li>
 * <li>同步 POST，连接/读取超时各 3 秒；2xx 且响应体业务码为 0 视为成功（仅打 debug 日志）。
 * 企业微信与钉钉在签名错误、关键词不匹配、被限流时仍返回 HTTP 200，只在响应体里给
 * {@code errcode}/{@code code} 非 0，因此成功判定必须同时看状态码与业务码；</li>
 * <li>任何失败（网络异常、超时、非 2xx、业务码非 0、签名失败）都在本类内部吞掉，只打一条 warn，
 * 不重试、不向外抛异常；日志与异常信息中不出现完整 webhook-url（含 access_token）与 secret。</li>
 * </ul>
 */
@Component
public class AlertWebhookNotifier {

    private static final Logger log = LoggerFactory.getLogger(AlertWebhookNotifier.class);

    /** 单条 text 消息内容上限（字符）；企业微信 text.content 上限 2048 字节，留出中文与转义余量 */
    static final int MAX_CONTENT_CHARS = 500;
    /** 待发送队列容量：告警推送频率低，满队列只可能是接收端持续不可用，丢弃并记日志即可 */
    static final int QUEUE_CAPACITY = 100;
    private static final int CONNECT_TIMEOUT_MILLIS = 3000;
    private static final int READ_TIMEOUT_MILLIS = 3000;
    /** 响应体只需读掉以释放连接并解析业务码，做小流量截断，避免异常端点返回大响应拖垮推送线程 */
    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final int MAX_LOGGED_BODY_CHARS = 200;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String webhookUrl;
    private final String webhookSecret;
    private final ThreadPoolExecutor executor;

    /** Spring 构造：两项配置都由 application.yml 提供，缺省为空即不启用 */
    @Autowired
    public AlertWebhookNotifier(
            @Value("${litemall.monitor.alert.webhook-url:}") String webhookUrl,
            @Value("${litemall.monitor.alert.webhook-secret:}") String webhookSecret) {
        this.webhookUrl = webhookUrl;
        this.webhookSecret = webhookSecret;
        this.executor = newExecutor();
    }

    /** 新告警出现时的推送文案：{@code [告警][critical] litemall：<message>（rule=<rule>）} */
    public void sendAppeared(String rule, String severity, String message) {
        send("[告警][" + severity + "] litemall：" + message + "（rule=" + rule + "）");
    }

    /** 告警恢复时的推送文案：{@code [恢复][critical] litemall 告警已恢复：<message>（rule=<rule>）} */
    public void sendRecovered(String rule, String severity, String message) {
        send("[恢复][" + severity + "] litemall 告警已恢复：" + message + "（rule=" + rule + "）");
    }

    /**
     * 推送一条文本消息：只入队、立即返回；未配置 webhook-url 时静默跳过。
     * 实际 HTTP 调用在内部单线程队列里执行，任何失败只打日志不抛出。
     */
    public void send(final String content) {
        if (normalized(webhookUrl).isEmpty()) {
            return;
        }
        try {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    deliver(content);
                }
            });
        } catch (RejectedExecutionException rejected) {
            // 自定义拒绝策略已记日志；发送器已关闭时 execute 也可能抛出，这里只需保证不向外抛
            log.debug("告警 Webhook 发送器已拒绝任务");
        }
    }

    /** 发送线程退出时收尾：先等在途消息最多 2 秒，再强制关闭（守护线程，不阻塞 JVM 退出） */
    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /** 供测试断言队列关闭后的行为 */
    boolean isShutdown() {
        return executor.isShutdown();
    }

    // ---------- 实际发送（在内部单线程中执行） ----------

    private void deliver(String content) {
        String url = normalized(webhookUrl);
        if (url.isEmpty()) {
            return;
        }
        HttpURLConnection connection = null;
        try {
            String target = url;
            String secret = normalized(webhookSecret);
            if (!secret.isEmpty()) {
                target = signedUrl(url, secret);
            }
            byte[] payload = buildPayload(content);
            connection = (HttpURLConnection) new URL(target).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
            connection.setReadTimeout(READ_TIMEOUT_MILLIS);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setFixedLengthStreamingMode(payload.length);

            OutputStream out = connection.getOutputStream();
            try {
                out.write(payload);
                out.flush();
            } finally {
                out.close();
            }

            int status = connection.getResponseCode();
            String body = drainBody(connection, status);
            if (status < 200 || status >= 300) {
                log.warn("告警 Webhook 推送失败：HTTP status={} body={}", status, brief(body));
            } else if (!isBusinessSuccess(body)) {
                // 企业微信/钉钉业务失败仍是 HTTP 200，只把错误码放在响应体里
                log.warn("告警 Webhook 推送失败：HTTP status={} body={}", status, brief(body));
            } else {
                log.debug("告警 Webhook 推送成功：status={}", status);
            }
        } catch (Exception error) {
            // 推送线程每轮都要处理后续消息，单条失败不得影响其他消息与告警状态机
            log.warn("告警 Webhook 推送异常：{}", describe(error));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    // ---------- 请求构造 ----------

    private static byte[] buildPayload(String content) {
        StringBuilder builder = new StringBuilder(MAX_CONTENT_CHARS + 96);
        builder.append("{\"msgtype\":\"text\",\"text\":{\"content\":\"");
        escapeJson(truncate(content), builder);
        builder.append("\"}}");
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 超长截断：保留前 500 个字符并追加省略号（不切断代理对） */
    static String truncate(String content) {
        if (content == null) {
            return "";
        }
        if (content.length() <= MAX_CONTENT_CHARS) {
            return content;
        }
        int cut = MAX_CONTENT_CHARS;
        if (Character.isHighSurrogate(content.charAt(cut - 1))) {
            cut = cut - 1;
        }
        return content.substring(0, cut) + "…";
    }

    /** JSON 字符串最小转义：引号、反斜杠、换行/回车/制表符及所有 < 0x20 的控制字符 */
    private static void escapeJson(String text, StringBuilder builder) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '"':
                    builder.append("\\\"");
                    break;
                case '\\':
                    builder.append("\\\\");
                    break;
                case '\n':
                    builder.append("\\n");
                    break;
                case '\r':
                    builder.append("\\r");
                    break;
                case '\t':
                    builder.append("\\t");
                    break;
                case '\b':
                    builder.append("\\b");
                    break;
                case '\f':
                    builder.append("\\f");
                    break;
                default:
                    if (ch < 0x20) {
                        appendUnicodeEscape(builder, ch);
                    } else {
                        builder.append(ch);
                    }
            }
        }
    }

    private static void appendUnicodeEscape(StringBuilder builder, char ch) {
        String hex = Integer.toHexString(ch);
        builder.append("\\u");
        for (int i = hex.length(); i < 4; i++) {
            builder.append('0');
        }
        builder.append(hex);
    }

    /** 钉钉「加签」：timestamp + "\n" + secret 做 HmacSHA256，Base64 后再 URL 编码拼到 URL 末尾 */
    private static String signedUrl(String url, String secret) throws Exception {
        long timestamp = System.currentTimeMillis();
        String stringToSign = timestamp + "\n" + secret;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] signature = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
        String sign = URLEncoder.encode(Base64.getEncoder().encodeToString(signature), "UTF-8");
        char separator = url.indexOf('?') >= 0 ? '&' : '?';
        return url + separator + "timestamp=" + timestamp + "&sign=" + sign;
    }

    /**
     * 2xx 响应体的业务码判定：企业微信/钉钉成功为 {@code {"errcode":0}}（部分通道用 {@code code}），
     * 失败时 HTTP 仍是 200 但 errcode/code 非 0。响应体为空、非 JSON（如代理成功页）或不含该字段时
     * 按 HTTP 状态视为成功；截断导致的解析失败同样退化为成功（机器人正常响应远小于 4KB）。
     */
    static boolean isBusinessSuccess(String body) {
        if (body == null || body.trim().isEmpty()) {
            return true;
        }
        try {
            JsonNode root = MAPPER.readTree(body);
            if (root == null || !root.isObject()) {
                return true;
            }
            JsonNode code = root.has("errcode") ? root.get("errcode") : root.get("code");
            if (code == null || code.isNull() || code.isMissingNode()) {
                return true;
            }
            if (code.isNumber()) {
                return code.asLong() == 0L;
            }
            if (code.isTextual()) {
                String text = code.asText().trim();
                return text.isEmpty() || "0".equals(text);
            }
            return true;
        } catch (Exception parseFailure) {
            return true;
        }
    }

    /** 读掉响应体（最多 4KB）用于解析业务码；读取失败按空响应处理，不影响状态码判定 */
    private static String drainBody(HttpURLConnection connection, int status) {
        InputStream stream = null;
        try {
            stream = status >= 200 && status < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            if (stream == null) {
                return "";
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[256];
            int remaining = MAX_RESPONSE_BYTES;
            int read;
            while (remaining > 0 && (read = stream.read(buffer, 0, Math.min(buffer.length, remaining))) != -1) {
                out.write(buffer, 0, read);
                remaining -= read;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // 响应体读取失败不影响判定
            return "";
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ignored) {
                    // 关闭失败无需处理
                }
            }
        }
    }

    // ---------- 日志脱敏 ----------

    /** 响应体摘要：压成单行并截断，避免大响应或换行污染日志 */
    private static String brief(String body) {
        if (body == null || body.isEmpty()) {
            return "";
        }
        String oneLine = body.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= MAX_LOGGED_BODY_CHARS
                ? oneLine : oneLine.substring(0, MAX_LOGGED_BODY_CHARS) + "…";
    }

    private String describe(Throwable error) {
        String detail = error.getMessage();
        String name = error.getClass().getSimpleName();
        return detail == null || detail.isEmpty() ? name : name + ": " + redact(detail);
    }

    /** 异常信息里可能带出完整 webhook-url（含 access_token）或 sign，落日志前统一脱敏 */
    private String redact(String text) {
        String redacted = text;
        String url = normalized(webhookUrl);
        if (!url.isEmpty()) {
            redacted = redacted.replace(url, "<webhook-url>");
        }
        String secret = normalized(webhookSecret);
        if (!secret.isEmpty()) {
            redacted = redacted.replace(secret, "***");
        }
        return redacted.replaceAll("(?i)(access_token|token|secret|sign|key)=[^&\\s]+", "$1=***");
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim();
    }

    // ---------- 发送队列 ----------

    private static ThreadPoolExecutor newExecutor() {
        ThreadFactory threadFactory = new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "alert-webhook-push");
                thread.setDaemon(true);
                return thread;
            }
        };
        RejectedExecutionHandler rejectionHandler = new RejectedExecutionHandler() {
            @Override
            public void rejectedExecution(Runnable runnable, ThreadPoolExecutor executor) {
                log.warn("告警 Webhook 发送队列已满（容量 {}）或发送器已关闭，丢弃本次推送", QUEUE_CAPACITY);
            }
        };
        return new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<Runnable>(QUEUE_CAPACITY), threadFactory, rejectionHandler);
    }
}
