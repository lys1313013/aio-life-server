#!/usr/bin/env python3
"""按编译结果生成 Surefire 分片；普通测试与 integration 用 JUnit 标签互斥。"""

import json
from pathlib import Path
import sys


# 同一 Spring 上下文的用例尽量留在一起。未列出的新包自动归入 platform。
def shard(name):
    source = Path("src/test/java", *name.split(".")).with_suffix(".java")
    # 这些测试共用同一静态 PostgreSQL 容器和 schema，跨包放到同一 JVM。
    if source.is_file() and "extends AttachmentDatabaseFixture" in source.read_text():
        return "fixtures"
    name = name.removeprefix("top.aiolife.")
    if name.startswith(("record.api.", "scheduling.")):
        return "record-api"
    if name.startswith(("export.", "record.notification.")):
        return "fixtures"
    if name.startswith("record."):
        return "record-service"
    if name.startswith(("config.", "security.")):
        return "config"
    if name.startswith(("sso.query.", "sso.extension.", "sso.qr.")):
        return "auth-http"
    if name.startswith("sso."):
        return "sso"
    return "platform"


def main():
    classes = Path("target/test-classes")
    output = Path("target/ci-tests")
    output.mkdir(exist_ok=True)
    # 以顶层类为单位分配，嵌套测试由 JUnit 随外层类发现，避免依赖文件命名后缀。
    names = sorted(
        ".".join(path.relative_to(classes).with_suffix("").parts)
        for path in classes.rglob("*.class")
        if "$" not in path.name and path.stem not in {"package-info", "module-info"}
    )
    if not names:
        raise SystemExit("No compiled test classes")
    groups = {}
    for name in names:
        group = shard(name)
        groups.setdefault(group, []).append(name)
    if sorted(name for group in groups.values() for name in group) != names:
        raise SystemExit("Incomplete or overlapping test shards")
    for group, tests in groups.items():
        (output / group).write_text(",".join(tests))
    if sorted(groups) != sorted(json.load(sys.stdin)):
        raise SystemExit(f"Workflow matrix must contain each shard once: {sorted(groups)}")


if __name__ == "__main__":
    main()
