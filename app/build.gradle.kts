import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

val baseApplicationId = "com.gregmking.modemade.music"

android {
    namespace = baseApplicationId
    // Android 17 QPR2 (37.2): matches Refrain's verified Compose baseline.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = baseApplicationId
        minSdk = 33
        targetSdk = 37
        versionName = "0.1.0-dev"
        versionCode = 100
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "skin"
    productFlavors {
        create("material") {
            dimension = "skin"
        }
        create("nothing") {
            dimension = "skin"
        }
    }

    buildTypes {
        debug {
            isPseudoLocalesEnabled = true
        }
        release {
            // Unsigned until release-specific signing is approved.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Optional real emulator smoke, separate from the unsigned build gate.
        managedDevices.localDevices {
            create("modemadeSmokeApi34") {
                device = "Pixel 6"
                apiLevel = 34
                systemImageSource = "aosp-atd"
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        error += listOf("MissingTranslation", "ExtraTranslation")
    }
}

androidComponents {
    // Both release flavors keep the same ID; debug builds install side by side.
    onVariants(selector().withBuildType("debug")) { variant ->
        val skin = variant.productFlavors.single { it.first == "skin" }.second
        variant.applicationId.set("$baseApplicationId.$skin.debug")
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.61 embeds a metadata reader predating Kotlin 2.5 (pinned Refrain workaround).
    ksp(libs.kotlin.metadata.jvm)
    annotationProcessor(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.coil.compose)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.extractor)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.inspector)
    implementation(libs.reorderable)
    implementation(libs.material.color.utilities)
    // Only the chosen skin and its resources are linked into each app variant.
    implementation("com.gregmking.modemade:design-api")
    add("materialImplementation", "com.gregmking.modemade:design-material")
    add("nothingImplementation", "com.gregmking.modemade:design-nothing")
    // Only intentional Material-specific screen compositions may directly use M3.
    add("materialImplementation", libs.androidx.compose.material3)
    add("materialImplementation", libs.androidx.compose.material3.adaptive)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.media3.test.utils)
    testImplementation(libs.androidx.media3.test.utils.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
}

// Inspect the actually resolved runtime graph, not just the declared dependency list.
tasks.register("checkSkinIsolation") {
    notCompatibleWithConfigurationCache("Inspect resolved runtime dependency graph")
    doLast {
        for (skin in listOf("material", "nothing")) {
            for (buildType in listOf("Debug", "Release")) {
                val name = "${skin}${buildType}RuntimeClasspath"
                val ids = configurations.getByName(name).incoming.resolutionResult.allComponents.map { it.id }
                val projects = ids.filterIsInstance<org.gradle.api.artifacts.component.ProjectComponentIdentifier>()
                    .map { it.projectPath.substringAfterLast(':') }.toSet()
                val absent = if (skin == "material") "nothing" else "material"
                check("design-api" in projects && "design-$skin" in projects && "design-$absent" !in projects) {
                    "$name must contain only its selected Modemade renderer and neutral API: $projects"
                }
                if (skin == "nothing") {
                    check(ids.filterIsInstance<org.gradle.api.artifacts.component.ModuleComponentIdentifier>()
                        .none { it.group.startsWith("androidx.compose.material3") }) {
                        "$name unexpectedly resolves Compose Material3"
                    }
                }
                println("$name: design-api + design-$skin (opposite renderer absent)")
            }
        }
    }
}
