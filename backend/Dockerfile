# Build
FROM eclipse-temurin:21.0.13.1_2-jdk-alpine AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -DskipTests package

# Run
FROM eclipse-temurin:21.0.13.1_2-jre-alpine
RUN addgroup -S surepay && adduser -S surepay -G surepay
WORKDIR /app
COPY --from=build /workspace/target/surepay-backend-*.jar app.jar
USER surepay
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
