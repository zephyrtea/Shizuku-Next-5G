buildscript {
    dependencies {
        // AGP 9 内置 Kotlin：显式升级 KGP 运行时版本（miuix 需要 Kotlin 2.4 metadata）
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.android.application") version "9.1.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}