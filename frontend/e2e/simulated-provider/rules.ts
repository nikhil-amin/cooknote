/**
 * What the simulated provider answers to a chat completion request: a recipe built only from the
 * submitted texts, or the failure a `#sim:` line asks for. Test only, never part of the
 * application. The rules are in specs/014-remove-fake-analyzer/contracts/simulated-provider.md,
 * which the backend's `SimulatedRecipeAnswers` follows too.
 */

/** One answer of the simulated provider. */
export interface Answer {
  status: number;
  body: string;
  /** Milliseconds to wait before answering. */
  delayMs: number;
  /** The directive that was obeyed, or `ok`; only for the log. */
  mode: string;
}

const MODES = new Set([
  'empty',
  'malformed',
  'wrong-format',
  'missing-fields',
  'partial',
  'rule-violation',
  'provider-error',
  'rate-limited',
  'timeout',
]);

const DIRECTIVE = /^\s*#sim:([a-z-]+?)(-once)?\s*$/;
const NON_VEG =
  /(?<![\p{L}\p{N}])(chicken|mutton|lamb|beef|pork|fish|prawn|prawns|shrimp|egg|eggs|crab)(?![\p{L}\p{N}])/iu;
const LINE_BREAK = /\r\n|[\n\r]/;
const SENTENCE_END = /(?<=[.!?])\s+|\r\n|[\n\r]/;

const NAME_MAX = 200;
const INGREDIENTS_MAX = 100;
const INGREDIENT_NAME_MAX = 200;
const STEPS_MAX = 100;
const STEP_MAX = 2_000;

interface Message {
  role?: string;
  content?: string | { text?: string }[];
}

interface Parsed {
  text: string;
  mode: string | null;
  once: boolean;
}

interface Recipe {
  name: string;
  classification: 'VEG' | 'NON_VEG';
  ingredients: { name: string; quantity: null; unit: null }[];
  steps?: string[];
  prepMinutes: number | null;
  cookMinutes: null;
  servings: null;
}

function lastUserMessage(messages: Message[]): string {
  const content = messages.findLast((message) => message.role === 'user')?.content ?? '';
  return typeof content === 'string' ? content : content.map((part) => part.text ?? '').join('');
}

/** The text between the tags the live analyzer writes, with its escaping undone. */
function tagged(message: string, tag: string): string {
  const open = `<${tag}>`;
  const start = message.indexOf(open);
  const end = start < 0 ? -1 : message.indexOf(`</${tag}>`, start + open.length);
  return end < 0 ? '' : message.slice(start + open.length, end).replaceAll('<\\/', '</');
}

function parse(text: string): Parsed {
  const kept: string[] = [];
  let mode: string | null = null;
  let once = false;
  for (const line of text.split(LINE_BREAK)) {
    const directive = DIRECTIVE.exec(line);
    const name = directive?.[1];
    if (name !== undefined && MODES.has(name)) {
      if (mode === null) {
        mode = name;
        once = directive?.[2] !== undefined;
      }
    } else {
      kept.push(line);
    }
  }
  return { text: kept.join('\n'), mode, once };
}

/** Cut by code points, like the recipe limits. */
function shortened(text: string, max: number): string {
  const characters = Array.from(text);
  return characters.length <= max ? text : characters.slice(0, max).join('').trim();
}

function nonBlank(parts: string[], maxParts: number, maxLength: number): string[] {
  return parts
    .map((part) => part.trim())
    .filter((part) => part !== '')
    .slice(0, maxParts)
    .map((part) => shortened(part, maxLength));
}

function buildRecipe(title: string, ingredients: string, method: string): Recipe {
  const name = shortened(title.trim() || 'Untitled recipe', NAME_MAX);
  const lines = nonBlank(ingredients.split(LINE_BREAK), INGREDIENTS_MAX, INGREDIENT_NAME_MAX);
  const steps = nonBlank(method.split(SENTENCE_END), STEPS_MAX, STEP_MAX);
  // Members in the order of the analyzer output schema.
  return {
    name,
    classification: lines.some((line) => NON_VEG.test(line)) ? 'NON_VEG' : 'VEG',
    ingredients: lines.map((line) => ({ name: line, quantity: null, unit: null })),
    steps: steps.length > 0 ? steps : [name],
    prepMinutes: null,
    cookMinutes: null,
    servings: null,
  };
}

/** Returns an `answer` function with its own memory, for the `-once` lines. */
export function createSimulator(timeoutMs = 60_000) {
  const seen = new Set<string>();

  return function answer(requestBody: string): Answer {
    const firstTime = !seen.has(requestBody);
    seen.add(requestBody);
    const request = JSON.parse(requestBody) as { model?: string; messages?: Message[] };
    const model = request.model ?? 'simulated';
    const message = lastUserMessage(request.messages ?? []);

    const parts = ['title', 'ingredients', 'method'].map((tag) => parse(tagged(message, tag)));
    const [title, ingredients, method] = parts.map((part) => part.text);
    const directed = parts.find((part) => part.mode !== null);
    const mode = directed === undefined || (directed.once && !firstTime) ? null : directed.mode;
    const recipe = buildRecipe(title, ingredients, method);

    const completion = (content: string, finishReason = 'stop', delayMs = 0): Answer => {
      const promptTokens = Math.ceil(requestBody.length / 4);
      const completionTokens = Math.ceil(content.length / 4);
      return {
        status: 200,
        delayMs,
        mode: mode ?? 'ok',
        body: JSON.stringify({
          id: 'chatcmpl-simulated',
          object: 'chat.completion',
          created: 1,
          model,
          choices: [
            { index: 0, finish_reason: finishReason, message: { role: 'assistant', content } },
          ],
          usage: {
            prompt_tokens: promptTokens,
            completion_tokens: completionTokens,
            total_tokens: promptTokens + completionTokens,
          },
        }),
      };
    };
    const failure = (status: number): Answer => ({
      status,
      delayMs: 0,
      mode: mode ?? 'ok',
      body: JSON.stringify({ error: { message: 'simulated' } }),
    });

    switch (mode) {
      case 'empty':
        return completion('');
      case 'malformed':
        return completion('{"name": "Simulated recipe", "classification": "VE');
      case 'wrong-format':
        return completion('["simulated", "array"]');
      case 'missing-fields':
        delete recipe.steps;
        return completion(JSON.stringify(recipe));
      case 'partial':
        return completion(JSON.stringify(recipe), 'length');
      case 'rule-violation':
        return completion(JSON.stringify({ ...recipe, prepMinutes: -5 }));
      case 'provider-error':
        return failure(500);
      case 'rate-limited':
        return failure(429);
      case 'timeout':
        return completion(JSON.stringify(recipe), 'stop', timeoutMs);
      default:
        return completion(JSON.stringify(recipe));
    }
  };
}
