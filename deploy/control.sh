#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
config="$root/config/.env"
sites=(shop ad-platform news short-video)

usage() {
  printf '%s\n' 'bash deploy/control.sh configure example.com [image-tag]' \
    'bash deploy/control.sh preflight' \
    'bash deploy/control.sh up [all|shop|ad-platform|news|short-video|edge] [frontend|backend]' \
    'bash deploy/control.sh status [all|shop|ad-platform|news|short-video|edge]' \
    'bash deploy/control.sh verify' \
    'bash deploy/control.sh rollback <site> <frontend|backend> <existing-image>' \
    'bash deploy/control.sh backup <site> <new-output-file>'
}

compose() {
  local site=$1
  shift
  docker compose --env-file "$config" -p "adlab-$site" -f "$root/compose.$site.yml" "$@"
}

site_variables() {
  case "$1" in
    shop) prefix=SHOP; db=shop_db ;;
    ad-platform) prefix=ADS; db=ad_platform_db ;;
    news) prefix=NEWS; db=news_db ;;
    short-video) prefix=VIDEO; db=video_db ;;
    *) printf 'Invalid site: %s\n' "$1" >&2; exit 2 ;;
  esac
}

component_image() {
  case "$1" in
    frontend) image_var="${prefix}_FRONTEND_IMAGE" ;;
    backend) image_var="${prefix}_BACKEND_IMAGE" ;;
    *) usage; exit 2 ;;
  esac
}

start_edge() {
  local attempt
  compose edge up -d
  for attempt in {1..8}; do
    if compose edge exec -T caddy caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile; then return; fi
    sleep 1
  done
  return 1
}

command=${1:-help}
if [[ "$command" == configure ]]; then
  domain=${2:-}
  tag=${3:-1.2.0}
  if [[ ! "$domain" =~ ^[a-z0-9][a-z0-9-]*(\.[a-z0-9][a-z0-9-]*)+$ ]]; then usage; exit 2; fi
  if [[ ! "$tag" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]]; then usage; exit 2; fi
  umask 077
  mkdir -p "$root/config"
  if [[ -e "$config" ]]; then printf 'Existing config retained: %s\n' "$config"; exit 1; fi
  temp_config=$(mktemp -- "$config.partial.XXXXXX")
  trap 'rm -f -- "$temp_config"' EXIT
  {
    printf 'SHOP_HOST=shop.%s\nADS_HOST=ads.%s\nNEWS_HOST=news.%s\nVIDEO_HOST=video.%s\n' "$domain" "$domain" "$domain" "$domain"
    for site in "${sites[@]}"; do
      site_variables "$site"
      printf '%s_FRONTEND_IMAGE=adlab/%s-frontend:%s\n' "$prefix" "$site" "$tag"
      printf '%s_BACKEND_IMAGE=adlab/%s-backend:%s\n' "$prefix" "$site" "$tag"
    done
    for site in SHOP ADS NEWS VIDEO; do
      for role in ADMIN APP MIGRATE; do
        value=$(openssl rand -hex 24)
        printf '%s_DB_%s=%s\n' "$site" "$role" "$value"
      done
    done
    for key in ADS_SHOP_TOKEN ADS_NEWS_TOKEN ADS_VIDEO_TOKEN ADS_ADMIN_PASSWORD ADS_ADVERTISER_PASSWORD ADS_NEWS_PASSWORD ADS_VIDEO_PASSWORD SHOP_MERCHANT_PASSWORD NEWS_ADMIN_PASSWORD VIDEO_PUBLISHER_PASSWORD; do
      value=$(openssl rand -hex 24)
      printf '%s=%s\n' "$key" "$value"
    done
  } > "$temp_config"
  ln -- "$temp_config" "$config"
  printf 'Wrote %s with permissions 600\n' "$config"
  exit 0
fi

if [[ "$command" == help ]]; then usage; exit 0; fi
if [[ ! -r "$config" ]]; then printf 'Run configure first.\n' >&2; exit 1; fi
target=${2:-all}

case "$command" in
  preflight)
    for site in "${sites[@]}" edge; do
      compose "$site" config --quiet
      printf 'OK %s Compose configuration\n' "$site"
    done
    ;;
  up)
    part=${3:-}
    if [[ -n "$part" ]]; then site_variables "$target"; component_image "$part"; fi
    for site in "${sites[@]}"; do
      network="adlab-$site-app"
      docker network inspect "$network" >/dev/null 2>&1 || docker network create "$network" >/dev/null
    done
    if [[ "$target" == all ]]; then
      for site in ad-platform shop news short-video; do compose "$site" up -d --build --remove-orphans; done
      start_edge
    elif [[ "$target" == edge ]]; then start_edge
    else
      site_variables "$target"
      if [[ -n "$part" ]]; then compose "$target" up -d --build "$part"
      else compose "$target" up -d --build --remove-orphans; fi
    fi
    ;;
  status)
    if [[ "$target" == all ]]; then
      for site in "${sites[@]}" edge; do compose "$site" ps; done
    elif [[ "$target" == edge ]]; then compose edge ps
    else site_variables "$target"; compose "$target" ps; fi
    ;;
  verify)
    origins=()
    for key in SHOP_HOST ADS_HOST NEWS_HOST VIDEO_HOST; do
      host=$(sed -n "s/^${key}=//p" "$config")
      if [[ ! "$host" =~ ^[a-z0-9][a-z0-9.-]+$ ]]; then printf 'Invalid hostname in %s\n' "$key" >&2; exit 2; fi
      origins+=("https://$host")
    done
    bash "$root/verify-https.sh" "${origins[@]}"
    ;;
  rollback)
    site_variables "$target"
    part=${3:?Supply frontend or backend}
    component_image "$part"
    image=${4:?Supply the previous image reference}
    docker image inspect "$image" >/dev/null
    env "$image_var=$image" docker compose --env-file "$config" -p "adlab-$target" \
      -f "$root/compose.$target.yml" up -d --no-deps --no-build "$part"
    printf 'Keep %s=%s in %s for subsequent releases.\n' "$image_var" "$image" "$config"
    ;;
  backup)
    site_variables "$target"
    output=${3:?Supply a new dump path}
    umask 077
    if [[ -e "$output" ]]; then printf 'Backup path already exists.\n' >&2; exit 1; fi
    temp_dump=$(mktemp -- "${output}.partial.XXXXXX")
    trap 'rm -f -- "$temp_dump"' EXIT
    compose "$target" exec -T db pg_dump -U postgres -d "$db" -Fc > "$temp_dump"
    test -s "$temp_dump"
    ln -- "$temp_dump" "$output"
    ;;
  *) usage; exit 2 ;;
esac
