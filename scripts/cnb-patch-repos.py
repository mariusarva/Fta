#!/usr/bin/env python3
"""CNB 构建前置：把国内 Maven 镜像插到 settings.gradle.kts 的仓库列表最前面。

Maven Central 在 CNB 出口 IP 上会 429 限流，插件 classpath 解析直接挂掉；
init-script 的 beforeSettings 没能抢到 pluginManagement 顺序，所以这里直接改文件（幂等）。
"""
import pathlib
import sys

SETTINGS = pathlib.Path("settings.gradle.kts")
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

text = SETTINGS.read_text(encoding="utf-8")
if "mirrors.cloud.tencent.com" in text:
    print("已注入镜像，跳过")
    sys.exit(0)
if PLUGIN_ANCHOR not in text or DEPS_ANCHOR not in text:
    sys.exit("settings.gradle.kts 结构与预期不符，未注入镜像")
text = text.replace(PLUGIN_ANCHOR, PLUGIN_ANCHOR + PLUGIN_MIRRORS, 1)
text = text.replace(DEPS_ANCHOR, DEPS_ANCHOR + DEPS_MIRRORS, 1)
SETTINGS.write_text(text, encoding="utf-8")
print("已注入镜像仓库")
