/* =========================================================
   CASHFLOW — utilitas global (ikon, toast, helper)
   ========================================================= */
(function () {
  'use strict';

  const CF = window.CF = window.CF || {};

  /** Render ulang ikon Lucide (dipanggil setelah DOM berubah). */
  CF.icons = function () {
    if (window.lucide) window.lucide.createIcons({ attrs: { 'stroke-width': 2 } });
  };

  /** Toast notification. type: info | success | error | warning */
  CF.toast = function (message, type = 'info', timeout = 3500) {
    let stack = document.querySelector('.toast-stack');
    if (!stack) {
      stack = document.createElement('div');
      stack.className = 'toast-stack';
      stack.setAttribute('aria-live', 'polite');
      document.body.appendChild(stack);
    }
    const icons = { info: 'info', success: 'check-circle-2', error: 'x-circle', warning: 'alert-triangle' };
    const el = document.createElement('div');
    el.className = 'toast ' + type;
    el.setAttribute('role', 'status');
    const icon = document.createElement('i');
    icon.setAttribute('data-lucide', icons[type] || 'info');
    const text = document.createElement('div');
    text.textContent = message;
    el.append(icon, text);
    stack.appendChild(el);
    CF.icons();
    setTimeout(() => {
      el.classList.add('is-leaving');
      el.addEventListener('animationend', () => el.remove(), { once: true });
    }, timeout);
  };

  /** Format Rupiah. */
  CF.rupiah = function (value) {
    return new Intl.NumberFormat('id-ID', { style: 'currency', currency: 'IDR', maximumFractionDigits: 0 }).format(Number(value) || 0);
  };

  /** Token CSRF dari meta tag untuk request fetch. */
  CF.csrfHeaders = function () {
    const token = document.querySelector('meta[name="_csrf"]');
    const header = document.querySelector('meta[name="_csrf_header"]');
    return token && header ? { [header.content]: token.content } : {};
  };

  /** Animasi muncul saat elemen masuk viewport. */
  CF.reveal = function () {
    const items = document.querySelectorAll('.reveal');
    if (!('IntersectionObserver' in window)) {
      items.forEach(el => el.classList.add('is-visible'));
      return;
    }
    const io = new IntersectionObserver((entries) => {
      entries.forEach(entry => {
        if (entry.isIntersecting) {
          const el = entry.target;
          el.classList.add('is-visible');
          io.unobserve(el);
          // Hapus delay stagger setelah muncul agar efek hover tetap responsif
          setTimeout(() => { el.style.transitionDelay = ''; }, 900);
        }
      });
    }, { threshold: .12, rootMargin: '0px 0px -40px 0px' });
    items.forEach(el => io.observe(el));
  };

  document.addEventListener('DOMContentLoaded', () => {
    CF.icons();
    CF.reveal();
  });
})();
