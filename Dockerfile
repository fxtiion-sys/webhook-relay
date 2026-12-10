
# Stage 1: Build the application
FROM eclipse-temurin:21-jdk AS build

WORKDIR /app

COPY gradlew build.gradle settings.gradle ./
COPY gradle/ gradle/

RUN chmod +x gradlew

COPY src/ src/

RUN ./gradlew bootJar --no-daemon --max-workers=2 \
    -Dorg.gradle.jvmargs="-Xms128m -Xmx768m -XX:MaxMetaspaceSize=384m"

# Stage 2: Run the application
FROM eclipse-temurin:21-jre

WORKDIR /app

RUN groupadd --system appgroup && \
    useradd --system --gid appgroup --no-create-home appuser

COPY --from=build /app/build/libs/webhook-relay-0.0.1-SNAPSHOT.jar app.jar

USER appuser

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]