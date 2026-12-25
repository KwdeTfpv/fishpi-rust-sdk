import org.gradle.internal.os.OperatingSystem
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val versionProps = Properties()
val versionFile = rootProject.projectDir.resolve("android/version.properties")
if (versionFile.exists()) {
    versionFile.inputStream().use { versionProps.load(it) }
}

val versionNameOverride = providers.gradleProperty("fishpiVersionName").orNull
val versionCodeOverride = providers.gradleProperty("fishpiVersionCode").orNull?.toIntOrNull()
val debugReleaseSigning =
    providers.gradleProperty("fishpiDebugReleaseSigning").orNull?.toBoolean() == true

val signingProps = Properties()
val signingFile = project.projectDir.resolve("signing.properties")
if (signingFile.exists()) {
    signingFile.inputStream().use { signingProps.load(it) }
}

fun signingValue(propertyName: String, environmentName: String): String? {
    return (signingProps.getProperty(propertyName) ?: System.getenv(environmentName))
        ?.takeIf { it.isNotBlank() }
}

val releaseStoreFile = signingValue("storeFile", "FISHPI_RELEASE_STORE_FILE")?.let { file(it) }
val releaseStorePassword = signingValue("storePassword", "FISHPI_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "FISHPI_RELEASE_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "FISHPI_RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFile?.exists() == true &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

android {
    namespace = "dev.fishpi.mobile"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.fishpi.mobile"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeOverride
            ?: (versionProps.getProperty("versionCode") ?: "1").toInt()
        versionName = versionNameOverride
            ?: versionProps.getProperty("versionName")
            ?: "0.1.0"
        val updateRepoOwner = (project.findProperty("updateRepoOwner") as String?) ?: "KwdeTfpv"
        val updateRepoName = (project.findProperty("updateRepoName") as String?) ?: "fishpi-rust-sdk"
        buildConfigField("String", "UPDATE_REPO_OWNER", "\"$updateRepoOwner\"")
        buildConfigField("String", "UPDATE_REPO_NAME", "\"$updateRepoName\"")
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (debugReleaseSigning && hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDir(layout.buildDirectory.dir("generated/rustJniLibs"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

val hostTag = when {
    OperatingSystem.current().isWindows -> "windows-x86_64"
    OperatingSystem.current().isMacOsX -> "darwin-x86_64"
    else -> "linux-x86_64"
}

val clangName = if (OperatingSystem.current().isWindows) {
    "aarch64-linux-android26-clang.cmd"
} else {
    "aarch64-linux-android26-clang"
}

val androidSdkDir = providers.environmentVariable("ANDROID_HOME")
    .orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
    .orElse("D:\\Android\\Sdk")

fun resolveNdkDir(): File {
    val explicit = providers.environmentVariable("ANDROID_NDK_HOME").orNull
    if (!explicit.isNullOrBlank()) {
        return file(explicit)
    }

    val sdk = file(androidSdkDir.get())
    val ndkRoot = sdk.resolve("ndk")
    return ndkRoot
        .listFiles()
        ?.filter { it.isDirectory }
        ?.sortedByDescending { it.name }
        ?.firstOrNull()
        ?: error("Android NDK not found under ${ndkRoot.absolutePath}")
}

val cargoBuildArm64 = tasks.register<Exec>("cargoBuildArm64") {
    val ndkDir = resolveNdkDir()
    val clangBin = ndkDir.resolve("toolchains/llvm/prebuilt/$hostTag/bin")
    val linker = clangBin.resolve(clangName)
    workingDir = rootProject.projectDir.resolve("android/native")
    environment("ANDROID_NDK_HOME", ndkDir.absolutePath)
    environment("PATH", "${clangBin.absolutePath}${File.pathSeparator}${System.getenv("PATH")}")
    environment("CC_aarch64_linux_android", linker.absolutePath)
    environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", linker.absolutePath)
    environment(
        "CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS",
        "-C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-z,common-page-size=16384",
    )
    commandLine("cargo", "build", "--locked", "--release", "--target", "aarch64-linux-android")
}

val copyRustArm64 = tasks.register<Copy>("copyRustArm64") {
    dependsOn(cargoBuildArm64)
    from(rootProject.layout.projectDirectory.file("android/native/target/aarch64-linux-android/release/libfishpi_sdk.so"))
    into(layout.buildDirectory.dir("generated/rustJniLibs/arm64-v8a"))
}

val checkUiContract = tasks.register("checkUiContract") {
    val sourceRoot = layout.projectDirectory.dir("src/main/java/dev/fishpi/mobile").asFile
    inputs.dir(sourceRoot)
    doLast {
        val packageRoot = "dev.fishpi.mobile"
        val data = "$packageRoot.data"
        val plugin = "$packageRoot.plugin"
        val allowed = mapOf(
            "ui/admin" to setOf("AdminArticle", "AdminBreezemoon", "AdminCapabilities", "AdminComment", "AdminDashboard", "AdminDomain", "AdminIpSummary", "AdminMilestone", "AdminRepeaterEntry", "AdminReport", "AdminReservedWord", "AdminTag"),
            "ui/bag" to setOf("MemberMedal", "PointBagItem"),
            "ui/components" to setOf("PointLedgerRow"),
            "ui/member" to setOf("MemberBenefits", "MemberLevel", "MemberStatus", "MembershipQuote", "MembershipReceipt"),
            "ui/milestone" to setOf("MilestoneEvent", "MilestoneMedia", "MilestoneSubmission"),
            "ui/points" to setOf("InvitationQuote", "InvitationReceipt", "InvitationStatusView", "RenameQuote", "RenameReceipt"),
            "ui/profile" to setOf("MemberPerson"),
            "ui/security" to setOf("MfaPreparation", "SecurityDevice"),
            "compat/content" to setOf("AttachmentUpload", "ComposerAttachment", "EmojiGroupView", "EmojiItemView", "ReportReason"),
            "compat/looks" to setOf("ChatAppearanceSnapshot", "MembershipStatus"),
            "compat/market" to setOf("ExtensionStoreItem", "ExtensionStoreUploadRequest"),
            "compat/profile" to setOf("MemberPost", "MoonRow"),
            "compat/room" to setOf("AtUserCandidate", "ChatFilterConfig", "ChatMediaKind", "ChatOnlineUser", "ChatRoomMessage", "SwipeQuote"),
            "compat/routes" to setOf("ChatFilterConfig", "HomeWorkSettings", "account.StoredAccount"),
            "shared/message" to setOf("ChatRoomMessage"),
        )
        val bridges = mapOf(
            "ui/admin/AdminRoute.kt" to setOf("$data.AdminAccount"),
            "ui/admin/AdminContent.kt" to setOf("$data.AdminAccount"),
            "ui/admin/AdminIps.kt" to setOf("$data.AdminAccount"),
            "ui/bag/BagRoute.kt" to setOf("$data.MemberProfiles"),
            "ui/profile/RelationsRoute.kt" to setOf("$data.MemberProfiles"),
            "ui/media/ChatAttachmentPicker.kt" to setOf("$data.AttachmentUploadQueue", "$data.account.AccountRepository"),
            "compat/article/ArticleReaderRoute.kt" to setOf("$plugin.PluginManager"),
            "compat/routes/LegacyPrivateChat.kt" to setOf("$plugin.PluginManager"),
            "compat/content/ReportDialog.kt" to setOf("$data.Reporting", "$data.account.AccountFailure"),
            "compat/profile/PublicCareer.kt" to setOf("$data.CareerNative", "$data.account.accountData"),
            "compat/profile/SelfCareer.kt" to setOf("$data.CareerNative", "$data.account.accountData", "$data.account.AccountFailure"),
            "compat/room/LegacyRoomRoute.kt" to setOf("$plugin.PluginMenuAction", "$plugin.PluginToolbarEntry"),
            "compat/room/ChatPluginFloatingPanel.kt" to setOf("$plugin.PluginToolbarAction", "$plugin.PluginToolbarEntry"),
        )
        val adapters = setOf(
            "compat/content/LibraryController.kt", "compat/notice/NoticeEnvironment.kt",
            "compat/preferences/PreferencesRoute.kt", "compat/plugins/PluginLibrary.kt", "compat/plugins/LibrarySetting.kt",
        )
        val restricted = Regex("""\b(?:dev\.fishpi\.mobile\.(?:data|plugin)\.|SharedPreferences\b|getSharedPreferences\s*\()""")
        val importName = Regex("""^\s*import\s+([\w.*]+)(?:\s+as\s+\w+)?\s*;?\s*(?://.*)?$""")
        val violations = mutableListOf<String>()
        sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val path = file.relativeTo(sourceRoot).invariantSeparatorsPath
            val folder = path.substringBeforeLast('/', "")
            val expected = (listOf(packageRoot) + folder.split('/').filter { it.isNotEmpty() }).joinToString(".")
            val lines = file.readLines()
            if (lines.firstOrNull { it.trimStart().startsWith("package ") }?.trim() != "package $expected") {
                violations += "$path: expected package $expected"
            }
            if (path in adapters || !(path.startsWith("compat/") || "ui" in folder.split('/'))) return@forEach
            val models = allowed[folder.split('/').take(2).joinToString("/")].orEmpty()
            lines.forEachIndexed { index, line ->
                if (!restricted.containsMatchIn(line) || line.trimStart().startsWith("//")) return@forEachIndexed
                val name = importName.matchEntire(line)?.groupValues?.get(1)
                if (name != null && (name in bridges[path].orEmpty() ||
                        (name.startsWith("$data.") && name.removePrefix("$data.") in models))) return@forEachIndexed
                violations += "$path:${index + 1}: ${line.trim()}"
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Package path or UI data/plugin/preferences boundary violation:\n" + violations.joinToString("\n"))
        }
    }
}

tasks.named("preBuild") {
    dependsOn(copyRustArm64, checkUiContract)
}

dependencies {
    constraints {
        implementation("org.jetbrains.compose.foundation:foundation:1.11.0")
        implementation("androidx.savedstate:savedstate-compose:1.4.0")
        implementation("org.jetbrains.kotlin:kotlin-stdlib:2.3.21")
        implementation("org.jetbrains:annotations:26.1.0")
    }
    implementation(platform(libs.androidx.compose.bom))
    implementation("androidx.javascriptengine:javascriptengine:1.0.0-alpha07")
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    implementation(libs.okhttp)
    implementation(libs.markwon.core)
    implementation(libs.markwon.html)
    implementation(libs.markwon.ext.tables)
    implementation(libs.emoji.java)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    // CameraX + ML Kit for full-screen QR scan with zoom
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)
    implementation("com.google.zxing:core:3.5.3")
    testImplementation(libs.junit)
}
