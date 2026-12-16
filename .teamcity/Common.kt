import jetbrains.buildServer.configs.kotlin.*
import jetbrains.buildServer.configs.kotlin.buildFeatures.commitStatusPublisher
import jetbrains.buildServer.configs.kotlin.buildFeatures.swabra
import jetbrains.buildServer.configs.kotlin.buildSteps.script
import jetbrains.buildServer.configs.kotlin.triggers.vcs

val isProduction: Boolean
    get() = DslContext.getParameter("environment", "test") == "production"

/** Checkout of the mono-repo on a Windows agent. */
fun BuildType.windowsCheckout() {
    buildNumberPattern = "%build.revisions.short%"
    vcs {
        root(DslContext.settingsRoot)
        cleanCheckout = true
    }
    requirements {
        contains("teamcity.agent.jvm.os.name", "Windows")
    }
}

fun BuildType.reportToGitHub() {
    features {
        swabra {
            forceCleanCheckout = true
        }
        commitStatusPublisher {
            vcsRootExtId = "${DslContext.settingsRoot.id}"
            publisher = github {
                githubUrl = "https://api.github.com"
                authType = personalToken {
                    token = "%github_deltares-service-account_access_token%"
                }
            }
        }
    }
}

fun BuildType.triggerFor(pkg: Package, branches: String) {
    if (isProduction) {
        triggers {
            vcs {
                branchFilter = branches
                triggerRules = pkg.triggerRules
            }
        }
    }
}

/**
 * Runs [work] inside the locked uv environment of the workspace.
 *
 * uv, the Python it downloads and all caches live in one temporary directory that is removed afterwards, so nothing
 * is installed on the agent. [syncArgs] selects what `uv sync` installs.
 */
fun BuildType.uvSteps(syncArgs: String, work: BuildSteps.() -> Unit) {
    params {
        param("ci.dir", "%system.teamcity.build.tempDir%\\dfast-ci")
        param("uv.exe", "%ci.dir%\\uv.exe")
        param("env.UV_CACHE_DIR", "%ci.dir%\\uv-cache")
        param("env.UV_PYTHON_INSTALL_DIR", "%ci.dir%\\python")
        param("env.UV_PYTHON_PREFERENCE", "only-managed")
        param("env.UV_PYTHON", "%python.version%")
        param("env.NUITKA_CACHE_DIR", "%ci.dir%\\nuitka-cache")
    }
    steps {
        script {
            name = "Install uv"
            scriptContent = """
                @echo off
                if exist "%ci.dir%" rmdir /S /Q "%ci.dir%"
                mkdir "%ci.dir%"
                curl -fsSL --retry 3 --retry-delay 5 -o "%ci.dir%\uv.zip" https://github.com/astral-sh/uv/releases/download/%uv.version%/uv-x86_64-pc-windows-msvc.zip || exit /b 1
                certutil -hashfile "%ci.dir%\uv.zip" SHA256 | findstr /i "%uv.sha256%" >nul || (echo SHA256 verification FAILED & exit /b 1)
                tar -xf "%ci.dir%\uv.zip" -C "%ci.dir%" || exit /b 1
                "%uv.exe%" --version
            """.trimIndent()
        }
        script {
            name = "Install dependencies"
            scriptContent = """"%uv.exe%" sync --locked $syncArgs"""
        }
        work()
        script {
            name = "Remove uv, Python and caches"
            executionMode = BuildStep.ExecutionMode.ALWAYS
            scriptContent = """if exist "%ci.dir%" rmdir /S /Q "%ci.dir%""""
        }
    }
}
