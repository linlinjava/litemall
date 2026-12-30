package org.linlinjava.litemall.admin.task;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.linlinjava.litemall.core.task.TaskService;
import org.linlinjava.litemall.db.domain.LitemallGrouponRules;
import org.linlinjava.litemall.db.service.LitemallGrouponRulesService;
import org.linlinjava.litemall.db.util.GrouponConstant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 启动时恢复进行中团购规则的过期任务。
 * <p>
 * 按 id 游标分批加载（每批 {@value #PAGE_SIZE} 条），避免一次性读入全部规则；
 * 加载过程任何异常只记录 ERROR 日志，不阻断应用启动。
 */
@Component
public class AdminTaskStartupRunner implements ApplicationRunner {
    private final Log logger = LogFactory.getLog(AdminTaskStartupRunner.class);

    /** 启动恢复每批加载条数 */
    static final int PAGE_SIZE = 100;

    @Autowired
    private LitemallGrouponRulesService rulesService;
    @Autowired
    private TaskService taskService;

    @Override
    public void run(ApplicationArguments args) {
        int lastId = 0;
        int total = 0;
        try {
            while (true) {
                List<LitemallGrouponRules> grouponRulesList =
                        rulesService.queryByStatusAfterId(GrouponConstant.RULE_STATUS_ON, lastId, PAGE_SIZE);
                if (grouponRulesList == null || grouponRulesList.isEmpty()) {
                    break;
                }
                for (LitemallGrouponRules grouponRules : grouponRulesList) {
                    lastId = grouponRules.getId();
                    schedule(grouponRules);
                }
                total += grouponRulesList.size();
                if (grouponRulesList.size() < PAGE_SIZE) {
                    break;
                }
            }
            if (total > 0) {
                logger.info("启动恢复团购规则过期任务完成，共 " + total + " 条");
            }
        } catch (Exception e) {
            // 启动恢复失败不应阻断应用启动：记录错误，已加入队列的任务仍会正常执行
            logger.error("启动恢复团购规则过期任务失败，已恢复 " + total + " 条（lastId=" + lastId + "），应用继续启动", e);
        }
    }

    private void schedule(LitemallGrouponRules grouponRules) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expire = grouponRules.getExpireTime();
        if (expire.isBefore(now)) {
            // 已经过期，则加入延迟队列立即执行
            taskService.addTask(new GrouponRuleExpiredTask(grouponRules.getId(), 0));
        } else {
            // 还没过期，到期时执行
            long delay = ChronoUnit.MILLIS.between(now, expire);
            taskService.addTask(new GrouponRuleExpiredTask(grouponRules.getId(), delay));
        }
    }
}
