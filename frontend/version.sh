#!/bin/sh
# Runs at container start (nginx entrypoint hook). Writes the build commit, build time and start time
# to /version.json; the footer shows it so you can confirm which version is live.
cat > /usr/share/nginx/html/version.json <<JSON
{"commit":"${BUILD_SHA:-local}","builtAt":"${BUILD_TIME:-}","deployedAt":"$(date -u +%Y-%m-%dT%H:%M:%SZ)"}
JSON
