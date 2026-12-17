pluginManagement {
    repositories {
        file("local.maven.url").takeIf { it.isFile }?.let { mirror ->
            maven { url = uri(mirror.readText().trim()) }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
        maven {
            url = uri("https://artifact.bytedance.com/repository/Volcengine")
            name = ""
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        file("local.maven.url").takeIf { it.isFile }?.let { mirror ->
            maven { url = uri(mirror.readText().trim()) }
        }
        google()
        mavenCentral()
        maven {
            url = uri("https://artifact.bytedance.com/repository/Volcengine")
            name = ""
        }
    }
}

rootProject.name = "Smartype"

include(":app")
