import com.android.build.api.artifact.SingleArtifact
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.mybandlock"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.mybandlock"
        minSdk = 30
        targetSdk = 37
        versionCode = 5
        versionName = "1.1.3"
        testInstrumentationRunner = "app.mybandlock.DeviceChecks"
    }
    buildFeatures { compose = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// No profile installation broadcasts or exported library receiver.
configurations.configureEach {
    exclude(group = "androidx.profileinstaller", module = "profileinstaller")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("junit:junit:4.13.2")
}

// Check the result of manifest merging, including permissions requested by libraries.
androidComponents.onVariants { variant ->
    val manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
    val suffix = variant.name.replaceFirstChar { it.uppercase() }
    val audit = tasks.register("verify${suffix}Permissions") {
        inputs.file(manifest)
        doLast {
            val allowed = setOf(
                "ACCESS_FINE_LOCATION",
                "ACCESS_COARSE_LOCATION",
                "ACCESS_BACKGROUND_LOCATION",
                "ACCESS_WIFI_STATE",
                "CHANGE_WIFI_STATE",
                "ACCESS_NETWORK_STATE",
                "FOREGROUND_SERVICE",
                "FOREGROUND_SERVICE_LOCATION",
                "POST_NOTIFICATIONS",
                "RECEIVE_BOOT_COMPLETED"
            ).map { "android.permission.$it" }.toSet()
            val root = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }.newDocumentBuilder().parse(manifest.get().asFile).documentElement
            val nodes = root.getElementsByTagName("*")
            val actual = (0 until nodes.length).map { nodes.item(it) }
                .filter { it.nodeName.startsWith("uses-permission") }
                .map { it.attributes.getNamedItemNS("http://schemas.android.com/apk/res/android", "name").nodeValue }
                .toSet()
            check(actual == allowed) { "Unexpected permissions: ${actual - allowed}. Missing: ${allowed - actual}" }
        }
    }
    tasks.matching { it.name == "assemble$suffix" || it.name == "bundle$suffix" }
        .configureEach { dependsOn(audit) }
}
