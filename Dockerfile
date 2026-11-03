# syntax=docker/dockerfile:1
# FDS 공용 이미지. 모듈마다 Dockerfile 을 두지 않고 compose 에서 MODULE · APP 을 넘긴다 (M0 7b).
#   MODULE: Gradle 경로 (예: simulation:traffic-bot:app)
#   APP   : bootJar 이름 = 모듈 이름 (예: traffic-bot → traffic-bot.jar, fds.spring-service)
FROM eclipse-temurin:25-jdk AS build
ARG MODULE
ARG APP
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle \
    test -n "$MODULE" && test -n "$APP" \
    && chmod +x gradlew \
    && ./gradlew ":${MODULE}:bootJar" --no-daemon \
    && cp "$(echo "$MODULE" | tr ':' '/')/build/libs/${APP}.jar" /app.jar

FROM eclipse-temurin:25-jre AS run
WORKDIR /app
COPY --from=build /app.jar app.jar
USER 65534:65534
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]
