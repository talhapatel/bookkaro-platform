#!/bin/sh
# Runs when the container STARTS (nginx runs every script in /docker-entrypoint.d/).
# Writes /version.json: which commit this is, when it was built, and when this copy started = when it was deployed.
# The footer of the app reads it, so you can see at a glance that your latest push is live.
cat > /usr/share/nginx/html/version.json <<JSON
{"commit":"${BUILD_SHA:-local}","builtAt":"${BUILD_TIME:-}","deployedAt":"$(date -u +%Y-%m-%dT%H:%M:%SZ)"}
JSON
