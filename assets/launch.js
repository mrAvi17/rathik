(function () {
  const button = document.getElementById('language');
  let active = 'en';
  try { if(localStorage.getItem('raahsathiLaunchLang') === 'hi') active = 'hi'; } catch (_) {}
  function render() {
    document.documentElement.lang = active;
    document.querySelectorAll('[data-en][data-hi]').forEach(node => { node.textContent = node.dataset[active]; });
    button.textContent = active === 'en' ? 'हिंदी' : 'English';
    button.setAttribute('aria-label', active === 'en' ? 'Switch to Hindi' : 'Switch to English');
    button.setAttribute('aria-pressed', active === 'hi');
  }
  button.addEventListener('click', () => {
    active = active === 'en' ? 'hi' : 'en';
    try { localStorage.setItem('raahsathiLaunchLang', active); } catch (_) {}
    render();
  });
  render();
})();
