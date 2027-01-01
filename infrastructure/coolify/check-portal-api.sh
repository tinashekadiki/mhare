#!/bin/sh
# Author: Tinashe K
# Works in the previous nginx image as well as the new one during promotion.
set -eu
response=$(curl -fsS --max-time 4 -w '\n%{http_code} %{content_type}' http://127.0.0.1/mhare/api/communications/public/home)
printf '%s\n' "$response" | tail -1 | grep -Eiq '^200 application/json([; ]|$)' ||
    { echo "Expected HTTP 200 application/json through Events." >&2; exit 1; }
printf '%s\n' "$response" | grep -Eq '"latestNews"[[:space:]]*:[[:space:]]*\[' &&
    printf '%s\n' "$response" | grep -Eq '"importantLinks"[[:space:]]*:[[:space:]]*\[' ||
    { echo "Invalid public home response through Events." >&2; exit 1; }
