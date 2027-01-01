package org.linlinjava.litemall.wx.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallCart;
import org.linlinjava.litemall.db.domain.LitemallGoods;
import org.linlinjava.litemall.db.domain.LitemallGoodsProduct;
import org.linlinjava.litemall.db.service.LitemallCartService;
import org.linlinjava.litemall.db.service.LitemallGoodsProductService;
import org.linlinjava.litemall.db.service.LitemallGoodsService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 购物车数量累加绕回（CWE-190）回归测试：
 * litemall_cart.number 为 smallint，库存为 int；累加结果必须在收窄为 short 前校验上限。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class WxCartControllerNumberOverflowTest {

    private static class StubGoodsService extends LitemallGoodsService {
        LitemallGoods goods;

        @Override
        public LitemallGoods findById(Integer id) {
            return goods;
        }
    }

    private static class StubProductService extends LitemallGoodsProductService {
        LitemallGoodsProduct product;

        @Override
        public LitemallGoodsProduct findById(Integer id) {
            return product;
        }
    }

    private static class StubCartService extends LitemallCartService {
        LitemallCart existCart;
        int updateCalls;

        @Override
        public LitemallCart queryExist(Integer goodsId, Integer productId, Integer userId) {
            return existCart;
        }

        @Override
        public int updateById(LitemallCart cart) {
            updateCalls++;
            return 1;
        }

        @Override
        public List<LitemallCart> queryByUid(int userId) {
            return Collections.emptyList();
        }
    }

    private WxCartController controller;
    private StubCartService cartService;
    private StubProductService productService;

    @BeforeEach
    public void setUp() {
        controller = new WxCartController();
        cartService = new StubCartService();
        productService = new StubProductService();
        StubGoodsService goodsService = new StubGoodsService();
        LitemallGoods goods = new LitemallGoods();
        goods.setIsOnSale(true);
        goodsService.goods = goods;
        LitemallGoodsProduct product = new LitemallGoodsProduct();
        product.setNumber(50000);
        productService.product = product;

        LitemallCart existCart = new LitemallCart();
        existCart.setId(1);
        existCart.setGoodsId(10);
        existCart.setProductId(20);
        existCart.setNumber((short) 20000);
        cartService.existCart = existCart;

        ReflectionTestUtils.setField(controller, "goodsService", goodsService);
        ReflectionTestUtils.setField(controller, "productService", productService);
        ReflectionTestUtils.setField(controller, "cartService", cartService);
    }

    private LitemallCart request(int number) {
        LitemallCart cart = new LitemallCart();
        cart.setGoodsId(10);
        cart.setProductId(20);
        cart.setNumber((short) number);
        return cart;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> add(int number) {
        return (Map<String, Object>) controller.add(1, request(number));
    }

    @Test
    public void addRejectsSumExceedingShortRangeInsteadOfWrappingNegative() {
        Map<String, Object> response = add(20000);

        assertEquals(402, response.get("errno"));
        assertEquals(0, cartService.updateCalls);
        assertEquals((short) 20000, cartService.existCart.getNumber());
    }

    @Test
    public void addAcceptsSumAtShortMaximum() {
        Map<String, Object> response = add(12767);

        assertEquals(0, response.get("errno"));
        assertEquals(1, cartService.updateCalls);
        assertEquals(Short.MAX_VALUE, cartService.existCart.getNumber());
    }

    @Test
    public void addRejectsSumExceedingStock() {
        productService.product.setNumber(32766);

        Map<String, Object> response = add(12767);

        assertEquals(711, response.get("errno"));
        assertEquals(0, cartService.updateCalls);
        assertEquals((short) 20000, cartService.existCart.getNumber());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void fastaddRejectsQuantityExceedingShortRange() {
        // 请求 DTO 的 number 为 Short，正常反序列化不会超过 32767；
        // 直接反射构造越界值验证 fastadd 的收窄防护。
        LitemallCart cart = request(1);
        ReflectionTestUtils.setField(cart, "number", (short) -1);

        Map<String, Object> response = (Map<String, Object>) controller.fastadd(1, cart);

        assertEquals(401, response.get("errno"));
    }
}
