FROM maven:3.9.11-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY backend/pom.xml backend/pom.xml
COPY backend/libs/legacy-iam-user-storage/pom.xml backend/libs/legacy-iam-user-storage/pom.xml
COPY backend/libs/legacy-iam-user-storage/src backend/libs/legacy-iam-user-storage/src
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -ntp -f backend/libs/legacy-iam-user-storage/pom.xml -Dmaven.test.skip=true package dependency:copy-dependencies -DincludeGroupIds=org.mindrot,org.jetbrains.kotlin -DoutputDirectory=target/dependency

FROM quay.io/keycloak/keycloak:26.8.2
COPY --from=build /workspace/backend/libs/legacy-iam-user-storage/target/legacy-iam-user-storage-*.jar /opt/keycloak/providers/
COPY --from=build /workspace/backend/libs/legacy-iam-user-storage/target/dependency/*.jar /opt/keycloak/providers/
COPY --chmod=0755 infra/keycloak/keycloak-entrypoint.sh /usr/local/bin/keycloak-entrypoint.sh
COPY infra/keycloak/realm/monster-tamer.json /opt/keycloak/data/import/monster-tamer.json
COPY infra/keycloak/HttpCheck.java /opt/keycloak/support/HttpCheck.java
COPY infra/keycloak/themes /opt/keycloak/themes
RUN /opt/keycloak/bin/kc.sh build --db=postgres --health-enabled=true --metrics-enabled=true
ENTRYPOINT ["/usr/bin/env", "bash", "/usr/local/bin/keycloak-entrypoint.sh"]
