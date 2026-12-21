#!/usr/bin/env bash
# 只等本次运行所需的上传步骤，编译作业整体成功仍由发布任务的 needs 强制检查。
set -euo pipefail
jobs="repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/jobs?filter=latest&per_page=100"
upload=${1:?Expected the upload step name}
while (( SECONDS < 300 )); do
  # 失败作业重跑时，latest 仍包含之前成功的编译作业。API 短暂不可用时重新查询。
  if state=$(gh api "$jobs" | jq -r --arg upload "$upload" '
      .jobs[] | select(.name == "Compile and package once") |
      (.conclusion // (.steps[] | select(.name == $upload) | .conclusion) // .status)'); then
    case "$state" in
      success) exit 0 ;;
      queued|pending|waiting|in_progress|requested|'') ;;
      *) echo "::error::$upload: $state"; exit 1 ;;
    esac
  fi
  sleep 4
done
echo "::error::Timed out waiting for $upload in run $GITHUB_RUN_ID"
exit 1
