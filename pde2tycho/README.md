# pde2tycho

This tool reads an Eclipse workspace and generates a Maven Tycho build from it. The engine uses it. You can also use it alone:

```sh
pde2tycho/pde2tycho.sh scan <workspace> -o migration.json
pde2tycho/pde2tycho.sh generate migration.json <outdir>
```

The first run builds the tool. The tool runs with the JDK in `JAVA_HOME`, or with the `java` on the `PATH` if `JAVA_HOME` is not set. It must be JDK 17 or later. On Windows, use `pde2tycho\pde2tycho.bat` (not tested in this repository).

`migration.json` contains paths and project names of your computer. Git ignores files with this name.

The [guide](docs/pde-to-tycho-migration.md) describes the options and the generated build. Some messages of the tool name a second guide, `docs/adding-tests-to-a-tycho-project.md`. That guide is only in the [original repository](https://github.com/taetrus/p.osgi.ds/blob/f336ebf8753021501ae6fddb7915c1f3de17d3ae/docs/adding-tests-to-a-tycho-project.md), because it describes the tests there.

## Origin

This folder is a copy of `tools/pde2tycho` and `docs/pde-to-tycho-migration.md` from <https://github.com/taetrus/p.osgi.ds>, commit `f336ebf8753021501ae6fddb7915c1f3de17d3ae`. This copy is now the main one. The MIT licence notice is in [LICENSE](LICENSE), and the jars contain it.

These parts changed for this repository:

- `pom.xml` is a module of the build in the root folder, and puts the licence into the jar.
- The launch scripts use the Maven Wrapper in the root folder, and the `java` of `JAVA_HOME`. `pde2tycho.sh` also works through a symbolic link to this folder.
- The paths and links in the guide agree with this repository.
- The test that compares the wrapper templates with the Maven Wrapper in the root folder now fails if there is no wrapper. Before, it passed.
- `scan` continues if the target file, the PDE preferences, `build.properties` or a folder is damaged or not readable. Before, it stopped with exit code 1.
- `scan` finds launch files at any depth in a project, also through symbolic links. It does not search `.git`, `.metadata`, the output folders in `.classpath` or the `target` folder of a Maven build. Before, it looked only two levels deep.
- `scan` reads manifests with the rules of Equinox. Before, it refused some manifests that Eclipse accepts, for example with a line longer than 512 bytes.
- `scan` finds a target file with a space in its name. It has new warnings for a plug-in project without a usable manifest and for linked folders of Eclipse. It also warns about target files and target locations without bundles.
- The engine gets more information from a scan than `migration.json` has. Examples are the product files and the list of what the scan could not read.
- The engine can also scan the modules of a Maven build, with or without a workspace. The commands of `pde2tycho` do not do this.
