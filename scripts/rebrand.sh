#!/bin/sh
set -eu

HELP_BACKUP=./help_backup
if [ ! -d "$HELP_BACKUP" ]; then
  cp -a ./src/main/assets/help "$HELP_BACKUP"
fi

python3 ./scripts/prune_local_help.py

find ./src/main/assets/help/ -type f -name '*.html' -exec sed -i \
  -e 's|support.delta.chat/c/webxdc/20|lemmy.ml/c/ArcaneChat|g' \
  -e 's|delta.chat/privacy|arcanechat.me/privacy|g' \
  -e 's|get.delta.chat|arcanechat.me/#download|g' \
  -e 's|Delta Chat|ArcaneChat|g' \
  -e 's|دلتا چت|ArcaneChat|g' \
  -e 's|دلتاچت|ArcaneChat|g' {} +

find ./src/ -type f -name 'strings.xml' -exec sed -i \
  -e 's|get.delta.chat|arcanechat.me/#download|g' \
  -e 's|delta.chat/donate|arcanechat.me/#contribute|g' \
  -e 's|Delta Chat|ArcaneChat|g' \
  -e 's|Delta-Chat|ArcaneChat|g' \
  -e 's|دلتا چت|ArcaneChat|g' \
  -e 's|❤️|💜|g' {} +
