package org.linlinjava.litemall.db.service;

import org.linlinjava.litemall.db.domain.LitemallCart;
import org.linlinjava.litemall.db.domain.LitemallCoupon;
import org.linlinjava.litemall.db.domain.LitemallCouponUser;
import org.linlinjava.litemall.db.util.CouponConstant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class CouponVerifyService {

    @Autowired
    private LitemallCouponUserService couponUserService;
    @Autowired
    private LitemallCouponService couponService;
    @Autowired
    private LitemallGoodsService goodsService;

    /**
     * 检测优惠券是否适合
     *
     * @param userId
     * @param couponId
     * @param checkedGoodsPrice
     * @return
     */
    public LitemallCoupon checkCoupon(Integer userId, Integer couponId, Integer userCouponId, BigDecimal checkedGoodsPrice, List<LitemallCart> cartList) {
        LitemallCoupon coupon = couponService.findById(couponId);
        if (coupon == null || coupon.getDeleted()) {
            return null;
        }

        LitemallCouponUser couponUser = couponUserService.findById(userCouponId);
        if (couponUser == null) {
            couponUser = couponUserService.queryOne(userId, couponId);
        } else if (!couponId.equals(couponUser.getCouponId())) {
            return null;
        }

        if (couponUser == null) {
            return null;
        }

        // 检查是否超期
        Short timeType = coupon.getTimeType();
        Short days = coupon.getDays();
        LocalDateTime now = LocalDateTime.now();
        if (timeType.equals(CouponConstant.TIME_TYPE_TIME)) {
            if (now.isBefore(coupon.getStartTime()) || now.isAfter(coupon.getEndTime())) {
                return null;
            }
        }
        else if(timeType.equals(CouponConstant.TIME_TYPE_DAYS)) {
            LocalDateTime expired = couponUser.getAddTime().plusDays(days);
            if (now.isAfter(expired)) {
                return null;
            }
        }
        else {
            return null;
        }

        // 检测商品是否符合
        if (isRestrictedGoodsType(coupon.getGoodsType())) {
            BigDecimal eligibleGoodsTotal = calcEligibleGoodsTotal(coupon, cartList);
            // 购物车中没有适用商品，或未达到优惠券满减金额
            if (eligibleGoodsTotal == null || eligibleGoodsTotal.compareTo(coupon.getMin()) == -1) {
                return null;
            }
        }

        // 检测订单状态
        Short status = coupon.getStatus();
        if (!status.equals(CouponConstant.STATUS_NORMAL)) {
            return null;
        }
        // 检测是否满足最低消费
        if (checkedGoodsPrice.compareTo(coupon.getMin()) == -1) {
            return null;
        }

        return coupon;
    }

    /**
     * 计算优惠券对当前结算商品实际可抵扣的金额。
     * <p>
     * 优惠金额不超过优惠券面额，同时：
     * 1. 指定商品/指定分类的优惠券，不超过该券适用商品的小计金额，
     *    避免面额大于适用商品金额时把非适用商品的金额也抵扣掉；
     * 2. 全场通用券不超过订单商品总金额，避免抵扣金额溢出到运费。
     * <p>
     * 调用前应先通过 {@link #checkCoupon} 校验优惠券是否可用。
     *
     * @param coupon            已校验可用的优惠券
     * @param checkedGoodsPrice 结算商品总金额
     * @param cartList          结算商品列表
     * @return 实际可抵扣金额，不会为负
     */
    public BigDecimal calcCouponDiscount(LitemallCoupon coupon, BigDecimal checkedGoodsPrice, List<LitemallCart> cartList) {
        BigDecimal discount = coupon.getDiscount();
        if (discount == null || discount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }

        BigDecimal eligibleTotal;
        if (isRestrictedGoodsType(coupon.getGoodsType())) {
            eligibleTotal = calcEligibleGoodsTotal(coupon, cartList);
            if (eligibleTotal == null) {
                return BigDecimal.ZERO;
            }
        } else {
            eligibleTotal = checkedGoodsPrice;
        }

        // 不超过订单商品总金额，且不超过优惠券适用商品金额
        BigDecimal maxDiscount = eligibleTotal.min(checkedGoodsPrice).max(BigDecimal.ZERO);
        return discount.min(maxDiscount);
    }

    /**
     * 是否为限定商品范围（指定商品或指定分类）的优惠券
     */
    private static boolean isRestrictedGoodsType(Short goodType) {
        return CouponConstant.GOODS_TYPE_CATEGORY.equals(goodType)
                || CouponConstant.GOODS_TYPE_ARRAY.equals(goodType);
    }

    /**
     * 汇总购物车中可以使用该优惠券的商品金额（商品单价 * 数量）。
     *
     * @return 全场通用券返回 null；指定商品/分类券返回适用商品的小计金额，购物车中无适用商品时返回 null
     */
    private BigDecimal calcEligibleGoodsTotal(LitemallCoupon coupon, List<LitemallCart> cartList) {
        if (!isRestrictedGoodsType(coupon.getGoodsType())) {
            return null;
        }
        Short goodType = coupon.getGoodsType();
        Map<Integer, List<LitemallCart>> cartMap = new HashMap<>();
        for (LitemallCart cart : cartList) {
            Integer key = CouponConstant.GOODS_TYPE_ARRAY.equals(goodType) ? cart.getGoodsId() :
                    goodsService.findById(cart.getGoodsId()).getCategoryId();
            List<LitemallCart> carts = cartMap.get(key);
            if (carts == null) {
                carts = new LinkedList<>();
            }
            carts.add(cart);
            cartMap.put(key, carts);
        }
        //可使用优惠券的商品或分类
        List<Integer> goodsValueList = new ArrayList<>(Arrays.asList(coupon.getGoodsValue()));
        goodsValueList.retainAll(cartMap.keySet());
        if (goodsValueList.isEmpty()) {
            return null;
        }
        //可使用优惠券的商品的总价格
        BigDecimal total = new BigDecimal(0);
        for (Integer goodsId : goodsValueList) {
            List<LitemallCart> carts = cartMap.get(goodsId);
            for (LitemallCart cart : carts) {
                total = total.add(cart.getPrice().multiply(new BigDecimal(cart.getNumber())));
            }
        }
        return total;
    }

}