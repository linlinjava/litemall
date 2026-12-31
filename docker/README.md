## docker

### 项目打包

1. 在服务器或者开发机打包项目到docker；
    ```
    cd litemall
    cat ./litemall-db/sql/litemall_schema.sql > ./docker/db/init-sql/litemall.sql
    cat ./litemall-db/sql/litemall_table.sql >> ./docker/db/init-sql/litemall.sql
    cat ./litemall-db/sql/litemall_data.sql >> ./docker/db/init-sql/litemall.sql
    
    cd ./litemall-admin
    npm install --registry=https://registry.npmmirror.com
    npm run build:dep
    
    cd ..
    mvn clean package
    cp -f ./litemall-all/target/litemall-all-*-exec.jar ./docker/litemall/litemall.jar
    ```
    这里的工作是：
    1. 把数据库文件拷贝到docker/db文件夹
    2. 编译litemall-admin项目
    3. 编译litemall-all模块，同时把litemall-admin编译得到的静态文件拷贝到
       litemall-all模块的static目录
       
2. 修改litemall文件夹下面的*.yml外部配置文件，当litemall-all模块启动时会
    加载外部配置文件，而覆盖默认jar包内部的配置文件。
    例如，配置文件中一些地方需要设置成远程服务器的IP地址
    
此时docker部署包结构如下：

* bin

存放远程服务器运行的脚本，包括deploy.sh脚本和reset.sh脚本

* db

存放litemall数据库文件

* litemall

存放远程服务器运行的代码，包括litemall-all二进制可执行包和litemall外部配置文件

* util

存放开发服务器运行的脚本，包括package.sh脚本和lazy.sh脚本。
由于是本地开发服务器运行，因此开发者可以不用上传到远程服务器。

* docker-compose.yml

Compose 编排文件：MySQL 8.0 + 应用两个服务。应用镜像基于 eclipse-temurin:8-jre，
内置 curl 健康探针；MySQL 配就绪探针，应用经 `depends_on: service_healthy` 待库就绪后启动。
运行 `docker compose` 命令编排（Compose v2，`version` 键已废弃不再声明）。

### 项目部署

1. 云服务器环境安装 Docker（含 Compose v2 插件，即 `docker compose` 命令；MySQL 与 JRE 无需安装，由镜像自带）。
   此外请确保云服务器的安全组已经允许相应的端口。
   **安全提示**：安全组按最小原则开放——生产环境公网只放行 80/443（反向代理），8080（应用）与 3306（MySQL）仅内网可达。应用的 `/actuator/prometheus` 监控端点无应用层鉴权，8080 若暴露公网将直接泄露运行指标（详见 `doc/security.md` §8.2）。下文以公网 IP 直连 8080 仅作快速部署验证；反向代理同机部署时，建议将 compose 端口映射改为 `127.0.0.1:8080:8080`（默认绑 0.0.0.0）。

2. 运行 docker compose
    ```bash
    cd /home/ubuntu/docker
   sudo docker compose up -d
    ```

3. 测试是否部署成功(xxx.xxx.xxx.xxx是云服务器IP）：
    ```
    http://xxx.xxx.xxx.xxx:8080/wx/index/index
    http://xxx.xxx.xxx.xxx:8080/admin/auth/kaptcha
    http://xxx.xxx.xxx.xxx:8080/#/login
    ```

4. 可选：启用告警提醒（企业微信 / 钉钉群机器人 Webhook）。在 `docker/docker-compose.yml` 的 `litemall.environment` 中已有占位，推荐在 `docker/` 目录下建 `.env` 文件填写（compose 会自动代入 `${...}`）：
    ```bash
    LITEMALL_MONITOR_WEBHOOK_URL=https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=<机器人key>
    # 仅钉钉机器人「加签」需要；企业微信机器人留空
    LITEMALL_MONITOR_WEBHOOK_SECRET=
    ```
    再执行 `sudo docker compose up -d` 重建容器生效。URL 与密钥只从环境变量注入，不写入仓库、不落日志；未配置时告警只写应用日志、不推送。告警在新出现与恢复时各推一次，持续存在不重复推送；规则与阈值见 `doc/admin.md` §4.1.6。

### 部署约束与上线前检查单

**单实例约束（硬约束）**

本系统按**单实例**设计，同一数据库上**禁止启动第二个实例**（双活、多副本、`docker compose up --scale` 都不行）：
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

* util/package.sh

在开发服务器运行可以自动项目打包

* util/lazy.sh

在开发服务器运行可以自动项目打包、项目上传远程服务器、自动登录系统执行项目部署脚本。
    
注意：
> 1. 开发者需要在util/lazy.sh中设置相应的远程服务器登录账号和密钥文件路径。
> 2. 开发者需要在bin/reset.sh设置远程服务器的MySQL的root登录账户。
    
* bin/deploy.sh

在远程服务器运行可以自动部署服务。应用已启用优雅停机，`docker-compose.yml` 为 litemall
服务设置 `stop_grace_period: 120s`：`docker compose down/stop` 发出 SIGTERM 后等待在途请求
与异步任务收尾再退出，避免默认 10 秒强杀切断下单/支付回调。请勿对该容器使用 `docker kill`。

* bin/reset.sh

在远程服务器运行可以自动项目导入数据、删除本地上传图片、再执行bin/deploy.sh部署服务。

注意：
> 开发者需要在bin/reset.sh设置远程服务器的MySQL的root登录账户。

总结，当开发者设置好配置信息以后，可以在本地运行lazy.sh脚本自动一键部署:
```bash
cd litemall
./docker/util/lazy.sh
```

不过由于需要设置的信息会包含敏感安全信息，强烈建议开发者参考这里的docker文件夹，
然后实现自己的docker文件夹，妥善处置外部配置文件和脚本中的敏感安全信息!!!