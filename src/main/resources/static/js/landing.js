/* =========================================================
   CASHFLOW — interaksi landing page
   ========================================================= */
(function () {
  'use strict';

  const nav = document.getElementById('nav');
  const toggle = document.getElementById('navToggle');
  const menu = document.getElementById('mobileMenu');

  /* Navbar: transparan & logo solid putih di paling atas -> backdrop frosted + logo asli saat scroll */
  const onScroll = () => {
    nav.classList.toggle('is-scrolled', window.scrollY > 24);
  };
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

/* =========================================================
   Hero Organic Random-Moving Mesh Gradient (Canvas 2D)
   Orb cahaya biru/cyan bergerak acak menuju target waypoint
   baru secara halus dan tidak berulang monoton.
   ========================================================= */
(function () {
  'use strict';

  const canvas = document.getElementById('heroMeshCanvas');
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  const hero = canvas.closest('.hero') || canvas.parentElement;
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const rand = (min, max) => min + Math.random() * (max - min);

  /* Palet warna biru cerah & putih */
  const PALETTE = [
    { color: 'rgba(255, 255, 255, 0.62)', rMin: 0.34, rMax: 0.56, speed: 0.000065, bx: 0.82, by: 0.34 },
    { color: 'rgba(59, 130, 246, 0.86)',  rMin: 0.44, rMax: 0.68, speed: 0.000050, bx: 0.46, by: 0.40 },
    { color: 'rgba(239, 246, 255, 0.56)', rMin: 0.30, rMax: 0.52, speed: 0.000070, bx: 0.76, by: 0.76 },
    { color: 'rgba(96, 165, 250, 0.72)',  rMin: 0.32, rMax: 0.54, speed: 0.000058, bx: 0.36, by: 0.82 },
    { color: 'rgba(37, 99, 235, 0.84)',   rMin: 0.38, rMax: 0.64, speed: 0.000046, bx: 0.22, by: 0.48 },
    { color: 'rgba(56, 189, 248, 0.58)',  rMin: 0.34, rMax: 0.56, speed: 0.000042, bx: 0.14, by: 0.18 }
  ];

  const orbs = PALETTE.map(p => ({
    color: p.color,
    rMin: p.rMin,
    rMax: p.rMax,
    speed: p.speed,
    x: p.bx,
    y: p.by,
    vx: 0,
    vy: 0,
    tx: rand(0.08, 0.92),
    ty: rand(0.08, 0.92),
    r: rand(p.rMin, p.rMax),
    tr: rand(p.rMin, p.rMax),
    retargetAt: performance.now() + rand(4000, 9000)
  }));

  let width = 1;
  let height = 1;
  let visible = true;
  let rafId = 0;
  let lastTime = performance.now();
  const pointer = { x: 0.5, y: 0.5, active: false };

  function resize() {
    const rect = hero.getBoundingClientRect();
    /* Skala 0.5x agar gradien super halus dan tetap ringan 60fps */
    width = Math.max(320, Math.round(rect.width * 0.5));
    height = Math.max(240, Math.round(rect.height * 0.5));
    canvas.width = width;
    canvas.height = height;
    draw();
  }

  function update(dt, now) {
    const step = Math.min(dt, 48);
    const maxSpeed = 0.0016;
    for (let i = 0; i < orbs.length; i++) {
      const o = orbs[i];
      const dx = o.tx - o.x;
      const dy = o.ty - o.y;
      const dist = Math.hypot(dx, dy);

      /* Pilih target acak baru saat sudah dekat atau waktu retarget tiba */
      if (dist < 0.07 || now >= o.retargetAt) {
        o.tx = rand(0.06, 0.94);
        o.ty = rand(0.06, 0.94);
        o.tr = rand(o.rMin, o.rMax);
        o.retargetAt = now + rand(6500, 12500);
      }

      /* Sedikit daya tarik kursor pada orb cahaya paling terang */
      let targetX = o.tx;
      let targetY = o.ty;
      if (pointer.active && i === 0) {
        targetX = o.tx * 0.78 + pointer.x * 0.22;
        targetY = o.ty * 0.78 + pointer.y * 0.22;
      }

      /* Steering sangat pelan dan lembut dengan batas kecepatan */
      o.vx = o.vx * 0.975 + (targetX - o.x) * o.speed * step;
      o.vy = o.vy * 0.975 + (targetY - o.y) * o.speed * step;
      const v = Math.hypot(o.vx, o.vy);
      if (v > maxSpeed) {
        o.vx = (o.vx / v) * maxSpeed;
        o.vy = (o.vy / v) * maxSpeed;
      }
      o.x += o.vx;
      o.y += o.vy;
      o.r += (o.tr - o.r) * 0.0025 * (step / 16);
    }
  }

  function draw() {
    /* Lapisan dasar gradasi biru cerah ke putih lembut */
    const base = ctx.createLinearGradient(0, 0, width, height);
    base.addColorStop(0, '#1D4ED8');
    base.addColorStop(0.38, '#2563EB');
    base.addColorStop(0.74, '#60A5FA');
    base.addColorStop(1, '#DBEAFE');
    ctx.globalCompositeOperation = 'source-over';
    ctx.fillStyle = base;
    ctx.fillRect(0, 0, width, height);

    const maxDim = Math.max(width, height);
    for (let i = 0; i < orbs.length; i++) {
      const o = orbs[i];
      const cx = o.x * width;
      const cy = o.y * height;
      const radius = o.r * maxDim;

      const grad = ctx.createRadialGradient(cx, cy, 0, cx, cy, radius);
      grad.addColorStop(0, o.color);
      grad.addColorStop(0.55, o.color.replace(/[\d.]+\)$/, '0.24)'));
      grad.addColorStop(1, 'rgba(0, 0, 0, 0)');

      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.arc(cx, cy, radius, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  function loop(now) {
    if (!visible || document.hidden) {
      rafId = 0;
      return;
    }
    const dt = now - lastTime;
    lastTime = now;
    update(dt, now);
    draw();
    rafId = requestAnimationFrame(loop);
  }

  function start() {
    if (reduced || rafId) return;
    lastTime = performance.now();
    rafId = requestAnimationFrame(loop);
  }

  resize();
  if (!reduced) start();

  window.addEventListener('resize', resize, { passive: true });
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && visible) start();
  });

  if ('IntersectionObserver' in window) {
    const io = new IntersectionObserver(entries => {
      visible = entries[0] ? entries[0].isIntersecting : true;
      if (visible) start();
    }, { threshold: 0.01 });
    io.observe(hero);
  }

  hero.addEventListener('pointermove', e => {
    const rect = hero.getBoundingClientRect();
    pointer.x = (e.clientX - rect.left) / (rect.width || 1);
    pointer.y = (e.clientY - rect.top) / (rect.height || 1);
    pointer.active = true;
  }, { passive: true });

  hero.addEventListener('pointerleave', () => {
    pointer.active = false;
  });
})();
