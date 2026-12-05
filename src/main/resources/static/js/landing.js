/* =========================================================
   CASHFLOW — interaksi landing page
   ========================================================= */
(function () {
  'use strict';

  const nav = document.getElementById('nav');
  const toggle = document.getElementById('navToggle');
  const menu = document.getElementById('mobileMenu');

  /* Navbar: bayangan saat scroll */
  const onScroll = () => nav.classList.toggle('is-scrolled', window.scrollY > 8);
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();

  /* Mobile menu */
  const setMenu = (open) => {
    toggle.setAttribute('aria-expanded', String(open));
    toggle.setAttribute('aria-label', open ? 'Tutup menu' : 'Buka menu');
    menu.hidden = !open;
    document.body.style.overflow = open ? 'hidden' : '';
  };
  toggle.addEventListener('click', () => setMenu(menu.hidden));
  menu.querySelectorAll('a').forEach(a => a.addEventListener('click', () => setMenu(false)));
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && !menu.hidden) setMenu(false); });
  window.addEventListener('resize', () => { if (window.innerWidth >= 1024 && !menu.hidden) setMenu(false); });

  /* Navigasi aktif sesuai section yang terlihat */
  const links = document.querySelectorAll('.nav-links a');
  const sections = [...links].map(a => document.querySelector(a.getAttribute('href'))).filter(Boolean);
  if ('IntersectionObserver' in window) {
    const io = new IntersectionObserver((entries) => {
      entries.forEach(entry => {
        if (!entry.isIntersecting) return;
        links.forEach(a => a.classList.toggle('is-active', a.getAttribute('href') === '#' + entry.target.id));
      });
    }, { rootMargin: '-45% 0px -50% 0px' });
    sections.forEach(s => io.observe(s));
  }

  /* FAQ accordion (satu terbuka dalam satu waktu) */
  const items = document.querySelectorAll('.faq-item');
  items.forEach(item => {
    const btn = item.querySelector('.faq-q');
    btn.addEventListener('click', () => {
      const willOpen = !item.classList.contains('is-open');
      items.forEach(other => {
        other.classList.remove('is-open');
        other.querySelector('.faq-q').setAttribute('aria-expanded', 'false');
      });
      if (willOpen) {
        item.classList.add('is-open');
        btn.setAttribute('aria-expanded', 'true');
      }
    });
  });

  /* Stagger animasi kartu */
  document.querySelectorAll('.feature-grid .reveal, .steps .reveal, .faq .reveal').forEach((el, i) => {
    el.style.transitionDelay = (i % 5) * 60 + 'ms';
  });
})();

/* =========================================================
   Tambahan Interaktif: Scroll progress, Preview switcher,
   Role tabs, & Back-to-top
   ========================================================= */
(function () {
  'use strict';

  /* Scroll progress bar + tombol back-to-top */
  const progressBar = document.getElementById('scrollProgress');
  const backTop = document.getElementById('backTop');
  const updateScroll = () => {
    const doc = document.documentElement;
    const max = doc.scrollHeight - doc.clientHeight;
    if (progressBar && max > 0) {
      progressBar.style.width = Math.min(100, (window.scrollY / max) * 100) + '%';
    }
    if (backTop) backTop.hidden = window.scrollY < 450;
  };
  window.addEventListener('scroll', updateScroll, { passive: true });
  updateScroll();
  if (backTop) backTop.addEventListener('click', () => window.scrollTo({ top: 0, behavior: 'smooth' }));

  /* Hero preview interaktif (Dashboard / Kasir / Stok / Laporan) */
  const pvUrls = {
    dashboard: 'app.cashflow.id/dashboard',
    cashier: 'app.cashflow.id/cashier',
    stock: 'app.cashflow.id/inventory',
    report: 'app.cashflow.id/reports'
  };
  const pvTriggers = document.querySelectorAll('[data-pv]');
  const pvPanels = document.querySelectorAll('[data-pv-panel]');
  const pvUrlText = document.getElementById('pvUrlText');
  pvTriggers.forEach(btn => {
    btn.addEventListener('click', () => {
      const target = btn.dataset.pv;
      pvTriggers.forEach(b => b.classList.toggle('is-active', b.dataset.pv === target));
      pvPanels.forEach(p => p.classList.toggle('is-active', p.dataset.pvPanel === target));
      if (pvUrlText && pvUrls[target]) pvUrlText.textContent = pvUrls[target];
    });
  });

  /* Role Showcase Tabs (Owner / Admin / Kasir) */
  const roleTabs = document.querySelectorAll('[data-role-tab]');
  const rolePanels = document.querySelectorAll('[data-role-panel]');
  roleTabs.forEach(tab => {
    tab.addEventListener('click', () => {
      const target = tab.dataset.roleTab;
      roleTabs.forEach(t => t.classList.toggle('is-active', t.dataset.roleTab === target));
      rolePanels.forEach(p => p.classList.toggle('is-active', p.dataset.rolePanel === target));
    });
  });
})();

/* =========================================================
   Dia Text Reveal — adaptasi Magic UI (vanilla JS)
   Band gradien horizontal menyapu teks, lalu berhenti
   di gradien akhir. Tanpa dependensi React/Motion.
   ========================================================= */
(function () {
  'use strict';

  const BAND_HALF = 17;
  const SWEEP_START = -BAND_HALF;
  const SWEEP_END = 100 + BAND_HALF;
  const DEFAULT_COLORS = ['#60A5FA', '#2563EB', '#0EA5E9', '#34D399', '#16A34A'];
  const DEFAULT_GRADIENT = [
    { color: '#2563EB', pos: 0 },
    { color: '#0EA5E9', pos: 0.6 },
    { color: '#16A34A', pos: 1 }
  ];
  const easeSweep = t => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);

  function parseColor(value) {
    const c = String(value).trim();
    if (c.charAt(0) === '#') {
      let hex = c.slice(1);
      if (hex.length === 3) hex = hex.split('').map(x => x + x).join('');
      const n = parseInt(hex, 16);
      return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
    }
    const m = c.match(/rgba?\(([^)]+)\)/);
    if (m) {
      const p = m[1].split(',').map(Number);
      return [p[0] || 0, p[1] || 0, p[2] || 0];
    }
    return [0, 0, 0];
  }

  function rgbString(rgb) {
    return 'rgb(' + rgb.map(v => Math.round(v)).join(', ') + ')';
  }

  function sampleGradient(stops, pct) {
    const t = Math.max(0, Math.min(1, pct / 100));
    if (t <= stops[0].pos) return stops[0].color;
    for (let i = 1; i < stops.length; i++) {
      const a = stops[i - 1];
      const b = stops[i];
      if (t <= b.pos) {
        const local = (t - a.pos) / ((b.pos - a.pos) || 1);
        const ca = parseColor(a.color);
        const cb = parseColor(b.color);
        return rgbString(ca.map((v, j) => v + (cb[j] - v) * local));
      }
    }
    return stops[stops.length - 1].color;
  }

  function finalGradient(stops) {
    return 'linear-gradient(90deg, ' + stops.map(s => {
      const pct = (s.pos * 100).toFixed(2).replace(/\.?0+$/, '');
      return s.color + ' ' + pct + '%';
    }).join(', ') + ')';
  }

  function buildGradient(pos, colors, stops) {
    const bandStart = pos - BAND_HALF;
    const bandEnd = pos + BAND_HALF;

    if (bandStart >= 100) return finalGradient(stops);

    const parts = [];

    if (bandStart > 0) {
      parts.push(stops[0].color + ' 0%');
      stops.forEach(s => {
        const pct = s.pos * 100;
        if (pct > 0 && pct < bandStart) parts.push(s.color + ' ' + pct.toFixed(2) + '%');
      });
      parts.push(sampleGradient(stops, bandStart) + ' ' + bandStart.toFixed(2) + '%');
    }

    const n = colors.length;
    colors.forEach((color, i) => {
      const pct = n === 1 ? pos : bandStart + (i / (n - 1)) * BAND_HALF * 2;
      parts.push(color + ' ' + pct.toFixed(2) + '%');
    });

    if (bandEnd < 100) {
      parts.push('transparent ' + bandEnd.toFixed(2) + '%', 'transparent 100%');
    }

    return 'linear-gradient(90deg, ' + parts.join(', ') + ')';
  }

  function parseColors(value) {
    return String(value || '').split(',').map(s => s.trim()).filter(Boolean);
  }

  function parseGradient(value) {
    if (!value) return DEFAULT_GRADIENT.map(s => ({ color: s.color, pos: s.pos }));
    const stops = String(value).split(',').map(part => {
      const m = part.trim().match(/^(.+?)\s+(-?\d+(?:\.\d+)?)%$/);
      return m ? { color: m[1].trim(), pos: parseFloat(m[2]) / 100 } : null;
    }).filter(Boolean);
    return stops.length ? stops.sort((a, b) => a.pos - b.pos) : DEFAULT_GRADIENT.map(s => ({ color: s.color, pos: s.pos }));
  }

  function initDiaText(el) {
    const colors = parseColors(el.dataset.diaColors);
    const stops = parseGradient(el.dataset.diaGradient);
    const band = colors.length ? colors : DEFAULT_COLORS;
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    const apply = pos => { el.style.backgroundImage = buildGradient(pos, band, stops); };

    el.style.webkitBackgroundClip = 'text';
    el.style.backgroundClip = 'text';
    el.style.color = 'transparent';

    if (reduced) {
      apply(SWEEP_END);
      return;
    }

    // Mulai dari keadaan tersembunyi agar tidak ada kilatan gradien penuh.
    apply(SWEEP_START);

    let played = false;
    const play = () => {
      if (played) return;
      played = true;

      const duration = 1500;
      const delay = 150;
      const start = performance.now() + delay;

      const frame = now => {
        const raw = Math.min(1, Math.max(0, (now - start) / duration));
        apply(SWEEP_START + (SWEEP_END - SWEEP_START) * easeSweep(raw));
        if (raw < 1) requestAnimationFrame(frame);
        else apply(SWEEP_END);
      };

      requestAnimationFrame(frame);
    };

    if ('IntersectionObserver' in window) {
      const io = new IntersectionObserver(entries => {
        entries.forEach(entry => {
          if (!entry.isIntersecting) return;
          io.disconnect();
          play();
        });
      }, { threshold: 0.15 });
      io.observe(el);
    } else {
      play();
    }
  }

  document.querySelectorAll('[data-dia-text]').forEach(initDiaText);
})();
