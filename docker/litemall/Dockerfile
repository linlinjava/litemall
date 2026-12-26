FROM openjdk:8-jre
COPY application.yml application.yml
COPY litemall.jar litemall.jar
# 容器探活：actuator 仅暴露 health 端点；start-period 预留 Spring Boot 启动时间
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java","-Djava.security.egd=file:/dev/./urandom","-jar","litemall.jar"]