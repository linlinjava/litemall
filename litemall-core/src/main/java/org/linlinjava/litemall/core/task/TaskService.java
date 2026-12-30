package org.linlinjava.litemall.core.task;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.stereotype.Component;
import javax.annotation.PostConstruct;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.Executors;

@Component
public class TaskService {
    private final Log logger = LogFactory.getLog(TaskService.class);
    private TaskService taskService;
    private DelayQueue<Task> delayQueue =  new DelayQueue<Task>();

    @PostConstruct
    private void init() {
        taskService = this;

        // 命名线程便于日志与线程dump定位；单线程串行执行延时任务
        Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "litemall-delay-task");
            thread.setDaemon(true);
            return thread;
        }).execute(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    Task task = null;
                    try {
                        task = delayQueue.take();
                        task.run();
                    } catch (Exception e) {
                        logger.error("延时任务执行失败，任务已出队不再重试，taskId=" + (task == null ? "null" : task.getId()), e);
                    }
                }
            }
        });
    }

    public void addTask(Task task){
        if(delayQueue.contains(task)){
            return;
        }
        delayQueue.add(task);
    }

    public void removeTask(Task task){
        delayQueue.remove(task);
    }

}
