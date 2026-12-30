plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

android {
    namespace = "com.kitsumed.shizucallrecorder.api"
    compileSdk {
        version = release(37)
    }
    publishing {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
    defaultConfig {
        minSdk = 30
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Following the docs: https://docs.jitpack.io/android/
afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.github.kitsumed"
                artifactId = "shizucallrecorder-api"
                version = "1.0.0"

                pom {
                    name.set("ShizuCallRecorder API")
                    description.set("Android library for integrating third-party dialers and automation tools with ShizuCallRecorder.")
                    url.set("https://github.com/kitsumed/ShizuCallRecorder-api")
                    licenses {
                        license {
                            name.set("The Apache License, Version 2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        }
                    }
                    scm {
                        connection.set("scm:git:git://github.com/kitsumed/ShizuCallRecorder-api.git")
                        developerConnection.set("scm:git:ssh://github.com/kitsumed/ShizuCallRecorder-api.git")
                        url.set("https://github.com/kitsumed/ShizuCallRecorder-api")
                    }
                }
            }
        }
    }
}

androidComponents {
    beforeVariants { variantBuilder ->
        variantBuilder.enableAndroidTest = false
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.withType<Javadoc>().configureEach {
    (options as? StandardJavadocDocletOptions)?.apply {
        addBooleanOption("notimestamp", true)
        locale = "en_US"
    }
}