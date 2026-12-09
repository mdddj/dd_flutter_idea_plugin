import org.jetbrains.changelog.Changelog
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

val dartVersion: String = project.property("dartVersion") as String
val sinceBuildVersion: String = project.property("sinceBuildVersion") as String
val pluginVersion: String = project.property("pluginVersion") as String

val flutterDevVersion = "io.flutter:99.0.0"
val isPublishPluginBuild =
    gradle.startParameter.taskNames.any { taskName ->
        taskName == "publishPlugin" || taskName.endsWith(":publishPlugin")
    }
val idePluginDependencies =
    buildList {
        add("Dart:$dartVersion")
        if (!isPublishPluginBuild) {
            add(flutterDevVersion)
        }
    }

plugins {
    idea
    kotlin("jvm") version "2.4.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
    id("org.jetbrains.changelog") version "2.2.1"
    id("maven-publish")
    id("org.jetbrains.compose") version "1.8.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

group = "shop.itbug"
version = pluginVersion

java {
    sourceCompatibility = JavaVersion.toVersion(25)
    targetCompatibility = JavaVersion.toVersion(25)
}

repositories {
    mavenCentral()
    google()
    intellijPlatform {
        defaultRepositories()
        releases()
        marketplace()
        androidStudioInstallers()
        intellijDependencies()
    }
    //------------------------阿里云镜像-----------------------------
    maven("https://maven.aliyun.com/repository/google")
    maven("https://maven.aliyun.com/repository/public")
    maven("https://maven.aliyun.com/repository/jcenter")
    maven("https://maven.aliyun.com/repository/central")
    maven("https://maven.aliyun.com/repository/gradle-plugin")
    maven {
        url = uri("http://maven.aliyun.com/nexus/content/groups/public")
        isAllowInsecureProtocol = true
    }
    maven {
        url = uri("http://maven.aliyun.com/nexus/content/groups/public/")
        isAllowInsecureProtocol = true
    }
    maven {
        url = uri("http://maven.aliyun.com/nexus/content/repositories/releases/")
        isAllowInsecureProtocol = true
    }
    //------------------------阿里云镜像END-----------------------------
}


val bPlugins = mutableListOf(
    "org.jetbrains.plugins.terminal",
    "org.jetbrains.plugins.yaml",
    "org.intellij.plugins.markdown",
    "com.intellij.modules.json",
    "com.intellij.platform.images"
)

dependencies {
    implementation("org.smartboot.socket:aio-pro:latest.release")
    // 错误自动上报。SDK 内部把 gson 重打包成 io.sentry.vendor.gson，不会和平台冲突。
    implementation("io.sentry:sentry:8.61.1")
    testImplementation("junit:junit:latest.release")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:latest.release")
    intellijPlatform {
//        intellijIdeaCommunity("2026.1")
        intellijIdea("2026.2")
        idea
        bundledPlugins(bPlugins)
        plugins(*idePluginDependencies.toTypedArray())
        pluginVerifier()
        zipSigner()
        javaCompiler()
        bundledPlugin("com.intellij.mcpServer")
        bundledPlugin("com.intellij.java")
        bundledModule("intellij.libraries.ktor.client")
        bundledModule("intellij.libraries.ktor.client.cio")
        testBundledModules("intellij.libraries.ktor.client", "intellij.libraries.ktor.client.cio")
        testPlugins("Dart:$dartVersion")
        testFramework(TestFrameworkType.Platform)
        composeUI()
    }
    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

}


intellijPlatform {
    pluginVerification {
        ides {
            create(IntelliJPlatformType.IntellijIdea, "2026.2")
        }
    }
}


kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xmulti-dollar-interpolation")
        freeCompilerArgs.add("-Xwhen-guards")
        freeCompilerArgs.add("-Xnon-local-break-continue")
        freeCompilerArgs.add("-Xmulti-dollar-interpolation")
    }
}
val pushToken: String? = System.getenv("idea_push_token")
val myChangeLog = provider {
    changelog.renderItem(
        changelog.getOrNull(pluginVersion.removeSuffix(".")) ?: changelog.getUnreleased().withHeader(false)
            .withEmptySections(false), Changelog.OutputType.HTML
    )
}

val currentVersionChangelog = provider {
    changelog.renderItem(
        changelog.getOrNull(pluginVersion.removeSuffix(".")) ?: changelog.getUnreleased().withHeader(false)
            .withEmptySections(false), Changelog.OutputType.HTML
    )
}

val compileKotlin: KotlinCompile = tasks.getByName("compileKotlin") as KotlinCompile
compileKotlin.compilerOptions {
    freeCompilerArgs.set(listOf("-Xmulti-dollar-interpolation", "-Xwhen-guards"))
}

tasks {

    patchPluginXml {
        sinceBuild.set("262")
        untilBuild.set("262.*")
        changeNotes.set(myChangeLog)
        pluginDescription.set(file("插件介绍h.md").readText().trim())
    }

    signPlugin {
        certificateChain.set(System.getenv("CERTIFICATE_CHAIN"))
        privateKey.set(System.getenv("PRIVATE_KEY"))
        password.set(System.getenv("PRIVATE_KEY_PASSWORD"))
    }

    publishPlugin {
        token.set(pushToken)
//        channels.set(listOf("bata","stable"))
    }

    runIde {
        args = listOf("/Users/hlx/github/dd_flutter_idea_plugin/flutterdemo")
//        args=listOf("/Users/hlx/github/media-kit/video_player_media_kit/example")
        jvmArgumentProviders += CommandLineArgumentProvider {
            listOf(
                "-Didea.kotlin.plugin.use.k2=true",
                "-Didea.log.level=DEBUG",
                "-Didea.log.debug=true",
                "-Didea.log.verbose=true",
            )
        }
        systemProperty("idea.log.trace.categories", "shop.itbug.fluttercheckversionx")
    }

    compileKotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
            freeCompilerArgs.add("-opt-in=kotlin.RequiresOptIn")
        }
    }

    printProductsReleases {
        sinceBuild.set(sinceBuildVersion)
    }


    configurations.all {

    }

    buildSearchableOptions {
        enabled = false
    }
}

// buildSearchableOptions 被禁用后不会产出 build/tmp/buildSearchableOptions，
// 而 Gradle 9.9 会因为 prepareJarSearchableOptions 的输入目录不存在直接失败。
// 这里补一个声明了该输出的任务，让输入目录始终存在。
val searchableOptionsInputDir = tasks.register("searchableOptionsInputDir") {
    val dir = layout.buildDirectory.dir("tmp/buildSearchableOptions")
    outputs.dir(dir)
    doLast {
        dir.get().asFile.mkdirs()
    }
}

tasks.named("prepareJarSearchableOptions") {
    dependsOn(searchableOptionsInputDir)
}

val getChannel = tasks.publishPlugin.get().channels.get()

changelog {
    version = pluginVersion
    path = file("CHANGELOG.md").canonicalPath
    groups.empty()
}

idea {
    module {
        isDownloadJavadoc = true
        isDownloadSources = true
    }
}


idea {
    module {
        isDownloadSources = true
        isDownloadJavadoc = true
    }
}


// 代码生成插件的基本信息

val generateFlutterPluginInfo = tasks.register("generateFlutterPluginInfo") {
    group = "codegen"
    description = "Generates FlutterPluginInfo class with version info"

    // 定义输出目录和文件路径。
    // 注意：不要在这里删除旧文件——注册回调在配置阶段执行，
    // 任何不触发该任务的 Gradle 命令都会让源文件凭空消失。
    val outputDir = file("src/main/kotlin/codegen")
    val outputFile = File(outputDir, "FlutterXPluginInfo.kt")

    // 设置输出以支持增量构建
    outputs.file(outputFile)

    doLast {
        val q = "\"\"\"\n"
        outputDir.mkdirs()
        outputFile.writeText(
            """
            |package codegen
            |// 自动生成的插件信息类,不要修改这个文件,否则会导致插件功能失效
            |object FlutterXPluginInfo {
            |    const val VERSION: String = "${project.version}"
            |    const val NAME: String = "${project.name}"
            |    const val CHANGELOG: String = $q${currentVersionChangelog.get()}$q
            |}
            |""".trimMargin().trimIndent()
        )
    }
}

// 让 Kotlin 编译任务依赖生成任务
tasks.compileKotlin {
    dependsOn(generateFlutterPluginInfo)
}
tasks.buildPlugin {
    dependsOn(generateFlutterPluginInfo)
}
tasks.publishPlugin {
    dependsOn(generateFlutterPluginInfo)
}
tasks.runIde {
    dependsOn(generateFlutterPluginInfo)
}
tasks.prepareKotlinBuildScriptModel {
    dependsOn(generateFlutterPluginInfo)
}
// 清理生成的文件（可选）
tasks.clean {
    delete("src/main/kotlin/codegen/FlutterPluginInfo.kt")
}

tasks.test {
    dependencies {
        intellijPlatform {
            bundledPlugins("org.jetbrains.plugins.yaml")
        }
    }
}
