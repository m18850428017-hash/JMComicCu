plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.androidx.annotation)
            api(project(":platform"))
            api(compose.runtime)
            api(compose.foundation)
            api(compose.material3)
            api(compose.ui)
            api(libs.miuix.ui)
            api(libs.miuix.icons.symbol)
            api(libs.miuix.nav)
            api(libs.androidx.navigationevent.compose)
            implementation(libs.miuix.preference)
            implementation(libs.miuix.blur)
            implementation(libs.miuix.material)
            implementation(libs.miuix.glass)
            implementation(libs.materialkolor.utilities)
            implementation(libs.kyant.backdrop)
            implementation(libs.kyant.shapes)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
