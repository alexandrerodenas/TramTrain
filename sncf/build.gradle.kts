import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api(libs.coroutines.core)
    api(libs.okhttp)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
}

// Vérification sur les vrais flux SNCF : ./gradlew :sncf:smoke
tasks.register<JavaExec>("smoke") {
    group = "verification"
    description = "Télécharge les vrais flux et affiche les prochains départs."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("fr.tramtrain.sncf.SmokeKt")
}
