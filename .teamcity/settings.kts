import jetbrains.buildServer.configs.kotlin.*

version = "2025.03"

/*
 * One TeamCity project for the whole mono-repo, with a build chain per package.
 *
 * Context parameters (Versioned Settings > Context Parameters), all optional:
 *   environment       set to "production" to enable the VCS triggers
 *   signing.<tool>.terminal, signing.<tool>.main
 *                     IDs of the two signing configurations of a tool (<tool> is dfastbe or dfastmi). The signed
 *                     release configurations are generated once both are set; until then the chain is unsigned.
 */
project {
    description = "D-FAST mono-repo"

    params {
        param("python.version", "3.12")
        param("uv.version", "0.13.6")
        // SHA256 of uv-x86_64-pc-windows-msvc.zip, published next to the release asset. Update with uv.version.
        param("uv.sha256", "a2a8820d5eea32f08ef467ef3b7f66883a9b076d5737a2fc2fbb5f458d1bb50f")
    }

    libraries.forEach { buildType(unitTests(it)) }

    tools.forEach { tool ->
        val chain = ToolChain(tool)
        chain.all.forEach { buildType(it) }
    }
}
