#!/usr/bin/env python3
"""CNB 构建前置：把国内 Maven 镜像插到 settings.gradle.kts 与 build.gradle.kts 的仓库列表最前面。

Maven Central 在 CNB 出口 IP 上会 429 限流，插件 classpath 解析直接挂掉；
init-script 的 beforeSettings 没能抢到 pluginManagement 顺序，所以这里直接改文件（幂等）。

幂等按 anchor 各自判断（不再整文件搜域名，避免文件里别处出现同一域名就整段跳过）；
任意一步失败都把已写文件回滚成原内容，不留半注入的脏工作区。
"""
import pathlib
import sys

SETTINGS = pathlib.Path("settings.gradle.kts")
ROOT_BUILD = pathlib.Path("build.gradle.kts")

PLUGIN_MIRRORS = """        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/gradle-plugins/") }
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
"""
DEPS_MIRRORS = """        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
"""

PLUGIN_ANCHOR = "pluginManagement {\n    repositories {\n"
DEPS_ANCHOR = "dependencyResolutionManagement {\n    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)\n    repositories {\n"
BUILDSCRIPT_ANCHOR = "buildscript {\n    repositories {\n"

# (文件, anchor 名, anchor 文本, 注入内容)
INJECTIONS = [
    (SETTINGS, "pluginManagement", PLUGIN_ANCHOR, PLUGIN_MIRRORS),
    (SETTINGS, "dependencyResolutionManagement", DEPS_ANCHOR, DEPS_MIRRORS),
    (ROOT_BUILD, "buildscript", BUILDSCRIPT_ANCHOR, DEPS_MIRRORS),
]

originals = {}
texts = {}
changed = False


def load(path):
    if path not in texts:
        originals[path] = path.read_text(encoding="utf-8")
        texts[path] = originals[path]
    return texts[path]


def rollback():
    for path, original in originals.items():
        try:
            if path.read_text(encoding="utf-8") != original:
                path.write_text(original, encoding="utf-8")
                print("回滚:", path)
        except OSError as exc:
            print("回滚失败:", path, exc, file=sys.stderr)


try:
    for path, name, anchor, mirrors in INJECTIONS:
        text = load(path)
        if anchor + mirrors in text:
            print("%s: %s 镜像已注入，跳过" % (path, name))
            continue
        if anchor not in text:
            raise RuntimeError("%s 里找不到 %s anchor，结构已变，未注入镜像" % (path, name))
        texts[path] = text.replace(anchor, anchor + mirrors, 1)
        print("已注入 %s: %s 镜像" % (path, name))
        changed = True

    for path, text in texts.items():
        if text != originals[path]:
            path.write_text(text, encoding="utf-8")
except Exception as exc:  # 任何一步失败都回滚，避免留下脏的受版本控制文件
    rollback()
    sys.exit(str(exc))

print("完成" if changed else "全部已注入")
