import java.util.Properties
plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

val sdkDir: String = run {
    val lp = rootProject.file("local.properties")
    val fromProps = if (lp.exists()) {
        Properties().apply { lp.inputStream().use { s -> load(s) } }.getProperty("sdk.dir")
    } else null
    fromProps ?: System.getenv("ANDROID_HOME") ?: (System.getenv("LOCALAPPDATA") + "\\Android\\Sdk")
}

dependencies {
    compileOnly(files("$sdkDir/platforms/android-35/android.jar"))
}

