#!/usr/bin/env python3
"""构建仅业务字节码不同的镜像，检查 OCI 层复用及真实入口启动，不连接业务服务。"""

import argparse
from concurrent.futures import ThreadPoolExecutor
import copy
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import tarfile
import tempfile
import uuid
import zipfile


ROOT = Path(__file__).resolve().parents[1]
PROBE_CLASS = "top.aiolife.imagecheck.LayerProbe"
PROBE_SOURCE = """package top.aiolife.imagecheck;
import java.nio.file.Files;
import java.nio.file.Path;

public class LayerProbe {
    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("image.layer.probe")) throw new AssertionError("JAVA_OPTS");
        if (!"appuser".equals(System.getProperty("user.name"))) throw new AssertionError("USER");
        Files.delete(Files.createTempFile(Path.of("/app"), "layer-probe-", ".tmp"));
        Class.forName("org.springframework.boot.SpringApplication");
        Path agent = Path.of("/opt/skywalking-agent");
        for (String plugin : new String[] {
                "plugins/apm-tomcat-plugin", "plugins/apm-postgresql-8.x-plugin",
                "plugins/druid-1.x-plugin", "plugins/apm-redisson-3.x-plugin",
                "plugins/apm-spring-scheduled-annotation-plugin",
                "activations/apm-toolkit-trace-activation"
        }) {
            Path prefix = agent.resolve(plugin);
            try (var jars = Files.newDirectoryStream(prefix.getParent(), prefix.getFileName() + "-*.jar")) {
                if (!jars.iterator().hasNext()) throw new AssertionError("Missing plugin: " + plugin);
            }
        }
        try (var jars = Files.newDirectoryStream(agent.resolve("plugins"), "apm-kafka-plugin-*.jar")) {
            if (jars.iterator().hasNext()) throw new AssertionError("Unused Kafka plugin is still packaged");
        }
        System.out.println("LAYER_PROBE_A");
        System.exit(0);
    }
}
"""


def run(command, **kwargs):
    return subprocess.run(command, check=True, **kwargs)


def probe_jar(original, target, bytecode, variant):
    """依赖字节保持不变，改变业务 class 和 ZIP 时间，模拟重新编译打包。"""
    with zipfile.ZipFile(original) as source, zipfile.ZipFile(target, "w") as dest:
        for entry in source.infolist():
            data = source.read(entry)
            if entry.filename == "META-INF/MANIFEST.MF":
                data, count = re.subn(
                    rb"(?m)^Start-Class: [^\r\n]+",
                    ("Start-Class: " + PROBE_CLASS).encode(), data,
                )
                if count != 1:
                    raise ValueError("Expected one Spring Boot Start-Class manifest entry")
            info = copy.copy(entry)
            info.date_time = (2026, 1, 1 if variant == "A" else 2, 0, 0, 0)
            dest.writestr(info, data)
        dest.writestr("BOOT-INF/classes/" + PROBE_CLASS.replace(".", "/") + ".class",
                      bytecode.replace(b"LAYER_PROBE_A", ("LAYER_PROBE_" + variant).encode()))


def oci_image(path):
    with tarfile.open(path) as archive:
        def read_json(name):
            return json.load(archive.extractfile(name))

        def blob(descriptor):
            algorithm, digest = descriptor["digest"].split(":", 1)
            return read_json(f"blobs/{algorithm}/{digest}")

        index = read_json("index.json")
        if len(index["manifests"]) != 1:
            raise AssertionError("Expected one platform and no provenance manifests")
        manifest = blob(index["manifests"][0])
        config = blob(manifest["config"])
        history = [item for item in config["history"] if not item.get("empty_layer")]
        if not all(layer["mediaType"].endswith("+gzip") for layer in manifest["layers"]):
            raise AssertionError("Expected gzip-compressed OCI layers")
        if len(history) != len(manifest["layers"]):
            raise AssertionError("Layer/history count mismatch")
        return [(layer, item["created_by"]) for layer, item in zip(manifest["layers"], history)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, default=ROOT / "target/image-layer-check")
    parser.add_argument("--platform", default="linux/amd64")
    parser.add_argument("--builder")
    args = parser.parse_args()
    original = args.jar.resolve(strict=True)
    output = args.output_dir.resolve()
    output.mkdir(parents=True, exist_ok=True)
    source = output / "LayerProbe.java"
    source.write_text(PROBE_SOURCE)
    run(["javac", "--release", "17", "-d", str(output / "classes"), str(source)])
    bytecode = (output / "classes" / (PROBE_CLASS.replace(".", "/") + ".class")).read_bytes()
    if bytecode.count(b"LAYER_PROBE_A") != 1:
        raise AssertionError("Expected one bytecode marker")

    tag = "aio-life-image-check:" + uuid.uuid4().hex

    def build_probe(variant):
        context = output / variant
        context.mkdir(exist_ok=True)
        probe_jar(original, context / "app.jar", bytecode, variant)
        oci = output / f"{variant}.oci.tar"
        # 保留 OCI 层描述和压缩摘要，同时写入 docker load 需要的 manifest.json。
        command = ["docker", "buildx", "build", "--platform", args.platform,
                   "--provenance=false", "--sbom=false", "--progress=plain",
                   "--file", str(ROOT / "Dockerfile.runtime"),
                   "--output", f"type=docker,oci-mediatypes=true,dest={oci}"]
        if variant == "B":
            command.extend(["--tag", tag])
        if args.builder:
            command.extend(["--builder", args.builder])
        with tempfile.TemporaryDirectory(dir=context) as build_context:
            run(["sh", str(ROOT / "scripts/extract-image-layers.sh"), str(context / "app.jar"), build_context])
            context_scripts = Path(build_context) / "scripts"
            context_scripts.mkdir()
            shutil.copyfile(ROOT / "scripts/prune-skywalking-plugins.sh",
                            context_scripts / "prune-skywalking-plugins.sh")
            run(command + [build_context])
        return oci_image(oci)

    try:
        # A、B 使用独立上下文和归档，共用 BuildKit 缓存。仅 B 会加载到本地 Docker。
        with ThreadPoolExecutor(max_workers=2) as executor:
            before, after = executor.map(build_probe, ("A", "B"))
        if len(before) != len(after):
            raise AssertionError("Layer count changed")
        report = {"platform": args.platform, "layers": [], "changed_bytes": 0}
        found_agent = found_dependencies = found_application = False
        for (old, old_command), (new, command) in zip(before, after):
            if old_command != command:
                raise AssertionError("Build instructions changed between probe images")
            application = "/extracted/application/" in command
            found_application |= application
            found_agent |= "/opt/skywalking-agent/" in command
            found_dependencies |= "/extracted/dependencies/" in command
            changed = old["digest"] != new["digest"]
            if changed != application:
                raise AssertionError(f"Unexpected layer change={changed}: {command}")
            report["layers"].append({"command": command, "digest": new["digest"],
                                     "size": new["size"], "changed": changed})
            if changed:
                report["changed_bytes"] += new["size"]
            print(f"{'CHANGED' if changed else 'REUSED ':7} {new['size'] / 1e6:8.3f} MB {command}", flush=True)
        if not (found_agent and found_dependencies and found_application):
            raise AssertionError("Missing agent, dependencies or application layer")

        # 使用镜像原始入口和真实依赖，验证精简 JAR、非 root、JAVA_OPTS 与 Agent 加载。
        run(["docker", "image", "load", "--input", str(output / "B.oci.tar")])

        def verify_startup(agent):
            container = "aio-life-layer-probe-" + uuid.uuid4().hex
            command = ["docker", "run", "--rm", "--name", container,
                       "--network", "none", "--platform", args.platform,
                       "-e", "JAVA_OPTS=-Xms32m -Xmx128m -Dimage.layer.probe=true"]
            if agent:
                command.extend(["-e", "JAVA_TOOL_OPTIONS=-javaagent:/opt/skywalking-agent/skywalking-agent.jar",
                                "-e", "SW_LOGGING_OUTPUT=CONSOLE",
                                "-e", "SW_AGENT_COLLECTOR_BACKEND_SERVICES=127.0.0.1:11800"])
            try:
                result = run(command + [tag], capture_output=True, text=True, timeout=60)
            except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
                print(error.stdout or "", flush=True)
                print(error.stderr or "", flush=True)
                raise
            finally:
                # docker run 客户端超时不保证容器退出，只清理本次命名的探针容器。
                subprocess.run(["docker", "rm", "-f", container], check=False,
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            if "LAYER_PROBE_B" not in result.stdout:
                raise AssertionError("Probe entry point did not execute")
            if agent and "SkyWalking agent version:" not in result.stderr + result.stdout:
                raise AssertionError("Agent was not loaded")
            print(f"PASS entrypoint, dependencies, appuser, JAVA_OPTS; agent={agent}", flush=True)
        with ThreadPoolExecutor(max_workers=2) as executor:
            list(executor.map(verify_startup, (False, True)))
        report["smoke"] = {"without_agent": "passed", "with_agent": "passed"}
        with original.open("rb") as jar_file:
            report["input_jar_sha256"] = hashlib.file_digest(jar_file, "sha256").hexdigest()
        (output / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
        print(f"PASS only application layer changes: {report['changed_bytes'] / 1e6:.3f} MB", flush=True)
    finally:
        subprocess.run(["docker", "image", "rm", tag], check=False, stdout=subprocess.DEVNULL)


if __name__ == "__main__":
    main()
