import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { parseArgs } from 'node:util';
import { findProblem, hasJdk21, writeJavaFile } from './java-task.js';
import { runSession } from './session.js';

const ERROR_FILE = 'last-error.txt';

/**
 * One run: a new temporary folder, one session, and the check of each step.
 * @param {number} timeLimit in seconds
 */
async function runOnce(timeLimit) {
  const root = fs.realpathSync.native(fs.mkdtempSync(path.join(os.tmpdir(), 'agent-sdk-test-')));
  try {
    const [folder, checkFolder] = ['session', 'check'].map((name) => path.join(root, name));
    fs.mkdirSync(folder);
    fs.mkdirSync(checkFolder);
    const file = writeJavaFile(folder);
    const original = fs.readFileSync(file, 'utf8');

    const start = Date.now();
    const session = await runSession(folder, file, timeLimit);
    const seconds = Math.round((Date.now() - start) / 1000);

    const edited = fs.readFileSync(file, 'utf8') !== original;
    const problem = await findProblem(file, checkFolder);
    const steps = [
      { name: 'The session starts', ok: session.started },
      { name: 'The model reads the file', ok: session.read },
      { name: 'The model edits the file', ok: edited },
      { name: 'The edit is correct', ok: !problem, problem },
      { name: 'The model returns a structured answer', ok: session.answered },
    ];
    return { ...session, seconds, steps, ok: !session.stopReason && steps.every((step) => step.ok) };
  } finally {
    // Windows can refuse to delete a folder that a program just used (not tested), so try again.
    fs.rmSync(root, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 });
  }
}

/** @returns {{ runs: number, timeLimit: number } | undefined} undefined if the arguments are not correct */
function readArguments() {
  try {
    const { values } = parseArgs({ options: {
      runs: { type: 'string', default: '5' },
      'time-limit': { type: 'string', default: '300' },
    } });
    const numbers = [values.runs, values['time-limit']];
    if (!numbers.every((value) => /^[1-9]\d{0,4}$/.test(value))) return undefined;
    const [runs, timeLimit] = numbers.map(Number);
    return { runs, timeLimit };
  } catch {
    return undefined;
  }
}

/** @returns {Promise<number>} the exit code */
async function main() {
  const options = readArguments();
  if (!options) {
    console.error('Usage: npm start -- [--runs <number>] [--time-limit <seconds>]');
    return 2;
  }
  if (!await hasJdk21()) {
    console.error('JDK 21 is necessary to check the edit. Set JAVA_HOME to a JDK 21.');
    return 1;
  }

  const { runs, timeLimit } = options;
  let successes = 0;
  let errorText = '';
  for (let number = 1; number <= runs; number++) {
    const run = await runOnce(timeLimit);
    if (number === 1) console.log(`Model: ${run.model ?? 'unknown'}`);
    if (run.ok) successes++;
    if (run.errorText) errorText = run.errorText;
    const stopReason = run.stopReason && ` (${run.stopReason})`;
    console.log(`\nRun ${number} of ${runs}: ${run.ok ? 'success' : 'failed'}, ${run.seconds} s, ${run.turns} turns${stopReason}`);
    for (const step of run.steps) {
      console.log(`  ${step.ok ? 'ok    ' : 'failed'}  ${step.name}${step.problem ? `: ${step.problem}` : ''}`);
    }
  }
  console.log(`\nResult: ${successes} of ${runs} runs succeeded.`);
  if (errorText) {
    fs.writeFileSync(ERROR_FILE, `${errorText}\n`);
    console.log(`The full error is in ${ERROR_FILE}. Do not share that file: it can contain the gateway address.`);
  }
  return successes === runs ? 0 : 1;
}

process.exitCode = await main();
