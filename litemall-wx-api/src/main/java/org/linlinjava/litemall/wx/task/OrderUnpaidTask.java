package org.linlinjava.litemall.wx.task;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.monitor.LitemallMetrics;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.core.task.Task;
import org.linlinjava.litemall.core.util.BeanUtil;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.linlinjava.litemall.wx.service.WxOrderService;

/**
 * 订单超时未支付自动取消任务。
 * <p>
 * 任务本身只做调度，取消的状态复核、库存回库与优惠券返还在
 * {@link WxOrderService#cancelUnpaidFlow} 事务内原子完成，
 * 并与支付回调行锁串行，避免取消已支付订单或留下半完成状态。
 */
public class OrderUnpaidTask extends Task {
    private final Log logger = LogFactory.getLog(OrderUnpaidTask.class);
    private int orderId = -1;

    public OrderUnpaidTask(Integer orderId, long delayInMilliseconds){
        super("OrderUnpaidTask-" + orderId, delayInMilliseconds);
        this.orderId = orderId;
    }

    public OrderUnpaidTask(Integer orderId){
        super("OrderUnpaidTask-" + orderId, SystemConfig.getOrderUnpaid() * 60 * 1000);
        this.orderId = orderId;
    }

    @Override
    public void run() {
        logger.info("系统开始处理延时任务---订单超时未付款---" + this.orderId);

        WxOrderService wxOrderService = BeanUtil.getBean(WxOrderService.class);
        try {
            boolean cancelled = wxOrderService.cancelUnpaidFlow(this.orderId, OrderUtil.STATUS_AUTO_CANCEL);
            if (!cancelled) {
                // 订单已支付或已被取消：幂等退出
                logger.info("订单已不是未支付状态，跳过超时取消---" + this.orderId);
                LitemallMetrics.orderTimeoutCancel("skipped");
                return;
            }
        } catch (Exception e) {
            logger.error("订单超时取消失败，订单保持未支付状态，需人工关注 orderId=" + this.orderId, e);
            LitemallMetrics.orderTimeoutCancel("error");
            return;
        }

        LitemallMetrics.orderTimeoutCancel("success");
        logger.info("系统结束处理延时任务---订单超时未付款---" + this.orderId);
    }
}