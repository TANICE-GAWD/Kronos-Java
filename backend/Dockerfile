FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
COPY internal/db ./internal/db
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/kronos-api-1.0.0.jar /app/kronos-api.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/kronos-api.jar"]
