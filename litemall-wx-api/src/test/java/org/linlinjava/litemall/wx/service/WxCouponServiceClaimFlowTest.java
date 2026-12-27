package org.linlinjava.litemall.wx.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallCoupon;
import org.linlinjava.litemall.db.domain.LitemallCouponUser;
import org.linlinjava.litemall.db.service.LitemallCouponService;
import org.linlinjava.litemall.db.service.LitemallCouponUserService;
import org.linlinjava.litemall.db.util.CouponConstant;
import org.linlinjava.litemall.wx.util.WxResponseCode;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 领券/兑换事务核心（claimFlow）单元测试：
 * 券主记录行锁内的总量与限领权威复核、有效期计算。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class WxCouponServiceClaimFlowTest {

    private static class StubCouponService extends LitemallCouponService {
        LitemallCoupon coupon;
        Integer lockedId;

        @Override
        public LitemallCoupon findByIdForUpdate(Integer id) {
            lockedId = id;
            return coupon;
        }
    }

    private static class StubCouponUserService extends LitemallCouponUserService {
        int totalCount;
        int userCount;
        final List<LitemallCouponUser> added = new ArrayList<>();

        @Override
        public Integer countCoupon(Integer couponId) {
            return totalCount;
        }

        @Override
        public Integer countUserAndCoupon(Integer userId, Integer couponId) {
            return userCount;
        }

        @Override
        public void add(LitemallCouponUser couponUser) {
            added.add(couponUser);
        }
    }

    private WxCouponService wxCouponService;
    private StubCouponService couponService;
    private StubCouponUserService couponUserService;

    @BeforeEach
    public void setUp() {
        wxCouponService = new WxCouponService();
        couponService = new StubCouponService();
        couponUserService = new StubCouponUserService();
        ReflectionTestUtils.setField(wxCouponService, "couponService", couponService);
        ReflectionTestUtils.setField(wxCouponService, "couponUserService", couponUserService);
    }

    private static LitemallCoupon coupon(int total, short limit) {
        LitemallCoupon coupon = new LitemallCoupon();
        coupon.setId(5);
        coupon.setTotal(total);
        coupon.setLimit(limit);
        coupon.setTimeType(CouponConstant.TIME_TYPE_DAYS);
        coupon.setDays((short) 7);
        return coupon;
    }

    @Test
    public void claimSucceedsWithDaysValidity() {
        couponService.coupon = coupon(100, (short) 1);

        int rc = wxCouponService.claimFlow(7, 5);

        assertEquals(0, rc);
        assertEquals(Integer.valueOf(5), couponService.lockedId);
        assertEquals(1, couponUserService.added.size());
        LitemallCouponUser added = couponUserService.added.get(0);
        assertEquals(Integer.valueOf(7), added.getUserId());
        assertEquals(Integer.valueOf(5), added.getCouponId());
        assertNotNull(added.getStartTime());
        assertNotNull(added.getEndTime());
        assertTrue(added.getEndTime().isAfter(added.getStartTime()));
    }

    @Test
    public void claimSucceedsWithFixedValidity() {
        LitemallCoupon coupon = coupon(100, (short) 1);
        coupon.setTimeType(CouponConstant.TIME_TYPE_TIME);
        LocalDateTime start = LocalDateTime.now().minusDays(1);
        LocalDateTime end = LocalDateTime.now().plusDays(30);
        coupon.setStartTime(start);
        coupon.setEndTime(end);
        couponService.coupon = coupon;

        assertEquals(0, wxCouponService.claimFlow(7, 5));
        LitemallCouponUser added = couponUserService.added.get(0);
        assertEquals(start, added.getStartTime());
        assertEquals(end, added.getEndTime());
    }

    @Test
    public void totalExhaustedIsRejected() {
        couponService.coupon = coupon(100, (short) 1);
        couponUserService.totalCount = 100;

        assertEquals(WxResponseCode.COUPON_EXCEED_LIMIT, wxCouponService.claimFlow(7, 5));
        assertTrue(couponUserService.added.isEmpty(), "超发时不应写入领取记录");
    }

    @Test
    public void userLimitReachedIsRejected() {
        couponService.coupon = coupon(100, (short) 1);
        couponUserService.userCount = 1;

        assertEquals(WxResponseCode.COUPON_EXCEED_LIMIT, wxCouponService.claimFlow(7, 5));
        assertTrue(couponUserService.added.isEmpty());
    }

    @Test
    public void unlimitedCouponIgnoresCounts() {
        // total=0 且 limit=0 表示不限量
        couponService.coupon = coupon(0, (short) 0);
        couponUserService.totalCount = 99999;
        couponUserService.userCount = 99999;

        assertEquals(0, wxCouponService.claimFlow(7, 5));
        assertEquals(1, couponUserService.added.size());
    }

    @Test
    public void missingCouponIsRejected() {
        couponService.coupon = null;
        assertEquals(WxResponseCode.COUPON_RECEIVE_FAIL, wxCouponService.claimFlow(7, 5));
        assertTrue(couponUserService.added.isEmpty());
    }
}