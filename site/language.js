(() => {
  const picker = document.querySelector('#language');
  const key = 'yomotsu.site.language';
  const translations = [];
  for (const attribute of ['text', 'aria-label', 'alt']) {
    document.querySelectorAll('[data-pt-' + attribute + ']').forEach(element => {
      const isText = attribute === 'text';
      const english = isText ? element.textContent : element.getAttribute(attribute);
      const portuguese = element.getAttribute('data-pt-' + attribute);
      translations.push(pt => {
        const value = pt ? portuguese : english;
        if (isText) element.textContent = value;
        else element.setAttribute(attribute, value);
      });
    });
  }

  function apply(language) {
    const pt = language === 'pt-BR';
    document.documentElement.lang = pt ? 'pt-BR' : 'en';
    picker.value = document.documentElement.lang;
    translations.forEach(translate => translate(pt));
  }

  function restore() {
    let language = navigator.language.toLowerCase().startsWith('pt') ? 'pt-BR' : 'en';
    try {
      language = localStorage.getItem(key) || language;
    } catch { /* The browser may block storage. */ }
    apply(language);
  }

  picker.addEventListener('change', () => {
    apply(picker.value);
    try {
      localStorage.setItem(key, picker.value);
    } catch { /* Switching still works on this page. */ }
  });
  restore();
  picker.hidden = false;
  window.addEventListener('pageshow', event => {
    if (event.persisted) restore();
  });
})();
