@echo off
rem Runs pde2tycho, building it on first use with the Maven Wrapper of this repository (needs JDK 17+; a generated Tycho 5 build needs JDK 21+).
rem After changing the tool's sources, rebuild with: mvnw.cmd -q -f pde2tycho package
set "DIR=%~dp0"
set "JAR=%DIR%target\pde2tycho.jar"
if not exist "%JAR%" (
    call "%DIR%..\mvnw.cmd" -q -f "%DIR%pom.xml" -DskipTests package || exit /b 1
)
set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java"
"%JAVA%" -jar "%JAR%" %*
