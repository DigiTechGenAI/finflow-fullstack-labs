// The theme control in the footer: same as my device, light or dark. Stored in localStorage, the one
// place a preference that is neither private nor financial may live (ADR-004).
const KEY = 'finflow.theme';
const select = document.getElementById('theme');
const root = document.documentElement;

function apply(theme) {
  if (theme === 'light' || theme === 'dark') root.dataset.theme = theme;
  else delete root.dataset.theme;
  select.value = root.dataset.theme ?? 'system';
}

apply(root.dataset.theme);
select.closest('.theme-choice').hidden = false;           // without JavaScript the control would do nothing

select.addEventListener('change', () => {
  apply(select.value);
  try {
    if (select.value === 'system') localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, select.value);
  } catch {
    // Storage blocked or full: the choice still applies to this page.
  }
});

// Another tab changed the preference.
window.addEventListener('storage', (event) => {
  if (event.key === KEY || event.key === null) apply(event.newValue);
});
