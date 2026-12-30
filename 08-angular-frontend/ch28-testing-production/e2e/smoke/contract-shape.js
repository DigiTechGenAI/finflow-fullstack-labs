// Chapter 28 (scenario 10: contract drift). Compares the *shape* of two JSON values: field names, and the type of
// each field. Values are not compared - balances and IDs change - but a renamed, removed, added or retyped field is
// reported with its path. null is accepted in place of any type, and any type in place of null: the API sends null
// for "none" (nextCursor on the last page). Arrays: the first element of each, when both have one.
const kind = (value) => (value === null ? 'null' : Array.isArray(value) ? 'array' : typeof value);

export function shapeDifferences(recorded, live, path = '$') {
  const [a, b] = [kind(recorded), kind(live)];
  if (a === 'null' || b === 'null') return [];
  if (a !== b) return [`${path}: recorded ${a}, live ${b}`];
  if (a === 'array') return recorded.length > 0 && live.length > 0 ? shapeDifferences(recorded[0], live[0], `${path}[0]`) : [];
  if (a !== 'object') return [];
  const differences = [];
  for (const key of Object.keys(recorded)) {
    if (!(key in live)) differences.push(`${path}.${key}: recorded, missing live`);
    else differences.push(...shapeDifferences(recorded[key], live[key], `${path}.${key}`));
  }
  for (const key of Object.keys(live)) if (!(key in recorded)) differences.push(`${path}.${key}: live, not recorded`);
  return differences;
}
