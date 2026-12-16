import jetbrains.buildServer.configs.kotlin.*
import jetbrains.buildServer.configs.kotlin.buildSteps.powerShell
import jetbrains.buildServer.configs.kotlin.buildSteps.script
import jetbrains.buildServer.configs.kotlin.failureConditions.BuildFailureOnMetric
import jetbrains.buildServer.configs.kotlin.failureConditions.BuildFailureOnText
import jetbrains.buildServer.configs.kotlin.failureConditions.failOnMetricChange
import jetbrains.buildServer.configs.kotlin.failureConditions.failOnText

/**
 * The build chain of one tool:
 *
 *     Manuals --+--> Build with command window --> [Signed release with command window] --> Distribution tests
 *     Unit tests+                                                                               |
 *     Manuals ------------------------------------> Build without command window <--------------+
 *                                                          |
 *                                                  [Signed release]
 *
 * The configurations in brackets exist only when the signing configurations of the tool are known.
 */
class ToolChain(private val tool: Tool) {
    private val signingTerminal = DslContext.getParameter("signing.${tool.binary}.terminal", "")
    private val signingMain = DslContext.getParameter("signing.${tool.binary}.main", "")
    private val signed = signingTerminal.isNotBlank() && signingMain.isNotBlank()

    private val zip = "${tool.binary}.zip"

    val tests = unitTests(tool, triggered = false)
    val manuals = manuals()
    val buildTerminal = build(
        idSuffix = "BuildTerminal",
        title = "Build with command window",
        script = tool.buildScript,
        after = tests,
    )
    val signedTerminal = if (signed) signedReleaseTerminal() else null
    val distributionTests = distributionTests()
    val buildMain = build(
        idSuffix = "BuildMain",
        title = "Build without command window",
        script = tool.buildScriptNoCommandWindow,
        after = distributionTests,
    ).also {
        // Unsigned, this is the end of the chain, so it is what a change on the default branch starts.
        if (!signed) it.triggerFor(tool, "+:<default>")
    }
    val signedMain = if (signed) signedRelease() else null

    val all: List<BuildType>
        get() = listOfNotNull(manuals, tests, buildTerminal, signedTerminal, distributionTests, buildMain, signedMain)

    private fun manuals() = BuildType {
        id("${tool.id}_Manuals")
        name = "${tool.title}: Manuals"
        description = "Generate the ${tool.title} documents with LaTeX."

        val dir = "${tool.dir}/${tool.manualDir}"
        artifactRules = """
            +:$dir/*.pdf
            +:$dir/*.log
        """.trimIndent()

        windowsCheckout()
        reportToGitHub()

        steps {
            script {
                name = "Write gitsettings file"
                workingDir = dir
                scriptContent = """
                    echo \def\@gitrepository{Deltares/DFAST} > gitsettings
                    echo \def\@gitbranch{%teamcity.build.branch%} >> gitsettings
                    echo \def\@githashlong{%build.revisions.revision%} >> gitsettings
                    echo \def\@githashshort{%build.revisions.short%} >> gitsettings
                """.trimIndent()
            }
            tool.versionMacro?.let { macro ->
                powerShell {
                    name = "Write manual version"
                    workingDir = dir
                    scriptMode = script {
                        content = """
                            ${'$'}raw = (Select-String -Path '%teamcity.build.checkoutDir%\${tool.dir.replace('/', '\\')}\pyproject.toml' -Pattern '^version\s*=' |
                                Select-Object -First 1).Line
                            ${'$'}ver = ${'$'}raw -replace '.*"(.*)".*', '${'$'}1'
                            if ([string]::IsNullOrWhiteSpace(${'$'}ver)) {
                                throw 'Could not read version from pyproject.toml'
                            }
                            Set-Content -Path 'version.tex' -Value "\def\$macro{${'$'}ver}" -Encoding ascii
                        """.trimIndent()
                    }
                }
            }
            tool.manuals.forEach { doc ->
                script {
                    name = "Generate ${doc.file}"
                    executionMode = BuildStep.ExecutionMode.RUN_ON_FAILURE
                    workingDir = dir
                    scriptContent = listOfNotNull(
                        "pdflatex ${doc.file}",
                        if (doc.bibtex) "bibtex ${doc.file}" else null,
                        "pdflatex ${doc.file}",
                        "pdflatex ${doc.file}",
                    ).joinToString("\n")
                }
            }
        }

        failureConditions {
            tool.manuals.forEach { doc ->
                failOnText {
                    conditionType = BuildFailureOnText.ConditionType.CONTAINS
                    pattern = "Output written on ${doc.file}.pdf"
                    failureMessage = "Generation of ${doc.file}.pdf failed"
                    reverse = true
                }
            }
        }
    }

    private fun build(idSuffix: String, title: String, script: String, after: BuildType) = BuildType {
        id("${tool.id}_$idSuffix")
        name = "${tool.title}: $title"

        artifactRules = """
            ${tool.dir}/${tool.binary}.dist => $zip
            ${tool.dir}/compilation-report.xml => .
        """.trimIndent()

        windowsCheckout()

        uvSteps(syncArgs = "--package ${tool.distribution} --group binary") {
            script {
                name = "Build ${tool.binary}.exe"
                workingDir = tool.dir
                scriptContent = """"%uv.exe%" run --no-sync BuildScripts\$script"""
            }
        }

        failureConditions {
            executionTimeoutMin = 90
            failOnText {
                conditionType = BuildFailureOnText.ConditionType.CONTAINS
                pattern = "AssertionError"
                failureMessage = "AssertionError"
                reverse = false
                stopBuildOnFailure = true
            }
            failOnMetricChange {
                metric = BuildFailureOnMetric.MetricType.ARTIFACTS_TOTAL_SIZE
                units = BuildFailureOnMetric.MetricUnit.DEFAULT_UNIT
                comparison = BuildFailureOnMetric.MetricComparison.LESS
                compareTo = value()
                param("metricThreshold", "100MB")
            }
        }

        dependencies {
            snapshot(after) {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            dependency(manuals) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    artifactRules = "+:*.pdf => ${tool.dir}/docs/"
                }
            }
        }
    }

    private fun distributionTests() = BuildType {
        id("${tool.id}_DistributionTests")
        name = "${tool.title}: Distribution Tests"
        description = "Run the tests against the built ${tool.binary}.exe."

        windowsCheckout()
        reportToGitHub()

        uvSteps(syncArgs = "--all-packages") {
            script {
                name = "Validate distribution"
                workingDir = tool.dir
                scriptContent = """"%uv.exe%" run --no-sync pytest -v ${tool.distributionTests} --no-cov"""
            }
        }

        failureConditions {
            failOnMetricChange {
                metric = BuildFailureOnMetric.MetricType.TEST_COUNT
                units = BuildFailureOnMetric.MetricUnit.DEFAULT_UNIT
                comparison = BuildFailureOnMetric.MetricComparison.LESS
                compareTo = value()
            }
        }

        dependencies {
            dependency(signedTerminal ?: buildTerminal) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    val archive = if (signed) "*.zip" else zip
                    artifactRules = "$archive!** => ${tool.dir}/${tool.binary}.dist"
                }
            }
        }

        triggerFor(tool, "+:*")
    }

    private fun signedReleaseTerminal() = BuildType {
        id("${tool.id}_SignedReleaseTerminal")
        name = "${tool.title}: Signed release with command window"

        signedArchive()

        dependencies {
            dependency(buildTerminal) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    artifactRules = "$zip!** => ."
                }
            }
            dependency(AbsoluteId(signingTerminal)) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    artifactRules = "${tool.binary}.exe"
                }
            }
        }
    }

    private fun signedRelease() = BuildType {
        id("${tool.id}_SignedRelease")
        name = "${tool.title}: Signed release"

        signedArchive()

        val cli = "${tool.binary}_cli"
        steps {
            script {
                name = "Add the command line version"
                scriptContent = """
                    move $cli\${tool.binary}.exe $cli.exe || exit /b 1
                    rmdir $cli
                """.trimIndent()
            }
        }

        dependencies {
            dependency(buildMain) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    artifactRules = "$zip!** => ."
                }
            }
            dependency(AbsoluteId(signingTerminal)) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    artifactRules = "${tool.binary}.exe => $cli"
                }
            }
            dependency(AbsoluteId(signingMain)) {
                snapshot {
                    onDependencyFailure = FailureAction.FAIL_TO_START
                }
                artifacts {
                    artifactRules = "${tool.binary}.exe"
                }
            }
        }

        triggerFor(tool, "+:<default>")
    }

    private fun BuildType.signedArchive() {
        artifactRules = """
            . => ${tool.binary}-signed-%build.revisions.short%.zip
            -:$zip
        """.trimIndent()
        buildNumberPattern = "%build.revisions.short%"
        vcs {
            root(DslContext.settingsRoot)
            checkoutMode = CheckoutMode.MANUAL
        }
        requirements {
            contains("teamcity.agent.jvm.os.name", "Windows")
        }
    }
}
