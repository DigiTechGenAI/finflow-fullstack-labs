// What the user reads when a request does not succeed. Never the API's "detail" (Chapter 3).

/** For a read: "Your accounts could not be loaded. …" */
export function loadFailure(result, what) {
  const start = `${what} could not be loaded.`;
  switch (result.kind) {
    case 'network': return `${start} FinFlow could not be reached. Check your connection, then try again.`;
    case 'timeout': return `${start} FinFlow took too long to answer. Try again.`;
    case 'problem':
      if (result.status === 503 && result.retryAfter) return `${start} FinFlow is busy. Try again in ${result.retryAfter} seconds.`;
      return `${start} Try again later.${reference(result.problem)}`;
    default: return `${start} Something went wrong on our side. Try again later.`;
  }
}

/**
 * For a transfer whose outcome is unknown or not final. The same Idempotency-Key is kept, so sending
 * again cannot make a second transfer.
 */
export function transferNotConfirmed(result) {
  if (result.kind === 'problem' && result.status === 503) {
    const when = result.retryAfter ? `in ${result.retryAfter} seconds` : 'in a moment';
    return `The transfer was not sent: FinFlow could not complete its checks. Send again ${when}; `
      + 'it will not be sent twice.';
  }
  const why = result.kind === 'timeout' ? 'FinFlow took too long to answer'
    : result.kind === 'network' ? 'FinFlow could not be reached'
      : 'something went wrong on our side';
  return `We could not confirm the transfer: ${why}. Choose Send money again; it will not be sent twice.`;
}

function reference(problem) {
  const id = problem?.traceId;
  return typeof id === 'string' && /^[0-9a-f]{32}$/.test(id) ? ` If you contact us, quote reference ${id}.` : '';
}
