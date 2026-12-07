# The API gateway = nginx + our routing table. Tiny image (~20 MB), starts in milliseconds.
FROM nginx:1.31-alpine
# The official image runs envsubst on /etc/nginx/templates/*.template at start-up -> /etc/nginx/conf.d/
COPY default.conf.template /etc/nginx/templates/default.conf.template
# NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 -> the image puts the container's DNS server into $NGINX_LOCAL_RESOLVERS
ENV NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 \
    SERVICE_DOMAIN=""
EXPOSE 80
HEALTHCHECK --interval=10s --timeout=3s CMD wget -qO- http://127.0.0.1/gateway/health || exit 1
