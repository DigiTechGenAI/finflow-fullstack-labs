// A classic script, loaded in <head> before the stylesheets, so the saved theme applies before the first
// paint (a module script would run after the page is drawn, and the page would flash in the other theme).
// The only thing FinFlow keeps in localStorage is this preference (ADR-004).
(function () {
  try {
    var theme = localStorage.getItem('finflow.theme');
    if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme;
  } catch (error) {
    // Storage blocked or unavailable: follow the device setting.
  }
})();
