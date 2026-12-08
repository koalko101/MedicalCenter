FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
RUN mvn -B -pl layers/storage/apps/sensitive-data-repository -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10003 --create-home storageapp
WORKDIR /app
COPY --from=build /workspace/layers/storage/apps/sensitive-data-repository/target/sensitive-data-repository-1.0.0.jar /app/storage.jar
USER 10003
EXPOSE 8080 8081
ENTRYPOINT ["java", "-Xms96m", "-Xmx192m", "-XX:MaxMetaspaceSize=96m", "-jar", "/app/storage.jar"]
