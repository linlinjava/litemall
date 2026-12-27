package org.linlinjava.litemall.core;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 异步执行契约：@Async 方法必须运行在有界线程池线程上，
 * 同步方法保持在调用线程执行。
 */
@H2SpringBootTest
public class AsyncTest {

    @Autowired
    private AsyncTask task;

    @Test
    public void asyncMethodRunsOnExecutorThread() throws InterruptedException {
        String callerThread = Thread.currentThread().getName();

        task.nonasyncMethod();
        assertEquals(callerThread, task.getCallerThreadName(), "同步方法应在调用线程执行");

        task.asyncMethod();
        assertTrue(task.awaitAsync(5, TimeUnit.SECONDS), "异步任务应在超时前完成");
        assertNotEquals(callerThread, task.getAsyncThreadName(), "异步方法不应占用调用线程");
        assertTrue(task.getAsyncThreadName().startsWith("litemall-async-"),
                "异步任务应运行在配置的有界线程池上");
    }
}