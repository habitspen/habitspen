# The web app. Build from the web app folder:  docker build -t habits-web frontends/browser
#
# The base image is pinned by digest (the tag is for people; the digest is
# what is used). Dependabot proposes newer ones monthly (.github/dependabot.yml).

# pnpm, at exactly the version package.json pins ("packageManager"), through
# Corepack, which comes with Node 24.
FROM node:24-slim@sha256:dc26ae92c9fb15cf6b1d63e20f0944b2efe0f115b20e00be48fb23fceb061c54 AS base
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0
RUN corepack enable

FROM base AS deps
WORKDIR /app
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile

FROM base AS build
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1
# Where the API is, as seen from this container. Read when building: the
# /api/* forwarding rule is fixed into the build. In production nginx sends
# /api/* straight to the API; this is the fallback path.
ARG API_URL=http://api:8000
ENV API_URL=$API_URL
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN mkdir -p public && pnpm run build

FROM node:24-slim@sha256:dc26ae92c9fb15cf6b1d63e20f0944b2efe0f115b20e00be48fb23fceb061c54 AS run
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    HOSTNAME=0.0.0.0 \
    PORT=3000
# Only Node runs here. npm, npx and Corepack (pnpm) come with the base image
# but are never used at run time; their bundled packages are what the
# vulnerability scan flags. Debian's published security fixes go on top of the
# pinned base (see backend/Dockerfile: CI passes the date as OS_UPDATES).
ARG OS_UPDATES=
RUN echo "OS updates: ${OS_UPDATES:-cached}" \
    && apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/* \
    && rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack \
        /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack
COPY --from=build --chown=node:node /app/.next/standalone ./
COPY --from=build --chown=node:node /app/.next/static ./.next/static
COPY --from=build --chown=node:node /app/public ./public
USER node
EXPOSE 3000
CMD ["node", "server.js"]
