# `control/*` command family

Always-responsive control plane. Runs on a dedicated executor so cancel/list requests never queue behind heavy work (codimango trials, gradle builds).

## `control/cancel`

```jsonc
{"id":"c1","type":"control/cancel","target_id":"<id-of-in-flight-command>"}
```

Calls `.cancel(true)` on the target command's `CompletableFuture`, which interrupts the handler's virtual thread. The handler's `Thread.sleep` / `proc.waitFor` poll loops exit on `InterruptedException`; ProcessRegistry-tracked subprocesses are destroyed by the handler's finally block; a `<target-type>.cancelled` event lands in the output log.

**Events:**
- `control/cancel.requested` — `{target_id, type, cancelled, reason}`. `cancelled=true` means the future accepted the cancellation.
- `control/cancel.error` — target not in flight (already completed, never existed, or this isn't the Michel that ran it).

## `control/list_inflight`

```jsonc
{"id":"l1","type":"control/list_inflight"}
```

**Events:**
- `control/list_inflight.snapshot` — `{inflight: [{id, type}]}`. Empty array if nothing is running.

Useful as a pre-check before `control/cancel`.

## Why a dedicated executor

Long-running handlers (`codimango/run` k=5 = ~25 min) run on per-namespace pools. Without a dedicated control executor, a `cancel` queued behind two in-flight codimango trials would wait 25+ minutes. The `control` executor is fixed-size 1 (only ever serializes among themselves), and cancel/list are both fast (microseconds for cancel, milliseconds for list).

## Design notes

- **Cancellation is cooperative.** The handler's poll loop checks for interrupts (via `Thread.sleep` throwing `InterruptedException` or `proc.waitFor` returning early when the process dies). A handler that ignores interrupts can't be cancelled this way.
- **`cancel(true)` semantics.** The `CompletableFuture` becomes cancelled state; `whenComplete` still fires (so the InFlightRegistry de-registers correctly).
- **Subprocess cleanup.** Long-running handlers register subprocesses with the shared `ProcessRegistry` and unregister in a finally block. Cancel propagates the interrupt → finally fires → subprocess gets a SIGTERM via the handler's own destroy call (or via the JVM-shutdown-hook fallback).
