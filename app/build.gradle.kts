import java.util.Properties
plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")
val local = Properties()
rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { local.load(it) }
val key = local.getProperty("LUMINA_API_KEY", "").trim()
require(key.matches(Regex("[a-zA-Z0-9_-]*")))
android {
    namespace = "br.com.luminaread"
    compileSdk = 36
    defaultConfig {
        applicationId = "br.com.luminaread"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "0.6"
        buildConfigField("String", "API_KEY", "\"$key\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    coreLibraryDesugaring(libs.desugaring)
    implementation(libs.jsoup)
    implementation(platform(libs.compose.bom))
    implementation(libs.activity)
    implementation(libs.material)
    implementation(libs.lifecycle)
    implementation(libs.room)
    ksp(libs.compiler)
    implementation(libs.work)
    implementation(libs.coil)
    implementation(libs.images)
    implementation(libs.http)
    implementation(platform(libs.firebase.bom))
    implementation(libs.auth)
    implementation(libs.firestore)
    implementation(libs.credentials)
    implementation(libs.play)
    implementation(libs.googleid)
    implementation(libs.tasks)
    implementation(libs.coroutines)
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}






