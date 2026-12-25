# 08: Agent SDK test

**What to build:** A maintainer runs one command and learns if the Claude Agent SDK works with the model that Claude Code is configured for. This tests the riskiest assumption in the spec: that a weaker model can handle a leftover in a short session. It is a small separate program and not part of the final tool.

**Blocked by:** None (can start immediately)

**Status:** resolved

**Spec:** user stories 46, 47, 53 and 76, and ADR 0001

- [x] The command uses the existing Claude Code configuration, including a configured gateway and model. It does not ask for or store a key.
- [x] It works in a temporary folder with a small Java file that does not compile on Java 21 because a package is missing.
- [x] It gives a separate result for each step: the session starts, the model reads the file, the model edits the file, the edit is correct, and the model returns a structured answer.
- [x] The command itself checks the edit. It does not trust what the model says.
- [x] A session has a time limit and a turn limit, so that a weak model cannot run forever.
- [x] A test proves that the session cannot change a file outside the temporary folder.
- [x] The result shows the configured model name, the duration and the number of turns. It shows no key and no gateway address, so that it can be shared.
- [x] It repeats the task several times and gives the number of successes, because one success is not proof.
- [x] A failure gives a clear message and exit code 1.
- [x] It runs here with Claude, and with the local `gpt-oss-20b` as an example of a weaker model. Both results are recorded in this ticket. A failure of the weaker model is a valid result.
- [x] The packages come from the configured npm registry. The README says how to run the test, and marks Windows as "not tested".

## Comments

### 2026-12-23: result

The test is in `agent-sdk-test/`. Both models ran on macOS (Apple M4 Pro, 24 GB) with Agent SDK 0.3.357, 5 runs each, at the same time.

| Model | Successes | Time per run | Turns per run |
|---|---|---|---|
| `claude-opus-5-6` | 5 of 5 | 30 to 39 s | 3 |
| `openai/gpt-oss-20b` in LM Studio, context of 32768 tokens | 5 of 5 | 45 to 146 s | 5 to 15 |

An earlier version of the task, with the Java file in the default package, gave 5 of 5 for Claude and 4 of 5 for `gpt-oss-20b`. In the failed run the model returned a structured answer, but its file did not compile. The command found this.

Conclusion: a weaker model can handle a small leftover in a short session, but not each time. Thus the verification and the three tries in ADR 0001 are necessary. One run of `gpt-oss-20b` used all 15 turns, so a lower turn limit is not safe for such a model.

### 2026-12-23: facts for the tickets about model sessions

Tests with a scripted model showed these facts:

- Permission rules in the user settings can let a session write outside its folder. A `PreToolUse` hook that refuses the call stops this.
- `disableAllHooks` stops the user's hooks, but not the hooks that the program gives to the SDK.
- With `fallbackModel` in the user settings, Claude Code changes to a different model when the configured model fails. The session then looks successful.
- Claude Code also asks the configured model for a session title, two times per session. `CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1` stops this.
- The text of an SDK error contains the reply of the gateway, which can include its address.
- Claude Code tries a failed request 10 more times by default. `CLAUDE_CODE_MAX_RETRIES` changes this.

Not tested: a mirror without access to the public registry. Ticket 09 has the result for Windows and DeepSeek.
