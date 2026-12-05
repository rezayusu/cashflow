/* =========================================================
   CASHFLOW — interaksi form autentikasi
   ========================================================= */
(function () {
  'use strict';

  /* Tampilkan / sembunyikan password */
  document.querySelectorAll('[data-toggle-password]').forEach(btn => {
    btn.addEventListener('click', () => {
      const input = document.getElementById(btn.dataset.togglePassword);
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      btn.setAttribute('aria-label', show ? 'Sembunyikan password' : 'Tampilkan password');
      btn.innerHTML = '<i data-lucide="' + (show ? 'eye-off' : 'eye') + '"></i>';
      if (window.CF) CF.icons();
    });
  });

  /* Validasi ringan di sisi klien + loading state (validasi utama tetap di server) */
  document.querySelectorAll('form[novalidate]').forEach(form => {
    form.addEventListener('submit', (e) => {
      let valid = true;
      form.querySelectorAll('[required]').forEach(input => {
        const empty = !input.value.trim();
        input.classList.toggle('is-invalid', empty);
        if (empty) valid = false;
      });
      if (!valid) {
        e.preventDefault();
        if (window.CF) CF.toast('Mohon lengkapi semua kolom yang wajib diisi.', 'warning');
        const first = form.querySelector('.is-invalid');
        if (first) first.focus();
        return;
      }
      const btn = form.querySelector('[type="submit"]');
      if (btn) { btn.classList.add('is-loading'); btn.disabled = true; }
    });
    form.querySelectorAll('[required]').forEach(input =>
      input.addEventListener('input', () => input.classList.remove('is-invalid')));
  });
})();
