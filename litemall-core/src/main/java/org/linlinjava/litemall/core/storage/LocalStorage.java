package org.linlinjava.litemall.core.storage;


import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * 服务器本地对象存储服务
 */
public class LocalStorage implements Storage {


    private final Log logger = LogFactory.getLog(LocalStorage.class);

    private String storagePath;
    private String address;

    private Path rootLocation;

    public String getStoragePath() {
        return storagePath;
    }

    public void setStoragePath(String storagePath) {
        this.storagePath = storagePath;

        // 统一为绝对路径并规范化，作为存储键不得越出根目录的校验基准
        this.rootLocation = Paths.get(storagePath).toAbsolutePath().normalize();
        try {
            Files.createDirectories(rootLocation);
        } catch (IOException e) {
            logger.error(e.getMessage(), e);
        }
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    @Override
    public void store(InputStream inputStream, long contentLength, String contentType, String keyName) {
        try {
            Files.copy(inputStream, resolveInsideRoot(keyName), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException("Failed to store file " + keyName, e);
        }
    }

    @Override
    public Stream<Path> loadAll() {
        try {
            return Files.walk(rootLocation, 1)
                    .filter(path -> !path.equals(rootLocation))
                    .map(path -> rootLocation.relativize(path));
        } catch (IOException e) {
            throw new RuntimeException("Failed to read stored files", e);
        }

    }

    @Override
    public Path load(String filename) {
        return resolveInsideRoot(filename);
    }

    @Override
    public Resource loadAsResource(String filename) {
        try {
            Path file = load(filename);
            Resource resource = new UrlResource(file.toUri());
            if (resource.exists() || resource.isReadable()) {
                return resource;
            } else {
                return null;
            }
        } catch (MalformedURLException e) {
            logger.error(e.getMessage(), e);
            return null;
        } catch (IllegalArgumentException e) {
            // 非法存储键按资源不存在处理，避免向调用方暴露服务器文件系统信息
            logger.warn(e.getMessage());
            return null;
        }
    }

    @Override
    public void delete(String filename) {
        Path file;
        try {
            file = load(filename);
        } catch (IllegalArgumentException e) {
            logger.warn(e.getMessage());
            return;
        }
        try {
            Files.delete(file);
        } catch (IOException e) {
            logger.error(e.getMessage(), e);
        }
    }

    /**
     * 将存储键解析为存储根目录内的路径。
     * 拒绝空键、含 ../ 的穿越键与逃逸到根目录之外的绝对路径，
     * 防止借助构造的存储键读取、覆盖或删除服务器上的任意文件。
     */
    private Path resolveInsideRoot(String keyName) {
        if (keyName == null || keyName.isEmpty()) {
            throw new IllegalArgumentException("存储对象键不能为空");
        }
        Path resolved = rootLocation.resolve(keyName).normalize();
        if (!resolved.startsWith(rootLocation)) {
            throw new IllegalArgumentException("存储对象键越出存储根目录: " + keyName);
        }
        return resolved;
    }

    @Override
    public String generateUrl(String keyName) {

        return address + keyName;
    }
}