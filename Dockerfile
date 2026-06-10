FROM eclipse-temurin:17-jre-alpine AS runtime

RUN addgroup -S autoreplay && adduser -S autoreplay -G autoreplay
USER autoreplay

WORKDIR /app

COPY agent-boot/target/agent-boot-*.jar app.jar

HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

EXPOSE 8080

ENTRYPOINT ["java", "-Xmx512m", "-Xms256m", "-jar", "app.jar"]
