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

// Chapter 4: the dashboard fills itself from the API after the page has loaded. Wait until no section is
// busy, so that checks run against the finished page. Other pages are ready as soon as they load.
export async function gotoReady(page, file) {
  await page.goto(file);
  await page.waitForFunction(() => document.querySelectorAll('[aria-busy="true"]').length === 0, null, { timeout: 5000 });
}
