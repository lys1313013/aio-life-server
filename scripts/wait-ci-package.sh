#!/usr/bin/env bash
# 分片与编译同时启动，先初始化隔离环境。只在首次读取产物前等待同一次运行的编译结果。
set -euo pipefail
jobs="repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/jobs?filter=latest&per_page=100"
# 失败作业重跑时，latest 仍包含之前成功的编译作业。发布另由原生 needs 强制把关。
while (( SECONDS < 300 )); do
  if state=$(gh api "$jobs" --jq '.jobs[] | select(.name == "Compile and package once") | (.conclusion // .status)'); then
    case "$state" in
      success) exit 0 ;;
      queued|pending|waiting|in_progress|requested|'') ;;
      *) echo "::error::Compile and package once: $state"; exit 1 ;;
    esac
  fi
  sleep 4
done
echo "::error::Timed out waiting for compiled artifacts in run $GITHUB_RUN_ID"
exit 1
