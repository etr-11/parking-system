FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY . .
RUN mvn -B -pl parking-service -am package -DskipTests
FROM eclipse-temurin:17-jre
COPY --from=build /src/parking-service/target/parking-service-1.0.0.jar /app.jar
EXPOSE 8082
ENTRYPOINT ["java","-jar","/app.jar"]
