# Stage 1: Build JAR
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .

# Кэшируем maven-зависимости
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B dependency:go-offline

COPY src ./src

# Сборка без тестов (тесты с обучением гоняются в CI)
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -DskipTests package

# Stage 2: Runtime
FROM eclipse-temurin:21-jre

WORKDIR /app

# Копируем скомпилированный JAR
COPY --from=build /app/target/*.jar app.jar

# Копируем артефакты модели (vocab.json, config.json, checkpoint модели)
COPY artifacts ./artifacts

# Переменные окружения для DJL и JVM
ENV SERVER_PORT=8085 \
    DJL_CACHE_DIR=/app/.djl.ai \
    JAVA_TOOL_OPTIONS="-Xmx1536m"

EXPOSE 8085

ENTRYPOINT ["java", "-jar", "app.jar"]