# `just/run` command

Runs the [`just`](https://github.com/casey/just) task runner in a working directory specified by the command. Each invocation is self-contained.

## Payload

```jsonc
{
  "id": "swiss-build",
  "type": "just",
  "cwd": "/abs/path/to/project",          // REQUIRED — absolute path to where just runs
  "subfolder": "swissknife",              // optional; appended onto cwd
  "args": ["build"],                      // REQUIRED; recipe + args, passed verbatim to just
  "just": "just",                         // optional; binary name (PATH-resolved) or absolute path. Default `just`.
  "timeout_sec": 1800                     // optional, 1..7200, default 1800
}
```

The `just` binary is resolved via `$PATH` plus a few common locations (`/opt/homebrew/bin`, `/usr/local/bin`, `/usr/bin`, `/bin`). Pass an absolute path in the `just` field to bypass lookup.

## Events

| Event | When | Payload fields |
|---|---|---|
| `just.starting`  | After validation, before exec. | `cwd`, `argv`, `timeout_sec` |
| `just.started`   | Once, after the child process is spawned. | `pid` |
| `just.completed` | Process finished or timed out. | `duration_sec`, `timed_out`, `exit_code` (or `"killed"`), `output_tail_lines`, `output_tail` (last 200 merged stdout/stderr lines) |
| `just.error`     | Validation failure: missing/invalid `cwd`, empty `args`, just binary not found. | `error` |

## Example

```bash
echo '{"id":"build","type":"just/run","cwd":"/Users/me/proj","args":["test"]}' \
    >> .michel_state/input

# wait for the matching just.completed event:
grep '"id":"build".*just.completed' .michel_state/output
```

## Installing `just`

```bash
brew install just              # macOS
sudo apt-get install just      # Debian/Ubuntu
```

See https://github.com/casey/just#installation for other platforms. The `install_dependencies.sh` script at the repo root handles this automatically.
