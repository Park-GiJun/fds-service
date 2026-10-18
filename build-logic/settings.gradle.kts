// 루트와 같은 version catalog 를 읽는다. 버전은 gradle/libs.versions.toml 한 곳에서만 관리한다.
dependencyResolutionManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
