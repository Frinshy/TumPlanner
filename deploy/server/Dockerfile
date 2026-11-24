# dist/ is the server distribution (./gradlew :server:installDist), copied in by CI or deploy/build.sh.
FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -H -u 10001 app
COPY dist/ /opt/server/
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["/opt/server/bin/server"]
