FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /workspace
COPY .mvn/maven.config .mvn/maven.config
COPY pom.xml ./
COPY backend/pom.xml backend/pom.xml
COPY backend/libs/monster-stats/pom.xml backend/libs/monster-stats/pom.xml
COPY backend/libs/service-auth/pom.xml backend/libs/service-auth/pom.xml
COPY backend/services/player-profile/pom.xml backend/services/player-profile/pom.xml
COPY backend/services/monster-catalog/pom.xml backend/services/monster-catalog/pom.xml
COPY backend/services/collection-team/pom.xml backend/services/collection-team/pom.xml
COPY backend/services/encounter/pom.xml backend/services/encounter/pom.xml
COPY backend/services/economy-progression/pom.xml backend/services/economy-progression/pom.xml
COPY backend/services/encounter-history/pom.xml backend/services/encounter-history/pom.xml
COPY backend/game-bff/pom.xml backend/game-bff/pom.xml
COPY backend/libs/monster-stats/src backend/libs/monster-stats/src
COPY backend/libs/service-auth/src backend/libs/service-auth/src
COPY backend/services/collection-team/src backend/services/collection-team/src
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -ntp -pl backend/services/collection-team -am -DskipTests package

FROM registry.access.redhat.com/ubi9/openjdk-25-runtime:1.24
ARG PACKAGE_UPDATE_CACHE_BUSTER=0
USER root
RUN microdnf update -y && microdnf clean all
COPY --from=build --chown=185:root /workspace/backend/services/collection-team/target/quarkus-app/lib/ /deployments/lib/
COPY --from=build --chown=185:root /workspace/backend/services/collection-team/target/quarkus-app/*.jar /deployments/
COPY --from=build --chown=185:root /workspace/backend/services/collection-team/target/quarkus-app/app/ /deployments/app/
COPY --from=build --chown=185:root /workspace/backend/services/collection-team/target/quarkus-app/quarkus/ /deployments/quarkus/
COPY --chmod=0755 backend/container-entrypoint.sh /usr/local/bin/container-entrypoint.sh
ENV LANGUAGE='en_US:en' \
    JAVA_OPTS_APPEND='-Dquarkus.http.host=0.0.0.0 -Djava.util.logging.manager=org.jboss.logmanager.LogManager' \
    JAVA_APP_JAR='/deployments/quarkus-run.jar'
EXPOSE 8443
USER 185
ENTRYPOINT ["/usr/local/bin/container-entrypoint.sh"]
