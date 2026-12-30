// Internal helper, not part of the public API (package.json "exports" names only index.js).
//
// Object.freeze is shallow: it stops changes to the object's own properties, not to the objects they point to.
// Values that leave this package are frozen all the way down, so no caller can change what another caller sees.

/** Freezes a plain object or array and everything reachable from it. Returns the same value. */
export function deepFreeze(value) {
  if (value !== null && typeof value === 'object' && !Object.isFrozen(value)) {
    Object.freeze(value);
    for (const child of Object.values(value)) deepFreeze(child);
  }
  return value;
}
