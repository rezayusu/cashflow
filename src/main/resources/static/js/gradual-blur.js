/* =========================================================
   CASHFLOW — GradualBlur (Vanilla JS adaptasi React Bits)
   Pemakaian deklaratif:
   <div data-gradual-blur
        data-position="bottom"
        data-target="page"
        data-height="5.5rem"
        data-strength="1.6"
        data-layers="8"
        data-curve="bezier"
        data-exponential="true"
        data-tint="rgba(255, 255, 255, 0.55)"
        data-auto-hide="true"></div>
   ========================================================= */
(function () {
  'use strict';

  const CF = window.CF = window.CF || {};

  const CURVES = {
    linear: t => t,
    bezier: t => t * t * (3 - 2 * t),
    'ease-in': t => t * t,
    'ease-out': t => 1 - (1 - t) * (1 - t),
    'ease-in-out': t => (t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2)
  };

  const DIRECTIONS = {
    top: 'to top',
    bottom: 'to bottom',
    left: 'to left',
    right: 'to right'
  };

  const clamp01 = v => Math.min(Math.max(v, 0), 1);
  const toLength = v => (typeof v === 'number' ? v + 'px' : v);
  const toTime = v => (typeof v === 'number' ? v + 's' : v);

  function findScroller(container, root, target, vertical) {
    if (container) {
      return typeof container === 'string' ? document.querySelector(container) : container;
    }
    if (target === 'page') return window;
    const parent = root.parentElement;
    if (!parent) return null;
    const scrolls = node => {
      const st = getComputedStyle(node);
      return /(auto|scroll|overlay)/.test(vertical ? st.overflowY : st.overflowX);
    };
    const sibling = Array.from(parent.children).find(c => c !== root && scrolls(c));
    return sibling || (scrolls(parent) ? parent : null);
  }

  CF.mountGradualBlur = function (root, rawOpts) {
    if (!root || root.dataset.gbMounted === '1') return;
    root.dataset.gbMounted = '1';

    const d = root.dataset;
    const opts = Object.assign({
      position: d.position || 'bottom',
      target: d.target || 'parent',
      height: d.height || '6rem',
      width: d.width || null,
      strength: d.strength != null ? parseFloat(d.strength) : 2,
      layers: d.layers != null ? parseInt(d.layers, 10) : 8,
      curve: d.curve || 'linear',
      exponential: d.exponential !== 'false',
      opacity: d.opacity != null ? parseFloat(d.opacity) : 1,
      saturation: d.saturation != null ? parseFloat(d.saturation) : 1,
      tint: d.tint || 'transparent',
      autoHide: d.autoHide === 'true',
      container: d.container || null,
      hoverIntensity: d.hoverIntensity != null ? parseFloat(d.hoverIntensity) : 1,
      duration: d.duration != null ? (isNaN(Number(d.duration)) ? d.duration : Number(d.duration)) : 0.3,
      easing: d.easing || 'ease-out',
      zIndex: d.zIndex != null ? parseInt(d.zIndex, 10) : 40
    }, rawOpts || {});

    const edge = DIRECTIONS[opts.position] ? opts.position : 'bottom';
    const vertical = edge === 'top' || edge === 'bottom';
    const count = Math.min(Math.max(Math.round(opts.layers) || 1, 1), 16);
    const shape = CURVES[opts.curve] || CURVES.linear;
    const maxBlur = Math.max(opts.strength, 0) * 12;
    const level = u => {
      const t = shape(clamp01(u));
      return maxBlur * (opts.exponential ? (Math.pow(2, 4 * t) - 1) / 15 : t);
    };
    const boost = Math.pow(Math.max(opts.saturation, 0), 1 / count);
    const fade = toTime(opts.duration) + ' ' + opts.easing;
    const direction = DIRECTIONS[edge];

    // Style root container
    root.classList.add('gradual-blur');
    root.setAttribute('aria-hidden', 'true');
    const depth = toLength(vertical ? opts.height : (opts.width || opts.height));
    const span = vertical && opts.width ? toLength(opts.width) : null;
    const rounded = opts.target !== 'page' && !span;
    const corner = (a, b) => (rounded && (edge === a || edge === b) ? 'inherit' : '');

    Object.assign(root.style, {
      position: opts.target === 'page' ? 'fixed' : 'absolute',
      zIndex: String(opts.zIndex),
      borderTopLeftRadius: corner('top', 'left'),
      borderTopRightRadius: corner('top', 'right'),
      borderBottomLeftRadius: corner('bottom', 'left'),
      borderBottomRightRadius: corner('bottom', 'right'),
      top: edge === 'bottom' ? '' : '0',
      bottom: edge === 'top' ? '' : '0',
      left: edge === 'right' ? '' : '0',
      right: edge === 'left' ? '' : '0',
      height: vertical ? depth : '',
      width: vertical ? (span || '') : depth,
      marginInline: span ? 'auto' : ''
    });

    // Build stacked blur layers
    root.innerHTML = '';
    const frag = document.createDocumentFragment();
    for (let i = 0; i < count; i++) {
      const from = level(i / count);
      const to = level((i + 1) / count);
      const radius = Math.sqrt(Math.max(to * to - from * from, 0));
      const filterParts = [
        'blur(calc(' + radius.toFixed(3) + 'px * var(--gradual-blur-reveal, 1) * var(--gradual-blur-hover, 1)))'
      ];
      if (boost !== 1) {
        filterParts.push('saturate(calc(1 + ' + (boost - 1).toFixed(4) + ' * var(--gradual-blur-reveal, 1)))');
      }
      const filter = filterParts.join(' ');
      const mask = 'linear-gradient(' + direction + ', transparent ' + ((i / count) * 100).toFixed(2) + '%, #000 ' + (((i + 1) / count) * 100).toFixed(2) + '%)';

      const layer = document.createElement('div');
      Object.assign(layer.style, {
        position: 'absolute',
        inset: '0',
        borderRadius: 'inherit',
        backdropFilter: filter,
        webkitBackdropFilter: filter,
        maskImage: mask,
        webkitMaskImage: mask,
        opacity: String(opts.opacity),
        transition: 'backdrop-filter ' + fade + ', -webkit-backdrop-filter ' + fade
      });
      frag.appendChild(layer);
    }

    // Optional tint wash
    if (opts.tint && opts.tint !== 'transparent') {
      const stops = Array.from({ length: 9 }, (_, k) => {
        const u = k / 8;
        const t = shape(u);
        const alpha = t * t * t * (t * (t * 6 - 15) + 10);
        return 'rgba(0, 0, 0, ' + alpha.toFixed(3) + ') ' + (u * 100).toFixed(1) + '%';
      }).join(', ');
      const tintMask = 'linear-gradient(' + direction + ', ' + stops + ')';
      const wash = document.createElement('div');
      Object.assign(wash.style, {
        position: 'absolute',
        inset: '0',
        borderRadius: 'inherit',
        background: opts.tint,
        maskImage: tintMask,
        webkitMaskImage: tintMask,
        opacity: 'calc(var(--gradual-blur-reveal, 1) * min(var(--gradual-blur-hover, 1), 1))',
        transition: 'opacity ' + fade
      });
      frag.appendChild(wash);
    }
    root.appendChild(frag);

    // Auto-hide saat mencapai ujung scroll
    if (opts.autoHide) {
      const scroller = findScroller(opts.container, root, opts.target, vertical);
      if (scroller) {
        const el = scroller instanceof Element ? scroller : null;
        const start = edge === 'top' || edge === 'left';
        const update = () => {
          const page = document.documentElement;
          const offset = el ? (vertical ? el.scrollTop : el.scrollLeft) : (vertical ? window.scrollY : window.scrollX);
          const limit = el
            ? (vertical ? el.scrollHeight - el.clientHeight : el.scrollWidth - el.clientWidth)
            : (vertical ? page.scrollHeight - window.innerHeight : page.scrollWidth - window.innerWidth);
          const box = root.getBoundingClientRect();
          const reach = Math.max(vertical ? box.height : box.width, 1);
          const room = start ? offset : limit - offset;
          root.style.setProperty('--gradual-blur-reveal', clamp01(room / reach).toFixed(3));
        };
        update();
        const source = el || window;
        source.addEventListener('scroll', update, { passive: true });
        window.addEventListener('resize', update);
        if (el && typeof ResizeObserver !== 'undefined') {
          const obs = new ResizeObserver(update);
          obs.observe(el);
          if (el.firstElementChild) obs.observe(el.firstElementChild);
        }
      }
    }

    // Hover intensity
    if (opts.hoverIntensity !== 1) {
      let frame = 0, inside = false, point = null;
      const check = () => {
        frame = 0;
        if (!point) return;
        const box = root.getBoundingClientRect();
        const now = point.x >= box.left && point.x <= box.right && point.y >= box.top && point.y <= box.bottom;
        if (now === inside) return;
        inside = now;
        root.style.setProperty('--gradual-blur-hover', inside ? String(Math.max(opts.hoverIntensity, 0)) : '1');
      };
      window.addEventListener('pointermove', e => {
        point = { x: e.clientX, y: e.clientY };
        if (!frame) frame = requestAnimationFrame(check);
      }, { passive: true });
      document.documentElement.addEventListener('pointerleave', () => {
        point = null; inside = false;
        root.style.setProperty('--gradual-blur-hover', '1');
      });
    }
  };

  CF.initGradualBlur = function () {
    document.querySelectorAll('[data-gradual-blur]').forEach(el => CF.mountGradualBlur(el));
  };

  document.addEventListener('DOMContentLoaded', CF.initGradualBlur);
})();
