// Internal helper, not part of the public API (package.json "exports" names only index.ts).
//
// Object.freeze is shallow: it stops changes to the object's own properties, not to the objects they point to.
// Values that leave this package are frozen all the way down, so no caller can change what another caller sees.

/** A type whose properties, at every depth, cannot be assigned. Maps and functions are left as they are. */
export type DeepReadonly<T> =
  T extends (...args: never[]) => unknown ? T
    : T extends ReadonlyMap<unknown, unknown> ? T
      : T extends ReadonlyArray<infer E> ? ReadonlyArray<DeepReadonly<E>>
        : T extends object ? { readonly [K in keyof T]: DeepReadonly<T[K]> }
          : T;

/** Freezes a plain object or array and everything reachable from it. Returns the same value, typed read-only. */
export function deepFreeze<T>(value: T): DeepReadonly<T> {
  if (value !== null && typeof value === 'object' && !Object.isFrozen(value)) {
    Object.freeze(value);
    for (const child of Object.values(value)) deepFreeze(child);
  }
  return value as DeepReadonly<T>;
}
