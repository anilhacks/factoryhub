# factoryHub web app (demo / UAT on GCP, D-74): the Vite build served by Caddy, which also proxies /api to the API
# and object storage at files.<host> (deploy/gcp/Caddyfile). Build context: frontend/.
FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY --from=build /src/dist /srv
