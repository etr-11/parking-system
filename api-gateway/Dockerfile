FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY . .
RUN mvn -B -pl api-gateway -am package -DskipTests
FROM eclipse-temurin:17-jre
COPY --from=build /src/api-gateway/target/api-gateway-1.0.0.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app.jar"]
