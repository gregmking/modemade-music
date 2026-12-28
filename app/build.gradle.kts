import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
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
    testImplementation(libs.junit)
}
