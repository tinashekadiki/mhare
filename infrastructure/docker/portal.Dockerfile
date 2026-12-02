# syntax=docker/dockerfile:1.7
# Author: Tinashe K
#
# Shared image definition for the Nuxt portals. Dependencies are installed once
# for the npm workspace; select the portal with the APP build argument (the Nx
# project name, for example admin-portal).
#
# The portals run with ssr: false, so every API and Keycloak call is made by the
# browser. The NUXT_PUBLIC_* values are browser-facing URLs and are baked in at
# build time.

FROM node:24.11.0-bookworm-slim AS build

# The npm bundled with Node 24.11.0 (11.6.x) misreads this workspace lock file
# and rejects it as out of sync; the lock file is consistent for npm 11.19+.
ARG NPM_VERSION=11.19.0
RUN npm install -g "npm@${NPM_VERSION}" --no-audit --no-fund

WORKDIR /workspace
COPY package.json package-lock.json nx.json ./
COPY apps ./apps
COPY packages ./packages
RUN --mount=type=cache,target=/root/.npm \
    npm ci --no-audit --no-fund

ARG APP
# Portal identity and origins, matching infrastructure/dev/manage-local-process.sh.
# Without them a portal on a non-default port (admin on 3100) assumes it sits
# behind the single-origin edge proxy and uses /staff/... callback paths.
ARG PORTAL_KIND
ARG STAFF_PORTAL_URL=http://localhost:3100
ARG APPLICANT_PORTAL_URL=http://localhost:3001
ARG STUDENT_PORTAL_URL=http://localhost:3002
ARG NUXT_PUBLIC_API_BASE=http://localhost:8080
ARG NUXT_PUBLIC_OIDC_ISSUER=http://localhost:8099/realms/emhare
ARG NUXT_PUBLIC_OIDC_CLIENT_ID=emhare-web
ENV VITE_EMHARE_PORTAL_KIND=${PORTAL_KIND} \
    VITE_EMHARE_STAFF_PORTAL_URL=${STAFF_PORTAL_URL} \
    VITE_EMHARE_APPLICANT_PORTAL_URL=${APPLICANT_PORTAL_URL} \
    VITE_EMHARE_STUDENT_PORTAL_URL=${STUDENT_PORTAL_URL} \
    NUXT_PUBLIC_STAFF_PORTAL_URL=${STAFF_PORTAL_URL} \
    NUXT_PUBLIC_APPLICANT_PORTAL_URL=${APPLICANT_PORTAL_URL} \
    NUXT_PUBLIC_STUDENT_PORTAL_URL=${STUDENT_PORTAL_URL} \
    NUXT_PUBLIC_API_BASE=${NUXT_PUBLIC_API_BASE} \
    NUXT_PUBLIC_OIDC_ISSUER=${NUXT_PUBLIC_OIDC_ISSUER} \
    NUXT_PUBLIC_OIDC_CLIENT_ID=${NUXT_PUBLIC_OIDC_CLIENT_ID} \
    NX_DAEMON=false
RUN test -n "${APP}" || (echo 'APP build argument is required.' >&2; exit 1)
RUN npx nx build "${APP}" --skip-nx-cache

FROM node:24.11.0-bookworm-slim AS runtime

ARG APP
WORKDIR /app
COPY --from=build --chown=node:node /workspace/apps/${APP}/.output /app
USER node
ENV HOST=0.0.0.0 \
    NODE_ENV=production
ENTRYPOINT ["node", "/app/server/index.mjs"]
