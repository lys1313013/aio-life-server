#!/usr/bin/env python3
"""保留完整清单、配置和应用层，将固定层单独归档，供仓库缺层时补齐。"""

import json
from pathlib import Path
import re
import sys


def blob(root, descriptor):
    digest = descriptor["digest"]
    if not re.fullmatch(r"sha256:[0-9a-f]{64}", digest):
        raise ValueError(f"Unexpected OCI digest: {digest}")
    return root / "blobs" / "sha256" / digest.split(":")[1]


def split(image, fallback):
    index = json.loads((image / "index.json").read_bytes())
    # Dockerfile.runtime 仅构建一个平台，application 必须是最后一个有数据的层。
    [descriptor] = index["manifests"]
    manifest = json.loads(blob(image, descriptor).read_bytes())
    config = json.loads(blob(image, manifest["config"]).read_bytes())
    layers = manifest["layers"]
    history = [h for h in config["history"] if not h.get("empty_layer")]
    if len(layers) < 2 or len(layers) != len(history) or "/extracted/application/" not in history[-1]["created_by"]:
        raise ValueError("Expected the application layer last in Dockerfile.runtime")
    application = blob(image, layers[-1])
    # 不同 COPY 可能复用同一空层，按摘要去重。
    fixed = {blob(image, item) for item in layers[:-1]} - {application}
    target = fallback / "blobs" / "sha256"
    target.mkdir(parents=True)
    size = sum(path.stat().st_size for path in fixed)
    for path in fixed:
        path.rename(target / path.name)
    print(f"Application: {application.stat().st_size:,} bytes, fallback: {size:,} bytes")


if __name__ == "__main__":
    split(Path(sys.argv[1]), Path(sys.argv[2]))
