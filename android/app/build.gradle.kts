import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Android 独立版本。1.0.12 起重置构建号，之后从 100012 递增。
val appVersion = "1.0.23"
val appVersionCode: Int = 100_023

/** 从仓库根目录 .env（git-ignored）读取默认值，避免把服务器地址写进受跟踪文件 */
val rootEnv: Map<String, String> by lazy {
    val f = rootProject.file("../.env")
    if (!f.exists()) emptyMap()
    else f.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
        .associate {
            val k = it.substringBefore('=').trim()
            val v = it.substringAfter('=').trim()
            k to v
        }
}

/** 构建参数：先找 Gradle 属性（-Pairhand.server=...），再找环境变量（AIRHAND_SERVER），最后回退到根目录 .env */
fun setting(prop: String, env: String): String? =
    (findProperty(prop) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(env)?.takeIf { it.isNotBlank() }
        ?: rootEnv[env]?.takeIf { it.isNotBlank() }

// 中转服务器地址和证书指纹的默认值编译进程序（和桌面版一样），装好之后可以在"设置"里改
val defaultServer = setting("airhand.server", "AIRHAND_SERVER") ?: "127.0.0.1:4433"
val defaultFingerprint = setting("airhand.serverFp", "AIRHAND_SERVER_FP") ?: ""
val defaultAccountUrl = setting("airhand.accountUrl", "AIRHAND_ACCOUNT_URL")?.trim() ?: ""
run {
    // 指纹写错了在构建时就报错（规则与 airhand_link::net::parse_fingerprint 相同）
    val hexDigits = "0123456789abcdef"
    val ok = defaultFingerprint.all { it.isWhitespace() || it == ':' || it.lowercaseChar() in hexDigits }
    val digits = defaultFingerprint.count { it.lowercaseChar() in hexDigits }
    require(ok && (digits == 0 || digits == 64)) {
        "AIRHAND_SERVER_FP must be the 64 hex digit fingerprint printed in the server log (`:` and spaces are allowed)"
    }
}

// 自动更新从哪个 GitHub 仓库的 Releases 取新版本（owner/repo，见 core/Update.kt）。发布流程设成仓库自己；
// 自建服务请在构建时指定自己的更新仓库，避免更新覆盖自建配置。
val updateRepo = setting("airhand.updateRepo", "AIRHAND_UPDATE_REPO")?.trim() ?: "leigedi1/airhandup"
require(updateRepo.isEmpty() || Regex("""[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+""").matches(updateRepo)) {
    "AIRHAND_UPDATE_REPO must be a GitHub repository like sqlpxc/airhand, got $updateRepo"
}
val updatePublicKey = setting("airhand.updatePublicKey", "AIRHAND_UPDATE_PUBLIC_KEY")?.trim().orEmpty()
require(updatePublicKey.isEmpty() || Regex("""[A-Za-z0-9+/]{122}==""").matches(updatePublicKey)) {
    "AIRHAND_UPDATE_PUBLIC_KEY must be a base64 P-256 SPKI public key"
}

// 编译哪些 ABI 的 Rust 库：默认手机 / 电视常见的三种；调试时可以只编一种（-Pairhand.abis=x86_64）
val rustAbis = (setting("airhand.abis", "AIRHAND_ABIS") ?: "arm64-v8a,armeabi-v7a,x86_64")
    .split(',').map { it.trim() }.filter { it.isNotEmpty() }

// 发布版签名：设置了 AIRHAND_KEYSTORE 就用它，否则用调试签名（这样构建出来的 APK 也能直接安装）
val keystore = setting("airhand.keystore", "AIRHAND_KEYSTORE")?.let { file(it) }

android {
    namespace = "app.airhand.android"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }
    ndkVersion = run {
        val sdk = setting("sdk.dir", "ANDROID_HOME")
            ?: rootProject.file("local.properties").takeIf { it.isFile }?.let { props ->
                props.inputStream().use { stream ->
                    Properties().apply { load(stream) }.getProperty("sdk.dir")
                }
            }
            ?: return@run "27.2.12479018"
        val ndkRoot = file("$sdk/ndk")
        when {
            file("$sdk/ndk/27.2.12479018").exists() -> "27.2.12479018"
            ndkRoot.exists() -> ndkRoot.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith("27.") }
                ?.map { it.name }
                ?.maxOrNull() ?: "27.2.12479018"
            else -> "27.2.12479018"
        }
    }

    defaultConfig {
        applicationId = "app.airhand.android"
        minSdk = 24
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "DEFAULT_SERVER", "\"${defaultServer.replace("\"", "")}\"")
        buildConfigField("String", "DEFAULT_SERVER_FP", "\"${defaultFingerprint.trim()}\"")
        buildConfigField("String", "DEFAULT_ACCOUNT_URL", "\"${defaultAccountUrl.replace("\"", "")}\"")
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
        buildConfigField("String", "UPDATE_PUBLIC_KEY", "\"$updatePublicKey\"")
        ndk { abiFilters += rustAbis }
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = keystore
                storePassword = setting("airhand.keystorePassword", "AIRHAND_KEYSTORE_PASSWORD")
                keyAlias = setting("airhand.keyAlias", "AIRHAND_KEY_ALIAS")
                keyPassword = setting("airhand.keyPassword", "AIRHAND_KEY_PASSWORD")
                    ?: setting("airhand.keystorePassword", "AIRHAND_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // 应用内可以离线切换语言，即使从 App Bundle 安装也要带上完整的中英文资源。
    bundle {
        language { enableSplit = false }
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    lint {
        checkReleaseBuilds = true
        abortOnError = true
        fatal += "NewApi"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { test ->
            // MessagesTest 直接读 Rust 源码里的 Problem / NoticeView 和两种语言的 strings.xml，检查每一种都有文案。
            // 把这些文件声明为输入：只改了 Rust 或者只改了某一种语言时测试也会重新跑，不会被当成"已是最新"跳过
            val repo = rootProject.projectDir.parentFile
            test.systemProperty("airhand.repo", repo.absolutePath)
            test.inputs.files(
                repo.resolve("crates/airhand-link/src/problem.rs"),
                repo.resolve("crates/airhand-link/src/controller/session.rs"),
                repo.resolve("crates/airhand-proto/src/session.rs"),
            ).withPropertyName("rustMessageEnums").withPathSensitivity(PathSensitivity.RELATIVE)
            // ProtocolTest 读和 Rust、桌面控制台共用的协议样例
            test.inputs.file(repo.resolve("crates/airhand-link/tests/protocol.json"))
                .withPropertyName("protocolFixture").withPathSensitivity(PathSensitivity.RELATIVE)
            test.inputs.file(repo.resolve(".github/scripts/test-update.json"))
                .withPropertyName("updateFixture").withPathSensitivity(PathSensitivity.RELATIVE)
            test.inputs.files(fileTree("src/main/res") { include("values*/strings.xml") })
                .withPropertyName("strings").withPathSensitivity(PathSensitivity.RELATIVE)
            test.inputs.file("src/main/res/xml/locales_config.xml")
                .withPropertyName("localesConfig").withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

base {
    archivesName.set("Airhandup-$appVersion")
}

// ───────────── Rust 核心：用 cargo-ndk 编译 ../native，输出到 build/rustJniLibs/<abi>/ ─────────────
abstract class CargoNdk : Exec() {
    @get:OutputDirectory abstract val jniLibs: DirectoryProperty
}

val cargoBuild = tasks.register<CargoNdk>("cargoBuild") {
    description = "Builds the Rust core (android/native) for $rustAbis with cargo-ndk"
    group = "build"
    val nativeDir = rootProject.file("native")
    jniLibs.set(layout.buildDirectory.dir("rustJniLibs"))
    workingDir = nativeDir
    inputs.dir(nativeDir.resolve("src"))
    inputs.files(nativeDir.resolve("Cargo.toml"), nativeDir.resolve("Cargo.lock"))
    inputs.dir(rootProject.file("../crates"))
    inputs.property("abis", rustAbis)
    val ndkDirectory = androidComponents.sdkComponents.ndkDirectory
    inputs.property("ndkVersion", android.ndkVersion!!)
    doFirst {
        val ndkPath = ndkDirectory.get().asFile.absolutePath
        environment("ANDROID_NDK_HOME", ndkPath)
        // CI 的运行环境预先把 ANDROID_NDK_ROOT 设成它自带的 NDK：不一致的话 cargo-ndk 会警告（它用的是 ANDROID_NDK_HOME）
        environment("ANDROID_NDK_ROOT", ndkPath)
    }
    val args = mutableListOf("cargo", "ndk")
    rustAbis.forEach { args += listOf("-t", it) }
    args += listOf("--platform", "24", "-o", jniLibs.get().asFile.absolutePath, "build", "--release")
    commandLine(args)
}

// debug 和 release 共用同一份 Rust 库；AGP 从生成任务推导依赖，不用挂到 preBuild。
androidComponents.onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuild, CargoNdk::jniLibs)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.biometric:biometric:1.1.0")
    // Biometric 1.1.0 间接引入的 Fragment 1.2.5 会拒绝 Activity Result 生成的 16 位以上请求码。
    implementation("androidx.fragment:fragment:1.8.5")
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.json)
}
