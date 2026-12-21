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

  /* Indikator Kekuatan Password real-time (8-12 karakter, huruf + angka/simbol) */
  const COMMON_PW = new Set([
    '12345678', '123456789', '1234567890', '123456789012',
    'password', 'password1', 'password12', 'password123', 'password1234',
    'qwerty12', 'qwerty123', 'qwerty1234', 'qwerty123456',
    'admin123', 'admin1234', 'admin12345', 'cashflow123', 'cashflow1234',
    'cashflow2026', 'aaaaaaaa', '11111111', '00000000'
  ]);

  document.querySelectorAll('[data-password-strength]').forEach(input => {
    const targetId = input.dataset.passwordStrength;
    const meter = document.getElementById(targetId);
    if (!meter) return;

    const bars = meter.querySelectorAll('.pw-meter-bar');
    const labelEl = meter.querySelector('[data-pw-label]');
    const chkLen = meter.querySelector('[data-pw-check="len"]');
    const chkMix = meter.querySelector('[data-pw-check="mix"]');
    const chkUniq = meter.querySelector('[data-pw-check="uniq"]');

    const evaluate = () => {
      const val = input.value || '';
      const hasLen = val.length >= 8 && val.length <= 12;
      const hasLetter = /[a-zA-Z]/.test(val);
      const hasNumOrSym = /[^a-zA-Z]/.test(val);
      const hasMix = hasLetter && hasNumOrSym;
      const distinct = new Set(val.toLowerCase()).size;
      const notCommon = val.length > 0 && !COMMON_PW.has(val.toLowerCase()) && distinct > 2;

      if (chkLen) chkLen.classList.toggle('is-ok', hasLen);
      if (chkMix) chkMix.classList.toggle('is-ok', hasMix);
      if (chkUniq) chkUniq.classList.toggle('is-ok', notCommon);

      let score = 0;
      if (val.length >= 4) score = 1;
      if (hasLen && hasMix) score = 3;
      else if (val.length >= 8 && val.length <= 12 && (hasLetter || hasNumOrSym)) score = 2;
      if (hasLen && hasMix && notCommon && /[A-Z]/.test(val) && /[a-z]/.test(val) && /[^a-zA-Z0-9]/.test(val)) {
        score = 4;
      }
      if ((!notCommon || val.length > 12) && val.length > 0) score = Math.min(score, 1);
      if (!val.length) score = 0;

      const levels = [
        { cls: '', text: 'Belum diisi' },
        { cls: 'is-weak', text: 'Lemah' },
        { cls: 'is-fair', text: 'Cukup' },
        { cls: 'is-good', text: 'Kuat' },
        { cls: 'is-strong', text: 'Sangat Kuat' }
      ];
      const lv = levels[score];
      bars.forEach((b, idx) => {
        b.className = 'pw-meter-bar' + (idx < score ? ' ' + lv.cls : '');
      });
      if (labelEl) {
        labelEl.className = 'pw-meter-label' + (lv.cls ? ' ' + lv.cls : '');
        labelEl.textContent = lv.text;
      }
    };

    input.addEventListener('input', evaluate);
    evaluate();
  });

  /* Modal Kebijakan Privasi & Ketentuan Penggunaan */
  document.querySelectorAll('[data-legal-open]').forEach(btn => {
    btn.addEventListener('click', (e) => {
      e.preventDefault();
      e.stopPropagation();
      const modal = document.getElementById(btn.dataset.legalOpen);
      if (modal) modal.classList.add('is-open');
    });
  });
  document.querySelectorAll('[data-legal-close]').forEach(btn => {
    btn.addEventListener('click', () => {
      const modal = document.getElementById(btn.dataset.legalClose);
      if (modal) modal.classList.remove('is-open');
    });
  });
  document.querySelectorAll('.legal-modal-backdrop').forEach(bd => {
    bd.addEventListener('click', (e) => {
      if (e.target === bd) bd.classList.remove('is-open');
    });
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      document.querySelectorAll('.legal-modal-backdrop.is-open').forEach(m => m.classList.remove('is-open'));
    }
  });

  /* Mesh biru cerah & putih bergerak pelan di panel kiri auth */
  const canvas = document.getElementById('authMeshCanvas');
  if (!canvas) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  const aside = canvas.closest('.auth-aside') || canvas.parentElement;
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const rand = (min, max) => min + Math.random() * (max - min);

  const PALETTE = [
    { color: 'rgba(255, 255, 255, 0.56)', rMin: 0.36, rMax: 0.58, speed: 0.000055, bx: 0.52, by: 0.34 },
    { color: 'rgba(56, 189, 248, 0.78)',  rMin: 0.42, rMax: 0.66, speed: 0.000048, bx: 0.78, by: 0.46 },
    { color: 'rgba(59, 130, 246, 0.85)',  rMin: 0.44, rMax: 0.68, speed: 0.000044, bx: 0.28, by: 0.62 },
    { color: 'rgba(29, 78, 216, 0.88)',   rMin: 0.40, rMax: 0.64, speed: 0.000040, bx: 0.16, by: 0.16 },
    { color: 'rgba(30, 64, 175, 0.84)',   rMin: 0.38, rMax: 0.60, speed: 0.000042, bx: 0.86, by: 0.90 }
  ];

  const orbs = PALETTE.map(p => ({
    ...p,
    x: p.bx, y: p.by, vx: 0, vy: 0,
    tx: rand(0.08, 0.92), ty: rand(0.08, 0.92),
    r: rand(p.rMin, p.rMax), tr: rand(p.rMin, p.rMax),
    retargetAt: performance.now() + rand(4500, 9500)
  }));

  let width = 1, height = 1, rafId = 0, lastTime = performance.now();

  function resize() {
    const rect = aside.getBoundingClientRect();
    if (rect.width < 10 || rect.height < 10) return;
    width = Math.max(240, Math.round(rect.width * 0.5));
    height = Math.max(240, Math.round(rect.height * 0.5));
    canvas.width = width;
    canvas.height = height;
    draw();
  }

  function update(dt, now) {
    const step = Math.min(dt, 48);
    const maxSpeed = 0.0013;
    for (let i = 0; i < orbs.length; i++) {
      const o = orbs[i];
      if (Math.hypot(o.tx - o.x, o.ty - o.y) < 0.07 || now >= o.retargetAt) {
        o.tx = rand(0.06, 0.94);
        o.ty = rand(0.06, 0.94);
        o.tr = rand(o.rMin, o.rMax);
        o.retargetAt = now + rand(6500, 12500);
      }
      o.vx = o.vx * 0.975 + (o.tx - o.x) * o.speed * step;
      o.vy = o.vy * 0.975 + (o.ty - o.y) * o.speed * step;
      const v = Math.hypot(o.vx, o.vy);
      if (v > maxSpeed) { o.vx = (o.vx / v) * maxSpeed; o.vy = (o.vy / v) * maxSpeed; }
      o.x += o.vx;
      o.y += o.vy;
      o.r += (o.tr - o.r) * 0.0025 * (step / 16);
    }
  }

  function draw() {
    const base = ctx.createLinearGradient(0, 0, width, height);
    base.addColorStop(0, '#1D4ED8');
    base.addColorStop(0.45, '#2563EB');
    base.addColorStop(0.82, '#38BDF8');
    base.addColorStop(1, '#1E40AF');
    ctx.fillStyle = base;
    ctx.fillRect(0, 0, width, height);

    const maxDim = Math.max(width, height);
    for (let i = 0; i < orbs.length; i++) {
      const o = orbs[i];
      const cx = o.x * width, cy = o.y * height, rad = o.r * maxDim;
      const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, rad);
      g.addColorStop(0, o.color);
      g.addColorStop(0.55, o.color.replace(/[\d.]+\)$/, '0.22)'));
      g.addColorStop(1, 'rgba(0,0,0,0)');
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(cx, cy, rad, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  function loop(now) {
    if (document.hidden) { rafId = 0; return; }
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
  document.addEventListener('visibilitychange', () => { if (!document.hidden) start(); });
})();
