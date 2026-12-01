#!/bin/sh
# app.jar 的文件名决定分层后启动 JAR 的名称。
set -eu
java -Djarmode=tools -jar "$1/app.jar" extract --layers --destination "$2/extracted"
TZ=UTC find "$2/extracted" -exec touch -h -t 198001010000.00 {} +
