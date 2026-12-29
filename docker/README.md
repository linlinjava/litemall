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