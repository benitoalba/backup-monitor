# Stage 1: build with Maven. Nothing from this stage reaches the final image except the
# two things copied below.
FROM maven:3.10.3-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package

# Stage 2: only a Java runtime, the jar and its libraries, with a user that isn't root.
FROM eclipse-temurin:25.0.5.1_2-jre-alpine-3.24
WORKDIR /app
COPY --from=build /build/target/lib lib
COPY --from=build /build/target/backup-monitor.jar .
# The only folder where the service writes: its log files, which Filebeat reads.
RUN mkdir /logs && chown 10001 /logs
USER 10001
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=20s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/health || exit 1
ENTRYPOINT ["java", "-jar", "backup-monitor.jar"]
