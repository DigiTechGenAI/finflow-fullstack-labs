#!/bin/sh
# Chapter 28. Runs after 20-envsubst-on-templates.sh. That script only logs an error when it cannot write the
# configuration (for example a read-only file system without a writable /etc/nginx/conf.d), and nginx would then
# start with no FinFlow site at all. Refuse to start instead, and say why.
for file in default.conf finflow-headers.inc; do
  if [ ! -s "/etc/nginx/conf.d/$file" ]; then
    echo "finflow: /etc/nginx/conf.d/$file was not written; the container will not start" >&2
    exit 1
  fi
done
nginx -t -q || { echo "finflow: the generated nginx configuration is not valid" >&2; exit 1; }
