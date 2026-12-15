#!/bin/sh
set -eu

# Accept postgres:// or postgresql:// (compose) and convert to JDBC for Spring.
# Sabrina reads DATABASE_USERNAME (not DATABASE_USER).
if [ -n "${DATABASE_URL:-}" ]; then
  case "$DATABASE_URL" in
    postgres://*|postgresql://*)
      rest="${DATABASE_URL#*://}"
      userinfo="${rest%%@*}"
      hostpath="${rest#*@}"
      user="${userinfo%%:*}"
      pass="${userinfo#*:}"
      hostport_and_db="${hostpath%%\?*}"
      hostport="${hostport_and_db%%/*}"
      dbpath="${hostport_and_db#*/}"
      db="${dbpath%%\?*}"
      query=""
      case "$hostpath" in
        *\?*) query="?${hostpath#*\?}" ;;
      esac
      export DATABASE_URL="jdbc:postgresql://${hostport}/${db}${query}"
      export DATABASE_USERNAME="${DATABASE_USERNAME:-$user}"
      export DATABASE_PASSWORD="${DATABASE_PASSWORD:-$pass}"
      ;;
  esac
fi

export SERVER_PORT="${PORT:-${SERVER_PORT:-8080}}"

exec java ${JAVA_OPTS:--XX:MaxRAMPercentage=75.0} -jar /app/app.jar
