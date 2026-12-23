# 08: Agent SDK test

**What to build:** A maintainer runs one command and learns if the Claude Agent SDK works with the model that Claude Code is configured for. This tests the riskiest assumption in the spec: that a weaker model can handle a leftover in a short session. It is a small separate program and not part of the final tool.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

**Spec:** user stories 46, 47, 53 and 76, and ADR 0001

- [ ] The command uses the existing Claude Code configuration, including a configured gateway and model. It does not ask for or store a key.
- [ ] It works in a temporary folder with a small Java file that does not compile on Java 21 because a package is missing.
- [ ] It gives a separate result for each step: the session starts, the model reads the file, the model edits the file, the edit is correct, and the model returns a structured answer.
- [ ] The command itself checks the edit. It does not trust what the model says.
- [ ] A session has a time limit and a turn limit, so that a weak model cannot run forever.
- [ ] A test proves that the session cannot change a file outside the temporary folder.
- [ ] The result shows the configured model name, the duration and the number of turns. It shows no key and no gateway address, so that it can be shared.
- [ ] It repeats the task several times and gives the number of successes, because one success is not proof.
- [ ] A failure gives a clear message and exit code 1.
- [ ] It runs here with Claude, and with the local `gpt-oss-20b` as an example of a weaker model. Both results are recorded in this ticket. A failure of the weaker model is a valid result.
- [ ] The packages come from the configured npm registry. The README says how to run the test, and marks Windows as "not tested".
