import path from 'node:path';
import { query } from '@anthropic-ai/claude-agent-sdk';

const FILE_TOOLS = ['Read', 'Edit', 'Write'];
const ANSWER_TOOL = 'StructuredOutput';
const TURN_LIMIT = 15;

const ANSWER_SCHEMA = {
  type: 'object',
  properties: { fixed: { type: 'boolean' }, notes: { type: 'string' } },
  required: ['fixed', 'notes'],
  additionalProperties: false,
};

/** @param {string} file */
const prompt = (file) => `A Java 8 application moves to Java 21. This file does not compile on Java 21, because Java 21 has no package javax.xml.bind:

${file}

1. Read the file.
2. Edit the file so that it compiles with JDK 21 and no other library. Keep the package, the class name, the public methods and their results.
3. Return the structured answer. "fixed" says if the problem is corrected. "notes" says what you changed.`;

/**
 * Decides about each tool call. The permission rules in the user settings cannot overrule a refusal.
 * @param {string} folder
 * @returns {import('@anthropic-ai/claude-agent-sdk').HookCallback}
 */
const allowOnlyInside = (folder) => async (input) => {
  if (input.hook_event_name !== 'PreToolUse') return {};
  const { file_path: target } = /** @type {{ file_path?: unknown }} */ (input.tool_input);
  const allowed = input.tool_name === ANSWER_TOOL
    || (FILE_TOOLS.includes(input.tool_name) && typeof target === 'string' && isInside(folder, target));
  return {
    hookSpecificOutput: {
      hookEventName: 'PreToolUse',
      permissionDecision: allowed ? 'allow' : 'deny',
      permissionDecisionReason: allowed ? undefined : `Use only files in ${folder}`,
    },
  };
};

/** @type {(folder: string, target: string) => boolean} */
function isInside(folder, target) {
  const relative = path.relative(folder, path.resolve(folder, target));
  return relative !== '' && relative.split(path.sep)[0] !== '..' && !path.isAbsolute(relative);
}

/**
 * Gives one leftover to the model that Claude Code is configured for, in one short session.
 * @param {string} folder the only folder that the session can use
 * @param {string} file the Java file with the leftover
 * @param {number} timeLimit in seconds
 */
export async function runSession(folder, file, timeLimit) {
  const turns = new Set();
  let apiError = 'unknown';
  const session = {
    /** @type {string | undefined} */
    model: undefined,
    started: false,
    read: false,
    answered: false,
    turns: 0,
    /** Why the session stopped early. Fixed text only, so that the result can be shared. */
    stopReason: '',
    /** The full text of an error. It can contain the gateway address. */
    errorText: '',
  };
  const abortController = new AbortController();
  const timer = setTimeout(() => abortController.abort(), timeLimit * 1000);

  try {
    const messages = query({
      prompt: prompt(file),
      options: {
        abortController,
        maxTurns: TURN_LIMIT,
        cwd: folder,
        // The user settings hold the gateway and the model. The user's own hooks, skills, MCP servers and
        // CLAUDE.md stay out, because they would change the task and could change other files.
        settingSources: ['user'],
        settings: { disableAllHooks: true },
        skills: [],
        strictMcpConfig: true,
        env: {
          ...process.env,
          CLAUDE_CODE_DISABLE_CLAUDE_MDS: '1',
          CLAUDE_CODE_DISABLE_AUTO_MEMORY: '1',
          // Without this, Claude Code also asks the model for a session title, which costs time on a slow model.
          CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC: '1',
          // The default of 10 retries takes some minutes when the gateway is not available.
          CLAUDE_CODE_MAX_RETRIES: '3',
        },
        persistSession: false,
        permissionMode: 'dontAsk',
        tools: FILE_TOOLS,
        outputFormat: { type: 'json_schema', schema: ANSWER_SCHEMA },
        hooks: {
          PreToolUse: [{ hooks: [allowOnlyInside(folder)], onFailure: 'block' }],
          PostToolUse: [{ matcher: 'Read', hooks: [async (input) => {
            const { file_path: target } = /** @type {any} */ (input).tool_input;
            if (path.relative(file, target) === '') session.read = true;
            return {};
          }] }],
        },
      },
    });
    for await (const message of messages) {
      if (message.type === 'system') {
        if (message.subtype === 'init') session.model = message.model;
        if (['model_fallback', 'model_refusal_fallback'].includes(message.subtype)) {
          session.stopReason = 'Claude Code switched to a model that is not the configured one';
          session.errorText = JSON.stringify(message);
          break;
        }
      }
      if (message.type === 'assistant') {
        if (message.error) {
          apiError = message.error;
        } else {
          session.started = true;
          turns.add(message.message.id);
        }
      }
      if (message.type === 'result') {
        if (message.subtype === 'error_max_turns') {
          session.stopReason = `stopped at the limit of ${TURN_LIMIT} turns`;
        } else if (message.subtype !== 'success') {
          session.stopReason = `Claude Code reported ${message.subtype}`;
        } else if (message.is_error) {
          const status = message.api_error_status ? `HTTP status ${message.api_error_status}` : 'no HTTP status';
          session.stopReason = `Claude Code reported an error: ${apiError}, ${status}`;
          session.errorText = message.result;
        } else {
          session.answered = message.structured_output !== undefined;
        }
      }
    }
  } catch (error) {
    // The SDK throws after the time limit, after each result that is an error, and if Claude Code does not start.
    if (abortController.signal.aborted) session.stopReason = `stopped at the limit of ${timeLimit} s`;
    if (!session.stopReason) {
      session.stopReason = session.model ? 'Claude Code stopped because of an error' : 'Claude Code did not start';
      session.errorText = String(error);
    }
  } finally {
    clearTimeout(timer);
  }
  session.turns = turns.size;
  return session;
}
