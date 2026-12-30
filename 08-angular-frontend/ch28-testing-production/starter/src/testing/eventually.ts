// Chapter 28. vi.waitFor with a 5-second limit instead of its fixed 1 second. With coverage on (npm test), every
// line is counted as it runs and a busy machine can take more than a second to render a page: the 1-second limit
// made a correct test fail now and then. A real failure still fails - five seconds later.
export const eventually = <T>(check: () => T | Promise<T>): Promise<T> => vi.waitFor(check, { timeout: 5_000, interval: 50 });
