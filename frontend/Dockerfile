# syntax=docker/dockerfile:1
# Build once on the build machine's CPU (the output is plain HTML/JS); only the nginx stage is per-architecture.
FROM --platform=$BUILDPLATFORM node:25-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# true = public demo build: the admin login is not shown (CI publishes the image with true)
ARG VITE_PUBLIC_DEMO=false
ENV VITE_PUBLIC_DEMO=${VITE_PUBLIC_DEMO}
RUN npm run build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
# Which version is this? CI passes the commit and its time; version.sh adds the start time (= deploy time)
# into /version.json when the container starts. Local builds say "local".
ARG BUILD_SHA=local
ARG BUILD_TIME=
ENV BUILD_SHA=${BUILD_SHA} BUILD_TIME=${BUILD_TIME}
COPY --chmod=755 version.sh /docker-entrypoint.d/40-version.sh
EXPOSE 80
