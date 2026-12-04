FROM node:24-alpine AS frontend
WORKDIR /frontend
COPY layers/buffered/apps/gateway/frontend/package.json ./package.json
RUN npm install
COPY layers/buffered/apps/gateway/frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
COPY --from=frontend /frontend/dist/ /workspace/layers/buffered/apps/gateway/src/main/resources/static/appointments-app/
RUN mvn -B -pl layers/buffered/apps/gateway -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --create-home gateway
WORKDIR /app
COPY --from=build /workspace/layers/buffered/apps/gateway/target/gateway-1.0.0.jar /app/gateway.jar
USER 10001
EXPOSE 8080 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/gateway.jar"]
