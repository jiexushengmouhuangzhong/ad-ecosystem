#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 4 ]]; then
  printf 'Usage: bash verify-https.sh <shop-HTTPS> <ads-HTTPS> <news-HTTPS> <video-HTTPS>\n' >&2
  exit 2
fi

titles=('山径装备商店' '衡点 · 广告投放平台' '远山简报' '青岚短片')
ready=(-q --fail --silent --show-error --max-time 10 --retry 8 --retry-delay 3 --retry-all-errors)
trust=()
if [[ -n "${CURL_CA_BUNDLE:-}" ]]; then trust=(--cacert "$CURL_CA_BUNDLE"); fi

fail() {
  printf 'FAIL %s: %s\n' "$url" "$1" >&2
  exit 1
}

index=0
for origin in "$@"; do
  url=${origin%/}
  [[ "$url" =~ ^https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?$ ]] || fail 'expected an HTTPS origin'
  page=$(curl "${ready[@]}" "${trust[@]}" "$url/")
  [[ "$page" == *"<title>${titles[$index]}</title>"* ]] || fail 'unexpected frontend'
  health=$(curl "${ready[@]}" "${trust[@]}" "$url/api/health")
  [[ "$health" =~ \"status\"[[:space:]]*:[[:space:]]*\"UP\" ]] || fail 'API or database not ready'
  printf 'OK %s frontend and API\n' "$url"
  index=$((index+1))
done

url=${1%/}
page=$(curl -qfsS "${trust[@]}" --max-time 10 "$url/products/backpack")
[[ "$page" == *"<title>${titles[0]}</title>"* ]] || fail 'direct product URL does not serve the storefront'

url=${2%/}
partner_status=$(curl -qsS "${trust[@]}" --max-time 10 -o /dev/null -w '%{http_code}' "$url/partner/v1/campaigns/00000000-0000-0000-0000-000000000000")
[[ "$partner_status" == 404 ]] || fail "partner route returned $partner_status"

url=${4%/}
video_range=$(curl -qfsS "${trust[@]}" --max-time 10 --range 0-1023 -o /dev/null -w '%{http_code} %{size_download}' "$url/media/backpack.webm")
[[ "$video_range" == '206 1024' ]] || fail "unexpected video range response $video_range"
printf 'OK direct storefront route, public partner isolation, and video byte ranges\n'
