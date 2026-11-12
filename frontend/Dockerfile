FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY kotlin-js-store ./kotlin-js-store
RUN chmod +x gradlew && ./gradlew kotlinNpmInstall --no-daemon
COPY . .
RUN chmod +x gradlew && ./gradlew jsBrowserDistribution --no-daemon

FROM nginx:stable-alpine AS run
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/build/dist/js/productionExecutable /usr/share/nginx/html
ARG APP_VERSION=dev
RUN echo "$APP_VERSION" > /usr/share/nginx/html/version.txt
EXPOSE 80
