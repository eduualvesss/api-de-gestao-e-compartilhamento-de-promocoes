#!/bin/sh
# Converte DATABASE_URL / POSTGRES_URL / PG* (Neon/Vercel) para JDBC PostgreSQL + Flyway unpooled.
set -eu

pg_url_to_jdbc() {
  raw="$1"
  rest="${raw#*://}"
  case "$rest" in
    *\?*)
      before_q="${rest%%\?*}"
      query="${rest#*\?}"
      ;;
    *)
      before_q="$rest"
      query=""
      ;;
  esac
  case "$before_q" in
    *@*) host_db="${before_q##*@}" ;;
    *) host_db="$before_q" ;;
  esac
  if [ -n "$query" ]; then
    query="$(printf '%s' "$query" | sed 's/channel_binding=/channelBinding=/g')"
  fi
  case "$host_db" in
    *-pooler*)
      case "$query" in
        *prepareThreshold=*) ;;
        "") query="prepareThreshold=0" ;;
        *) query="${query}&prepareThreshold=0" ;;
      esac
      ;;
  esac
  if [ -n "$query" ]; then
    printf 'jdbc:postgresql://%s?%s' "$host_db" "$query"
  else
    printf 'jdbc:postgresql://%s' "$host_db"
  fi
}

extract_user() {
  rest="${1#*://}"
  before_q="${rest%%\?*}"
  case "$before_q" in
    *@*)
      userinfo="${before_q%@*}"
      case "$userinfo" in
        *:*) printf '%s' "${userinfo%%:*}" ;;
        *) printf '%s' "$userinfo" ;;
      esac
      ;;
  esac
}

extract_pass() {
  rest="${1#*://}"
  before_q="${rest%%\?*}"
  case "$before_q" in
    *@*)
      userinfo="${before_q%@*}"
      case "$userinfo" in
        *:*) printf '%s' "${userinfo#*:}" ;;
      esac
      ;;
  esac
}

if [ -z "${FILTER_DB_URL:-}" ] && [ -z "${DB_URL:-}" ]; then
  raw_pg="${DATABASE_URL:-${POSTGRES_URL:-}}"
  if [ -n "$raw_pg" ]; then
    export FILTER_DB_URL="$(pg_url_to_jdbc "$raw_pg")"
    if [ -z "${FILTER_DB_USERNAME:-}" ] && [ -z "${DB_USERNAME:-}" ]; then
      url_user="${PGUSER:-$(extract_user "$raw_pg")}"
      [ -n "$url_user" ] && export FILTER_DB_USERNAME="$url_user"
    fi
    if [ -z "${FILTER_DB_PASSWORD:-}" ] && [ -z "${DB_PASSWORD:-}" ]; then
      url_pass="${PGPASSWORD:-$(extract_pass "$raw_pg")}"
      [ -n "$url_pass" ] && export FILTER_DB_PASSWORD="$url_pass"
    fi
  elif [ -n "${PGHOST:-}" ]; then
    export FILTER_DB_URL="jdbc:postgresql://${PGHOST}:${PGPORT:-5432}/${PGDATABASE:-neondb}?sslmode=require"
    [ -z "${FILTER_DB_USERNAME:-}" ] && [ -z "${DB_USERNAME:-}" ] && [ -n "${PGUSER:-}" ] && export FILTER_DB_USERNAME="$PGUSER"
    [ -z "${FILTER_DB_PASSWORD:-}" ] && [ -z "${DB_PASSWORD:-}" ] && [ -n "${PGPASSWORD:-}" ] && export FILTER_DB_PASSWORD="$PGPASSWORD"
  fi
fi

# Usa conexao direta (nao-pooled) no Flyway quando fornecida pela integracao Neon/Vercel
if [ -z "${SPRING_FLYWAY_URL:-}" ]; then
  raw_unpooled="${DATABASE_URL_UNPOOLED:-${POSTGRES_URL_NON_POOLING:-}}"
  if [ -n "$raw_unpooled" ]; then
    export SPRING_FLYWAY_URL="$(pg_url_to_jdbc "$raw_unpooled")"
    if [ -z "${SPRING_FLYWAY_USER:-}" ]; then
      fly_user="${PGUSER:-$(extract_user "$raw_unpooled")}"
      [ -n "$fly_user" ] && export SPRING_FLYWAY_USER="$fly_user"
    fi
    if [ -z "${SPRING_FLYWAY_PASSWORD:-}" ]; then
      fly_pass="${PGPASSWORD:-$(extract_pass "$raw_unpooled")}"
      [ -n "$fly_pass" ] && export SPRING_FLYWAY_PASSWORD="$fly_pass"
    fi
  fi
fi

if [ -n "${FILTER_DB_URL:-${DB_URL:-}}" ] && [ -z "${SPRING_PROFILES_ACTIVE:-}" ]; then
  export SPRING_PROFILES_ACTIVE="prod"
fi

exec java -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom -Dfile.encoding=UTF-8 ${JAVA_OPTS:-} -jar /app/app.jar
