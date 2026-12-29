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
  document.querySelectorAll('[data-download-pending]').forEach(node => {
    node.addEventListener('click', () => {
      window.alert(active === 'hi' ? '\u0910\u092a \u0921\u093e\u0909\u0928\u0932\u094b\u0921 \u091c\u0932\u094d\u0926 \u0906 \u0930\u0939\u093e \u0939\u0948\u0964' : 'App download coming soon.');
    });
  });
  render();
})();
