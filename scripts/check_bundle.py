#!/usr/bin/env python3
"""Validate the distributable VulkanBoost bundle.

Usage: python3 scripts/check_bundle.py build/libs/vulkanboost-1.0.jar
"""
from __future__ import annotations
import io
import json
import posixpath
import sys
import zipfile
from pathlib import Path
from typing import Any

EXPECTED_BUNDLE_VERSION = "1.0"
EXPECTED_COMPONENT_IDS = {
    "fabric-api", "vulkanmod", "lithium", "ferritecore", "alternate-current",
    "badoptimizations", "modernfix", "scalablelux", "zfastnoise", "krypton",
    "c2me", "bura", "epitaph-optimizer", "dynamic_fps", "fastquit",
    "smart_particles", "cloth-config", "betterhurtcam", "ukulib",
    "structure_layout_optimizer", "resourcefulconfig", "cullleaves", "midnightlib",
    "puzzleslib", "forgeconfigapiport",
}
EXPECTED_VERSIONS = {
    "fabric-api": "0.140.2+1.21.11",
    "vulkanmod": "0.6.8+1.21.11",
    "betterhurtcam": "1.12.0+mc1.21.11",
    "ukulib": "1.10.2+1.21.11",
    "structure_layout_optimizer": "1.1.4+1.21.11-fabric",
    "resourcefulconfig": "3.11.3",
    "cullleaves": "4.1.1.1",
    "midnightlib": "1.9.2",
    "puzzleslib": "21.11.11",
    "forgeconfigapiport": "21.11.0",
}
REQUIRED_DEPENDENCIES = {
    "fabricloader": ">=0.19.3", "minecraft": "1.21.11",
    "vulkanmod": ">=0.6.8", "fabric-api": "*",
    "betterhurtcam": ">=1.12.0", "ukulib": "^1.10.0",
}

CLIENT_ENTRYPOINT_ID = "dev.vulkanboost.client.VulkanBoostClient"


REQUIRED_PROJECT_CLASSES = {
    "dev/vulkanboost/client/VulkanBoostClient.class",
    "dev/vulkanboost/client/ControlCenterScreen.class",
    "dev/vulkanboost/client/OptimizationScreen.class",
    "dev/vulkanboost/client/AutoTuneScreen.class",
    "dev/vulkanboost/client/AutoTuneResultScreen.class",
    "dev/vulkanboost/client/MemoryScreen.class",
    "dev/vulkanboost/client/PerformanceScreen.class",
    "dev/vulkanboost/client/PerformanceMonitor.class",
    "dev/vulkanboost/client/ScreenLayout.class",
    "dev/vulkanboost/config/VulkanBoostConfig.class",
    "dev/vulkanboost/config/ConfigPersistence.class",
    "dev/vulkanboost/config/ConfigPersistence$Settings.class",
    "dev/vulkanboost/config/ConfigPersistence$LoadResult.class",
    "dev/vulkanboost/config/ConfigPersistence$Status.class",
    "dev/vulkanboost/memory/SmartMemoryManager.class",
    "dev/vulkanboost/memory/MemoryDistancePolicy.class",
    "dev/vulkanboost/autotune/AutoTuneService.class",
    "dev/vulkanboost/autotune/ReversibleOptionChanges.class",
    "dev/vulkanboost/optimization/OptimizationRegistry.class",
}


def is_unsafe_nested_path(path: object) -> bool:
    """Return True when a nested-JAR reference cannot name a safe archive member."""
    if not isinstance(path, str) or not path:
        return True
    if "\\" in path or path.startswith("/") or path.startswith("\\"):
        return True
    if any(part in ("", ".", "..") for part in path.split("/")):
        return True
    return posixpath.normpath(path) != path


def load_metadata(archive: zipfile.ZipFile, label: str) -> dict[str, Any]:
    try:
        value = json.loads(archive.read("fabric.mod.json"))
    except KeyError as exc:
        raise ValueError(f"{label}: missing fabric.mod.json") from exc
    except (json.JSONDecodeError, UnicodeDecodeError) as exc:
        raise ValueError(f"{label}: invalid fabric.mod.json: {exc}") from exc
    if not isinstance(value, dict):
        raise ValueError(f"{label}: fabric.mod.json must be an object")
    return value


def inspect_nested_jar(data: bytes, label: str, errors: list[str], depth: int = 0) -> None:
    if depth > 8:
        errors.append(f"{label}: nested-JAR recursion limit exceeded")
        return
    try:
        with zipfile.ZipFile(io.BytesIO(data)) as nested:
            names = set(nested.namelist())
            try:
                metadata = load_metadata(nested, label)
            except ValueError as exc:
                errors.append(str(exc))
                return
            child_entries = metadata.get("jars", [])
            if not isinstance(child_entries, list):
                errors.append(f"{label}: nested metadata jars must be a JSON array")
                return
            for child in child_entries:
                if not isinstance(child, dict):
                    errors.append(f"{label}: malformed nested-JAR entry")
                    continue
                child_path = child.get("file")
                if not isinstance(child_path, str) or is_unsafe_nested_path(child_path) or child_path not in names:
                    errors.append(f"{label}: missing nested JAR entry {child_path!r}")
                    continue
                inspect_nested_jar(nested.read(child_path), f"{label}!/{child_path}", errors, depth + 1)
    except (zipfile.BadZipFile, OSError) as exc:
        errors.append(f"{label}: invalid nested JAR: {exc}")


def check_source_tree(root: str | Path = ".") -> list[str]:
    """Allow the Control Center client code but reject unreviewed runtime hooks."""
    root = Path(root)
    errors: list[str] = []
    metadata_path = root / "src" / "main" / "resources" / "fabric.mod.json"
    metadata = None
    if metadata_path.is_file():
        try:
            metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        except (json.JSONDecodeError, UnicodeDecodeError, OSError) as exc:
            errors.append(f"fabric.mod.json: invalid metadata: {exc}")
        if metadata is not None and not isinstance(metadata, dict):
            errors.append("fabric.mod.json: metadata must be a JSON object")
    if metadata is not None and isinstance(metadata, dict):
        if metadata.get("mixins"):
            errors.append("custom mixin registration is not expected in the Control Center foundation")
        entrypoints = metadata.get("entrypoints")
        client_entrypoints = entrypoints.get("client") if isinstance(entrypoints, dict) else None
        if not isinstance(client_entrypoints, list) or CLIENT_ENTRYPOINT_ID not in client_entrypoints:
            errors.append(f"fabric.mod.json: VulkanBoost client entrypoint {CLIENT_ENTRYPOINT_ID} is missing")
    allowed_java_root = root / "src" / "main" / "java" / "dev" / "vulkanboost"
    source_root = root / "src" / "main"
    if source_root.exists():
        for path in source_root.rglob("*"):
            if not path.is_file():
                continue
            relative = path.relative_to(root).as_posix()
            suffix = path.suffix.lower()
            if suffix == ".java":
                try:
                    path.relative_to(allowed_java_root)
                except ValueError:
                    errors.append(f"unexpected project-owned runtime file: {relative}")
            elif suffix in {".class", ".glsl", ".fsh", ".vsh"}:
                errors.append(f"unexpected project-owned runtime file: {relative}")
            if path.name.endswith(".mixins.json"):
                errors.append(f"unexpected mixin configuration: {relative}")
    return errors


def check_bundle(path: str | Path) -> list[str]:
    errors: list[str] = []
    try:
        with zipfile.ZipFile(path) as archive:
            names = set(archive.namelist())
            try:
                metadata = load_metadata(archive, str(path))
            except ValueError as exc:
                return [str(exc)]
            if metadata.get("id") != "vulkanboost":
                errors.append("outer metadata id must be 'vulkanboost'")
            actual_bundle_version = str(metadata.get("version", ""))
            if actual_bundle_version != EXPECTED_BUNDLE_VERSION:
                errors.append(
                    f"bundle version mismatch: expected {EXPECTED_BUNDLE_VERSION!r}, found {actual_bundle_version!r}"
                )
            dependencies = metadata.get("depends", {})
            if not isinstance(dependencies, dict):
                errors.append("root metadata depends must be a JSON object")
                dependencies = {}
            for dependency, expected in REQUIRED_DEPENDENCIES.items():
                actual = dependencies.get(dependency)
                if actual != expected:
                    errors.append(f"root dependency {dependency!r}: expected {expected!r}, found {actual!r}")
            if metadata.get("mixins"):
                errors.append("unexpected root mixin registration remains")
            if "vulkanboost.mixins.json" in names:
                errors.append("unexpected mixin config remains")
            unexpected_root_classes = sorted(
                name for name in names
                if name.endswith(".class") and not name.startswith("dev/vulkanboost/")
            )
            if unexpected_root_classes:
                errors.append(f"unexpected classes outside the VulkanBoost namespace: {unexpected_root_classes}")
            missing_project_classes = sorted(REQUIRED_PROJECT_CLASSES - names)
            if missing_project_classes:
                errors.append(f"required VulkanBoost runtime classes are missing: {missing_project_classes}")
            nested_entries = metadata.get("jars", [])
            if not isinstance(nested_entries, list):
                errors.append("root metadata jars must be a JSON array")
                nested_entries = []
            nested_ids: list[str] = []
            nested_versions: dict[str, str] = {}
            seen_paths: set[str] = set()
            for item in nested_entries:
                if not isinstance(item, dict):
                    errors.append("root metadata has a malformed nested-JAR entry")
                    continue
                nested_path = item.get("file")
                if not isinstance(nested_path, str) or is_unsafe_nested_path(nested_path):
                    errors.append(f"unsafe or missing nested-JAR path: {nested_path!r}")
                    continue
                if nested_path in seen_paths:
                    errors.append(f"duplicate nested-JAR path: {nested_path}")
                    continue
                seen_paths.add(nested_path)
                if nested_path not in names:
                    errors.append(f"nested JAR listed in metadata is missing: {nested_path}")
                    continue
                try:
                    with zipfile.ZipFile(io.BytesIO(archive.read(nested_path))) as child:
                        child_metadata = load_metadata(child, nested_path)
                        mod_id = child_metadata.get("id")
                        version = child_metadata.get("version")
                        if not isinstance(mod_id, str) or not mod_id:
                            errors.append(f"{nested_path}: missing or invalid mod id")
                            continue
                        nested_ids.append(mod_id)
                        nested_versions[mod_id] = str(version)
                        child_entries = child_metadata.get("jars", [])
                        if not isinstance(child_entries, list):
                            errors.append(f"{nested_path}: nested metadata jars must be a JSON array")
                            child_entries = []
                        for grandchild in child_entries:
                            if not isinstance(grandchild, dict):
                                errors.append(f"{nested_path}: malformed nested-JAR entry")
                                continue
                            child_path = grandchild.get("file")
                            if not isinstance(child_path, str) or is_unsafe_nested_path(child_path) or child_path not in child.namelist():
                                errors.append(f"{nested_path}: missing nested JAR entry {child_path!r}")
                                continue
                            inspect_nested_jar(child.read(child_path), f"{nested_path}!/{child_path}", errors, depth=1)
                except (zipfile.BadZipFile, ValueError, OSError) as exc:
                    errors.append(f"{nested_path}: invalid nested JAR/metadata: {exc}")
            if len(nested_entries) != len(EXPECTED_COMPONENT_IDS):
                errors.append(f"expected {len(EXPECTED_COMPONENT_IDS)} top-level components, found {len(nested_entries)}")
            duplicates = sorted({item for item in nested_ids if nested_ids.count(item) > 1})
            if duplicates:
                errors.append(f"duplicate top-level mod ids: {duplicates}")
            missing = sorted(EXPECTED_COMPONENT_IDS - set(nested_ids))
            unexpected = sorted(set(nested_ids) - EXPECTED_COMPONENT_IDS)
            if missing:
                errors.append(f"required components missing: {missing}")
            if unexpected:
                errors.append(f"unexpected components present: {unexpected}")
            for mod_id, expected in EXPECTED_VERSIONS.items():
                actual = nested_versions.get(mod_id)
                if actual != expected:
                    errors.append(f"{mod_id} version mismatch: expected {expected!r}, found {actual!r}")
    except (zipfile.BadZipFile, OSError) as exc:
        return [f"{path}: cannot read bundle JAR: {exc}"]
    return errors


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    findings = check_source_tree(Path.cwd()) + check_bundle(sys.argv[1])
    for finding in findings:
        print("ERROR:", finding)
    if findings:
        print(f"Validation failed: {len(findings)} error(s).")
        return 1
    print(
        f"Validation passed: version {EXPECTED_BUNDLE_VERSION}, {len(EXPECTED_COMPONENT_IDS)} unique top-level "
        "components, pinned component versions, valid nested-JAR metadata, and no unexpected project-owned runtime hooks."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
