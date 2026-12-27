package org.linlinjava.litemall.core;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.task.Task;
import org.linlinjava.litemall.core.task.TaskService;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 延时任务调度契约：任务按到期时间先后执行，零延时任务及时执行。
 * 使用 CountDownLatch 等待实际执行结果，替代固定时长盲等。
 */
@H2SpringBootTest
public class TaskTest {

    @Autowired
    private TaskService taskService;

    @Test
    public void tasksRunInDelayOrder() throws InterruptedException {
        List<String> order = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch latch = new CountDownLatch(3);

        taskService.addTask(new RecordingTask("late", 300, order, latch));
        taskService.addTask(new RecordingTask("early", 100, order, latch));
        taskService.addTask(new RecordingTask("middle", 200, order, latch));

        assertTrue(latch.await(5, TimeUnit.SECONDS), "全部延时任务应在超时前执行");
        assertEquals(Arrays.asList("early", "middle", "late"), order, "任务应按到期先后执行");
    }

    @Test
    public void zeroDelayTasksRunPromptly() throws InterruptedException {
        List<String> order = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch latch = new CountDownLatch(6);
        for (int i = 0; i < 6; i++) {
            taskService.addTask(new RecordingTask("task-" + i, 0, order, latch));
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS), "零延时任务应及时执行");
        assertEquals(6, order.size());
    }

    private static class RecordingTask extends Task {
        private final List<String> order;
        private final CountDownLatch latch;

        RecordingTask(String id, long delayInMilliseconds, List<String> order, CountDownLatch latch) {
            super(id, delayInMilliseconds);
            this.order = order;
            this.latch = latch;
        }

        @Override
        public void run() {
            order.add(getId());
            latch.countDown();
        }
    }
}