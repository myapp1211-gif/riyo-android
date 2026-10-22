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
        versionCode = 101
        versionName = "0.57.2"
        // On-device storage tests start a bare Application, never the app's own storage (see StorageTestRunner).
        testInstrumentationRunner = "com.riyo.app.StorageTestRunner"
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
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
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

// Cloud-readiness G2: libraries that would give Riyo a network client or a cloud SDK. Matched against every resolved
// module (group, or "group:name" where given). Adding networking needs a contract first; then this list changes with it.
val networkLibraries = listOf(
    "com.squareup.okhttp", "com.squareup.okhttp3",                          // OkHttp
    "com.squareup.retrofit", "com.squareup.retrofit2",                      // Retrofit
    "io.ktor",                                                              // Ktor
    "com.google.firebase",                                                  // Firebase
    "io.github.jan-tennert.supabase", "io.supabase",                        // Supabase
    "com.amazonaws", "software.amazon.awssdk", "aws.sdk.kotlin", "com.amplifyframework", // AWS
    "io.grpc",                                                              // gRPC
    "org.chromium.net", "com.google.net.cronet", "com.google.android.gms:play-services-cronet", // Cronet
    "com.android.volley", "org.apache.httpcomponents",                      // other HTTP clients
)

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

        // Cloud-readiness G2 (docs/CLOUD_READINESS_ASSESSMENT_2026-10-06.md): cloud is a future capability, not a current
        // dependency. Walks the variant's *resolved* runtime classpath, so a network library pulled in transitively by
        // another library fails the build too. Limits: networking built into Android (java.net, HttpURLConnection) needs
        // no library and is blocked by the INTERNET guard above; code a library bundles inside its own jar without
        // declaring the dependency can't be seen here (the INTERNET guard is the backstop for that as well).
        val banned = networkLibraries
        val runtime = variant.runtimeConfiguration.incoming.resolutionResult.rootComponent
        val netGuard = tasks.register("verifyNoNetworkLibraries${variant.name.replaceFirstChar { it.uppercase() }}") {
            inputs.property("banned", banned)
            doLast {
                fun isBanned(module: String) = banned.any { b ->
                    if (':' in b) module == b || module.startsWith("$b:") else module.substringBefore(':').let { g -> g == b || g.startsWith("$b.") }
                }
                val seen = HashSet<String>()
                val found = sortedSetOf<String>()
                fun walk(c: org.gradle.api.artifacts.result.ResolvedComponentResult) {
                    c.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>().forEach { d ->
                        val mv = d.selected.moduleVersion ?: return@forEach
                        val id = "${mv.group}:${mv.name}"
                        if (seen.add(id)) { if (isBanned(id)) found += id; walk(d.selected) }
                    }
                }
                walk(runtime.get())
                // Never vacuous: the walk must have seen the app's real dependencies.
                if ("androidx.room:room-runtime" !in seen) throw GradleException("Network-library guard saw no dependencies for '${variant.name}'.")
                if (found.isNotEmpty()) throw GradleException(
                    "Network libraries on the '${variant.name}' runtime classpath (direct or transitive): ${found.joinToString()}. " +
                        "Riyo must stay offline until a contract approves networking.")
            }
        }
        tasks.matching { it.name == "assemble${variant.name.replaceFirstChar { c -> c.uppercase() }}" }
            .configureEach { dependsOn(netGuard) }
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
    // Gate C (owner approved 2026-10-06): Riyo birthday cards. ZXing core only (pure Java, Apache-2.0, offline):
    // draws and reads the card's code from an image on the phone. No camera, no network.
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    // On-device test of the real SQLCipher conversion (EncryptedConversionDeviceTest); run on an emulator.
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.room:room-testing:$room")
    // Test-only: JVM Room migration tests. Not packaged into the app.
    testImplementation("androidx.room:room-testing:$room")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    // Phase 3D: Compose UI tests and screenshots under Robolectric (test-only; nothing added to the app's runtime).
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Robolectric's native SQLite (real SQLite, honours open flags) crashes the JVM on Windows when it shares a JVM with the
// legacy-mode suite. The one class that needs it (SqliteAttachFlagsTest: the encryption-conversion root cause) runs in
// its own JVM, automatically after the main unit tests.
afterEvaluate {
    val unit = tasks.named<Test>("testDebugUnitTest")
    val nativeSqlite = "com.riyo.app.data.SqliteAttachFlagsTest"
    unit.configure { filter.excludeTestsMatching(nativeSqlite); filter.isFailOnNoMatchingTests = false }
    val native = tasks.register<Test>("testDebugNativeSqlite") {
        description = "Runs the native-SQLite unit tests in their own JVM."
        group = "verification"
        val u = unit.get()
        testClassesDirs = u.testClassesDirs
        classpath = u.classpath
        systemProperties(u.systemProperties)
        jvmArgs(u.jvmArgs ?: emptyList<String>())
        filter.includeTestsMatching(nativeSqlite)
        reports.junitXml.outputLocation.set(layout.buildDirectory.dir("test-results/testDebugNativeSqlite"))
        reports.html.outputLocation.set(layout.buildDirectory.dir("reports/tests/testDebugNativeSqlite"))
    }
    unit.configure { finalizedBy(native) }
}
