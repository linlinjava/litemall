package org.linlinjava.litemall.wx.service;

import org.linlinjava.litemall.db.domain.LitemallCoupon;
import org.linlinjava.litemall.db.domain.LitemallCouponUser;
import org.linlinjava.litemall.db.service.LitemallCouponService;
import org.linlinjava.litemall.db.service.LitemallCouponUserService;
import org.linlinjava.litemall.db.util.CouponConstant;
import org.linlinjava.litemall.wx.util.WxResponseCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 优惠券领取/兑换服务
 */
@Service
public class WxCouponService {

    @Autowired
    private LitemallCouponService couponService;
    @Autowired
    private LitemallCouponUserService couponUserService;

    /**
     * 领券/兑换事务核心。
     * <p>
     * 对券主记录加悲观锁后，在锁内复核发行总量与每人限领数量，再写入领取记录，
     * 并发领取/兑换被行锁串行化，防止突破总量或限领的超发。
     * 券类型与状态的静态校验由编排层完成，本方法只做数量权威复核与落库。
     *
     * @param userId   用户ID
     * @param couponId 优惠券ID
     * @return 0 表示成功；否则为对应的 WxResponseCode 错误码
     */
    @Transactional
    public int claimFlow(Integer userId, Integer couponId) {
        // 悲观锁读取券主记录：同一券的并发领取在此串行
        LitemallCoupon coupon = couponService.findByIdForUpdate(couponId);
        if (coupon == null) {
            return WxResponseCode.COUPON_RECEIVE_FAIL;
        }

        // 锁内权威复核：发行总量
        Integer total = coupon.getTotal();
        if (total != 0 && couponUserService.countCoupon(couponId) >= total) {
            return WxResponseCode.COUPON_EXCEED_LIMIT;
        }

        // 锁内权威复核：每人限领
        Integer limit = coupon.getLimit().intValue();
        if (limit != 0 && couponUserService.countUserAndCoupon(userId, couponId) >= limit) {
            return WxResponseCode.COUPON_EXCEED_LIMIT;
        }

        // 用户领券记录
        LitemallCouponUser couponUser = new LitemallCouponUser();
        couponUser.setCouponId(couponId);
        couponUser.setUserId(userId);
        if (coupon.getTimeType().equals(CouponConstant.TIME_TYPE_TIME)) {
            couponUser.setStartTime(coupon.getStartTime());
            couponUser.setEndTime(coupon.getEndTime());
        } else {
            LocalDateTime now = LocalDateTime.now();
            couponUser.setStartTime(now);
            couponUser.setEndTime(now.plusDays(coupon.getDays()));
        }
        couponUserService.add(couponUser);
        return 0;
    }
}