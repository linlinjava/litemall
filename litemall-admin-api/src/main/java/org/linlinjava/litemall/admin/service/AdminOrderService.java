package org.linlinjava.litemall.admin.service;

import com.github.binarywang.wxpay.bean.notify.WxPayNotifyResponse;
import com.github.binarywang.wxpay.bean.request.WxPayRefundRequest;
import com.github.binarywang.wxpay.bean.result.WxPayRefundResult;
import com.github.binarywang.wxpay.exception.WxPayException;
import com.github.binarywang.wxpay.service.WxPayService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.config.AcceptLitemallException;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.core.notify.NotifyService;
import org.linlinjava.litemall.core.notify.NotifyType;
import org.linlinjava.litemall.core.util.DateTimeUtil;
import org.linlinjava.litemall.core.util.JacksonUtil;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.db.domain.*;
import org.linlinjava.litemall.db.service.*;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.linlinjava.litemall.admin.util.AdminResponseCode.*;
import static org.linlinjava.litemall.admin.util.AdminResponseCode.ORDER_PAY_FAILED;

@Service

public class AdminOrderService {
    private final Log logger = LogFactory.getLog(AdminOrderService.class);

    @Autowired
    private LitemallOrderGoodsService orderGoodsService;
    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private LitemallGoodsProductService productService;
    @Autowired
    private LitemallUserService userService;
    @Autowired
    private LitemallCommentService commentService;
    @Autowired
    private WxPayService wxPayService;
    @Autowired
    private NotifyService notifyService;
    @Autowired
    private LogHelper logHelper;
    @Autowired
    private LitemallCouponUserService couponUserService;

    /**
     * 自身代理引用：refund 同类调用 refundFlow 必须经过 Spring 代理，@Transactional 才能生效。
     * {@code @Lazy} 避免自注入的循环依赖问题。
     */
    @Autowired
    @Lazy
    private AdminOrderService self;

    public Object list(String nickname, String consignee, String orderSn, Integer userId, String mobile, String payId,
                       LocalDateTime start, LocalDateTime end, List<Short> orderStatusArray,
                       Integer page, Integer limit, String sort, String order) {
        Map<String, Object> data = (Map) orderService.queryVoSelective(nickname, consignee, orderSn, userId, mobile, payId,
                start, end, orderStatusArray, page, limit, sort, order);
        return ResponseUtil.ok(data);
    }

    public Object detail(Integer id) {
        LitemallOrder order = orderService.findById(id);
        List<LitemallOrderGoods> orderGoods = orderGoodsService.queryByOid(id);
        UserVo user = userService.findUserVoById(order.getUserId());
        Map<String, Object> data = new HashMap<>();
        data.put("order", order);
        data.put("orderGoods", orderGoods);
        data.put("user", user);

        return ResponseUtil.ok(data);
    }

    /**
     * 订单退款
     * <p>
     * 1. 检测当前订单是否能够退款;
     * 2. 微信退款操作;
     * 3. 设置订单退款确认状态；
     * 4. 订单商品库存回库。
     * <p>
     * TODO
     * 虽然接入了微信退款API，但是从安全角度考虑，建议开发者删除这里微信退款代码，采用以下两步走步骤：
     * 1. 管理员登录微信官方支付平台点击退款操作进行退款
     * 2. 管理员登录litemall管理后台点击退款操作进行订单状态修改和商品库存回库
     *
     * @param body 订单信息，{ orderId：xxx }
     * @return 订单退款操作结果
     */
    public Object refund(String body) {
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        String refundMoney = JacksonUtil.parseString(body, "refundMoney");
        if (orderId == null) {
            return ResponseUtil.badArgument();
        }
        if (StringUtils.isEmpty(refundMoney)) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }

        if (order.getActualPrice().compareTo(new BigDecimal(refundMoney)) != 0) {
            return ResponseUtil.badArgumentValue();
        }

        // 如果订单不是退款状态，则不能退款
        if (!order.getOrderStatus().equals(OrderUtil.STATUS_REFUND)) {
            return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "订单不能确认收货");
        }

        // 微信退款：外部 HTTP 调用置于事务外，避免长时间占用数据库连接。
        // 微信侧按 outRefundNo 幂等，并发/重复调用不会重复退款。
        WxPayRefundRequest wxPayRefundRequest = new WxPayRefundRequest();
        wxPayRefundRequest.setOutTradeNo(order.getOrderSn());
        wxPayRefundRequest.setOutRefundNo("refund_" + order.getOrderSn());
        // 元转成分
        Integer totalFee = order.getActualPrice().multiply(new BigDecimal(100)).intValue();
        wxPayRefundRequest.setTotalFee(totalFee);
        wxPayRefundRequest.setRefundFee(totalFee);

        WxPayRefundResult wxPayRefundResult;
        try {
            wxPayRefundResult = wxPayService.refund(wxPayRefundRequest);
        } catch (WxPayException e) {
            logger.error(e.getMessage(), e);
            return ResponseUtil.fail(ORDER_REFUND_FAILED, "订单退款失败");
        }
        if (!"SUCCESS".equals(wxPayRefundResult.getReturnCode())) {
            logger.warn("refund fail: " + wxPayRefundResult.getReturnMsg());
            return ResponseUtil.fail(ORDER_REFUND_FAILED, "订单退款失败");
        }
        if (!"SUCCESS".equals(wxPayRefundResult.getResultCode())) {
            logger.warn("refund fail: " + wxPayRefundResult.getReturnMsg());
            return ResponseUtil.fail(ORDER_REFUND_FAILED, "订单退款失败");
        }

        // 事务核心：悲观锁重读 + 状态流转 + 库存回库 + 优惠券返还，全部成功或全部回滚。
        // 必须经 Spring 代理（self）调用，否则 @Transactional 不生效。
        try {
            self.refundFlow(order.getId(), wxPayRefundResult.getRefundId());
        } catch (AcceptLitemallException e) {
            // 并发退款已被先到事务处理，幂等返回成功
            return ResponseUtil.ok();
        } catch (LitemallException e) {
            // 失败详情只写服务端日志，返回前端统一文案，避免回显底层异常信息
            logger.error("退款处理失败 orderId=" + orderId + ": " + e.getMessage(), e);
            return ResponseUtil.fail(ORDER_REFUND_FAILED, "订单退款失败");
        }

        // 事务后通知（notifySmsTemplate 为 @Async 异步发送）
        // 退款成功通知用户, 例如“您申请的订单退款 [ 单号:{1} ] 已成功，请耐心等待到账。”
        // 注意订单号只发后6位
        notifyService.notifySmsTemplate(order.getMobile(), NotifyType.REFUND,
                new String[]{OrderUtil.orderSnSuffix(order.getOrderSn())});

        logHelper.logOrderSucceed("退款", "订单编号 " + order.getOrderSn());
        return ResponseUtil.ok();
    }

    /**
     * 退款事务核心（悲观锁版）。
     * <p>
     * 1. SELECT ... FOR UPDATE 重读订单行，并发退款操作串行化；
     * 2. 已退款确认的订单幂等返回（AcceptLitemallException），仅申请退款（202）状态允许流转；
     * 3. 订单状态、库存回库、优惠券返还同事务，任一步失败整体回滚。
     * <p>
     * 说明：进入本事务前微信退款已成功（支付事实在外部），若本事务回滚，
     * 管理员可重试，微信侧按 outRefundNo 幂等返回原退款结果，不会重复退款。
     */
    @Transactional
    public void refundFlow(Integer orderId, String refundId) {
        LitemallOrder locked = orderService.selectByIdForUpdate(orderId);
        if (locked == null) {
            throw new LitemallException("订单不存在 id=" + orderId);
        }
        if (OrderUtil.STATUS_REFUND_CONFIRM.equals(locked.getOrderStatus())) {
            // 并发方已处理，不重复回库/返还优惠券
            throw new AcceptLitemallException("订单已退款");
        }
        if (!OrderUtil.STATUS_REFUND.equals(locked.getOrderStatus())) {
            throw new LitemallException("订单状态不能退款 sn=" + locked.getOrderSn() + " status=" + locked.getOrderStatus());
        }

        LocalDateTime now = LocalDateTime.now();
        // 设置订单退款确认状态
        locked.setOrderStatus(OrderUtil.STATUS_REFUND_CONFIRM);
        locked.setEndTime(now);
        // 记录订单退款相关信息
        locked.setRefundAmount(locked.getActualPrice());
        locked.setRefundType("微信退款接口");
        locked.setRefundContent(refundId);
        locked.setRefundTime(now);
        if (orderService.updateWithOptimisticLocker(locked) == 0) {
            throw new LitemallException("更新数据已失效");
        }

        // 商品货品数量增加（库存回库）
        List<LitemallOrderGoods> orderGoodsList = orderGoodsService.queryByOid(orderId);
        for (LitemallOrderGoods orderGoods : orderGoodsList) {
            Integer productId = orderGoods.getProductId();
            Short number = orderGoods.getNumber();
            if (productService.addStock(productId, number) == 0) {
                throw new LitemallException("商品货品库存增加失败");
            }
        }

        // 返还优惠券（条件返还，重复调用幂等）
        List<LitemallCouponUser> couponUsers = couponUserService.findByOid(orderId);
        for (LitemallCouponUser couponUser : couponUsers) {
            couponUserService.release(couponUser.getId(), orderId);
        }
    }

    /**
     * 发货
     * 1. 检测当前订单是否能够发货
     * 2. 设置订单发货状态
     *
     * @param body 订单信息，{ orderId：xxx, shipSn: xxx, shipChannel: xxx }
     * @return 订单操作结果
     * 成功则 { errno: 0, errmsg: '成功' }
     * 失败则 { errno: XXX, errmsg: XXX }
     */
    public Object ship(String body) {
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        String shipSn = JacksonUtil.parseString(body, "shipSn");
        String shipChannel = JacksonUtil.parseString(body, "shipChannel");
        if (orderId == null || shipSn == null || shipChannel == null) {
            return ResponseUtil.badArgument();
        }

        LitemallOrder order = orderService.findById(orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }

        // 如果订单不是已付款状态，则不能发货
        if (!order.getOrderStatus().equals(OrderUtil.STATUS_PAY)) {
            return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "订单不能确认收货");
        }

        order.setOrderStatus(OrderUtil.STATUS_SHIP);
        order.setShipSn(shipSn);
        order.setShipChannel(shipChannel);
        order.setShipTime(LocalDateTime.now());
        if (orderService.updateWithOptimisticLocker(order) == 0) {
            return ResponseUtil.updatedDateExpired();
        }

        //TODO 发送邮件和短信通知，这里采用异步发送
        // 发货会发送通知短信给用户:          *
        // "您的订单已经发货，快递公司 {1}，快递单 {2} ，请注意查收"
        notifyService.notifySmsTemplate(order.getMobile(), NotifyType.SHIP, new String[]{shipChannel, shipSn});

        logHelper.logOrderSucceed("发货", "订单编号 " + order.getOrderSn());
        return ResponseUtil.ok();
    }

    /**
     * 批量发货：按订单编号批量填写物流渠道与物流单号。
     * 先统一校验全部订单（存在且处于已付款待发货状态），全部合法后在同一事务内更新，
     * 任一更新失败整体回滚，避免出现部分已发货、部分未发货的中间态。
     *
     * @param body { items: [{ orderSn, shipChannel, shipSn }] }
     */
    @Transactional
    public Object batchShip(String body) {
        Object nodeObj = JacksonUtil.toNode(body);
        if (!(nodeObj instanceof JsonNode)) {
            return ResponseUtil.badArgument();
        }
        JsonNode items = ((JsonNode) nodeObj).get("items");
        if (items == null || !items.isArray() || items.size() == 0) {
            return ResponseUtil.badArgument();
        }
        if (items.size() > 200) {
            return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "单次批量发货最多支持 200 笔订单");
        }

        LocalDateTime now = LocalDateTime.now();
        List<LitemallOrder> orders = new ArrayList<>();
        // 与 orders 一一对应的物流信息，校验全部通过后才写入订单对象
        List<String[]> shippingList = new ArrayList<>();
        Set<String> seenOrderSn = new HashSet<>();
        for (JsonNode item : items) {
            String orderSn = item.path("orderSn").asText("").trim();
            String shipChannel = item.path("shipChannel").asText("").trim();
            String shipSn = item.path("shipSn").asText("").trim();
            if (StringUtils.isEmpty(orderSn) || StringUtils.isEmpty(shipChannel) || StringUtils.isEmpty(shipSn)) {
                return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "订单编号、物流渠道与物流单号均不能为空");
            }
            if (shipChannel.length() > 63 || shipSn.length() > 63) {
                return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "物流渠道与物流单号长度不能超过 63 个字符");
            }
            if (!seenOrderSn.add(orderSn)) {
                return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "订单编号重复：" + orderSn);
            }
            LitemallOrder order = orderService.findBySn(orderSn);
            if (order == null) {
                return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "订单不存在：" + orderSn);
            }
            if (!OrderUtil.STATUS_PAY.equals(order.getOrderStatus())) {
                return ResponseUtil.fail(ORDER_CONFIRM_NOT_ALLOWED, "订单当前状态不允许发货：" + orderSn);
            }
            orders.add(order);
            shippingList.add(new String[]{shipChannel, shipSn});
        }

        // 全部校验通过后再写入发货信息，校验阶段不修改任何订单对象
        for (int i = 0; i < orders.size(); i++) {
            LitemallOrder order = orders.get(i);
            order.setOrderStatus(OrderUtil.STATUS_SHIP);
            order.setShipChannel(shippingList.get(i)[0]);
            order.setShipSn(shippingList.get(i)[1]);
            order.setShipTime(now);
        }
        for (LitemallOrder order : orders) {
            if (orderService.updateWithOptimisticLocker(order) == 0) {
                throw new LitemallException("批量发货更新失败 orderSn=" + order.getOrderSn());
            }
        }
        for (LitemallOrder order : orders) {
            notifyService.notifySmsTemplate(order.getMobile(), NotifyType.SHIP,
                    new String[]{order.getShipChannel(), order.getShipSn()});
        }
        logHelper.logOrderSucceed("批量发货", "共 " + orders.size() + " 笔订单");
        return ResponseUtil.ok(orders.size());
    }

    /**
     * 更新订单管理员备注。只修改备注字段，不改变业务状态；传空字符串表示清空备注。
     */
    public Object remark(String body) {
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        String remark = JacksonUtil.parseString(body, "remark");
        if (orderId == null || remark == null) {
            return ResponseUtil.badArgument();
        }
        remark = remark.trim();
        if (remark.length() > 255) {
            return ResponseUtil.badArgumentValue();
        }
        LitemallOrder order = orderService.findById(orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }
        LitemallOrder update = new LitemallOrder();
        update.setId(orderId);
        update.setAdminRemark(remark);
        update.setUpdateTime(LocalDateTime.now());
        if (orderService.updateSelective(update) == 0) {
            return ResponseUtil.updatedDataFailed();
        }
        logHelper.logOrderSucceed("备注", "订单编号 " + order.getOrderSn());
        return ResponseUtil.ok();
    }

    /**
     * 删除订单
     * 1. 检测当前订单是否能够删除
     * 2. 删除订单
     *
     * @param body 订单信息，{ orderId：xxx }
     * @return 订单操作结果
     * 成功则 { errno: 0, errmsg: '成功' }
     * 失败则 { errno: XXX, errmsg: XXX }
     */
    public Object delete(String body) {
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        LitemallOrder order = orderService.findById(orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }

        // 如果订单不是关闭状态(已取消、系统取消、已退款、用户已确认、系统已确认)，则不能删除
        Short status = order.getOrderStatus();
        if (!status.equals(OrderUtil.STATUS_CANCEL) && !status.equals(OrderUtil.STATUS_AUTO_CANCEL) &&
                !status.equals(OrderUtil.STATUS_CONFIRM) &&!status.equals(OrderUtil.STATUS_AUTO_CONFIRM) &&
                !status.equals(OrderUtil.STATUS_REFUND_CONFIRM)) {
            return ResponseUtil.fail(ORDER_DELETE_FAILED, "订单不能删除");
        }
        // 删除订单
        orderService.deleteById(orderId);
        // 删除订单商品
        orderGoodsService.deleteByOrderId(orderId);
        logHelper.logOrderSucceed("删除", "订单编号 " + order.getOrderSn());
        return ResponseUtil.ok();
    }

    /**
     * 回复订单商品
     *
     * @param body 订单信息，{ orderId：xxx }
     * @return 订单操作结果
     * 成功则 { errno: 0, errmsg: '成功' }
     * 失败则 { errno: XXX, errmsg: XXX }
     */
    public Object reply(String body) {
        Integer commentId = JacksonUtil.parseInteger(body, "commentId");
        if (commentId == null || commentId == 0) {
            return ResponseUtil.badArgument();
        }
        // 目前只支持回复一次
        LitemallComment comment = commentService.findById(commentId);
        if(comment == null){
            return ResponseUtil.badArgument();
        }
        if (!StringUtils.isEmpty(comment.getAdminContent())) {
            return ResponseUtil.fail(ORDER_REPLY_EXIST, "订单商品已回复！");
        }
        String content = JacksonUtil.parseString(body, "content");
        if (StringUtils.isEmpty(content)) {
            return ResponseUtil.badArgument();
        }
        // 更新评价回复
        comment.setAdminContent(content);
        commentService.updateById(comment);

        return ResponseUtil.ok();
    }

    public Object pay(String body) {
        Integer orderId = JacksonUtil.parseInteger(body, "orderId");
        String newMoney = JacksonUtil.parseString(body, "newMoney");

        if (orderId == null || StringUtils.isEmpty(newMoney)) {
            return ResponseUtil.badArgument();
        }
        BigDecimal actualPrice = new BigDecimal(newMoney);

        LitemallOrder order = orderService.findById(orderId);
        if (order == null) {
            return ResponseUtil.badArgument();
        }
        if (!order.getOrderStatus().equals(OrderUtil.STATUS_CREATE)) {
            return ResponseUtil.fail(ORDER_PAY_FAILED, "当前订单状态不支持线下收款");
        }

        order.setActualPrice(actualPrice);
        order.setOrderStatus(OrderUtil.STATUS_PAY);
        if (orderService.updateWithOptimisticLocker(order) == 0) {
            return WxPayNotifyResponse.fail("更新数据已失效");
        }

        return ResponseUtil.ok();
    }
}
