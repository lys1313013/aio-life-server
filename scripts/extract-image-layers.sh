#!/bin/sh
set -eu
if [ "$#" -ne 2 ]; then
    echo "Usage: $0 <Spring Boot JAR> <Docker context>" >&2
    exit 1
fi
java -Djarmode=tools -jar "$1" extract --layers --application-filename app.jar --destination "$2/extracted"
TZ=UTC find "$2/extracted" -exec touch -h -t 198001010000.00 {} +
