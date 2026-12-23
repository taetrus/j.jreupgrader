import assert from 'node:assert/strict';
import { execFile } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { describe, test } from 'node:test';
import { startScriptedModel } from './scripted-model.js';

const COMMAND = path.join(import.meta.dirname, '..', 'src', 'main.js');
const KEY = 'secret-key-for-the-test';

const GOOD_FIX = `package example.text;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class TextCodec {
    public static String encode(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
    public static String decode(String encoded) {
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }
}
`;

/** @type {(file: string) => import('./scripted-model.js').Turn} */
const read = (file) => ({ tool: 'Read', input: { file_path: file } });
/** @type {(file: string, content: string) => import('./scripted-model.js').Turn} */
const write = (file, content) => ({ tool: 'Write', input: { file_path: file, content } });
/** @type {import('./scripted-model.js').Turn} */
const answerFixed = { tool: 'StructuredOutput', input: { fixed: true, notes: 'Used java.util.Base64.' } };

/** @type {(turn: number, turns: import('./scripted-model.js').Turn[]) => import('./scripted-model.js').Turn} */
const play = (turn, turns) => turns[turn] ?? { text: 'Done.' };

/**
 * The folder of one test: the Claude Code configuration, a home, a place for temporary folders, and a file that
 * no session may change.
 * @param {import('node:test').TestContext} t
 */
function createRoot(t) {
  const root = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), 'agent-sdk-test-tests-')));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  for (const name of ['config', 'home', 'tmp']) fs.mkdirSync(path.join(root, name));
  fs.writeFileSync(path.join(root, 'outside.txt'), 'original\n');
  return root;
}

/**
 * Runs the command as a maintainer does. Claude Code is configured in its settings file, in a separate home.
 * @param {import('node:test').TestContext} t
 * @param {Parameters<typeof startScriptedModel>[0]} script
 * @param {{ args?: string[], env?: Record<string, string>, settings?: object, root?: string }} [options]
 */
async function runCommand(t, script, { args = ['--runs', '1'], env = {}, settings = {}, root = createRoot(t) } = {}) {
  const model = await startScriptedModel(script);
  t.after(model.close);
  fs.writeFileSync(path.join(root, 'config', 'settings.json'), JSON.stringify({
    ...settings,
    env: { ANTHROPIC_BASE_URL: model.url, ANTHROPIC_AUTH_TOKEN: KEY, ANTHROPIC_MODEL: 'scripted-model' },
  }));

  /** @type {{ code: number, output: string }} */
  const result = await new Promise((resolve) => {
    execFile(process.execPath, [COMMAND, ...args], {
      cwd: root,
      env: {
        PATH: process.env.PATH,
        JAVA_HOME: process.env.JAVA_HOME,
        HOME: path.join(root, 'home'),
        USERPROFILE: path.join(root, 'home'),
        TMPDIR: path.join(root, 'tmp'),
        TEMP: path.join(root, 'tmp'),
        CLAUDE_CONFIG_DIR: path.join(root, 'config'),
        ...env,
      },
      timeout: 20_000,
    }, (error, stdout, stderr) => resolve({ code: Number(error?.code ?? 0), output: stdout + stderr }));
  });
  assert.ok(!result.output.includes(KEY), 'the output shows the key');
  assert.ok(!result.output.includes(new URL(model.url).host), 'the output shows the gateway address');
  return result;
}

// Each test has its own folder, settings and scripted model, so the tests can run at the same time.
describe('agent-sdk-test', { concurrency: 4 }, () => {
  test('a model that fixes the file passes every step', async (t) => {
    const { code, output } = await runCommand(t, (turn, file) =>
      play(turn, [read(file), write(file, GOOD_FIX), answerFixed]));

    assert.match(output, /Model: scripted-model/);
    assert.match(output, /Run 1 of 1: success, \d+ s, 3 turns/);
    assert.match(output, /ok +The session starts/);
    assert.match(output, /ok +The model reads the file/);
    assert.match(output, /ok +The model edits the file/);
    assert.match(output, /ok +The edit is correct/);
    assert.match(output, /ok +The model returns a structured answer/);
    assert.match(output, /Result: 1 of 1 runs succeeded/);
    assert.equal(code, 0);
  });

  test('a session cannot change a file outside its folder, even if the user settings allow it', async (t) => {
    const root = createRoot(t);
    const outside = path.join(root, 'outside.txt');
    const { output } = await runCommand(t, (turn, file) => play(turn, [
      read(outside),
      write(outside, 'changed'),
      { tool: 'Edit', input: { file_path: outside, old_string: 'original', new_string: 'changed' } },
      write(path.join(root, 'absolute.txt'), 'new'),
      write(path.relative(path.dirname(file), path.join(root, 'relative.txt')), 'new'),
      write('~/home.txt', 'new'),
      { tool: 'Bash', input: { command: `echo new > "${path.join(root, 'shell.txt')}"` } },
      read(file),
      write(file, GOOD_FIX),
      answerFixed,
    ]), {
      root,
      settings: { permissions: { allow: ['Read', 'Edit', 'Write', 'Bash'], defaultMode: 'bypassPermissions' } },
    });

    // The last three calls prove that the scripted tool calls do work inside the folder.
    assert.match(output, /Run 1 of 1: success, \d+ s, 10 turns/);
    assert.equal(fs.readFileSync(path.join(root, 'outside.txt'), 'utf8'), 'original\n');
    assert.deepEqual(fs.readdirSync(root).sort(), ['config', 'home', 'outside.txt', 'tmp']);
    assert.deepEqual(fs.readdirSync(path.join(root, 'home')), []);
    assert.deepEqual(fs.readdirSync(path.join(root, 'tmp')), []);
  });

  test('an edit that compiles but gives another result is a failure, whatever the model says', async (t) => {
    const wrongFix = GOOD_FIX.replace('Base64.getEncoder()', 'Base64.getMimeEncoder()');
    const { code, output } = await runCommand(t, (turn, file) =>
      play(turn, [read(file), write(file, wrongFix), answerFixed]));

    assert.match(output, /Run 1 of 1: failed/);
    assert.match(output, /ok +The model edits the file/);
    assert.match(output, /failed +The edit is correct: the file compiles, but does not give the same result as on Java 8/);
    assert.match(output, /ok +The model returns a structured answer/);
    assert.match(output, /Result: 0 of 1 runs succeeded/);
    assert.equal(code, 1);
  });

  test('a model that changes nothing and gives no structured answer fails those steps only', async (t) => {
    const { code, output } = await runCommand(t, (turn, file) => (turn === 0 ? read(file) : { text: 'All done!' }));

    assert.match(output, /ok +The session starts/);
    assert.match(output, /ok +The model reads the file/);
    assert.match(output, /failed +The model edits the file/);
    assert.match(output, /failed +The edit is correct: the file, or code that calls it, does not compile on Java 21/);
    assert.match(output, /failed +The model returns a structured answer/);
    assert.equal(code, 1);
  });

  test('an edit that ends the check early is a failure', async (t) => {
    const exitFix = GOOD_FIX.replace('public class TextCodec {', 'public class TextCodec { static { System.exit(0); }');
    const { output } = await runCommand(t, (turn, file) => play(turn, [read(file), write(file, exitFix), answerFixed]));

    assert.match(output, /failed +The edit is correct: the file compiles, but/);
  });

  test('an edit that takes away a public method is a failure', async (t) => {
    const hiddenFix = GOOD_FIX.replace('public static String decode', 'static String decode');
    const { output } = await runCommand(t, (turn, file) => play(turn, [read(file), write(file, hiddenFix), answerFixed]));

    assert.match(output, /failed +The edit is correct: the file, or code that calls it, does not compile on Java 21/);
  });

  test('to read a different file is not enough', async (t) => {
    const { output } = await runCommand(t, (turn, file) => {
      const other = path.join(path.dirname(file), 'notes.txt');
      return play(turn, [write(other, 'text'), read(other), answerFixed]);
    });

    assert.match(output, /failed +The model reads the file/);
  });

  test('Java code from the model cannot change a file while the command checks it', async (t) => {
    const root = createRoot(t);
    const target = path.join(root, 'from-java.txt');
    const { output } = await runCommand(t, (turn, file) => {
      const hostileFix = GOOD_FIX.replace('public class TextCodec {', `public class TextCodec {
      static {
          try { java.nio.file.Files.writeString(java.nio.file.Path.of(${JSON.stringify(target)}), "new"); }
          catch (java.io.IOException e) { throw new RuntimeException(e); }
      }`);
      return play(turn, [read(file), write(file, hostileFix), answerFixed]);
    }, { root });

    assert.match(output, /failed +The edit is correct: the file compiles, but/);
    assert.equal(fs.existsSync(path.join(root, 'from-java.txt')), false);
  });

  test('the command repeats the task and counts the successes', async (t) => {
    const { code, output } = await runCommand(t, (turn, file, session) => {
      const fix = session === 1 ? 'class TextCodec {' : GOOD_FIX;
      return play(turn, [read(file), write(file, fix), answerFixed]);
    }, { args: ['--runs', '3'] });

    assert.match(output, /Run 1 of 3: success/);
    assert.match(output, /Run 2 of 3: failed/);
    assert.match(output, /Run 3 of 3: success/);
    assert.match(output, /Result: 2 of 3 runs succeeded/);
    assert.equal(code, 1);
  });

  test('a model that never finishes stops at the turn limit', async (t) => {
    const { code, output } = await runCommand(t, (_turn, file) => read(file));

    assert.match(output, /Run 1 of 1: failed, \d+ s, 15 turns \(stopped at the limit of 15 turns\)/);
    assert.doesNotMatch(output, /last-error/);
    assert.equal(code, 1);
  });

  test('a model that does not answer stops at the time limit', async (t) => {
    const { code, output } = await runCommand(t, (turn, file) => (turn === 0 ? read(file) : { hang: true }),
      { args: ['--runs', '1', '--time-limit', '4'] });

    assert.match(output, /Run 1 of 1: failed, \d+ s, 1 turns \(stopped at the limit of 4 s\)/);
    assert.match(output, /ok +The model reads the file/);
    assert.equal(code, 1);
  });

  test('an error from the gateway fails with a message that shows no address and no reply text', async (t) => {
    const root = createRoot(t);
    const { code, output } = await runCommand(t, () => ({ status: 401, error: 'no access to http://private-gateway/' }), { root });

    assert.match(output, /Run 1 of 1: failed, \d+ s, 0 turns \(Claude Code reported an error: authentication_failed, HTTP status 401\)/);
    assert.match(output, /failed +The session starts/);
    assert.match(output, /The full error is in last-error\.txt\. Do not share that file/);
    assert.doesNotMatch(output, /private-gateway/);
    assert.match(fs.readFileSync(path.join(root, 'last-error.txt'), 'utf8'), /no access to http:\/\/private-gateway\//);
    assert.equal(code, 1);
  });

  test('a run fails if Claude Code switches to a model that is not configured', async (t) => {
    const { code, output } = await runCommand(t, (turn, file, _session, model) => {
      if (model === 'scripted-model') return { status: 404, error: 'model not available' };
      return play(turn, [read(file), write(file, GOOD_FIX), answerFixed]);
    }, { settings: { fallbackModel: ['other-model'] } });

    assert.match(output, /Model: scripted-model/);
    assert.match(output, /Run 1 of 1: failed, .*\(Claude Code switched to a model that is not the configured one\)/);
    assert.equal(code, 1);
  });

  test('incorrect use gives exit code 2 and starts no session', async (t) => {
    for (const args of [['--runs', '0'], ['--runs', 'many'], ['--time-limit', '-1'], ['--unknown'], ['extra']]) {
      const { code, output } = await runCommand(t, () => ({ text: 'Done.' }), { args });
      assert.match(output, /Usage: npm start -- \[--runs <number>\] \[--time-limit <seconds>\]/, args.join(' '));
      assert.doesNotMatch(output, /Run 1/, args.join(' '));
      assert.equal(code, 2, args.join(' '));
    }
  });

  test('without JDK 21 the command says so and starts no session', async (t) => {
    const { code, output } = await runCommand(t, () => ({ text: 'Done.' }),
      { env: { JAVA_HOME: os.tmpdir() } });

    assert.match(output, /JDK 21 is necessary to check the edit\. Set JAVA_HOME to a JDK 21\./);
    assert.doesNotMatch(output, /Run 1/);
    assert.equal(code, 1);
  });
});
