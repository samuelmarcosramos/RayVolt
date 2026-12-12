# Build stage: compile the jar with the Maven wrapper
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY src src
# Tests run in CI, not in the image build
# The cache mount keeps the downloaded dependencies between builds
RUN --mount=type=cache,target=/root/.m2 \
    for i in 1 2 3; do ./mvnw -q --version > /dev/null && break; sleep 15; done; \
    ./mvnw -q package -DskipTests

# Run stage: only the JRE and the jar
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
