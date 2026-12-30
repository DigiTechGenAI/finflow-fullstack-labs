// What a screen knows about data it asked for. A discriminated union, like Chapter 23's Result: a template can
// only show `value` inside the `loaded` case, and a `failed` state always carries the client's Failure.
import type { Failure } from '@finflow/client';

export type LoadState<T> =
  | Readonly<{ status: 'idle' }>
  | Readonly<{ status: 'loading' }>
  | Readonly<{ status: 'loaded'; value: T }>
  | Readonly<{ status: 'failed'; failure: Failure }>;
