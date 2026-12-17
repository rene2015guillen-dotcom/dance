pluginManagement {
    repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2"); maven("https://repo1.maven.org/maven2") }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "org.jetbrains.kotlin.android") {
                useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:${requested.version}")
            }
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2"); maven("https://repo1.maven.org/maven2") }
}
rootProject.name = "DanceBooth"
include(":app")
