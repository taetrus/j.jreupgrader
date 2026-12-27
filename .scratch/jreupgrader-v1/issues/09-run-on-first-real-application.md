# 09: Run both on the first real application

**What to build:** The developer builds the tool on the network where the first real application is, and runs the readiness check and the Agent SDK test there. The results decide what goes into the quirks application and whether the model part of the design is possible.

Only the developer can do this ticket.

**Blocked by:** 07 (Summary that is safe to share), 08 (Agent SDK test)

**Status:** resolved

**Spec:** build order step 2

- [x] Find out if the network can download private GitHub repositories. If it can, create a private repository. If it cannot, create a public one.
- [x] Before the first push, check that nothing in the repository names an employer, its applications or its network.
- [x] Download and build the tool with Maven and npm packages from the mirrors. Record each problem.
- [x] Run the readiness check on one real application on Windows 10.
- [x] Compare the full report with what you know about the application. Record false and missing findings in general words.
- [x] Run the Agent SDK test with the model that is configured there.
- [x] Read the summary completely, decide if it can be shared, and bring it back if it can.
- [x] Record these under a `## Comments` heading in this ticket: the summary, the Agent SDK result, the Equinox version, and other quirks that you know about. Do not record private names.
- [x] Update the spec with the results. Then make the tickets for build steps 3 to 6 from the spec.

## Comments

### 2026-12-25: result

Environment: Windows 10, JDK 21.0.2 (Temurin), Maven 3.9.16, Node 24.9.0, npm 11.6.0.

Repository:

- The network cannot download private GitHub repositories. The repository is public.
- A search of the tracked files for employer, application and network names found none. The only account name in the files is the public GitHub account in the links of `pde2tycho`.

Build through the mirrors:

- Maven used the configured mirror for all plugins and dependencies. `mvn -B verify -DskipITs` built both modules and ran 327 unit tests: 0 failures, 7 skipped.
- `mvnw.cmd` could not run: its distribution URL is `repo.maven.apache.org`, which the network blocks. The installed Maven 3.9.16, the same version as the wrapper, worked. `MVNW_REPOURL` was not tested.
- `mvn -B verify` with the integration tests fails one of the three tests of `JvmOptionListIT` on JDK 21.0.2. Seven options give a warning on 21.0.2 where the list expects that Java refuses them. The list was verified on 21.0.13.1. `EngineJarIT` (5 tests) passed. Thus the failure comes from the JDK version, not from the code.
- `npm ci` in `agent-sdk-test/` installed 136 packages from the configured npm mirror in 85 s. npm prints warnings about unknown keys in the user configuration. They do not stop the install.

Agent SDK test:

- Model: `DeepSeek-V4.1-Flash-1214` (the model configured for Claude Code in this environment).
- Result: 5 of 5 runs succeeded. Times: 31, 51, 111, 33 and 60 s. Turns: 4, 4, 3, 3 and 5.
- All five steps passed in each run. The README marks DeepSeek and Windows as not tested; this result is on Windows 10.

Readiness check on the first real application:

- Tycho application, Tycho 4.0.13 (known to build for Java 21), Equinox 3.10.102.v20160118-1700.
- 26 bundles, all JavaSE-1.8. 547 target-platform bundles (69 known public vendors, 478 other). 3 projects that are not bundles. 1 way to start: the product file.
- Windows 10, JDK 21.0.2. The check took 49.7 s and exited with 0.
- Findings: 73 that block the upgrade, 170 that need a change, 76 for information.
- The summary was read completely. It has only counts, names of public vendors, JDK APIs and JVM options. It has no name of the application, its bundles, its files or its computers. It can be shared.

### Comparison with what we know about the application

Correct and expected:

- Equinox 3.10.102 is below 3.13.0, the lowest version that works on Java 21. The check also warns, correctly, that the option `-Djava.security.manager=allow` needs Equinox 3.16.300 or later because 8 third-party bundles set a security manager.
- All 26 bundles declare JavaSE-1.8. Tycho 4.0.13 is known to build for Java 21.
- Removed JDK APIs in 4 application bundles that embed third-party jars: SOAP (`javax.xml.soap`), `sun.audio` and `Component.getPeer` (media jar), `Component.getPeer` (JNA platform), `sun.misc.Unsafe.defineClass` (objenesis).
- JAXB, activation and transaction packages are not in Java 21: `api-not-imported` in 4 application bundles and 84 third-party bundles; `api-provided` for the JAXB packages present in the target platform. This matches the known use of the JDK-bundled JAXB.
- CORBA removals in 50 target-platform bundles match the known use of CORBA.
- Blocked JDK internals (33 findings), script engine (2 bundles, 6 unknown), methods that always fail (27), default charset (7 findings) and locale data (19 findings) are consistent with a large Java 8 Swing application.
- 60 source files in 3 application bundles are not valid UTF-8 while the build declares UTF-8.
- One bundle of the target platform has no compiled classes, so the check could not search there.
- One application bundle has a linked folder (`plugins`) that points into the untracked runtime tree; the check reports it as unreadable. The pomless/nested module layout was read correctly: all 26 bundles and 3 other projects were found.
- The tracked start files (product file and two launcher scripts) use only `-noverify`, which Java 21 starts with and warns about. No tracked start file has an option that Java 21 refuses.

False or noisy findings:

- All 18 `jvm-option-refused` findings are in untracked runtime and packaged-install folders outside the Maven modules (a runtime folder and two install packages). The same 6 files appear 3 times. The tracked start files have none.
- 24 of the 27 `jvm-option-warning` findings are also in those untracked copies; only 3 are in tracked modules (the product file and two scripts).
- The 3 `unreadable-start-file` findings are the same zero-byte launch file in the runtime folder and its two package copies.
- The check scans untracked folders at the root that are not Maven modules and treats their copies as separate projects. This creates duplicates and noise. It should limit start-file findings to the modules (or skip untracked/build-install folders); how it should know them is a question for the quirks application and the rules.
- Target-platform findings include packages for other operating systems (`apple.laf`, `com.apple.laf`, `sun.awt.windows`, ...) from vendored jars. The target declares only `win32/win32/x86_64`. Whether these bundles are selected on Windows was not verified; they may be noise.
- `script-engine-unknown` includes JavaFX's `FXMLLoader` from an embedded JavaFX jar; whether the application starts a script was not verified.

Missing or under-reported:

- The 60 non-UTF-8 source files with an explicit UTF-8 encoding are only "information" (`source-not-utf8`). The tested facts say Tycho/ecj does not stop on such files and writes U+FFFD into the compiled text. For a Tycho build these files should probably be a change, not only information.
- Start scripts are not in "Ways to start" (documented limit). The application has launcher scripts next to the product.
- The bundled Java 8 JRE and the runtime tree are not analyzed (documented limit). They remain manual steps.
- The check does not inspect the JRE that the start scripts use or the options that a program adds at start (documented limits).

Conclusion for the next steps: the first real application is a heavy Tycho application with many third-party target bundles. Equinox must be updated first. The target platform (JAXB, CORBA, JDK internals, script engine) and the jars embedded in bundles (SOAP, media, JNA, objenesis) are the largest groups. Source encoding and the untracked-copy noise are the first quirks for the quirks application.

### Tests on macOS after this result

**Start files outside the modules.** We put a `runtime` folder and an `install` folder with start files into a copy of a small Tycho application. The check reported all of these files. The cause is `notOfTheBuild` in `ReadinessCheck.java`: it uses the nearest folder with a `pom.xml`. For a folder without its own `pom.xml`, this is the root folder of the build. Ticket 11 corrected this error: the check reads only the start files that git tracks, and the launch configurations in `.metadata`.

**JavaFX.** We put `jfxrt.jar` from a Java 8 runtime with JavaFX (Zulu 8.0.514) into a test bundle. For three packages, the summary above has exactly two times the number of uses:

| Package | One `jfxrt.jar` | Summary |
|---|---|---|
| `sun.reflect.misc` | 41 | 82 |
| `java.awt.dnd` | 2 | 4 |
| `java.awt.dnd.peer` | 3 | 6 |

Thus the target platform probably has JavaFX 8 two times. JavaFX also uses `sun.util.logging`, `SharedSecrets` and `JavaSecurityAccess`. It does not explain `sun.misc.URLClassPath`, `sun.net.ProgressMonitor`, `SecurityManager.inCheck` and `com.sun.java.browser.dom`. These are typical for other code of Java itself. To find the bundle, search the full report for these names.

**JVM options with JDK 21.0.2.** The 7 options are `-XX:+PrintGC`, `-XX:+PrintGCDetails`, `-XX:RefDiscoveryPolicy=0`, `-XX:+RequireSharedSpaces`, `-XX:-RequireSharedSpaces`, `-XX:+TLABStats` and `-XX:-TLABStats`.

- The result above has the two sides in the wrong order. The list says that Java gives a warning for them. On that computer, Java did not start.
- On macOS, JDK 21.0.2 and 21.0.13.1 start with each of them and give a warning. `JvmOptionListIT` passes with both. On Windows, it passes in GitHub Actions with 21.0.13.
- The 7 options are numbers 640 to 646 of the 648 options in the list, so the test starts them at almost the same time. On the same computer, `java -XX:+PrintGC -version` alone started and gave only the warning. The other 6 options were not started alone. Thus the options are probably not the cause. A possible cause is that there was too little memory for a moment. This is not tested.
- The test did not show the output of Java. Now it does, so the next failure shows the cause.

**Source files with an explicit encoding.** Tycho 4.0.13 builds this application now with the encoding UTF-8. The compiler puts U+FFFD in place of characters that are not valid. So the current Maven build probably has this damage already, and the upgrade does not change it. We did not test this with the application.

### Test: JAXB and CORBA without a change to the bundles

The test bundle was compiled for Java 8 and has no import for JAXB or CORBA. It writes and reads XML with JAXB, and makes an `ORB`, a `TypeCode` and an `Any`. The Eclipse launcher 1.5.700 started it on macOS.

| Java | Equinox | Extra option | JAXB | CORBA |
|---|---|---|---|---|
| 8 | 3.10.101, 3.13.0, 3.17.200 | none | works | works |
| 21 | 3.17.200 | none | class not found | class not found |
| 21 | 3.17.200, 3.24.300 | `-Xbootclasspath/a:` with the jars of JAXB 2.3 and GlassFish CORBA 4.2.5 | works | works |

- Without the launcher, a bundle does not find such a class, also on Java 8. If you start the Equinox jar directly, Equinox sets `osgi.compatibility.bootdelegation` to `false`.
- Not tested: Windows, Equinox 3.10.102, and a CORBA call to another process. The next section has the test of `javax.xml.soap` and of a bundle that imports JAXB from another bundle.

### Test: JAXB from two places

Two bundles exchange JAXB objects on Java 21.0.13.1. Bundle L is compiled for Java 8 and has no import for JAXB. Bundle A is compiled for Java 21 and imports `javax.xml.bind`. The jars of JAXB (jaxb-api 2.3.1, jaxb-impl 2.3.9, javax.activation 1.2.0) are on the boot class path with `-Xbootclasspath/a:`. The Eclipse launcher 1.5.700 started Equinox 3.17.200 on macOS.

| A gets JAXB from | L and A alone | JAXB objects between L and A |
|---|---|---|
| a bundle that has JAXB | work | `LinkageError`, and A does not catch the `JAXBException` of L |
| the system bundle, with `org.osgi.framework.system.packages.extra` in `config.ini` | work | work |

- On Java 8 without the option, the result is the same: it works if A gets JAXB from Java, and it fails if A gets JAXB from a bundle.
- If the system bundle and another bundle export the package, an import without a version gets the system bundle. An import with a version range gets the other bundle, unless the property also gives a version, for example `javax.xml.bind;version="2.3"`. The result was the same in 5 of 5 runs.
- jaxb-impl 2.3.3 on the boot class path fails on Java 21 with a `NullPointerException`, because `Unsafe.defineClass` is gone. It works with `-Dcom.sun.xml.bind.v2.bytecode.ClassTailor.noOptimize=true`. jaxb-impl 2.3.9 works without this option.
- A SOAP message with an attachment works from the boot class path, in a bundle without an import (saaj-impl 1.5.3, javax.xml.soap-api 1.4.0, stax-ex 1.8.3, mimepull 1.9.15).
- Not tested: Windows, the native launcher, other Equinox versions, a start from Eclipse, and CORBA together with an import.

### Test: extension bundle in place of the boot class path

An extension bundle is a fragment with `Fragment-Host: system.bundle; extension:=framework`. It has the classes of the APIs and exports their packages. The bundles L and A are the same as in the test before. All tests are on macOS with Java 21.0.13.1 and Equinox 3.17.200.

Problems with `-Xbootclasspath/a:`:

- With the command `java`, a relative path starts at the working directory. If the jar is not there, Java gives no message at the start. The first use gives `NoClassDefFoundError`.
- The native launcher 1.2.800 changes to the folder `Contents/MacOS` first. A path from there worked from 4 different folders.

Results with the extension bundle:

| Start | Settings | Result |
|---|---|---|
| Launcher 1.5.700, from a different folder | `osgi.framework.extensions` and `osgi.parentClassloader=fwk` in `config.ini` | JAXB, CORBA and SOAP work without an import. L and A exchange JAXB objects. The same with Equinox 3.24.300. |
| The same | without `osgi.parentClassloader=fwk` | L fails with `NoClassDefFoundError` |
| Product of Tycho 4.0.13, native launcher on macOS | the two properties in the `.product` file, with `osgi.framework.extensions=jaxb.impl.ext` (the symbolic name) or `reference:file:jaxb.impl.ext_1.0.0.jar` | works, and the bundle is in `plugins` next to Equinox |
| PDE 3.13.600, OSGi Framework and Eclipse Application | the extension bundle is selected, and `-Dosgi.parentClassloader=fwk` is a VM argument | works, also if the bundles are in different folders |
| PDE 3.13.600 | nothing is set | L fails with `NoClassDefFoundError` |
| PDE 3.13.600, OSGi Framework | a template for `config.ini` | PDE ignores it, so L fails |

- A bundle of the application with `JavaSE-21` and an import for `javax.xml.bind` compiles with Tycho 4.0.13 (Maven 3.9.16) against the extension bundle. Without a bundle that exports the package, the build stops with `Missing requirement`.
- CORBA 4.2.5 in an extension bundle needs `gmbal-api-only` 4.0.3. With the full `gmbal` 4.0.3, it fails with `UnsupportedOperationException`.
- Not tested: the product for Windows (it was built, but not started), a product with `org.eclipse.equinox.simpleconfigurator`, a start from the Eclipse window, a target platform from Maven in Eclipse, JAX-WS, and one extension bundle with all APIs together. Packages without a version in the extension bundle were also not tested here. Ticket 15 has a small test of them.

### Not complete

The developer decided on 2026-12-27 about the results that did not agree with the design. The spec has the decisions under "First real application". Tickets 10 to 15 are for the corrections of the readiness check. The tickets for the later build steps do not exist yet.

### Summary to share

```text
Summary of the readiness check

Read this file completely before you share it. You decide if you can share it.
It must have no name of your application, its bundles, code, files, users or computers.
If it has something private, do not share it. The full report is always private.

The check does not find each problem. The full report lists what is missing.

Application: Tycho application
Tycho: 4.0.13
Equinox: 3.10.102
Bundles of the application: 26 (JavaSE-1.8: 26)
Bundles of the target platform: 547 (known public vendors: 69, other bundles: 478)
Projects that are not bundles: 3
Ways to start: 1

Blocks the upgrade (73)

  equinox-too-old: 1 finding
  api-gone: 54 findings
    In 4 bundles of the application:
      javax.xml.soap (42 uses): MessageFactory, SOAPConnectionFactory, SOAPException, MimeHeaders,
          Name, SOAPBody, SOAPConnection, SOAPElement, 5 more
      sun.audio (9 uses): AudioPlayer, AudioStream, AudioData, AudioDataStream,
          ContinuousAudioDataStream
      java.awt (4 uses): Component.getPeer
      sun.misc (1 use): Unsafe.defineClass
    In 50 third-party bundles (com.sun.jna.platform 4.3.0, org.eclipse.equinox.console 1.3.0,
        48 other bundles):
      org.omg.CORBA (1249 uses): TypeCode, ORB, Any, Object, IDLType, StructMember, TCKind,
          BAD_OPERATION, 13 more
      org.omg.CORBA.portable (1087 uses): InputStream, OutputStream, Streamable, IDLEntity,
          ObjectImpl, Delegate, InvokeHandler, ResponseHandler, 3 more
      javax.xml.soap (188 uses): SOAPException, SOAPElement, Name, MimeHeaders, SOAPBody,
          SOAPMessage, SOAPPart, SOAPEnvelope, 15 more
      org.omg.PortableServer (68 uses): POA, Servant, POAHelper, POAManager
      sun.misc (48 uses): Lock, Perf, Resource, SharedSecrets, JavaSecurityAccess,
          ClassFileTransformer, ExtensionInstallationException, URLClassPath, 7 more
      java.awt (29 uses): Component.getPeer
      javax.xml.ws (21 uses): RequestWrapper, ResponseWrapper, Service, WebEndpoint,
          WebServiceClient, WebServiceException, WebServiceFeature
      sun.audio (18 uses): AudioPlayer, AudioStream, AudioData, AudioDataStream,
          ContinuousAudioDataStream
      java.lang (16 uses): SecurityManager.checkSystemClipboardAccess,
          SecurityManager.checkAwtEventQueueAccess, SecurityManager.checkMemberAccess,
          SecurityManager.checkTopLevelWindow, SecurityManager.inCheck, Compiler, Thread.stop
      sun.net (14 uses): ProgressMonitor, ProgressListener, ProgressEvent, ProgressSource,
          ProgressSource$State
      com.sun.net.ssl (13 uses): KeyManager, SSLContext, TrustManager, X509TrustManager,
          KeyManagerFactory, TrustManagerFactory
      org.omg.CosNaming.NamingContextPackage (13 uses): NotFound, AlreadyBound, CannotProceed,
          InvalidName
      javax.jws (12 uses): WebMethod, WebParam, WebResult, WebService
      org.omg.CosNaming (12 uses): NameComponent, NamingContextExt, NamingContextExtHelper,
          NamingContext, NamingContextHelper
      netscape.javascript (9 uses): JSObject.getWindow
      com.sun.java.browser.dom (8 uses): DOMAccessor, DOMServiceProvider, DOMAccessException,
          DOMAction, DOMService, DOMUnsupportedException
      java.util.jar (7 uses): Pack200, Pack200$Packer, Pack200$Unpacker
      org.omg.PortableServer.POAPackage (6 uses): ServantNotActive, WrongPolicy
      java.awt.dnd (4 uses): DropTargetContext.addNotify, DropTargetContext.removeNotify
      sun.net.spi.nameservice (4 uses): NameService, NameServiceDescriptor
      17 more
  jvm-option-refused: 18 findings
    -XX:+CMSClassUnloadingEnabled (18 uses)
    -XX:+UseConcMarkSweepGC (18 uses)
    -XX:MaxPermSize (3 uses)
    -XX:PermSize (3 uses)

Needs a change (170)

  api-not-imported: 94 findings
    In 4 bundles of the application:
      javax.xml.bind.annotation (12 uses): XmlAccessType, XmlAccessorType, XmlRootElement, XmlType
      javax.xml.bind (3 uses): JAXBException
      javax.transaction (1 use): InvalidTransactionException
    In 84 third-party bundles (84 other bundles):
      javax.xml.bind.annotation (7976 uses): XmlType, XmlAccessType, XmlAccessorType, XmlAttribute,
          XmlElement, XmlEnum, XmlElements, XmlRootElement, 17 more
      javax.xml.bind (836 uses): JAXBException, JAXBContext, Unmarshaller, JAXBElement, Marshaller,
          Element, ValidationEventHandler, DatatypeConverter, 3 more
      javax.xml.bind.annotation.adapters (285 uses): XmlJavaTypeAdapter, XmlAdapter,
          CollapsedStringAdapter, HexBinaryAdapter, XmlJavaTypeAdapters
      javax.activation (93 uses): DataHandler, DataSource, ActivationDataFlavor, DataContentHandler,
          FileDataSource, FileTypeMap
      javax.xml.bind.util (2 uses): JAXBResult, JAXBSource
      javax.transaction (1 use): InvalidTransactionException
  api-refused: 27 findings
    In 1 bundle of the application:
      java.lang (2 uses): Thread.stop
    In 26 third-party bundles (org.apache.felix.configadmin 1.8.8, 25 other bundles):
      java.lang (57 uses): Thread.stop, Thread.resume, Thread.suspend
      javax.net.ssl (3 uses): SSLSession.getPeerCertificateChain
  javascript-engine: 2 findings
    In 2 third-party bundles (2 other bundles):
      javax.script (2 uses): ScriptEngineManager
  jdk-internal-blocked: 33 findings
    In 2 bundles of the application:
      java.awt.peer (7 uses)
      sun.awt.image (2 uses)
    In 31 third-party bundles (com.sun.jna.platform 4.3.0, 30 other bundles):
      sun.util.logging (266 uses)
      com.sun.java.swing.plaf.windows (115 uses)
      sun.reflect.misc (82 uses)
      sun.awt (64 uses)
      java.awt.peer (35 uses)
      sun.swing (34 uses)
      sun.security.action (18 uses)
      com.apple.laf (15 uses)
      sun.awt.image (15 uses)
      sun.awt.windows (12 uses)
      sun.swing.plaf.synth (11 uses)
      apple.laf (9 uses)
      sun.awt.dnd (7 uses)
      sun.awt.shell (7 uses)
      sun.security.krb5 (7 uses)
      com.sun.org.apache.xerces.internal.parsers (6 uses)
      com.sun.org.apache.xpath.internal.objects (6 uses)
      java.awt.dnd.peer (6 uses)
      sun.net.www.protocol.jar (6 uses)
      sun.security.krb5.internal (6 uses)
      13 more
  security-manager-set: 8 findings
    In 8 third-party bundles (8 other bundles):
      java.lang (13 uses): System.setSecurityManager
  equinox-too-old-for-security-manager: 1 finding
  execution-environment: 1 finding
  unreadable-project: 1 finding
  unreadable-start-file: 3 findings

For information (76)

  no-classes: 1 finding
  api-provided: 6 findings
    In 6 third-party bundles (org.hibernate.core 5.2.3, org.apache.servicemix.bundles.dom4j 1.6.1,
        javax.xml.bind 2.2.0, jaxb-api 2.3.1, org.apache.servicemix.bundles.ehcache 2.4.3,
        1 other bundle):
      javax.xml.bind.annotation (532 uses): XmlType, XmlAttribute, XmlAccessType, XmlAccessorType,
          XmlElement, XmlElements, XmlEnum, XmlEnumValue, 11 more
      javax.xml.bind.annotation.adapters (36 uses): XmlJavaTypeAdapter, XmlAdapter,
          CollapsedStringAdapter
      javax.xml.bind (35 uses): JAXBElement, Element, JAXBException, JAXBContext,
          ValidationEventHandler, Unmarshaller, ValidationEvent, ValidationEventLocator, 1 more
      javax.activation (4 uses): DataHandler
      javax.transaction (1 use): InvalidTransactionException
  api-gone-handled: 6 findings
    In 6 third-party bundles (ch.qos.logback.classic 1.2.3, 5 other bundles):
      javax.xml.soap (8 uses): AttachmentPart, MimeHeaders, SOAPBody, SOAPEnvelope, SOAPException,
          SOAPHeader, SOAPMessage, SOAPPart
      sun.reflect (5 uses): Reflection
  script-engine-unknown: 6 findings
    In 6 third-party bundles (6 other bundles):
      javax.script (9 uses): ScriptEngineManager
  security-manager-used: 1 finding
    In 2 bundles of the application:
      java.lang (6 uses): SecurityManager
    In 55 third-party bundles (org.eclipse.osgi 3.10.102, org.apache.felix.configadmin 1.8.8,
        org.apache.felix.http.jetty 4.2.26, jaxb-api 2.3.1,
        org.apache.geronimo.specs.geronimo-activation_1.1_spec 1.1, javax.xml.bind 2.2.0,
        org.apache.felix.scr 2.0.10, org.apache.felix.scr 2.0.14, 13 more of public vendors,
        34 other bundles):
      java.lang (412 uses): SecurityManager
  default-charset: 7 findings
    In 6 bundles of the application:
      java.lang (85 uses): String.getBytes, new String
      java.io (10 uses): new FileWriter, new FileReader, new InputStreamReader
    In 186 third-party bundles (org.apache.felix.http.jetty 4.2.26,
        org.apache.commons.commons-io 2.8.0, org.hibernate.core 5.2.3, javassist 3.20.0,
        org.apache.servicemix.bundles.antlr 2.7.7, javax.xml 1.3.4,
        org.eclipse.equinox.console 1.3.0, org.eclipse.osgi 3.10.102, 25 more of public vendors,
        153 other bundles):
      java.io (4828 uses): new InputStreamReader, new PrintWriter, new FileReader, new FileWriter,
          new PrintStream, ByteArrayOutputStream.toString, new OutputStreamWriter
      java.lang (3175 uses): String.getBytes, new String
      java.nio.charset (330 uses): Charset.defaultCharset
      javax.xml.stream (205 uses): XMLOutputFactory.createXMLStreamWriter,
          XMLOutputFactory.createXMLEventWriter
      java.util (114 uses): new Scanner
      javax.swing (73 uses): JEditorPane.setPage, new JEditorPane, JEditorPane.read
      java.util.logging (28 uses): new FileHandler, new SocketHandler, new StreamHandler
      java.net (26 uses): URLDecoder.decode, URLEncoder.encode
  locale-data: 19 findings
    In 18 bundles of the application:
      java.lang (47 uses): String.format
      java.text (13 uses): new SimpleDateFormat, new DecimalFormat, DateFormat.getTimeInstance,
          MessageFormat.format
      java.time.format (7 uses): DateTimeFormatter.ofPattern
      java.io (6 uses): PrintStream.printf
    In 278 third-party bundles (org.apache.felix.http.jetty 4.2.26, org.hibernate.core 5.2.3,
        org.apache.commons.lang3 3.6.0, org.apache.commons.commons-beanutils 1.9.4,
        org.apache.commons.commons-io 2.8.0, com.google.gson 2.2.4,
        com.fasterxml.jackson.core.jackson-databind 2.6.3, org.jboss.logging.jboss-logging 3.3.0,
        29 more of public vendors, 241 other bundles):
      java.lang (8627 uses): String.format
      java.text (8576 uses): new SimpleDateFormat, new DecimalFormat, MessageFormat.format,
          new MessageFormat, NumberFormat.getInstance, NumberFormat.getNumberInstance,
          DateFormat.getDateInstance, DateFormat.getDateTimeInstance, 14 more
      java.io (646 uses): PrintStream.printf, PrintWriter.printf, PrintStream.format,
          PrintWriter.format
      java.util (601 uses): Scanner.nextDouble, Formatter.format, Scanner.nextInt,
          TimeZone.getDisplayName, Scanner.hasNextDouble, Scanner.nextShort,
          Calendar.getDisplayNames, Currency.getSymbol, 2 more
      java.time.format (184 uses): DateTimeFormatter.ofPattern,
          DateTimeFormatterBuilder.toFormatter, DecimalStyle.of, DateTimeFormatter.ofLocalizedTime,
          DateTimeFormatterBuilder.getLocalizedDateTimePattern, DateTimeFormatter.ofLocalizedDate,
          DateTimeFormatter.ofLocalizedDateTime
      javax.swing (35 uses): new JSpinner$NumberEditor, new JSpinner$DateEditor
      java.util.logging (21 uses): new SimpleFormatter
  jvm-option-warning: 27 findings
    -noverify (27 uses)
  source-not-utf8: 3 findings, 60 files
```
