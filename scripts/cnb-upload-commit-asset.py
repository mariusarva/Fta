#!/usr/bin/env python3
"""把测试包作为「提交附件」上传到 CNB（不建 Release、不打 tag）。

用法：python3 scripts/cnb-upload-commit-asset.py <版本号> <apk路径>
环境变量：CNB_TOKEN（流水线内置临时令牌）、CNB_REPO_SLUG、CNB_API_ENDPOINT、CNB_COMMIT
下载地址：https://cnb.cool/<repo>/-/commit-assets/download/<commit>/<文件名>
附件保留 7 天（TTL=7）；同一 commit 重跑会先删掉同名旧附件，再上传。
"""
import json
import os
import shutil
import sys
import urllib.error
import urllib.parse
import urllib.request

if len(sys.argv) < 3:
    sys.exit("用法: cnb-upload-commit-asset.py <版本号> <apk路径>")

VERSION = sys.argv[1].lstrip("v")
APK = sys.argv[2]

TOKEN = os.environ.get("CNB_TOKEN") or ""
REPO = os.environ.get("CNB_REPO_SLUG") or "fta-fork/Fta"
BASE = (os.environ.get("CNB_API_ENDPOINT") or "https://api.cnb.cool").rstrip("/")
COMMIT = os.environ.get("CNB_COMMIT") or ""
ASSET = "Fta-v%s.apk" % VERSION
# 附件保留天数：0 是「永久」，测试包会一路累积，固定 7 天
TTL_DAYS = 7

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


# commit-assets 上传接口没有 overwrite 参数：同一 commit 重跑会多出一个同名附件，
# 所以先查列表，把同名旧附件删掉再传（删不到就说明本来就没有）。
status, existing = api("GET", "/%s/-/git/commit-assets/%s" % (REPO, COMMIT))
if status != 200:
    sys.exit("查询提交附件列表失败 %s %s" % (status, existing))
for asset in existing if isinstance(existing, list) else []:
    if asset.get("name") != ASSET:
        continue
    asset_id = asset.get("id")
    status, deleted = api("DELETE", "/%s/-/git/commit-assets/%s/%s" % (REPO, COMMIT, asset_id))
    if status not in (200, 204):
        sys.exit("删除同名旧附件失败 %s %s %s" % (asset_id, status, deleted))
    print("已删除同名旧附件:", asset_id, ASSET, flush=True)

size = os.path.getsize(APK)
status, up = api("POST", "/%s/-/git/commit-assets/%s/asset-upload-url" % (REPO, COMMIT), {
    "asset_name": ASSET,
    "size": size,
    "ttl": TTL_DAYS,
})
if status not in (200, 201) or not isinstance(up, dict):
    sys.exit("取上传地址失败 %s %s" % (status, up))

with open(APK, "rb") as fh:
    put = urllib.request.Request(up["upload_url"], data=fh, method="PUT")
    put.add_header("Content-Length", str(size))
    with urllib.request.urlopen(put, timeout=900) as resp:
        print("上传提交附件:", resp.status, ASSET, size, flush=True)

verify = up["verify_url"]
if verify.startswith(BASE):
    path = verify[len(BASE):]
else:
    parsed = urllib.parse.urlparse(verify)
    path = parsed.path + ("?" + parsed.query if parsed.query else "")
if "ttl=" not in path:
    path += ("&" if "?" in path else "?") + "ttl=%d" % TTL_DAYS
status, _ = api("POST", path, {})
if status not in (200, 201):
    sys.exit("确认上传失败 %s" % status)

status, after = api("GET", "/%s/-/git/commit-assets/%s" % (REPO, COMMIT))
asset = next((a for a in (after if isinstance(after, list) else []) if a.get("name") == ASSET), None)
if asset is None:
    sys.exit("上传确认后附件列表里没有 %s" % ASSET)
if asset.get("size_in_byte") not in (None, size):
    sys.exit("附件大小不一致: 远端 %s，本地 %s" % (asset.get("size_in_byte"), size))
print("附件已确认: %s %s bytes ttl=%d天 expired_at=%s"
      % (ASSET, asset.get("size_in_byte"), TTL_DAYS, asset.get("expired_at") or "-"), flush=True)

host = (os.environ.get("CNB_WEB_ENDPOINT") or "https://cnb.cool").rstrip("/")
print("测试包下载地址: %s/%s/-/commit-assets/download/%s/%s" % (host, REPO, COMMIT, ASSET), flush=True)
