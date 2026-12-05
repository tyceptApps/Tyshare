plugins{id("com.android.application");id("org.jetbrains.kotlin.android");id("org.jetbrains.kotlin.plugin.compose")}
android{
 namespace="com.tyshare.friend";compileSdk=35
 defaultConfig{applicationId="com.tyshare.friend";minSdk=24;targetSdk=35;versionCode=1;versionName="1.0"}
 compileOptions{sourceCompatibility=JavaVersion.VERSION_17;targetCompatibility=JavaVersion.VERSION_17}
  lint{checkReleaseBuilds=false;disable+="InvalidFragmentVersionForActivityResult"}
 // Compose is dramatically slower in a debug build (no R8, no optimisation), so ship a real release build.
 // It is signed with the debug key so it installs directly, no keystore needed.
 buildTypes{
  release{
   isMinifyEnabled=true
   isShrinkResources=true
   proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro")
   signingConfig=signingConfigs.getByName("debug")
  }
 }
}
kotlin{compilerOptions{jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)}}
dependencies{
 implementation(platform("androidx.compose:compose-bom:2024.09.03"))
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-core")
 implementation("androidx.compose.animation:animation")
 implementation("androidx.activity:activity-compose:1.9.2")
 implementation("androidx.core:core-ktx:1.13.1")
 implementation("com.google.android.gms:play-services-nearby:19.3.0")
 implementation("androidx.profileinstaller:profileinstaller:1.4.1")
}
