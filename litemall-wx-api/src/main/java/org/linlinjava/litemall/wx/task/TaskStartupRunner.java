package org.linlinjava.litemall.wx.task;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.core.task.TaskService;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 启动时恢复未支付订单的超时取消任务。
 * <p>
 * 按 id 游标分批加载（每批 {@value #PAGE_SIZE} 条），避免一次性把全部未支付订单读入内存；
 * 加载过程任何异常只记录 ERROR 日志，不阻断应用启动。
 */
@Component
public class TaskStartupRunner implements ApplicationRunner {
    private final Log logger = LogFactory.getLog(TaskStartupRunner.class);

    /** 启动恢复每批加载条数 */
    static final int PAGE_SIZE = 100;

    @Autowired
    private LitemallOrderService orderService;
    @Autowired
    private TaskService taskService;

    @Override
    public void run(ApplicationArguments args) {
        int lastId = 0;
        int total = 0;
        try {
            while (true) {
                List<LitemallOrder> orderList = orderService.queryUnpaidAfterId(lastId, PAGE_SIZE);
                if (orderList == null || orderList.isEmpty()) {
                    break;
                }
                for (LitemallOrder order : orderList) {
                    lastId = order.getId();
                    schedule(order);
                }
                total += orderList.size();
                if (orderList.size() < PAGE_SIZE) {
                    break;
                }
            }
            if (total > 0) {
                logger.info("启动恢复未支付订单超时取消任务完成，共 " + total + " 单");
            }
        } catch (Exception e) {
            // 启动恢复失败不应阻断应用启动：记录错误，已加入队列的任务仍会正常执行
            logger.error("启动恢复未支付订单超时取消任务失败，已恢复 " + total + " 单（lastId=" + lastId + "），应用继续启动", e);
        }
    }

    private void schedule(LitemallOrder order) {
        LocalDateTime add = order.getAddTime();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expire = add.plusMinutes(SystemConfig.getOrderUnpaid());
        if (expire.isBefore(now)) {
            // 已经过期，则加入延迟队列立即执行
            taskService.addTask(new OrderUnpaidTask(order.getId(), 0));
        } else {
            // 还没过期，到期时执行
            long delay = ChronoUnit.MILLIS.between(now, expire);
            taskService.addTask(new OrderUnpaidTask(order.getId(), delay));
        }
    }
}
