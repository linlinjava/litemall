package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallCart;
import org.linlinjava.litemall.db.domain.LitemallCoupon;
import org.linlinjava.litemall.db.domain.LitemallCouponUser;
import org.linlinjava.litemall.db.domain.LitemallGoods;
import org.linlinjava.litemall.db.util.CouponConstant;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 优惠券抵扣金额计算单元测试：
 * 限定商品/分类的优惠券，抵扣金额不应超过适用商品的小计金额，
 * 避免面额大于适用商品金额时把非适用商品的金额也优惠掉。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class CouponVerifyServiceTest {

    private static final Integer USER_ID = 1;
    private static final Integer COUPON_ID = 10;
    private static final Integer USER_COUPON_ID = 100;

    private static class StubCouponService extends LitemallCouponService {
        LitemallCoupon coupon;

        @Override
        public LitemallCoupon findById(Integer id) {
            return coupon;
        }
    }

    private static class StubCouponUserService extends LitemallCouponUserService {
        LitemallCouponUser couponUser;

        @Override
        public LitemallCouponUser findById(Integer id) {
            return couponUser;
        }

        @Override
        public LitemallCouponUser queryOne(Integer userId, Integer couponId) {
            return couponUser;
        }
    }

    private static class StubGoodsService extends LitemallGoodsService {
        final Map<Integer, Integer> categoryByGoodsId = new HashMap<>();

        @Override
        public LitemallGoods findById(Integer id) {
            LitemallGoods goods = new LitemallGoods();
            goods.setId(id);
            goods.setCategoryId(categoryByGoodsId.get(id));
            return goods;
        }
    }

    private CouponVerifyService couponVerifyService;
    private StubCouponService couponService;
    private StubCouponUserService couponUserService;
    private StubGoodsService goodsService;

    @BeforeEach
    public void setUp() {
        couponVerifyService = new CouponVerifyService();
        couponService = new StubCouponService();
        couponUserService = new StubCouponUserService();
        goodsService = new StubGoodsService();
        ReflectionTestUtils.setField(couponVerifyService, "couponService", couponService);
        ReflectionTestUtils.setField(couponVerifyService, "couponUserService", couponUserService);
        ReflectionTestUtils.setField(couponVerifyService, "goodsService", goodsService);

        LitemallCouponUser couponUser = new LitemallCouponUser();
        couponUser.setId(USER_COUPON_ID);
        couponUser.setCouponId(COUPON_ID);
        couponUser.setUserId(USER_ID);
        couponUser.setAddTime(LocalDateTime.now());
        couponUserService.couponUser = couponUser;
    }

    private LitemallCoupon coupon(Short goodsType, Integer[] goodsValue, String min, String discount) {
        LitemallCoupon coupon = new LitemallCoupon();
        coupon.setId(COUPON_ID);
        coupon.setDeleted(false);
        coupon.setStatus(CouponConstant.STATUS_NORMAL);
        coupon.setTimeType(CouponConstant.TIME_TYPE_DAYS);
        coupon.setDays((short) 1);
        coupon.setGoodsType(goodsType);
        coupon.setGoodsValue(goodsValue);
        coupon.setMin(new BigDecimal(min));
        coupon.setDiscount(new BigDecimal(discount));
        couponService.coupon = coupon;
        return coupon;
    }

    private static LitemallCart cart(Integer goodsId, String price, int number) {
        LitemallCart cart = new LitemallCart();
        cart.setGoodsId(goodsId);
        cart.setPrice(new BigDecimal(price));
        cart.setNumber((short) number);
        return cart;
    }

    @Test
    public void designatedGoodsCouponDiscountCappedAtEligibleGoodsTotal() {
        // 指定商品券：面额 10 元 > 指定商品金额 3 元，另有一件非指定商品 20 元
        coupon(CouponConstant.GOODS_TYPE_ARRAY, new Integer[]{1}, "0", "10");
        LitemallCart eligible = cart(1, "3", 1);
        LitemallCart other = cart(2, "20", 1);
        List<LitemallCart> cartList = Arrays.asList(eligible, other);
        BigDecimal checkedGoodsPrice = new BigDecimal("23");

        LitemallCoupon checked = couponVerifyService.checkCoupon(USER_ID, COUPON_ID, USER_COUPON_ID, checkedGoodsPrice, cartList);
        assertNotNull(checked);

        // 实际抵扣只能到 3 元，不能把非指定商品也优惠掉
        BigDecimal discount = couponVerifyService.calcCouponDiscount(checked, checkedGoodsPrice, cartList);
        assertEquals(0, new BigDecimal("3").compareTo(discount));
    }

    @Test
    public void designatedCategoryCouponDiscountCappedAtEligibleCategoryTotal() {
        // 指定分类券：分类 10 下商品 4 元 * 2 = 8 元，面额 15 元；分类 20 下商品 30 元
        goodsService.categoryByGoodsId.put(1, 10);
        goodsService.categoryByGoodsId.put(2, 20);
        coupon(CouponConstant.GOODS_TYPE_CATEGORY, new Integer[]{10}, "0", "15");
        List<LitemallCart> cartList = Arrays.asList(cart(1, "4", 2), cart(2, "30", 1));
        BigDecimal checkedGoodsPrice = new BigDecimal("38");

        LitemallCoupon checked = couponVerifyService.checkCoupon(USER_ID, COUPON_ID, USER_COUPON_ID, checkedGoodsPrice, cartList);
        assertNotNull(checked);

        BigDecimal discount = couponVerifyService.calcCouponDiscount(checked, checkedGoodsPrice, cartList);
        assertEquals(0, new BigDecimal("8").compareTo(discount));
    }

    @Test
    public void designatedGoodsCouponDiscountUsedFullyWhenBelowEligibleTotal() {
        // 面额 5 元 < 适用商品金额 8 元，应足额抵扣 5 元
        coupon(CouponConstant.GOODS_TYPE_ARRAY, new Integer[]{1}, "5", "5");
        List<LitemallCart> cartList = Arrays.asList(cart(1, "8", 1), cart(2, "20", 1));
        BigDecimal checkedGoodsPrice = new BigDecimal("28");

        LitemallCoupon checked = couponVerifyService.checkCoupon(USER_ID, COUPON_ID, USER_COUPON_ID, checkedGoodsPrice, cartList);
        assertNotNull(checked);

        BigDecimal discount = couponVerifyService.calcCouponDiscount(checked, checkedGoodsPrice, cartList);
        assertEquals(0, new BigDecimal("5").compareTo(discount));
    }

    @Test
    public void commonCouponDiscountNotExceedGoodsTotal() {
        // 全场通用券：面额 50 元 > 商品总额 30 元，抵扣不应超过商品总额（不能溢出到运费）
        coupon(CouponConstant.GOODS_TYPE_ALL, new Integer[]{}, "0", "50");
        List<LitemallCart> cartList = Arrays.asList(cart(1, "30", 1));
        BigDecimal checkedGoodsPrice = new BigDecimal("30");

        LitemallCoupon checked = couponVerifyService.checkCoupon(USER_ID, COUPON_ID, USER_COUPON_ID, checkedGoodsPrice, cartList);
        assertNotNull(checked);

        BigDecimal discount = couponVerifyService.calcCouponDiscount(checked, checkedGoodsPrice, cartList);
        assertEquals(0, new BigDecimal("30").compareTo(discount));
    }

    @Test
    public void designatedGoodsCouponStillRequiresEligibleTotalReachMin() {
        // 指定商品总额 3 元，未达到门槛 10 元，即使订单总额 23 元也不可用
        coupon(CouponConstant.GOODS_TYPE_ARRAY, new Integer[]{1}, "10", "5");
        List<LitemallCart> cartList = Arrays.asList(cart(1, "3", 1), cart(2, "20", 1));
        BigDecimal checkedGoodsPrice = new BigDecimal("23");

        assertNull(couponVerifyService.checkCoupon(USER_ID, COUPON_ID, USER_COUPON_ID, checkedGoodsPrice, cartList));
    }

    @Test
    public void couponWithoutEligibleGoodsInCartIsUnavailableAndDiscountsZero() {
        coupon(CouponConstant.GOODS_TYPE_ARRAY, new Integer[]{99}, "0", "10");
        List<LitemallCart> cartList = new ArrayList<>();
        cartList.add(cart(1, "20", 1));
        BigDecimal checkedGoodsPrice = new BigDecimal("20");

        assertNull(couponVerifyService.checkCoupon(USER_ID, COUPON_ID, USER_COUPON_ID, checkedGoodsPrice, cartList));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                couponVerifyService.calcCouponDiscount(couponService.coupon, checkedGoodsPrice, cartList)));
    }
}
