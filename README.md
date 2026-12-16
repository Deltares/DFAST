# D-FAST

Mono-repo for the D-FAST tools, laid out as a uv workspace.

| Path | Distribution | Import | Description |
|---|---|---|---|
| `libs/core` | `dfastio` | `dfastio` | Shared I/O helpers |
| `libs/tools/bank_erosion` | `d-fast-bank-erosion` | `dfastbe` | Bank erosion analysis (CLI + GUI) |
| `libs/tools/morphological_impact` | `dfastmi` | `dfastmi` | Morphological impact analysis (CLI + GUI) |
| `libs/tools/transverse_flow` | `d-fast-transverse-flow` | `dfasttf` | Transverse flow analysis (CLI) |

Requires Python 3.12 or later and [uv](https://docs.astral.sh/uv/).

```
uv sync --all-packages
uv run pytest libs/core/tests
```
