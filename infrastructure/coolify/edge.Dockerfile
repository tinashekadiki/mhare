# syntax=docker/dockerfile:1
# Author: Tinashe K
FROM node:24-bookworm-slim AS portal-dependencies
WORKDIR /workspace
COPY package.json package-lock.json ./
COPY apps/admin-portal/package.json apps/admin-portal/
COPY apps/applicant-portal/package.json apps/applicant-portal/
COPY apps/student-portal/package.json apps/student-portal/
COPY apps/ui-workbench/package.json apps/ui-workbench/
COPY packages/portal-shell/package.json packages/portal-shell/
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY packages/portal-shell/ packages/portal-shell/
ARG EMHARE_OIDC_ISSUER
ARG EMHARE_WEB_CLIENT_ID=emhare-web
ARG EMHARE_CLARITY_PROJECT_ID
ENV VITE_EMHARE_MOUNT_PATH=/mhare \
    VITE_EMHARE_API_BASE=/mhare \
    VITE_EMHARE_OIDC_ISSUER=${EMHARE_OIDC_ISSUER} \
    VITE_EMHARE_OIDC_CLIENT_ID=${EMHARE_WEB_CLIENT_ID} \
    VITE_EMHARE_CLARITY_PROJECT_ID=${EMHARE_CLARITY_PROJECT_ID} \
    NUXT_TELEMETRY_DISABLED=1
RUN test -n "$EMHARE_OIDC_ISSUER"

# Share the build cache and limit generation to one Node process group on Events.
# Coolify's checkout can be owner-only, and nginx workers then answer 403 for copied public files.
FROM portal-dependencies AS student-portal
COPY apps/student-portal/ apps/student-portal/
RUN --mount=type=cache,id=emhare-nuxt,target=/root/.cache,sharing=locked \
    NUXT_APP_BASE_URL=/mhare/ npm exec --workspace @emhare/student-portal -- nuxt generate \
    && chmod -R a+rX apps/student-portal/.output/public

FROM portal-dependencies AS applicant-portal
COPY apps/applicant-portal/ apps/applicant-portal/
RUN --mount=type=cache,id=emhare-nuxt,target=/root/.cache,sharing=locked \
    NUXT_APP_BASE_URL=/mhare/applicant/ npm exec --workspace @emhare/applicant-portal -- nuxt generate \
    && chmod -R a+rX apps/applicant-portal/.output/public

FROM portal-dependencies AS admin-portal
COPY apps/admin-portal/ apps/admin-portal/
RUN --mount=type=cache,id=emhare-nuxt,target=/root/.cache,sharing=locked \
    NUXT_APP_BASE_URL=/mhare/staff/ npm exec --workspace @emhare/admin-portal -- nuxt generate \
    && chmod -R a+rX apps/admin-portal/.output/public

FROM nginx:stable-alpine
ENV EMHARE_S3_AUTHORITY=rustfs:9000 \
    EMHARE_GATEWAY_AUTHORITY=api-gateway:8080 \
    NGINX_ENVSUBST_FILTER="^EMHARE_(S3|GATEWAY)_AUTHORITY$"
COPY infrastructure/coolify/check-portal-api.sh /usr/local/bin/check-portal-api.sh
COPY infrastructure/coolify/nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=student-portal /workspace/apps/student-portal/.output/public/ /usr/share/nginx/html/mhare/
COPY --from=applicant-portal /workspace/apps/applicant-portal/.output/public/ /usr/share/nginx/html/mhare/applicant/
COPY --from=admin-portal /workspace/apps/admin-portal/.output/public/ /usr/share/nginx/html/mhare/staff/
ARG EMHARE_SOURCE_REVISION
RUN test "$EMHARE_SOURCE_REVISION" != "missing-coolify-commit"
# The backend's commits are listed by the gateway at /mhare/api/release.
RUN printf '{"portals":"%s","builtAt":"%s","backend":"/mhare/api/release"}\n' \
      "$EMHARE_SOURCE_REVISION" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" > /usr/share/nginx/html/mhare/release.json \
 && chmod 0644 /usr/share/nginx/html/mhare/release.json
ARG EMHARE_OIDC_ISSUER
ARG EMHARE_WEB_CLIENT_ID=emhare-web
LABEL org.opencontainers.image.revision="${EMHARE_SOURCE_REVISION}" zw.ac.uz.emhare.service="edge" \
      zw.ac.uz.emhare.oidc-issuer="${EMHARE_OIDC_ISSUER}" zw.ac.uz.emhare.web-client-id="${EMHARE_WEB_CLIENT_ID}"
EXPOSE 80
