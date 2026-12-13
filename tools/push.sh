#!/data/data/com.termux/files/usr/bin/bash
# Пуш в GitHub. Токен берётся из $GITHUB_PAT (не коммитить сам токен!).
# Пример: GITHUB_PAT=ghp_... ./tools/push.sh "feat(core): ..."
set -euo pipefail

ROOT=~/grokbot
REPO_URL="https://github.com/PersonalUnknownPerson123XD/grokbot.git"

cd "$ROOT"

if [ $# -gt 0 ]; then
    MESSAGE="$1"
else
    MESSAGE="chore: обновление"
fi

git add -A
git commit -q -m "$MESSAGE"

if [ -n "${GITHUB_PAT:-}" ]; then
    git push -q "https://x-access-token:${GITHUB_PAT}@github.com/PersonalUnknownPerson123XD/grokbot.git" HEAD:main
    echo "pushed: $(git rev-parse --short HEAD) -> $REPO_URL"
else
    echo "GITHUB_PAT не задан — коммит сделан локально: $(git rev-parse --short HEAD)"
fi