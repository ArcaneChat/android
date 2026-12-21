#!/bin/sh
set -eu

HELP_BACKUP=./help_backup
if [ -d "$HELP_BACKUP" ]; then
  rm -rf ./src/main/assets/help
  mv "$HELP_BACKUP" ./src/main/assets/help
else
  echo "Warning: $HELP_BACKUP is missing; local help files cannot be restored." >&2
fi

find ./src/ -type f -name 'strings.xml' -exec sed -i \
  -e 's|arcanechat.me/#download|get.delta.chat|g' \
  -e 's|arcanechat.me/#contribute|delta.chat/donate|g' \
  -e 's|ArcaneChat-Version|Delta-Chat-Version|g' \
  -e 's|ArcaneChat-Installation|Delta-Chat-Installation|g' \
  -e 's|ArcaneChat|Delta Chat|g' \
  -e 's|💜|❤️|g' {} +

find ./src/main/res/values-fa ./src/main/res/values-bqi -type f -name 'strings.xml' -exec sed -i 's|Delta Chat|دلتا چت|g' {} +

# Don't revert the app name.
sed -i 's|>Delta Chat<|>ArcaneChat<|g' ./src/main/res/values/strings.xml
