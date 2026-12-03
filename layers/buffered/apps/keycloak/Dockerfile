FROM quay.io/keycloak/keycloak:26.8.1

COPY realm-clinic.json /opt/keycloak/data/import/clinic-realm.json
COPY themes/ /opt/keycloak/themes/

ENV KC_HEALTH_ENABLED=true
ENV KC_METRICS_ENABLED=true
