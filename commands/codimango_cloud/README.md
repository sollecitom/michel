# `codimango_cloud/*` command family

Drives Codimango cloud validation end-to-end. Five command types under the `codimango_cloud` namespace, registered in one shot via the `CodimangoCloudModule`.

| Type | What it does | Idempotent? |
|---|---|---|
| `codimango_cloud/create_task` | `codimango api tasks show <task>` — emits `created` (no-op) if imported, else `manual_action_required` with the web-UI URL. | Yes |
| `codimango_cloud/push`        | Optional `git commit --allow-empty`, then `git push <remote> <branch>`. | No (push is a write) |
| `codimango_cloud/watch`       | Polls `tasks show --json` until `validation` reaches a terminal state. Emits `progress` only on state changes. | Yes (read-only) |
| `codimango_cloud/verdict`     | `tasks errors --json` + per-failing-trial `trials analysis` if requested. | Yes (read-only) |
| `codimango_cloud/run`         | Orchestrator: chains `create_task` → `push` → `watch` → `verdict`. Stops at `manual_action_required` if pre-flight fails. | Idempotent if `kick_with_empty_commit=false` |

All sub-commands run shell calls via the shared `ProcessExecutor`, so they participate in Michel's process registry — CTRL+C / `shutdown` cleanly terminates any in-flight git push or watch loop.

## Payloads

### `codimango_cloud/create_task`
```jsonc
{
  "id": "x",
  "type": "codimango_cloud/create_task",
  "task": "kafka_share_crc_failure",  // REQUIRED — echoed verbatim in events
  "root": "/abs/path/to/local/repo"   // REQUIRED — used as cwd for `codimango api`
}
```
**Events:** `codimango_cloud/create_task.created` (with `no_op:true` and `task_url`) | `.manual_action_required` (with `message`, `action`, `after`) | `.error`.

### `codimango_cloud/push`
```jsonc
{
  "id": "x",
  "type": "codimango_cloud/push",
  "root": "/abs/path/to/local/repo",        // REQUIRED — must be a git repo
  "kick_with_empty_commit": false,          // optional, default false
  "git_remote": "origin",                   // optional, default "origin"
  "git_branch": "main"                      // optional, default "main"
}
```
**Events:** `.starting` | `.completed` | `.error`.

### `codimango_cloud/watch`
```jsonc
{
  "id": "x",
  "type": "codimango_cloud/watch",
  "task": "kafka_share_crc_failure",
  "root": "/abs/path/to/local/repo",
  "watch_timeout_min": 60,                  // optional, 1..240, default 60
  "poll_interval_sec": 30                   // optional, default 30
}
```
**Events:** `.starting` | `.progress` (on validation-state changes) | `.completed` | `.error`.

### `codimango_cloud/verdict`
```jsonc
{
  "id": "x",
  "type": "codimango_cloud/verdict",
  "task": "kafka_share_crc_failure",
  "root": "/abs/path/to/local/repo",
  "fetch_failure_analyses": true            // optional, default true
}
```
**Events:** `.completed` (with `validation`, `oracle`, `agent_results`, `failures`, `trials[]`) | `.error`.

### `codimango_cloud/run` — orchestrator
```jsonc
{
  "id": "cloud-run-1",
  "type": "codimango_cloud/run",
  "task": "kafka_share_crc_failure",
  "root": "/abs/path/to/local/repo",
  "kick_with_empty_commit": false,          // optional
  "fetch_failure_analyses": true,           // optional
  "watch_timeout_min": 60,                  // optional
  "poll_interval_sec": 30,                  // optional
  "git_remote": "origin",                   // optional
  "git_branch": "main"                      // optional
}
```
**Events** (in order): `.starting` → either `.manual_action_required` (terminal — task not imported) **or** the chained sub-step events (`codimango_cloud/push.*`, `codimango_cloud/watch.*`, `codimango_cloud/verdict.*`) → `.completed` (with `task_url` and `elapsed_sec`).

## Pre-flight semantics

The orchestrator's first move is `codimango api tasks show <task>`:
- **exit 0** → task is imported, proceed with push/watch/verdict.
- **exit 4** → task is NOT imported. Orchestrator stops and emits `codimango_cloud/run.manual_action_required` with the literal task name from input, the action URL, and an `after:` instruction telling you (or your LLM) to re-queue the same command once import is done.
- any other exit → `.error` with the process tail.

The full task slug from the payload is echoed verbatim in every event — no truncation, no normalization.

## Pre-requisites

- `codimango` CLI on PATH and authenticated (`codimango api setup`).
- Task already imported into Codimango (https://www.codimango.com/admin/aai-hackathons → Add task). The orchestrator can detect missing imports but cannot create them — that's a web-UI step today.
- The local repo at `root` must have a clean push path to its remote (auth, network).
