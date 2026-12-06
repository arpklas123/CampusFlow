#!/usr/bin/env bash
set -e
exec bash "$(dirname "$0")/apps/campusflow/run-tests.sh" "$@"
