# Michel

A small headless command processor for LLM-driven workflows.

Michel is a long-running daemon that **reads typed commands from a JSON-Lines input log and writes events to a JSON-Lines output log**. Each command is dispatched by `type` to a registered handler. The set of allowed types is an explicit allow-list — Michel will not execute anything not registered at startup. This is the security boundary against arbitrary code execution from the input log.

The transport (append-only files) means LLM agents can drive Michel without any RPC plumbing: append a JSON line to the input log, poll the output log for the matching event id. Restart-safe via a persistent cursor.

## Model: Michel is location-agnostic

Michel itself has **no notion of "current folder", "project root", or any other implicit context**. It only knows where to read/write its own state files. Everything else — what directory to run gradle in, what URL to fetch, what database to query — lives in each command's payload.

Different command types need different context fields — that's the handler's concern. **Michel itself never needs to know.**

## Quick start

First time on a machine:

```bash
cd /path/to/michel
./install_dependencies.sh   # provisions JDK 25 + just + Homebrew (macOS) if needed
./start.sh                  # builds (incrementally) and runs in the foreground
```

Subsequent runs:

```bash
./start.sh                       # workdir = michel/ itself (default)
./start.sh /path/to/workdir      # OR pass an explicit workdir
./start.sh --help                # show options
```

Drive it from another terminal (or from an LLM tool):

```bash
echo '{"id":"hb-1","type":"noop/ack"}' >> .michel_state/input
tail -f .michel_state/output       # watch for the matching `noop.ack` event
echo '{"type":"shutdown/now"}' >> .michel_state/input   # stop cleanly
```

## State files

Single configuration knob: the **working directory**. On startup Michel creates `<workdir>/.michel_state/` with three fixed-name files:

| File | Path | Purpose |
|---|---|---|
| `input`  | `<workdir>/.michel_state/input`  | Append-only command log (JSONL). |
| `output` | `<workdir>/.michel_state/output` | Append-only event log (JSONL). |
| `cursor` | `<workdir>/.michel_state/cursor` | Single integer: next unread input line. |

Resolution of the workdir, in order:
1. Positional arg to `./start.sh /path/to/workdir`
2. `-Pmichel.workdir=<path>` (when invoking gradle directly)
3. The directory Michel was launched from

The default — invoking `./start.sh` from inside `michel/` with no args — produces `michel/.michel_state/`, gitignored by default.

On startup Michel logs the resolved paths to stderr:

```
[michel] starting workdir=/path state=/path/.michel_state
```

For a clean reset: stop Michel, then `rm -rf .michel_state` (it'll be recreated empty on next start). No need to manage individual files — `.michel_state/` is a single atomic unit.

## Built-in commands

Each command type is a self-contained module under `commands/`. See its README for the payload schema, events, and behaviour notes:

| Command | Module | Purpose |
|---|---|---|
| [`noop/ack`](commands/noop/README.md)             | `commands:noop`           | Heartbeat. Echoes the command. |
| [`shutdown/now`](commands/shutdown/README.md)     | `commands:shutdown`       | Stops Michel cleanly. |
| [`gradle/run`](commands/gradle/README.md)         | `commands:gradle`         | Invokes a Gradle wrapper in any directory. |
| [`just/run`](commands/just/README.md)             | `commands:just`           | Invokes the [`just`](https://github.com/casey/just) task runner. |
| [`harbor/run`](commands/harbor/README.md)         | `commands:harbor`         | Invokes the `harbor` CLI to run benchmark trials. |
| [`codimango/{run, ai-review}`](commands/codimango/README.md) | `commands:codimango`      | Invokes the `codimango` CLI to run benchmark trials locally (`run`) or to preflight a task with the cloud AI reviewer (`ai-review`). |
| [`codimango_cloud/*`](commands/codimango_cloud/README.md) | `commands:codimango_cloud` | Drives Codimango cloud validation (`create_task`, `push`, `watch`, `verdict`, `run`). |

**Type-string convention:** every command type follows `<namespace>/<operation>`. Single-handler modules use a single op name (`harbor/run`, `noop/ack`, `shutdown/now`); multi-op modules expose several ops under the same namespace (see [`commands/codimango`](commands/codimango/README.md), [`commands/codimango_cloud`](commands/codimango_cloud/README.md)).

Adding more is one new module + one line in `app/Main.kt` (see "Adding a new command type" below).

## Architecture

```
michel/
├── core/                              # generic abstractions; no command-specific knowledge
│   ├── Command, Event, EventEmitter
│   ├── CommandHandler, CommandRegistry, HandlerResult
│   ├── ParseResult, TypedCommandHandler   ← shared "parse → execute" scaffolding
│   ├── Cursor, InputReader, Michel        ← the loop
│   ├── parsing/JsonAccess                 ← typed payload accessors
│   └── process/                           ← shared process-spawning utilities
│       ├── ProcessExecutor, ProcessSpec, ProcessOutcome
│       ├── ProcessCommandRunner           ← standardized starting/started/completed events
│       ├── PathResolver
│       └── ExecutableResolver
│
├── commands/                          # one self-contained module per command type
│   └── <name>/
│       ├── README.md                  ← per-command payload + events + examples
│       ├── build.gradle.kts
│       └── src/main/kotlin/.../<Name>{Events,Invocation,CommandHandler}.kt
│
└── app/                               # wiring + entry point
    ├── Main.kt                        ← registers handlers in CommandRegistry
    └── MichelConfig.kt                ← resolves state-file locations
```

`core` knows nothing about specific commands. Each `commands/<X>` module is self-contained: it depends only on `:core` and brings its own:

- **`<X>Events`** — constants for event names + payload field names + defaults. Centralized so there are no repeated string literals.
- **`<X>Invocation`** — typed data class for the parsed payload + a parser that returns `ParseResult.Valid(payload)` or `ParseResult.Invalid(message)`.
- **`<X>CommandHandler`** — extends `TypedCommandHandler<<X>Invocation>`, delegates parsing, and runs the work.

The `app` module is the only place that knows the full set of enabled command types (the allow-list).

### Adding a new command type

1. `mkdir -p commands/<name>/src/main/kotlin/sollecitom/michel/commands/<name>`
2. Create `commands/<name>/build.gradle.kts` (mirror `commands/noop/build.gradle.kts`)
3. Create `<Name>Events.kt` — constants for type, event names, field names, defaults
4. Create `<Name>Invocation.kt` — the data class + a `<Name>CommandParser` returning `ParseResult<<Name>Invocation>`
5. Create `<Name>CommandHandler.kt` — extends `TypedCommandHandler<<Name>Invocation>`; implement `parse()` (delegates to the parser) and `execute()`
6. Write a `commands/<name>/README.md` documenting the payload + events + examples
7. Add `include(":commands:<name>")` to `settings.gradle.kts`
8. Add `implementation(project(":commands:<name>"))` to `app/build.gradle.kts`
9. Register in `app/Main.kt`'s `CommandRegistry.Builder`
10. Link the new README from the table above

The handler's `type` IS the dispatch key — make it short and unique. Event types should be namespaced (`<name>.starting`, `<name>.completed`, `<name>.error`) to avoid colliding across handlers. Define them as constants in `<Name>Events`, never inline.

## Event protocol

Every event has these fields:

| Field | Required | Description |
|---|---|---|
| `ts`   | yes | UTC ISO 8601 instant |
| `type` | yes | namespaced event kind |
| `id`   | optional | echoes the originating `command.id`; absent for runtime events emitted by the loop itself |
| ...    | optional | handler-specific payload |

The reserved keys `ts`, `type`, `id` cannot be overridden by handler-supplied data — `JsonlEventEmitter` silently drops them if a handler emits a colliding key. All other keys are spliced flat onto the event for ergonomic `jq` queries.

Lifecycle events emitted by the main loop:

| Event type | When |
|---|---|
| `michel.started`  | Once at startup. Includes `pid` + `allowed_types`. |
| `cmd_received`    | After parsing each input line. Includes `cmd_type` + `cmd` (the raw command nested under `cmd` so its own `type`/`id` don't collide). |
| `michel.error`    | Bad JSON, unknown type, handler exception. Includes `error`. |
| `michel.stopping` | Shutdown initiated. |

Per-command events depend on the handler — see each command's README.

## Restart safety

The cursor advances **before** dispatch — at-most-once execution. A mid-command crash means the offending command is skipped on restart (its side effects, if any, are not retried). This is the correct default for processes that talk to the network or filesystem; for idempotent commands, the input log can simply be re-appended.

## Build / test

```bash
./gradlew build              # full build + tests, all modules
./gradlew test               # tests only
./gradlew :core:test         # one module's tests
./gradlew :app:run           # alternative to ./start.sh (no shell wrapper)
./gradlew :app:installDist   # produces app/build/install/app/bin/app — a launchable distribution
```

Tests use JUnit 5 + assertk + kotlin-test. Test sources live in each module under `src/test/kotlin/`. Coverage focuses on:

- `core` — `Command`/`CommandRegistry`/`Cursor`/`InputReader`/`EventEmitter`/`PathResolver` behaviour
- `commands/*` — payload parsers (validation logic; pure functions, easy to test exhaustively)

Process-spawning execution paths (the actual subprocess invocation) are exercised by smoke runs through `start.sh` rather than unit tests, since they depend on the host having target binaries installed.

## Toolchain

- **JDK 25** (Eclipse Temurin) — install via `./install_dependencies.sh`
- **Kotlin 2.3.20**
- **Gradle 9.5.0** via the wrapper
- **Targets**: source/target compatibility 25, Kotlin JVM target 25

## Operational reference

For LLM agents driving Michel: see [`AGENT_CONTEXT.md`](AGENT_CONTEXT.md). It covers the protocol, the polling loop, the clean-slate reset, and common gotchas. Per-command payload schemas live in each command's README (linked above).
