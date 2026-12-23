FROM quay.io/keycloak/keycloak:26.8.4-2
ARG PACKAGE_UPDATE_CACHE_BUSTER=0
COPY --chmod=0755 infra/keycloak/keycloak-entrypoint.sh /usr/local/bin/keycloak-entrypoint.sh
COPY infra/keycloak/realm/monster-tamer.json /opt/keycloak/data/import/monster-tamer.json
COPY infra/keycloak/HttpCheck.java /opt/keycloak/support/HttpCheck.java
COPY infra/keycloak/themes /opt/keycloak/themes
RUN /opt/keycloak/bin/kc.sh build --db=postgres --health-enabled=true --metrics-enabled=true
ENTRYPOINT ["/usr/bin/env", "bash", "/usr/local/bin/keycloak-entrypoint.sh"]
