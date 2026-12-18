#!/usr/bin/env python3
"""把测试包作为「提交附件」上传到 CNB（不建 Release、不打 tag）。

用法：python3 scripts/cnb-upload-commit-asset.py <版本号> <apk路径>
环境变量：CNB_TOKEN（流水线内置临时令牌）、CNB_REPO_SLUG、CNB_API_ENDPOINT、CNB_COMMIT
下载地址：https://cnb.cool/<repo>/-/commit-assets/download/<commit>/<文件名>
"""
import json
import os
import shutil
import sys
import urllib.error
import urllib.request

VERSION = sys.argv[1].lstrip("v")
APK = sys.argv[2]

TOKEN = os.environ.get("CNB_TOKEN") or ""
REPO = os.environ.get("CNB_REPO_SLUG") or "fta-fork/Fta"
BASE = (os.environ.get("CNB_API_ENDPOINT") or "https://api.cnb.cool").rstrip("/")
COMMIT = os.environ.get("CNB_COMMIT") or ""
ASSET = "Fta-v%s.apk" % VERSION

if not COMMIT:
    sys.exit("缺 CNB_COMMIT")

if os.path.basename(APK) != ASSET:
    renamed = os.path.join(os.path.dirname(os.path.abspath(APK)), ASSET)
    shutil.copyfile(APK, renamed)
    APK = renamed


def api(method, path, body=None, timeout=180):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Authorization", "Bearer " + TOKEN)
    req.add_header("Content-Type", "application/json")
    req.add_header("Accept", "application/vnd.cnb.api+json")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            return resp.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as exc:
        return exc.code, exc.read().decode("utf-8", "replace")[:400]


size = os.path.getsize(APK)
status, up = api("POST", "/%s/-/git/commit-assets/%s/asset-upload-url" % (REPO, COMMIT), {
    "asset_name": ASSET,
    "size": size,
    "ttl": 0,
})
if status not in (200, 201) or not isinstance(up, dict):
    sys.exit("取上传地址失败 %s %s" % (status, up))

put = urllib.request.Request(up["upload_url"], data=open(APK, "rb").read(), method="PUT")
put.add_header("Content-Length", str(size))
with urllib.request.urlopen(put, timeout=900) as resp:
    print("上传提交附件:", resp.status, ASSET, size, flush=True)

verify = up["verify_url"]
path = verify.split(BASE, 1)[-1] if verify.startswith(BASE) else verify
if "ttl=" not in path:
    path += ("&" if "?" in path else "?") + "ttl=0"
status, _ = api("POST", path, {})
if status not in (200, 201):
    sys.exit("确认上传失败 %s" % status)

host = (os.environ.get("CNB_WEB_ENDPOINT") or "https://cnb.cool").rstrip("/")
print("测试包下载地址: %s/%s/-/commit-assets/download/%s/%s" % (host, REPO, COMMIT, ASSET), flush=True)
