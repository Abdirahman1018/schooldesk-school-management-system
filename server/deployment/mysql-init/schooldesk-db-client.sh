#!/bin/sh

schooldesk_check_secret() {
    secret_value="$(cat "$1")"
    case "$secret_value" in
        *[!a-f0-9]*|'') echo "Invalid deployment secret file: $1" >&2; exit 1 ;;
    esac
    if [ "${#secret_value}" -lt 64 ]; then
        echo "Deployment secrets must contain at least 64 lowercase hexadecimal characters." >&2
        exit 1
    fi
}

schooldesk_make_defaults() {
    secret_path="$1"
    database_user="$2"
    schooldesk_check_secret "$secret_path"
    secret_value="$(cat "$secret_path")"
    SCHOOLDESK_DEFAULTS_FILE="$(mktemp)"
    chmod 0600 "$SCHOOLDESK_DEFAULTS_FILE"
    printf '[client]\nuser=%s\npassword=%s\nprotocol=socket\ndefault-character-set=utf8mb4\n' \
        "$database_user" "$secret_value" > "$SCHOOLDESK_DEFAULTS_FILE"
    unset secret_value
}

schooldesk_remove_defaults() {
    if [ -n "${SCHOOLDESK_DEFAULTS_FILE:-}" ]; then
        rm -f "$SCHOOLDESK_DEFAULTS_FILE"
        unset SCHOOLDESK_DEFAULTS_FILE
    fi
}
