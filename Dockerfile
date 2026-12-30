# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main ./src/main
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -ntp -Dmaven.test.skip=true package && \
    cp target/igreja-back-*.jar /build/application.jar && \
    jar tf /build/application.jar > /build/jar-contents && \
    ! grep -E 'BOOT-INF/lib/h2-|InitializeDemoAccounts|application-dev-h2.yaml' /build/jar-contents

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 igreja \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin igreja
WORKDIR /app
COPY --from=build /build/application.jar /app/application.jar
USER 10001:10001
ENV SPRING_PROFILES_ACTIVE=prod JAVA_TOOL_OPTIONS="-Xms128m -Xmx384m"
EXPOSE 8080
HEALTHCHECK --interval=20s --timeout=5s --start-period=90s --retries=5 \
    CMD ["curl", "--fail", "--silent", "--max-time", "4", "--output", "/dev/null", "http://127.0.0.1:8080/api/auth/registration/organizations"]
ENTRYPOINT ["java", "-jar", "/app/application.jar"]
