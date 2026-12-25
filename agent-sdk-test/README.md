# Agent SDK test

This test shows if the Claude Agent SDK works with the model that Claude Code uses on your computer. It is a small separate program. It is not part of the upgrader.

The test gives a Java file with one leftover to the model. The file does not compile on Java 21, because the package `javax.xml.bind` is missing. The model must correct the file in one short session. The test does this five times.

## Before you start

You must have:

- Node.js 22 and npm
- JDK 21. If `JAVA_HOME` is set, it must contain the path of JDK 21. If it is not set, `javac` and `java` on the `PATH` must be from JDK 21.
- Claude Code, with a configuration that works. To check this, run `claude -p hello`.

## Run the test

1. Go to the folder `agent-sdk-test`.
2. Install the packages:

   ```sh
   npm ci
   ```

3. Start the test:

   ```sh
   npm start
   ```

You can change the number of runs and the time limit of each run in seconds:

```sh
npm start -- --runs 10 --time-limit 600
```

The defaults are 5 runs and 300 seconds. The limit of 15 turns for each run does not change.

### Packages

npm gets the packages from the registry in your npm configuration. This also applies to the addresses in `package-lock.json`.

One of the packages contains Claude Code for your operating system. It is large: 340 MB on a Mac with Apple silicon after installation. If you use a mirror, it must supply this package. For Windows, its name is `@anthropic-ai/claude-agent-sdk-win32-x64`, and the download is 169 MB.

### Configuration

The test uses your Claude Code login, or the gateway and the model in your user settings or environment variables. It does not ask for a key and does not store one.

These parts of your configuration are off during the test, because they would change the task: hooks, skills, MCP servers and `CLAUDE.md`.

To test a different model, make an empty folder and put a `settings.json` file in it. Then set `CLAUDE_CONFIG_DIR` to the path of that folder. Your usual configuration does not change. Example of a `settings.json` file for a local model server:

```json
{
  "env": {
    "ANTHROPIC_BASE_URL": "http://localhost:1234",
    "ANTHROPIC_AUTH_TOKEN": "not-a-real-key",
    "ANTHROPIC_MODEL": "openai/gpt-oss-20b"
  }
}
```

## Read the result

This is the result of one run:

```text
Model: openai/gpt-oss-20b

Run 1 of 1: success, 25 s, 3 turns
  ok      The session starts
  ok      The model reads the file
  ok      The model edits the file
  ok      The edit is correct
  ok      The model returns a structured answer

Result: 1 of 1 runs succeeded.
```

| Step | How the test checks it |
|---|---|
| The session starts | The model sends a reply that is not an error. |
| The model reads the file | Claude Code reports that it read this file. |
| The model edits the file | The test compares the file with the original. |
| The edit is correct | The test compiles the file and code that calls it for Java 21. Then it encodes and decodes one text. The result must be the same as on Java 8. |
| The model returns a structured answer | The answer has the necessary fields. |

One turn is one reply of the model. The time is the time of the session, without the check of the edit.

The result contains no key, no gateway address and no text from the model or the gateway, so that you can share it. It does contain the model name. Read the name before you share the result, because some gateways use an address or an account number as the name.

After an error, the full text of the error is in the file `last-error.txt`. Do not share that file: it can contain the gateway address.

| Exit code | Meaning |
|---|---|
| 0 | All runs succeeded. |
| 1 | One or more runs failed, or JDK 21 is missing. |
| 2 | The arguments are not correct. |

### Messages

| Message | What to do |
|---|---|
| `Claude Code did not start` | Read `last-error.txt`. If it says that a binary is missing, make sure that `npm ci` installed the package for your operating system. See [Packages](#packages). |
| `Claude Code reported an error: …` | Read `last-error.txt`. The gateway or the login caused the error. |
| `Claude Code stopped because of an error` | Read `last-error.txt`. |
| `Claude Code switched to a model that is not the configured one` | The configured model returned an error or refused the task. The run does not count as a success, because a different model replied. Read `last-error.txt`. |
| `Claude Code reported error_max_structured_output_retries` | The model did not return an answer with the necessary fields. |
| `stopped at the limit of …` | The model is too slow, or it does not finish the task. Try a longer time limit. |

## What a session can change

A session works in a temporary folder, which the test deletes after each run. The session can use only the tools that read and write files, and only in that folder. The permission rules in your settings cannot change this.

The test also runs the Java code that the model wrote. That code runs with the Java security manager, which does not let it write files or start programs.

## Change the test

```sh
npm test
npm run typecheck
```

The automatic tests use a scripted model on your computer. They do not call a real model.

## Tested and not tested

- Tested on macOS with Node.js 22.23.3, npm 10.9.9 and JDK 21.0.13.1.
- Tested with a Claude Code login (`claude-opus-5-6`) and with a local model server (`openai/gpt-oss-20b`). The results are in ticket 08.
- Tested with a local npm mirror that forwards each request to the public registry.
- Tested with a DeepSeek model on Windows 10, with Node 24.9.0 and an npm mirror: 5 of 5 runs were successful. Ticket 09 in `.scratch/jreupgrader-v1/issues` has the times.
- A mirror without access to the public registry: not tested.
