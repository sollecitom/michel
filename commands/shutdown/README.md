# `shutdown/now` command

Stops the Michel main loop cleanly. The only built-in handler that returns `HandlerResult.Stop`.

Use this when you want to take Michel down without sending a signal — handy for automated pipelines that need to stop and restart Michel between phases.

## Payload

No fields required.

```jsonc
{ "type": "shutdown/now" }                  // id optional
{ "id": "stop-x", "type": "shutdown/now" }  // with id (so you can confirm in the output log)
```

## Events

| Event | When | Payload fields |
|---|---|---|
| `michel.stopping` | Once, before the loop exits. | `reason` — `"shutdown command"` |

After this event, Michel exits the run loop. Any in-flight handler invocation completes first (handlers are run synchronously today). The JVM shutdown hook may emit a second `michel.stopping` with `reason: "JVM shutdown hook"` immediately after.

## Example

```bash
echo '{"type":"shutdown/now"}' >> .michel_state/input
# Michel exits within ~5 sec; run ./start.sh again to restart from a fresh cursor position.
```
