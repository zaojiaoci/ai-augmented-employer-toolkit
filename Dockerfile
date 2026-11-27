# =============================================================================
# 多阶段 Docker 构建
# 阶段一：Maven 编译（含依赖层缓存加速）
# 阶段二：JRE 运行时（仅含产物，镜像更小）
# =============================================================================

# ---- 构建阶段 ----
FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /app

# 先拷贝 pom.xml 下载依赖，利用 Docker 层缓存加速后续构建
COPY pom.xml .
RUN mvn dependency:go-offline -B -q 2>/dev/null || true

# 拷贝源码并编译打包
COPY src ./src
RUN mvn package -DskipTests -B -q

# ---- 运行阶段 ----
FROM eclipse-temurin:17-jre
WORKDIR /app

# 从构建阶段拷贝 jar（target 下仅有一个 jar 文件）
COPY --from=builder /app/target/*.jar app.jar

# 非 root 用户运行（安全最佳实践）
RUN groupadd -r appuser && useradd -r -g appuser appuser
USER appuser

EXPOSE 8089

# DashScope API Key 通过环境变量注入，不硬编码
ENV AI_DASHSCOPE_API_KEY=""
ENV JAVA_OPTS="-Xms256m -Xmx512m"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
