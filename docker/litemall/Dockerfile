# Eclipse Temurin 是 Adoptium 社区维护的 OpenJDK 发行版镜像；
# 官方 openjdk 镜像已停止更新，故弃用 openjdk:8-jre
FROM eclipse-temurin:8-jre

# 健康探针依赖 curl，基础镜像未内置，显式安装并清理 apt 缓存控制镜像体积
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

COPY application.yml application.yml
COPY litemall.jar litemall.jar

# 容器探活：actuator 仅暴露 health 端点；start-period 预留 Spring Boot 启动时间
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1

# MaxRAMPercentage 使堆内存随容器内存限额自适应（Java 8u191+ 默认开启容器支持）；
# 未设限额时按宿主机内存计算，部署时建议为容器配置 memory 上限
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75.0","-Djava.security.egd=file:/dev/./urandom","-jar","litemall.jar"]