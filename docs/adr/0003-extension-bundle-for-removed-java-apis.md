# Give removed Java APIs back with one extension bundle

Many target bundles use JAXB, CORBA or SOAP without an import, because Java 8 gave these APIs to each bundle. Java 21 does not have them, and an added bundle is not sufficient without an import. The upgrader adds an extension bundle to the application: a fragment of the system bundle (`Fragment-Host: system.bundle; extension:=framework`) that has the jars of these APIs. The target bundles do not change.

The alternatives were:

- The option `-Xbootclasspath/a:`. It also works, but each start file needs it, and a relative path depends on the folder of the start. If Java does not find a jar, there is no message until the code uses it.
- An import in the manifest of each target bundle, or one fragment for each target bundle. This makes many private copies or many new bundles to maintain.

## Consequences

- An application has one source for each removed API. If a target bundle in use needs the API without an import, the bundles of the application import it from the system bundle, and not from a normal bundle. With two sources, bundles that exchange JAXB objects fail with `LinkageError`. If no target bundle needs this, the upgrader adds a normal bundle with the API.
- Equinox must have `osgi.parentClassloader=fwk`. Without it, a bundle without an import does not get the classes. With it, each bundle can probably also get other classes of the framework without an import. This is not tested.
- A product has two properties in its `config.ini`: `osgi.framework.extensions` and `osgi.parentClassloader`. A launch configuration must select the extension bundle and have `-Dosgi.parentClassloader=fwk` in its VM arguments.
- Tests on macOS with Java 21 passed for a product of Tycho 4.0.13 and for starts from Eclipse. Windows is not tested. Ticket 09 has the versions and the results.
