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

## 6 容量口径与性能基线

> 本章是容量评审的口径来源：数字、假设与推导都写出来，别人才能反驳。
> 其中「实测值」列在压测前一律为空，标注“待压测填入”，**不许用估算数字冒充实测**。
> 指标抓取：`/actuator/prometheus` 已暴露 Micrometer 自动指标（`http_server_requests_seconds_*`、
> `jvm_*`、`disk_*`、`executor_*` 等）；日志中已输出 traceId（`TraceIdFilter`，响应头 `X-Request-Id`），
> 可把一次请求的日志串起来。Druid 连接池指标未被 Spring Boot 2.7 自动绑定，`jdbc_connections_*` 不存在。

### 6.1 单实例假设

| 项 | 假设值 | 说明 |
|----|--------|------|
| 实例数 | 1 | 单实例部署（`litemall-all` 可执行 jar）。**不加第二个实例**：限流令牌桶、登录失败计数、短信频控、订单超时取消的 `DelayQueue`、`@Scheduled` 定时任务全部是进程内状态，多实例会各自计数、各自跑任务（重复取消/重复备份） |
| 规格 | 2 vCPU / 4 GB，JDK 8 | 需按实际机器核对 |
| 堆 | 约 1 GB（未显式设 `-Xmx`） | 无本地缓存（不引入 Redis），堆主要被请求对象与分页结果集占用 |
| 数据库 | MySQL 8，同机或同内网（RTT ≈ 1 ms） | — |
| 数据量 | 10 万用户 / 10 万订单 / 30 万订单明细 / 5 千商品 | 12 个月口径，库体量约 0.5–1.0 GB |
| 流量 | 日请求 16 万（DAU 2,000 × 均 80 次）；晚高峰均值约 9 QPS，峰值约 27 QPS | 设计峰值取 **100 QPS**（峰值 × 3 余量，含活动与爬虫） |
| 磁盘 | 建议 ≥ 20 GB | 日志封顶 `log` 2 GB + `error` 1 GB；数据 1 GB；每日 `DbJob.backup` dump 1 GB |

### 6.2 容量边界（对着 Druid 的 50 条连接算）

```
理论上限 = max-active / 单请求平均占用连接时长 = 50 / 0.03s ≈ 1,666 req/s
安全水位 30%  → 500 req/s
设计峰值 100 QPS → 占安全水位 20%、占理论上限 6%
```

| 单请求平均占连时长 | 理论天花板 | 与设计峰值 100 QPS 的关系 |
|---|---|---|
| 30 ms（假设常态） | 1,666 req/s | 余量 16 倍 |
| 300 ms（慢 10 倍） | 166 req/s | 仍高于设计峰值 |
| 500 ms | 100 req/s | 正好触顶 |
| 800 ms（如 `LIKE '%kw%'` 全表扫 + 深分页） | 62 req/s | 天花板低于设计峰值，开始排队 |

**结论：瓶颈不是 QPS，而是单请求占连时长。** 平均查询耗时恶化 16 倍，100 QPS 就能把
50 条连接吃满。所以首要信号是按 uri 的 P95（`http_server_requests_seconds_bucket`）与
MySQL 当前连接数（`SHOW STATUS LIKE 'Threads_connected'`），不是 CPU。

已识别 / 已处理的容量风险：

* `max-wait: 60000`（60 秒）是雪崩放大器：池满时请求在池上排最多 60 秒，Tomcat 默认
  200 线程会在 1 分钟内被占满，连 `/actuator/health` 都可能拿不到线程。
  方向：压测后考虑降到 3000–5000 ms 让池满快速失败，而不是无声排队。**当前未改，待压测数据。**
* 列表接口 `limit` 曾无上限：客户端传大值会把整表拉进堆。**已修复**——统一经 `PageUtil`
  钳制为 `limit ∈ [1, 100]`、`page ≥ 1`（`PageHelper.startPage` 全部走此入口）。
* 关键词搜索 `LIKE '%kw%' OR LIKE '%kw%'` 前置通配，无法走索引（`LitemallGoodsService`），
  商品量上来后是慢查询主要来源，属已知未改造项。

### 6.3 SLO 与基线（实测值待压测填入）

SLO 目标：

| SLI | SLO | 窗口 |
|-----|-----|------|
| 可用性 | ≥ 99.5% / 月 | 自然月 |
| 读接口（GET）P95 | ≤ 300 ms；首页 `/wx/home/index` ≤ 200 ms | 滚动 7 天 |
| 写接口（POST/PUT/PATCH/DELETE）P95 | ≤ 800 ms；下单 `/wx/order/submit` ≤ 500 ms | 滚动 7 天 |
| 未捕获异常（errno 502）占比 | ≤ 0.1% | 滚动 7 天 |
| 支付回调失败率 | ≤ 1% | 滚动 7 天 |
| 定时任务 | 4 个任务每日成功 ≥ 1 次、失败 0 次 | 每日 |
| 订单超时取消失败 | 0 次 / 日 | 每日 |

基线表（**实测值列在压测后回填**；压测脚本尚未入仓）：

| 场景 | 并发 | 吞吐（req/s） | P50 | P95 | P99 | 错误率 | 实测日期 / 环境 |
|------|------|--------------|-----|-----|-----|--------|----------------|
| 首页 `GET /wx/home/index` | 待定 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 |
| 商品列表 `GET /wx/goods/list` | 待定 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 |
| 商品搜索（关键词） | 待定 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 |
| 下单 `POST /wx/order/submit` | 1–5 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 | 待压测填入 |
| 连接池耗尽拐点（注入慢查询） | 待定 | 待压测填入 | — | — | — | 待压测填入 | 待压测填入 |

口径要求：

* **litemall 全部接口返回 HTTP 200 + `body.errno`**（未捕获异常也是 errno=502 的 200），
  只看 HTTP 状态码会得出「失败率 0%」的假结论；失败率必须按 errno 口径统计。
* 只报平均值视为无效，**至少给 P95**；每行必须写测试日期、机器规格与数据量；
* 压测前的空表就是空表——填“待压测填入”，不要写“预计 150ms”这种数字；
* 复测必须同环境、同数据量、同脚本，否则不可比。

### 6.4 慢查询采集方法

现状：`application-db.yml` 里 Druid 的 `filter.stat.enabled: false`、
`statViewServlet.enabled: false`，**Druid 自身不产出 SQL 统计**，所以慢 SQL 只能从
MySQL 侧拿，不要指望 Druid 监控页。

1. 开 MySQL 慢查询日志（阈值取 `long_query_time = 0.2`，比读 SLO 的 300 ms 更严一档，
   留出余量让问题在触 SLO 之前先被发现）：

   ```sql
   SET GLOBAL slow_query_log = ON;
   SET GLOBAL long_query_time = 0.2;
   SET GLOBAL log_queries_not_using_indexes = ON;
   SHOW VARIABLES LIKE 'slow_query_log_file';
   ```

   持久化写进 `my.cnf`（`slow_query_log` / `long_query_time` / `log_queries_not_using_indexes`），
   否则重启丢失。

2. 压测或晚高峰后聚合，取 Top N（`pt-query-digest` 或 `mysqldumpslow`）：

   ```bash
   pt-query-digest /var/log/mysql/slow.log | head -80
   mysqldumpslow -s t -t 10 /var/log/mysql/slow.log
   ```

3. 每条 Top SQL 用 `EXPLAIN` 确认：`type` 是否 `ref`/`range`（不是 `ALL`）、
   `rows` 是否与返回量同量级、`Extra` 是否含 `Using filesort` / `Using temporary`。
   核心交易表已补索引；`LIKE '%kw%'` 属已知无法走索引项。

4. 应用侧旁证（无需改代码）：`/actuator/prometheus` 中按 uri 的
   `http_server_requests_seconds_bucket` 抬升，同时 MySQL
   `SHOW STATUS LIKE 'Threads_connected'` 接近 max-active(50)，基本可判定为慢 SQL
   而非 GC 或外部调用慢。

### 6.5 扩容触发条件

| # | 触发条件 | 阈值 | 窗口 | 第一动作 |
|---|----------|------|------|----------|
| 1 | 读 P95 超 SLO | > 300 ms | 连续 10 min | 按 6.4 抓慢 SQL 补索引/改 SQL，**不是先升配置** |
| 2 | 写 P95 超 SLO | > 800 ms | 连续 10 min | 同上，优先看事务持有时间与行锁 |
| 3 | Druid 活跃连接 | ≥ 80% warn / ≥ 95% critical（40 / 48 条） | 5 min / 1 min | 查慢 SQL 与长事务 |
| 4 | 限流命中率 | > 2% | 连续 5 min | 判定是刷接口（安全事件）还是阈值过严 |
| 5 | 峰值 QPS | > 70 QPS（设计峰值 70%） | 连续 3 天 | 先压测定位，再**纵向**升规格 |
| 6 | 进程 CPU | > 0.8 | 连续 10 min | 纵向升规格 |
| 7 | 堆使用率 | > 85% | 连续 10 min | 查大结果集 / 泄漏 |
| 8 | 磁盘可用 | < 15%（20 GB 盘的 3 GB） | 10 min | 清归档日志 / 扩盘 / 缩短保留天数 |

扩容方式只有**纵向升规格**（CPU/内存/磁盘）。多实例不在本轮范围：前置条件是先把
限流令牌桶、登录锁定计数、短信频控、`DelayQueue` 延时任务、`@Scheduled` 定时任务
从进程内状态改为共享状态存储（需引入 Redis 等中间件，与当前约束冲突）。