#!/usr/bin/env bash
# Installed by the deployment operator on Events. Author: Tinashe K
set -euo pipefail
state=/var/lib/emhare-rollout
if [[ -f "$state/college-owner.json" ]]; then
  echo "College owns the TEST backend rollout. See the College deployment in Coolify."
  exit 0
fi
export EMHARE_RELEASE_CHECKOUT="$state/repository" PYTHONDONTWRITEBYTECODE=1
cd "$EMHARE_RELEASE_CHECKOUT"
exec 9>"$state/checkout.lock"
flock -n 9 || exit 0
git fetch -q origin refs/heads/deploy-test
revision=$(git rev-parse FETCH_HEAD)
if [[ -e "$state/failed-revision" && $(cat "$state/failed-revision") == "$revision" ]]; then
  if [[ -f "$state/pending.json" || -f "$state/maintenance.json" ]]; then
    python3 -u /usr/local/libexec/emhare-rollout/gated_rollout.py --recover-only
  fi
  exit 0
fi
if [[ -f "$state/state.json" && ! -f "$state/pending.json" && ! -f "$state/maintenance.json" ]] && python3 -c \
  'import json,sys; sys.exit(json.load(open(sys.argv[1]))["base"] != sys.argv[2])' "$state/state.json" "$revision"; then exit 0; fi
git checkout --quiet --detach "$revision"
if ! python3 -u /usr/local/libexec/emhare-rollout/gated_rollout.py "$@"; then
  echo "$revision" > "$state/failed-revision"
  exit 1
fi
