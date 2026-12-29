import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

fun versionCodeFrom(versionName: String): Int {
    val match = Regex(
        """^(\d+)\.(\d+)\.(\d+)(?:-(alpha|beta|rc)(?:\.(\d+))?)?$""",
    ).matchEntire(versionName) ?: error(
        "versionName must use major.minor.patch with an optional alpha, beta, or rc suffix: $versionName",
    )

    val (majorText, minorText, patchText, qualifier, sequenceText) = match.destructured
    val major = majorText.toInt()
    val minor = minorText.toInt()
    val patch = patchText.toInt()
    val sequence = sequenceText.ifEmpty { "0" }.toInt()

    require(major in 0..2099) { "versionName major version must be between 0 and 2099" }
    require(minor in 0..99) { "versionName minor version must be between 0 and 99" }
    require(patch in 0..99) { "versionName patch version must be between 0 and 99" }
    require(sequence in 0..29) { "versionName prerelease sequence must be between 0 and 29" }

    val qualifierCode = when (qualifier) {
        "alpha" -> sequence
        "beta" -> 30 + sequence
        "rc" -> 60 + sequence
        else -> 99
    }
    val versionCode = major * 1_000_000 + minor * 10_000 + patch * 100 + qualifierCode
    require(versionCode > 0) { "versionName must produce a positive versionCode" }
    return versionCode
}

@CacheableTask
abstract class GenerateBangumiOAuthCredentials : DefaultTask() {
    @get:Input
    abstract val appId: Property<String>

    @get:Input
    abstract val appSecret: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val id = appId.get()
        val secret = appSecret.get()
        val mask = MessageDigest.getInstance("SHA-256")
            .digest("pocket300-bangumi-oauth:$id:$secret".toByteArray(Charsets.UTF_8))
        fun encode(value: String) = value.toByteArray(Charsets.UTF_8)
            .mapIndexed { index, byte -> (byte.toInt() xor mask[index % mask.size].toInt()).toByte() }
            .joinToString()
        val file = outputDirectory.file("com/yamibo/pocket300/api/BangumiOAuthCredentials.kt").get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.yamibo.pocket300.api

            internal object BangumiOAuthCredentials {
                const val REDIRECT_URI = "pocket300://bangumi-auth"

                private val mask = byteArrayOf(${mask.joinToString()})
                private val id = byteArrayOf(${encode(id)})
                private val secret = byteArrayOf(${encode(secret)})

                val isConfigured: Boolean = ${id.isNotEmpty() && secret.isNotEmpty()}

                fun clientId(): String = decodeBangumiOAuthCredential(id, mask)
                fun clientSecret(): String = decodeBangumiOAuthCredential(secret, mask)
            }
            """.trimIndent() + "\n",
        )
    }
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use(::load)
    }
}

fun signingSetting(envName: String, propertyName: String): String? =
    providers.environmentVariable(envName).orNull?.takeIf(String::isNotBlank)
        ?: localProperties.getProperty(propertyName)?.trim()?.takeIf(String::isNotBlank)

val releaseKeystorePath = signingSetting("RELEASE_KEYSTORE_PATH", "release.keystorePath")
val releaseStorePassword = signingSetting("RELEASE_STORE_PASSWORD", "release.storePassword")
val releaseKeyAlias = signingSetting("RELEASE_KEY_ALIAS", "release.keyAlias")
val releaseKeyPassword = signingSetting("RELEASE_KEY_PASSWORD", "release.keyPassword")
val hasReleaseSigning = releaseKeystorePath != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null
val appVersionName = providers.gradleProperty("versionName").orNull ?: "1.7.1"
val appVersionCode = providers.gradleProperty("versionCode").orNull?.toInt()
    ?: versionCodeFrom(appVersionName)

fun bangumiSetting(envName: String, propertyName: String, default: String) =
    providers.environmentVariable(envName).filter(String::isNotBlank)
        .orElse(localProperties.getProperty(propertyName)?.trim()?.takeIf(String::isNotBlank) ?: default)

val bangumiAppId = bangumiSetting("BANGUMI_APP_ID", "bangumi.appId", "bgm77946b0e9af1c3c11")
val bangumiAppSecret = bangumiSetting("BANGUMI_APP_SECRET", "bangumi.appSecret", "")

androidComponents {
    onVariants { variant ->
        val taskName = "generate${variant.name.replaceFirstChar(Char::uppercase)}BangumiOAuthCredentials"
        val taskProvider = tasks.register<GenerateBangumiOAuthCredentials>(taskName) {
            appId.set(bangumiAppId)
            appSecret.set(bangumiAppSecret)
        }
        variant.sources.kotlin?.addGeneratedSourceDirectory(
            taskProvider,
            GenerateBangumiOAuthCredentials::outputDirectory,
        )
    }
}

android {

    namespace = "com.yamibo.pocket300"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.yamibo.pocket300"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    lint {
        checkReleaseBuilds = false
        checkDependencies = false
        xmlReport = false
        sarifReport = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.coil.compose)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
}
