package org.linlinjava.litemall.core.qcode;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

import javax.imageio.ImageIO;

/**
 * 商品分享图合成阶段的受限图片加载器，防止通过商品图片地址发起 SSRF。
 * <p>
 * 策略：
 * <ul>
 *   <li>仅允许 http、https 与 file 协议，拒绝 file/jar/gopher 等协议探测本地资源；</li>
 *   <li>http/https 仅访问公网地址，或严格匹配已配置对象存储地址的协议、主机、端口与路径前缀（本地存储场景）；</li>
 *   <li>file 协议仅允许读取已配置本地对象存储根目录内的文件；</li>
 *   <li>禁用重定向、限制连接/读取超时与响应大小，并校验响应 Content-Type 为图片。</li>
 * </ul>
 */
public final class SafeImageLoader {

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 5000;
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;

    private final String trustedStorageAddress;
    private final Path localStorageRoot;

    public SafeImageLoader(String trustedStorageAddress, String localStoragePath) {
        this.trustedStorageAddress = trustedStorageAddress == null ? "" : trustedStorageAddress.trim();
        this.localStorageRoot = resolveRoot(localStoragePath);
    }

    /**
     * 按安全策略加载图片，任何违规均抛出 IOException（调用方按失败处理）。
     */
    public BufferedImage load(String urlString) throws IOException {
        if (urlString == null || urlString.trim().isEmpty()) {
            throw new IOException("图片地址不能为空");
        }
        String trimmed = urlString.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                throw new IOException("图片地址包含非法控制字符");
            }
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.contains("..") || lower.contains("%2e")) {
            throw new IOException("图片地址不允许路径穿越");
        }

        URL url;
        try {
            url = new URL(trimmed);
        } catch (MalformedURLException e) {
            throw new IOException("图片地址格式不正确", e);
        }

        String scheme = url.getProtocol().toLowerCase(Locale.ROOT);
        if ("file".equals(scheme)) {
            return loadLocalFile(url);
        }
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IOException("不允许的图片协议: " + scheme);
        }
        if (url.getUserInfo() != null && !url.getUserInfo().isEmpty()) {
            throw new IOException("图片地址不允许携带认证信息");
        }
        if (!isAllowedHttpOrigin(url)) {
            throw new IOException("不允许访问非公网或非受信存储地址: " + url.getHost());
        }
        return loadHttpImage(url);
    }

    private boolean isAllowedHttpOrigin(URL url) {
        if (isTrustedStorageUrl(url)) {
            return true;
        }
        String host = url.getHost();
        if (host == null || host.isEmpty()) {
            return false;
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) {
                return false;
            }
            for (InetAddress address : addresses) {
                if (!isPublicAddress(address)) {
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * 仅当协议、主机、端口一致且路径位于配置的本地对象存储前缀下时才视为受信地址。
     * 不使用字符串前缀匹配，避免 cdn.example.com 配置误放行 cdn.example.com.evil.com。
     */
    boolean isTrustedStorageUrl(URL url) {
        if (trustedStorageAddress.isEmpty()) {
            return false;
        }
        URI trusted;
        try {
            trusted = URI.create(trustedStorageAddress);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String trustedScheme = trusted.getScheme();
        if (trustedScheme == null || !trustedScheme.equalsIgnoreCase(url.getProtocol())) {
            return false;
        }
        String trustedHost = trusted.getHost();
        if (trustedHost == null || !trustedHost.equalsIgnoreCase(url.getHost())) {
            return false;
        }
        int trustedPort = trusted.getPort() == -1 ? url.getDefaultPort() : trusted.getPort();
        int actualPort = url.getPort() == -1 ? url.getDefaultPort() : url.getPort();
        if (trustedPort != actualPort) {
            return false;
        }
        String expectedPath = trusted.getPath();
        String actualPath = url.getPath() == null ? "" : url.getPath();
        return expectedPath == null || expectedPath.isEmpty() || actualPath.startsWith(expectedPath);
    }

    private static boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 16) {
            // IPv6 唯一本地地址 fc00::/7
            if ((bytes[0] & 0xfe) == 0xfc) {
                return false;
            }
            // IPv4 映射地址 ::ffff:a.b.c.d
            boolean mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    mapped = false;
                    break;
                }
            }
            if (mapped && (bytes[10] & 0xff) == 0xff && (bytes[11] & 0xff) == 0xff) {
                try {
                    return isPublicAddress(InetAddress.getByAddress(
                            new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]}));
                } catch (IOException e) {
                    return false;
                }
            }
        }
        return true;
    }

    private BufferedImage loadLocalFile(URL url) throws IOException {
        Path path;
        try {
            path = Paths.get(url.toURI()).toAbsolutePath().normalize();
            if (Files.exists(path)) {
                path = path.toRealPath();
            }
        } catch (URISyntaxException e) {
            throw new IOException("本地图片地址格式不正确", e);
        }
        if (localStorageRoot == null || !path.startsWith(localStorageRoot)) {
            throw new IOException("本地图片必须位于对象存储根目录内");
        }
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_IMAGE_BYTES) {
            throw new IOException("本地图片不存在或超过大小限制");
        }
        BufferedImage image = ImageIO.read(path.toFile());
        if (image == null) {
            throw new IOException("本地图片无法解析");
        }
        return image;
    }

    private BufferedImage loadHttpImage(URL url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("GET");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("图片请求失败，HTTP " + status);
            }
            String contentType = connection.getContentType();
            if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
                throw new IOException("远程资源不是图片类型");
            }
            byte[] bytes = readLimited(connection.getInputStream(), MAX_IMAGE_BYTES);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new IOException("远程图片无法解析");
            }
            return image;
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("远程图片超过大小限制");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static Path resolveRoot(String path) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        try {
            Path root = Paths.get(path.trim()).toAbsolutePath().normalize();
            return Files.exists(root) ? root.toRealPath() : root;
        } catch (IOException e) {
            return null;
        }
    }
}
