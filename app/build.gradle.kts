import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.galpedia.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.galpedia.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui:1.7.6")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
}
val copyRootSources = tasks.register<Copy>("copyRootSources") {
    from(rootProject.projectDir) {
        include(
            "GalpediaFoldersScreen.kt",
            "GalpediaFoldersModelsAndEngine.kt",
            "GalpediaViewerScreen.kt",
            "GalpediaViewerEngine.kt"
        )
    }
    into(layout.buildDirectory.dir("generated/rootsrc"))
}

android.sourceSets.getByName("main").java.srcDir(layout.buildDirectory.dir("generated/rootsrc"))

tasks.withType<KotlinCompile>().configureEach {
    dependsOn(copyRootSources)
    exclude("**/folders/FoldersActivity.kt", "**/viewer/ViewerActivity.kt")
}
