/* =========================================================
   CASHFLOW — Logika Kasir (POS)
   ========================================================= */
(function () {
  'use strict';

  const cart = new Map();
  let selectedMethod = 'CASH';
  let qrisBusy = false;
  let activeQrisToken = null;
  let qrisPollTimer = null;
  let midtransBusy = false;
  let activeMidtransOrderId = null;
  let midtransPollTimer = null;

  const posLayout = document.getElementById('posLayout');
  const grid = document.getElementById('posGrid');
  const searchInput = document.getElementById('posSearch');
  const catButtons = document.querySelectorAll('.pos-cat');
  const cartItemsEl = document.getElementById('cartItems');
  const cartCountEl = document.getElementById('cartCount');
  const subEl = document.getElementById('sumSubtotal');
  const taxEl = document.getElementById('sumTax');
  const totalEl = document.getElementById('sumTotal');
  const discountInput = document.getElementById('posDiscount');
  const paidInput = document.getElementById('posPaid');
  const changeEl = document.getElementById('posChange');
  const changeWrap = document.getElementById('changeWrap');
  const refWrap = document.getElementById('refWrap');
  const refInput = document.getElementById('posRef');
  const customerSelect = document.getElementById('posCustomer');
  const accountSelect = document.getElementById('posAccount');
  const payBtn = document.getElementById('posPayBtn');
  const clearBtn = document.getElementById('posClearBtn');

  // Modal QRIS / E-Wallet
  const qrisModal = document.getElementById('qrisModal');
  const qrisWaitView = document.getElementById('qrisWaitView');
  const qrisSuccessView = document.getElementById('qrisSuccessView');
  const paySuccessAmount = document.getElementById('paySuccessAmount');
  const paySuccessInvoice = document.getElementById('paySuccessInvoice');
  const paySuccessMethod = document.getElementById('paySuccessMethod');
  const paySuccessReceiptBtn = document.getElementById('paySuccessReceiptBtn');
  const payRedirectFill = document.getElementById('payRedirectFill');
  const qrisTotalEl = document.getElementById('qrisTotal');
  const qrisCanvas = document.getElementById('qrisCanvas');
  const qrisFallbackImg = document.getElementById('qrisFallbackImg');
  const qrisEmptyEl = document.getElementById('qrisEmpty');
  const qrisWalletEl = document.getElementById('qrisWallet');
  const qrisWalletName = document.getElementById('qrisWalletName');
  const qrisWalletNumber = document.getElementById('qrisWalletNumber');
  const qrisWalletOwner = document.getElementById('qrisWalletOwner');
  const qrisCopyBtn = document.getElementById('qrisCopyBtn');
  const qrisRefInput = document.getElementById('qrisRefInput');
  const qrisConfirmBtn = document.getElementById('qrisConfirmBtn');
  const qrisCancelBtn = document.getElementById('qrisCancelBtn');
  const qrisCloseBtn = document.getElementById('qrisCloseBtn');

  const taxEnabled = grid ? grid.dataset.taxEnabled === 'true' : false;
  const taxRate = grid ? parseFloat(grid.dataset.taxRate || '0') : 0;
  const defaultQrisAccountId = grid ? (grid.dataset.qrisAccountId || '').trim() : '';
  const midtransEnabled = posLayout ? posLayout.dataset.midtransEnabled === 'true' : false;

  let activeCat = 'ALL';

  function filterProducts() {
    const q = (searchInput ? searchInput.value : '').toLowerCase().trim();
    document.querySelectorAll('.pos-card').forEach(card => {
      const name = (card.dataset.name || '').toLowerCase();
      const sku = (card.dataset.sku || '').toLowerCase();
      const cat = card.dataset.category || '';
      const matchCat = activeCat === 'ALL' || cat === activeCat;
      const matchQ = !q || name.includes(q) || sku.includes(q);
      card.style.display = (matchCat && matchQ) ? 'flex' : 'none';
    });
  }

  function findProductByCode(code) {
    const q = code.toLowerCase().trim();
    const cards = Array.from(document.querySelectorAll('.pos-card'));
    return cards.find(card => (card.dataset.sku || '').trim().toLowerCase() === q)
        || cards.find(card => (card.dataset.name || '').trim().toLowerCase() === q)
        || null;
  }

  function handleBarcodeEnter(event) {
    if (event.key !== 'Enter') return;
    event.preventDefault();
    const code = (searchInput.value || '').trim();
    if (!code) return;
    const card = findProductByCode(code);
    if (!card) {
      CF.toast('Produk dengan SKU/nama "' + code + '" tidak ditemukan.', 'warning');
      return;
    }
    if (addProductFromCard(card)) {
      searchInput.value = '';
      filterProducts();
      CF.toast(card.dataset.name + ' ditambahkan ke keranjang.', 'success', 1800);
      searchInput.focus();
    }
  }

  if (searchInput) {
    searchInput.addEventListener('input', filterProducts);
    searchInput.addEventListener('keydown', handleBarcodeEnter);
  }
  catButtons.forEach(btn => {
    btn.addEventListener('click', () => {
      catButtons.forEach(b => b.classList.remove('is-active'));
      btn.classList.add('is-active');
      activeCat = btn.dataset.cat;
      filterProducts();
    });
  });

  function calcTotals() {
    let subtotal = 0;
    cart.forEach(item => { subtotal += item.price * item.qty; });
    let discount = Math.max(0, parseFloat(discountInput.value || '0') || 0);
    if (discount > subtotal) discount = subtotal;
    const afterDiscount = subtotal - discount;
    const tax = taxEnabled && taxRate > 0 ? Math.round((afterDiscount * taxRate) / 100) : 0;
    const total = Math.max(0, afterDiscount + tax);
    return { subtotal, discount, tax, total };
  }

  function updateSummary() {
    const { subtotal, tax, total } = calcTotals();
    subEl.textContent = CF.rupiah(subtotal);
    if (taxEl) taxEl.textContent = CF.rupiah(tax);
    totalEl.textContent = CF.rupiah(total);

    if (selectedMethod !== 'CASH') {
      paidInput.value = total;
      changeWrap.style.display = 'none';
      refWrap.style.display = 'flex';
    } else {
      changeWrap.style.display = 'flex';
      refWrap.style.display = 'none';
      const paid = parseFloat(paidInput.value || '0') || 0;
      const change = Math.max(0, paid - total);
      changeEl.textContent = CF.rupiah(change);
    }
    payBtn.disabled = cart.size === 0;
  }

  function renderCart() {
    let count = 0;
    cart.forEach(i => count += i.qty);
    cartCountEl.textContent = count + ' item';

    if (cart.size === 0) {
      cartItemsEl.innerHTML = '<div class="empty-state" style="padding:1.5rem 0;"><i data-lucide="shopping-cart"></i><p style="margin:0;">Keranjang masih kosong. Klik produk untuk menambahkan.</p></div>';
      CF.icons();
      updateSummary();
      return;
    }

    cartItemsEl.innerHTML = '';
    cart.forEach((item, id) => {
      const row = document.createElement('div');
      row.className = 'cart-row';
      row.innerHTML =
        '<div class="cart-info">' +
          '<div class="cart-name"></div>' +
          '<div class="cart-price"></div>' +
        '</div>' +
        '<div class="qty-box">' +
          '<button type="button" class="qty-btn" data-act="dec">−</button>' +
          '<span class="qty-val"></span>' +
          '<button type="button" class="qty-btn" data-act="inc">+</button>' +
        '</div>';
      row.querySelector('.cart-name').textContent = item.name;
      row.querySelector('.cart-price').textContent = CF.rupiah(item.price) + ' × ' + item.qty + ' = ' + CF.rupiah(item.price * item.qty);
      row.querySelector('.qty-val').textContent = item.qty;

      row.querySelector('[data-act="dec"]').addEventListener('click', () => {
        if (item.qty > 1) { item.qty -= 1; } else { cart.delete(id); }
        renderCart();
      });
      row.querySelector('[data-act="inc"]').addEventListener('click', () => {
        if (item.qty + 1 > item.stock) {
          CF.toast('Stok ' + item.name + ' hanya tersisa ' + item.stock, 'warning');
          return;
        }
        item.qty += 1;
        renderCart();
      });
      cartItemsEl.appendChild(row);
    });
    updateSummary();
  }

  function addProductFromCard(card) {
    const stock = parseFloat(card.dataset.stock || '0');
    if (stock <= 0) {
      CF.toast('Stok produk habis.', 'warning');
      return false;
    }
    const id = card.dataset.id;
    const existing = cart.get(id);
    if (existing) {
      if (existing.qty + 1 > stock) {
        CF.toast('Stok maksimal tercapai (' + stock + ').', 'warning');
        return false;
      }
      existing.qty += 1;
    } else {
      cart.set(id, {
        id: Number(id),
        name: card.dataset.name,
        price: parseFloat(card.dataset.price || '0'),
        stock: stock,
        qty: 1
      });
    }
    renderCart();
    return true;
  }

  document.querySelectorAll('.pos-card').forEach(card => {
    card.addEventListener('click', () => addProductFromCard(card));
  });

  function applyDefaultQrisAccount() {
    if (!defaultQrisAccountId || !accountSelect) return;
    const exists = Array.from(accountSelect.options).some(o => o.value === defaultQrisAccountId);
    if (exists) accountSelect.value = defaultQrisAccountId;
  }

  document.querySelectorAll('.pay-method').forEach(btn => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('.pay-method').forEach(b => b.classList.remove('is-active'));
      btn.classList.add('is-active');
      selectedMethod = btn.dataset.method;
      if (selectedMethod === 'QRIS' || selectedMethod === 'EWALLET') {
        applyDefaultQrisAccount();
      }
      updateSummary();
    });
  });

  if (discountInput) discountInput.addEventListener('input', updateSummary);
  if (paidInput) paidInput.addEventListener('input', updateSummary);
  if (clearBtn) clearBtn.addEventListener('click', () => { cart.clear(); discountInput.value = 0; paidInput.value = ''; renderCart(); });

  // Tombol uang pas
  const exactBtn = document.getElementById('btnExact');
  if (exactBtn) {
    exactBtn.addEventListener('click', () => {
      paidInput.value = calcTotals().total;
      updateSummary();
    });
  }

  /* ---------------- Payload & checkout ---------------- */
  function buildPayload(totals, reference) {
    return {
      customerId: customerSelect.value ? Number(customerSelect.value) : null,
      discount: totals.discount,
      paymentMethod: selectedMethod,
      cashAccountId: Number(accountSelect.value),
      paidAmount: selectedMethod === 'CASH'
          ? (parseFloat(paidInput.value || '0') || 0)
          : totals.total,
      referenceNumber: reference || '',
      items: Array.from(cart.values()).map(i => ({ productId: i.id, quantity: i.qty }))
    };
  }

  function playSuccessChime() {
    try {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      const now = ctx.currentTime;
      [587.33, 880].forEach((freq, idx) => {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(freq, now + idx * 0.11);
        gain.gain.setValueAtTime(0.001, now + idx * 0.11);
        gain.gain.exponentialRampToValueAtTime(0.14, now + idx * 0.11 + 0.02);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + idx * 0.11 + 0.35);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(now + idx * 0.11);
        osc.stop(now + idx * 0.11 + 0.36);
      });
    } catch (_) {}
  }

  function showPaymentSuccessAnimation(data, methodLabel) {
    const receiptUrl = '/transactions/' + data.saleId
      + '?paid=' + encodeURIComponent(data.paidAmount)
      + '&change=' + encodeURIComponent(data.change);

    if (!qrisModal || !qrisSuccessView) {
      window.location.href = receiptUrl;
      return;
    }

    if (qrisWaitView) qrisWaitView.style.display = 'none';
    if (paySuccessAmount) paySuccessAmount.textContent = CF.rupiah(data.total);
    if (paySuccessInvoice) paySuccessInvoice.textContent = data.invoiceNumber || 'LUNAS';
    if (paySuccessMethod) paySuccessMethod.textContent = methodLabel || selectedMethod;
    if (paySuccessReceiptBtn) paySuccessReceiptBtn.href = receiptUrl;

    // Reset animasi SVG & progress bar agar selalu mulus
    qrisSuccessView.style.display = 'block';
    qrisModal.classList.add('is-open');
    document.body.style.overflow = 'hidden';
    CF.icons();
    playSuccessChime();

    if (payRedirectFill) {
      payRedirectFill.style.width = '0%';
      requestAnimationFrame(() => {
        requestAnimationFrame(() => { payRedirectFill.style.width = '100%'; });
      });
    }

    setTimeout(() => { window.location.href = receiptUrl; }, 1950);
  }

  async function submitCheckout(payload, button) {
    const btn = button || payBtn;
    btn.classList.add('is-loading');
    btn.disabled = true;
    try {
      const res = await fetch('/cashier/checkout', {
        method: 'POST',
        headers: Object.assign({ 'Content-Type': 'application/json' }, CF.csrfHeaders()),
        body: JSON.stringify(payload)
      });
      const data = await res.json();
      if (!res.ok) {
        CF.toast(data.error || 'Gagal menyimpan transaksi.', 'error');
        btn.classList.remove('is-loading');
        btn.disabled = false;
        return false;
      }
      showPaymentSuccessAnimation(data, payload.paymentMethod);
      return true;
    } catch (err) {
      CF.toast('Terjadi gangguan koneksi.', 'error');
      btn.classList.remove('is-loading');
      btn.disabled = false;
      return false;
    }
  }

  /* ---------------- Modal QRIS / E-Wallet ---------------- */
  function resetQrisDisplay() {
    if (qrisCanvas) qrisCanvas.innerHTML = '';
    if (qrisFallbackImg) {
      qrisFallbackImg.style.display = 'none';
      qrisFallbackImg.removeAttribute('src');
    }
    if (qrisEmptyEl) {
      qrisEmptyEl.style.display = 'none';
      qrisEmptyEl.textContent = '';
    }
    if (qrisWalletEl) qrisWalletEl.style.display = 'none';
    if (qrisConfirmBtn) qrisConfirmBtn.disabled = true;
  }

  function renderQr(data) {
    const hasDynamic = !!(data.dynamicQris && data.dynamicQris.length);
    const hasImage = !!(data.qrImageFallback && data.qrImageFallback.length);

    if (hasDynamic && window.QRCode) {
      qrisCanvas.innerHTML = '';
      new QRCode(qrisCanvas, {
        text: data.dynamicQris,
        width: 260,
        height: 260,
        colorDark: '#111827',
        colorLight: '#ffffff',
        correctLevel: QRCode.CorrectLevel.M
      });
      return true;
    }
    if (hasImage) {
      qrisFallbackImg.src = data.qrImageFallback;
      qrisFallbackImg.style.display = 'block';
      return true;
    }
    qrisEmptyEl.textContent = hasDynamic
        ? 'Pustaka QR lokal belum termuat. Muat ulang halaman kasir.'
        : 'QRIS belum diatur. Minta pemilik usaha mengisi String QRIS atau mengunggah gambar QRIS di menu Pengaturan.';
    qrisEmptyEl.style.display = 'block';
    return false;
  }

  function renderWallet(data) {
    const name = data.ewalletName || 'E-Wallet';
    qrisWalletName.textContent = name;
    qrisWalletNumber.textContent = data.ewalletNumber || '-';
    qrisWalletOwner.textContent = data.ewalletOwner ? ('a.n. ' + data.ewalletOwner) : '';

    const hasWallet = !!(data.ewalletNumber && data.ewalletNumber.length);
    qrisWalletEl.style.display = hasWallet ? 'flex' : 'none';
    qrisCopyBtn.disabled = !hasWallet;
    return hasWallet;
  }

  function openQrisModal() {
    if (!qrisModal) return;
    if (qrisWaitView) qrisWaitView.style.display = 'block';
    if (qrisSuccessView) qrisSuccessView.style.display = 'none';
    qrisModal.classList.add('is-open');
    document.body.style.overflow = 'hidden';
    if (qrisRefInput) qrisRefInput.value = '';
    if (qrisRefInput) setTimeout(() => qrisRefInput.focus(), 50);
  }

  function stopQrisPolling(cancelOnServer) {
    if (qrisPollTimer) {
      clearInterval(qrisPollTimer);
      qrisPollTimer = null;
    }
    if (cancelOnServer && activeQrisToken) {
      const token = activeQrisToken;
      activeQrisToken = null;
      fetch('/cashier/qris-cancel/' + encodeURIComponent(token), {
        method: 'POST',
        headers: CF.csrfHeaders()
      }).catch(() => {});
    } else {
      activeQrisToken = null;
    }
  }

  function startQrisPolling(token) {
    stopQrisPolling(false);
    if (!token) return;
    activeQrisToken = token;
    qrisPollTimer = setInterval(async () => {
      if (!activeQrisToken || !qrisModal || !qrisModal.classList.contains('is-open')) {
        stopQrisPolling(false);
        return;
      }
      try {
        const res = await fetch('/cashier/qris-status/' + encodeURIComponent(activeQrisToken));
        if (!res.ok) return;
        const data = await res.json();
        if (data.status === 'PAID' && data.sale) {
          stopQrisPolling(false);
          showPaymentSuccessAnimation(data.sale, selectedMethod);
        } else if (data.status === 'EXPIRED' || data.status === 'CANCELLED') {
          stopQrisPolling(false);
        }
      } catch (_) {}
    }, 2000);
  }

  function closeQrisModal() {
    if (!qrisModal) return;
    stopQrisPolling(true);
    qrisModal.classList.remove('is-open');
    document.body.style.overflow = '';
    if (qrisConfirmBtn) {
      qrisConfirmBtn.classList.remove('is-loading');
      qrisConfirmBtn.disabled = true;
    }
    resetQrisDisplay();
  }

  async function prepareQris(totals) {
    if (qrisBusy) return;
    qrisBusy = true;
    resetQrisDisplay();
    qrisTotalEl.textContent = CF.rupiah(totals.total);
    openQrisModal();

    try {
      const payload = buildPayload(totals, '');
      const res = await fetch('/cashier/qris-preview', {
        method: 'POST',
        headers: Object.assign({ 'Content-Type': 'application/json' }, CF.csrfHeaders()),
        body: JSON.stringify(payload)
      });
      const data = await res.json();
      if (!res.ok) {
        closeQrisModal();
        CF.toast(data.error || 'Gagal menyiapkan QRIS.', 'error');
        return;
      }

      qrisTotalEl.textContent = CF.rupiah(data.total);

      const qrReady = renderQr(data);
      const walletReady = renderWallet(data);
      if (data.warning) CF.toast(data.warning, 'warning', 5000);

      if (qrReady || walletReady) {
        qrisConfirmBtn.disabled = false;
        if (data.sessionToken) startQrisPolling(data.sessionToken);
      } else {
        qrisConfirmBtn.disabled = true;
      }
    } catch (err) {
      closeQrisModal();
      CF.toast('Terjadi gangguan koneksi saat menyiapkan QRIS.', 'error');
    } finally {
      qrisBusy = false;
    }
  }

  if (qrisCancelBtn) qrisCancelBtn.addEventListener('click', closeQrisModal);
  if (qrisCloseBtn) qrisCloseBtn.addEventListener('click', closeQrisModal);
  if (qrisModal) {
    qrisModal.addEventListener('click', (event) => {
      if (event.target === qrisModal) closeQrisModal();
    });
  }

  if (qrisCopyBtn) {
    qrisCopyBtn.addEventListener('click', async () => {
      const number = (qrisWalletNumber.textContent || '').trim();
      if (!number || number === '-') return;
      try {
        if (navigator.clipboard && window.isSecureContext) {
          await navigator.clipboard.writeText(number);
        } else {
          const ta = document.createElement('textarea');
          ta.value = number;
          ta.style.position = 'fixed';
          ta.style.opacity = '0';
          document.body.appendChild(ta);
          ta.select();
          document.execCommand('copy');
          ta.remove();
        }
        CF.toast('Nomor E-Wallet disalin: ' + number, 'success');
      } catch (err) {
        CF.toast('Gagal menyalin nomor. Salin manual: ' + number, 'warning');
      }
    });
  }

  if (qrisConfirmBtn) {
    qrisConfirmBtn.addEventListener('click', async () => {
      if (qrisConfirmBtn.disabled) return;
      stopQrisPolling(true);
      const totals = calcTotals();
      const payload = buildPayload(totals, qrisRefInput ? qrisRefInput.value : '');
      await submitCheckout(payload, qrisConfirmBtn);
    });
  }

  /* ---------------- Midtrans Snap Payment Gateway ---------------- */
  function stopMidtransPolling() {
    if (midtransPollTimer) {
      clearInterval(midtransPollTimer);
      midtransPollTimer = null;
    }
    activeMidtransOrderId = null;
  }

  async function syncMidtransStatus(orderId, expectPaid) {
    try {
      const res = await fetch('/cashier/midtrans/status/' + encodeURIComponent(orderId));
      if (!res.ok) return null;
      const data = await res.json();
      if (data.status === 'PAID' && data.sale) {
        stopMidtransPolling();
        showPaymentSuccessAnimation(data.sale, data.paymentMethod || selectedMethod);
        return data;
      }
      if (expectPaid && data.status === 'PENDING') {
        // Webhook/settlement Midtrans kadang butuh 1-2 detik untuk tersinkronisasi
        startMidtransPolling(orderId);
      }
      return data;
    } catch (_) {
      return null;
    }
  }

  function startMidtransPolling(orderId) {
    stopMidtransPolling();
    if (!orderId) return;
    activeMidtransOrderId = orderId;
    let attempts = 0;
    midtransPollTimer = setInterval(async () => {
      attempts += 1;
      if (!activeMidtransOrderId || attempts > 100) {
        stopMidtransPolling();
        return;
      }
      const data = await syncMidtransStatus(activeMidtransOrderId, false);
      if (data && (data.status === 'EXPIRED' || data.status === 'CANCELLED')) {
        stopMidtransPolling();
        CF.toast('Transaksi Midtrans dibatalkan atau kedaluwarsa.', 'warning');
      }
    }, 3000);
  }

  async function payWithMidtransSnap(totals) {
    if (midtransBusy) return;
    midtransBusy = true;
    stopMidtransPolling();
    payBtn.classList.add('is-loading');
    payBtn.disabled = true;

    try {
      const payload = buildPayload(totals, '');
      const res = await fetch('/cashier/midtrans/snap-token', {
        method: 'POST',
        headers: Object.assign({ 'Content-Type': 'application/json' }, CF.csrfHeaders()),
        body: JSON.stringify(payload)
      });
      const data = await res.json();
      if (!res.ok) {
        CF.toast(data.error || 'Gagal memulai pembayaran Midtrans.', 'error');
        payBtn.classList.remove('is-loading');
        payBtn.disabled = cart.size === 0;
        midtransBusy = false;
        return;
      }

      const orderId = data.orderId;
      payBtn.classList.remove('is-loading');

      if (window.snap && typeof window.snap.pay === 'function') {
        window.snap.pay(data.snapToken, {
          onSuccess: async () => {
            CF.toast('Memverifikasi pembayaran Midtrans...', 'info', 2500);
            const result = await syncMidtransStatus(orderId, true);
            if (!result || result.status !== 'PAID') {
              payBtn.disabled = cart.size === 0;
            }
            midtransBusy = false;
          },
          onPending: () => {
            CF.toast('Menunggu pembayaran diselesaikan. Sistem otomatis mendeteksi saat lunas.', 'info', 5000);
            startMidtransPolling(orderId);
            payBtn.disabled = cart.size === 0;
            midtransBusy = false;
          },
          onError: (result) => {
            console.error('Midtrans Snap error:', result);
            fetch('/cashier/midtrans/cancel/' + encodeURIComponent(orderId), {
              method: 'POST',
              headers: CF.csrfHeaders()
            }).catch(() => {});
            const detail = (result && result.status_message) ? (' (' + result.status_message + ')') : '';
            CF.toast('Pembayaran Midtrans gagal' + detail + '. Silakan coba lagi.', 'error', 6000);
            payBtn.disabled = cart.size === 0;
            midtransBusy = false;
          },
          onClose: async () => {
            const check = await syncMidtransStatus(orderId, false);
            if (!check || check.status !== 'PAID') {
              CF.toast('Popup Midtrans ditutup sebelum pembayaran selesai.', 'warning');
              payBtn.disabled = cart.size === 0;
            }
            midtransBusy = false;
          }
        });
      } else if (data.redirectUrl) {
        window.open(data.redirectUrl, '_blank', 'noopener');
        CF.toast('Halaman pembayaran Midtrans dibuka di tab baru. Menunggu konfirmasi...', 'info', 5000);
        startMidtransPolling(orderId);
        payBtn.disabled = cart.size === 0;
        midtransBusy = false;
      } else {
        CF.toast('Skrip Midtrans Snap gagal dimuat. Muat ulang halaman kasir.', 'error');
        payBtn.disabled = cart.size === 0;
        midtransBusy = false;
      }
    } catch (err) {
      CF.toast('Terjadi gangguan koneksi saat menghubungi Midtrans.', 'error');
      payBtn.classList.remove('is-loading');
      payBtn.disabled = cart.size === 0;
      midtransBusy = false;
    }
  }

  if (payBtn) {
    payBtn.addEventListener('click', async () => {
      if (cart.size === 0) return;
      const totals = calcTotals();

      if (selectedMethod === 'CASH') {
        const paid = parseFloat(paidInput.value || '0') || 0;
        if (paid < totals.total) {
          CF.toast('Uang diterima kurang dari total belanja.', 'error');
          paidInput.focus();
          return;
        }
      }
      if (!accountSelect.value) {
        CF.toast('Pilih akun kas/rekening terlebih dahulu.', 'error');
        return;
      }

      if (midtransEnabled && (selectedMethod === 'QRIS' || selectedMethod === 'EWALLET' || selectedMethod === 'BANK_TRANSFER')) {
        await payWithMidtransSnap(totals);
        return;
      }

      if (selectedMethod === 'QRIS' || selectedMethod === 'EWALLET') {
        await prepareQris(totals);
        return;
      }

      await submitCheckout(buildPayload(totals, refInput ? refInput.value : ''), payBtn);
    });
  }

  /* ---------------- Shortcut Keyboard ---------------- */
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape' && qrisModal && qrisModal.classList.contains('is-open')) {
      closeQrisModal();
      return;
    }
    if (event.key === 'F2') {
      event.preventDefault();
      if (searchInput) { searchInput.focus(); searchInput.select(); }
    } else if (event.key === 'F9') {
      event.preventDefault();
      if (paidInput) { paidInput.focus(); paidInput.select(); }
    }
  });

  renderCart();
})();
