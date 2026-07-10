FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /workspace

COPY pom.xml .
COPY src ./src

RUN mvn -DskipTests package

FROM eclipse-temurin:17-jre

WORKDIR /app

RUN groupadd --system devforge \
    && useradd --system --gid devforge --home-dir /app --shell /usr/sbin/nologin devforge

COPY --from=build --chown=devforge:devforge /workspace/target/backend-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

USER devforge

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
