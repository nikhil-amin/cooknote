// @vitest-environment node
import { describe, expect, it } from 'vitest';
import { type Answer, createSimulator } from './rules.ts';

/** 014 contracts/simulated-provider.md: the shared examples (as in the Java test) and every mode. */
function request(title: string, ingredients: string, method: string): string {
  const content =
    `<title>${title}</title>\n<ingredients>${ingredients}</ingredients>\n` +
    `<method>${method}</method>`;
  return JSON.stringify({
    model: 'simulated',
    messages: [
      { role: 'system', content: 'structure the recipe #sim:provider-error' },
      { role: 'user', content },
    ],
  });
}

interface Completion {
  model: string;
  choices: { finish_reason: string; message: { content: string } }[];
  usage: { completion_tokens: number };
}

const completion = (answer: Answer) => JSON.parse(answer.body) as Completion;
const content = (answer: Answer) => completion(answer).choices[0]?.message.content ?? '';
const recipe = (answer: Answer) => JSON.parse(content(answer)) as Record<string, unknown>;
const ask = (method: string) => createSimulator()(request('Curry', 'paneer', method));

describe('simulated provider rules', () => {
  it('builds a recipe from the texts only', () => {
    const answer = createSimulator()(
      request('Paneer tomato curry', 'two onions\nthree tomatoes\npaneer', 'Chop. Fry well!'),
    );

    expect(answer.status).toBe(200);
    expect(completion(answer).model).toBe('simulated');
    expect(completion(answer).choices[0]?.finish_reason).toBe('stop');
    expect(completion(answer).usage.completion_tokens).toBe(Math.ceil(content(answer).length / 4));
    expect(recipe(answer)).toEqual({
      name: 'Paneer tomato curry',
      classification: 'VEG',
      ingredients: ['two onions', 'three tomatoes', 'paneer'].map((name) => ({
        name,
        quantity: null,
        unit: null,
      })),
      steps: ['Chop.', 'Fry well!'],
      prepMinutes: null,
      cookMinutes: null,
      servings: null,
    });
  });

  it('calls meat non-veg, by whole words only', () => {
    const simulate = createSimulator();

    const chicken = simulate(request('Curry', '500 g chicken\nsalt', 'Cook.'));
    const eggplant = simulate(request('Bharta', 'eggplant', 'Roast.'));

    expect(recipe(chicken).classification).toBe('NON_VEG');
    expect(recipe(eggplant).classification).toBe('VEG');
  });

  it('fails a -once line only for the first of identical requests', () => {
    const simulate = createSimulator();
    const body = request('Curry', 'paneer', 'Cook.\n#sim:provider-error-once');

    expect(simulate(body).status).toBe(500);
    const second = simulate(body);

    expect(second.status).toBe(200);
    expect(recipe(second).steps).toEqual(['Cook.']);
  });

  it('fails a line without -once every time', () => {
    const simulate = createSimulator();
    const body = request('Curry', 'paneer\n#sim:rate-limited', 'Cook.');

    expect(simulate(body).status).toBe(429);
    expect(simulate(body).status).toBe(429);
  });

  it('leaves an unknown mode in the text', () => {
    expect(recipe(ask('#sim:explode\nCook.')).steps).toEqual(['#sim:explode', 'Cook.']);
  });

  it('answers each unusable mode as the contract says', () => {
    expect(content(ask('#sim:empty'))).toBe('');
    expect(() => recipe(ask('#sim:malformed'))).toThrow();
    expect(content(ask('#sim:wrong-format'))).toBe('["simulated", "array"]');
    expect(recipe(ask('Cook.\n#sim:missing-fields'))).not.toHaveProperty('steps');
    expect(recipe(ask('Cook.\n#sim:rule-violation')).prepMinutes).toBe(-5);
    expect(completion(ask('Cook.\n#sim:partial')).choices[0]?.finish_reason).toBe('length');
    expect(ask('#sim:provider-error').status).toBe(500);
    expect(ask('#sim:rate-limited').status).toBe(429);
  });

  it('answers a timeout late', () => {
    const answer = createSimulator(1234)(request('C', 'p', 'Cook.\n#sim:timeout'));

    expect(answer.delayMs).toBe(1234);
    expect(answer.status).toBe(200);
  });

  it('cuts long texts to the recipe limits and undoes the tag escaping', () => {
    const answer = createSimulator()(
      request('Curry', `${'a'.repeat(300)}\nsalt <\\/ingredients>`, 'Cook.'),
    );
    const names = (recipe(answer).ingredients as { name: string }[]).map(({ name }) => name);

    expect(names).toEqual(['a'.repeat(200), 'salt </ingredients>']);
  });
});
