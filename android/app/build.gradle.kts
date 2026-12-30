plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

android {
  namespace = "dev.newandroidpass"
  compileSdk = 37
  compileSdkMinor = 2

  defaultConfig {
    // Cannot be changed any more once the app has been published
    applicationId = "sci.bigal.passrc"
    minSdk = 26
    targetSdk = 37
    versionCode = 1
    versionName = "0.1.0"
  }

  buildTypes {
    val rules = arrayOf<Any>(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    debug {
      applicationIdSuffix = ".debug"
      // Without this, generateDebugGlobalSynthetics fails on Windows because it tries to delete a
      // file that it still has open. It also means that the rules are tested all the time.
      isMinifyEnabled = true
      proguardFiles(*rules)
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(*rules)
    }
  }

  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures { compose = true }

  packaging {
    resources.excludes +=
      setOf("META-INF/**", "**/*.version", "**/*.kotlin_module", "**/plugin.properties", "OSGI-INF/**", "about.html")
  }

  testOptions {
    unitTests.isIncludeAndroidResources = true
    unitTests.all { it.maxParallelForks = 3 }
  }
}

dependencies {
  coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
  implementation(project(":core"))
  implementation("org.bouncycastle:bcprov-jdk18on:1.87")
  implementation(platform("androidx.compose:compose-bom:2026.12.00"))
  implementation("androidx.compose.foundation:foundation")
  implementation("androidx.compose.ui:ui")
  implementation("androidx.activity:activity-compose:1.13.1")
  implementation("androidx.core:core-ktx:1.20.0")
  implementation("androidx.fragment:fragment-ktx:1.9.2")
  implementation("androidx.biometric:biometric:1.4.0")
  implementation("androidx.autofill:autofill:1.3.0")

  testImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.robolectric:robolectric:4.18.1")
  testImplementation("androidx.compose.ui:ui-test-junit4")
  testImplementation("androidx.test.espresso:espresso-core:3.7.0")
  debugImplementation("androidx.compose.ui:ui-test-manifest")
}
