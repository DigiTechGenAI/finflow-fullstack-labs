// Small checks for JSON that arrived from the network. The type checker cannot see the network: whatever
// `response.json()` returns, it is `unknown` here until these functions have looked at it.

export class DecodeError extends TypeError {
  override name = 'DecodeError';
}

export type JsonObject = Readonly<Record<string, unknown>>;

export function object(value: unknown, what: string): JsonObject {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) throw new DecodeError(`${what} must be an object`);
  return value as JsonObject;
}

export function array(value: unknown, what: string): ReadonlyArray<unknown> {
  if (!Array.isArray(value)) throw new DecodeError(`${what} must be an array`);
  return value;
}

export function string(json: JsonObject, name: string, what: string): string {
  const value = json[name];
  if (typeof value !== 'string') throw new DecodeError(`${what} field ${name} must be a string`);
  return value;
}

export function nullableString(json: JsonObject, name: string, what: string): string | null {
  const value = json[name];
  if (value === null) return null;
  if (typeof value !== 'string') throw new DecodeError(`${what} field ${name} must be a string or null`);
  return value;
}

export function oneOf<const T extends string>(json: JsonObject, name: string, values: ReadonlyArray<T>, what: string): T {
  const value = json[name];
  if (typeof value !== 'string' || !(values as ReadonlyArray<string>).includes(value)) {
    throw new DecodeError(`${what} field ${name} must be one of ${values.join(', ')}`);
  }
  return value as T;
}

/** An ISO-8601 instant in UTC, as the API writes it ("2026-12-18T04:41:12.526006Z"). */
export function instant(json: JsonObject, name: string, what: string): string {
  const value = string(json, name, what);
  if (!/Z$/.test(value) || Number.isNaN(Date.parse(value))) throw new DecodeError(`${what} field ${name} must be a UTC instant`);
  return value;
}
