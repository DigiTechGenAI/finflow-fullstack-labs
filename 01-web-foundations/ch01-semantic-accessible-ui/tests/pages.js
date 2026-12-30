// The pages every test runs against.
export const PAGES = ['index.html', 'transfer.html', 'transfer-errors.html'];

// Name, role and tag of the element that has keyboard focus.
export async function focused(page) {
  return page.evaluate(() => {
    const el = document.activeElement;
    return {
      tag: el.tagName.toLowerCase(),
      id: el.id,
      text: (el.getAttribute('aria-label') || el.labels?.[0]?.textContent || el.textContent || '').trim().replace(/\s+/g, ' '),
    };
  });
}
