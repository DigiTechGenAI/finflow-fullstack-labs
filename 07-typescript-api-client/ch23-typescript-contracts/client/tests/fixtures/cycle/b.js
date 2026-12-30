import { LIMIT } from './a.js';
// Runs when b.js is evaluated, which is before a.js's own code: LIMIT is declared but not yet initialised.
const text = `limit ${LIMIT}`;
export const describe = () => text;
