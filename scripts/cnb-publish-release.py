#!/usr/bin/env python3
"""CNB Release 发布：建/更新 release，上传 APK 附件，确认上传。

用法：python3 scripts/cnb-publish-release.py <version> <apk路径> [说明md路径] [commit]
环境变量：CNB_TOKEN（流水线内置临时令牌）、CNB_REPO_SLUG、CNB_API_ENDPOINT、CNB_COMMIT
commit 缺省取环境变量 CNB_COMMIT；release 的 target_commitish 固定用这个 commit，
并与 APK versionName 里的 +<sha> 交叉校验，避免 tag 指向「不是这个包那个提交」。
"""
import json
import os
import shutil
import sys
import re
import urllib.error
import urllib.request

if len(sys.argv) < 3:
    sys.exit("用法: cnb-publish-release.py <version> <apk路径> [说明md路径] [commit]")

VERSION = sys.argv[1].lstrip("v")
APK = sys.argv[2]
NOTE = sys.argv[3] if len(sys.argv) > 3 and sys.argv[3] else None
COMMIT = (sys.argv[4] if len(sys.argv) > 4 else "") or os.environ.get("CNB_COMMIT") or ""

TOKEN = os.environ.get("CNB_TOKEN") or ""
REPO = os.environ.get("CNB_REPO_SLUG") or "fta-fork/Fta"
BASE = (os.environ.get("CNB_API_ENDPOINT") or "https://api.cnb.cool").rstrip("/")
TAG = "v" + VERSION
ASSET = "Fta-v%s.apk" % VERSION

# 附件名固定成 Fta-v<版本>.apk，客户端按版本号直拼 CNB 下载地址，名字必须一致
if os.path.basename(APK) != ASSET:
    renamed = os.path.join(os.path.dirname(os.path.abspath(APK)), ASSET)
    shutil.copyfile(APK, renamed)
    APK = renamed


def axml_strings(blob):
    """解析 AndroidManifest.xml（AXML）字符串池，返回所有字符串。"""
    import struct

    if len(blob) < 8 or struct.unpack_from("<H", blob, 0)[0] != 0x0003:
        return []
    pos = struct.unpack_from("<H", blob, 2)[0]
    while pos + 8 <= len(blob):
        chunk_type, header_size, chunk_size = struct.unpack_from("<HHI", blob, pos)
        if chunk_size <= 0:
            break
        if chunk_type == 0x0001:  # string pool
            count, _, flags, strings_start = struct.unpack_from("<IIII", blob, pos + 8)
            utf8 = bool(flags & 0x100)
            out = []
            for i in range(count):
                off = pos + strings_start + struct.unpack_from("<I", blob, pos + header_size + i * 4)[0]
                if utf8:
                    # u8 长度（1 或 2 字节扩展）+ u8 字节长度 + 数据 + 0x00
                    n = blob[off]
                    off += 2 if n & 0x80 else 1
                    n = blob[off]
                    if n & 0x80:
                        n = ((n & 0x7F) << 8) | blob[off + 1]
                        off += 2
                    else:
                        off += 1
                    out.append(blob[off:off + n].decode("utf-8", "replace"))
                else:
                    n = struct.unpack_from("<H", blob, off)[0]
                    off += 2
                    if n & 0x8000:
                        n = ((n & 0x7FFF) << 16) | struct.unpack_from("<H", blob, off)[0]
                        off += 2
                    out.append(blob[off:off + n * 2].decode("utf-16-le", "replace"))
            return out
        pos += chunk_size
    return []


def apk_version_name(apk_path):
    """取 APK 的 versionName：优先同目录的 Gradle output-metadata.json，其次解 AXML 字符串池。"""
    import json
    import zipfile

    meta = os.path.join(os.path.dirname(os.path.abspath(apk_path)), "output-metadata.json")
    if os.path.isfile(meta):
        try:
            elements = json.load(open(meta, encoding="utf-8")).get("elements") or []
            for element in elements:
                if element.get("outputFile") == os.path.basename(apk_path):
                    return element.get("versionName")
            if elements:
                return elements[0].get("versionName")
        except (OSError, ValueError):
            pass
    try:
        with zipfile.ZipFile(apk_path) as zf:
            strings = axml_strings(zf.read("AndroidManifest.xml"))
    except (OSError, KeyError, zipfile.BadZipFile):
        return None
    for value in strings:
        if re.match(r"^\d+(\.\d+)+([+-].*)?$", value) and not value.endswith("."):
            return value
    return None


if not COMMIT:
    sys.exit("缺 commit：请传第 4 个参数或设置 CNB_COMMIT（release 的 target_commitish 必须指向发布包那个提交）")

version_name = apk_version_name(APK)
if not version_name:
    sys.exit("读不到 APK 的 versionName，无法与 commit 交叉校验: " + APK)
built_version, _, built_sha = version_name.partition("+")
if built_version != VERSION:
    sys.exit("APK versionName %s 与发布版本 %s 不一致" % (version_name, VERSION))
if not built_sha:
    sys.exit("APK versionName %s 没有 +<sha> 构建元数据，无法确认它对应哪个提交" % version_name)
if not COMMIT.startswith(built_sha) and not built_sha.startswith(COMMIT[:len(built_sha)]):
    sys.exit("target_commitish %s 与 APK versionName 的 +%s 不一致，拒绝发布" % (COMMIT, built_sha))
print("版本校验通过: versionName=%s commit=%s" % (version_name, COMMIT), flush=True)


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
    # 已存在的 release：若记录的是提交哈希就严格比对；是分支名（历史写法）只告警，
    # 分支会随新提交前移，据此直接失败会挡住合法重发。
    tag_commitish = (existing.get("tag_commitish") or "").strip()
    if tag_commitish and re.fullmatch(r"[0-9a-fA-F]{7,40}", tag_commitish):
        if not COMMIT.startswith(tag_commitish) and not tag_commitish.startswith(COMMIT):
            sys.exit("release %s 的 tag_commitish=%s 与目标 commit %s 不一致" % (TAG, tag_commitish, COMMIT))
    elif tag_commitish:
        print("注意: release %s 的 tag_commitish 是分支名 %s，不做哈希比对" % (TAG, tag_commitish), flush=True)
    print("release 已存在:", release_id, flush=True)
elif status not in (200, 404):
    sys.exit("查询 release 失败 %s %s" % (status, existing))
else:
    status, created = api("POST", "/%s/-/releases" % REPO, {
        "tag_name": TAG,
        "target_commitish": COMMIT,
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
