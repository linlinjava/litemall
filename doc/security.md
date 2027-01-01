# 安全机制

本文档描述 litemall 当前版本的安全设计与实现，覆盖认证、授权、输入防护、XSS、网络传输、资金一致性、资源保护、配置加固与依赖安全九个层面，并附生产部署安全检查清单。

技术栈基线：Spring Boot 2.7.x / Java 8 / Shiro 1.13 / MyBatis / MySQL。

> 漏洞报告流程见根目录 [SECURITY.md](../SECURITY.md)。

## 目录

1. [认证与凭据安全](#1-认证与凭据安全)
2. [授权与越权防护](#2-授权与越权防护)
3. [SQL 注入与 IP 黑名单](#3-sql-注入与-ip-黑名单)
4. [XSS 防护](#4-xss-防护)
5. [网络与传输安全](#5-网络与传输安全)
6. [资金一致性](#6-资金一致性)
7. [可用性与资源保护](#7-可用性与资源保护)
8. [配置与信息泄露防护](#8-配置与信息泄露防护)
9. [依赖安全](#9-依赖安全)
10. [安全测试](#10-安全测试)
11. [生产部署安全检查清单](#11-生产部署安全检查清单)

---

## 1. 认证与凭据安全

### 1.1 密码存储

- 管理端与小程序端用户密码一律使用 **BCrypt** 加盐哈希存储（`BCryptPasswordEncoder`），数据库中不存在明文或可逆加密密码。
- 管理端创建/修改管理员时校验**弱口令字典**（`litemall_weak_password_dict`，初始化脚本 `litemall-db/sql/litemall_weak_password_dict.sql`），命中即拒绝；管理后台提供字典维护页面。
- **启动默认口令检测**（`AdminDefaultPasswordChecker`）：应用启动后扫描全部管理员账号，仍使用种子默认口令（`admin123`/`promotion123`/`mall123`）或上游版本默认口令 `admin123456` 的账号会触发 WARN 日志提示立即改密；只告警不阻断启动。检测采用 BCrypt 单向匹配，不存储、不输出明文口令。

### 1.2 管理端会话（Shiro）

- 会话 Cookie 加固（`AdminWebSessionManager`）：
  - `HttpOnly=true`：禁止脚本读取会话 Cookie；
  - `SameSite=Lax`：阻止跨站请求携带会话凭据（CSRF 纵深防御）；
  - `Secure` 按部署形态配置：`litemall.admin.cookie-secure`，默认 `false`（本地 HTTP 开发），**生产 HTTPS 部署必须置 `true`**（生产配置模板已默认开启）。
- 会话超时配置化：`litemall.admin.session-timeout-minutes`，默认 360 分钟，可按运营要求收紧。
- **登录会话轮换（防会话固定）**：Shiro 默认沿用登录前已存在的会话ID，若该ID经 Cookie 通道被攻击者预设，登录成功后攻击者即持有已认证会话。登录成功时检测到会话ID被沿用，即把认证状态与全部会话属性迁移到全新会话、停用旧会话，并同步更新会话 Cookie；登录令牌（`X-Litemall-Admin-Token`）返回新会话ID。

### 1.3 登录防爆破（LoginGuard / 管理端等效防护）

小程序端登录使用 `litemall-core` 的 `LoginGuard`；管理端在 `AdminAuthController` 内实现同等防护并叠加图形验证码。均为纯内存实现、无外部依赖：

| 机制 | 参数 | 说明 |
|---|---|---|
| 账号锁定 | 连续失败 5 次 → 锁定 15 分钟 | 到期自动解锁，成功登录清零 |
| IP 限速 | 60 秒窗口内超过 10 次尝试 → 拒绝 | 防止单 IP 撞库/扫号 |
| 渐进延迟 | 每次失败延迟 300ms × 失败次数，封顶 3s | 提高暴力破解成本，不影响正常用户 |
| 统一错误文案 | 账号不存在与密码错误返回相同提示 | 防止账号枚举 |
| 抗时序攻击 | 账号不存在时仍执行一次哑 BCrypt 校验 | 抹平响应时间差异 |

客户端 IP 一律取自可信代理回溯结果（见 [5.2](#52-可信代理与真实-ip)），防止伪造 `X-Forwarded-For` 绕过限速或嫁祸他人。

**管理端图形验证码**（`KaptchaCodeManager`）：账号或 IP 任一维度失败达到 3 次后，登录必须携带验证码；验证码 60 秒有效、校验即消费（无论成败立即移除）、忽略大小写且常量时间比较；以 `captchaKey` 存于服务端本地缓存而非 HttpSession，前后端跨域名部署也可正常校验；缓存带容量上限与过期清理。验证码缺失/错误与密码错误返回完全一致的响应，不构成状态预言机。

### 1.4 小程序端 JWT

- 算法 HS256，令牌有效期 **2 小时**，校验 issuer/subject/audience 与签名。
- **密钥外置与启动校验**（`JwtSecretConfig`）：
  - 优先读取配置 `litemall.wx.jwt-secret`，回退环境变量 `LITEMALL_WX_JWT_SECRET`；
  - 配置为公开已知的历史默认密钥、或长度不足 32 字符时**启动失败**（fail-fast），杜绝弱密钥上线；
  - 未配置时启动自动生成 256 位 `SecureRandom` 随机密钥并输出 WARN——服务可用，但重启后所有令牌失效，提示运维显式配置固定密钥。

### 1.5 短信验证码

验证码生成与校验由 `CaptchaCodeManager` 统一管理：

- **生成**：`SecureRandom` 产生 6 位数字码（`CharUtil`），不使用 `Math.random()`/`Random`。
- **有效期**：1 分钟；有效期内禁止重发（60 秒冷却）。
- **一次性消费**：校验成功立即作废，防止重放。
- **失败作废**：同一验证码累计校验失败 5 次即作废，需重新获取。
- **常量时间比较**：验证码比对不受字符串提前返回影响，抗时序侧信道。
- **发送频控**（检查与计数在同一锁内原子完成，无竞态窗口）：
  - 同 IP：10 分钟内最多 5 次；
  - 同手机号：每日最多 10 次。

---

## 2. 授权与越权防护

### 2.1 接口权限

- 管理端所有写接口与敏感读接口使用 Shiro `@RequiresPermissions` 注解声明权限，`@RequiresPermissionsDesc` 同步登记菜单/按钮权限元数据；权限粒度到按钮级。
- 小程序端接口通过 JWT 解析出的 `userId` 做**资源归属校验**（订单、购物车、地址、优惠券等一律以令牌身份为准，不信任请求体中的用户 ID）。

### 2.2 Mass Assignment 白名单

管理员创建/更新接口（`AdminAdminController`）不再把请求体整体绑定到实体，而是**显式白名单映射**可写字段（用户名、密码、头像等），`roleIds` 等敏感字段仅由具备相应权限的独立流程处理，防止普通管理员通过构造请求体自我提权。

会员编辑接口（`AdminUserController.userUpdate`）同样采用白名单映射，仅允许修改昵称、手机号、性别、会员等级、状态等业务字段；密码、微信会话密钥、openid、用户名、删除标记等敏感字段一律不接受客户端写入，杜绝通过编辑接口篡改他人密码实现账号接管。该接口使用独立权限 `admin:user:update`（与查询权限 `admin:user:list` 分离），遵循最小权限原则。

### 2.3 排序字段白名单

列表接口的 `sort`/`order` 参数经 `@Sort`/`@Order` 校验器白名单校验后才进入 SQL，杜绝 ORDER BY 注入。商品查询服务（`LitemallGoodsService.querySelective`）在控制器校验之外再按列名/方向白名单复核，非法值直接忽略排序子句，防止绕过控制器校验或内部调用引发 `${orderByClause}` 注入。

### 2.4 售后退款以服务端数据为准

售后退款请求体**仅接受售后单 ID**；退款类型（是否退货回库）与退款金额一律从数据库中的售后单读取，客户端无法通过篡改请求体控制回库行为或退款金额（详见 [6.6](#66-售后退款)）。

### 2.5 安全审计日志

高危操作经 `LogHelper` 写入 `litemall_log`（操作人、可信 IP、动作、成败、结果），供事后追溯：

| 类别 | 覆盖操作 |
|---|---|
| 认证（安全日志） | 登录成功/失败（含限流与锁定拒绝）、退出 |
| 授权体系（安全日志） | 管理员增删改与密码重置、**角色增删改、授权分配**；对超级权限角色的变更尝试被拒绝时同样记失败审计 |
| 交易（订单日志） | 订单发货、退款、删除、售后退款 |

角色与授权变更是提权风险最高的操作，审计记录角色标识与授权规模；日志表 `result` 列长 127 字符，审计内容保持精简。

---

## 3. SQL 注入与 IP 黑名单

防御分三层，职责清晰：

### 3.1 参数化查询（根本防线）

全部数据库访问经 MyBatis `#{}` 预编译参数绑定，字符串拼接仅出现在白名单校验后的排序字段。

订单管理列表的原自定义查询（`OrderMapper`）此前通过 `${query}` 拼接筛选条件，现已改为 `<sql id="orderFilterConditions">` 动态条件片段配合 `#{q.xxx}` 预编译绑定（昵称/收货人/收货电话/支付交易号采用 `concat('%', #{q.x}, '%')` 模糊匹配，时间区间、状态集合与订单 ID 集合均按参数绑定），排序方向与排序字段仍由 `@Sort`/`@Order` 白名单校验。`LitemallOrderQueryVoTest` 以注入特征字符串回归验证其按字面量匹配而非参与 SQL 解析。

### 3.2 请求级检测过滤器（SqlInjectionFilter）

- **高置信特征**（UNION 注入、恒真式、堆叠查询、时间盲注）：拒绝请求并**自动封禁来源 IP**（封禁记录带过期时间，到期自动放行）。
- **中置信特征**（注释符、关键字组合等）：仅记录告警日志放行，避免误封正常内容（如商品描述中的 `--`）。
- 设计要点：
  - `password` 参数不参与检测（密码内容任意，且经参数化查询无注入风险）；
  - 客户端 IP 使用可信代理回溯结果，防伪造头绕过/嫁祸；
  - 检测范围为 Query String 与表单参数；JSON 请求体由参数化查询与 WallFilter 防御。
- 开关：系统配置 `litemall_mall_ipblacklist`（默认关闭），管理后台可维护 IP 黑名单（增删查、过期时间）。

### 3.3 Druid WallFilter（最后防线）

数据源启用 Druid `WallFilter`（`application-db.yml`），在 SQL 执行层拦截 UNION 注入、多语句、注释截断等攻击，覆盖包括 JSON 体在内的所有入口。业务所需的 `SELECT ... FOR UPDATE` 已在 Wall 配置中放行。

---

## 4. XSS 防护

存储型 XSS 采用**服务端入库净化 + 管理端渲染净化**双重防线：

### 4.1 服务端入库净化（HtmlSanitizer）

- 商品详情、专题正文、系统通知等富文本在**持久化前**经 jsoup 白名单净化（`litemall-core` 的 `HtmlSanitizer`）：仅放行安全标签与属性，剥离脚本、事件处理器与危险协议。
- 净化在写入侧执行，保证任何读取方（管理端、小程序、第三方）拿到的都是已净化内容。

### 4.2 管理端渲染净化（v-safe-html）

- 管理端引入 DOMPurify，封装全局指令 `v-safe-html` 替换全部裸 `v-html`（商品详情、系统通知、个人通知、专题内容四处）。
- 配置 `USE_PROFILES: { html: true }`：仅放行 HTML，排除 SVG/MathML 以缩小 mXSS 攻击面；保留富文本排版所需的内联样式与图片。
- 钩子强制外链附加 `target="_blank" rel="noopener noreferrer"`，防反向钓鱼。

### 4.3 文件上传

- 管理端与小程序端上传接口均按**扩展名策略**映射 MIME（`StorageFileTypes`），**不信任客户端 Content-Type**；
- 支持图片（jpg/jpeg/png/gif/webp/bmp）、视频（mp4/mov/m4v/webm）、音频、办公文档、压缩包等常见文件，其余普通文件统一按 `application/octet-stream` 存储，兼容任意文件类型；
- **拒绝高风险主动内容与可执行类型**（SVG、HTML、XML、JS、JSP/PHP/ASP 等服务端脚本、exe/bat/jar 等可执行/安装包），杜绝上传型存储 XSS 与恶意文件托管；
- 图片白名单**不含 SVG**（SVG 可携带脚本）；
- 读取接口 `/wx/storage/fetch` 不信任数据库中的 type 字段，按存储 key 扩展名重新推导 MIME；仅图片/视频/音频内联展示，其余文件一律以 `Content-Disposition: attachment` 下载，配合全局 `X-Content-Type-Options: nosniff` 防止上传内容被当作页面或脚本执行。
- **本地存储路径约束**（`LocalStorage`）：存储键在读取/写入/删除时统一规范化并校验必须落在存储根目录内，`../` 穿越键与逃逸根目录的绝对路径一律拒绝，非法键按资源不存在处理，防止借助构造的存储键读取、覆盖或删除服务器上的任意文件。

---

## 5. 网络与传输安全

### 5.1 CORS 白名单（默认拒绝）

`CorsConfig` 采用白名单模式，覆写 `CorsConfiguration.checkOrigin` 实现精确来源 + 模式匹配：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `litemall.cors.allowed-origins` | 空 | 精确 Origin 白名单，逗号分隔 |
| `litemall.cors.allowed-origin-patterns` | 空 | 模式匹配（如 `http://localhost:*`），字面量语义，非正则 |
| `litemall.cors.allow-credentials` | `false` | 凭据携带默认关闭，开启时日志提示确认来源可信 |

**未配置白名单时不输出任何 CORS 头，即拒绝所有跨域请求**（启动 WARN 提示），不存在 `Access-Control-Allow-Origin: *` 的宽松默认。

### 5.2 可信代理与真实 IP

`IpUtil.getTrustedClientIp` 从 `X-Forwarded-For` **最右向左回溯**，跳过可信代理链，取第一个不可信节点作为客户端 IP：

- 可信代理由 `litemall.security.trusted-proxies` 显式配置（支持单 IP 与 CIDR），默认仅 `127.0.0.1`、`::1`；
- 未配置可信代理时直接取 `remoteAddr`，**不信任任何转发头**；
- 登录限速、验证码频控、SQL 注入封禁全部使用该可信 IP，伪造 `X-Forwarded-For` 无法绕过或嫁祸。

### 5.3 数据库连接

- 连接 URL 支持环境变量 `LITEMALL_DB_URL` 整体覆盖；账号/密码支持 `LITEMALL_DB_USERNAME`/`LITEMALL_DB_PASSWORD` 外置；
- 默认值仅用于本地开发（`sslMode=DISABLED`）；**生产必须覆盖为 `sslMode=REQUIRED`（至少 `PREFERRED`）并移除 `allowPublicKeyRetrieval`**。

### 5.4 安全响应头

`SecurityHeadersFilter` 为所有响应统一附加：

| 响应头 | 值 | 作用 |
|---|---|---|
| `X-Content-Type-Options` | `nosniff` | 禁止 MIME 嗅探，防上传内容被当作脚本执行 |
| `X-Frame-Options` | `DENY` | 禁止 iframe 嵌套，防点击劫持 |
| `Referrer-Policy` | `strict-origin-when-cross-origin` | 跨站跳转不泄露完整 URL（可能含令牌/单号） |
| `Strict-Transport-Security` | `max-age=31536000` | HSTS：浏览器一年内强制 HTTPS 访问，防 SSL 剥离/降级攻击 |
| `Content-Security-Policy-Report-Only` | 预演策略（见 `SecurityHeadersFilter.CSP_REPORT_ONLY`） | CSP 观察模式：违规仅报告不拦截，为收紧内容安全策略积累依据 |

HSTS 仅在 HTTPS 语境下附加：容器直连 TLS（`request.isSecure()`），或 TCP 直连地址在可信代理列表内时采信 `X-Forwarded-Proto: https`（取最左一跳）。HTTP 响应不附加（规范禁止）；不可信来源伪造的协议头不会触发 HSTS。不加 `includeSubDomains`，避免影响同域其他子站点。

`Content-Security-Policy-Report-Only` 为内容安全策略的观察模式：当前只下发报告头、**不下发强制拦截的 `Content-Security-Policy`**；浏览器遇到违规资源仅上报不拦截（违规记录见浏览器开发者工具控制台），用于在确认管理端与接口文档页面无正常功能被误伤后，再评估是否切换为强制策略。

---

## 6. 资金一致性

资金与营销资产（优惠券、团购、库存、退款）的并发安全**完全由代码层保证**，不依赖数据库唯一约束或手工 DDL。核心手法：**条件更新原子抢占 + 悲观行锁串行 + 编排/事务分离**。

### 6.1 优惠券占用与返还

- 下单占券为条件更新：`UPDATE coupon_user SET status=已用 WHERE id=? AND status=可用`，以影响行数判定抢占成败——同一张券的并发下单只有一个成功，杜绝双花。
- 返还同样为条件更新（仅已用且归属该订单的券可返还），天然幂等，重复取消不会重复还券。

### 6.2 领券/兑换防超发

`WxCouponService.claimFlow` 事务内先对券主记录 `SELECT ... FOR UPDATE`，**锁内权威复核**发行总量与每人限领后再写入领取记录。同一券的所有并发领取被行锁串行，check-then-act 竞态窗口不存在。

### 6.3 团购防超员/重复参团

下单参团先对团主记录 `SELECT ... FOR UPDATE`，锁内复核：参与人数是否已满、是否重复参团、是否参加自己发起的团。成团状态更新走乐观锁校验，失败即回滚。

### 6.4 下单事务

`submit` 拆为编排层 + `submitFlow` 事务核心：订单、订单商品、扣库存、占券、参团**同一事务全成或全滚**；库存扣减为带库存校验的条件更新，超卖即拒单回滚。

### 6.5 支付与取消的串行化

- **支付回调**（`payFlow`）：`SELECT ... FOR UPDATE` 锁单 → 状态复核（仅未支付可流转）→ 金额复核（数值比较，与金额标度无关）→ 乐观锁更新；重复回调幂等接受，已取消订单拒绝流转并留痕待对账。
- **用户取消 / 超时取消**（`cancelUnpaidFlow`）：与支付回调共用同一行锁，锁内仅未支付单可取消，状态变更 + 回库存 + 还券原子完成；已支付订单拒绝取消。
- **零元订单**：券全额抵扣后实付为 0 时，走内部零元支付通道，**复用与正常支付完全相同的 payFlow 状态机**（不经微信支付），库存/券/团购逻辑一致；判断使用 `compareTo` 而非字符串相等，避免金额标度陷阱。
- **对账兜底**：管理端提供 `GET /admin/order/reconciliation`（权限 `admin:order:list`），查询"已取消但存在支付交易号"的异常订单。支付事实以支付平台为准，**系统只告警查询，不做自动退款**，资金处置留人工。

### 6.6 售后退款

`AdminAftersaleService` 采用编排/事务分离：

1. 请求体仅取售后单 ID，类型与金额以数据库为准；
2. 事务内置"退款中"状态；
3. 微信退款 HTTP 调用在**事务外**执行（避免长事务与连接占用）；
4. 成功后事务内**先锁订单行再重读售后单**，落终态并按真实类型回库——并发重复退款被行锁串行，已退款幂等返回，杜绝双回库。

### 6.7 超时任务

`OrderUnpaidTask` 仅做调度，取消逻辑委托事务化的 `cancelUnpaidFlow`；失败记录日志等待下次调度重试，应用启动时重扫未支付订单兜底。

---

## 7. 可用性与资源保护

- **优雅停机**：`server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase=30s`。收到 SIGTERM 后先停收新请求，等待在途 HTTP 请求（下单/支付回调等）处理完成再关闭上下文；定时任务等待正在执行的一轮跑完（`spring.task.scheduling.shutdown.await-termination`，30s）；异步线程池排空在途任务（最长 60s）。延时队列为内存态，启动时由 `AdminTaskStartupRunner` 从数据库重建，停机不丢任务。容器编排配套 `stop_grace_period: 120s`（覆盖各阶段最长耗时之和），避免 `docker stop` 默认 10 秒后强杀；进程部署经 `stop.sh` 发送 SIGTERM 触发。
- **有界异步线程池**（`AsyncConfig`）：核心 4 / 最大 8 / 队列 200，拒绝策略 `CallerRunsPolicy`（背压到调用方而非丢弃），优雅停机等待任务完成（最长 60s），线程命名 `litemall-async-`。替代默认无上限执行器，短信/邮件风暴不会耗尽线程资源。
- **接口限流**（`RateLimitFilter` + `RateLimiter`）：内存令牌桶按**可信客户端 IP** 双层限速——普通接口默认 20 次/秒（突发上限 40）；登录/注册/验证码/改密/绑定手机/优惠券兑换码等敏感入口共享独立桶，默认 10 次/分钟（兑换码为可枚举字符串，严限防暴力猜码套取优惠券）。超限返回 HTTP 429 + `errno:429` + `Retry-After`（秒），请求不进入业务逻辑。CORS 预检不计数；静态资源交付（`/wx/storage/fetch/`）与 actuator 探针豁免。桶按 key 原子扣减（`ConcurrentHashMap.compute`），空闲桶自动清理防内存膨胀。与 LoginGuard（登录窗口/账号锁定）、CaptchaCodeManager（短信 IP/手机号频控）构成纵深防御。阈值经 `litemall.security.rate-limit.*` 调整，`enabled=false` 可整体关闭。内存态适用于单实例部署，多实例需替换为 Redis 等共享存储。
- **事务边界纪律**：外部 HTTP 调用（微信支付下单、退款等）一律移出事务，事务内只做数据库操作。
- **对象存储客户端**：OSS 客户端使用后即 `shutdown()`，杜绝连接池泄漏。
- **上传大小限制**：全部模块统一单文件 20MB / 单请求 20MB（显式配置，不依赖框架默认值），收敛大文件耗尽磁盘/带宽的风险。
- **健康检查**：Docker 镜像内置 `HEALTHCHECK`（90 秒启动宽限），编排层可自动摘除异常实例。

---

## 8. 配置与信息泄露防护

### 8.1 接口文档生产开关（springdoc）

接口文档基于 springdoc（OpenAPI 3），管理端与小程序端分别以分组 `admin`/`wx` 装配（`AdminOpenApiConfiguration`/`WxOpenApiConfiguration`）。生产开关使用 springdoc 标准属性：`springdoc.api-docs.enabled=false` 且 `springdoc.swagger-ui.enabled=false` 时，文档数据端点（`/v3/api-docs/**`）与 UI（`/swagger-ui.html`、`/swagger-ui/**`）整体关闭（均返回 404），生产环境不暴露接口文档面。开发环境默认开启。

springdoc 原生兼容 Boot 2.7 的 PathPatternParser 路径匹配与 actuator 端点映射，无需任何兼容补丁；聚合部署（litemall-all）时两侧分组共存，文档元信息经分组级定制器附加，各分组标题独立、互不覆盖。

### 8.2 Actuator 最小暴露与监控

- `health` 端点供负载均衡与容器探活，`show-details: never`——只返回 UP/DOWN，不泄露数据源、磁盘、依赖版本等内部信息。
- `prometheus` 端点（`micrometer-registry-prometheus`，版本由 Boot BOM 管理）输出 JVM 内存/线程、HTTP 请求耗时与计数等运行指标，供 Prometheus 抓取、Grafana 展示。指标含 URI 模式与内部运行数据，**仅供内网监控系统直连应用端口抓取，不得经公网反向代理暴露**：`doc/conf/nginx.conf` 已放行 `/actuator/health`、对其余 `/actuator/` 路径 `deny all`。
- 除 `health`、`prometheus` 外的端点（`env`/`beans`/`configprops`/`heapdump` 等）一律不暴露。
- 公共标签 `management.metrics.tags.application` 标识服务来源（聚合部署 `litemall`，独立部署 `litemall-admin` / `litemall-wx`），便于多服务面板区分。
- 管理后台「运行监控」接口 `GET /admin/monitor/metrics` 位于 Shiro 保护的 `/admin/**` 之下，必须管理员登录（与首页看板一致不设独立权限点，任何已登录的后台账号可见）；只读、无入参、不接受外部报文，只聚合指标计数与告警文案，不返回连接串、配置值或用户数据。
- 更严格的隔离可选：将 `management.server.port` 设为独立端口并仅绑定内网地址，使管理端点与业务端口分离（此时探活须改指向管理端口）。

> **安全边界警示（必须守住）**：`prometheus` 端点在应用层**无鉴权**——Shiro 过滤链不覆盖 actuator，限流过滤器亦豁免 `/actuator/` 以免干扰探活与抓取。其安全性完全依赖网络可达性：**应用端口（默认 8080）只能对内网/本机开放，公网入口只留反向代理的 80/443**。若云安全组/防火墙把 8080 开放到公网，请求将绕过 nginx 的 `deny all` 直达指标端点，泄露接口路径清单、流量画像与 JVM 内部状态。容器部署额外注意：compose 的 `"8080:8080"` 默认绑定 0.0.0.0，反向代理同机部署时建议改为 `"127.0.0.1:8080:8080"`。本机/内网直接访问该端点属预期行为，不是漏洞。

Prometheus 抓取配置示例（内网直连应用端口，不经公网代理）：

```yaml
scrape_configs:
  - job_name: litemall
    metrics_path: /actuator/prometheus
    static_configs:
      - targets: ['<应用内网地址>:8080']
```

### 8.3 日志

- 生产默认 INFO，`debug` 关闭；DEBUG 仅在 `dev` profile 下对业务包开放（logback `springProfile` 分级）；
- 滚动策略封顶：单文件 100MB、保留 30 天、普通日志总量上限 2GB / 错误日志 1GB，防止日志撑爆磁盘；
- 敏感信息（密码、密钥）不落日志。

### 8.4 敏感配置外置

| 配置 | 方式 |
|---|---|
| 数据库 URL/账号/密码 | `LITEMALL_DB_URL` / `LITEMALL_DB_USERNAME` / `LITEMALL_DB_PASSWORD` |
| 小程序 JWT 密钥 | `litemall.wx.jwt-secret` / `LITEMALL_WX_JWT_SECRET` |
| CORS 白名单 | `litemall.cors.*` |
| 可信代理 | `litemall.security.trusted-proxies` |
| 会话 Cookie Secure | `litemall.admin.cookie-secure` |
| 告警 Webhook（含机器人 access_token） | `litemall.monitor.alert.webhook-url` / `webhook-secret`（`LITEMALL_MONITOR_WEBHOOK_URL` / `LITEMALL_MONITOR_WEBHOOK_SECRET`） |

仓库内默认值仅用于本地开发。生产部署模板（`deploy/`、`docker/`）已按生产口径配置：Cookie Secure、接口文档关闭（springdoc 两项开关置 false）、actuator 最小暴露、JWT 密钥环境变量占位（`LITEMALL_WX_JWT_SECRET`）、CORS 白名单与可信代理配置示例、SQL 防火墙与开发环境同一加固口径。

### 8.5 敏感字段序列化防护

域对象在 Jackson 层面对敏感字段做**输出屏蔽**，无论哪个接口直接返回实体都不会泄露：

| 字段 | 策略 | 原因 |
|---|---|---|
| `LitemallAdmin.password` / `LitemallUser.password` | `@JsonProperty(access = WRITE_ONLY)` | 密码哈希只写不读：创建/重置时可从请求体写入，但绝不随响应输出，防离线爆破 |
| `LitemallUser.sessionKey` | `@JsonIgnore` | 微信会话密钥仅服务端内部使用，泄露后可解密该用户微信加密数据 |
| `LitemallUser.weixinOpenid` | `@JsonIgnore` | 微信 openid 属用户敏感标识，仅服务端内部定位用户用 |

该防护作用于实体本身，覆盖会员查询/详情、管理员查询/详情/创建等所有直接返回实体的接口；内部程序化读写（getter/setter、MyBatis 映射、Shiro 会话）不受影响。实体的 `toString()` 同样对 `password`/`sessionKey`/`weixinOpenid` 脱敏（输出 `[PROTECTED]` 占位符），防止实体被意外打印进日志时泄露敏感值。

### 8.6 错误响应与出站调用边界

- **错误响应显式固化**：全部部署配置显式声明 `server.error.include-stacktrace=never`、`include-message=never`、`include-exception=false`（与框架默认值一致，显式声明防版本升级或配置合并导致漂移）。全局异常处理只对业务异常（`LitemallException`/`AcceptLitemallException`）回传受控文案，未知异常统一返回通用错误（`ResponseUtil.serious()`）；退款失败返回统一文案，底层异常详情仅写服务端日志。
- **出站 HTTP 超时**：`HttpUtil` 出站调用默认连接超时 5 秒、读取超时 10 秒，超时按调用失败处理（记录错误日志并返回空串），避免外部服务无响应时无限占用请求线程。
- **告警 Webhook 出站调用**：仅在告警新出现 / 恢复时由 `AlertWebhookNotifier` 推送，在独立单线程守护队列（容量 100，满则丢弃并记 warn）中异步执行，不占用 `@Scheduled` 调度线程；连接 / 读取超时各 3 秒，失败不重试不抛出；HTTP 200 但响应体 `errcode`/`code` 非 0（签名错误、关键词不匹配、被限流）同样判定失败。Webhook URL（含 access_token）与加签密钥只从配置 / 环境变量读取，异常信息与响应体摘要写日志前脱敏（完整 URL、secret 及 `access_token=`/`token=`/`sign=`/`key=` 参数统一替换为占位符）。

---

## 9. 依赖安全

在 Spring Boot 2.x / Java 8 线内，通过 Maven 属性覆盖将已知 CVE 组件修补至安全版本：

| 组件 | 版本 | 主要修复方向 |
|---|---|---|
| Spring Framework | 5.3.39 | 框架层 RCE/路径遍历系列 CVE |
| Tomcat（内嵌） | 9.0.125 | 请求走私/拒绝服务系列 CVE |
| Jackson | 2.21.5 | 反序列化 gadget 系列 CVE |
| Shiro | 1.13.0 | 认证绕过/路径匹配 CVE，原生 SameSite Cookie 支持 |
| SnakeYAML | 1.33 | 反序列化 RCE |
| Logback | 1.2.13 | JNDI 注入 CVE |
| Druid | 1.2.24 | 监控页未授权访问等 |
| HttpClient | 4.5.14 | 主机名验证缺陷 |
| java-jwt | 3.19.4 | 签名校验缺陷 |
| Guava | 33.8.0-jre | 临时目录信息泄露、JDK 24+ Unsafe 弃用告警、集合哈希洪水风险 |
| Aliyun OSS SDK | 3.17.4 | jdom → jdom2，消除 XXE |
| ZXing | 3.5.3 | 解析拒绝服务 |
| MySQL 驱动 | mysql-connector-j 8.0.33 | 新坐标，反序列化 CVE |
| DOMPurify（前端） | 2.5.8 | mXSS 绕过修复 |

接口文档组件已从 springfox（2020 年起停止维护，与 Boot 2.6+ 存在路径匹配冲突）迁移至 springdoc 1.8.0（Boot 2.x / Java 8 兼容线的最终开源版），消除死依赖与反射兼容补丁，文档规范升级为 OpenAPI 3。

> 升级原则：保持 Boot 2.x 与 Java 8 兼容线，不做跨大版本迁移；版本覆盖集中在根 `pom.xml` 属性，便于审计与后续跟进。

**持续跟踪**：CI 内置 OWASP dependency-check 定时漏洞扫描（`.github/workflows/dependency-check.yml`，每周一 + 手动触发），聚合扫描全部 Maven 依赖，CVSS≥7 即失败并产出 HTML/JSON 报告；建议配置 `NVD_API_KEY` Secret 加速漏洞数据同步。

---

## 10. 安全测试

自动化测试分两层，均不依赖外部环境，`mvn test` / `mvn package` 可重复绿色运行：

- **单元测试**（JUnit 5）：覆盖安全组件与资金状态机的纯逻辑；
- **H2 集成测试**：以 H2 内存库（MySQL 兼容模式）加载**与生产同一份**建表脚本与种子数据（`litemall-db/sql/`，经 test-jar 共享），在真实 Spring 上下文中验证 DB 契约与应用装配。方言差异由测试初始化器做确定性转换（索引改名、转义还原等），不改生产代码与 SQL 脚本。

| 测试类 | 覆盖点 |
|---|---|
| `LoginGuardTest` | IP 限速、账号锁定/到期解锁、渐进延迟封顶 |
| `KaptchaCodeManagerTest` / `AdminAuthControllerKaptchaTest` | 图形验证码一次性消费、过期拒绝、常量时间比较、失败阈值触发 |
| `IpUtilTest` | 可信代理 XFF 最右回溯、CIDR 边界、伪造头忽略 |
| `CorsConfigTest` | 默认拒绝、模式字面量匹配、凭据开关 |
| `SecurityHeadersFilterTest` | 安全响应头附加、过滤链放行、不覆盖 Content-Type、HSTS 仅 HTTPS 语境（直连 TLS/可信代理）、伪造协议头忽略、CSP 仅下发报告模式头 |
| `HttpUtilTest` | 出站 HTTP 超时契约：上游静默时读超时在有界时间内返回、正常响应完整读取响应体 |
| `AdminAuthControllerSessionTest` | 登录会话轮换：新ID签发、旧会话停用、认证状态与属性迁移、旧ID不再认证、Cookie 同步 |
| `AdminRoleControllerTest` | 角色增删改与授权分配审计留痕、超级权限变更拒绝并记失败审计 |
| `SqlInjectionFilterTest` | 高置信封禁、编码绕过、密码豁免、过期放行、可信 IP 防嫁祸 |
| `RateLimiterTest` / `RateLimitFilterTest` | 令牌桶突发/补充/并发原子扣减、双层限速阈值、429 与 Retry-After、预检与豁免路径、伪造 XFF 不绕过、兑换码入口共享敏感预算 |
| `CharUtilTest` / `BCryptHashTest` / `BCryptTest` / `BcryptTest` | SecureRandom 字符集与随机性、BCrypt 盐格式 fail-fast、已知向量、加盐校验 |
| `JwtHelperTest` | 弱密钥 fail-fast、令牌篡改拒绝、有效期不放宽 |
| `CaptchaCodeManagerTest` | 一次性消费、失败作废、冷却、IP/日频控 |
| `WxOrderServicePayFlowTest` | 支付幂等、取消单拒付、金额复核、乐观锁、零元通道、团购成团 |
| `WxOrderServiceSubmitFlowTest` | 占券双花拒单、库存超卖回滚、参团超员/重复/自参拒绝 |
| `WxOrderServiceCancelFlowTest` | 取消幂等、已支付拒取消、还券幂等 |
| `WxCouponServiceClaimFlowTest` | 总量/限领锁内复核、过期下架拒绝 |
| `AdminAftersaleServiceRefundFlowTest` | 按真实类型回库、并发双退款串行、已退款幂等 |
| `HtmlSanitizerTest` | 服务端富文本白名单净化 |
| `SensitiveFieldSerializationTest` | 密码哈希只写不读、会话密钥/openid 序列化与反序列化双向屏蔽、toString 敏感字段脱敏 |
| `AdminUserControllerTest` | 会员编辑白名单（敏感字段拒写）、缺 id 拒绝、更新失败码 |
| `AdminDefaultPasswordCheckerTest` | 种子默认口令识别（真实哈希已知向量）、上游默认口令、强口令不误报、空/畸形哈希安全跳过、告警不阻断启动 |
| `StorageFileTypesTest` | 任意文件类型兼容、高风险扩展拒绝、MIME 推导与内联/下载判定 |
| `MapperReturnTest` / `StockTest` | Mapper 影响行数契约、库存条件扣减（不足拒绝、不为负） |
| `StatMapperTest` | 经营统计按日聚合、仅计已完成订单、日期区间过滤生效、区间外不计入 |
| `LitemallOrderQueryVoTest` | 订单列表查询参数化：注入特征字符串按字面量匹配返回空、按用户/收货电话/支付交易号过滤与分页、管理员备注更新与清空 |
| `AdminOrderOperationTest` / `AdminGoodsServiceTest` | 批量发货整批校验后才更新（任一非法不更新任何订单）、备注仅写备注字段并限长、商品批量上下架与批量修改类目品牌参数校验及存在性校验 |
| `DbTest` / `DbConfigTest` / `CoreConfigTest` / `AdminConfigTest` / `WxConfigTest` / `AllinoneConfigTest` | 各部署形态完整上下文启动冒烟、配置合并、数据源接管、聚合部署 OpenAPI 分组共存与各组元信息独立 |
| `AdminOpenApiConfigurationTest` / `WxOpenApiConfigurationTest` | OpenAPI 文档分组名与扫描包边界、文档元信息契约 |
| `ActuatorMonitoringTest` | prometheus 端点产出指标与服务标签、health 探活可用、未暴露端点（env）404、Prometheus 注册器装配 |
| `PermissionTest` | 控制器权限注解扫描完整性（按钮级权限数据来源） |
| `CreateShareImageTest` | 分享图合成与存储管线（小程序码 API 以本地替身隔离） |
| `LocalStorageTest` / `AsyncTest` / `TaskTest` | 本地存储读写删闭环与路径穿越防护、@Async 有界线程池执行、延时任务调度顺序 |

仅 7 个依赖真实外部凭据/网络的测试（短信、邮件、阿里云/腾讯云/七牛存储、物流查询、mysqldump 备份）保留为 IDE 手工集成测试入口，不纳入自动化构建。

后端自动化测试合计 278 项（litemall-db 30 / litemall-core 117 / litemall-wx-api 70 / litemall-admin-api 55 / litemall-all 6）；管理后台前端另有 Jest 单元测试 12 项（`litemall-admin/tests/unit`，CI 执行 `npm run test:unit`）。

---

## 11. 生产部署安全检查清单

- [ ] `LITEMALL_DB_URL` 覆盖为生产库，`sslMode=REQUIRED`（至少 `PREFERRED`），移除 `allowPublicKeyRetrieval`；账号密码经环境变量注入，不使用仓库默认值。
- [ ] 修改种子管理员账号（`admin123`/`promotion123`/`mall123`）的默认口令；启动时若仍在使用默认口令会输出 WARN（`AdminDefaultPasswordChecker`），应作为上线前必改项。
- [ ] `litemall.wx.jwt-secret`（或 `LITEMALL_WX_JWT_SECRET`）配置 ≥32 字符的随机密钥，多实例部署保持一致。
- [ ] `litemall.admin.cookie-secure=true`，站点全程 HTTPS。
- [ ] `litemall.cors.allowed-origins` 配置为实际前端域名，不开启 `allow-credentials` 除非必要。
- [ ] `litemall.security.trusted-proxies` 配置为实际反向代理/负载均衡网段（未配置则不信任转发头）。
- [ ] 接口限流默认开启（普通 20 次/秒、敏感 10 次/分钟），按实际流量评估 `litemall.security.rate-limit.*` 阈值；限流与 IP 封禁均依赖可信代理配置取真实客户端 IP。
- [ ] `springdoc.api-docs.enabled=false` 且 `springdoc.swagger-ui.enabled=false`，关闭接口文档面。
- [ ] 按需开启 `litemall_mall_ipblacklist` 系统配置，启用请求级注入检测与 IP 封禁。
- [ ] 确认 actuator 仅暴露 health 与 prometheus（默认已配置）。prometheus 端点无应用层鉴权，安全依赖网络隔离：**安全组/防火墙不得对公网开放应用端口（8080）**，公网入口只留反向代理的 80/443（nginx 已对其余 actuator 路径 `deny all`）；容器部署注意 compose 端口映射默认绑 0.0.0.0，反向代理同机时建议改 `127.0.0.1:8080:8080`（详见 §8.2 安全边界警示）。
- [ ] 发布重启用 SIGTERM 触发优雅停机（`stop.sh` 默认行为），勿用 `kill -9`；容器部署确认 `stop_grace_period` ≥120s（compose 已配置）；前置负载均衡时先摘流再停机。
- [ ] 会话超时 `litemall.admin.session-timeout-minutes` 按运营要求收紧。
- [ ] 定期执行 `GET /admin/order/reconciliation` 对账，异常单人工核实后走退款流程。
- [ ] 关注根 `pom.xml` 依赖覆盖版本的安全公告，及时跟进补丁。