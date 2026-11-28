"""命令行入口。默认输出脱敏 JSON 到 data/，加 --full 才输出到本地忽略目录。

PowerShell：
  python -I .\scripts\cli.py --username $env:SPORTSYUN_USERNAME --password $env:SPORTSYUN_PASSWORD
"""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import importlib.util
import json
from pathlib import Path
import sys

MODULE_PATH = Path(__file__).resolve().with_name("sportsyun.py")
spec = importlib.util.spec_from_file_location("sportsyun", MODULE_PATH)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


def main() -> None:
    parser = argparse.ArgumentParser(description="通过纯 HTTP API 提取学生体测数据")
    parser.add_argument("--username", required=True, help="学生账号，不写入磁盘")
    parser.add_argument("--password", required=True, help="学生密码，不写入磁盘")
    parser.add_argument("--full", action="store_true", help="保留身份字段，只写入忽略的 .runtime")
    args = parser.parse_args()
    client = module.SportsyunClient()
    client.login(args.username, args.password)
    data = {name: client.get(name) for name in module.ENDPOINTS}
    if args.full:
        runtime = Path(__file__).resolve().parent.parent / ".runtime"
        runtime.mkdir(exist_ok=True)
        for name in module.ENDPOINTS:
            html = client.request(module.ENDPOINTS[name])
            (runtime / f"{name}.html").write_text(html, encoding="utf-8")
    data["meta"] = {"source": module.BASE_URL, "format": "http-table-to-json/v1"}
    output = data if args.full else module.anonymize(data)
    folder = Path(__file__).resolve().parent.parent / (".runtime" if args.full else "data")
    folder.mkdir(exist_ok=True)
    filename = folder / ("latest.full.json" if args.full else "latest.json")
    filename.write_text(json.dumps(output, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"已提取 {', '.join(module.ENDPOINTS)}，输出：{filename}")


if __name__ == "__main__":
    main()
