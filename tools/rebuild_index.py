# -*- coding: utf-8 -*-
"""
重新编译昌吉课程表的 protobuf 学校索引。

用途：当你修改了 shared/assets/offline_repo/schools/resources/CJC/ 下的
      适配器（adapters.yaml 或 cjc_qz_01.js 的名称/URL/描述）后，需要重新
      生成 school_index.pb，否则 App 里的学校/适配器信息不会更新。

原理：复用上游 shiguang_warehouse 的 build_data.py（协议版本 2）。
      build_data.py 要求工作目录下同时存在 index/root_index.yaml 和 resources/。

用法（在工程根目录执行）：
    python tools/rebuild_index.py

依赖：
    pip install pyyaml protobuf
"""
import io
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

# 工程根目录（本脚本位于 <root>/tools/ 下）
ROOT = Path(__file__).resolve().parent.parent
OFFLINE_REPO = ROOT / "shared" / "assets" / "offline_repo"
INDEX_YAML = OFFLINE_REPO / "index" / "root_index.yaml"
RESOURCES = OFFLINE_REPO / "schools" / "resources"
OUT_PB = OFFLINE_REPO / "index" / "school_index.pb"
SCRIPT_DIR = ROOT / "build-tools" / "scripts"


def main() -> int:
    build_data = SCRIPT_DIR / "build_data.py"
    pb2 = SCRIPT_DIR / "school_index_pb2.py"

    for path in (INDEX_YAML, RESOURCES, build_data, pb2):
        if not path.exists():
            print(f"[ERROR] 缺少必要文件/目录: {path}", file=sys.stderr)
            return 1

    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        print(f"[1/3] 准备临时构建目录: {tmp_path}")

        # build_data.py 的硬编码路径：index/root_index.yaml 与 resources/
        (tmp_path / "index").mkdir(parents=True, exist_ok=True)
        shutil.copy2(INDEX_YAML, tmp_path / "index" / "root_index.yaml")
        shutil.copytree(RESOURCES, tmp_path / "resources")

        shutil.copy2(build_data, tmp_path / "build_data.py")
        shutil.copy2(pb2, tmp_path / "school_index_pb2.py")

        print("[2/3] 执行 build_data.py ...")
        result = subprocess.run(
            [sys.executable, "build_data.py"],
            cwd=tmp_path,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        if result.stdout:
            print(result.stdout)
        if result.returncode != 0:
            print(result.stderr, file=sys.stderr)
            print(f"[ERROR] build_data.py 退出码 {result.returncode}", file=sys.stderr)
            return result.returncode

        produced = tmp_path / "school_index.pb"
        if not produced.exists():
            print("[ERROR] 未生成 school_index.pb", file=sys.stderr)
            return 1

        print("[3/3] 写回索引文件 ...")
        shutil.copy2(produced, OUT_PB)
        print(f"  -> {OUT_PB}  ({OUT_PB.stat().st_size} bytes)")

    # 校验生成结果
    verify(OUT_PB)
    print("\n完成。记得重新构建 APK：")
    print("  gradlew.bat :androidApp:assembleRelease -I mirrors.init.gradle")
    return 0


def verify(pb_path: Path) -> None:
    """反解 protobuf，打印学校与适配器，确认内容正确。"""
    sys.path.insert(0, str(SCRIPT_DIR))
    try:
        from school_index_pb2 import SchoolIndex  # type: ignore
    except ImportError:
        print("[WARN] 无法导入 school_index_pb2，跳过校验")
        return

    index = SchoolIndex()
    index.ParseFromString(pb_path.read_bytes())
    print("\n--- 索引校验 ---")
    print(f"protocol_version = {index.protocol_version}")
    print(f"version_id       = {index.version_id}")
    print(f"schools          = {len(index.schools)}")
    for school in index.schools:
        print(f"  [{school.id}] {school.name} (initial={school.initial}, folder={school.resource_folder})")
        for adapter in school.adapters:
            print(f"      - {adapter.adapter_id}: {adapter.adapter_name}")
            print(f"        category={adapter.category} js={adapter.asset_js_path}")
            print(f"        url={adapter.import_url}")


if __name__ == "__main__":
    raise SystemExit(main())
