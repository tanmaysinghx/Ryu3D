#!/usr/bin/env bash
set -euo pipefail

tag=${1:?Expected a release tag}
installer=${2:?Expected an installer path}
if [[ "$tag" != v[0-9]* || ! -s "$installer" ]]; then
  echo "Expected a version tag and a nonempty installer, got '$tag' and '$installer'." >&2
  exit 1
fi

# Retrying the same file also recovers an upload whose response was lost.
for delay in 5 15 45 0; do
  if output=$(gh release upload "$tag" "$installer" --repo "$GITHUB_REPOSITORY" --clobber 2>&1); then
    echo "Uploaded $installer to $tag."
    exit 0
  else
    status=$?
  fi
  echo "$output" >&2
  if (( delay == 0 )) || ! grep -Eiq 'timed? ?out|timeout|connection (reset|refused)|temporary failure|unexpected EOF|TLS handshake|HTTP (408|429|5[0-9]{2})' <<< "$output"; then
    exit "$status"
  fi
  echo "Upload interrupted. Retrying in ${delay}s." >&2
  sleep "$delay"
done
