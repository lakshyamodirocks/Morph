# Morph

[![ci](https://github.com/lakshyamodirocks/Morph/actions/workflows/ci.yml/badge.svg)](https://github.com/lakshyamodirocks/Morph/actions/workflows/ci.yml)

An Android runtime and workspace where the AI model is one interchangeable provider, and Morph itself owns authority, capabilities, memory, operations and the audit trail.

The principle, from the first design decision in this repository: **the model is not the authority.** A model proposes; a capability layer with declared permissions and risk levels decides; every mutable operation records its before and after state so it can be audited and undone.

## Where this fits

Morph is part 2 of a three-part goal, stated once in [VISION.md](https://github.com/lakshyamodirocks/aasman/blob/main/VISION.md) in the primary repository:

1. **[Aasmaan](https://github.com/lakshyamodirocks/aasman)**: the assistant that runs today, one file, on the device you already own. Complete first release.
2. **Morph** (this repository): the host that assistant grows into on a phone, where "the model never holds authority" is enforced by code.
3. **A developmental mind**: the research programme both exist for. Design notes only.

## Status, 18 December 2026

Scaffold, not a product. Honest numbers:

| | |
|---|---|
| Language | Kotlin, Jetpack Compose, single Gradle module |
| Source | 70 Kotlin files, about 11,700 lines |
| Tests | 51 unit tests run green in CI (8 test files; Robolectric ones pinned to SDK 35) |
| Run on a device | Not yet |
| Commits | 3 in September 2026 (built in Google AI Studio and exported); first CI on 18 Dec 2026 found two compile errors, now fixed |
| Licence | MIT |

What exists in code: the capability registry with risk levels, the security and authorization manager, the operation engine with before/after recording, the orchestrator that turns a prompt into an execution plan and checks authorization per step, a vendor-neutral model router with a real Gemini REST transport and a classified stub, an Obsidian-style Markdown vault for workspace and memory where model memory proposals require Morph-side acceptance, a declarative UI intermediate representation for runtime UI changes.

What does not exist yet: a build that has run on a phone, any capability exercised end to end on real hardware, a local model provider wired in, a release.

## Design documents

The intent was written before the code and is kept in the repository:

- `.ai/mission.md`: what the host is for.
- `.ai/constitution.md`: eight non-negotiable invariants (authorization never bypassed, no privileged assumption, every capability declares permissions and risk, destructive operations need explicit approval, reversibility and audit, vendor neutrality, no dynamic loading of untrusted code, minimal UI with an extensible core).
- `ARCHITECTURE.md`: the module map and extension points.
- `.ai/decisions/`: dated decisions, including the vault-backed memory and the authority principle.
- `AGENTS.md`: how an AI coding agent is expected to work inside this repository.

## Build

Standard Android Studio project. Open the folder, let Gradle sync, run the `app` configuration on an emulator or device with API 26 or later. Unit tests: `./gradlew test`. Nothing in this repository has been verified on hardware yet; the first device run is the first roadmap item.

## Next thirty days

1. Build and run on one device.
2. One real capability end to end (torch or a file read) through conversation, orchestrator, authorization, operation engine and audit trail.
3. A written gap list from that run, in this README.
4. A local model provider behind the router, so the phone works without a key.

## Working rules

Changes are small and named for what they touch. A claim in this README is checked by a test or a device run before it is written. Where this file and the code disagree, the code is the truth and this file gets fixed.

MIT licence, Copyright (c) 2026 Lakshya Sunderwani.
