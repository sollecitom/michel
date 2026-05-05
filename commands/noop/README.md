# `noop` command

A heartbeat. Acknowledges the command and returns. Useful for confirming Michel is alive and processing input.

## Payload

Any JSON object. The full payload is echoed back in the ack event.

```jsonc
{ "id": "hb-1", "type": "noop" }                  // minimal
{ "id": "hb-1", "type": "noop", "echo_me": 42 }   // any other fields are echoed back
```

## Events

| Event | When | Payload fields |
|---|---|---|
| `noop.ack` | Once, after the command is received. | `echo` — the original command JSON |

## Example

```bash
echo '{"id":"hb-1","type":"noop"}' >> .michel_state/input

# expected event in .michel_state/output within ~5 sec:
# {"ts":"...","id":"hb-1","type":"noop.ack","echo":{"id":"hb-1","type":"noop"}}
```
