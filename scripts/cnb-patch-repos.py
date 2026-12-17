#!/usr/bin/env python3
"""CNB 构建前置：把国内 Maven 镜像插到 settings.gradle.kts 与 build.gradle.kts 的仓库列表最前面。

Maven Central 在 CNB 出口 IP 上会 429 限流，插件 classpath 解析直接挂掉；
init-script 的 beforeSettings 没能抢到 pluginManagement 顺序，所以这里直接改文件（幂等）。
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

changed = False

text = SETTINGS.read_text(encoding="utf-8")
if "mirrors.cloud.tencent.com" in text:
    print("settings.gradle.kts 已注入镜像，跳过")
else:
    if PLUGIN_ANCHOR not in text or DEPS_ANCHOR not in text:
        sys.exit("settings.gradle.kts 结构与预期不符，未注入镜像")
    text = text.replace(PLUGIN_ANCHOR, PLUGIN_ANCHOR + PLUGIN_MIRRORS, 1)
    text = text.replace(DEPS_ANCHOR, DEPS_ANCHOR + DEPS_MIRRORS, 1)
    SETTINGS.write_text(text, encoding="utf-8")
    print("已注入 settings.gradle.kts 镜像仓库")
    changed = True

# buildscript{} 里的 classpath 解析不走 settings 的 pluginManagement，单独补一遍
build = ROOT_BUILD.read_text(encoding="utf-8")
if "mirrors.cloud.tencent.com" in build:
    print("build.gradle.kts 已注入镜像，跳过")
else:
    if BUILDSCRIPT_ANCHOR not in build:
        sys.exit("build.gradle.kts 结构与预期不符，未注入 buildscript 镜像")
    build = build.replace(BUILDSCRIPT_ANCHOR, BUILDSCRIPT_ANCHOR + DEPS_MIRRORS, 1)
    ROOT_BUILD.write_text(build, encoding="utf-8")
    print("已注入 build.gradle.kts buildscript 镜像仓库")
    changed = True

print("完成" if changed else "全部已注入")
