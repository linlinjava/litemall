package org.linlinjava.litemall.wx.web;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.storage.StorageFileTypes;
import org.linlinjava.litemall.core.storage.StorageService;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.db.domain.LitemallStorage;
import org.linlinjava.litemall.db.service.LitemallStorageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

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

    @PostMapping("/upload")
    public Object upload(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return ResponseUtil.badArgumentValue();
        }
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isEmpty()) {
            originalFilename = "file";
        }

        // 不信任客户端的 Content-Type，按扩展名策略映射，避免伪造 type 造成存储型 XSS
        StorageFileTypes.FileType fileType = StorageFileTypes.detect(originalFilename);
        if (fileType == null) {
            return ResponseUtil.fail(402, "不支持上传该类型的文件");
        }
        if (file.getSize() > fileType.getMaxSize()) {
            return ResponseUtil.fail(402, "文件大小超过限制");
        }
        LitemallStorage litemallStorage = storageService.store(file.getInputStream(), file.getSize(),
                fileType.getContentType(), originalFilename);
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

        Resource file = storageService.loadAsResource(key);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        String contentType = StorageFileTypes.safeContentType(key);
        MediaType mediaType = MediaType.parseMediaType(contentType);
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok().contentType(mediaType);
        if (!StorageFileTypes.isInlineSafe(contentType)) {
            // 非媒体文件一律作为附件下载，禁止浏览器内联渲染，避免上传内容被当作页面/脚本执行
            builder.header(HttpHeaders.CONTENT_DISPOSITION, attachmentDisposition(litemallStorage.getName(), key));
        }
        return builder.body(file);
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

        Resource file = storageService.loadAsResource(key);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        String contentType = StorageFileTypes.safeContentType(key);
        MediaType mediaType = MediaType.parseMediaType(contentType);
        return ResponseEntity.ok().contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachmentDisposition(litemallStorage.getName(), key))
                .body(file);
    }

    private String attachmentDisposition(String filename, String fallback) {
        if (filename == null || filename.isEmpty()) {
            filename = fallback;
        }
        return ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString();
    }

}
