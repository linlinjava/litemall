package org.linlinjava.litemall.core;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 异步行为测试助手：记录异步/同步方法的执行线程，供断言使用。
 */
@Service
public class AsyncTask {

    private final CountDownLatch latch = new CountDownLatch(1);
    private volatile String asyncThreadName;
    private volatile String callerThreadName;

    @Async
    public void asyncMethod() {
        asyncThreadName = Thread.currentThread().getName();
        latch.countDown();
    }

    public void nonasyncMethod() {
        callerThreadName = Thread.currentThread().getName();
    }

    public boolean awaitAsync(long timeout, TimeUnit unit) throws InterruptedException {
        return latch.await(timeout, unit);
    }

    public String getAsyncThreadName() {
        return asyncThreadName;
    }

    public String getCallerThreadName() {
        return callerThreadName;
    }
}