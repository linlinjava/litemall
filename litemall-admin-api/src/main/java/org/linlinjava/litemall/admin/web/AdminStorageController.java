package org.linlinjava.litemall.admin.web;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.linlinjava.litemall.admin.annotation.RequiresPermissionsDesc;
import org.linlinjava.litemall.core.storage.StorageService;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.core.validator.Order;
import org.linlinjava.litemall.core.validator.Sort;
import org.linlinjava.litemall.db.domain.LitemallStorage;
import org.linlinjava.litemall.db.service.LitemallStorageService;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.validation.constraints.NotNull;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/admin/storage")
@Validated
public class AdminStorageController {
    private final Log logger = LogFactory.getLog(AdminStorageController.class);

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

    @RequiresPermissions("admin:storage:list")
    @RequiresPermissionsDesc(menu = {"系统管理", "对象存储"}, button = "查询")
    @GetMapping("/list")
    public Object list(String key, String name,
                       @RequestParam(defaultValue = "1") Integer page,
                       @RequestParam(defaultValue = "10") Integer limit,
                       @Sort @RequestParam(defaultValue = "add_time") String sort,
                       @Order @RequestParam(defaultValue = "desc") String order) {
        List<LitemallStorage> storageList = litemallStorageService.querySelective(key, name, page, limit, sort, order);
        return ResponseUtil.okList(storageList);
    }

    @RequiresPermissions("admin:storage:create")
    @RequiresPermissionsDesc(menu = {"系统管理", "对象存储"}, button = "上传")
    @PostMapping("/create")
    public Object create(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return ResponseUtil.badArgumentValue();
        }
        String originalFilename = file.getOriginalFilename();
        String suffix = getExtensionName(originalFilename);

        // 不信任客户端的 Content-Type，按扩展名白名单映射，避免伪造 type 造成存储型 XSS
        String contentType = ALLOWED_IMAGE_TYPES.get(suffix);
        long maxSize = MAX_IMAGE_SIZE;
        boolean isImage = contentType != null;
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

        // 大图片压缩：png/jpg 超过 250KB 时缩放到 1024x1024 以内，降低存储与带宽成本
        if (isImage && ("png".equals(suffix) || "jpg".equals(suffix) || "jpeg".equals(suffix))
                && file.getSize() > 250 * 1024) {
            File temp = File.createTempFile(UUID.randomUUID().toString(), "." + suffix);
            try {
                Thumbnails.of(file.getInputStream()).size(1024, 1024).toFile(temp);
                try (InputStream in = new FileInputStream(temp)) {
                    LitemallStorage litemallStorage = storageService.store(in, temp.length(), contentType, originalFilename);
                    return ResponseUtil.ok(litemallStorage);
                }
            } finally {
                if (!temp.delete()) {
                    temp.deleteOnExit();
                }
            }
        }

        LitemallStorage litemallStorage = storageService.store(file.getInputStream(), file.getSize(),
                contentType, originalFilename);
        return ResponseUtil.ok(litemallStorage);
    }

    @RequiresPermissions("admin:storage:read")
    @RequiresPermissionsDesc(menu = {"系统管理", "对象存储"}, button = "详情")
    @PostMapping("/read")
    public Object read(@NotNull Integer id) {
        LitemallStorage storageInfo = litemallStorageService.findById(id);
        if (storageInfo == null) {
            return ResponseUtil.badArgumentValue();
        }
        return ResponseUtil.ok(storageInfo);
    }

    @RequiresPermissions("admin:storage:update")
    @RequiresPermissionsDesc(menu = {"系统管理", "对象存储"}, button = "编辑")
    @PostMapping("/update")
    public Object update(@RequestBody LitemallStorage litemallStorage) {
        if (litemallStorageService.update(litemallStorage) == 0) {
            return ResponseUtil.updatedDataFailed();
        }
        return ResponseUtil.ok(litemallStorage);
    }

    @RequiresPermissions("admin:storage:delete")
    @RequiresPermissionsDesc(menu = {"系统管理", "对象存储"}, button = "删除")
    @PostMapping("/delete")
    public Object delete(@RequestBody LitemallStorage litemallStorage) {
        String key = litemallStorage.getKey();
        if (StringUtils.isEmpty(key)) {
            return ResponseUtil.badArgument();
        }
        litemallStorageService.deleteByKey(key);
        storageService.delete(key);
        return ResponseUtil.ok();
    }
}
