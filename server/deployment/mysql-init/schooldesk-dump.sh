#!/bin/sh
set -eu
. /usr/local/lib/schooldesk-db-client.sh
schooldesk_make_defaults /run/secrets/schooldesk_migration_db_password schooldesk_migrator
trap schooldesk_remove_defaults EXIT
mysqldump --defaults-extra-file="$SCHOOLDESK_DEFAULTS_FILE" \
    --single-transaction --quick --hex-blob --no-tablespaces --set-gtid-purged=OFF schooldesk
