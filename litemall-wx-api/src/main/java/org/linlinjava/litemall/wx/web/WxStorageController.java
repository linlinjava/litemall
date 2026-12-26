package org.linlinjava.litemall.wx.web;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.storage.StorageService;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.db.domain.LitemallStorage;
import org.linlinjava.litemall.db.service.LitemallStorageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 对象存储服务
 */
@RestController
@RequestMapping("/wx/storage")
@Validated
public class WxStorageController {
    private final Log logger = LogFactory.getLog(WxStorageController.class);

    @Autowired
    private StorageService storageService;
    @Autowired
    private LitemallStorageService litemallStorageService;

    /** 图片上传大小上限：20MB */
    private static final long MAX_IMAGE_SIZE = 20 * 1024 * 1024;

    /** 视频上传大小上限：100MB（短视频） */
    private static final long MAX_VIDEO_SIZE = 100 * 1024 * 1024;

    /** 允许的图片扩展名 -> MIME 类型白名单（不含 svg，避免存储型 XSS） */
    private static final Map<String, String> ALLOWED_IMAGE_TYPES = new HashMap<>();

    /** 允许的视频扩展名 -> MIME 类型白名单 */
    private static final Map<String, String> ALLOWED_VIDEO_TYPES = new HashMap<>();

    static {
        ALLOWED_IMAGE_TYPES.put("jpg", "image/jpeg");
        ALLOWED_IMAGE_TYPES.put("jpeg", "image/jpeg");
        ALLOWED_IMAGE_TYPES.put("png", "image/png");
        ALLOWED_IMAGE_TYPES.put("gif", "image/gif");
        ALLOWED_IMAGE_TYPES.put("webp", "image/webp");
        ALLOWED_IMAGE_TYPES.put("bmp", "image/bmp");

        ALLOWED_VIDEO_TYPES.put("mp4", "video/mp4");
        ALLOWED_VIDEO_TYPES.put("mov", "video/quicktime");
        ALLOWED_VIDEO_TYPES.put("m4v", "video/x-m4v");
        ALLOWED_VIDEO_TYPES.put("webm", "video/webm");
    }

    private String getExtensionName(String filename) {
        if (filename == null || filename.isEmpty()) {
            return null;
        }
        int dot = filename.lastIndexOf('.');
        if (dot > -1 && dot < filename.length() - 1) {
            return filename.substring(dot + 1).toLowerCase();
        }
        return null;
    }

    @PostMapping("/upload")
    public Object upload(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return ResponseUtil.badArgumentValue();
        }
        String originalFilename = file.getOriginalFilename();
        String suffix = getExtensionName(originalFilename);

        // 不信任客户端的 Content-Type，按扩展名白名单映射，避免伪造 type 造成存储型 XSS
        String contentType = ALLOWED_IMAGE_TYPES.get(suffix);
        long maxSize = MAX_IMAGE_SIZE;
        if (contentType == null) {
            contentType = ALLOWED_VIDEO_TYPES.get(suffix);
            maxSize = MAX_VIDEO_SIZE;
        }
        if (contentType == null) {
            return ResponseUtil.fail(402, "仅支持上传图片或视频文件");
        }
        if (file.getSize() > maxSize) {
            return ResponseUtil.fail(402, "文件大小超过限制");
        }
        LitemallStorage litemallStorage = storageService.store(file.getInputStream(), file.getSize(), contentType, originalFilename);
        return ResponseUtil.ok(litemallStorage);
    }

    /**
     * 访问存储对象
     *
     * @param key 存储对象key
     * @return
     */
    @GetMapping("/fetch/{key:.+}")
    public ResponseEntity<Resource> fetch(@PathVariable String key) {
        if (key == null) {
            return ResponseEntity.notFound().build();
        }
        if (key.contains("../")) {
            return ResponseEntity.badRequest().build();
        }
        LitemallStorage litemallStorage = litemallStorageService.findByKey(key);
        if (litemallStorage == null) {
            return ResponseEntity.notFound().build();
        }
        String type = litemallStorage.getType();
        MediaType mediaType = MediaType.parseMediaType(type);

        Resource file = storageService.loadAsResource(key);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(mediaType).body(file);
    }

    /**
     * 访问存储对象
     *
     * @param key 存储对象key
     * @return
     */
    @GetMapping("/download/{key:.+}")
    public ResponseEntity<Resource> download(@PathVariable String key) {
        if (key == null) {
            return ResponseEntity.notFound().build();
        }
        if (key.contains("../")) {
            return ResponseEntity.badRequest().build();
        }
        LitemallStorage litemallStorage = litemallStorageService.findByKey(key);
        if (litemallStorage == null) {
            return ResponseEntity.notFound().build();
        }

        String type = litemallStorage.getType();
        MediaType mediaType = MediaType.parseMediaType(type);

        Resource file = storageService.loadAsResource(key);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(mediaType).header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + file.getFilename() + "\"").body(file);
    }

}
