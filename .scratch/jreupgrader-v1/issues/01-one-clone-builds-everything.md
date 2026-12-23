# 01: One clone builds everything

**What to build:** A maintainer clones this repository, runs one Maven command, and gets a working engine jar with `pde2tycho` inside it. The engine has no upgrade function yet: it only prints its usage. This prepares the repository for all later engine tickets.

The source of `pde2tycho` comes from the public repository `p.osgi.ds`, and the copy here becomes the main one. The original repository does not change.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

**Spec:** user stories 75 and 79

- [ ] One command builds and tests all Java modules with JDK 21. The build uses a Maven Wrapper with a pinned Maven 3.9 version.
- [ ] All existing `pde2tycho` tests pass here. The parts that depended on their position in the original repository (its launch script and the wrapper template test) are adapted and still do their work. The template test must not pass only because it finds no file to compare.
- [ ] The `pde2tycho` commands still work from this repository.
- [ ] The MIT licence notice of `pde2tycho` is kept, with the commit that the copy came from.
- [ ] The engine jar runs with only JDK 21 installed. With no command it prints its usage. Exit codes are 0 for success, 1 for failure and 2 for incorrect use.
- [ ] Operating system files, build output and local tool state are ignored by git.
- [ ] The README says what the tool is, how to build it, and how to build it through a repository mirror. Steps that nobody ran are marked "not tested".
- [ ] Nothing in the repository names an employer, its applications or its network.
