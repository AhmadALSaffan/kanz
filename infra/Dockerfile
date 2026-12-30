# Build the files first: ./gradlew :server:installDist
FROM eclipse-temurin:27-jre-alpine-3.24
# The base image is rebuilt less often than its packages are fixed.
RUN apk upgrade --no-cache && addgroup -S -g 10001 kanz && adduser -S -u 10001 -G kanz -H -s /sbin/nologin kanz
COPY --chown=root:root build/install/server /opt/kanz
USER 10001:10001
WORKDIR /opt/kanz
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/tmp"
EXPOSE 8080
ENTRYPOINT ["/opt/kanz/bin/server"]
