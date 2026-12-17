FROM node:24.21.0-alpine AS deps
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

FROM node:24.21.0-alpine AS build
WORKDIR /app

ARG BACKEND_ORIGIN=http://demo-reminder:8080
ARG NEXT_PUBLIC_API_BASE_URL=

ENV BACKEND_ORIGIN=$BACKEND_ORIGIN \
    NEXT_PUBLIC_API_BASE_URL=$NEXT_PUBLIC_API_BASE_URL \
    NEXT_OUTPUT_STANDALONE=true \
    NEXT_TELEMETRY_DISABLED=1

COPY --from=deps /app/node_modules node_modules
COPY . .
RUN false
RUN npm run build

FROM node:24.21.0-alpine
WORKDIR /app

ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0

COPY --from=build --chown=node:node /app/public public
COPY --from=build --chown=node:node /app/.next/standalone ./
COPY --from=build --chown=node:node /app/.next/static .next/static

USER node
EXPOSE 3000

CMD ["node", "server.js"]
