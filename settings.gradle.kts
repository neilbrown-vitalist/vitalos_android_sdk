import java.io.File

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

fun loadDotEnv(rootDir: File): Map<String, String> {
    val f = rootDir.resolve(".env")
    if (!f.exists()) return emptyMap()
    val result = mutableMapOf<String, String>()
    f.readLines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
        val eq = trimmed.indexOf('=')
        if (eq <= 0) return@forEach
        val key = trimmed.substring(0, eq).trim()
        if (key.isEmpty()) return@forEach
        var value = trimmed.substring(eq + 1).trim()
        if (value.length >= 2) {
            val first = value.first()
            val last = value.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                value = value.substring(1, value.length - 1)
            }
        }
        result[key] = value
    }
    return result
}

private val vitalosDotEnv = loadDotEnv(settings.rootDir)

fun resolveVitalosSetting(key: String): String? {
    val fromGradle = providers.gradleProperty(key).let { p ->
        if (p.isPresent) p.get().trim().takeIf { it.isNotEmpty() } else null
    }
    if (fromGradle != null) return fromGradle
    val fromEnv = System.getenv(key)?.trim()?.takeIf { it.isNotEmpty() }
    if (fromEnv != null) return fromEnv
    return vitalosDotEnv[key]?.trim()?.takeIf { it.isNotEmpty() }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        mavenLocal()
        val mavenUrlResolved = resolveVitalosSetting("VITALOS_MAVEN_REPOSITORY_URL").orEmpty()
        if (mavenUrlResolved.isNotBlank()) {
            maven {
                name = "vitalosSdk"
                url = uri(mavenUrlResolved)
                val user = resolveVitalosSetting("VITALOS_MAVEN_REPOSITORY_USERNAME")
                val pass = resolveVitalosSetting("VITALOS_MAVEN_REPOSITORY_PASSWORD")
                if (!user.isNullOrBlank() && !pass.isNullOrBlank()) {
                    credentials {
                        username = user
                        password = pass
                    }
                }
            }
        }
    }
}

rootProject.name = "vitalos_android_sdk"
