/** A workspace member, as far as TeamCity needs to know it. */
open class Package(
    val id: String,
    val title: String,
    val distribution: String,
    val dir: String,
    /** Directories of the workspace members this package depends on. */
    val dependsOn: List<String>,
) {
    /** A change in any of these paths can affect the package. */
    val triggerRules: String
        get() = (listOf(dir) + dependsOn)
            .map { "+:$it/**" }
            .plus(listOf("+:pyproject.toml", "+:uv.lock", "+:.teamcity/**"))
            .joinToString("\n")
}

class Document(val file: String, val bibtex: Boolean = true)

/** A package that ships as a standalone Windows executable with PDF manuals. */
class Tool(
    id: String,
    title: String,
    distribution: String,
    dir: String,
    dependsOn: List<String>,
    /** Name of the executable and of the Nuitka output directory, e.g. dfastbe. */
    val binary: String,
    val buildScript: String,
    val buildScriptNoCommandWindow: String,
    val distributionTests: String,
    val manualDir: String,
    val manuals: List<Document>,
    /** LaTeX macro that receives the package version, if the manuals use one. */
    val versionMacro: String? = null,
) : Package(id, title, distribution, dir, dependsOn)

private const val CORE = "libs/core"
private const val BANK_EROSION = "libs/tools/bank_erosion"
private const val MORPHOLOGICAL_IMPACT = "libs/tools/morphological_impact"

val libraries = listOf(
    Package("Core", "D-FAST IO", "dfastio", CORE, emptyList()),
    Package(
        "TransverseFlow", "D-FAST Transverse Flow", "d-fast-transverse-flow", "libs/tools/transverse_flow",
        listOf(CORE, BANK_EROSION, MORPHOLOGICAL_IMPACT),
    ),
)

val tools = listOf(
    Tool(
        id = "BankErosion",
        title = "D-FAST Bank Erosion",
        distribution = "d-fast-bank-erosion",
        dir = BANK_EROSION,
        dependsOn = listOf(CORE),
        binary = "dfastbe",
        buildScript = "BuildDfastbe.bat",
        buildScriptNoCommandWindow = "BuildDfastbe_no_command_window.bat",
        distributionTests = "tests/test_binaries/",
        manualDir = "docs/end-user-docs",
        manuals = listOf(
            Document("dfastbe_usermanual"),
            Document("dfastbe_techref"),
            Document("dfastbe_release_notes"),
        ),
        versionMacro = "dfbeversion",
    ),
    Tool(
        id = "MorphologicalImpact",
        title = "D-FAST Morphological Impact",
        distribution = "dfastmi",
        dir = MORPHOLOGICAL_IMPACT,
        dependsOn = listOf(CORE),
        binary = "dfastmi",
        buildScript = "BuildDfastmi.bat",
        buildScriptNoCommandWindow = "BuildDfastmi_no_command_window.bat",
        distributionTests = "tests-dist/",
        manualDir = "docs",
        manuals = listOf(
            Document("dfastmi_usermanual"),
            Document("dfastmi_techref"),
            Document("dfastmi_release_notes", bibtex = false),
            Document("dfastmi_validation"),
        ),
    ),
)
