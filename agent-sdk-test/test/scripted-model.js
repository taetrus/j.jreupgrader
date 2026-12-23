import http from 'node:http';

/**
 * What the scripted model does in one turn: call a tool, write text, never answer, or fail with an HTTP error.
 * @typedef {{ tool: string, input: Record<string, unknown> } | { text: string } | { hang: true } | { status: number, error: string }} Turn
 */

/** @type {(body: any) => string} */
const promptText = (body) => {
  const contents = body.messages.map((/** @type {any} */ m) => m.content).flat();
  return contents.map((/** @type {any} */ c) => (typeof c === 'string' ? c : c.text ?? '')).join('\n');
};

/**
 * Starts a local server that speaks the Anthropic Messages format and follows a script.
 * With it, the tests use the real Agent SDK and the real Claude Code without a real model.
 * @param {(turn: number, file: string, session: number, model: string) => Turn} script gets the turn and
 *   session number, both from 0, the path of the Java file that the prompt names, and the name of the model
 */
export async function startScriptedModel(script) {
  let sessions = 0;
  const server = http.createServer(async (request, response) => {
    let text = '';
    for await (const chunk of request) text += chunk;
    if (!request.url?.startsWith('/v1/messages')) {
      response.writeHead(404).end('{}');
      return;
    }
    const body = JSON.parse(text);
    const turnNumber = body.messages.filter((/** @type {any} */ m) => m.role === 'assistant').length;
    if (turnNumber === 0) sessions++;
    const file = promptText(body).split('\n').find((line) => line.endsWith('TextCodec.java')) ?? '';
    const turn = script(turnNumber, file, sessions - 1, body.model);

    if ('hang' in turn) return;
    if ('status' in turn) {
      response.writeHead(turn.status, { 'content-type': 'application/json' });
      response.end(JSON.stringify({ type: 'error', error: { type: 'api_error', message: turn.error } }));
      return;
    }
    response.writeHead(200, { 'content-type': 'text/event-stream' });
    /** @type {(type: string, data: object) => void} */
    const send = (type, data) => response.write(`event: ${type}\ndata: ${JSON.stringify({ type, ...data })}\n\n`);
    const id = `${sessions}_${turnNumber}`;
    send('message_start', {
      message: {
        id: `msg_${id}`, type: 'message', role: 'assistant', model: body.model, content: [],
        stop_reason: null, stop_sequence: null, usage: { input_tokens: 1, output_tokens: 1 },
      },
    });
    if ('tool' in turn) {
      send('content_block_start', { index: 0, content_block: { type: 'tool_use', id: `toolu_${id}`, name: turn.tool, input: {} } });
      send('content_block_delta', { index: 0, delta: { type: 'input_json_delta', partial_json: JSON.stringify(turn.input) } });
    } else {
      send('content_block_start', { index: 0, content_block: { type: 'text', text: '' } });
      send('content_block_delta', { index: 0, delta: { type: 'text_delta', text: turn.text } });
    }
    send('content_block_stop', { index: 0 });
    send('message_delta', {
      delta: { stop_reason: 'tool' in turn ? 'tool_use' : 'end_turn', stop_sequence: null },
      usage: { output_tokens: 1 },
    });
    send('message_stop', {});
    response.end();
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(undefined)));
  const { port } = /** @type {import('node:net').AddressInfo} */ (server.address());
  return {
    url: `http://127.0.0.1:${port}`,
    close: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}
