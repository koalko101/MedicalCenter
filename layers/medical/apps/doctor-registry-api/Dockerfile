FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
RUN mvn -B -pl layers/medical/apps/doctor-registry-api -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10002 --create-home trustedapp
WORKDIR /app
COPY --from=build /workspace/layers/medical/apps/doctor-registry-api/target/doctor-registry-api-1.0.0.jar /app/doctor-registry-api.jar
USER 10002
EXPOSE 8080 8081
ENTRYPOINT ["java", "-Xms48m", "-Xmx96m", "-XX:MaxMetaspaceSize=64m", "-jar", "/app/doctor-registry-api.jar"]
