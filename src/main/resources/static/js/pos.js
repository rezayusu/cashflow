/* =========================================================
   CASHFLOW — Logika Kasir (POS)
   ========================================================= */
(function () {
  'use strict';

  const cart = new Map();
  let selectedMethod = 'CASH';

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

  const taxEnabled = grid ? grid.dataset.taxEnabled === 'true' : false;
  const taxRate = grid ? parseFloat(grid.dataset.taxRate || '0') : 0;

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

  if (searchInput) searchInput.addEventListener('input', filterProducts);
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

  document.querySelectorAll('.pos-card').forEach(card => {
    card.addEventListener('click', () => {
      const stock = parseFloat(card.dataset.stock || '0');
      if (stock <= 0) {
        CF.toast('Stok produk habis.', 'warning');
        return;
      }
      const id = card.dataset.id;
      const existing = cart.get(id);
      if (existing) {
        if (existing.qty + 1 > stock) {
          CF.toast('Stok maksimal tercapai (' + stock + ').', 'warning');
          return;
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
    });
  });

  document.querySelectorAll('.pay-method').forEach(btn => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('.pay-method').forEach(b => b.classList.remove('is-active'));
      btn.classList.add('is-active');
      selectedMethod = btn.dataset.method;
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

  if (payBtn) {
    payBtn.addEventListener('click', async () => {
      if (cart.size === 0) return;
      const { total, discount } = calcTotals();
      const paid = selectedMethod === 'CASH' ? (parseFloat(paidInput.value || '0') || 0) : total;
      if (paid < total) {
        CF.toast('Uang diterima kurang dari total belanja.', 'error');
        paidInput.focus();
        return;
      }
      if (!accountSelect.value) {
        CF.toast('Pilih akun kas/rekening terlebih dahulu.', 'error');
        return;
      }

      const payload = {
        customerId: customerSelect.value ? Number(customerSelect.value) : null,
        discount: discount,
        paymentMethod: selectedMethod,
        cashAccountId: Number(accountSelect.value),
        paidAmount: paid,
        referenceNumber: refInput ? refInput.value : '',
        items: Array.from(cart.values()).map(i => ({ productId: i.id, quantity: i.qty }))
      };

      payBtn.classList.add('is-loading');
      payBtn.disabled = true;
      try {
        const res = await fetch('/cashier/checkout', {
          method: 'POST',
          headers: Object.assign({ 'Content-Type': 'application/json' }, CF.csrfHeaders()),
          body: JSON.stringify(payload)
        });
        const data = await res.json();
        if (!res.ok) {
          CF.toast(data.error || 'Gagal menyimpan transaksi.', 'error');
          payBtn.classList.remove('is-loading');
          payBtn.disabled = false;
          return;
        }
        CF.toast('Transaksi ' + data.invoiceNumber + ' berhasil! Kembalian: ' + CF.rupiah(data.change), 'success');
        window.location.href = '/transactions/' + data.saleId + '?paid=' + encodeURIComponent(data.paidAmount) + '&change=' + encodeURIComponent(data.change);
      } catch (err) {
        CF.toast('Terjadi gangguan koneksi.', 'error');
        payBtn.classList.remove('is-loading');
        payBtn.disabled = false;
      }
    });
  }

  renderCart();
})();
