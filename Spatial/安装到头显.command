#!/bin/bash
set -euo pipefail
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"
cd "$(dirname "$0")"
if [ "$#" -eq 0 ]; then
  set -- examples/PlumTrio.skin.json examples/MintAfterglow.skin.json
fi
exec python3 tools/deploy.py "$@"
