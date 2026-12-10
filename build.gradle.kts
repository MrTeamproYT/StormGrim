/**
 *          StormGrim Build Configuration
 *          Merged GroundedGrim-based build + selected fixes from Grim forks
 *
 * Build Flags:
 * -PshadePE=true   - Enables 'lite' mode
 * -Prelocate=false - Adds 'no_relocate' modifier
 * -Prelease=true   - Removes commit/modifiers for release build
 *
 * Logic in: buildSrc/versioning/BuildConfig.kt & VersionUtil.kt
 */

import versioning.BuildConfig
import versioning.VersionUtil

BuildConfig.init(project)

val versionProps = java.util.Properties().also {
    val f = rootProject.file("version.properties")
    if (f.exists()) f.inputStream().use(it::load)
}
val baseVersion = (versionProps.getProperty("baseVersion") ?: "2.3.75").trim()
val bfCount = (versionProps.getProperty("bfCount") ?: "0").trim().toIntOrNull() ?: 0
val computedBaseVersion = if (bfCount > 0) "${baseVersion}-BF${bfCount}" else baseVersion
group = "ac.grim.grimac"
version = VersionUtil.computeVersion(project, computedBaseVersion)
description = "StormGrim - merged GroundedGrim-based anticheat for Paper 1.8-26.3, powered by PacketEvents 2.0."

ext["timestamp"] = System.currentTimeMillis().toString()
ext["git_branch"] = VersionUtil.getGitBranch(project, true)
ext["git_commit"] = VersionUtil.getGitCommitHash(project, true)
ext["git_org"] = System.getenv("GRIM_GIT_ORG") ?: VersionUtil.getGitUser(project)
ext["git_repo"] = System.getenv("GRIM_GIT_REPO") ?: "StormGrim"
ext["baseVersion"] = baseVersion
ext["stormgrimVersion"] = computedBaseVersion

println("Build configuration:")
println("    shadePE            = ${BuildConfig.shadePE}")
println("    relocate           = ${BuildConfig.relocate}")
println("    mavenLocalOverride = ${BuildConfig.mavenLocalOverride}")
println("    release            = ${BuildConfig.release}")
println("    version            = $version")

tasks.register("printVersion") {
    group = "versioning"
    description = "Prints the computed project version"
    inputs.property("version", version.toString())
    doLast {
        println("VERSION=${inputs.properties["version"]}")
    }
}

// ---------- Java Compile Optimization ----------
subprojects {
    tasks.withType<JavaCompile>().configureEach {
        options.isFork = true
        options.isIncremental = true
    }
}
