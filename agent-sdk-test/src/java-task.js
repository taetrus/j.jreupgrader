import { execFile } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { promisify } from 'node:util';

const JAVA_SOURCES = path.join(import.meta.dirname, '..', 'java');
const FILE_NAME = 'TextCodec.java';

/**
 * Runs a tool of the JDK.
 * @param {string} name
 * @param {string[]} args
 */
function runJdkTool(name, args) {
  const tool = process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', name) : name;
  return promisify(execFile)(tool, args, { timeout: 30_000 });
}

/** The check needs JDK 21, because an upgraded application runs on Java 21. */
export async function hasJdk21() {
  try {
    const { stdout } = await runJdkTool('javac', ['-version']);
    return stdout.startsWith('javac 21');
  } catch {
    return false;
  }
}

/**
 * Puts the Java file with the leftover into the folder.
 * @param {string} folder
 * @returns {string} the path of the file
 */
export function writeJavaFile(folder) {
  const file = path.join(folder, FILE_NAME);
  fs.copyFileSync(path.join(JAVA_SOURCES, FILE_NAME), file);
  return file;
}

/**
 * Checks the edited file, whatever the model says about it.
 * @param {string} file
 * @param {string} checkFolder an empty folder for the class files
 * @returns {Promise<string | undefined>} the problem, or undefined if the edit is correct
 */
export async function findProblem(file, checkFolder) {
  try {
    await runJdkTool('javac', ['--release', '21', '-proc:none', '-cp', checkFolder, '-d', checkFolder,
      file, path.join(JAVA_SOURCES, 'Check.java')]);
  } catch {
    return 'the file, or code that calls it, does not compile on Java 21';
  }
  try {
    // The model wrote this code. The security manager stops it from changing files or starting programs.
    const { stdout } = await runJdkTool('java', ['-Djava.security.manager', '-cp', checkFolder, 'Check']);
    if (stdout.trim() === 'Same result as on Java 8') return undefined;
  } catch {
    // An exception, or the time limit.
  }
  return 'the file compiles, but does not give the same result as on Java 8';
}
