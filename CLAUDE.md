# j.jreupgrader

A helper that converts Java 8 OSGi applications to modern Java versions such as 21.

## Build

- `./mvnw verify` builds and tests all Java modules with JDK 21. Tests with the name `*IT` start the packaged engine jar, or Java 21 with each option in the list of JVM options.
- `./mvnw -B verify -Dtest=CheckTest,MainTest -Dsurefire.failIfNoSpecifiedTests=false -DskipITs` runs single test classes. Without the second option, the build fails in the module that does not have them.
- After a change to the readiness check, run `engine/tools/CheckRealBundles.java`. It finds false alarms that the tests do not show. The README has the command.
- `agent-sdk-test/` is a separate npm program. See its README.
- The Maven Wrapper in the root folder and the templates in `pde2tycho/src/main/resources/templates/wrapper` must be the same. A test compares them.

## Private names

Use neutral names for employers, real applications, hosts and people, in files and in commit messages. The same is true for GitHub issues, which the hooks do not see. Git hooks search for the words in `.git/info/private-words`, but that list cannot have every name. The README has the setup.

## Workflow

This repo is a trial of mattpocock-skills. Superpowers is off here.

- For a new feature, use `/grill-with-docs` in place of plan mode.
- After the commit of a ticket, ask me to push `master`. Only the build on GitHub tests Windows, and a late push hides which ticket broke it.
- I forget which skills exist. You cannot start the ones below, so at the right moment give me the exact command to type, in one line:
  - new idea or feature: `/grill-with-docs`
  - design settled: `/implement` if it fits in one session, otherwise `/to-spec` and then `/to-tickets`
  - next ticket: `/clear`, and then `/mattpocock-skills:implement #<issue number>`. Each ticket has its own session.
  - feature finished, or the session went badly: `/retro`
  - work moves to another machine, repo or agent: `/handoff`
  - not sure: `/ask-matt`
- When a skill tells you to call the Skill tool with "code-review", call `mattpocock-skills:code-review`. The bare name is Claude Code's own review skill.

## Agent skills

### Issue tracker

Issues are GitHub issues in `taetrus/j.jreupgrader`, which is public. Before you read, create or comment on one, read `docs/agents/issue-tracker.md`. It has the check for private words, and says where the older tickets and the spec are.

### Triage labels

The five default roles, each label equal to its role name. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
