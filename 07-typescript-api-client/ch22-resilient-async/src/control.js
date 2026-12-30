// Two small tools for the screen's side of asynchronous work. Neither knows about HTTP.

/**
 * "Latest wins": each call aborts the previous one's signal. For loads the user replaces by acting again, such as
 * a statement when they switch accounts: the slow answer for the old account must never overwrite the new one.
 */
export function createLatest() {
  let current = null;
  return function run(task) {
    current?.abort();
    const controller = new AbortController();
    current = controller;
    return task(controller.signal);
  };
}

/**
 * One at a time: while a call is in flight, further calls get the same promise instead of starting another.
 * For actions the user must not repeat by accident, such as Send money (a double click sends one request).
 */
export function exclusive(task) {
  let inFlight = null;
  return function run(...args) {
    if (inFlight === null) {
      // The chain that clears inFlight is the returned promise itself, so a rejection reaches the caller once
      // and is never left unhandled on a second, forgotten chain.
      inFlight = Promise.try(task, ...args).finally(() => { inFlight = null; });
    }
    return inFlight;
  };
}
