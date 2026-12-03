pluginManagement {
    repositories {
        // --- 本地 Maven 仓库优先（用于预置在 GFW 下无法下载的构件）---
        mavenLocal()
        // --- 国内镜像优先：本机直连 repo.maven.apache.org 下载大构件会 Connection reset ---
        maven {
            name = "AliyunPublic"
            url = uri("https://maven.aliyun.com/repository/public")
        }
        maven {
            name = "AliyunGradlePlugin"
            url = uri("https://maven.aliyun.com/repository/gradle-plugin")
        }
        // --- 上游仓库保留作为兜底 ---
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // --- 本地 Maven 仓库优先（用于预置在 GFW 下无法下载的构件）---
        mavenLocal()
        // --- 国内镜像优先 ---
        maven {
            name = "AliyunPublic"
            url = uri("https://maven.aliyun.com/repository/public")
        }
        maven {
            name = "AliyunGoogle"
            url = uri("https://maven.aliyun.com/repository/google")
        }
        // --- 上游仓库保留作为兜底 ---
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "shiguangschedule"

include(":androidApp")
include(":shared")
include(":desktopApp")