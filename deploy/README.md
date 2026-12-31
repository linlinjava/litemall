## deploy

### 项目打包

1. 在服务器或者开发机打包项目到deploy；
    ```
    cd litemall
    cat ./litemall-db/sql/litemall_schema.sql > ./deploy/db/litemall.sql
    cat ./litemall-db/sql/litemall_table.sql >> ./deploy/db/litemall.sql
    cat ./litemall-db/sql/litemall_data.sql >> ./deploy/db/litemall.sql
    
    cd ./litemall-admin
    npm install --registry=https://registry.npmmirror.com
    npm run build:dep
    
    cd ..
    mvn clean package
    cp -f ./litemall-all/target/litemall-all-*-exec.jar ./deploy/litemall/litemall.jar
    ```
    这里的工作是：
    1. 把数据库文件拷贝到deploy/db文件夹
    2. 编译litemall-admin项目
    3. 编译litemall-all模块，同时把litemall-admin编译得到的静态文件拷贝到
       litemall-all模块的static目录
       
2. 修改litemall文件夹下面的*.yml外部配置文件，当litemall-all模块启动时会
    加载外部配置文件，而覆盖默认jar包内部的配置文件。
    例如，配置文件中一些地方需要设置成远程服务器的IP地址
    
此时deploy部署包结构如下：

* bin

存放远程服务器运行的脚本，包括deploy.sh脚本和reset.sh脚本

* db

存放litemall数据库文件

* litemall

存放远程服务器运行的代码，包括litemall-all二进制可执行包和litemall外部配置文件

* util
存放开发服务器运行的脚本，包括package.sh脚本和lazy.sh脚本。
由于是本地开发服务器运行，因此开发者可以不用上传到远程服务器。

### 项目部署

1. 远程服务器环境（MySQL和JDK1.8）已经安装好，请确保云服务器的安全组已经允许相应的端口。
   **安全提示**：安全组按最小原则开放——生产环境公网只放行 80/443（nginx 反向代理），8080（应用）与 3306（MySQL）仅内网可达。应用的 `/actuator/prometheus` 监控端点无应用层鉴权，8080 若暴露公网将直接泄露运行指标（详见 `doc/security.md` §8.2）。下文以公网 IP 直连 8080 仅作快速部署验证，验证完成后应收紧。
2. 导入db/litemall.sql
    ```bash
    cd /home/ubuntu/deploy/db
    mysql -h localhost -u $ROOT -p$PASSWORD < litemall.sql
    ```
3. 启动服务
    ```bash
    sudo service litemall stop
    sudo ln -f -s /home/ubuntu/deploy/litemall/litemall.jar /etc/init.d/litemall
    sudo service litemall start
    ```
4. 测试是否部署成功(xxx.xxx.xxx.xxx是云服务器IP）：
    ```
    http://xxx.xxx.xxx.xxx:8080/wx/index/index
    http://xxx.xxx.xxx.xxx:8080/admin/auth/kaptcha
    http://xxx.xxx.xxx.xxx:8080/#/login
    ```

4. 可选：启用告警提醒（企业微信 / 钉钉群机器人 Webhook）。编辑 `deploy/litemall/application.yml` 的 `litemall.monitor.alert` 段：
    ```yaml
    litemall:
      monitor:
        alert:
          webhook-url: https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=<机器人key>
          # 仅钉钉机器人「加签」需要；企业微信机器人留空
          webhook-secret:
    ```
    或通过启动进程的环境变量 `LITEMALL_MONITOR_WEBHOOK_URL` / `LITEMALL_MONITOR_WEBHOOK_SECRET` 注入（外部 yml 优先于 jar 内默认配置）。修改后重启服务生效。URL 与密钥不写入仓库、不落日志；未配置时告警只写应用日志、不推送。告警在新出现与恢复时各推一次，持续存在不重复推送；规则与阈值见 `doc/admin.md` §4.1.6。

### 部署约束与上线前检查单

**单实例约束（硬约束）**

本系统按**单实例**设计，同一数据库上**禁止启动第二个实例**（双活、多副本、蓝绿同时在线都不行）：
限流令牌桶（`RateLimitFilter`）、登录失败锁定（`LoginGuard`）、短信/验证码频控（`KaptchaCodeManager`）、
管理端会话（Shiro 默认内存会话，重启即掉登录态）、订单超时取消的 `DelayQueue`（只有建单实例会消费）、
`@Scheduled` 定时任务（`OrderJob` / `CouponJob` / `DbJob` 会在两个实例各跑一遍，备份互相覆盖）全部是进程内状态。
单实例下也不会重复执行；扩容只做**纵向升规格**（CPU / 内存 / 磁盘），容量口径见 `doc/performance.md` 第 6 章。

**上线前检查单**

1. 修改种子账号的默认口令（启动日志里有默认口令告警，上线前应清零）。
2. 生产环境关闭接口文档：`springdoc.api-docs.enabled=false`、`springdoc.swagger-ui.enabled=false`。
3. 替换默认的敏感密钥配置（JWT / 会话密钥等，以 `application*.yml` 中实际项为准），不要沿用仓库默认值。
4. 安全组按最小原则：公网只放行 80/443，8080 与 3306 仅内网；nginx 不得放行 `/actuator/`。
5. 启用 HTTPS 后将 `litemall.admin.cookie-secure` 置为 `true`。
6. 确认本版本 schema 变更 SQL 已执行（本仓库不做自动迁移，人工执行）：升级说明写在 `CHANGELOG.md`，
   执行后用 `SHOW INDEX FROM <table>` 与建表脚本 `litemall-db/sql/litemall_table.sql` 核对一致。
7. 确认磁盘足够容纳日志与备份（建议 ≥ 20 GB；`DbJob` 每日 dump 到本地 `backup/`，保留 7 天）。

### 项目辅助脚本

在前面的项目打包和项目部署中都是采用手动命令来部署。
这里可以写一些脚本简化：

* util/packet.sh

在开发服务器运行可以自动项目打包

* util/lazy.sh

在开发服务器运行可以自动项目打包、项目上传远程服务器、自动登录系统执行项目部署脚本。
    
注意：
> 1. 开发者需要在util/lazy.sh中设置相应的远程服务器登录账号和密钥文件路径。
> 2. 开发者需要在bin/reset.sh设置远程服务器的MySQL的root登录账户。
    
* bin/deploy.sh

在远程服务器运行可以自动部署服务。应用已启用优雅停机：脚本先向旧进程发送 SIGTERM，
等待在途请求与异步任务收尾、旧进程完全退出后再启动新进程（最长等待 120 秒，超时中止部署）。
请勿在脚本之外直接 `kill -9` 旧进程，以免丢失在途下单/支付回调。

* bin/reset.sh

在远程服务器运行可以自动项目导入数据、删除本地上传图片、再执行bin/deploy.sh部署服务。

注意：
> 开发者需要在bin/reset.sh设置远程服务器的MySQL的root登录账户。

总结，当开发者设置好配置信息以后，可以在本地运行lazy.sh脚本自动一键部署:
```bash
cd litemall
./deploy/util/lazy.sh
```

不过由于需要设置的信息会包含敏感安全信息，强烈建议开发者参考这里的deploy文件夹，
然后实现自己的deploy文件夹，妥善处置外部配置文件和脚本中的敏感安全信息!!!