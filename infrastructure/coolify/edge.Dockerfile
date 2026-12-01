# syntax=docker/dockerfile:1
# Author: Tinashe K
FROM node:24-bookworm-slim AS portals
WORKDIR /workspace
COPY package.json package-lock.json ./
COPY apps/ apps/
COPY packages/ packages/
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
ARG EMHARE_OIDC_ISSUER
ARG EMHARE_WEB_CLIENT_ID=emhare-web
ENV VITE_EMHARE_MOUNT_PATH=/mhare \
    VITE_EMHARE_API_BASE=/mhare \
    VITE_EMHARE_OIDC_ISSUER=${EMHARE_OIDC_ISSUER} \
    VITE_EMHARE_OIDC_CLIENT_ID=${EMHARE_WEB_CLIENT_ID} \
    NUXT_TELEMETRY_DISABLED=1
RUN test -n "$EMHARE_OIDC_ISSUER" && \
    NUXT_APP_BASE_URL=/mhare/ npm exec --workspace @emhare/student-portal -- nuxt generate && \
    NUXT_APP_BASE_URL=/mhare/applicant/ npm exec --workspace @emhare/applicant-portal -- nuxt generate && \
    NUXT_APP_BASE_URL=/mhare/staff/ npm exec --workspace @emhare/admin-portal -- nuxt generate

FROM nginx:stable-alpine
ENV EMHARE_S3_AUTHORITY=rustfs:9000 NGINX_ENVSUBST_FILTER=^EMHARE_S3_AUTHORITY$
COPY infrastructure/coolify/nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=portals /workspace/apps/student-portal/.output/public/ /usr/share/nginx/html/mhare/
COPY --from=portals /workspace/apps/applicant-portal/.output/public/ /usr/share/nginx/html/mhare/applicant/
COPY --from=portals /workspace/apps/admin-portal/.output/public/ /usr/share/nginx/html/mhare/staff/
EXPOSE 80
