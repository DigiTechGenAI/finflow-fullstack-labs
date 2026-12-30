// Demonstration only: a.js and b.js import each other, and b.js uses a.js's constant while a.js is still loading.
import { describe } from './b.js';
export const LIMIT = 10000;
export const summary = () => describe();
