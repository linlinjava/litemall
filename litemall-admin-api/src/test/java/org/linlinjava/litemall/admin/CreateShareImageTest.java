package org.linlinjava.litemall.admin;

import cn.binarywang.wx.miniapp.api.WxMaQrcodeService;
import cn.binarywang.wx.miniapp.api.WxMaService;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.qcode.QCodeService;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.db.dao.LitemallGoodsMapper;
import org.linlinjava.litemall.db.domain.LitemallGoods;
import org.linlinjava.litemall.db.domain.LitemallGoodsExample;
import org.linlinjava.litemall.db.domain.LitemallStorage;
import org.linlinjava.litemall.db.service.LitemallStorageService;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商品分享图生成管线：二维码合成、底图绘制、对象存储落库的完整闭环。
 * <p>
 * 小程序码 API 需要真实凭据与网络，测试以动态代理替身返回本地生成的占位图，
 * 被测的合成与存储逻辑与生产完全一致；商品图使用 file 协议本地文件，避免外网依赖。
 */
@H2SpringBootTest
@TestPropertySource(properties = {
        "litemall.storage.local.storagePath=target/test-share-storage",
        "litemall.storage.local.address=http://localhost:8080/wx/storage/fetch/"
})
public class CreateShareImageTest {

    @Autowired
    private QCodeService qCodeService;
    @Autowired
    private LitemallGoodsMapper goodsMapper;
    @Autowired
    private LitemallStorageService storageService;

    @TestConfiguration
    static class LocalQrcodeStubConfig {

        @Bean
        @Primary
        public WxMaService localQrcodeWxMaService() {
            WxMaQrcodeService qrcodeService = (WxMaQrcodeService) Proxy.newProxyInstance(
                    WxMaQrcodeService.class.getClassLoader(),
                    new Class<?>[]{WxMaQrcodeService.class},
                    (proxy, method, args) -> {
                        if ("createWxaCodeUnlimit".equals(method.getName())) {
                            return writePlaceholderQrImage(String.valueOf(args[0]));
                        }
                        return null;
                    });
            return (WxMaService) Proxy.newProxyInstance(
                    WxMaService.class.getClassLoader(),
                    new Class<?>[]{WxMaService.class},
                    (proxy, method, args) -> {
                        if ("getQrcodeService".equals(method.getName())) {
                            return qrcodeService;
                        }
                        return null;
                    });
        }

        private static File writePlaceholderQrImage(String scene) throws IOException {
            BufferedImage image = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 300, 300);
            g.setColor(Color.BLACK);
            g.drawString(scene, 10, 150);
            g.dispose();
            File file = File.createTempFile("test-qrcode-", ".png");
            file.deleteOnExit();
            ImageIO.write(image, "png", file);
            return file;
        }
    }

    @Test
    public void createsAndStoresShareImage() throws IOException {
        List<LitemallGoods> goodsList = goodsMapper.selectByExample(new LitemallGoodsExample());
        assertFalse(goodsList.isEmpty(), "种子商品数据应存在");
        LitemallGoods goods = goodsList.get(0);

        File storageDir = new File("target/test-share-storage");
        assertTrue(storageDir.exists() || storageDir.mkdirs());
        File pic = new File(storageDir, "test-goods-pic.png");
        pic.deleteOnExit();
        ImageIO.write(new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB), "png", pic);
        goods.setPicUrl(pic.toURI().toString());
        goodsMapper.updateByPrimaryKeySelective(goods);

        SystemConfig.updateConfigs(Collections.singletonMap(SystemConfig.LITEMALL_WX_SHARE, "true"));
        try {
            String url = qCodeService.createGoodShareImage(
                    goods.getId().toString(), goods.getPicUrl(), goods.getName());

            // 存储 key 为随机生成（防枚举），原始文件名记录在存储表 name 列
            String address = "http://localhost:8080/wx/storage/fetch/";
            String expectedName = "GOOD_QCODE_" + goods.getId() + ".jpg";
            assertTrue(url.startsWith(address) && url.endsWith(".jpg"),
                    "分享图应生成并返回存储访问地址");
            String key = url.substring(address.length());
            assertTrue(Paths.get("target", "test-share-storage", key).toFile().exists(),
                    "分享图文件应写入本地存储目录");
            LitemallStorage storageInfo = storageService.findByKey(key);
            assertEquals(expectedName, storageInfo.getName(), "存储记录应保留原始文件名");
        } finally {
            SystemConfig.updateConfigs(Collections.singletonMap(SystemConfig.LITEMALL_WX_SHARE, "false"));
        }
    }
}