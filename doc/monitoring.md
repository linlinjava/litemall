# litemall 运行监控与告警机制说明

> 适用版本：当前 `master`（运行监控、告警与 Webhook 已合入）。
> 本文只描述**当前已落地**的实现；已下线的「最近 1 / 5 分钟增量」不在此列。

## 目录

1. [总览](#1-总览)
2. [指标采集](#2-指标采集)
3. [读取通道：面板接口与 Prometheus](#3-读取通道面板接口与-prometheus)
4. [告警机制](#4-告警机制)
5. [Webhook 主动提醒](#5-webhook-主动提醒)
6. [前端「运行监控」页面](#6-前端运行监控页面)
7. [配置项清单](#7-配置项清单)
8. [排障手册](#8-排障手册)
9. [已知限制与取舍](#9-已知限制与取舍)
10. [代码与测试索引](#10-代码与测试索引)

---

## 1. 总览

整套机制按**单实例部署**设计：不引入 Prometheus / Grafana 服务端、不加缓存、不新增第三方依赖，
指标与告警状态全部保存在应用进程内存中；采集复用已有的 Micrometer（`micrometer-registry-prometheus`）。

<svg style="max-width:100%;height:auto" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1200 820" width="1200" height="820" font-family="'Microsoft YaHei','PingFang SC','Hiragino Sans GB','Noto Sans SC',system-ui,sans-serif">
  <defs>
    <marker id="arr-slate" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#64748B"/>
    </marker>
    <marker id="arr-blue" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#2563EB"/>
    </marker>
    <marker id="arr-orange" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#C2410C"/>
    </marker>
  </defs>
  <rect width="1200" height="820" fill="#FFFFFF"/>
  <!-- 标题 -->
  <text x="60" y="46" font-size="22" font-weight="700" fill="#0F172A">运行监控与告警 · 整体链路</text>
  <text x="60" y="70" font-size="13" fill="#64748B">单实例部署 · 进程内只读 · 不引入 Prometheus / Grafana 服务端、不落库、不新增第三方依赖</text>
  <!-- ① 指标来源 -->
  <text x="60" y="110" font-size="12.5" font-weight="700" fill="#475569" letter-spacing="1">① 指标来源</text>
  <!-- 来源 A：业务代码 -->
  <rect x="60" y="124" width="344" height="112" rx="12" fill="#EFF6FF" stroke="#BFDBFE" stroke-width="1.4"/>
  <text x="82" y="154" font-size="15" font-weight="700" fill="#1D4ED8">业务代码埋点</text>
  <text x="82" y="180" font-size="12.5" fill="#334155">LitemallMetrics 静态门面 → BusinessMetrics</text>
  <text x="82" y="199" font-size="12.5" fill="#334155">6 个 Counter：下单 / 支付回调 / 退款 /</text>
  <text x="82" y="218" font-size="12.5" fill="#334155">超时取消 / 限流拒绝 / 定时任务</text>
  <!-- 来源 B：Spring Boot 自动配置 -->
  <rect x="428" y="124" width="344" height="112" rx="12" fill="#F8FAFC" stroke="#CBD5E1" stroke-width="1.4"/>
  <text x="450" y="154" font-size="15" font-weight="700" fill="#0F172A">Spring Boot 自动配置</text>
  <text x="450" y="180" font-size="12.5" fill="#334155">JVM · 进程 · 系统（堆 / GC / 线程 / 磁盘）</text>
  <text x="450" y="199" font-size="12.5" fill="#334155">HTTP Timer + SLO 分桶 → P95 / P99</text>
  <text x="450" y="218" font-size="12.5" fill="#334155">Tomcat 线程（MBean）· 异步线程池</text>
  <!-- 来源 C：Druid -->
  <rect x="796" y="124" width="344" height="112" rx="12" fill="#FAF5FF" stroke="#E9D5FF" stroke-width="1.4"/>
  <text x="818" y="154" font-size="15" font-weight="700" fill="#6D28D9">DruidPoolMetrics</text>
  <text x="818" y="180" font-size="12.5" fill="#334155">Druid 连接池 Gauge（自建绑定）</text>
  <text x="818" y="199" font-size="12.5" fill="#334155">jdbc.connections.active / idle / max / min</text>
  <text x="818" y="218" font-size="12.5" fill="#334155">druid.pool.wait_threads</text>
  <!-- 箭头：来源 → 注册表 -->
  <line x1="232" y1="236" x2="232" y2="282" stroke="#64748B" stroke-width="1.6" marker-end="url(#arr-slate)"/>
  <line x1="600" y1="236" x2="600" y2="282" stroke="#64748B" stroke-width="1.6" marker-end="url(#arr-slate)"/>
  <line x1="968" y1="236" x2="968" y2="282" stroke="#64748B" stroke-width="1.6" marker-end="url(#arr-slate)"/>
  <text x="612" y="268" font-size="11.5" fill="#64748B">Counter / Timer / Gauge</text>
  <!-- ② MeterRegistry -->
  <rect x="60" y="286" width="1080" height="66" rx="14" fill="#1E293B"/>
  <text x="600" y="313" font-size="17" font-weight="700" fill="#FFFFFF" text-anchor="middle">MeterRegistry（Micrometer）</text>
  <text x="600" y="337" font-size="12" fill="#94A3B8" text-anchor="middle">进程内内存注册表 · 单一事实来源 · 标签有界（不含 userId / orderId / IP）</text>
  <!-- 箭头：注册表 → 三条通道 -->
  <line x1="232" y1="352" x2="232" y2="416" stroke="#64748B" stroke-width="1.6" marker-end="url(#arr-slate)"/>
  <line x1="600" y1="352" x2="600" y2="416" stroke="#64748B" stroke-width="1.6" marker-end="url(#arr-slate)"/>
  <line x1="968" y1="352" x2="968" y2="416" stroke="#C2410C" stroke-width="1.6" marker-end="url(#arr-orange)"/>
  <text x="60" y="400" font-size="12.5" font-weight="700" fill="#475569" letter-spacing="1">② 读取通道</text>
  <!-- 通道 A：Prometheus -->
  <rect x="60" y="420" width="344" height="104" rx="12" fill="#F8FAFC" stroke="#CBD5E1" stroke-width="1.4"/>
  <text x="82" y="450" font-size="15" font-weight="700" fill="#0F172A">/actuator/prometheus</text>
  <text x="82" y="478" font-size="12.5" fill="#334155">Prometheus 文本格式（scrape 抓取）</text>
  <text x="82" y="497" font-size="12.5" fill="#334155">内网 Prometheus 抓取（可选）</text>
  <text x="82" y="516" font-size="12.5" fill="#334155">nginx 只放行 /actuator/health</text>
  <text x="232" y="546" font-size="11.5" fill="#64748B" text-anchor="middle">可选通道：不部署 Prometheus 不影响面板与告警</text>
  <!-- 通道 B：只读接口 + 页面 -->
  <rect x="428" y="420" width="344" height="84" rx="12" fill="#F8FAFC" stroke="#CBD5E1" stroke-width="1.4"/>
  <text x="450" y="450" font-size="15" font-weight="700" fill="#0F172A">AdminMonitorController</text>
  <text x="450" y="474" font-size="12.5" fill="#334155">GET /admin/monitor/metrics</text>
  <text x="450" y="493" font-size="12.5" fill="#334155">Shiro 保护：管理员登录即可，无额外权限点</text>
  <line x1="600" y1="504" x2="600" y2="522" stroke="#64748B" stroke-width="1.6" marker-end="url(#arr-slate)"/>
  <text x="612" y="519" font-size="11" fill="#2563EB">← alerts 快照由告警服务注入</text>
  <rect x="428" y="526" width="344" height="84" rx="12" fill="#EFF6FF" stroke="#BFDBFE" stroke-width="1.4"/>
  <text x="450" y="556" font-size="15" font-weight="700" fill="#1D4ED8">运行监控页面</text>
  <text x="450" y="580" font-size="12.5" fill="#334155">系统管理 → 运行监控 · 默认 10 秒轮询</text>
  <text x="450" y="599" font-size="12.5" fill="#334155">页面隐藏时暂停，回前台补拉；失败保留上次数据</text>
  <!-- 通道 C：告警服务 -->
  <rect x="796" y="420" width="344" height="84" rx="12" fill="#FFF7ED" stroke="#FDBA74" stroke-width="1.4"/>
  <text x="818" y="450" font-size="15" font-weight="700" fill="#9A3412">MonitorAlertService</text>
  <text x="818" y="474" font-size="12.5" fill="#334155">@Scheduled 每 60 秒一轮（首轮延迟 60 秒）</text>
  <text x="818" y="493" font-size="12.5" fill="#334155">MonitorAlertEvaluator：10 条规则（6 计数 + 4 水位）</text>
  <line x1="968" y1="504" x2="968" y2="520" stroke="#C2410C" stroke-width="1.6" marker-end="url(#arr-orange)"/>
  <!-- 状态机与快照 -->
  <rect x="796" y="524" width="344" height="88" rx="12" fill="#FFF7ED" stroke="#FDBA74" stroke-width="1.4"/>
  <text x="818" y="554" font-size="15" font-weight="700" fill="#9A3412">状态机与快照</text>
  <text x="818" y="580" font-size="12.5" fill="#334155">按 rule 去重 · 保留 since · 级别变化仅记日志</text>
  <text x="818" y="599" font-size="12.5" fill="#334155">alerts() 不可变快照 → 监控接口 alerts 字段</text>
  <!-- 虚线：快照注入控制器 -->
  <polyline points="796,568 784,568 784,462 775,462" fill="none" stroke="#2563EB" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#arr-blue)"/>
  <!-- 箭头：状态机 → Webhook -->
  <line x1="968" y1="612" x2="968" y2="628" stroke="#C2410C" stroke-width="1.6" marker-end="url(#arr-orange)"/>
  <!-- Webhook -->
  <rect x="796" y="632" width="344" height="84" rx="12" fill="#F8FAFC" stroke="#CBD5E1" stroke-width="1.4" stroke-dasharray="6 4"/>
  <text x="818" y="662" font-size="15" font-weight="700" fill="#0F172A">AlertWebhookNotifier（默认关闭）</text>
  <text x="818" y="686" font-size="12.5" fill="#334155">webhook-url 为空 → 直接返回，不入队、不建线程</text>
  <text x="818" y="705" font-size="12.5" fill="#334155">异步单线程队列（容量 100）· 失败记 WARN 不重试</text>
  <line x1="968" y1="716" x2="968" y2="734" stroke="#C2410C" stroke-width="1.6" marker-end="url(#arr-orange)"/>
  <text x="980" y="730" font-size="11" fill="#64748B">POST · 连接 / 读取各 3 秒超时</text>
  <!-- 企微 / 钉钉 -->
  <rect x="796" y="738" width="344" height="40" rx="20" fill="#FFFFFF" stroke="#FDBA74" stroke-width="1.4"/>
  <text x="968" y="763" font-size="13" font-weight="600" fill="#9A3412" text-anchor="middle">企业微信 / 钉钉群机器人（钉钉可选加签）</text>
  <!-- 设计原则 -->
  <rect x="60" y="640" width="712" height="138" rx="12" fill="#F8FAFC" stroke="#E2E8F0" stroke-width="1.4"/>
  <text x="84" y="670" font-size="14" font-weight="700" fill="#0F172A">三条设计原则</text>
  <circle cx="90" cy="694" r="3.5" fill="#2563EB"/>
  <text x="104" y="699" font-size="12.5" fill="#334155"><tspan font-weight="700" fill="#1D4ED8">进程内只读</tspan>：面板接口直读注册表与告警快照，不查数据库、不写时序库</text>
  <circle cx="90" cy="724" r="3.5" fill="#C2410C"/>
  <text x="104" y="729" font-size="12.5" fill="#334155"><tspan font-weight="700" fill="#9A3412">告警与展示分离</tspan>：告警只由服务每 60 秒评估一次，页面与 Prometheus 只读快照</text>
  <circle cx="90" cy="754" r="3.5" fill="#64748B"/>
  <text x="104" y="759" font-size="12.5" fill="#334155"><tspan font-weight="700" fill="#0F172A">外部推送默认关闭</tspan>：未配置 webhook-url 时只记日志并在面板展示，不发请求、不起线程</text>
</svg>

> 图 1：运行监控与告警整体链路。实线为数据 / 调用流向，蓝色虚线为告警快照注入监控接口。

三条设计原则：

- **进程内只读**：面板接口直读 `MeterRegistry` 与告警快照，不做数据库查询、不写时序库。
- **告警与展示分离**：告警只由 `MonitorAlertService` 每 60 秒评估一次，面板只是展示快照。
- **外部推送默认关闭**：不配置 `webhook-url` 时告警只记应用日志并在面板展示，不发请求、不起线程。

---

## 2. 指标采集

### 2.1 指标来源一览

| 类别 | 指标 | 来源 |
|---|---|---|
| 业务计数 | 6 个 `litemall_*_total` Counter | `BusinessMetrics` + 静态门面 `LitemallMetrics` |
| JVM / 进程 / 系统 | `jvm.memory.*`、`jvm.threads.*`、`jvm.gc.pause`、`process.uptime`、`process.cpu.usage`、`system.cpu.*`、`disk.free/total` | Spring Boot Actuator 自动装配 |
| HTTP 请求 | `http.server.requests` Timer（含 SLO 直方图桶） | Spring Boot MVC 自动埋点 + 配置分桶 |
| 数据库连接池 | `jdbc.connections.*`、`druid.pool.wait_threads` | `DruidPoolMetrics`（自建 Gauge） |
| Tomcat 线程 | `tomcat.threads.busy/current/config.max` | Spring Boot 自动装配（需开启 MBean 注册） |
| 异步线程池 | `executor.active/queued/pool.size/pool.max` | Spring Boot 自动装配（Micrometer 绑定） |

### 2.2 业务计数器（6 个）

| 指标名 | 标签 | 记录位置 | 标签取值 |
|---|---|---|---|
| `litemall_order_submit_total` | `result` | `WxOrderController.submit` | `success` / `rejected` / `error` |
| `litemall_pay_notify_total` | `result` | `WxOrderController.payNotify` | `success` / `fail` |
| `litemall_refund_total` | `result` | `AdminOrderController.refund`、`AdminAftersaleController.refund` | `success` / `fail` |
| `litemall_order_timeout_cancel_total` | `result` | `OrderUnpaidTask`（延迟队列超时取消） | `success` / `skipped` / `error` |
| `litemall_rate_limit_rejected_total` | `rule` | `RateLimitFilter` | `global` / `sensitive` |
| `litemall_scheduled_job_total` | `task`、`result` | `OrderJob`、`CouponJob`、`DbJob` | `task`：`order_unconfirm` / `order_comment` / `coupon_expired` / `db_backup`；`result`：`success` / `fail` |

约定：

- **调用方式**：业务代码只写一行 `LitemallMetrics.xxx(...)`（`x = orderSubmit / payNotify / refund / orderTimeoutCancel / rateLimited / scheduledJob`）。
  `BusinessMetrics` 在容器启动完成（`@PostConstruct`）后绑定到静态门面，销毁时解绑；未绑定、注册表缺失或指标名未知时全部安全 no-op，不影响业务链路。
- **启动预注册**：启动时把全部标签组合以 0 值注册，首笔业务发生前面板与 Prometheus 就能看到 0，不会出现「指标消失」。
- **标签有界**：只用 `result` / `rule` / `task` 三种有限取值，不带 `userId`、`orderId`、IP 等无界维度，指标基数可控。
- **累计语义**：所有 Counter 都是进程启动以来累计值，重启归零。
- **HTTP 状态码口径**：litemall 业务失败也返回 HTTP 200 + body `errno`，所以业务成功率只能看这些 Counter 的 `result` 标签，不能看 HTTP 状态码。

### 2.3 JVM / 进程 / 系统

| 指标 | 含义 | 面板/告警里的用法 |
|---|---|---|
| `process.uptime` | 进程运行秒数 | 运行时长 |
| `jvm.memory.used{area=heap}` / `jvm.memory.max{area=heap}` | 堆已用 / 堆上限 | 堆内存使用率（告警 `heap_high`） |
| `jvm.threads.live/peak/daemon` | 存活 / 峰值 / 守护线程数 | 线程卡 |
| `jvm.gc.pause`（Timer） | GC 次数与累计暂停毫秒 | 「GC 累计 N 次 · 暂停 X ms」 |
| `process.cpu.usage` / `system.cpu.usage` | 进程 / 系统 CPU 使用率（0–1） | 摘要栏百分比 |
| `system.cpu.count` | CPU 核数 | 摘要栏 |
| `disk.free` / `disk.total` | 磁盘可用 / 总量（字节） | 摘要栏 + 告警 `disk_low` |

### 2.4 HTTP 请求指标与 P95 / P99

- 原始指标：`http.server.requests` Timer，携带 `uri`（路由模板）、`method`、`status`、`outcome` 等标签。
- 三份 `application.yml` 都配置了 SLO 分桶：

  ```yaml
  management.metrics.distribution.slo.http.server.requests: 10ms,25ms,50ms,100ms,200ms,300ms,500ms,800ms,1s,2s,5s
  ```

  Micrometer 因此为每个 Timer 产出 11 个有限桶（≤10ms … ≤5s）加一个 `+Inf` 桶，Prometheus 抓取时体现为 `http_server_requests_seconds_bucket{le="..."}`。

- `HttpMetricsAggregator.aggregate()` 把同一指标名下按 `uri / method / status` 拆分的多个 Timer 合并：

  | 字段 | 口径 |
  |---|---|
  | `total` | 所有 Timer 的 `count` 之和 |
  | `errors5xx` / `errors4xx` | `status` 以 `5` / `4` 开头的请求数之和 |
  | `byUri[]` | 按 `uri + method` 分组，按请求数降序（再按 `uri`、`method` 升序），**最多 20 条** |
  | 组内 `count`、`errors5xx` | 同上口径，仅限该组 |
  | 组内 `avgMillis` | 总耗时（毫秒）/ 请求数，保留 1 位小数 |
  | `p95Millis` / `p99Millis` | 见下 |

- **分位算法（最近秩法 + 桶上界）**：
  1. 把各 Timer 的 `histogramCounts()`（累计计数、单位秒）按桶上界（换算成毫秒）跨 `status` 求和；
  2. 目标 `rank = p × total`（p = 0.95 或 0.99）；
  3. 取「累计计数首次 ≥ rank」的桶上界作为分位值；若所有桶都不足，则用最大桶上界；
  4. 没有任何桶数据（未配置 SLO / 直方图）或总数为 0 时返回 `0`，前端按 `-` 显示。

- 因此 P95/P99 是**桶精度的近似值**（等于某个桶上界），不是精确分位，低端粒度较粗（10ms 起）。

### 2.5 Druid 连接池指标

`DruidPoolMetrics` 是 `@Component`，构造时通过 `ObjectProvider<DruidDataSource>` 收集容器里的 Druid 数据源并绑定 5 个 Gauge：

| 指标名 | 取值方法 | 含义 |
|---|---|---|
| `jdbc.connections.active` | `getActiveCount()` | 活跃连接数 |
| `jdbc.connections.idle` | `getPoolingCount()` | 池中空闲连接数（实际可用） |
| `jdbc.connections.max` | `getMaxActive()` | 最大连接数 |
| `jdbc.connections.min` | `getMinIdle()` | 最小空闲连接数 |
| `druid.pool.wait_threads` | `getWaitThreadCount()` | 正在等待获取连接的线程数 |

细节：

- 每个 Gauge 带 `name` 标签（取 `DruidDataSource.getName()`，为空时用 `druid`；多个数据源同名时追加 `-2`、`-3`）。
- `Gauge.builder(...).strongReference(true)` 强引用数据源，避免被 GC 后指标变 `NaN`。
- 只调用 getter，不触发连接池初始化；同一实例按「池名 + 指标名」去重，重复 `bind()` 幂等。
- 注册表或数据源缺失（如 core 模块轻量单测）时整体 no-op。
- Spring Boot 2.7 不会自动绑定 Druid，这 5 个 Gauge 是手工注册的。

### 2.6 Tomcat 线程与异步线程池

- Tomcat 线程指标依赖 MBean 注册，三份配置均已显式开启：`server.tomcat.mbeanregistry.enabled: true`。
  开启后产出 `tomcat.threads.busy`（忙碌线程）、`tomcat.threads.current`（当前线程）、`tomcat.threads.config.max`（线程上限）。
- 异步线程池（`ThreadPoolTaskExecutor` 等）由 Boot 自动绑定 `executor.active` / `executor.queued` / `executor.pool.size` / `executor.pool.max`，面板按 `name` 标签聚合展示。

---

## 3. 读取通道：面板接口与 Prometheus

### 3.1 管理后台只读接口 `GET /admin/monitor/metrics`

- **鉴权**：Shiro 过滤链 `/admin/** = authc`，必须管理员登录；**不设独立权限点**（与首页看板一致，任何已登录后台账号可见）。
- **请求**：无参数、只读；响应是 litemall 统一包装 `{errno, errmsg, data}`，`data` 字段如下。
- **实现**：`AdminMonitorController` + `HttpMetricsAggregator`，每次请求只遍历内存里的 Meter 与告警快照，不查库。

| `data` 字段 | 类型 | 含义 |
|---|---|---|
| `serverTime` | long | 服务器当前时间（毫秒） |
| `uptimeSeconds` | long | 进程运行时长 |
| `heapUsedBytes` / `heapMaxBytes` | long | 堆已用 / 上限；上限 ≤0 时回退为已用值 |
| `threadsLive` / `threadsPeak` / `threadsDaemon` | long | JVM 线程 |
| `cpuCount` | long | CPU 核数 |
| `processCpuUsage` / `systemCpuUsage` | double | 0–1 |
| `gcPauseMillis` / `gcCount` | long | 累计 GC 暂停与次数 |
| `diskFreeBytes` / `diskTotalBytes` | long | 磁盘可用 / 总量 |
| `alerts` | array | 当前生效告警快照（见 4.4），critical 在前、再按 `rule` 升序 |
| `dbPool` | object | `active` / `idle` / `maxActive` / `minIdle` / `waitThreadCount`；同名 Gauge **跨池求和** |
| `tomcat` | object | `busyThreads` / `currentThreads` / `maxThreads` |
| `business` | object | 6 类业务计数的累计值（结构见下） |
| `http` | object | `total` / `errors5xx` / `errors4xx` / `p95Millis` / `p99Millis` / `byUri[]` |
| `executors` | array | `name` / `active` / `queued` / `poolSize` / `maxPoolSize` |

`business` 的固定结构（顺序固定，缺失一律补 0）：

```json
{
  "orderSubmit": { "success": 0, "rejected": 0, "error": 0 },
  "payNotify": { "success": 0, "fail": 0 },
  "refund": { "success": 0, "fail": 0 },
  "orderTimeoutCancel": { "success": 0, "skipped": 0, "error": 0 },
  "rateLimitRejected": { "global": 0, "sensitive": 0 },
  "scheduledJob": [
    { "task": "order_unconfirm", "success": 0, "fail": 0 },
    { "task": "order_comment", "success": 0, "fail": 0 },
    { "task": "coupon_expired", "success": 0, "fail": 0 },
    { "task": "db_backup", "success": 0, "fail": 0 }
  ]
}
```

降级行为：

- 容器里没有 `MeterRegistry`（轻量单测等）：所有指标返回 0 / 空数组，结构不变；
- 没有 `MonitorAlertService`：`alerts` 返回 `[]`；
- 不记录业务日志，不抛异常；`NaN` / `Infinity` 的 Gauge 按 0 处理。

### 3.2 `/actuator/prometheus`（与外部监控系统对接）

- 暴露范围：`management.endpoints.web.exposure.include: health,prometheus`，`health` 只回 UP/DOWN（`show-details: never`），其余端点（`env` / `beans` / `heapdump` 等）不暴露。
- 公共标签：`management.metrics.tags.application: litemall`（三份生产配置均为 `litemall`）。
- 该端点**无应用层鉴权**（Shiro 不覆盖 actuator，限流过滤器也豁免 `/actuator/`），安全完全依赖网络隔离：
  - 应用端口 8080 只对内网 / 本机开放；公网入口只留 nginx 80/443；
  - `doc/conf/nginx.conf` 仅放行 `/actuator/health`，其余 `/actuator/` 一律 `deny all`；
  - 容器部署时 compose 的 `8080:8080` 默认绑定 0.0.0.0，同机反向代理场景建议改为 `127.0.0.1:8080:8080`。
- Prometheus 抓取示例（内网直连应用端口）：

  ```yaml
  scrape_configs:
    - job_name: litemall
      metrics_path: /actuator/prometheus
      static_configs:
        - targets: ['<应用内网地址>:8080']
  ```

---

## 4. 告警机制

### 4.1 评估循环

- 由 `MonitorAlertService` 承载：`@Scheduled(initialDelay = 60000, fixedDelay = 60000)`。
  - **首次延迟 60 秒**，避开启动抖动；
  - **fixedDelay**：上一轮结束后再等 60 秒，两轮间隔 ≥ 60 秒；
  - 进程启动后的前 60 秒没有任何告警。
- `evaluate()` 为 `synchronized`，只做内存指标读取与状态机更新，不做网络 I/O；
  Webhook 推送在状态与快照更新完成后交给异步队列（见第 5 节），不占用调度线程。
- Spring 的 `@Scheduled` 使用默认单线程调度器（未配置 `spring.task.scheduling.pool.size`），同线程还跑 `CouponJob`、`OrderJob`、`DbJob`；
  正因推送已异步化，`evaluate()` 本身耗时在毫秒级，不会拖慢这些定时任务。
- 对外快照 `alerts()` 返回 `volatile` 不可变列表，读路径无需加锁；`MeterRegistry` 缺失时 `evaluate()` 为 no-op、`alerts()` 恒为空。

### 4.2 评估模型

`MonitorAlertEvaluator` 只负责「按当前指标算出满足条件的候选」，返回 `Map<rule, AlertCandidate>`；
`AlertCandidate` 字段：`rule`、`severity`（`critical` / `warning`）、`message`、`value`、`threshold`。

规则分两类：

| 类型 | 判断方式 | 首次触发时机 |
|---|---|---|
| **计数类**（6 条） | 每轮读取 Counter 累计值，与上一轮做差；差值 ≤0 视为 0；**首轮只记基线**，不产生告警 | 最早第 2 轮（约启动后 120 秒） |
| **水位类**（4 条） | 读当前 Gauge，算比值或判断绝对值；依赖的指标缺失（上限 ≤0）则跳过该规则 | 第 1 轮（约启动后 60 秒）即可 |

### 4.3 规则清单（10 条）

| 规则 | 级别 | 触发条件 | 判定依据 | 消息示例 |
|---|---|---|---|---|
| `pay_notify_fail` | critical | 支付回调失败增量 ≥ 1 | `litemall_pay_notify_total{result=fail}` 两轮差值 | `支付回调失败 2 次` |
| `refund_fail` | warning | 退款失败增量 ≥ 1 | `litemall_refund_total{result=fail}` | `退款失败 1 次` |
| `order_submit_error` | warning | 下单系统错误增量 ≥ 1 | `litemall_order_submit_total{result=error}` | `下单系统错误 1 次` |
| `order_timeout_cancel_error` | warning | 订单超时取消失败增量 ≥ 1 | `litemall_order_timeout_cancel_total{result=error}` | `订单超时取消失败 3 次` |
| `scheduled_job_fail` | critical | 4 个定时任务失败增量合计 ≥ 1 | `litemall_scheduled_job_total{result=fail}` 按 `task` 分别取差后求和 | `定时任务失败 1 次：db_backup`（多个任务用 `, ` 连接） |
| `rate_limit_spike` | warning | 限流拒绝增量 ≥ 100 次/分钟 | `litemall_rate_limit_rejected_total`（不区分 `rule` 标签求和） | `限流拒绝 150 次（阈值 100 次/分钟）` |
| `db_pool_saturation` | warning | 使用率 = `active / maxActive` ≥ 0.80 | `jdbc.connections.active` 与 `jdbc.connections.max`（跨池求和） | `数据库连接池使用率 0.84（活跃 42/50，等待线程 0）` |
| `db_pool_saturation` | critical | 使用率 ≥ 0.95 **或** `wait_threads > 0` | 再加 `druid.pool.wait_threads` | 同上，活跃 48/50 或等待线程 2 |
| `heap_high` | warning | 堆使用率 ≥ 0.85 | `jvm.memory.used` / `jvm.memory.max`（`area=heap`） | `JVM 堆内存使用率 0.88（已用 1802 MB / 上限 2048 MB）` |
| `heap_high` | critical | 堆使用率 ≥ 0.95 | 同上 | `JVM 堆内存使用率 0.96（已用 1966 MB / 上限 2048 MB）` |
| `disk_low` | warning | 磁盘剩余比例 ≤ 0.20 | `disk.free / disk.total` | `磁盘剩余空间比例 0.18（可用 18.2 GB / 总计 100 GB）` |
| `disk_low` | critical | 磁盘剩余比例 ≤ 0.10 | 同上 | `磁盘剩余空间比例 0.08（可用 8.1 GB / 总计 100 GB）` |
| `tomcat_threads_high` | warning | 线程使用率 = `busy / max` ≥ 0.80 | `tomcat.threads.busy` 与 `tomcat.threads.config.max` | `Tomcat 工作线程使用率 0.83（忙碌 166/200）` |
| `tomcat_threads_high` | critical | 线程使用率 ≥ 0.95 | 同上 | `Tomcat 工作线程使用率 0.96（忙碌 192/200）` |

补充说明：

- 阈值是 `MonitorAlertEvaluator` 里的常量：`RATE_LIMIT_THRESHOLD = 100`、`DB_POOL_WARN/CRITICAL = 0.80/0.95`、`HEAP_* = 0.85/0.95`、`DISK_* = 0.20/0.10`、`TOMCAT_* = 0.80/0.95`；**调整需改代码重新发布**。
- 计数类规则的「增量」是**相邻两轮评估的累计值之差**（不是滑动 1 分钟窗口）；计数器被重置（差值为负）时按 0 处理。
- 水位类的 `value` 保留 2 位小数；`threshold` 为触发该级别所用的阈值。
  例外：`db_pool_saturation` 因 `wait_threads > 0` 直接判 critical 时，`threshold` 仍记为 `0.95`（仅展示字段，不影响级别与文案）。
- 计数类与水位类的 `value` / `threshold` 都会随每轮评估刷新到最新值。

### 4.4 状态机：出现、持续、升级、恢复

<svg style="max-width:100%;height:auto" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1200 410" width="1200" height="410" font-family="'Microsoft YaHei','PingFang SC','Hiragino Sans GB','Noto Sans SC',system-ui,sans-serif">
  <defs>
    <marker id="arr-red" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#DC2626"/>
    </marker>
    <marker id="arr-green" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#16A34A"/>
    </marker>
    <marker id="arr-slate" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#64748B"/>
    </marker>
    <marker id="arr-axis" viewBox="0 0 10 10" refX="8.5" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0,0 L10,5 L0,10 z" fill="#94A3B8"/>
    </marker>
  </defs>
  <rect width="1200" height="410" fill="#FFFFFF"/>
  <!-- 标题 -->
  <text x="60" y="30" font-size="15" font-weight="700" fill="#0F172A">告警生命周期：每 60 秒评估一轮，按 rule 去重</text>
  <!-- 时间轴 -->
  <line x1="60" y1="96" x2="1140" y2="96" stroke="#94A3B8" stroke-width="1.4" marker-end="url(#arr-axis)"/>
  <rect x="64" y="60" width="252" height="48" rx="10" fill="#FFFFFF" stroke="#CBD5E1" stroke-width="1.3"/>
  <text x="190" y="79" font-size="12.5" font-weight="700" fill="#0F172A" text-anchor="middle">t = 0 · 进程启动</text>
  <text x="190" y="97" font-size="11.5" fill="#64748B" text-anchor="middle">无 active 记录，首轮前没有任何告警</text>
  <rect x="324" y="60" width="252" height="48" rx="10" fill="#FFFFFF" stroke="#FDBA74" stroke-width="1.3"/>
  <text x="450" y="79" font-size="12.5" font-weight="700" fill="#9A3412" text-anchor="middle">第 1 轮 · 约 60 秒</text>
  <text x="450" y="97" font-size="11.5" fill="#64748B" text-anchor="middle">水位类可触发；计数类只记基线</text>
  <rect x="584" y="60" width="252" height="48" rx="10" fill="#FFFFFF" stroke="#FDBA74" stroke-width="1.3"/>
  <text x="710" y="79" font-size="12.5" font-weight="700" fill="#9A3412" text-anchor="middle">第 2 轮 · 约 120 秒</text>
  <text x="710" y="97" font-size="11.5" fill="#64748B" text-anchor="middle">计数类首次可判定（相邻两轮差值）</text>
  <rect x="844" y="60" width="252" height="48" rx="10" fill="#FFFFFF" stroke="#CBD5E1" stroke-width="1.3"/>
  <text x="970" y="79" font-size="12.5" font-weight="700" fill="#0F172A" text-anchor="middle">之后每 60 秒一轮</text>
  <text x="970" y="97" font-size="11.5" fill="#64748B" text-anchor="middle">fixedDelay：上一轮结束再等 60 秒</text>
  <!-- 状态：未生效 -->
  <rect x="60" y="180" width="220" height="150" rx="14" fill="#F8FAFC" stroke="#CBD5E1" stroke-width="1.5"/>
  <text x="170" y="222" font-size="15" font-weight="700" fill="#0F172A" text-anchor="middle">未生效</text>
  <text x="170" y="244" font-size="11.5" fill="#64748B" text-anchor="middle">（无 active 记录）</text>
  <text x="170" y="274" font-size="12.5" fill="#334155" text-anchor="middle">初始状态 / 已恢复</text>
  <text x="170" y="296" font-size="12.5" fill="#334155" text-anchor="middle">进程重启后状态归零</text>
  <!-- 状态：生效中 -->
  <rect x="620" y="160" width="320" height="190" rx="14" fill="#FFF7ED" stroke="#FDBA74" stroke-width="1.5"/>
  <text x="780" y="194" font-size="15" font-weight="700" fill="#9A3412" text-anchor="middle">生效中 · ActiveAlert</text>
  <text x="646" y="226" font-size="12.5" fill="#334155">rule / severity（warning · critical）</text>
  <text x="646" y="252" font-size="12.5" fill="#334155">message · value · threshold</text>
  <text x="646" y="278" font-size="12.5" fill="#334155">since = 首次触发时间（持续期间不变）</text>
  <text x="646" y="304" font-size="12.5" fill="#334155">按 rule 去重：同一规则同时最多一条</text>
  <!-- ① 触发：未生效 → 生效中 -->
  <line x1="284" y1="225" x2="616" y2="225" stroke="#DC2626" stroke-width="1.8" marker-end="url(#arr-red)"/>
  <text x="450" y="165" font-size="12.5" font-weight="700" fill="#B91C1C" text-anchor="middle">① 本轮命中规则 R</text>
  <text x="450" y="186" font-size="12" fill="#334155" text-anchor="middle">新建 ActiveAlert（since = 本轮时间）</text>
  <text x="450" y="207" font-size="12" fill="#334155" text-anchor="middle">记「告警触发」日志（critical→ERROR / warning→WARN）· 推 [告警]</text>
  <!-- ③ 恢复：生效中 → 未生效 -->
  <line x1="616" y1="305" x2="284" y2="305" stroke="#16A34A" stroke-width="1.8" marker-end="url(#arr-green)"/>
  <text x="450" y="334" font-size="12.5" font-weight="700" fill="#15803D" text-anchor="middle">③ 本轮不再满足（计数类需完整一轮无新增）</text>
  <text x="450" y="355" font-size="12" fill="#334155" text-anchor="middle">记「告警恢复」日志（含持续毫秒数）</text>
  <text x="450" y="376" font-size="12" fill="#334155" text-anchor="middle">移出 active 与快照 · 推 [恢复]（沿用原级别与文案）</text>
  <!-- ② 自环：持续满足 -->
  <path d="M 940 215 C 1035 205, 1035 315, 944 300" fill="none" stroke="#64748B" stroke-width="1.8" marker-end="url(#arr-slate)"/>
  <text x="1046" y="222" font-size="12.5" font-weight="700" fill="#0F172A">② 持续满足</text>
  <text x="1046" y="243" font-size="11.5" fill="#334155">沿用 since</text>
  <text x="1046" y="261" font-size="11.5" fill="#334155">刷新 message / value</text>
  <text x="1046" y="279" font-size="11.5" fill="#334155">级别变化仅再记日志</text>
  <text x="1046" y="297" font-size="11.5" fill="#334155">（不推送）</text>
</svg>

> 图 2：告警生命周期。上方为评估节奏（首轮 60 秒、计数类最早第 2 轮可判定），下方为单条规则在「未生效 ↔ 生效中」之间的流转。

| 事件 | `active` / 快照 | 应用日志 | Webhook |
|---|---|---|---|
| 新出现 | 新增，`since` = 本轮时间 | critical → ERROR；warning → WARN | 推 `[告警]` |
| 持续满足 | 保留 `since`，刷新数值与文案 | 不记 | 不推 |
| 级别变化（如 warning → critical） | 保留 `since`，更新级别 | 按新级别再记一次 | 不推 |
| 恢复 | 移除 | INFO（含 `since` 起持续时间） | 推 `[恢复]` |

- **去重粒度**：按 `rule`，同一规则同一时刻最多一条生效告警。
- **恢复判定**：只要下一轮评估不再满足该规则即恢复（计数类需要完整一轮没有新增失败；水位类需要回落到阈值以下）。
- 快照排序：`critical` 在前，再按 `rule` 字典序升序。单条告警结构：

```json
{
  "rule": "heap_high",
  "severity": "critical",
  "message": "JVM 堆内存使用率 0.96（已用 1966 MB / 上限 2048 MB）",
  "value": 0.96,
  "threshold": 0.95,
  "since": 1798743900000
}
```

- **日志格式**（`MonitorAlertService`）：
  - 触发：`告警触发：rule={} severity={} value={} threshold={} message={}`（critical 记 ERROR，warning 记 WARN）
  - 恢复：`告警恢复：rule={} severity={} 持续 {} 毫秒`（INFO）

---

## 5. Webhook 主动提醒

### 5.1 配置与默认关闭

| 配置项 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `litemall.monitor.alert.webhook-url` | `LITEMALL_MONITOR_WEBHOOK_URL` | 空（不启用） | 企微 / 钉钉群机器人 Webhook 地址；为空或全空白即不推送 |
| `litemall.monitor.alert.webhook-secret` | `LITEMALL_MONITOR_WEBHOOK_SECRET` | 空 | 仅钉钉机器人「加签」需要；企业微信机器人留空 |

- 三份配置（`docker/litemall/application.yml`、`deploy/litemall/application.yml`、`litemall-all/src/main/resources/application.yml`）均为
  `${LITEMALL_MONITOR_WEBHOOK_URL:}` 形式，缺省取空字符串。
- **默认不启用**：`send()` 第一步判断 URL 为空即直接返回——不入队、不创建发送线程（线程池按需启线程）、不发请求、不打日志；
  告警照常评估、记日志并在面板展示。
- 部署方式：
  - Docker：`docker/docker-compose.yml` 的 `litemall.environment` 已透传两个变量，在 `docker/.env` 或 shell 中填写后 `docker compose up -d`；
  - deploy：修改 `deploy/litemall/application.yml` 的 `litemall.monitor.alert` 段，或启动进程时注入同名环境变量，改完重启。
- URL 含机器人 `access_token`、secret 为加签密钥，均只从配置/环境变量注入，不入仓库。

### 5.2 推送语义

- 仅两种情况推送：**新出现** 与 **恢复**，每种各推一次；
- 持续满足不重复推；级别变化（warning ↔ critical）不推送，只记日志；
- 进程重启后告警状态归零：重启后第 1 轮（约 60 秒）仍满足的**水位类**规则会被当成「新出现」再推一次；
  计数类规则因首轮只建基线，不会因历史计数误推；
- 推送失败不重试、不影响告警状态机与面板。

### 5.3 消息格式

请求体是企微与钉钉都兼容的 text 消息：

```json
{"msgtype":"text","text":{"content":"[告警][critical] litemall：JVM 堆内存使用率 0.96（已用 1966 MB / 上限 2048 MB）（rule=heap_high）"}}
```

| 事件 | 文案模板 | 示例 |
|---|---|---|
| 新出现 | `[告警][severity] litemall：<message>（rule=<rule>）` | `[告警][critical] litemall：支付回调失败 2 次（rule=pay_notify_fail）` |
| 恢复 | `[恢复][severity] litemall 告警已恢复：<message>（rule=<rule>）` | `[恢复][critical] litemall 告警已恢复：支付回调失败 2 次（rule=pay_notify_fail）` |

- 正文超过 **500 字符**截断为前 500 字符加 `…`（不拆代理对；企微 text 上限 2048 字节，留出中文与转义余量）。
- JSON 字符串最小转义：`"`、`\`、换行、回车、制表符、退格、换页及所有 `< 0x20` 控制字符。
- 渠道适配：
  - **企业微信**：URL 形如 `https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=<key>`，`webhook-secret` 留空；
  - **钉钉**：如开启「加签」，把 `SEC...` 密钥填入 `webhook-secret`。签名 = 对 `timestamp + "\n" + secret` 做 HmacSHA256 → Base64 → URL 编码，追加为 `timestamp=...&sign=...`（URL 已有 `?` 时用 `&`）；未填 secret 不追加参数。
  - 若钉钉机器人开启了「自定义关键词」，消息固定包含 `litemall`，可把关键词设为 `litemall`；或关闭关键词校验 / 配置 IP 白名单。

### 5.4 异步发送链路

- `send(content)` → URL 非空 → 提交到内部 `ThreadPoolExecutor` 后**立即返回**，调用方（告警评估线程）不等待网络。
- 线程池规格：`corePoolSize = maxPoolSize = 1`，`LinkedBlockingQueue` 容量 **100**，线程名 `alert-webhook-push`，守护线程（不阻塞 JVM 退出）。
- 单线程 FIFO：消息按入队顺序依次发送，同一条消息内部同步完成一次 HTTP 调用。
- **队列满或发送器已关闭**：自定义拒绝策略记一条 WARN「告警 Webhook 发送队列已满（容量 100）或发送器已关闭，丢弃本次推送」，丢弃该条，不抛异常、不阻塞调用方。
- 进程停机：`@PreDestroy` 先 `shutdown()` 并最多等 2 秒让在途消息发完，超时 `shutdownNow()`；队列中尚未开始的消息不会补发。
- 单条发送：`HttpURLConnection` POST，`Content-Type: application/json; charset=utf-8`，连接超时 3 秒、读取超时 3 秒，`setFixedLengthStreamingMode`。
- 任何失败（非 2xx、业务码非 0、超时、网络异常、URL 非法、加签异常）都在发送线程内部吞掉，只打一条 WARN，不重试；下一条消息照常处理。

### 5.5 成功判定（HTTP 状态 + 业务码）

企业微信与钉钉在签名错误、关键词不匹配、被限流等情况下仍返回 **HTTP 200**，只在响应体里给 `errcode` / `code`；因此成功必须同时满足：

1. HTTP 状态码为 2xx；
2. 响应体（最多读取前 4096 字节）业务码判定通过：
   - 响应体为空、不是 JSON 对象、或没有 `errcode` / `code` 字段 → 按 HTTP 状态视为成功；
   - `errcode`（没有则看 `code`）为数值 0 或字符串 `"0"` → 成功；
   - 其他数值或字符串 → **失败**（记 WARN）；
   - 截断/解析异常 → 退化为成功（机器人正常响应远小于 4KB）。

日志行为：

- 成功：`DEBUG 告警 Webhook 推送成功：status=...`；
- HTTP 非 2xx 或业务码非 0：`WARN 告警 Webhook 推送失败：HTTP status={} body={}`，响应体压成单行并截断到 200 字符；
- 异常：`WARN 告警 Webhook 推送异常：{异常类名}: {脱敏后的消息}`。

### 5.6 日志脱敏

- 异常消息落日志前：把完整 `webhook-url` 替换为 `<webhook-url>`，把 `webhook-secret` 替换为 `***`，
  再用正则 `(?i)(access_token|token|secret|sign|key)=[^&\s]+` 把参数值统一替换为 `$1=***`。
- 成功路径只记状态码，不打印 URL。
- **注意**：失败路径里的响应体摘要目前只做「压单行 + 截断 200 字符」，**没有**经过上述脱敏正则
  （正常机器人的 `errmsg` 不含凭据；若接收端异常回显 URL / token，会进入 WARN 日志）。

---

## 6. 前端「运行监控」页面

- 入口：管理后台 **系统管理 → 运行监控**（路由 `sysMonitor`，组件 `views/monitor/index.vue`，无额外权限点，登录即可见）。
- 数据源：`src/api/monitor.js` 的 `GET /monitor/metrics`。

### 6.1 轮询与容错

- 进入页面立即拉取一次；默认开启「自动刷新（10 秒）」，`setInterval` 每 10 秒请求一次；可关开关或点「刷新」手动拉取。
- 页面切到后台（`document.hidden`）时跳过轮询；切回前台且自动刷新开启时立刻补拉一次。
- 请求失败：
  - 首次加载失败：顶部错误条「加载监控指标失败：<详情>」，页面数字显示 `-`；
  - 已成功过之后刷新失败：顶部错误条「刷新失败：<详情>，当前显示上次成功数据」，**保留上次数据不清空**；
  - 页面销毁时清理定时器与 `visibilitychange` 监听。
- 归一化：`utils/monitorFormat.js` 对缺失/非法/负数统一兜底（计数按 0、结构补全默认值、未知字段丢弃、`delta` 等旧字段直接忽略）；
  时延 ≤0 或非法显示 `-`；时间显示到秒；字节自动换算单位。

### 6.2 页面区块（从上到下）

1. **工具条**：标题、上次刷新时间、无告警时的「暂无告警」小标；右侧自动刷新开关、刷新按钮。
2. **告警区**（仅 `alerts.length > 0` 时出现）：标题「告警 · 当前触发 N 条规则」，每条显示级别图标与文案（`critical` 红 / `warning` 橙黄）、`message`（缺失时退回 `rule`）、`自 HH:mm:ss 起`。
3. **运行状态**（5 张卡）：
   - 运行时长 + 服务器时间；
   - 堆内存：使用率百分比、进度条、`已用 / 最大`、`GC 累计 N 次 · 暂停 X ms`；
   - 线程：`threadsLive`、峰值 / 守护线程、`Tomcat 忙碌 / 当前 / 上限`；
   - HTTP 请求：累计总数、`4xx` / `5xx`（5xx > 0 标红）、`P95 · P99`；
   - 数据库连接池：使用率百分比、进度条、`活跃 / 上限`、`空闲 / 最小`、等待线程（>0 标红）。
4. **摘要栏**：CPU 核数、进程 CPU、系统 CPU、磁盘可用 / 总计。
5. **业务指标**（6 张卡 / 表）：下单提交（成功 / 拒绝 / 异常）、支付回调（成功 / 失败）、退款（成功 / 失败）、未支付超时取消（成功 / 跳过 / 异常）、限流拦截（全局 / 敏感接口）、定时任务表（4 个任务的成功 / 失败）；
   异常类数值（下单 error、支付 fail、退款 fail、超时取消 error、定时任务 fail）大于 0 标红。
6. **接口请求表**：URI、方法、请求数、5xx 错误（>0 标红）、平均耗时(ms)、P95(ms)、P99(ms)；最多显示 20 条，按请求数降序；超过 20 个时标题旁提示「按请求数降序显示前 20 条，共 N 个接口」。
7. **线程池表**：名称、活跃线程、排队任务、当前池大小、最大池大小。

所有文案支持简体中文 / 英文（`locales/zh-Hans.js`、`locales/en.js` 的 `monitor` 段）。

---

## 7. 配置项清单

| 配置项 | 取值（三份生产配置一致） | 作用 |
|---|---|---|
| `server.tomcat.mbeanregistry.enabled` | `true` | 开启 Tomcat MBean 注册，产出 `tomcat.threads.*` |
| `management.endpoints.web.exposure.include` | `health,prometheus` | 只暴露探活与指标抓取端点 |
| `management.endpoint.health.show-details` | `never` | 探活只回 UP/DOWN |
| `management.metrics.distribution.slo.http.server.requests` | `10ms,25ms,50ms,100ms,200ms,300ms,500ms,800ms,1s,2s,5s` | HTTP 耗时直方图桶，供 P95/P99 近似与 Prometheus 桶输出 |
| `management.metrics.tags.application` | `litemall` | 指标公共标签 |
| `litemall.monitor.alert.webhook-url` | `${LITEMALL_MONITOR_WEBHOOK_URL:}`（默认空 = 不启用） | 告警 Webhook 地址 |
| `litemall.monitor.alert.webhook-secret` | `${LITEMALL_MONITOR_WEBHOOK_SECRET:}`（默认空） | 钉钉加签密钥 |

涉及文件：`docker/litemall/application.yml`、`deploy/litemall/application.yml`、`litemall-all/src/main/resources/application.yml`、`docker/docker-compose.yml`。

---

## 8. 排障手册

| 现象 | 可能原因 | 排查方式 |
|---|---|---|
| 页面所有数字都是 `-` | 首次请求失败（未登录 / 会话过期 / 后端未启动 / nginx 路径问题） | 看顶部红色错误条文案与浏览器 Network；确认管理员已登录 |
| 面板正常但告警区一直为空 | 启动未满 60 秒；确实没有规则命中；计数类需两轮（约 120 秒），重启后重新数基线 | 看应用日志有无「告警触发」；核对第 4 章阈值 |
| 计数类告警一直不出现（即使业务确有失败） | 失败发生首轮基线之前不算增量；差值按轮计算；指标未埋点或未绑定门面（如非容器环境直接 new） | 面板业务卡对应失败计数是否在增长；确认在容器内运行 |
| 告警出现但不推 Webhook | 未配 `webhook-url`（默认不启用）；容器未透传环境变量；钉钉 `secret` 错误或关键词不匹配导致 `errcode != 0`；队列满；出站网络不通 | 看 WARN「告警 Webhook 推送失败/异常」日志的 status/body；`docker compose config` 确认环境变量；检查机器人安全设置 |
| 告警推了「恢复」但很快又「出现」 | 两轮评估之间又发生了新的失败 / 水位再次越过阈值 | 看日志中触发与恢复的间隔与 `value` |
| 告警长期不恢复 | 条件持续满足（如计数类每轮都有新增失败，或水位未回落） | 看面板上对应指标；计数类需一整轮无新增失败才会恢复 |
| 重启后收到重复的告警推送 | 告警状态在内存，重启归零；持续存在的水位类告警会被视为新出现 | 预期行为 |
| `/actuator/prometheus` 返回 403/404 | 经 nginx 访问被 `deny all`；或未配置暴露 | 按设计只能内网直连应用端口 8080 抓取 |
| 连接池 / Tomcat 指标一直为 0 | `server.tomcat.mbeanregistry.enabled` 未生效；或数据源 bean 不是 `DruidDataSource`；`DruidPoolMetrics` 未装配 | 看 `/actuator/prometheus` 是否有 `tomcat_threads_*`、`jdbc_connections_*`、`druid_pool_wait_threads` |

---

## 9. 已知限制与取舍

- **进程内状态、单实例**：告警 `active`、首次触发时间、计数基线、Webhook 队列全在内存；应用重启即清空，且不允许同库多实例（会重复告警、重复评估）。
- **重启后的重复推送**：重启后仍满足的水位类告警会按「新出现」再推一次，没有持久化去重。
- **P95/P99 是近似值**：由固定 SLO 桶 + 最近秩法得到，结果等于桶上界（10ms 起台阶），不是精确分位；未配置桶或请求数为 0 时返回 0（前端显示 `-`）。
- **阈值硬编码**：10 条规则的阈值都是 `MonitorAlertEvaluator` 常量，改阈值要改代码、重新发布。
- **无告警历史**：只保留当前生效告警，恢复后从面板消失，历史只能翻应用日志；没有告警事件列表 / 静默 / 抑制 / 分组。
- **升级不推送**：warning → critical 只多打一条日志，不会额外推 Webhook（且持续期间该规则只会推过首次的 `[告警]` 与最终 `[恢复]` 两条）。
- **推送不保证送达**：无重试、无本地持久化队列；接收端故障时最多在队列积压 100 条，超出或进程退出时直接丢弃。
- **响应体摘要未脱敏**：见 5.6「注意」。
- **计数类告警是「轮次差值」**：不是滑动窗口；两轮间隔受调度抖动影响略大于 60 秒，首轮只建基线。
- **`db_pool_saturation` 的 `threshold` 展示值**：由 `wait_threads > 0` 直接判 critical 时，`threshold` 仍为 0.95（仅展示口径）。
- **面板接口权限**：仅要求管理员登录，未按角色细粒度授权（与首页看板一致）；如需按角色控制需新增权限点与人工 SQL。
- **Tomcat MBean 注册**：引入少量 MBean 注册开销；如关闭 `server.tomcat.mbeanregistry.enabled`，`tomcat.threads.*` 指标与 `tomcat_threads_high` 规则会失效（自动跳过）。

---

## 10. 代码与测试索引

### 10.1 主要代码

| 文件 | 职责 |
|---|---|
| `litemall-core/.../core/monitor/BusinessMetrics.java` | 6 类业务 Counter 的注册与记录、启动预注册、绑定门面 |
| `litemall-core/.../core/monitor/LitemallMetrics.java` | 静态门面，单行埋点，未绑定安全 no-op |
| `litemall-core/.../core/monitor/DruidPoolMetrics.java` | Druid 连接池 5 个 Gauge 绑定 |
| `litemall-core/.../core/monitor/MonitorAlertEvaluator.java` | 10 条规则的阈值与候选计算（计数差值 + 水位比值） |
| `litemall-core/.../core/monitor/AlertCandidate.java` | 告警候选值对象（rule / severity / message / value / threshold） |
| `litemall-core/.../core/monitor/MonitorAlertService.java` | 60 秒调度、状态机（去重 / `since` / 恢复）、快照、日志与推送编排 |
| `litemall-core/.../core/monitor/AlertWebhookNotifier.java` | Webhook 文案、加签、异步队列、HTTP 发送、业务码判定、脱敏 |
| `litemall-admin-api/.../admin/web/AdminMonitorController.java` | `GET /admin/monitor/metrics` 聚合各指标与告警快照 |
| `litemall-admin-api/.../admin/web/HttpMetricsAggregator.java` | HTTP Timer 合并、按 URI 分组、P95/P99 计算 |
| `litemall-admin/src/views/monitor/index.vue` | 运行监控页面（轮询、告警区、卡片、表格） |
| `litemall-admin/src/utils/monitorFormat.js` | 指标归一化与展示格式化 |
| `litemall-admin/src/api/monitor.js`、`src/router/index.js`、`src/locales/*.js` | 接口封装、路由菜单、中英文文案 |

### 10.2 测试覆盖

| 测试类 / 文件 | 覆盖点 |
|---|---|
| `AlertWebhookNotifierTest`（10 例） | 请求体与 JSON 转义、加签、已有 query 拼接、超长截断、未配置不发送、失败与不可达不抛异常且线程继续工作、慢端点下立即返回、HTTP 200 业务码判定、关闭后行为 |
| `MonitorAlertServiceTest`（18 例） | 规则触发/阈值、首轮基线、持续不重复、出现/恢复推送、级别变化、同轮多告警、空注册表降级等 |
| `DruidPoolMetricsTest`（7 例） | Gauge 注册与取值、强引用、幂等绑定、重名池、缺失降级 |
| `AdminMonitorControllerTest`（13 例） | 接口字段结构、连接池/Tomcat/HTTP 分位/告警快照、缺失依赖降级、不含 `delta` 字段 |
| `ActuatorMonitoringTest`（6 例） | Prometheus 暴露与 SLO 桶、Tomcat 指标、health 探活、未暴露端点 |
| `litemall-admin/tests/unit/monitorFormat.spec.js`（11 例） | 归一化兜底、格式化、时延、增量字段忽略等 |

全量验证：后端 `mvn -o test` **82 个测试类、430 例**全部通过（0 失败 / 0 错误 / 0 跳过）；前端 Jest 6 个套件 36 例通过，改动文件 ESLint 0 错。
