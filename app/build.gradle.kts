plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.riyo.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.riyo.app"
        minSdk = 26          // needed for onNotificationRemoved(reason) and ApplicationInfo.category
        targetSdk = 35
        versionCode = 35
        versionName = "0.27.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { compose = true }

    // Room migration tests run on the JVM (Robolectric) and read the exported schemas as assets.
    // The schema JSON is table/column definitions only, no user data.
    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Opt-in real-device migration check: ./gradlew :app:testDebugUnitTest -PriyoRealDb=<path to a pulled riyo.db>
        unitTests.all { it.systemProperty("riyo.realDb", (project.findProperty("riyoRealDb") as String?).orEmpty()); it.systemProperty("riyo.screens", (project.findProperty("riyoScreens") as String?).orEmpty()) }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Room writes the schema JSON during KSP; the migration tests read it as a debug asset, so assets
// must be merged after KSP has run (otherwise a brand-new schema version is missing on first build).
tasks.matching { it.name == "mergeDebugAssets" }.configureEach { dependsOn("kspDebugKotlin") }

// Privacy guard: Riyo must never be able to reach the network. Libraries can add permissions
// through manifest merging, so check the *merged* manifest and fail the build if INTERNET appears.
androidComponents {
    onVariants { variant ->
        val manifest = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        val guard = tasks.register("verifyNoInternet${variant.name.replaceFirstChar { it.uppercase() }}") {
            inputs.file(manifest)
            doLast {
                // Match real <uses-permission> elements only; comments mentioning INTERNET are fine.
                val xml = manifest.get().asFile.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
                if (Regex("""<uses-permission[^>]*android\.permission\.INTERNET""").containsMatchIn(xml)) {
                    throw GradleException("The merged manifest for '${variant.name}' requests android.permission.INTERNET. Riyo must stay offline.")
                }
            }
        }
        tasks.matching { it.name == "assemble${variant.name.replaceFirstChar { c -> c.uppercase() }}" }
            .configureEach { dependsOn(guard) }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // Phase 3D: no Material icon pack; Riyo draws its own icon family (ui/design/RiyoIcons.kt).
    implementation("androidx.compose.foundation:foundation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // Health Connect: on-device sleep, steps and exercise, only with the user's permission (no network).
    implementation("androidx.health.connect:connect-client:1.1.0-alpha12")
    // Optional at-rest encryption of Riyo's database (Privacy Center, off by default). Local only.
    implementation("net.zetetic:sqlcipher-android:4.6.1@aar")
    implementation("androidx.sqlite:sqlite:2.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    // Test-only: JVM Room migration tests. Not packaged into the app.
    testImplementation("androidx.room:room-testing:$room")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    // Phase 3D: Compose UI tests and screenshots under Robolectric (test-only; nothing added to the app's runtime).
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
