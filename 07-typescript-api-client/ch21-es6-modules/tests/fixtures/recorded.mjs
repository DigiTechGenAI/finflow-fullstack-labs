// Responses recorded from the Chapter 20 API (copied from Lab 4). Fictional accounts; educational simulation.
import { readFileSync } from 'node:fs';

const read = (name) => JSON.parse(readFileSync(new URL(name, import.meta.url), 'utf8'));

export const responses = read('./chapter20-responses.json');
export const verdicts = read('./server-verdicts.json');
export const cases = read('./transfer-cases.json').cases;
