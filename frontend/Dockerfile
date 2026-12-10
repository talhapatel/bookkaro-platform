# syntax=docker/dockerfile:1
# Build once on the build machine's CPU (the output is plain HTML/JS); only the nginx stage is per-architecture.
FROM --platform=$BUILDPLATFORM node:22-alpine AS build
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
EXPOSE 80
