# The tool is in charge, and a model handles one leftover at a time

The upgrader scans, plans, applies rules and verifies with fixed code. It starts a short Claude Code session, through the Claude Agent SDK, only for a leftover: one problem that no rule fixed. The alternative was an agent that drives the whole upgrade and calls tools, as the `pde2tycho` skill does.

We chose this because the upgrader must also work with weaker models, such as DeepSeek, and small separate tasks are safer for them than one long session. Fixed code also gives the same result each time, and the upgrade still works, with more manual steps, when no model is available.

## Consequences

- Each run uses one model: the model that Claude Code is configured for. The upgrader does not route between models.
- A model gets three tries for a leftover. A fix that passes verification becomes one commit. If all tries fail, the change is reverted and the leftover becomes a manual step.
- Anthropic does not officially support Claude Code with other models. The Agent SDK test in `agent-sdk-test/` worked with a local model, `openai/gpt-oss-20b`. DeepSeek is not tested yet.
