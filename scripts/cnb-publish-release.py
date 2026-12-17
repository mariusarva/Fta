#!/usr/bin/env python3
"""CNB Release 发布：建/更新 release，上传 APK 附件，确认上传。

用法：python3 scripts/cnb-publish-release.py <version> <apk路径> [说明md路径]
环境变量：CNB_TOKEN（流水线内置临时令牌）、CNB_REPO_SLUG、CNB_API_ENDPOINT
"""
import json
import os
import sys
import urllib.error
import urllib.request

VERSION = sys.argv[1].lstrip("v")
APK = sys.argv[2]
NOTE = sys.argv[3] if len(sys.argv) > 3 else None

TOKEN = os.environ.get("CNB_TOKEN") or ""
REPO = os.environ.get("CNB_REPO_SLUG") or "fta-fork/Fta"
BASE = (os.environ.get("CNB_API_ENDPOINT") or "https://api.cnb.cool").rstrip("/")
TAG = "v" + VERSION
ASSET = "Fta-v%s.apk" % VERSION

# 附件名固定成 Fta-v<版本>.apk，客户端按版本号直拼 CNB 下载地址，名字必须一致
if os.path.basename(APK) != ASSET:
    import shutil
    renamed = os.path.join(os.path.dirname(os.path.abspath(APK)), ASSET)
    shutil.copyfile(APK, renamed)
    APK = renamed


def api(method, path, body=None, timeout=120):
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


def body_text():
    if NOTE and os.path.isfile(NOTE):
        return open(NOTE, encoding="utf-8").read()
    return "Fta " + VERSION


status, existing = api("GET", "/%s/-/releases/tags/%s" % (REPO, TAG))
release_id = None
if status == 200 and isinstance(existing, dict) and existing.get("id"):
    release_id = existing["id"]
    print("release 已存在:", release_id, flush=True)
else:
    status, created = api("POST", "/%s/-/releases" % REPO, {
        "tag_name": TAG,
        "target_commitish": os.environ.get("CNB_BRANCH") or "rebase",
        "name": TAG,
        "body": body_text(),
        "draft": False,
        "prerelease": False,
        "make_latest": "true",
    })
    if status not in (200, 201) or not isinstance(created, dict):
        sys.exit("建 release 失败 %s %s" % (status, created))
    release_id = created["id"]
    print("release 新建:", release_id, flush=True)

size = os.path.getsize(APK)
status, up = api("POST", "/%s/-/releases/%s/asset-upload-url" % (REPO, release_id), {
    "asset_name": ASSET,
    "size": size,
    "overwrite": True,
    "ttl": 0,
})
if status not in (200, 201) or not isinstance(up, dict):
    sys.exit("取上传地址失败 %s %s" % (status, up))

put = urllib.request.Request(up["upload_url"], data=open(APK, "rb").read(), method="PUT")
put.add_header("Content-Length", str(size))
with urllib.request.urlopen(put, timeout=600) as resp:
    print("上传附件:", resp.status, ASSET, size, flush=True)

verify = up["verify_url"]
path = verify.split(BASE, 1)[-1] if verify.startswith(BASE) else verify
if "ttl=" not in path:
    path += ("&" if "?" in path else "?") + "ttl=0"
status, _ = api("POST", path, {})
if status not in (200, 201):
    sys.exit("确认上传失败 %s" % status)

status, rel = api("GET", "/%s/-/releases/%s" % (REPO, release_id))
assets = [(a.get("name"), a.get("size")) for a in (rel or {}).get("assets", [])]
print("发布完成:", TAG, release_id, assets, flush=True)
