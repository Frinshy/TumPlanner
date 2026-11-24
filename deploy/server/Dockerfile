# The distribution is built on the dev machine or CI (./gradlew :server:installDist) and copied to deploy/server/dist by deploy.sh.
FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -H -u 10001 app
COPY dist/ /opt/server/
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["/opt/server/bin/server"]
