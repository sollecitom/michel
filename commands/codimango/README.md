# `codimango` commands

Two command types in this module:

- **`codimango/run`** — invokes `codimango bench run` (T-bench / SWE-bench trial; oracle / metacode / claude-code agent).
- **`codimango/ai-review`** — invokes `codimango bench ai-review <skill> -p <task>` (preflight AI review of a task before pushing). See [`#codimango/ai-review`](#codimangoai-review) below.

Both are self-contained: the `root` (or `cwd`) field on each command tells the CLI where to operate. Different commands can target different project roots.

## `codimango/run`

Invokes `codimango bench run` on a single task in a project root.

### Payload

```jsonc
{
  "id": "verify-x",
  "type": "codimango",
  "root": "/abs/path/to/project",         // REQUIRED — where codimango runs (must be a directory)
  "task": "instance-name",                // REQUIRED — instance directory name under root
  "agent": "oracle",                      // optional; oracle | claude-code | codex | opencode | metacode. Default: oracle.
  "model": "meta/avocado_dvsc_tester",    // optional; required by certain agents (e.g. metacode for Avocado)
  "k": 5,                                 // optional, 1..20, default 1 — attempts per trial
  "force_rebuild": true,                  // optional; -f, force Dockerfile rebuild
  "verbose": false,                       // optional; -v, stream daytona-runner-1 logs
  "metacode_version": "LATEST",           // optional; --metacode-version, default LATEST
  "environment_type": "docker",           // optional; "docker" (default) | "daytona"
  "agent_kwargs": {                       // optional; passed as --agent-kwarg key=value
    "max_tokens": "8192"
  },
  "env": {                                // optional; passed as -e KEY=VALUE
    "FOO": "bar"
  },
  "env_passthrough": [                    // optional; names of env vars Michel reads from
    "OPENAI_API_KEY",                     //  its own process env at exec time and forwards
    "LLAMA_API_KEY"                       //  via -e NAME=VALUE. Values NEVER appear in the
  ],                                      //  payload, input log, or run_starting argv
  "mounts": [                             // optional; passed as --mount STRING
    "/host:/container:ro"
  ]
}
```

### Notes

**Use `env_passthrough` for secrets** (API keys, tokens). The values come from Michel's own process env — start Michel from a shell where those vars are exported. The `run_starting` event shows passthrough values as `<redacted>`. If a passthrough var isn't set when the command executes, Michel emits a `codimango.error` event listing the missing names and skips the spawn.

**No `n` field.** Codimango has no `--n-concurrent` flag — trials run sequentially within one invocation. For parallelism, queue multiple `codimango` commands (Michel processes them sequentially; for true parallelism run multiple Michel processes or fall back to invoking codimango directly in separate shells).

### Events

| Event | When | Payload fields |
|---|---|---|
| `codimango.run_starting`  | After validation, before codimango is spawned. | `root`, `argv` |
| `codimango.run_started`   | Once codimango creates the run directory. | `pid`, `run_dir` (relative to `root`) |
| `codimango.run_progress`  | Each time the count of completed trials changes. | `trials_done`, `trials_total`, `elapsed_sec` |
| `codimango.run_completed` | All trials finished + codimango exited. | `duration_sec`, `codimango_exit`, `n_trials`, `n_errors`, `agent_eval`, `metrics`, `pass_at_k`, `reward_stats`, `exception_stats`, `trials[]` (per-trial: `reward`, `episodes`, `fail_to_pass_passed/total`, `pass_to_pass_passed/total`, `started_at`, `finished_at`, `exception_class`) |
| `codimango.error`         | Validation failure or codimango crashed before creating the run dir. | `error` |
| `codimango.warn`          | Non-fatal issue (codimango still alive after grace period, etc.). | `warn` |

### Verifying a result

The headline number is `metrics[0].mean` from the `codimango.run_completed` event:

```bash
echo '{"id":"verify","type":"codimango/run","root":"/path","task":"foo","k":5,"agent":"metacode","model":"meta/avocado_dvsc_tester"}' \
    >> .michel_state/input

# Wait for completion (~minutes per trial; Avocado is slower than Sonnet/Opus):
while ! grep -q '"id":"verify".*codimango.run_completed' .michel_state/output; do
    sleep 30
done

# Extract the mean reward:
grep '"id":"verify".*codimango.run_completed' .michel_state/output \
    | jq '.metrics[0].mean'
```

### Behaviour notes

- **Codimango lifecycle is long.** A `k=5` Avocado sweep can take 30+ minutes. Plan for it.
- **Sequential trials inside one invocation.** Codimango has no concurrency knob — trials run one at a time within a single process.
- **Sequential commands across Michel.** Multiple queued codimango commands run one at a time, same as harbor.
- **The `task` directory must exist under `root`.** Validation rejects missing or `../`-style paths.
- **`model` is optional but required by certain agents at trial time.** Michel doesn't enforce it — codimango itself rejects unset model with the appropriate agents.
- **Avocado model name drift.** The current confirmed name is `meta/avocado_dvsc_tester`; the prior `meta/avocado_metacode_rc` errors out. Verify before each session.

## `codimango/ai-review`

Invokes `codimango bench ai-review <skill> -p <task>` — the same preflight AI review the codimango cloud applies after a push, but locally and on demand. Useful for catching `Information Leakage`, `Patch Quality`, and `Difficulty Calibration` regressions before pushing to the published task repo.

Routing through Michel matters on macOS: `codimango bench ai-review` internally spawns `metacode`, which in turn calls `sandbox-exec`. When invoked from a Claude Code session (already sandboxed), nested `sandbox_apply` is denied by the OS and the command crashes with `Operation not permitted`. Michel runs as an unsandboxed background process, so the spawn succeeds.

### Payload

```jsonc
{
  "id": "ai-review-gin-1778533671",
  "type": "codimango/ai-review",
  "root": "/Users/msollecito/AAI/workspace/tasks/swebench",   // REQUIRED — directory whose direct children are task folders
  "task": "gin_panic_case_insensitive",                       // REQUIRED — task folder name relative to root
  "skill": "review-task-swebench-v2",                         // REQUIRED — review-task-swebench-v2 | review-task-tbench-v2
  "timeout_sec": 900                                          // optional, 1..3600, default 600
}
```

### Events

| Event | When | Payload fields |
|---|---|---|
| `codimango/ai-review.starting`  | After validation, before exec. | `cwd`, `task`, `skill`, `timeout_sec`, `argv` |
| `codimango/ai-review.started`   | Once, after the child process is spawned. | `pid` |
| `codimango/ai-review.completed` | Process finished or timed out. | `duration_sec`, `timed_out`, `exit_code` (or `"killed"`), `output_tail_lines`, `output_tail` (last 400 merged stdout/stderr lines — typically contains the rendered review markdown) |

### Example

```bash
TS=$(date +%s)
echo '{"id":"ai-review-gin-'$TS'","type":"codimango/ai-review","root":"/Users/msollecito/AAI/workspace/tasks/swebench","task":"gin_panic_case_insensitive","skill":"review-task-swebench-v2","timeout_sec":900}' \
    >> .michel_state/input

# Wait for completion (typically 1–4 min depending on task size):
while ! grep -q '"id":"ai-review-gin-'$TS'".*codimango/ai-review.completed' .michel_state/output; do
    sleep 10
done

# Pull the rendered review:
grep '"id":"ai-review-gin-'$TS'".*codimango/ai-review.completed' .michel_state/output \
    | jq -r '.output_tail | join("\n")'
```

### Behaviour notes

- **Sandbox routing.** ai-review run *inside* a Claude Code session crashes with `sandbox-exec: sandbox_apply: Operation not permitted`; queue it through Michel instead.
- **Single shot.** Unlike `codimango/run`, this isn't a long polling lifecycle — it's a one-process subprocess that returns when the review is done.
- **Skill names matter.** Use `review-task-swebench-v2` for SWE-bench-pro tasks, `review-task-tbench-v2` for T-bench tasks. Wrong skill produces useless output.
- **Output capture.** The full review markdown is in the `output_tail` array (last 400 merged stdout+stderr lines). For very long reviews, consider tailing the codimango stderr directly or increasing `tail_lines` in the handler.
