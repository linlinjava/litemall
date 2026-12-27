package org.linlinjava.litemall.core.storage;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 对象存储上传文件类型策略。
 * <p>
 * 按扩展名映射可信 MIME 类型（不信任客户端 Content-Type），支持图片、视频、音频、办公文档、压缩包等常见文件，
 * 其余普通文件统一按 {@code application/octet-stream} 存储；
 * 拒绝 SVG、HTML、脚本、可执行文件等可被浏览器当作主动内容执行的类型，防止上传型存储 XSS。
 */
public final class StorageFileTypes {
    /** 图片大小上限：20MB */
    public static final long MAX_IMAGE_SIZE = 20L * 1024 * 1024;

    /** 视频大小上限：100MB */
    public static final long MAX_VIDEO_SIZE = 100L * 1024 * 1024;

    /** 其他文件大小上限：20MB */
    public static final long MAX_FILE_SIZE = 20L * 1024 * 1024;

    /** 未识别类型统一使用的 MIME，浏览器不会将其当作可执行内容渲染 */
    public static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";

    private static final Map<String, String> IMAGE_TYPES = new HashMap<>();
    private static final Map<String, String> VIDEO_TYPES = new HashMap<>();
    private static final Map<String, String> AUDIO_TYPES = new HashMap<>();
    private static final Map<String, String> DOCUMENT_TYPES = new HashMap<>();
    private static final Map<String, String> ARCHIVE_TYPES = new HashMap<>();

    /**
     * 禁止上传的扩展名：浏览器可执行的主动内容（HTML/SVG/XML/JS 等）
     * 以及服务端脚本、可执行程序，避免被托管后造成存储型 XSS 或恶意分发。
     */
    private static final Set<String> BLOCKED_EXTENSIONS = new HashSet<>();

    static {
        IMAGE_TYPES.put("jpg", "image/jpeg");
        IMAGE_TYPES.put("jpeg", "image/jpeg");
        IMAGE_TYPES.put("png", "image/png");
        IMAGE_TYPES.put("gif", "image/gif");
        IMAGE_TYPES.put("webp", "image/webp");
        IMAGE_TYPES.put("bmp", "image/bmp");

        VIDEO_TYPES.put("mp4", "video/mp4");
        VIDEO_TYPES.put("mov", "video/quicktime");
        VIDEO_TYPES.put("m4v", "video/x-m4v");
        VIDEO_TYPES.put("webm", "video/webm");

        AUDIO_TYPES.put("mp3", "audio/mpeg");
        AUDIO_TYPES.put("wav", "audio/wav");
        AUDIO_TYPES.put("ogg", "audio/ogg");
        AUDIO_TYPES.put("m4a", "audio/mp4");
        AUDIO_TYPES.put("aac", "audio/aac");
        AUDIO_TYPES.put("flac", "audio/flac");

        DOCUMENT_TYPES.put("pdf", "application/pdf");
        DOCUMENT_TYPES.put("doc", "application/msword");
        DOCUMENT_TYPES.put("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        DOCUMENT_TYPES.put("xls", "application/vnd.ms-excel");
        DOCUMENT_TYPES.put("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        DOCUMENT_TYPES.put("ppt", "application/vnd.ms-powerpoint");
        DOCUMENT_TYPES.put("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");
        DOCUMENT_TYPES.put("txt", "text/plain");
        DOCUMENT_TYPES.put("csv", "text/csv");
        DOCUMENT_TYPES.put("md", "text/markdown");
        DOCUMENT_TYPES.put("rtf", "application/rtf");
        DOCUMENT_TYPES.put("json", "application/json");

        ARCHIVE_TYPES.put("zip", "application/zip");
        ARCHIVE_TYPES.put("rar", "application/vnd.rar");
        ARCHIVE_TYPES.put("7z", "application/x-7z-compressed");
        ARCHIVE_TYPES.put("gz", "application/gzip");
        ARCHIVE_TYPES.put("tar", "application/x-tar");

        BLOCKED_EXTENSIONS.addAll(Arrays.asList(
                // 浏览器可执行的主动内容
                "svg", "svgz", "html", "htm", "xhtml", "shtml", "shtm", "xml", "xsl", "xslt",
                "mhtml", "mht", "htaccess", "js", "mjs", "cjs", "hta", "swf",
                // 服务端脚本
                "jsp", "jspx", "php", "phtml", "php3", "php4", "php5", "asp", "aspx", "ashx",
                "asmx", "cgi", "pl", "py", "rb", "sh", "bash",
                // 可执行文件与安装包
                "exe", "bat", "cmd", "com", "msi", "dll", "scr", "pif", "jar", "war", "ear",
                "class", "ps1", "vbs", "vbe", "wsf", "wsh", "reg", "lnk"
        ));
    }

    private StorageFileTypes() {
    }

    /**
     * 解析文件类型
     *
     * @param filename 原始文件名
     * @return 允许上传时返回文件类型信息；命中禁止扩展名时返回 null
     */
    public static FileType detect(String filename) {
        String extension = getExtensionName(filename);
        if (extension != null && BLOCKED_EXTENSIONS.contains(extension)) {
            return null;
        }

        String contentType = IMAGE_TYPES.get(extension);
        if (contentType != null) {
            return new FileType(extension, contentType, MAX_IMAGE_SIZE);
        }
        contentType = VIDEO_TYPES.get(extension);
        if (contentType != null) {
            return new FileType(extension, contentType, MAX_VIDEO_SIZE);
        }
        contentType = AUDIO_TYPES.get(extension);
        if (contentType == null) {
            contentType = DOCUMENT_TYPES.get(extension);
        }
        if (contentType == null) {
            contentType = ARCHIVE_TYPES.get(extension);
        }
        if (contentType == null) {
            // 其他普通文件统一按二进制流存储，兼容任意扩展名/无扩展名文件
            contentType = DEFAULT_CONTENT_TYPE;
        }
        return new FileType(extension, contentType, MAX_FILE_SIZE);
    }

    /**
     * 根据存储 key 的扩展名推导安全的 MIME 类型，不信任数据库中可能被篡改的 type 字段。
     */
    public static String safeContentType(String key) {
        String extension = getExtensionName(key);
        if (extension == null || BLOCKED_EXTENSIONS.contains(extension)) {
            return DEFAULT_CONTENT_TYPE;
        }
        String contentType = IMAGE_TYPES.get(extension);
        if (contentType == null) {
            contentType = VIDEO_TYPES.get(extension);
        }
        if (contentType == null) {
            contentType = AUDIO_TYPES.get(extension);
        }
        if (contentType == null) {
            contentType = DOCUMENT_TYPES.get(extension);
        }
        if (contentType == null) {
            contentType = ARCHIVE_TYPES.get(extension);
        }
        return contentType != null ? contentType : DEFAULT_CONTENT_TYPE;
    }

    /**
     * 是否允许浏览器内联预览：仅图片、视频、音频；其余文件一律以附件下载方式响应。
     */
    public static boolean isInlineSafe(String contentType) {
        if (contentType == null) {
            return false;
        }
        String lower = contentType.toLowerCase(Locale.ROOT);
        return lower.startsWith("image/") || lower.startsWith("video/") || lower.startsWith("audio/");
    }

    /**
     * 获取小写扩展名；无扩展名、或以点结尾时返回 null
     */
    public static String getExtensionName(String filename) {
        if (filename == null || filename.isEmpty()) {
            return null;
        }
        int dot = filename.lastIndexOf('.');
        if (dot > -1 && dot < filename.length() - 1) {
            return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        return null;
    }

    public static final class FileType {
        private final String extension;
        private final String contentType;
        private final long maxSize;

        public FileType(String extension, String contentType, long maxSize) {
            this.extension = extension;
            this.contentType = contentType;
            this.maxSize = maxSize;
        }

        public String getExtension() {
            return extension;
        }

        public String getContentType() {
            return contentType;
        }

        public long getMaxSize() {
            return maxSize;
        }

        public boolean isImage() {
            return contentType.startsWith("image/");
        }
    }
}
