#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

docker build \
  --tag acorn:latest \
  --file "$script_dir/Dockerfile" \
  "$script_dir"

docker image inspect acorn:latest >/dev/null
printf '%s\n' 'Installed Docker image acorn:latest'
