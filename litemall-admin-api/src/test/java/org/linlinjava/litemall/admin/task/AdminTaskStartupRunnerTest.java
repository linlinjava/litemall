package org.linlinjava.litemall.admin.task;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.task.Task;
import org.linlinjava.litemall.core.task.TaskService;
import org.linlinjava.litemall.db.domain.LitemallGrouponRules;
import org.linlinjava.litemall.db.service.LitemallGrouponRulesService;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动恢复进行中团购规则过期任务的健壮性契约：
 * 按 id 游标分批加载，查询异常只记录日志，不阻断应用启动。
 */
public class AdminTaskStartupRunnerTest {

    private static final int PAGE_SIZE = AdminTaskStartupRunner.PAGE_SIZE;

    private static class StubRulesService extends LitemallGrouponRulesService {
        final List<LitemallGrouponRules> rules = new ArrayList<>();
        final List<Integer> requestedLastIds = new ArrayList<>();
        final List<Short> requestedStatuses = new ArrayList<>();
        RuntimeException failure;

        @Override
        public List<LitemallGrouponRules> queryByStatusAfterId(Short status, int lastId, int limit) {
            requestedLastIds.add(lastId);
            requestedStatuses.add(status);
            if (failure != null) {
                throw failure;
            }
            return rules.stream()
                    .filter(rule -> rule.getId() > lastId)
                    .sorted(Comparator.comparing(LitemallGrouponRules::getId))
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

    private StubRulesService rulesService;
    private RecordingTaskService taskService;
    private AdminTaskStartupRunner runner;

    @BeforeEach
    public void setUp() {
        rulesService = new StubRulesService();
        taskService = new RecordingTaskService();
        runner = new AdminTaskStartupRunner();
        ReflectionTestUtils.setField(runner, "rulesService", rulesService);
        ReflectionTestUtils.setField(runner, "taskService", taskService);
    }

    private static LitemallGrouponRules rules(int id, LocalDateTime expireTime) {
        LitemallGrouponRules rule = new LitemallGrouponRules();
        rule.setId(id);
        rule.setExpireTime(expireTime);
        return rule;
    }

    @Test
    public void loadsAllActiveRulesInBatches() {
        LocalDateTime now = LocalDateTime.now();
        for (int id = 1; id <= 150; id++) {
            rulesService.rules.add(rules(id, id <= 75 ? now.minusHours(1) : now.plusHours(1)));
        }

        runner.run(null);

        assertEquals(150, taskService.taskIds.size(), "全部进行中的团购规则都应加入延时任务");
        assertEquals(Arrays.asList(0, 100), rulesService.requestedLastIds, "应按 id 游标分批查询");
        assertTrue(rulesService.requestedStatuses.stream().allMatch(GrouponConstant.RULE_STATUS_ON::equals),
                "只加载进行中的规则");
        assertTrue(taskService.taskIds.contains("GrouponRuleExpiredTask-1"));
        assertTrue(taskService.taskIds.contains("GrouponRuleExpiredTask-150"));
    }

    @Test
    public void stopsWhenTotalIsMultipleOfPageSize() {
        LocalDateTime now = LocalDateTime.now();
        for (int id = 1; id <= 2 * PAGE_SIZE; id++) {
            rulesService.rules.add(rules(id, now.plusHours(1)));
        }

        runner.run(null);

        assertEquals(2 * PAGE_SIZE, taskService.taskIds.size());
        assertEquals(Arrays.asList(0, PAGE_SIZE, 2 * PAGE_SIZE), rulesService.requestedLastIds,
                "最后一页已满时应再查一次空结果后结束");
    }

    @Test
    public void queryFailureDoesNotBreakStartup() {
        rulesService.failure = new IllegalStateException("数据库不可用");

        assertDoesNotThrow(() -> runner.run(null), "启动恢复查询失败不应抛出异常阻断启动");
        assertTrue(taskService.taskIds.isEmpty());
        assertEquals(Collections.singletonList(0), rulesService.requestedLastIds);
    }
}
