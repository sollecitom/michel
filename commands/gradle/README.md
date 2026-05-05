# `gradle/run` command

Runs `./gradlew <args>` (or any Gradle wrapper binary) in a working directory specified by the command. Each invocation is self-contained — the handler holds no global "project root" or implicit cwd.

## Payload

```jsonc
{
  "id": "build-x",
  "type": "gradle",
  "cwd": "/abs/path/to/project",          // REQUIRED — absolute path to where gradlew runs
  "subfolder": "subproject",              // optional; appended onto cwd (handy for monorepos)
  "args": ["build", "-x", "test"],        // REQUIRED; passed verbatim to the wrapper
  "gradlew": "./gradlew",                 // optional; relative-to-cwd or absolute. Default `./gradlew`.
  "timeout_sec": 1800                     // optional, 1..7200, default 1800
}
```

## Events

| Event | When | Payload fields |
|---|---|---|
| `gradle.starting`  | After validation, before exec. | `cwd`, `argv`, `timeout_sec` |
| `gradle.started`   | Once, after the child process is spawned. | `pid` |
| `gradle.completed` | Process finished or timed out. | `duration_sec`, `timed_out`, `exit_code` (or `"killed"`), `output_tail_lines`, `output_tail` (last 200 merged stdout/stderr lines) |
| `gradle.error`     | Validation failure: missing/invalid `cwd`, empty `args`, `gradlew` not executable. | `error` |

## Example

```bash
echo '{"id":"build","type":"gradle/run","cwd":"/Users/me/myproject","args":["test"]}' \
    >> .michel_state/input

# wait for the matching gradle.completed event, then read its exit_code:
grep '"id":"build".*gradle.completed' .michel_state/output
```

## Behaviour notes

- **Output is captured as a rolling tail** — only the last 200 stdout/stderr lines (merged) are retained. For chatty builds the early output is silently dropped.
- **`cwd` must be absolute.** Relative paths would resolve against the JVM's working directory at startup, which depends on how Michel was launched — confusing. Always pass the full path.
- **The `gradlew` field can be absolute or relative-to-cwd.** Useful if the wrapper isn't named `gradlew` or lives outside the project root.
