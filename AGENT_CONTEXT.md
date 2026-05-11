# Michel — Agent Context

You are an LLM driving **Michel**, a headless command processor. This document is the operational protocol — how to queue commands and read results. Read [`README.md`](README.md) for architecture; read each command's own README under [`commands/<name>/`](commands/) for its payload schema and event shapes.

## TL;DR for an agent

```
1. Append a JSON object (one line) to <workdir>/.michel_state/input
2. Poll <workdir>/.michel_state/output for the handler's terminal event
   (e.g. `<name>.completed`) matching the `id` you sent
3. Parse the verdict from that event's payload
```

`<workdir>` is whatever was passed to `./start.sh <workdir>` — defaults to `michel/` itself if launched without args. Inside it, Michel always uses fixed-name files in a fixed-name folder: `<workdir>/.michel_state/{input, output, cursor}`. On startup Michel logs the resolved paths to stderr — read them from there if in doubt.

Input + output are append-only JSONL; never rewrite or truncate them while Michel is running.

## Protocol invariants

- **One JSON object per line in the input log.** No newlines inside the object. Use `jq -c` if generating from a tool.
- **Always include `id`** even if you don't poll for it — it's how you correlate output events back to your command. Use whatever string you want; Michel echoes it verbatim.
- **`type` selects the handler** and must match a registered command type. Unknown types emit a `michel.error` event but otherwise leave the queue advancing.
- **Commands are processed sequentially**, in input-log order. Don't append a second command expecting it to run in parallel with the first — it won't. For internal parallelism, use the handler's own concurrency knob, not multiple input commands.
- **Cursor advances before dispatch.** A crash mid-command means that command is skipped on restart, NOT retried. If you need at-least-once, re-append the command yourself.
- **Reserved event keys** (`ts`, `type`, `id`) cannot be overridden by handler-supplied data. Authors of new handlers should not put those keys in payloads — they will be silently dropped.

## The allow-list

Michel will only execute commands whose `type` is registered at startup. The set is published in the `michel.started` event's `allowed_types` field — read it once on connect to discover what this build supports.

You **cannot extend the allow-list at runtime** — that would defeat the security boundary. To add a new type, the project author must add a module + register it in `app/Main.kt` + rebuild. See [`README.md`](README.md) "Adding a new command type".

## Per-command vocabulary

Each registered command has its own README documenting its payload fields, events, and behaviour notes:

- [`noop/ack`](commands/noop/README.md) — heartbeat / liveness probe
- [`shutdown/now`](commands/shutdown/README.md) — stop Michel cleanly
- [`gradle/run`](commands/gradle/README.md) — invoke a Gradle wrapper
- [`just/run`](commands/just/README.md) — invoke the `just` task runner
- [`harbor/run`](commands/harbor/README.md) — invoke the `harbor` CLI
- [`codimango/run`](commands/codimango/README.md) — invoke the `codimango` CLI locally to run a benchmark trial
- [`codimango/ai-review`](commands/codimango/README.md#codimangoai-review) — run the cloud AI review skill locally on a task before pushing (avoids the macOS sandbox-exec nesting denial that hits when invoking ai-review directly from a Claude Code session)
- [`codimango_cloud/{create_task, push, watch, verdict, run}`](commands/codimango_cloud/README.md) — drive Codimango cloud validation

## Lifecycle events emitted by the loop

These come from Michel itself, not from any handler:

| Event type | When |
|---|---|
| `michel.started`  | Once at startup. Includes `pid` + `allowed_types`. |
| `cmd_received`    | After parsing each input line. Includes `cmd_type` + `cmd` (the raw command nested under `cmd` to avoid `type`/`id` collisions). |
| `michel.error`    | Bad JSON, unknown type, handler exception. Includes `error`. |
| `michel.stopping` | Shutdown initiated. |

## Polling pattern

Canonical agent loop in shell (assuming `STATE=<workdir>/.michel_state`):

```bash
STATE=/path/to/workdir/.michel_state
ID="my-cmd-1"
echo "{\"id\":\"$ID\",\"type\":\"noop\"}" >> "$STATE/input"

for i in $(seq 1 N); do
    if grep -q "\"id\":\"$ID\"" "$STATE/output" 2>/dev/null; then
        break
    fi
    sleep 5
done
grep "\"id\":\"$ID\"" "$STATE/output" | tail -2
```

Tighten the `grep` to the handler's terminal event (e.g. `<name>.completed` or `<name>.ack`) when you only care about the final verdict.

In Python or other tools, prefer line-by-line streaming reads on the output log. Don't read the whole file each poll if it's large.

## Clean-slate reset

When the input/output logs grow too large, or you want a fresh start:

```bash
# 1. Stop Michel cleanly
echo '{"type":"shutdown"}' >> /path/to/workdir/.michel_state/input
# Wait ~5 sec for the JVM shutdown hook to flush

# 2. Verify it's stopped
ps aux | grep -E '[M]ainKt'

# 3. Wipe the entire state folder (input + output + cursor go together)
rm -rf /path/to/workdir/.michel_state

# 4. Restart — Michel recreates the folder + empty files
./start.sh /path/to/workdir
```

There's nothing to keep in sync — `.michel_state/` is a single atomic unit; remove it whole or leave it whole.

## Common gotchas

- **JSON must be on one line.** Multi-line JSON is rejected as parse error.
- **Sequential, not concurrent.** Long-running commands block subsequent commands in the queue. Plan accordingly.
- **The `cmd_received` event nests the original command under `cmd`** (not splatted), to avoid the original command's `type` field colliding with the event's `type` field. Look for the `cmd_type` field if you want the original type without parsing the nested object.
- **Path-shaped fields in payloads** (e.g. `cwd`, `root`) are typically required to be absolute. Each command's README states its own rules — read them before constructing payloads.
- **Reserved event keys** (`ts`, `type`, `id`) cannot be overridden by handler-supplied data.
