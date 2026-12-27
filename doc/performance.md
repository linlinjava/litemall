# 性能

## 1 小程序性能

## 2 VUE性能

## 3 Spring Boot性能

### 3.1 gzip压缩

在litemall-all模块中配置gzip压缩
```
server:
  compression:
    enabled: true
    min-response-size: 2048
    mime-types: application/javascript,text/css,application/json,application/xml,text/html,text/xml,text/plain
```

### 3.2 有界异步线程池

短信/邮件等异步通知使用显式配置的线程池（`AsyncConfig`）：核心 4 / 最大 8 / 队列 200，
拒绝策略 `CallerRunsPolicy`（背压到调用方而非丢弃任务），替代默认无上限执行器，
避免通知风暴耗尽线程资源；停机时等待在途任务完成（最长 60s）。

### 3.3 接口限流

内存令牌桶按可信客户端 IP 限速（`RateLimitFilter`）：普通接口默认 20 次/秒（突发 40），
登录/注册/验证码等敏感接口共享 10 次/分钟，超限返回 429，保护后端与数据库不被高频请求压垮。
阈值经 `litemall.security.rate-limit.*` 调整，详见 security.md 第 7 章。

### 3.4 优雅停机

`server.shutdown=graceful`：发布重启时先停收新请求，等待在途请求处理完成再关闭上下文，
避免请求被硬切断造成失败重试风暴；配套超时与容器宽限期见 security.md 第 7 章。

## 4 数据库性能

* Druid 连接池：初始 10 / 最大 50 / 最小空闲 10，`testWhileIdle` 空闲探活（60s 周期），
  开启 PreparedStatement 池化（每连接 20）；
* PageHelper 物理分页：列表查询全部走数据库分页，避免全表加载到内存。

## 5 其他