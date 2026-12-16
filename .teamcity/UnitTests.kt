import jetbrains.buildServer.configs.kotlin.*
import jetbrains.buildServer.configs.kotlin.buildSteps.script

fun unitTests(pkg: Package, triggered: Boolean = true): BuildType = BuildType {
    id("${pkg.id}_UnitTests")
    name = "${pkg.title}: Unit Tests"
    description = "Run the unit tests of ${pkg.distribution}."

    artifactRules = """
        ${pkg.dir}/coverage.xml
        ${pkg.dir}/report.xml
    """.trimIndent()

    windowsCheckout()
    reportToGitHub()

    params {
        param("env.QT_QPA_PLATFORM", "offscreen")
        param("env.MPLBACKEND", "Agg")
        // Without this, coverage makes the dfastmi suite more than 10x slower.
        param("env.COVERAGE_CORE", "sysmon")
    }

    uvSteps(syncArgs = "--all-packages") {
        script {
            name = "Unit tests and coverage"
            workingDir = pkg.dir
            scriptContent = """"%uv.exe%" run --no-sync pytest -m "not binaries" --junitxml=report.xml --cov --cov-report=xml:coverage.xml"""
        }
    }

    failureConditions {
        executionTimeoutMin = 30
    }

    if (triggered) triggerFor(pkg, "+:*")
}
