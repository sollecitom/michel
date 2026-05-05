# `codimango` command

Invokes the `codimango` CLI to run a T-Bench / SWE-bench trial.

Each invocation is self-contained: the `root` field on the command tells codimango where to operate. Different commands can target different project roots.

## Payload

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

**Use `env_passthrough` for secrets** (API keys, tokens). The values come from Michel's own process env — start Michel from a shell where those vars are exported. The `run_starting` event shows passthrough values as `<redacted>`. If a passthrough var isn't set when the command executes, Michel emits a `codimango.error` event listing the missing names and skips the spawn.

**No `n` field.** Codimango has no `--n-concurrent` flag — trials run sequentially within one invocation. For parallelism, queue multiple `codimango` commands (Michel processes them sequentially; for true parallelism run multiple Michel processes or fall back to invoking codimango directly in separate shells).

## Events

| Event | When | Payload fields |
|---|---|---|
| `codimango.run_starting`  | After validation, before codimango is spawned. | `root`, `argv` |
| `codimango.run_started`   | Once codimango creates the run directory. | `pid`, `run_dir` (relative to `root`) |
| `codimango.run_progress`  | Each time the count of completed trials changes. | `trials_done`, `trials_total`, `elapsed_sec` |
| `codimango.run_completed` | All trials finished + codimango exited. | `duration_sec`, `codimango_exit`, `n_trials`, `n_errors`, `agent_eval`, `metrics`, `pass_at_k`, `reward_stats`, `exception_stats`, `trials[]` (per-trial: `reward`, `episodes`, `fail_to_pass_passed/total`, `pass_to_pass_passed/total`, `started_at`, `finished_at`, `exception_class`) |
| `codimango.error`         | Validation failure or codimango crashed before creating the run dir. | `error` |
| `codimango.warn`          | Non-fatal issue (codimango still alive after grace period, etc.). | `warn` |

## Verifying a result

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

## Behaviour notes

- **Codimango lifecycle is long.** A `k=5` Avocado sweep can take 30+ minutes. Plan for it.
- **Sequential trials inside one invocation.** Codimango has no concurrency knob — trials run one at a time within a single process.
- **Sequential commands across Michel.** Multiple queued codimango commands run one at a time, same as harbor.
- **The `task` directory must exist under `root`.** Validation rejects missing or `../`-style paths.
- **`model` is optional but required by certain agents at trial time.** Michel doesn't enforce it — codimango itself rejects unset model with the appropriate agents.
- **Avocado model name drift.** The current confirmed name is `meta/avocado_dvsc_tester`; the prior `meta/avocado_metacode_rc` errors out. Verify before each session.
