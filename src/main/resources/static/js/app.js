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

  /** Format nominal uang mengikuti mata uang usaha di Pengaturan. */
  CF.currencySymbol = function () {
    const meta = document.querySelector('meta[name="cf-currency-symbol"]');
    return (meta && meta.content) ? meta.content : 'Rp';
  };
  CF.rupiah = function (value) {
    const num = new Intl.NumberFormat('id-ID', { maximumFractionDigits: 0 }).format(Math.round(Number(value) || 0));
    return CF.currencySymbol() + ' ' + num;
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

/* =========================================================
   CASHFLOW — Custom Confirm Modal (Pengganti confirm browser)
   ========================================================= */
(function () {
  'use strict';

  const CF = window.CF = window.CF || {};

  CF.confirm = function (opts) {
    const o = typeof opts === 'string' ? { message: opts } : (opts || {});
    const type = o.type || 'danger';
    const title = o.title || 'Konfirmasi Tindakan';
    const message = o.message || 'Apakah Anda yakin ingin melanjutkan?';
    const okText = o.okText || 'Ya, Lanjutkan';
    const cancelText = o.cancelText || 'Batal';
    const iconMap = {
      danger: 'alert-triangle',
      warning: 'alert-circle',
      success: 'package-check',
      primary: 'help-circle'
    };
    const btnClassMap = {
      danger: 'btn-danger',
      warning: 'btn-primary',
      success: 'btn-success',
      primary: 'btn-primary'
    };

    return new Promise((resolve) => {
      const backdrop = document.createElement('div');
      backdrop.className = 'cf-confirm-backdrop';
      backdrop.setAttribute('role', 'alertdialog');
      backdrop.setAttribute('aria-modal', 'true');

      const card = document.createElement('div');
      card.className = 'cf-confirm-card';

      const iconWrap = document.createElement('div');
      iconWrap.className = 'cf-confirm-icon ' + type;
      const iconEl = document.createElement('i');
      iconEl.setAttribute('data-lucide', iconMap[type] || 'alert-triangle');
      iconWrap.appendChild(iconEl);

      const h3 = document.createElement('h3');
      h3.className = 'cf-confirm-title';
      h3.textContent = title;

      const p = document.createElement('p');
      p.className = 'cf-confirm-msg';
      p.textContent = message;

      const actions = document.createElement('div');
      actions.className = 'cf-confirm-actions';

      const cancelBtn = document.createElement('button');
      cancelBtn.type = 'button';
      cancelBtn.className = 'btn btn-secondary';
      cancelBtn.textContent = cancelText;

      const okBtn = document.createElement('button');
      okBtn.type = 'button';
      okBtn.className = 'btn ' + (btnClassMap[type] || 'btn-danger');
      okBtn.textContent = okText;

      actions.append(cancelBtn, okBtn);
      card.append(iconWrap, h3, p, actions);
      backdrop.appendChild(card);
      document.body.appendChild(backdrop);
      if (CF.icons) CF.icons();

      const prevOverflow = document.body.style.overflow;
      document.body.style.overflow = 'hidden';

      requestAnimationFrame(() => backdrop.classList.add('is-open'));
      setTimeout(() => (type === 'danger' ? cancelBtn : okBtn).focus(), 40);

      let closed = false;
      function close(result) {
        if (closed) return;
        closed = true;
        document.removeEventListener('keydown', onKey);
        backdrop.classList.remove('is-open');
        document.body.style.overflow = prevOverflow;
        setTimeout(() => backdrop.remove(), 200);
        resolve(result);
      }

      function onKey(e) {
        if (e.key === 'Escape') close(false);
      }

      document.addEventListener('keydown', onKey);
      cancelBtn.addEventListener('click', () => close(false));
      okBtn.addEventListener('click', () => close(true));
      backdrop.addEventListener('click', (e) => { if (e.target === backdrop) close(false); });
    });
  };

  // Delegated interceptor untuk semua form dengan atribut data-confirm
  document.addEventListener('submit', (e) => {
    const form = e.target;
    if (!form || !form.matches || !form.matches('form[data-confirm]')) return;
    if (form.dataset.confirmBypass === '1') {
      delete form.dataset.confirmBypass;
      return;
    }
    e.preventDefault();
    CF.confirm({
      title: form.dataset.confirmTitle || 'Konfirmasi Tindakan',
      message: form.dataset.confirm,
      okText: form.dataset.confirmOk || 'Ya, Lanjutkan',
      cancelText: form.dataset.confirmCancel || 'Batal',
      type: form.dataset.confirmType || 'danger'
    }).then((confirmed) => {
      if (confirmed) {
        form.dataset.confirmBypass = '1';
        form.submit();
      }
    });
  });
})();

/* =========================================================
   CASHFLOW — Animated Theme Toggler (Magic UI View Transition)
   Efek lingkaran clip-path menyebar dari tombol toggle tema.
   ========================================================= */
(function () {
  'use strict';

  const CF = window.CF = window.CF || {};
  const STORAGE_KEY = 'cashflow-theme';

  function getTheme() {
    return document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
  }

  function syncButtons(theme) {
    const isDark = theme === 'dark';
    document.querySelectorAll('[data-theme-toggle]').forEach(btn => {
      btn.setAttribute('aria-pressed', String(isDark));
      btn.setAttribute('aria-label', isDark ? 'Ganti ke mode terang' : 'Ganti ke mode gelap');
      btn.setAttribute('title', isDark ? 'Mode terang' : 'Mode gelap');
    });
  }

  function applyTheme(theme) {
    const isDark = theme === 'dark';
    if (isDark) {
      document.documentElement.setAttribute('data-theme', 'dark');
    } else {
      document.documentElement.removeAttribute('data-theme');
    }
    try { localStorage.setItem(STORAGE_KEY, theme); } catch (_) {}
    syncButtons(theme);
    window.dispatchEvent(new CustomEvent('cashflow:themechange', { detail: { theme } }));
  }

  CF.toggleTheme = function (triggerEl) {
    const next = getTheme() === 'dark' ? 'light' : 'dark';
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    if (!document.startViewTransition || reduced || !triggerEl) {
      applyTheme(next);
      return;
    }

    const rect = triggerEl.getBoundingClientRect();
    const x = rect.left + rect.width / 2;
    const y = rect.top + rect.height / 2;
    const maxRadius = Math.hypot(
      Math.max(x, window.innerWidth - x),
      Math.max(y, window.innerHeight - y)
    );

    const transition = document.startViewTransition(() => {
      applyTheme(next);
    });

    transition.ready.then(() => {
      document.documentElement.animate(
        {
          clipPath: [
            `circle(0px at ${x}px ${y}px)`,
            `circle(${maxRadius}px at ${x}px ${y}px)`
          ]
        },
        {
          duration: 460,
          easing: 'ease-in-out',
          pseudoElement: '::view-transition-new(root)'
        }
      );
    }).catch(() => {});
  };

  /* Delegated click agar tetap aktif setelah PJAX navigasi */
  document.addEventListener('click', (e) => {
    const btn = e.target.closest && e.target.closest('[data-theme-toggle]');
    if (!btn) return;
    CF.toggleTheme(btn);
  });

  document.addEventListener('DOMContentLoaded', () => {
    syncButtons(getTheme());
  });
})();
