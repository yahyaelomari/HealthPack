# The web app: docker build -t healthpack/web:local web
# At run time it needs SESSION_SECRET (32 characters or more), APP_URL, GATEWAY_URL and KEYCLOAK_ISSUER_URI.

FROM node:24-alpine AS build
WORKDIR /web
COPY package.json package-lock.json ./
# No package may run code of its own while it is installed
RUN npm ci --ignore-scripts --no-audit --no-fund
COPY . .
RUN npm run build

FROM node:24-alpine
ENV NODE_ENV=production PORT=3030 HOSTNAME=0.0.0.0 NEXT_TELEMETRY_DISABLED=1
WORKDIR /web
COPY --from=build /web/.next/standalone ./
COPY --from=build /web/.next/static ./.next/static
COPY --from=build /web/public ./public
USER node
EXPOSE 3030
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s CMD wget -qO /dev/null http://127.0.0.1:3030/health || exit 1
CMD ["node", "server.js"]
