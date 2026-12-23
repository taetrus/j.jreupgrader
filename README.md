# JRE Upgrader

This tool moves Java 8 OSGi applications with Swing user interfaces to Java 21. It is for applications that developers build with Eclipse PDE or with Maven Tycho.

The tool is not complete. The engine has no commands yet: it only prints its usage. The plan is in `.scratch/jreupgrader-v1/spec.md`.

| Folder | Contents |
|---|---|
| `engine/` | The command-line program, one jar |
| `pde2tycho/` | A tool that reads Eclipse workspaces and generates Tycho builds. The engine jar contains it. |
| `agent-sdk-test/` | A separate npm program that tests if a model works with the Claude Agent SDK. See its [README](agent-sdk-test/README.md). |

## Build

You must have JDK 21. Set `JAVA_HOME` to its path. With an older JDK, the build stops with the message `release version 21 not supported`. You do not have to install Maven, because the Maven Wrapper downloads Maven 3.9.16.

Run this command in the root folder of the repository:

```sh
./mvnw verify
```

On Windows, use `mvnw.cmd verify` (not tested).

The command builds and tests all Java modules. The result is `engine/target/jreupgrader.jar`. To run the jar, you need only JDK 21. Make sure that the `java` on the `PATH` is from JDK 21:

```sh
java -jar engine/target/jreupgrader.jar --help
```

| Exit code | Meaning |
|---|---|
| 0 | Success |
| 1 | Failure. No command can fail yet. |
| 2 | Incorrect use, for example no command |

## Build through a repository mirror

Two downloads must use the mirror: Maven itself, and the packages that the build needs.

1. Set the environment variable `MVNW_REPOURL` to the address of the mirror. The Maven Wrapper then downloads Maven from there:

   ```sh
   export MVNW_REPOURL=https://repo.example.com/repository/maven-group
   ```

   In the Windows command prompt, use `set MVNW_REPOURL=...` (not tested).

2. Add the mirror to the file `.m2/settings.xml` in your home folder:

   ```xml
   <settings>
     <mirrors>
       <mirror>
         <id>mirror</id>
         <mirrorOf>*</mirrorOf>
         <url>https://repo.example.com/repository/maven-group</url>
       </mirror>
     </mirrors>
   </settings>
   ```

3. Run `./mvnw verify`.

For the npm packages of the Agent SDK test, see its [README](agent-sdk-test/README.md#packages).

## Tested and not tested

- Tested on macOS with JDK 21.0.13.1.
- Tested with a local mirror and an empty Maven repository. All downloads used the mirror. The mirror had access to the public repository.
- A checkout with Windows line endings: tested on macOS.
- Windows: not tested.
- A mirror without access to the public repository, or with a login: not tested.
