plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val releaseStoreFile = System.getenv("ETA_RELEASE_STORE_FILE")
val releaseStorePassword = System.getenv("ETA_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = System.getenv("ETA_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("ETA_RELEASE_KEY_PASSWORD")
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() }

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// CI 对非发版构建传入提交号，按 SemVer 构建元数据追加为 +<sha>，不影响版本先后；本地与发版构建不传
val buildMetadata = providers.gradleProperty("eta.buildMetadata").orNull?.takeIf { it.isNotBlank() }
require(buildMetadata == null || buildMetadata.matches(Regex("[0-9A-Za-z.-]+"))) {
    "eta.buildMetadata 只能包含字母、数字、点和连字符"
}
val buildMetadataSuffix = buildMetadata?.let { "+$it" }.orEmpty()

android {
    namespace = "io.github.mangi.eta"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        // 与主线 io.github.mangi.eta 并存的分支包名
        applicationId = "io.github.spfn.eta"
        minSdk = 34
        targetSdk = 37
        // versionCode 规则：yyyyMMdd + 两位当日序号。fork 序号直接累加到当日序号位上，
        // 这样每次发版 versionCode 都严格递增（之前固定成常量，装完新包版本号看起来反而"退回"了）。
        // 发版时通过 -Peta.forkVersion=N 传入（CI 的 workflow_dispatch 参数）。
        val forkVersion = (providers.gradleProperty("eta.forkVersion").orNull ?: "0").toIntOrNull() ?: 0
        // 3.6 起换基准：必须严格大于上一代最后构建值（3.5-fork.46 = 2026113046），
        // 取 2026120600（yyyyMMdd + 两位当日序号）作为 3.6 的起点，fork 序号继续累加。
        // 以后再升大版本时，同样只换这里的基准，保证单调递增。
        // Fta 分支：对外版本号进入 1.1 大版本。
        // forkBaseCode 跳到 2026121200：必须严格大于上一代最后构建值（1.0.67 = 2026120667），
        // 否则新包 versionCode 回退，覆盖安装会被系统拒绝。
        // 再次升大版本时同样只换这里的基准，保证单调递增。
        // 1.5 大版本：基准跳到 2026150000，必须大于 1.3 最后构建值 2026130064，
        // 保证覆盖安装不会因 versionCode 回退被系统拒绝。
        // 1.6 大版本：基准跳到 2026160000，必须大于 1.5 最后构建值 2026150078。
        // 1.7 大版本：基准跳到 2026170000，必须大于 1.6 最后构建值 2026160016。
        // 1.8 大版本：基准跳到 2026180000，必须大于 1.7 最后构建值 2026170032（COUI 收口版）。
        // 1.9 大版本：基准跳到 2026190000，必须大于 1.8 最后构建值 2026180056（结构对齐版）。
        // 2.0 大版本（飞牛）：基准跳到 2026200000，必须大于 1.9 最后构建值 2026190019（1.9.19）；此后所有更新在飞牛 2.0 基准上递增。
        // 2.1 大版本：基准跳到 2026210000，必须大于 2.0 最后构建值 2026200045（2.0.45）；此后所有更新在飞牛 2.1 基准上递增。
        val forkBaseCode = 2026210000
        val forkBaseName = "2.1"
        versionCode = forkBaseCode + forkVersion
        versionName = "$forkBaseName.$forkVersion"

        ndk {
            // 同时过滤本地与依赖 AAR 的原生库，确保 APK 仅包含 ARM64。
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // 版本名带构建类型标记，设置页与 APK 文件名据此区分 Debug 包
            versionNameSuffix = "-debug" + buildMetadataSuffix
            isMinifyEnabled = false
            isPseudoLocalesEnabled = true
        }
        release {
            versionNameSuffix = buildMetadataSuffix
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        localeFilters += listOf("en", "b+zh+Hans", "b+zh+Hant")
    }

    packaging {
        dex {
            useLegacyPackaging = true
        }
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += setOf("**/libproot_exec.so", "**/libproot_loader.so", "**/libeta_pty.so", "**/libeta_ghostty_vt.so")
        }
        resources {
            // 合并 Xposed 模块声明，避免 release 裁剪后模块入口失效
            merges += "META-INF/xposed/*"
            // 仅排除会引发打包冲突的签名/版本元数据，避免误伤 Compose 资源
            excludes += "META-INF/*.kotlin_module"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            // 运行期不读取的库内资源：commons-codec 的人名语音规则、仅完整 kotlin-reflect 使用的内建元数据、协程调试探针
            excludes += "org/apache/commons/codec/language/**"
            excludes += "kotlin/**.kotlin_builtins"
            excludes += "DebugProbesKt.bin"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        // versionCode 采用日期编码，已发布值只能递增；上限 2100000000 足够覆盖到 2099 年。
        disable += "HighAppVersionCode"
        // 本 fork 只维护「英文默认 + zh-Hans + zh-Hant」三套文案，其余语言回退英文；
        // MissingTranslation 属于文案完整性提示，不阻断构建。
        disable += "MissingTranslation"
        // Prompt 设置页仍在用 LocalContext.current.getString(...)：低频设置界面、配置变化时不留驻，
        // 迁移到 LocalResources 需要单独一轮重构（35 处 / 9 个文件 / 含回调 lambda）。
        disable += "LocalContextGetResourceValueCall"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Robolectric 在高版本 JDK 下需要访问内部 API，参数只作用于测试 JVM。
        unitTests.all {
            it.jvmArgs(
                "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "--add-opens=java.base/java.util=ALL-UNNAMED",
                "--add-opens=java.base/java.io=ALL-UNNAMED",
                "--add-opens=java.base/java.net=ALL-UNNAMED",
                "--add-opens=java.base/java.security=ALL-UNNAMED",
                "--add-opens=java.base/java.text=ALL-UNNAMED",
                "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
                "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
                "--enable-native-access=ALL-UNNAMED",
            )
        }
    }
}

androidComponents {
    onVariants { variant ->
        // 文件名只取 versionName：构建类型标记与 CI 构建元数据都由 versionNameSuffix 带出
        variant.outputs.forEach { output ->
            output.outputFileName.set(output.versionName.map { "Fta-v$it.apk" })
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    // Vosk 引擎已移除（只保留 SenseVoice Q8_0）；其 AAR 会带入 9.6MB libvosk.so。
    implementation(libs.jsoup)
    implementation(libs.zxing.core)
    implementation(libs.commons.compress)
    implementation(libs.xz)
    compileOnly(libs.libxposed.api)
    // UI 侧 RemotePreferences 写入桥：通过 XposedService 将配置提交到 LSPosed 数据库；
    // Hook 侧用 XposedInterface.getRemotePreferences 读取当前进程持有的配置缓存。
    implementation(libs.libxposed.service)
    implementation(libs.dexkit)
    constraints {
        // 延续旧依赖图中共用的窗口尺寸和 Android 兼容组件版本。
        implementation(libs.androidx.compose.window.size)
        implementation(libs.androidx.core.ktx)
    }
    implementation(libs.miuix.ui)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.material)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.preference)
    implementation(libs.material.icons.extended)
    implementation(libs.androidx.navigationevent)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)
    implementation("androidx.documentfile:documentfile:1.0.1")
    // 只使用 GFM 解析器；聊天渲染层由 ui/markdown 自建，按块冻结并接入逐字显现。
    implementation(libs.intellij.markdown)
    implementation(libs.ratex.android)
    implementation(libs.hidden.api.bypass)

    // DataStore：Provider / Model 结构化 JSON 与当前选中 ID 等键值
    implementation(libs.datastore.preferences)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // OkHttp：替代 HttpURLConnection，支持 SSE
    implementation(libs.okhttp)
    implementation(libs.nimbus.jose.jwt)
    implementation(libs.okhttp.sse)

    // Kotlinx Serialization：Provider 设置与运行时配置 JSON
    implementation(libs.kotlinx.serialization.json)

    // Coroutines：显式引入，避免依赖传递版本不确定
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
}
