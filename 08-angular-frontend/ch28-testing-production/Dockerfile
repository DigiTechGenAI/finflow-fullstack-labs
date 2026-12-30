# Chapter 28 (ADR-028): the FinFlow web image. One image for every environment, configured when it starts.
# Build the app first - npm run image does both - because this file copies dist/ and never runs npm: the image
# holds exactly the files the tests ran against (tools/check-build.mjs checked them for the simulation).
# Base: nginx as a non-root user (uid 101), listening on 8080. Pinned by version and digest.
FROM nginxinc/nginx-unprivileged:1.30.6-alpine@sha256:f5116ed4606f3eb015dd4a8e28cb9b351476dc0ad4bc6e9f93b19cec130cdf03

ARG FINFLOW_VERSION=28.0.0
ENV FINFLOW_VERSION=${FINFLOW_VERSION} \
    NGINX_ENVSUBST_FILTER=^FINFLOW_
LABEL org.opencontainers.image.title="finflow-web" \
      org.opencontainers.image.version="${FINFLOW_VERSION}" \
      org.opencontainers.image.description="FinFlow Angular UI (educational simulation)"

COPY --chmod=0755 web/19-finflow.envsh web/21-finflow-verify.sh /docker-entrypoint.d/
COPY web/templates/ /etc/nginx/templates/
COPY dist/finflow-web/browser/ /usr/share/finflow/html/

HEALTHCHECK --interval=10s --timeout=3s --retries=3 CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
