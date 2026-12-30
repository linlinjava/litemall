package org.linlinjava.litemall.admin.service;

import com.github.binarywang.wxpay.bean.request.WxPayRefundRequest;
import com.github.binarywang.wxpay.bean.result.WxPayRefundResult;
import com.github.binarywang.wxpay.exception.WxPayException;
import com.github.binarywang.wxpay.service.WxPayService;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.admin.util.AdminResponseCode;
import org.linlinjava.litemall.core.config.AcceptLitemallException;
import org.linlinjava.litemall.core.config.LitemallException;
import org.linlinjava.litemall.core.notify.NotifyService;
import org.linlinjava.litemall.core.notify.NotifyType;
import org.linlinjava.litemall.core.util.ResponseUtil;
import org.linlinjava.litemall.db.domain.LitemallAftersale;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderGoods;
import org.linlinjava.litemall.db.service.LitemallAftersaleService;
import org.linlinjava.litemall.db.service.LitemallGoodsProductService;
import org.linlinjava.litemall.db.service.LitemallOrderGoodsService;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.linlinjava.litemall.db.util.AftersaleConstant;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.linlinjava.litemall.admin.util.AdminResponseCode.ORDER_REFUND_FAILED;

/**
 * 售后退款服务
 * <p>
 * 编排与事务分离：
 * 1. 售后单类型、退款金额一律以数据库记录为准，不信任请求体，防止客户端篡改；
 * 2. 微信退款 HTTP 调用在事务外完成，不占用数据库连接与行锁；
 * 3. 售后状态、订单售后状态、按真实类型的库存回库在同一事务内完成，
 *    订单行悲观锁串行化并发退款，任一步失败整体回滚。
 */
@Service
public class AdminAftersaleService {
    private final Log logger = LogFactory.getLog(AdminAftersaleService.class);

    @Autowired
    private LitemallAftersaleService aftersaleService;
    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private LitemallOrderGoodsService orderGoodsService;
    @Autowired
    private LitemallGoodsProductService goodsProductService;
    @Autowired
    private WxPayService wxPayService;
    @Autowired
    private NotifyService notifyService;
    @Autowired
    private LogHelper logHelper;

    /**
     * 自身代理引用：refund 同类调用 refundFlow 必须经过 Spring 代理，@Transactional 才能生效。
     * {@code @Lazy} 避免自注入的循环依赖问题。
     */
    @Autowired
    @Lazy
    private AdminAftersaleService self;

    /**
     * 售后退款（编排层，无事务）。
     *
     * @param aftersaleId 售后单ID（请求体中仅取ID，其余字段以数据库为准）
     */
    public Object refund(Integer aftersaleId) {
        if (aftersaleId == null) {
            return ResponseUtil.badArgument();
        }
        LitemallAftersale aftersale = aftersaleService.findById(aftersaleId);
        if (aftersale == null) {
            return ResponseUtil.badArgumentValue();
        }
        if (AftersaleConstant.STATUS_REFUND.equals(aftersale.getStatus())) {
            // 已退款：幂等返回
            return ResponseUtil.ok();
        }
        if (!AftersaleConstant.STATUS_RECEPT.equals(aftersale.getStatus())) {
            return ResponseUtil.fail(AdminResponseCode.AFTERSALE_NOT_ALLOWED, "售后不能进行退款操作");
        }
        Integer orderId = aftersale.getOrderId();
        LitemallOrder order = orderService.findById(orderId);
        if (order == null) {
            return ResponseUtil.badArgumentValue();
        }

        // 微信退款：外部 HTTP 调用置于事务外。
        // 微信侧按 outRefundNo 幂等，并发/重复调用不会重复退款。
        WxPayRefundRequest wxPayRefundRequest = new WxPayRefundRequest();
        wxPayRefundRequest.setOutTradeNo(order.getOrderSn());
        wxPayRefundRequest.setOutRefundNo("refund_" + order.getOrderSn());
        // 元转成分：退款金额以数据库售后单为准
        Integer refundFee = aftersale.getAmount().multiply(new BigDecimal(100)).intValue();
        wxPayRefundRequest.setTotalFee(order.getActualPrice().multiply(new BigDecimal(100)).intValue());
        wxPayRefundRequest.setRefundFee(refundFee);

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

        // 事务核心：必须经 Spring 代理（self）调用，否则 @Transactional 不生效
        try {
            self.refundFlow(aftersale.getId(), orderId);
        } catch (AcceptLitemallException e) {
            // 并发退款已被先到事务处理，幂等返回成功
            return ResponseUtil.ok();
        } catch (LitemallException e) {
            // 失败详情只写服务端日志，返回前端统一文案，避免回显底层异常信息
            logger.error("售后退款处理失败 aftersaleId=" + aftersaleId + ": " + e.getMessage(), e);
            return ResponseUtil.fail(ORDER_REFUND_FAILED, "订单退款失败");
        }

        // 事务后通知（notifySmsTemplate 为异步发送），失败不改变退款结果
        notifyService.notifySmsTemplate(order.getMobile(), NotifyType.REFUND,
                new String[]{OrderUtil.orderSnSuffix(order.getOrderSn())});

        logHelper.logOrderSucceed("退款", "订单编号 " + order.getOrderSn() + " 售后编号 " + aftersale.getAftersaleSn());
        return ResponseUtil.ok();
    }

    /**
     * 售后退款事务核心（悲观锁版）。
     * <p>
     * 1. 先对订单行加悲观锁，再重读售后单，保证并发退款串行且状态判断基于最新数据；
     * 2. 已退款的售后单幂等返回（AcceptLitemallException），仅审核通过状态允许流转；
     * 3. 售后状态、订单售后状态、库存回库同事务，任一步失败整体回滚；
     * 4. 是否回库以数据库持久化的售后类型为准（退货退款才回库），不受请求体影响。
     * <p>
     * 说明：进入本事务前微信退款已成功（资金事实在外部），若本事务回滚，
     * 管理员可重试，微信侧按 outRefundNo 幂等返回原退款结果，不会重复退款。
     */
    @Transactional
    public void refundFlow(Integer aftersaleId, Integer orderId) {
        // 先锁订单行：并发退款在此串行，锁内再读售后单保证状态权威
        LitemallOrder locked = orderService.selectByIdForUpdate(orderId);
        if (locked == null) {
            throw new LitemallException("订单不存在 id=" + orderId);
        }
        LitemallAftersale aftersale = aftersaleService.findById(aftersaleId);
        if (aftersale == null) {
            throw new LitemallException("售后不存在 id=" + aftersaleId);
        }
        if (AftersaleConstant.STATUS_REFUND.equals(aftersale.getStatus())) {
            // 并发方已处理，不重复回库
            throw new AcceptLitemallException("售后已退款");
        }
        if (!AftersaleConstant.STATUS_RECEPT.equals(aftersale.getStatus())) {
            throw new LitemallException("售后状态不能退款 status=" + aftersale.getStatus());
        }

        LocalDateTime now = LocalDateTime.now();
        aftersale.setStatus(AftersaleConstant.STATUS_REFUND);
        aftersale.setHandleTime(now);
        aftersaleService.updateById(aftersale);

        orderService.updateAftersaleStatus(orderId, AftersaleConstant.STATUS_REFUND);

        // 退货退款类型才回库：类型以数据库记录为准
        if (AftersaleConstant.TYPE_GOODS_REQUIRED.equals(aftersale.getType())) {
            List<LitemallOrderGoods> orderGoodsList = orderGoodsService.queryByOid(orderId);
            for (LitemallOrderGoods orderGoods : orderGoodsList) {
                if (goodsProductService.addStock(orderGoods.getProductId(), orderGoods.getNumber()) == 0) {
                    throw new LitemallException("商品货品库存增加失败");
                }
            }
        }
    }
}