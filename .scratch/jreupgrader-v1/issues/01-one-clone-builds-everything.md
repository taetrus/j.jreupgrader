# 01: One clone builds everything

**What to build:** A maintainer clones this repository, runs one Maven command, and gets a working engine jar with `pde2tycho` inside it. The engine has no upgrade function yet: it only prints its usage. This prepares the repository for all later engine tickets.

The source of `pde2tycho` comes from the public repository `p.osgi.ds`, and the copy here becomes the main one. The original repository does not change.

**Blocked by:** None (can start immediately)

**Status:** resolved

**Spec:** user stories 75 and 79

- [x] One command builds and tests all Java modules with JDK 21. The build uses a Maven Wrapper with a pinned Maven 3.9 version.
- [x] All existing `pde2tycho` tests pass here. The parts that depended on their position in the original repository (its launch script and the wrapper template test) are adapted and still do their work. The template test must not pass only because it finds no file to compare.
- [x] The `pde2tycho` commands still work from this repository.
- [x] The MIT licence notice of `pde2tycho` is kept, with the commit that the copy came from.
- [x] The engine jar runs with only JDK 21 installed. With no command it prints its usage. Exit codes are 0 for success, 1 for failure and 2 for incorrect use.
- [x] Operating system files, build output and local tool state are ignored by git.
- [x] The README says what the tool is, how to build it, and how to build it through a repository mirror. Steps that nobody ran are marked "not tested".
- [x] Nothing in the repository names an employer, its applications or its network.

## Comments

### 2026-12-23: result

`./mvnw verify` builds and tests the modules `pde2tycho` and `engine`. The result is `engine/target/jreupgrader.jar`. All checks ran on macOS with JDK 21.0.13.1:

- 108 tests of `pde2tycho` and 6 tests of the engine pass, also in a clean checkout and in a checkout with Windows line endings.
- The wrapper template test failed before this repository had a Maven Wrapper. Thus it does not pass without a file to compare.
- `pde2tycho` ran on the workspace of `g.greet.pde`. Its `migration.json` and its 53 generated files were the same as those of the original tool.
- A build with an empty Maven repository used only a local mirror, also for Maven itself.
- `pde2tycho.sh` works through a symbolic link to its folder, with a space in the path, with JDK 17, and with Java 8 on the `PATH` when `JAVA_HOME` is JDK 21.

Notes:

- With no command, the exit code is 2, the same as for `pde2tycho`. `--help` gives 0. No command can fail yet, so no test shows exit code 1.
- A search of all files found no private paths, addresses or host names. A search cannot recognise the name of an employer or an application.
- Not tested: Windows, and a mirror without access to the public repository or with a login.
