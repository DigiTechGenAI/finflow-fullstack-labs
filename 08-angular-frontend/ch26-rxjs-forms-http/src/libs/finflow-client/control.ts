// Two small tools for the screen's side of asynchronous work (Chapter 22). Neither knows about HTTP.

/** "Latest wins": each call aborts the previous one's signal. */
export function createLatest(): <T>(task: (signal: AbortSignal) => T) => T {
  let current: AbortController | null = null;
  return function run<T>(task: (signal: AbortSignal) => T): T {
    current?.abort();
    const controller = new AbortController();
    current = controller;
    return task(controller.signal);
  };
}

/** One at a time: while a call is in flight, further calls get the same promise. */
export function exclusive<A extends unknown[], T>(task: (...args: A) => T | Promise<T>): (...args: A) => Promise<T> {
  let inFlight: Promise<T> | null = null;
  return function run(...args: A): Promise<T> {
    if (inFlight === null) {
      inFlight = Promise.try(task, ...args).finally(() => { inFlight = null; });
    }
    return inFlight;
  };
}
