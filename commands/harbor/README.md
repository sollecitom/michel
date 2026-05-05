# `harbor` command

Invokes the [`harbor`](https://github.com/Anthropic/harbor) CLI to run a benchmark trial. The most complex built-in handler — it spawns harbor, waits for it to create a `<root>/jobs/<run_dir>/` directory, polls per-trial completion, and parses the aggregate verdict from harbor's output files.

Each invocation is self-contained: the `root` field on the command tells harbor where to operate. Different commands can target different project roots; Michel holds no global "harbor home".

## Payload

```jsonc
{
  "id": "verify-x",
  "type": "harbor",
  "root": "/abs/path/to/project",         // REQUIRED — where the harbor binary runs (must be a directory)
  "task": "instance-name",                // REQUIRED — instance directory name under root
  "agent": "oracle",                      // optional; oracle | terminus-2 | claude-code | nop. Default `oracle`.
  "model": "openai/aws-claude-4-6-sonnet-aai", // optional; required by terminus-2/claude-code at trial time
  "k": 10,                                // optional, 1..20, default 1 — attempts per trial
  "n": 10,                                // optional, 1..20, default 1 — concurrent trials inside one harbor invocation
  "force_build": true,                    // optional; synthesize --config to rebuild the docker image
  "agent_kwargs": {                       // optional; passed as --ak <key>=<value>
    "max_tokens": "8192"
  }
}
```

## Events

| Event | When | Payload fields |
|---|---|---|
| `harbor.run_starting`  | After validation, before harbor is spawned. | `root`, `argv` |
| `harbor.run_started`   | Once harbor creates the run directory. | `pid`, `run_dir` (relative to `root`) |
| `harbor.run_progress`  | Each time the count of completed trials changes. | `trials_done`, `trials_total`, `elapsed_sec` |
| `harbor.run_completed` | All trials finished + harbor exited. | `duration_sec`, `harbor_exit`, `n_trials`, `n_errors`, `agent_eval`, `metrics`, `pass_at_k`, `reward_stats`, `exception_stats`, `trials[]` (per-trial: `reward`, `episodes`, `fail_to_pass_passed/total`, `pass_to_pass_passed/total`, `started_at`, `finished_at`, `exception_class`) |
| `harbor.error`         | Validation failure or harbor crashed before creating the run dir. | `error` |
| `harbor.warn`          | Non-fatal issue (harbor still alive after grace period, etc.). | `warn` |

## Verifying a result

The headline number is `metrics[0].mean` from the `harbor.run_completed` event:

```bash
echo '{"id":"verify","type":"harbor/run","root":"/path","task":"foo","k":10,"n":10}' \
    >> .michel_state/input

# Wait for completion (~minutes):
while ! grep -q '"id":"verify".*harbor.run_completed' .michel_state/output; do
    sleep 30
done

# Extract the mean reward:
grep '"id":"verify".*harbor.run_completed' .michel_state/output \
    | jq '.metrics[0].mean'
```

## Behaviour notes

- **Harbor lifecycle is long.** A `k=10, n=10` sweep can take 30+ minutes depending on the agent + task. Plan for it: don't stack many harbor commands in the input log without considering the wall-clock cost.
- **Sequential, not concurrent.** Multiple queued harbor commands run one at a time. Use harbor's own `n` field for concurrency *within* one invocation.
- **`force_build` writes a config file** at `/tmp/michel_harbor_force_build.json`. If you queue concurrent harbor processes outside Michel, they could race on this file — Michel's sequential dispatch sidesteps the issue.
- **The `task` directory must exist under `root`.** Validation rejects missing or `../`-style paths.
- **`model` is optional but required by certain agents at trial time.** Michel doesn't enforce it — harbor itself rejects unset model with the appropriate agents.
