#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")"

format=(spotless:check)
if [[ $# -eq 1 && $1 == --fix ]]; then
    format=(spotless:apply spotless:check)
elif [[ $# -ne 0 ]]; then
    echo "用法: ./lint.sh [--fix]" >&2
    exit 2
fi

# 同一次 Maven 调用在首个失败的 goal 处退出。分别执行，保留两个检查的错误。
spotless=0
checkstyle=0
mvn -B -ntp "${format[@]}" || spotless=$?
mvn -B -ntp checkstyle:check || checkstyle=$?
printf 'Spotless exit=%d  Checkstyle exit=%d\n' "$spotless" "$checkstyle"
exit "$((spotless != 0 || checkstyle != 0))"
