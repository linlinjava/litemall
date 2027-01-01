package org.linlinjava.litemall.wx.service;

import com.github.binarywang.wxpay.bean.notify.WxPayNotifyResponse;
import com.github.binarywang.wxpay.bean.notify.WxPayOrderNotifyResult;
import com.github.binarywang.wxpay.bean.order.WxPayMpOrderResult;
import com.github.binarywang.wxpay.bean.order.WxPayMwebOrderResult;
import com.github.binarywang.wxpay.bean.request.WxPayUnifiedOrderRequest;
import com.github.binarywang.wxpay.bean.result.BaseWxPayResult;
import com.github.binarywang.wxpay.constant.WxPayConstants;
import com.github.binarywang.wxpay.exception.WxPayException;
import com.github.binarywang.wxpay.service.WxPayService;
import org.apache.commons.io.IOUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.config.AcceptLitemallException;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.core.express.ExpressService;
import org.linlinjava.litemall.core.express.dao.ExpressInfo;
import org.linlinjava.litemall.core.notify.NotifyService;
import org.linlinjava.litemall.core.notify.NotifyType;
import org.linlinjava.litemall.core.qcode.QCodeService;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.core.task.TaskService;
import org.linlinjava.litemall.core.util.DateTimeUtil;
import org.linlinjava.litemall.core.util.JacksonUtil;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.db.domain.*;
import org.linlinjava.litemall.db.service.*;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.linlinjava.litemall.db.util.OrderHandleOption;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.linlinjava.litemall.core.util.IpUtil;
import org.linlinjava.litemall.wx.task.OrderUnpaidTask;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.linlinjava.litemall.wx.util.WxResponseCode.*;

/**
 * 订单服务
 *
 * <p>
 * 订单状态：
 * 101 订单生成，未支付；102，下单后未支付用户取消；103，下单后未支付超时系统自动取消
 * 201 支付完成，商家未发货；202，订单生产，已付款未发货，但是退款取消；
 * 301 商家发货，用户未确认；
 * 401 用户确认收货； 402 用户没有确认收货超过一定时间，系统自动确认收货；
 *
 * <p>
 * 用户操作：
 * 当101用户未付款时，此时用户可以进行的操作是取消订单，或者付款操作
 * 当201支付完成而商家未发货时，此时用户可以取消订单并申请退款
 * 当301商家已发货时，此时用户可以有确认收货的操作
 * 当401用户确认收货以后，此时用户可以进行的操作是删除订单，评价商品，申请售后，或者再次购买
 * 当402系统自动确认收货以后，此时用户可以删除订单，评价商品，申请售后，或者再次购买
 */
@Service
public class WxOrderService {
    private final Log logger = LogFactory.getLog(WxOrderService.class);

    @Autowired
    private LitemallUserService userService;
    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private LitemallOrderGoodsService orderGoodsService;
    @Autowired
    private LitemallAddressService addressService;
    @Autowired
    private LitemallCartService cartService;
    @Autowired
    private LitemallRegionService regionService;
    @Autowired
    private LitemallGoodsProductService productService;
    @Autowired
    private WxPayService wxPayService;
    @Autowired
    private NotifyService notifyService;
    @Autowired
    private LitemallGrouponRulesService grouponRulesService;
    @Autowired
    private LitemallGrouponService grouponService;
    @Autowired
    private QCodeService qCodeService;
    @Autowired
    private ExpressService expressService;
    @Autowired
    private LitemallCommentService commentService;
    @Autowired
    private LitemallCouponService couponService;
    @Autowired
    private LitemallCouponUserService couponUserService;
    @Autowired
    private CouponVerifyService couponVerifyService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private LitemallAftersaleService aftersaleService;

    /**
     * 自身代理引用：同类调用 submitFlow/payFlow/cancelUnpaidFlow 必须经过 Spring 代理，@Transactional 才能生效。
     * {@code @Lazy} 避免自注入的循环依赖问题。
     */
    @Autowired
    @Lazy
    private WxOrderService self;

    /**
     * 订单列表
     *
     * @param userId   用户ID
     * @param showType 订单信息：
     *                 0，全部订单；
     *                 1，待付款；
     *                 2，待发货；
     *                 3，待收货；
     *                 4，待评价。
     * @param page     分页页数
     * @param limit     分页大小
     * @return 订单列表
     */
    public Object list(Integer userId, Integer showType, Integer page, Integer limit, String sort, String order) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }

        List<Short> orderStatus = OrderUtil.orderStatus(showType);
        List<LitemallOrder> orderList;
        if (Integer.valueOf(4).equals(showType)) {
            // 待评价：仅包含仍有待评价商品的确认收货订单，全部评价完成后不再列出
            orderList = orderService.queryUncommentByOrderStatus(userId, orderStatus, page, limit, sort, order);
        } else {
            orderList = orderService.queryByOrderStatus(userId, orderStatus, page, limit, sort, order);
        }

        // 批量查询团购记录与订单商品，避免逐单查询（N+1）
        Set<Integer> grouponOrderIds = new HashSet<>();
        Map<Integer, List<LitemallOrderGoods>> orderGoodsMap = new HashMap<>();
        if (!orderList.isEmpty()) {
            List<Integer> orderIds = new ArrayList<>(orderList.size());
            for (LitemallOrder o : orderList) {
                orderIds.add(o.getId());
            }
            for (LitemallGroupon groupon : grouponService.queryByOrderIds(orderIds)) {
                grouponOrderIds.add(groupon.getOrderId());
            }
            for (LitemallOrderGoods orderGoods : orderGoodsService.queryByOrderIds(orderIds)) {
                orderGoodsMap.computeIfAbsent(orderGoods.getOrderId(), k -> new ArrayList<>()).add(orderGoods);
            }
        }

        List<Map<String, Object>> orderVoList = new ArrayList<>(orderList.size());
        for (LitemallOrder o : orderList) {
            Map<String, Object> orderVo = new HashMap<>();
            orderVo.put("id", o.getId());
            orderVo.put("orderSn", o.getOrderSn());
            orderVo.put("actualPrice", o.getActualPrice());
            orderVo.put("orderStatusText", OrderUtil.orderStatusText(o));
            orderVo.put("handleOption", OrderUtil.build(o));
            orderVo.put("aftersaleStatus", o.getAftersaleStatus());
            orderVo.put("isGroupin", grouponOrderIds.contains(o.getId()));

            List<LitemallOrderGoods> orderGoodsList = orderGoodsMap.getOrDefault(o.getId(), Collections.emptyList());
            List<Map<String, Object>> orderGoodsVoList = new ArrayList<>(orderGoodsList.size());
            for (LitemallOrderGoods orderGoods : orderGoodsList) {
                Map<String, Object> orderGoodsVo = new HashMap<>();
                orderGoodsVo.put("id", orderGoods.getId());
                orderGoodsVo.put("goodsName", orderGoods.getGoodsName());
                orderGoodsVo.put("number", orderGoods.getNumber());
                orderGoodsVo.put("picUrl", orderGoods.getPicUrl());
                orderGoodsVo.put("specifications", orderGoods.getSpecifications());
                orderGoodsVo.put("price",orderGoods.getPrice());
                orderGoodsVoList.add(orderGoodsVo);
            }
            orderVo.put("goodsList", orderGoodsVoList);

            orderVoList.add(orderVo);
        }

        return ResponseUtil.okList(orderVoList, orderList);
    }

    /**
     * 订单详情
     *
     * @param userId  用户ID
     * @param orderId 订单ID
     * @return 订单详情
     */
    public Object detail(Integer userId, Integer orderId) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }

        // 订单信息
        LitemallOrder order = orderService.findById(userId, orderId);
        if (null == order) {
            return ResponseUtil.fail(ORDER_UNKNOWN, "订单不存在");
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.fail(ORDER_INVALID, "不是当前用户的订单");
        }
        Map<String, Object> orderVo = new HashMap<String, Object>();
        orderVo.put("id", order.getId());
        orderVo.put("orderSn", order.getOrderSn());
        orderVo.put("message", order.getMessage());
        orderVo.put("addTime", order.getAddTime());
        orderVo.put("consignee", order.getConsignee());
        orderVo.put("mobile", order.getMobile());
        orderVo.put("address", order.getAddress());
        orderVo.put("goodsPrice", order.getGoodsPrice());
        orderVo.put("couponPrice", order.getCouponPrice());
        orderVo.put("freightPrice", order.getFreightPrice());
        orderVo.put("actualPrice", order.getActualPrice());
        orderVo.put("orderStatusText", OrderUtil.orderStatusText(order));
        orderVo.put("handleOption", OrderUtil.build(order));
        orderVo.put("aftersaleStatus", order.getAftersaleStatus());
        orderVo.put("expCode", order.getShipChannel());
        orderVo.put("expName", expressService.getVendorName(order.getShipChannel()));
        orderVo.put("expNo", order.getShipSn());

        List<LitemallOrderGoods> orderGoodsList = orderGoodsService.queryByOid(order.getId());

        Map<String, Object> result = new HashMap<>();
        result.put("orderInfo", orderVo);
        result.put("orderGoods", orderGoodsList);

        // 订单状态为已发货且物流信息不为空
        //"YTO", "800669400640887922"
        if (order.getOrderStatus().equals(OrderUtil.STATUS_SHIP)) {
            ExpressInfo ei = expressService.getExpressInfo(order.getShipChannel(), order.getShipSn());
            if(ei == null){
                result.put("expressInfo", new ArrayList<>());
            }
            else {
                result.put("expressInfo", ei);
            }
        }
        else{
            result.put("expressInfo", new ArrayList<>());
        }

        return ResponseUtil.ok(result);

    }

    /**
     * 提交订单
     * <p>
     * 1. 创建订单表项和订单商品表项;
     * 2. 购物车清空;
     * 3. 优惠券设置已用;
     * 4. 商品货品库存减少;
     * 5. 如果是团购商品，则创建团购活动表项。
     *
     * @param userId 用户ID
     * @param body   订单信息，{ cartId：xxx, addressId: xxx, couponId: xxx, message: xxx, grouponRulesId: xxx,  grouponLinkId: xxx}
     * @return 提交订单操作结果
     */
    public Object submit(Integer userId, String body) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        if (body == null) {
            return ResponseUtil.badArgument();
        }
        Integer cartId = JacksonUtil.parseInteger(body, "cartId");
        Integer addressId = JacksonUtil.parseInteger(body, "addressId");
        Integer couponId = JacksonUtil.parseInteger(body, "couponId");
        Integer userCouponId = JacksonUtil.parseInteger(body, "userCouponId");
        String message = JacksonUtil.parseString(body, "message");
        Integer grouponRulesId = JacksonUtil.parseInteger(body, "grouponRulesId");
        Integer grouponLinkId = JacksonUtil.parseInteger(body, "grouponLinkId");

        //如果是团购项目,验证活动是否有效
        if (grouponRulesId != null && grouponRulesId > 0) {
            LitemallGrouponRules rules = grouponRulesService.findById(grouponRulesId);
            //找不到记录
            if (rules == null) {
                return ResponseUtil.badArgument();
            }
            //团购规则已经过期
            if (rules.getStatus().equals(GrouponConstant.RULE_STATUS_DOWN_EXPIRE)) {
                return ResponseUtil.fail(GROUPON_EXPIRED, "团购已过期!");
            }
            //团购规则已经下线
            if (rules.getStatus().equals(GrouponConstant.RULE_STATUS_DOWN_ADMIN)) {
                return ResponseUtil.fail(GROUPON_OFFLINE, "团购已下线!");
            }

            if (grouponLinkId != null && grouponLinkId > 0) {
                //团购人数已满
                if(grouponService.countGroupon(grouponLinkId) >= (rules.getDiscountMember() - 1)){
                    return ResponseUtil.fail(GROUPON_FULL, "团购活动人数已满!");
                }
                // NOTE
                // 这里业务方面允许用户多次开团，以及多次参团，
                // 但是会限制以下两点：
                // （1）不允许参加已经加入的团购
                if(grouponService.hasJoin(userId, grouponLinkId)){
                    return ResponseUtil.fail(GROUPON_JOIN, "团购活动已经参加!");
                }
                // （2）不允许参加自己开团的团购
                LitemallGroupon groupon = grouponService.queryById(userId, grouponLinkId);
                // if(groupon.getCreatorUserId().equals(userId)){
                //     return ResponseUtil.fail(GROUPON_JOIN, "团购活动已经参加!");
                // }
                if(groupon!=null) {
	                if(groupon.getCreatorUserId().equals(userId)){
	                    return ResponseUtil.fail(GROUPON_JOIN, "团购活动已经参加!");
	                }
                }
            }
        }

        if (cartId == null || addressId == null || couponId == null) {
            return ResponseUtil.badArgument();
        }

        // 收货地址
        LitemallAddress checkedAddress = addressService.query(userId, addressId);
        if (checkedAddress == null) {
            return ResponseUtil.badArgument();
        }

        // 团购优惠
        BigDecimal grouponPrice = new BigDecimal(0);
        LitemallGrouponRules grouponRules = grouponRulesService.findById(grouponRulesId);
        if (grouponRules != null) {
            grouponPrice = grouponRules.getDiscount();
        }

        // 货品价格
        List<LitemallCart> checkedGoodsList = null;
        if (cartId.equals(0)) {
            checkedGoodsList = cartService.queryByUidAndChecked(userId);
        } else {
            LitemallCart cart = cartService.findById(userId, cartId);
            if (cart == null) {
                return ResponseUtil.badArgumentValue();
            }
            checkedGoodsList = new ArrayList<>(1);
            checkedGoodsList.add(cart);
        }
        if (checkedGoodsList.size() == 0) {
            return ResponseUtil.badArgumentValue();
        }
        // 校验购物车货品与商品ID一致，防止以促销商品的goodsId搭配其他商品SKU结算并扣库存
        for (LitemallCart checkGoods : checkedGoodsList) {
            // 数量为正且不超过 smallint 上限，避免历史负数数量导致负价订单或扣减负库存反增库存
            if (checkGoods.getNumber() == null || checkGoods.getNumber() <= 0) {
                return ResponseUtil.badArgumentValue();
            }
            LitemallGoodsProduct product = productService.findById(checkGoods.getProductId());
            if (product == null || !checkGoods.getGoodsId().equals(product.getGoodsId())) {
                return ResponseUtil.badArgumentValue();
            }
        }
        BigDecimal checkedGoodsPrice = new BigDecimal(0);
        for (LitemallCart checkGoods : checkedGoodsList) {
            //  只有当团购规格商品ID符合才进行团购优惠
            if (grouponRules != null && grouponRules.getGoodsId().equals(checkGoods.getGoodsId())) {
                checkedGoodsPrice = checkedGoodsPrice.add(checkGoods.getPrice().subtract(grouponPrice).multiply(new BigDecimal(checkGoods.getNumber())));
            } else {
                checkedGoodsPrice = checkedGoodsPrice.add(checkGoods.getPrice().multiply(new BigDecimal(checkGoods.getNumber())));
            }
        }

        // 获取可用的优惠券信息
        // 使用优惠券减免的金额
        BigDecimal couponPrice = new BigDecimal(0);
        // 如果couponId=0则没有优惠券，couponId=-1则不使用优惠券
        if (couponId != 0 && couponId != -1) {
            LitemallCoupon coupon = couponVerifyService.checkCoupon(userId, couponId, userCouponId, checkedGoodsPrice, checkedGoodsList);
            if (coupon == null) {
                return ResponseUtil.badArgumentValue();
            }
            couponPrice = couponVerifyService.calcCouponDiscount(coupon, checkedGoodsPrice, checkedGoodsList);
        }


        // 根据订单商品总价计算运费，满足条件（例如88元）则免运费，否则需要支付运费（例如8元）；
        BigDecimal freightPrice = new BigDecimal(0);
        if (checkedGoodsPrice.compareTo(SystemConfig.getFreightLimit()) < 0) {
            freightPrice = SystemConfig.getFreight();
        }

        // 可以使用的其他钱，例如用户积分
        BigDecimal integralPrice = new BigDecimal(0);

        // 订单费用
        BigDecimal orderTotalPrice = checkedGoodsPrice.add(freightPrice).subtract(couponPrice).max(new BigDecimal(0));
        // 最终支付费用
        BigDecimal actualPrice = orderTotalPrice.subtract(integralPrice);

        Integer orderId = null;
        LitemallOrder order = null;
        // 订单
        order = new LitemallOrder();
        order.setUserId(userId);
        order.setOrderSn(orderService.generateOrderSn());
        order.setOrderStatus(OrderUtil.STATUS_CREATE);
        order.setConsignee(checkedAddress.getName());
        order.setMobile(checkedAddress.getTel());
        order.setMessage(message);
        String detailedAddress = checkedAddress.getProvince() + checkedAddress.getCity() + checkedAddress.getCounty() + " " + checkedAddress.getAddressDetail();
        order.setAddress(detailedAddress);
        order.setGoodsPrice(checkedGoodsPrice);
        order.setFreightPrice(freightPrice);
        order.setCouponPrice(couponPrice);
        order.setIntegralPrice(integralPrice);
        order.setOrderPrice(orderTotalPrice);
        order.setActualPrice(actualPrice);

        // 有团购
        if (grouponRules != null) {
            order.setGrouponPrice(grouponPrice);    //  团购价格
        } else {
            order.setGrouponPrice(new BigDecimal(0));    //  团购价格
        }

        // 事务核心：订单、订单商品、购物车清理、扣库存、占券、参团全部成功或全部回滚。
        // 券占用为原子抢占，参团在团主记录行锁内复核人数与资格，防止并发双花/超员。
        // 必须经 Spring 代理（self）调用，否则 @Transactional 不生效。
        try {
            orderId = self.submitFlow(userId, order, checkedGoodsList, cartId, couponId, userCouponId, grouponRulesId, grouponLinkId);
        } catch (LitemallException e) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, e.getMessage());
        }

        // 新开团时取回生成的团购记录ID，用于响应
        if (grouponRulesId != null && grouponRulesId > 0 && (grouponLinkId == null || grouponLinkId == 0)) {
            LitemallGroupon created = grouponService.queryByOrderId(orderId);
            if (created != null) {
                grouponLinkId = created.getId();
            }
        }

        boolean payed = false;
        if (order.getActualPrice().compareTo(BigDecimal.ZERO) == 0) {
            // 零元单（优惠券全额抵扣）：走与正常支付相同的状态机，
            // 支付信息、团购激活与成团判断统一在锁内完成，不经微信支付通道。
            // 团购分享图片生成属外部 IO，放在事务前完成。
            LitemallGroupon groupon = grouponService.queryByOrderId(orderId);
            LitemallGrouponRules payGrouponRules = null;
            String shareUrl = null;
            if (groupon != null) {
                payGrouponRules = grouponRulesService.findById(groupon.getRulesId());
                if (groupon.getGrouponId() == 0 && payGrouponRules != null) {
                    try {
                        shareUrl = qCodeService.createGrouponShareImage(payGrouponRules.getGoodsName(), payGrouponRules.getPicUrl(), groupon);
                    } catch (Exception e) {
                        logger.error("生成团购分享图片失败，不影响零元单支付 orderId=" + orderId, e);
                    }
                }
            }
            try {
                self.payFlow(orderId, "ZERO_PAY_" + order.getOrderSn(), "0.00",
                        groupon == null ? null : groupon.getId(), payGrouponRules, shareUrl);
                payed = true;
            } catch (AcceptLitemallException e) {
                // 幂等：已被处理
                payed = true;
            } catch (LitemallException e) {
                logger.error("零元单支付处理失败 orderId=" + orderId + ": " + e.getMessage());
                // 订单仍处未支付态，挂超时取消任务兜底，避免库存与券被长期占用
                taskService.addTask(new OrderUnpaidTask(orderId));
                return ResponseUtil.fail(ORDER_PAY_FAIL, "订单支付失败");
            }

            // 事务提交后通知尽力而为，失败不改变支付结果
            try {
                notifyService.notifyMail("新订单通知", order.toString());
                notifyService.notifySmsTemplate(order.getMobile(), NotifyType.PAY_SUCCEED, new String[]{OrderUtil.orderSnSuffix(order.getOrderSn())});
            } catch (Exception e) {
                logger.error("零元单支付通知发送失败 orderId=" + orderId, e);
            }
        }
        else {
            // 订单支付超期任务
            taskService.addTask(new OrderUnpaidTask(orderId));
        }

        Map<String, Object> data = new HashMap<>();
        data.put("orderId", orderId);
        data.put("payed", payed);
        if (grouponRulesId != null && grouponRulesId > 0) {
            data.put("grouponLinkId", grouponLinkId);
        }
        else {
            data.put("grouponLinkId", 0);
        }
        return ResponseUtil.ok(data);
    }

    /**
     * 下单事务核心。
     * <p>
     * 订单、订单商品、购物车清理、扣库存、占券、参团同事务，任一步失败整体回滚。
     * 券占用采用条件更新原子抢占；参团对团主记录加悲观锁后在锁内复核人数与参团资格，
     * 并发下单被串行化，防止优惠券双花、团购超员与重复参团。
     *
     * @return 订单ID
     */
    @Transactional
    public Integer submitFlow(Integer userId, LitemallOrder order, List<LitemallCart> checkedGoodsList,
                              Integer cartId, Integer couponId, Integer userCouponId,
                              Integer grouponRulesId, Integer grouponLinkId) {
        // 添加订单表项
        orderService.add(order);
        Integer orderId = order.getId();

        // 添加订单商品表项
        for (LitemallCart cartGoods : checkedGoodsList) {
            LitemallOrderGoods orderGoods = new LitemallOrderGoods();
            orderGoods.setOrderId(orderId);
            orderGoods.setGoodsId(cartGoods.getGoodsId());
            orderGoods.setGoodsSn(cartGoods.getGoodsSn());
            orderGoods.setProductId(cartGoods.getProductId());
            orderGoods.setGoodsName(cartGoods.getGoodsName());
            orderGoods.setPicUrl(cartGoods.getPicUrl());
            orderGoods.setPrice(cartGoods.getPrice());
            orderGoods.setNumber(cartGoods.getNumber());
            orderGoods.setSpecifications(cartGoods.getSpecifications());
            orderGoods.setAddTime(LocalDateTime.now());
            orderGoodsService.add(orderGoods);
        }

        // 删除购物车里面的商品信息
        if (cartId.equals(0)) {
            cartService.clearGoods(userId);
        } else {
            cartService.deleteById(cartId);
        }

        // 商品货品数量减少：条件更新保证库存不为负，影响行数为 0 即库存不足，整体回滚
        for (LitemallCart checkGoods : checkedGoodsList) {
            if (productService.reduceStock(checkGoods.getProductId(), checkGoods.getNumber()) == 0) {
                throw new LitemallException("下单的商品货品库存不足");
            }
        }

        // 如果使用了优惠券，原子占用：影响行数为 0 说明券已被其他订单并发使用
        if (couponId != 0 && couponId != -1) {
            if (couponUserService.claim(userId, userCouponId, orderId) == 0) {
                throw new LitemallException("优惠券已被使用，请重新选择");
            }
        }

        // 如果是团购项目，添加团购信息
        if (grouponRulesId != null && grouponRulesId > 0) {
            LitemallGrouponRules rules = grouponRulesService.findById(grouponRulesId);
            if (rules == null) {
                throw new LitemallException("团购规则不存在");
            }
            LitemallGroupon groupon = new LitemallGroupon();
            groupon.setOrderId(orderId);
            groupon.setStatus(GrouponConstant.STATUS_NONE);
            groupon.setUserId(userId);
            groupon.setRulesId(grouponRulesId);

            if (grouponLinkId != null && grouponLinkId > 0) {
                // 悲观锁读取团主记录：并发参团被行锁串行，锁内权威复核人数与资格
                LitemallGroupon baseGroupon = grouponService.queryByIdForUpdate(grouponLinkId);
                if (baseGroupon == null) {
                    throw new LitemallException("团购活动不存在");
                }
                if (grouponService.countGroupon(grouponLinkId) >= rules.getDiscountMember() - 1) {
                    throw new LitemallException("团购活动人数已满");
                }
                if (grouponService.hasJoin(userId, grouponLinkId)) {
                    throw new LitemallException("团购活动已经参加");
                }
                if (baseGroupon.getCreatorUserId().equals(userId)) {
                    throw new LitemallException("不能参加自己发起的团购");
                }
                groupon.setCreatorUserId(baseGroupon.getCreatorUserId());
                groupon.setGrouponId(grouponLinkId);
                groupon.setShareUrl(baseGroupon.getShareUrl());
                grouponService.createGroupon(groupon);
            } else {
                groupon.setCreatorUserId(userId);
                groupon.setCreatorUserTime(LocalDateTime.now());
                groupon.setGrouponId(0);
                grouponService.createGroupon(groupon);
            }
        }
        return orderId;
    }

    /**
     * 取消订单（编排层，无事务）。
     * <p>
     * 1. 检测当前订单是否能够取消；
     * 2. 事务核心 cancelUnpaidFlow 与支付回调行锁串行，锁内权威复核状态后
     *    设置取消状态、恢复库存、返还优惠券，全部成功或全部回滚。
     *
     * @param userId 用户ID
     * @param body   订单信息，{ orderId：xxx }
     * @return 取消订单操作结果
     */
    public Object cancel(Integer userId, String body) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgumentValue();
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.badArgumentValue();
        }

        // 检测是否能够取消（快照快速校验，事务内会基于最新数据再次权威复核）
        OrderHandleOption handleOption = OrderUtil.build(order);
        if (!handleOption.isCancel()) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能取消");
        }

        // 事务核心：必须经 Spring 代理（self）调用，否则 @Transactional 不生效
        boolean cancelled;
        try {
            cancelled = self.cancelUnpaidFlow(orderId, OrderUtil.STATUS_CANCEL);
        } catch (LitemallException e) {
            logger.error("取消订单失败 orderId=" + orderId + ": " + e.getMessage());
            return ResponseUtil.fail(ORDER_CANCEL_FAIL, "订单不能取消");
        }
        if (!cancelled) {
            // 锁内复核发现订单已支付或已取消（如与支付回调并发），拒绝取消
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能取消");
        }

        return ResponseUtil.ok();
    }

    /**
     * 未支付订单取消事务核心（悲观锁版），用户取消与超时自动取消共用。
     * <p>
     * 1. SELECT ... FOR UPDATE 重读订单行，与支付回调（payFlow）行锁串行，
     *    消除"已支付订单被取消"的竞态窗口；
     * 2. 锁内复核仅未支付（101）订单允许取消，已支付/已取消幂等退出；
     * 3. 取消状态、库存回库、优惠券返还同事务，任一步失败整体回滚。
     *
     * @param orderId      订单ID
     * @param targetStatus 目标取消状态（用户取消/超时自动取消）
     * @return true 取消成功；false 订单不存在或已不是未支付状态（幂等退出）
     */
    @Transactional
    public boolean cancelUnpaidFlow(Integer orderId, Short targetStatus) {
        LitemallOrder locked = orderService.selectByIdForUpdate(orderId);
        if (locked == null) {
            return false;
        }
        if (!OrderUtil.isCreateStatus(locked)) {
            // 已支付或已取消：不重复处理
            return false;
        }

        locked.setOrderStatus(targetStatus);
        locked.setEndTime(LocalDateTime.now());
        if (orderService.updateWithOptimisticLocker(locked) == 0) {
            throw new LitemallException("更新数据已失效");
        }

        // 商品货品数量增加
        List<LitemallOrderGoods> orderGoodsList = orderGoodsService.queryByOid(orderId);
        for (LitemallOrderGoods orderGoods : orderGoodsList) {
            if (productService.addStock(orderGoods.getProductId(), orderGoods.getNumber()) == 0) {
                throw new LitemallException("商品货品库存增加失败");
            }
        }

        // 返还优惠券
        releaseCoupon(orderId);
        return true;
    }

    /**
     * 付款订单的预支付会话标识
     * <p>
     * 1. 检测当前订单是否能够付款
     * 2. 微信商户平台返回支付订单ID
     * 3. 设置订单付款状态
     *
     * @param userId 用户ID
     * @param body   订单信息，{ orderId：xxx }
     * @return 支付订单ID
     */
    public Object prepay(Integer userId, String body, HttpServletRequest request) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgumentValue();
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.badArgumentValue();
        }

        // 检测是否能够取消
        OrderHandleOption handleOption = OrderUtil.build(order);
        if (!handleOption.isPay()) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能支付");
        }

        LitemallUser user = userService.findById(userId);
        String openid = user.getWeixinOpenid();
        if (openid == null) {
            return ResponseUtil.fail(AUTH_OPENID_UNACCESS, "订单不能支付");
        }
        WxPayMpOrderResult result = null;
        try {
            WxPayUnifiedOrderRequest orderRequest = new WxPayUnifiedOrderRequest();
            orderRequest.setOutTradeNo(order.getOrderSn());
            orderRequest.setOpenid(openid);
            orderRequest.setBody("订单：" + order.getOrderSn());
            // 元转成分
            int fee = 0;
            BigDecimal actualPrice = order.getActualPrice();
            fee = actualPrice.multiply(new BigDecimal(100)).intValue();
            orderRequest.setTotalFee(fee);
            orderRequest.setSpbillCreateIp(IpUtil.getIpAddr(request));

            result = wxPayService.createOrder(orderRequest);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseUtil.fail(ORDER_PAY_FAIL, "订单不能支付");
        }

        // 预支付仅创建微信预支付会话，不改变订单状态；支付事实以回调为准
        return ResponseUtil.ok(result);
    }

    /**
     * 微信H5支付
     *
     * @param userId
     * @param body
     * @param request
     * @return
     */
    public Object h5pay(Integer userId, String body, HttpServletRequest request) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgumentValue();
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.badArgumentValue();
        }

        // 检测是否能够取消
        OrderHandleOption handleOption = OrderUtil.build(order);
        if (!handleOption.isPay()) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能支付");
        }

        WxPayMwebOrderResult result = null;
        try {
            WxPayUnifiedOrderRequest orderRequest = new WxPayUnifiedOrderRequest();
            orderRequest.setOutTradeNo(order.getOrderSn());
            orderRequest.setTradeType("MWEB");
            orderRequest.setBody("订单：" + order.getOrderSn());
            // 元转成分
            int fee = 0;
            BigDecimal actualPrice = order.getActualPrice();
            fee = actualPrice.multiply(new BigDecimal(100)).intValue();
            orderRequest.setTotalFee(fee);
            orderRequest.setSpbillCreateIp(IpUtil.getIpAddr(request));

            result = wxPayService.createOrder(orderRequest);

        } catch (Exception e) {
            e.printStackTrace();
        }

        return ResponseUtil.ok(result);
    }

    /**
     * 微信付款成功或失败回调接口（编排层，无事务）。
     * <p>
     * 编排与事务分离：
     * 1. 解析校验、快速路径检查在事务外完成；
     * 2. 团购分享图片生成等外部 IO 在事务前完成，不占用数据库连接与行锁；
     * 3. 订单状态流转 + 团购更新处于同一事务（payFlow），悲观锁串行化并发回调，
     *    任一步失败整体回滚，避免"订单已支付但团购未激活"等部分成功问题；
     * 4. 通知、超时任务移除在事务提交后执行，失败不影响支付结果。
     *
     * @param request  请求内容
     * @param response 响应内容
     * @return 操作结果
     */
    public Object payNotify(HttpServletRequest request, HttpServletResponse response) {
        String xmlResult;
        try {
            xmlResult = IOUtils.toString(request.getInputStream(), request.getCharacterEncoding());
        } catch (IOException e) {
            logger.error("读取支付回调请求体失败", e);
            return WxPayNotifyResponse.fail(e.getMessage());
        }

        WxPayOrderNotifyResult result;
        try {
            result = wxPayService.parseOrderNotifyResult(xmlResult);

            if (!WxPayConstants.ResultCode.SUCCESS.equals(result.getResultCode())) {
                logger.error(xmlResult);
                throw new WxPayException("微信通知支付失败！");
            }
            if (!WxPayConstants.ResultCode.SUCCESS.equals(result.getReturnCode())) {
                logger.error(xmlResult);
                throw new WxPayException("微信通知支付失败！");
            }
        } catch (WxPayException e) {
            logger.error("解析支付回调失败", e);
            return WxPayNotifyResponse.fail(e.getMessage());
        }

        logger.info("处理腾讯支付平台的订单支付");
        logger.info(result);

        String orderSn = result.getOutTradeNo();
        String payId = result.getTransactionId();

        // 分转化成元
        String totalFee = BaseWxPayResult.fenToYuan(result.getTotalFee());
        LitemallOrder order = orderService.findBySn(orderSn);
        if (order == null) {
            return WxPayNotifyResponse.fail("订单不存在 sn=" + orderSn);
        }

        // 快速路径：已处理过的订单（含历史重复回调）直接返回成功，停止微信重试
        if (OrderUtil.hasPayed(order)) {
            return WxPayNotifyResponse.success("订单已经处理成功!");
        }
        // 非待支付状态（如已取消）不允许流转为已支付；事务内会基于最新数据再次权威校验
        if (!OrderUtil.STATUS_CREATE.equals(order.getOrderStatus())) {
            return WxPayNotifyResponse.fail("订单状态不能支付 sn=" + orderSn + " status=" + order.getOrderStatus());
        }

        // 检查支付订单金额
        if (!totalFee.equals(order.getActualPrice().toString())) {
            return WxPayNotifyResponse.fail(order.getOrderSn() + " : 支付金额不符合 totalFee=" + totalFee);
        }

        // 团购分享图片：图片生成+存储属外部 IO，放在事务前完成。
        // 生成失败仅记录日志，不阻断支付主流程；若后续事务回滚，残留图片文件可接受。
        LitemallGroupon groupon = grouponService.queryByOrderId(order.getId());
        LitemallGrouponRules grouponRules = null;
        String shareUrl = null;
        if (groupon != null) {
            grouponRules = grouponRulesService.findById(groupon.getRulesId());
            // 仅当发起者才创建分享图片
            if (groupon.getGrouponId() == 0 && grouponRules != null) {
                try {
                    shareUrl = qCodeService.createGrouponShareImage(grouponRules.getGoodsName(), grouponRules.getPicUrl(), groupon);
                } catch (Exception e) {
                    logger.error("生成团购分享图片失败，不影响支付处理 grouponId=" + groupon.getId(), e);
                }
            }
        }

        // 事务核心：悲观锁 + 状态机 + 团购，全部成功或全部回滚。
        // 必须经 Spring 代理（self）调用，否则 @Transactional 不生效。
        try {
            self.payFlow(order.getId(), payId, totalFee, groupon == null ? null : groupon.getId(), grouponRules, shareUrl);
        } catch (AcceptLitemallException e) {
            // 并发重复回调已被先到事务处理，幂等返回成功
            return WxPayNotifyResponse.success(e.getMessage());
        } catch (LitemallException e) {
            logger.error("支付回调处理失败 sn=" + orderSn + ": " + e.getMessage());
            return WxPayNotifyResponse.fail(e.getMessage());
        }

        // 事务后处理：通知尽力而为，失败不改变支付成功结果（支付事实已提交）
        try {
            // 订单支付成功以后，会发送短信给用户，以及发送邮件给管理员
            notifyService.notifyMail("新订单通知", order.toString());
            // 这里微信的短信平台对参数长度有限制，所以将订单号只截取后6位
            notifyService.notifySmsTemplateSync(order.getMobile(), NotifyType.PAY_SUCCEED, new String[]{OrderUtil.orderSnSuffix(order.getOrderSn())});
        } catch (Exception e) {
            logger.error("支付成功通知发送失败 sn=" + orderSn, e);
        }

        // 取消订单超时未支付任务
        taskService.removeTask(new OrderUnpaidTask(order.getId()));

        return WxPayNotifyResponse.success("处理成功!");
    }

    /**
     * 支付成功事务核心（悲观锁版）。
     * <p>
     * 1. SELECT ... FOR UPDATE 重读订单行，同一订单的并发回调被行锁串行化；
     * 2. 仅待支付（101）订单允许流转为已支付：已支付幂等返回（AcceptLitemallException），
     *    已取消等状态拒绝处理（LitemallException），避免"复活"已取消订单造成超卖；
     * 3. 订单支付信息与团购状态同事务写入，任一步失败抛异常整体回滚。
     * <p>
     * 说明：事务回滚时微信会重试回调，支付事实以微信商户平台为准，可对账、可重试。
     */
    @Transactional
    public void payFlow(Integer orderId, String payId, String totalFee, Integer grouponId,
                        LitemallGrouponRules grouponRules, String shareUrl) {
        // 1. 悲观锁重读订单：并发双回调时行锁串行，后到事务发现业务已完成则终止
        LitemallOrder locked = orderService.selectByIdForUpdate(orderId);
        if (locked == null) {
            throw new LitemallException("订单不存在 id=" + orderId);
        }
        if (OrderUtil.hasPayed(locked)) {
            // 并发方已处理或历史重复回调，不重复流转
            throw new AcceptLitemallException("订单已经处理成功!");
        }
        if (!OrderUtil.STATUS_CREATE.equals(locked.getOrderStatus())) {
            // 已取消（102/103/104）等状态：不能流转为已支付。
            // 若支付平台侧已扣款，属于"已支付被取消"异常单，需人工对账退款
            throw new LitemallException("订单状态不能支付 sn=" + locked.getOrderSn() + " status=" + locked.getOrderStatus() + "，如支付平台已扣款请走对账退款");
        }

        // 2. 金额复核（基于锁内最新数据，数值比较避免小数位数差异）
        if (new BigDecimal(totalFee).compareTo(locked.getActualPrice()) != 0) {
            throw new LitemallException(locked.getOrderSn() + " : 支付金额不符合 totalFee=" + totalFee);
        }

        // 3. 订单支付状态流转（持有行锁，乐观锁作为纵深防御保留）
        locked.setPayId(payId);
        locked.setPayTime(LocalDateTime.now());
        locked.setOrderStatus(OrderUtil.STATUS_PAY);
        if (orderService.updateWithOptimisticLocker(locked) == 0) {
            throw new LitemallException("更新数据已失效");
        }

        // 4. 团购处理（与订单同事务，失败抛异常整体回滚）
        if (grouponId == null) {
            return;
        }
        LitemallGroupon groupon = grouponService.queryById(grouponId);
        if (groupon == null) {
            throw new LitemallException("团购记录不存在 id=" + grouponId);
        }
        if (grouponRules == null) {
            grouponRules = grouponRulesService.findById(groupon.getRulesId());
        }
        if (shareUrl != null) {
            groupon.setShareUrl(shareUrl);
        }
        groupon.setStatus(GrouponConstant.STATUS_ON);
        if (grouponService.updateById(groupon) == 0) {
            throw new LitemallException("团购更新失败");
        }

        // 成团判断：参与者达到门槛，全部置为成功
        if (groupon.getGrouponId() != 0 && grouponRules != null) {
            List<LitemallGroupon> grouponList = grouponService.queryJoinRecord(groupon.getGrouponId());
            if (grouponList.size() >= grouponRules.getDiscountMember() - 1) {
                for (LitemallGroupon grouponActivity : grouponList) {
                    grouponActivity.setStatus(GrouponConstant.STATUS_SUCCEED);
                    if (grouponService.updateById(grouponActivity) == 0) {
                        throw new LitemallException("团购更新失败");
                    }
                }

                LitemallGroupon grouponSource = grouponService.queryById(groupon.getGrouponId());
                if (grouponSource == null) {
                    throw new LitemallException("团购发起者记录不存在 id=" + groupon.getGrouponId());
                }
                grouponSource.setStatus(GrouponConstant.STATUS_SUCCEED);
                if (grouponService.updateById(grouponSource) == 0) {
                    throw new LitemallException("团购更新失败");
                }
            }
        }
    }

    /**
     * 订单申请退款
     * <p>
     * 1. 检测当前订单是否能够退款；
     * 2. 设置订单申请退款状态。
     *
     * @param userId 用户ID
     * @param body   订单信息，{ orderId：xxx }
     * @return 订单退款操作结果
     */
    public Object refund(Integer userId, String body) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.badArgumentValue();
        }

        OrderHandleOption handleOption = OrderUtil.build(order);
        if (!handleOption.isRefund()) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能取消");
        }

        // 设置订单申请退款状态
        order.setOrderStatus(OrderUtil.STATUS_REFUND);
        if (orderService.updateWithOptimisticLocker(order) == 0) {
            return ResponseUtil.updatedDateExpired();
        }

        //TODO 发送邮件和短信通知，这里采用异步发送
        // 有用户申请退款，邮件通知运营人员
        notifyService.notifyMail("退款申请", order.toString());

        return ResponseUtil.ok();
    }

    /**
     * 确认收货
     * <p>
     * 1. 检测当前订单是否能够确认收货；
     * 2. 设置订单确认收货状态。
     *
     * @param userId 用户ID
     * @param body   订单信息，{ orderId：xxx }
     * @return 订单操作结果
     */
    public Object confirm(Integer userId, String body) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.badArgumentValue();
        }

        OrderHandleOption handleOption = OrderUtil.build(order);
        if (!handleOption.isConfirm()) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能确认收货");
        }

        Short comments = orderGoodsService.getComments(orderId);
        order.setComments(comments);

        order.setOrderStatus(OrderUtil.STATUS_CONFIRM);
        order.setConfirmTime(LocalDateTime.now());
        if (orderService.updateWithOptimisticLocker(order) == 0) {
            return ResponseUtil.updatedDateExpired();
        }
        return ResponseUtil.ok();
    }

    /**
     * 删除订单
     * <p>
     * 1. 检测当前订单是否可以删除；
     * 2. 删除订单。
     *
     * @param userId 用户ID
     * @param body   订单信息，{ orderId：xxx }
     * @return 订单操作结果
     */
    public Object delete(Integer userId, String body) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.badArgumentValue();
        }

        OrderHandleOption handleOption = OrderUtil.build(order);
        if (!handleOption.isDelete()) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "订单不能删除");
        }

        // 订单order_status没有字段用于标识删除
        // 而是存在专门的delete字段表示是否删除
        orderService.deleteById(orderId);
        // 售后也同时删除
        aftersaleService.deleteByOrderId(userId, orderId);

        return ResponseUtil.ok();
    }

    /**
     * 待评价订单商品信息
     *
     * @param userId  用户ID
     * @param ogid 订单商品ID
     * @return 待评价订单商品信息
     */
    public Object goods(Integer userId, Integer ogid) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }
        LitemallOrderGoods orderGoods = orderGoodsService.findById(ogid);

        if (orderGoods != null) {
            Integer orderId = orderGoods.getOrderId();
            LitemallOrder order = orderService.findById(orderId);
            if (!order.getUserId().equals(userId)) {
                return ResponseUtil.badArgument();
            }
        }
        return ResponseUtil.ok(orderGoods);
    }

    /**
     * 评价订单商品
     * <p>
     * 确认商品收货或者系统自动确认商品收货后7天内可以评价，过期不能评价。
     * 评价成功后按订单商品重新统计待评价数量，全部商品评价完成后订单不再计入待评价。
     *
     * @param userId 用户ID
     * @param body   订单信息，{ orderId：xxx }
     * @return 订单操作结果
     */
    @Transactional
    public Object comment(Integer userId, String body) {
        if (userId == null) {
            return ResponseUtil.unlogin();
        }

        Integer orderGoodsId = JacksonUtil.parseInteger(body, "orderGoodsId");
        if (orderGoodsId == null) {
            return ResponseUtil.badArgument();
        }
        LitemallOrderGoods orderGoods = orderGoodsService.findById(orderGoodsId);
        if (orderGoods == null) {
            return ResponseUtil.badArgumentValue();
        }
        Integer orderId = orderGoods.getOrderId();
        LitemallOrder order = orderService.findById(userId, orderId);
        if (order == null) {
            return ResponseUtil.badArgumentValue();
        }
        if (!OrderUtil.isConfirmStatus(order) && !OrderUtil.isAutoConfirmStatus(order)) {
            return ResponseUtil.fail(ORDER_INVALID_OPERATION, "当前商品不能评价");
        }
        if (!order.getUserId().equals(userId)) {
            return ResponseUtil.fail(ORDER_INVALID, "当前商品不属于用户");
        }
        Integer commentId = orderGoods.getComment();
        if (commentId == -1) {
            return ResponseUtil.fail(ORDER_COMMENT_EXPIRED, "当前商品评价时间已经过期");
        }
        if (commentId != 0) {
            return ResponseUtil.fail(ORDER_COMMENTED, "订单商品已评价");
        }

        String content = JacksonUtil.parseString(body, "content");
        Integer star = JacksonUtil.parseInteger(body, "star");
        if (star == null || star < 0 || star > 5) {
            return ResponseUtil.badArgumentValue();
        }
        Boolean hasPicture = JacksonUtil.parseBoolean(body, "hasPicture");
        List<String> picUrls = JacksonUtil.parseStringList(body, "picUrls");
        if (hasPicture == null || !hasPicture) {
            picUrls = new ArrayList<>(0);
        }

        // 1. 创建评价
        LitemallComment comment = new LitemallComment();
        comment.setUserId(userId);
        comment.setType((byte) 0);
        comment.setValueId(orderGoods.getGoodsId());
        comment.setStar(star.shortValue());
        comment.setContent(content);
        comment.setHasPicture(hasPicture);
        comment.setPicUrls(picUrls.toArray(new String[]{}));
        commentService.save(comment);

        // 2. 更新订单商品的评价列表
        orderGoods.setComment(comment.getId());
        orderGoodsService.updateById(orderGoods);

        // 3. 按订单商品重新统计待评价数量，全部评价完成后为 0
        Short commentCount = orderGoodsService.getComments(orderId);
        order.setComments(commentCount);
        if (orderService.updateWithOptimisticLocker(order) == 0) {
            // 抛出业务异常触发事务回滚，避免评价记录与订单待评价数量不一致
            throw new LitemallException("评价失败，请重试");
        }

        return ResponseUtil.ok();
    }

    /**
     * 取消订单/退款返还优惠券
     * <br/>
     * @param orderId
     * @return void
     * @author Tyson
     * @date 2020/6/8/0008 1:41
     */
    public void releaseCoupon(Integer orderId) {
        List<LitemallCouponUser> couponUsers = couponUserService.findByOid(orderId);
        for (LitemallCouponUser couponUser: couponUsers) {
            // 条件返还：仅返还绑定该订单且已使用的券，重复调用幂等
            couponUserService.release(couponUser.getId(), orderId);
        }
    }
}