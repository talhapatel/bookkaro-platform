# The bundle is platform-independent, so build it on the build host's architecture.
FROM --platform=$BUILDPLATFORM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# true hides the admin login (set by CI for the public deployment)
ARG VITE_PUBLIC_DEMO=false
ENV VITE_PUBLIC_DEMO=${VITE_PUBLIC_DEMO}
RUN npm run build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
# Build metadata for /version.json (see version.sh)
ARG BUILD_SHA=local
ARG BUILD_TIME=
ENV BUILD_SHA=${BUILD_SHA} BUILD_TIME=${BUILD_TIME}
COPY --chmod=755 version.sh /docker-entrypoint.d/40-version.sh
EXPOSE 80
