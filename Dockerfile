# syntax=docker/dockerfile:1

# ---- build stage: compile and package (tests run in CI, which has Docker for Testcontainers)
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# Git on Windows may check the script out with CRLF line endings.
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
# Resolve dependencies first so this layer is cached until pom.xml changes.
RUN ./mvnw -q -B dependency:go-offline
COPY src/ src/
RUN ./mvnw -q -B -DskipTests package \
    && mkdir -p target/extracted \
    && java -Djarmode=tools -jar target/autopass-*.jar extract --layers --destination target/extracted

# ---- runtime stage: JRE only, non-root, layered jar for better image caching
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home autopass
WORKDIR /app
COPY --from=build /workspace/target/extracted/dependencies/ ./
COPY --from=build /workspace/target/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/target/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/target/extracted/application/ ./
USER autopass
EXPOSE 8080 9090
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "autopass-0.0.1-SNAPSHOT.jar"]
