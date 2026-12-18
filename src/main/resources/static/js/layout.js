/* =========================================================
   CASHFLOW — Layout, Sidebar Drawer, Modal & Onboarding Tour
   ========================================================= */
(function () {
  'use strict';

  const CF = window.CF = window.CF || {};

  /* ---------- Sidebar mobile drawer ---------- */
  const sidebar = document.getElementById('sidebar');
  const backdrop = document.getElementById('sidebarBackdrop');
  const openBtn = document.getElementById('menuToggle');
  const closeBtn = document.getElementById('sidebarClose');

  function isRailMode() {
    return window.matchMedia('(min-width: 768px)').matches;
  }
  function isDrawerMode() {
    return !isRailMode();
  }

  function toggleSidebar(open) {
    if (!sidebar) return;
    sidebar.style.transition = '';
    sidebar.style.transform = '';
    sidebar.classList.toggle('is-open', open);
    if (backdrop) backdrop.classList.toggle('is-open', open);
    document.body.style.overflow = open ? 'hidden' : '';
  }

  function setRailExpanded(expanded) {
    if (!sidebar) return;
    sidebar.classList.toggle('is-touch-expanded', expanded);
  }

  if (openBtn) openBtn.addEventListener('click', () => toggleSidebar(true));
  if (closeBtn) closeBtn.addEventListener('click', () => toggleSidebar(false));
  if (backdrop) backdrop.addEventListener('click', () => toggleSidebar(false));

  /* Tutup drawer (HP) atau kecilkan rail (iPad) saat klik menu / klik di luar sidebar */
  if (sidebar) {
    sidebar.addEventListener('click', (e) => {
      if (isDrawerMode() && e.target.closest('a.nav-item, a.sidebar-biz')) {
        toggleSidebar(false);
      } else if (isRailMode() && sidebar.classList.contains('is-touch-expanded') && e.target.closest('a.nav-item, a.sidebar-biz')) {
        setRailExpanded(false);
      }
    });
  }
  document.addEventListener('click', (e) => {
    if (isRailMode() && sidebar && sidebar.classList.contains('is-touch-expanded')) {
      if (!e.target.closest('#sidebar')) setRailExpanded(false);
    }
  });

  /* Gesture swipe:
     - HP (< 768px): slide kanan dari tepi kiri untuk buka drawer, slide kiri untuk tutup drawer
     - iPad/Tablet (>= 768px): slide kanan pada sidebar minimized untuk melebar (264px), slide kiri untuk mengecilkan kembali (72px) */
  let touchStartX = 0;
  let touchStartY = 0;
  let swipeMode = null; // 'drawer-open' | 'drawer-close' | 'rail-expand' | 'rail-collapse' | null
  let lastDx = 0;

  document.addEventListener('touchstart', (e) => {
    if (!sidebar || e.touches.length !== 1) return;
    const t = e.touches[0];
    touchStartX = t.clientX;
    touchStartY = t.clientY;
    lastDx = 0;

    if (isDrawerMode()) {
      if (sidebar.classList.contains('is-open')) {
        swipeMode = 'drawer-close';
      } else if (touchStartX <= 32) {
        swipeMode = 'drawer-open';
      } else {
        swipeMode = null;
      }
    } else {
      const expanded = sidebar.classList.contains('is-touch-expanded') || sidebar.classList.contains('is-pinned');
      if (expanded && touchStartX <= 280) {
        swipeMode = 'rail-collapse';
      } else if (!expanded && touchStartX <= 92) {
        swipeMode = 'rail-expand';
      } else {
        swipeMode = null;
      }
    }
  }, { passive: true });

  document.addEventListener('touchmove', (e) => {
    if (!swipeMode || !sidebar || e.touches.length !== 1) return;
    const t = e.touches[0];
    const dx = t.clientX - touchStartX;
    const dy = t.clientY - touchStartY;
    if (Math.abs(dy) > Math.abs(dx) * 1.2 && Math.abs(lastDx) < 12) {
      swipeMode = null;
      sidebar.style.transition = '';
      sidebar.style.transform = '';
      return;
    }
    lastDx = dx;
    if (swipeMode === 'drawer-close' && dx < 0) {
      sidebar.style.transition = 'none';
      sidebar.style.transform = 'translateX(' + Math.max(dx, -280) + 'px)';
    }
  }, { passive: true });

  document.addEventListener('touchend', () => {
    if (!swipeMode || !sidebar) return;
    sidebar.style.transition = '';
    sidebar.style.transform = '';
    if (swipeMode === 'drawer-close' && lastDx < -50) {
      toggleSidebar(false);
    } else if (swipeMode === 'drawer-open' && lastDx > 50) {
      toggleSidebar(true);
    } else if (swipeMode === 'rail-expand' && lastDx > 32) {
      setRailExpanded(true);
    } else if (swipeMode === 'rail-collapse' && lastDx < -32) {
      setRailExpanded(false);
      if (sidebar.classList.contains('is-pinned')) {
        localStorage.setItem('cf_sidebar_pinned', 'false');
        applyPinnedState(false);
      }
    }
    swipeMode = null;
    lastDx = 0;
  }, { passive: true });

  /* ---------- Sidebar desktop pin toggle (default: minimized icon rail) ---------- */
  const pinBtn = document.getElementById('sidebarPin');
  function applyPinnedState(pinned) {
    if (!sidebar) return;
    sidebar.classList.toggle('is-pinned', pinned);
    document.body.classList.toggle('sidebar-pinned', pinned);
    if (pinBtn) {
      pinBtn.setAttribute('aria-pressed', String(pinned));
      pinBtn.title = pinned ? 'Lepas kunci sidebar (kembali minimize)' : 'Kunci sidebar agar tetap melebar';
    }
  }
  if (sidebar && pinBtn) {
    const saved = localStorage.getItem('cf_sidebar_pinned') === 'true';
    applyPinnedState(saved);
    pinBtn.addEventListener('click', () => {
      const next = !sidebar.classList.contains('is-pinned');
      localStorage.setItem('cf_sidebar_pinned', String(next));
      applyPinnedState(next);
      pinBtn.blur();
    });
  }

  /* ---------- Generic Modal Helpers ---------- */
  CF.openModal = function (id) {
    const el = document.getElementById(id);
    if (el) {
      el.classList.add('is-open');
      document.body.style.overflow = 'hidden';
      CF.icons();
    }
  };
  CF.closeModal = function (id) {
    const el = document.getElementById(id);
    if (el) {
      el.classList.remove('is-open');
      document.body.style.overflow = '';
    }
  };

  document.addEventListener('click', (e) => {
    const opener = e.target.closest('[data-modal-open]');
    if (opener) {
      e.preventDefault();
      CF.openModal(opener.dataset.modalOpen);
    }
    const closer = e.target.closest('[data-modal-close]');
    if (closer) {
      e.preventDefault();
      CF.closeModal(closer.dataset.modalClose);
    }
    if (e.target.classList.contains('modal-backdrop') && e.target.id !== 'onboardingModal') {
      e.target.classList.remove('is-open');
      document.body.style.overflow = '';
    }
  });

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      toggleSidebar(false);
      document.querySelectorAll('.modal-backdrop.is-open').forEach(m => {
        if (m.id !== 'onboardingModal') m.classList.remove('is-open');
      });
      document.body.style.overflow = '';
    }
  });

  /* ---------- Interactive Onboarding System ---------- */
  let obSteps = [];
  let obIndex = 0;

  function renderOnboardingStep() {
    if (!obSteps.length) return;
    const step = obSteps[obIndex];
    const total = obSteps.length;
    const pct = Math.round(((obIndex + 1) / total) * 100);

    const bar = document.getElementById('obProgressBar');
    const badge = document.getElementById('obStepBadge');
    const iconBox = document.getElementById('obIconBox');
    const title = document.getElementById('obTitle');
    const desc = document.getElementById('obDesc');
    const goLink = document.getElementById('obGoLink');
    const checklist = document.getElementById('obChecklist');
    const prevBtn = document.getElementById('obPrevBtn');
    const nextBtn = document.getElementById('obNextBtn');
    const doneBtn = document.getElementById('obDoneBtn');

    if (bar) bar.style.width = pct + '%';
    if (badge) badge.textContent = 'Langkah ' + (obIndex + 1) + ' dari ' + total + ' (' + pct + '%)';
    if (iconBox) iconBox.innerHTML = '<i data-lucide="' + (step.icon || 'sparkles') + '"></i>';
    if (title) title.textContent = step.title;
    if (desc) desc.textContent = step.description;
    if (goLink) {
      goLink.href = step.url || '/dashboard';
      goLink.style.display = step.url ? 'inline-flex' : 'none';
    }

    if (checklist) {
      checklist.innerHTML = '';
      obSteps.forEach((s, idx) => {
        const div = document.createElement('div');
        div.className = 'ob-check-item' + (idx === obIndex ? ' is-current' : (idx < obIndex ? ' is-done' : ''));
        div.innerHTML = '<i data-lucide="' + (idx < obIndex ? 'check-circle-2' : (idx === obIndex ? 'arrow-right-circle' : 'circle')) + '" style="width:15px;height:15px;"></i>'
          + '<span>' + (idx + 1) + '. ' + s.title + '</span>';
        div.addEventListener('click', () => { obIndex = idx; renderOnboardingStep(); });
        checklist.appendChild(div);
      });
    }

    if (prevBtn) prevBtn.style.display = obIndex > 0 ? 'inline-flex' : 'none';
    if (nextBtn) nextBtn.style.display = obIndex < total - 1 ? 'inline-flex' : 'none';
    if (doneBtn) doneBtn.style.display = obIndex === total - 1 ? 'inline-flex' : 'none';
    CF.icons();
  }

  async function finishOnboarding(showToast) {
    try {
      await fetch('/api/onboarding/complete', {
        method: 'POST',
        headers: Object.assign({ 'Content-Type': 'application/json' }, CF.csrfHeaders())
      });
    } catch (_) {}
    CF.closeModal('onboardingModal');
    if (showToast) CF.toast('Panduan selesai! Anda dapat membukanya kembali di menu Bantuan.', 'success');
  }

  CF.startOnboarding = async function (forceOpen) {
    const modal = document.getElementById('onboardingModal');
    if (!modal) return;
    try {
      const res = await fetch('/api/onboarding/status');
      if (!res.ok) return;
      const data = await res.json();
      obSteps = data.steps || [];
      obIndex = 0;
      if (forceOpen || !data.completed) {
        renderOnboardingStep();
        CF.openModal('onboardingModal');
      }
    } catch (_) {}
  };

  document.addEventListener('DOMContentLoaded', () => {
    const prevBtn = document.getElementById('obPrevBtn');
    const nextBtn = document.getElementById('obNextBtn');
    const doneBtn = document.getElementById('obDoneBtn');
    const skipBtn = document.getElementById('obSkipBtn');

    if (prevBtn) prevBtn.addEventListener('click', () => { if (obIndex > 0) { obIndex--; renderOnboardingStep(); } });
    if (nextBtn) nextBtn.addEventListener('click', () => { if (obIndex < obSteps.length - 1) { obIndex++; renderOnboardingStep(); } });
    if (doneBtn) doneBtn.addEventListener('click', () => finishOnboarding(true));
    if (skipBtn) skipBtn.addEventListener('click', () => finishOnboarding(false));

    // Auto-open onboarding only on first login (when not yet completed)
    const body = document.body;
    if (body && body.dataset.onboardingCompleted === 'false') {
      CF.startOnboarding(false);
    }
  });
})();

/* =========================================================
   CASHFLOW — PJAX Smooth Navigation (Pindah Menu Tanpa Reload)
   ========================================================= */
(function () {
  'use strict';

  const GLOBAL_SCRIPTS = ['lucide.min.js', '/js/app.js', '/js/layout.js'];
  let navBusy = false;

  function ensureBar() {
    let bar = document.getElementById('pjaxBar');
    if (!bar) {
      bar = document.createElement('div');
      bar.id = 'pjaxBar';
      bar.className = 'pjax-bar';
      document.body.appendChild(bar);
    }
    return bar;
  }

  function isGlobalScript(src) {
    return src && GLOBAL_SCRIPTS.some(g => src.includes(g));
  }

  function syncStylesheets(newDoc) {
    /* Sinkronkan meta mata uang & zona waktu terbaru setelah navigasi PJAX */
    ['cf-currency', 'cf-currency-symbol', 'cf-timezone'].forEach(name => {
      const fresh = newDoc.querySelector('meta[name="' + name + '"]');
      const cur = document.querySelector('meta[name="' + name + '"]');
      if (fresh && cur) cur.setAttribute('content', fresh.getAttribute('content') || '');
    });
    const existing = new Set(Array.from(document.querySelectorAll('head link[rel="stylesheet"]')).map(l => l.getAttribute('href')));
    const promises = [];
    newDoc.querySelectorAll('head link[rel="stylesheet"]').forEach(link => {
      const href = link.getAttribute('href');
      if (href && !existing.has(href)) {
        const el = document.createElement('link');
        el.rel = 'stylesheet';
        el.href = href;
        promises.push(new Promise(resolve => { el.onload = resolve; el.onerror = resolve; }));
        document.head.appendChild(el);
      }
    });
    return Promise.all(promises);
  }

  function runPageScripts(newDoc) {
    // Hapus skrip halaman dinamis sebelumnya
    document.querySelectorAll('script[data-pjax-script]').forEach(s => s.remove());
    const scripts = Array.from(newDoc.querySelectorAll('body script')).filter(s => {
      const src = s.getAttribute('src');
      return !isGlobalScript(src);
    });

    return scripts.reduce((chain, oldScript) => chain.then(() => new Promise(resolve => {
      const src = oldScript.getAttribute('src');
      // Hindari muat ulang library vendor berat jika sudah ada di halaman
      if (src && src.includes('chart.umd.min.js') && window.Chart) return resolve();
      if (src && src.includes('qrcode.min.js') && window.QRCode) return resolve();

      const s = document.createElement('script');
      s.setAttribute('data-pjax-script', '1');
      if (src) {
        s.src = src;
        s.onload = resolve;
        s.onerror = resolve;
        document.body.appendChild(s);
      } else {
        s.textContent = oldScript.textContent;
        document.body.appendChild(s);
        resolve();
      }
    })), Promise.resolve());
  }

  function updateActiveNav(pathname) {
    document.querySelectorAll('.sidebar-nav a.nav-item').forEach(a => {
      const href = new URL(a.href, window.location.origin).pathname;
      const active = href === '/dashboard'
        ? pathname === '/dashboard'
        : pathname === href || pathname.startsWith(href + '/');
      a.classList.toggle('is-active', active);
    });
  }

  async function navigate(url, pushState) {
    if (navBusy) return;
    navBusy = true;
    const bar = ensureBar();
    const main = document.querySelector('main.page-content');
    bar.classList.remove('is-done');
    bar.classList.add('is-loading');
    if (main) main.classList.add('is-swapping');

    try {
      const res = await fetch(url, {
        credentials: 'same-origin',
        headers: { 'X-Requested-With': 'XMLHttpRequest' }
      });
      const finalUrl = res.url || url;
      const finalPath = new URL(finalUrl, window.location.origin).pathname;

      // Jika dialihkan ke halaman login/publik atau bukan HTML, lakukan reload normal
      const ctype = res.headers.get('content-type') || '';
      if (!res.ok || !ctype.includes('text/html') || finalPath === '/login' || finalPath === '/') {
        window.location.href = finalUrl;
        return;
      }

      const html = await res.text();
      const newDoc = new DOMParser().parseFromString(html, 'text/html');
      const newMain = newDoc.querySelector('main.page-content');
      if (!newMain || !main) {
        window.location.href = finalUrl;
        return;
      }

      // 1. Pastikan stylesheet halaman (mis. pos.css) termuat sebelum konten tampil
      await syncStylesheets(newDoc);

      // 2. Perbarui title, topbar, dan token CSRF meta
      document.title = newDoc.title || document.title;
      const newCsrf = newDoc.querySelector('meta[name="_csrf"]');
      const curCsrf = document.querySelector('meta[name="_csrf"]');
      if (newCsrf && curCsrf) curCsrf.content = newCsrf.content;

      const curTopTitle = document.querySelector('.topbar-title');
      const newTopTitle = newDoc.querySelector('.topbar-title');
      if (curTopTitle && newTopTitle) curTopTitle.textContent = newTopTitle.textContent;

      const curTopRight = document.querySelector('.topbar-right');
      const newTopRight = newDoc.querySelector('.topbar-right');
      if (curTopRight && newTopRight) curTopRight.innerHTML = newTopRight.innerHTML;

      // 3. Ganti modal halaman (pertahankan onboardingModal)
      document.querySelectorAll('body > .modal-backdrop').forEach(m => {
        if (m.id !== 'onboardingModal') m.remove();
      });
      const onboarding = document.getElementById('onboardingModal');
      newDoc.querySelectorAll('body > .modal-backdrop').forEach(m => {
        if (m.id !== 'onboardingModal') {
          const cloned = document.importNode(m, true);
          if (onboarding) onboarding.before(cloned);
          else document.body.appendChild(cloned);
        }
      });

      // 4. Tukar konten utama dengan animasi masuk halus
      main.innerHTML = newMain.innerHTML;
      main.classList.remove('is-swapping', 'is-entered');
      void main.offsetWidth;
      main.classList.add('is-entered');

      // 5. Perbarui URL & menu aktif
      if (pushState) history.pushState({ pjax: true }, '', finalUrl);
      updateActiveNav(finalPath);
      window.scrollTo({ top: 0, behavior: 'instant' });

      // Tutup drawer mobile jika sedang terbuka
      const sb = document.getElementById('sidebar');
      const bd = document.getElementById('sidebarBackdrop');
      if (sb && sb.classList.contains('is-open')) {
        sb.classList.remove('is-open');
        if (bd) bd.classList.remove('is-open');
        document.body.style.overflow = '';
      }

      // 6. Jalankan ulang ikon & skrip halaman baru
      if (window.CF) CF.icons();
      await runPageScripts(newDoc);
      if (window.CF) CF.icons();
    } catch (_) {
      window.location.href = url;
    } finally {
      navBusy = false;
      bar.classList.remove('is-loading');
      bar.classList.add('is-done');
    }
  }

  // Intercept klik menu sidebar & tombol Kasir di topbar
  document.addEventListener('click', (e) => {
    if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    const link = e.target.closest('.sidebar-nav a.nav-item, a.sidebar-biz, .topbar a[href^="/"]');
    if (!link) return;
    if (link.target && link.target !== '_self') return;
    const url = new URL(link.href, window.location.origin);
    if (url.origin !== window.location.origin) return;
    if (url.pathname.startsWith('/reports/export/')) return;
    if (url.pathname === window.location.pathname && url.search === window.location.search) {
      e.preventDefault();
      return;
    }
    e.preventDefault();
    navigate(url.href, true);
  });

  // Dukung tombol Back / Forward browser
  window.addEventListener('popstate', () => {
    navigate(window.location.href, false);
  });

  /* Delegated dropdown Notifikasi Stok Menipis di topbar (tetap aktif pasca PJAX) */
  document.addEventListener('click', (e) => {
    const btn = e.target.closest && e.target.closest('#lowStockNotifBtn');
    const pop = document.getElementById('lowStockPopover');
    if (!pop) return;
    if (btn) {
      e.stopPropagation();
      const willOpen = pop.hidden;
      pop.hidden = !willOpen;
      btn.setAttribute('aria-expanded', String(willOpen));
      return;
    }
    if (!pop.hidden && (!(e.target.closest && e.target.closest('#lowStockNotifWrap')) || e.target.closest('.notif-foot a'))) {
      pop.hidden = true;
      const b = document.getElementById('lowStockNotifBtn');
      if (b) b.setAttribute('aria-expanded', 'false');
    }
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      const pop = document.getElementById('lowStockPopover');
      if (pop && !pop.hidden) {
        pop.hidden = true;
        const b = document.getElementById('lowStockNotifBtn');
        if (b) b.setAttribute('aria-expanded', 'false');
      }
    }
  });
})();
