# 与 Dockerfile.runtime 同步固定 Agent 版本和多架构镜像摘要；仅复制文件，不继承其 JVM 配置。
FROM apache/skywalking-java-agent:9.8.0-alpine@sha256:805086f04157b5e9046854fe385f73928e802a16be7606e67eb6d6e602941d2a AS skywalking-agent

RUN --mount=type=bind,source=scripts/prune-skywalking-plugins.sh,target=/tmp/prune-skywalking-plugins.sh \
    sh /tmp/prune-skywalking-plugins.sh /skywalking/agent/plugins

# ================================
# Stage 1: Build
# ================================
# Java 字节码与目标 CPU 无关，使用构建机原生平台，避免 QEMU 模拟编译。
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21-alpine AS builder

WORKDIR /app

# 依赖下载保存在 BuildKit 缓存中，POM 或源码变更时只补齐缺失项。
COPY pom.xml scripts/extract-image-layers.sh ./
COPY src/main ./src/main
RUN --mount=type=cache,target=/root/.m2/repository,sharing=locked \
    mvn -B -ntp package -Dmaven.test.skip=true \
    && sh extract-image-layers.sh target/*.jar .

# ================================
# Stage 2: Runtime
# ================================
FROM amazoncorretto:21.0.13-alpine3.24@sha256:d942d2e3e0f480c076ec10d03deac7444dc717bc25bb3e2bc5373676b7b6c406

# 时区
RUN apk add --no-cache curl tzdata fontconfig ttf-dejavu \
    && cp /usr/share/zoneinfo/Asia/Shanghai /etc/localtime \
    && echo "Asia/Shanghai" > /etc/timezone

ENV TZ=Asia/Shanghai

WORKDIR /app

# 创建非 root 用户，并固定 Agent 父目录时间，避免目录元数据改变复制层摘要。
RUN addgroup -g 1001 -S appgroup \
    && adduser -u 1001 -S appuser -G appgroup \
    && chown appuser:appgroup /app \
    && mkdir -p /opt/skywalking-agent \
    && touch -t 198001010000.00 /opt /opt/skywalking-agent

# 固定 Agent 必须先于任何应用层，避免代码更新使其复制层失效。
COPY --from=skywalking-agent --chown=appuser:appgroup /skywalking/agent/ /opt/skywalking-agent/
COPY --from=builder --chown=appuser:appgroup /app/extracted/dependencies/ ./
COPY --from=builder --chown=appuser:appgroup /app/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=appuser:appgroup /app/extracted/snapshot-dependencies/ ./
# 应用层独立生成，代码更新时 BuildKit 可直接复用镜像仓库中的前置层。
COPY --link --from=builder --chown=1001:1001 /app/extracted/application/ ./

USER appuser

EXPOSE 45678

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD ["curl", "--fail", "--silent", "--show-error", "--output", "/dev/null", "http://127.0.0.1:45679/actuator/health/container"]

ENV JAVA_OPTS="-Xms256m -Xmx512m -XX:+UseG1GC"
# Agent 默认不加载；部署时通过 JAVA_TOOL_OPTIONS 添加 -javaagent。
ENV SW_LOGGING_OUTPUT=CONSOLE

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
