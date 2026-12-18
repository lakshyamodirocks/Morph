# Changelog

Newest first. Each entry names what it touched and what it deliberately did not.

## 2026-12-18 · public, with its intent on record
- Repository made public. README states what Morph is, where it fits (part 2 of the goal in aasman/VISION.md) and the honest status: a scaffold, not yet run on a device.
- MIT licence added.
- CI added: unit tests on every push (`testDebugUnitTest`). Green after five runs: the runner's Android SDK instead of a setup action, two compile fixes, Robolectric tests pinned to SDK 35 because the 36.1 preview is not in this Robolectric release. 51 tests pass.
- First CI run found the 24 Sep code did not compile: two errors in DefaultVaultManager.kt (initializeVault needed an explicit Unit return; recomputeGraphAndBacklinks calls a suspend publish, so it is now suspend; all its callers already were). Fixed; nothing else in the source changed.
- Touched: README.md, LICENSE, CHANGELOG.md, .github/workflows/ci.yml, DefaultVaultManager.kt (two lines). Not touched: any other source file.

## 2026-09-24 · model tool execution and external communication bridges
- Model tool-calling loop through the capability registry; external communication bridge.

## 2026-09-23 · project structure and UI theme
- Capability registry, security and authorization manager, operation engine, orchestrator, vendor-neutral model router with a Gemini REST transport, vault-backed workspace and memory, UI intermediate representation, 61 unit tests. Built in Google AI Studio and exported.
