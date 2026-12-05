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

  function toggleSidebar(open) {
    if (!sidebar) return;
    sidebar.classList.toggle('is-open', open);
    if (backdrop) backdrop.classList.toggle('is-open', open);
    document.body.style.overflow = open ? 'hidden' : '';
  }

  if (openBtn) openBtn.addEventListener('click', () => toggleSidebar(true));
  if (closeBtn) closeBtn.addEventListener('click', () => toggleSidebar(false));
  if (backdrop) backdrop.addEventListener('click', () => toggleSidebar(false));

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
