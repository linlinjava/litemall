package org.linlinjava.litemall.wx.task;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.core.task.Task;
import org.linlinjava.litemall.core.task.TaskService;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.service.LitemallOrderService;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动恢复未支付订单任务的健壮性契约：
 * 按 id 游标分批加载全部未支付订单，总数恰为页大小整数倍时也能正常结束；
 * 查询异常只记录日志，不阻断应用启动。
 */
public class TaskStartupRunnerTest {

    private static final int PAGE_SIZE = TaskStartupRunner.PAGE_SIZE;

    private static class StubOrderService extends LitemallOrderService {
        final List<LitemallOrder> unpaid = new ArrayList<>();
        final List<Integer> requestedLastIds = new ArrayList<>();
        RuntimeException failure;

        @Override
        public List<LitemallOrder> queryUnpaidAfterId(int lastId, int limit) {
            requestedLastIds.add(lastId);
            if (failure != null) {
                throw failure;
            }
            return unpaid.stream()
                    .filter(order -> order.getId() > lastId)
                    .sorted(Comparator.comparing(LitemallOrder::getId))
                    .limit(limit)
                    .collect(Collectors.toList());
        }
    }

    private static class RecordingTaskService extends TaskService {
        final List<String> taskIds = new ArrayList<>();

        @Override
        public void addTask(Task task) {
            taskIds.add(task.getId());
        }
    }

    private StubOrderService orderService;
    private RecordingTaskService taskService;
    private TaskStartupRunner runner;

    @BeforeEach
    public void setUp() {
        Map<String, String> configs = new HashMap<>();
        configs.put(SystemConfig.LITEMALL_ORDER_UNPAID, "30");
        SystemConfig.setConfigs(configs);

        orderService = new StubOrderService();
        taskService = new RecordingTaskService();
        runner = new TaskStartupRunner();
        ReflectionTestUtils.setField(runner, "orderService", orderService);
        ReflectionTestUtils.setField(runner, "taskService", taskService);
    }

    private static LitemallOrder unpaidOrder(int id, LocalDateTime addTime) {
        LitemallOrder order = new LitemallOrder();
        order.setId(id);
        order.setAddTime(addTime);
        return order;
    }

    @Test
    public void loadsAllUnpaidOrdersInBatches() {
        LocalDateTime now = LocalDateTime.now();
        for (int id = 1; id <= 250; id++) {
            // 前一半已过期（立即执行），后一半未过期（延时执行）
            orderService.unpaid.add(unpaidOrder(id, id <= 125 ? now.minusHours(2) : now));
        }

        runner.run(null);

        assertEquals(250, taskService.taskIds.size(), "全部未支付订单都应加入延时任务");
        assertEquals(250, new HashSet<>(taskService.taskIds).size(), "同一订单不应重复加入");
        assertEquals(Arrays.asList(0, 100, 200), orderService.requestedLastIds,
                "应按 id 游标分批查询，每批 " + PAGE_SIZE + " 条");
        assertTrue(taskService.taskIds.contains("OrderUnpaidTask-1"));
        assertTrue(taskService.taskIds.contains("OrderUnpaidTask-250"));
    }

    @Test
    public void stopsWhenTotalIsMultipleOfPageSize() {
        // 200 = 2 * PAGE_SIZE：若按页号遍历，分页合理化会让第 3 页重复返回最后一页而死循环
        LocalDateTime now = LocalDateTime.now();
        for (int id = 1; id <= 2 * PAGE_SIZE; id++) {
            orderService.unpaid.add(unpaidOrder(id, now));
        }

        runner.run(null);

        assertEquals(2 * PAGE_SIZE, taskService.taskIds.size());
        assertEquals(Arrays.asList(0, PAGE_SIZE, 2 * PAGE_SIZE), orderService.requestedLastIds,
                "最后一页已满时应再查一次空结果后结束");
    }

    @Test
    public void queryFailureDoesNotBreakStartup() {
        orderService.failure = new RuntimeException("Unknown column 'admin_remark' in 'field list'");

        assertDoesNotThrow(() -> runner.run(null), "启动恢复查询失败不应抛出异常阻断启动");
        assertTrue(taskService.taskIds.isEmpty());
        assertEquals(Collections.singletonList(0), orderService.requestedLastIds);
    }
}
