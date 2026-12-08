FROM maven:3.9-eclipse-temurin-17 AS backend-build
WORKDIR /src
COPY backend/pom.xml .
COPY backend/src/main src/main
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:17-jre-jammy AS backend
WORKDIR /app
RUN mkdir uploads && chown 10001:10001 uploads
COPY --from=backend-build /src/target/*.jar /app/service.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]

FROM node:22-bookworm-slim AS frontend-build
WORKDIR /src
COPY frontend/package*.json .
RUN --mount=type=cache,target=/root/.npm npm ci --replace-registry-host=always --no-audit --no-fund
COPY frontend/ .
RUN npm run build

FROM nginx:stable-alpine AS web
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=frontend-build /src/dist/ /usr/share/nginx/html/
