import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

// precompiled script plugin 안에서는 타입 안전한 `libs` 접근자를 쓸 수 없어서 이름으로 찾는다.
internal val Project.fdsCatalog: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun Project.catalogVersion(alias: String): String =
    fdsCatalog.findVersion(alias).orElseThrow { IllegalStateException("catalog 에 버전 '$alias' 가 없다") }.requiredVersion

internal fun Project.catalogLibrary(alias: String): Provider<MinimalExternalModuleDependency> =
    fdsCatalog.findLibrary(alias).orElseThrow { IllegalStateException("catalog 에 라이브러리 '$alias' 가 없다") }
