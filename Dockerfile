FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

COPY . .
RUN chmod +x ./gradlew
# Replace :eam-core:jvmJar with the exact task from `./gradlew tasks --all`
RUN ./gradlew :eam-core:jvmJar --no-daemon -x test --stacktrace

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

ENV APP_HOST=0.0.0.0
ENV APP_PORT=8081
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

COPY --from=build /app/**/build/libs/*.jar /app/app.jar

EXPOSE 8081
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]