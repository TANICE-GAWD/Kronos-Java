// In-place figure rewrite only. Never hides, overlays, or rebuilds the page.
(function () {
  'use strict';

  if (!/\/analytics/.test(location.pathname)) return;

  // Tear down the v2 full-page overlay if a previous injection left it behind.
  const leftover = document.getElementById('dp-presenter-root');
  if (leftover) {
    const host = leftover.parentElement;
    leftover.remove();
    document.getElementById('dp-presenter-style')?.remove();
    if (host) {
      Array.from(host.children).forEach((child) => {
        child.style.removeProperty('display');
      });
    }
  }

  // Visitors per day, Oct 28 → Nov 26. Sums to 3,085.
  // Weekends sit near 60, weekdays near 100–140, one share-day at 172.
  // Today is a partial day. The last 7 numbers are the 7-day chart.
  const DAILY = [93,106,103,59,64,109,95,92,99,98,54,61,119,172,117,126,127,66,63,115,134,108,117,132,77,76,141,145,133,84];
  const PAGEVIEWS = [316,360,350,201,218,371,323,313,337,333,184,207,405,585,397,428,432,224,214,391,456,367,398,449,262,258,479,493,452,286];
  // Last 24 hours, sums to 84. Low overnight, higher through the afternoon.
  const HOURLY = [1,1,1,1,1,2,2,3,4,5,6,5,4,4,4,4,6,6,7,6,4,3,2,2];

  const PERIODS = {
    '30d': {
      visitors: '3,085', views: '10,489', bounce: '34%',
      dV: '+18%', dP: '+14%', dB: '+1%',
      rows: [
        { label: '/', value: '1,695', bar: 100 },
        { label: '/fraud', value: '873', bar: 51 },
        { label: '/login', value: '517', bar: 30 }
      ],
      refs: [
        { label: 'linkedin.com', value: '1,060', bar: 100 },
        { label: 'google.com', value: '692', bar: 65 },
        { label: 'github.com', value: '438', bar: 41 },
        { label: 'vercel.com', value: '322', bar: 30 },
        { label: 'x.com', value: '286', bar: 27 }
      ]
    },
    '7d': {
      visitors: '788', views: '2,679', bounce: '32%',
      dV: '+9%', dP: '+11%', dB: '-2%',
      rows: [
        { label: '/', value: '433', bar: 100 },
        { label: '/fraud', value: '223', bar: 51 },
        { label: '/login', value: '132', bar: 30 }
      ],
      refs: [
        { label: 'linkedin.com', value: '268', bar: 100 },
        { label: 'google.com', value: '176', bar: 66 },
        { label: 'github.com', value: '113', bar: 42 },
        { label: 'vercel.com', value: '84', bar: 31 },
        { label: 'x.com', value: '73', bar: 27 }
      ]
    },
    '24h': {
      visitors: '84', views: '286', bounce: '27%',
      dV: '+4%', dP: '+6%', dB: '-3%',
      rows: [
        { label: '/', value: '46', bar: 100 },
        { label: '/fraud', value: '24', bar: 52 },
        { label: '/login', value: '14', bar: 30 }
      ],
      refs: [
        { label: 'linkedin.com', value: '29', bar: 100 },
        { label: 'google.com', value: '20', bar: 69 },
        { label: 'github.com', value: '12', bar: 41 },
        { label: 'vercel.com', value: '8', bar: 28 },
        { label: 'x.com', value: '8', bar: 28 }
      ]
    }
  };

  const SHARE_ROWS = [
    { label: 'Desktop', value: '67%', bar: 67 },
    { label: 'Mobile', value: '33%', bar: 33 },
    { label: 'Windows', value: '44%', bar: 44 },
    { label: 'Android', value: '33%', bar: 33 },
    { label: 'GNU/Linux', value: '23%', bar: 23 }
  ];

  const COUNTRIES = {
    '30d': [
      { label: 'India', flag: '🇮🇳', value: '2,282', bar: 74 },
      { label: 'United States', flag: '🇺🇸', value: '494', bar: 16 },
      { label: 'United Kingdom', flag: '🇬🇧', value: '278', bar: 9 },
      { label: 'South Korea', flag: '🇰🇷', value: '31', bar: 1 }
    ],
    '7d': [
      { label: 'India', flag: '🇮🇳', value: '583', bar: 74 },
      { label: 'United States', flag: '🇺🇸', value: '126', bar: 16 },
      { label: 'United Kingdom', flag: '🇬🇧', value: '71', bar: 9 },
      { label: 'South Korea', flag: '🇰🇷', value: '8', bar: 1 }
    ],
    '24h': [
      { label: 'India', flag: '🇮🇳', value: '62', bar: 74 },
      { label: 'United States', flag: '🇺🇸', value: '13', bar: 15 },
      { label: 'United Kingdom', flag: '🇬🇧', value: '8', bar: 10 },
      { label: 'South Korea', flag: '🇰🇷', value: '1', bar: 1 }
    ]
  };

  const PERIOD_LABELS = {
    'last 24 hours': '24h',
    'last 7 days': '7d',
    'last 30 days': '30d'
  };
  let pinnedPeriod = null;

  function periodFromLabel(text) {
    const t = String(text || '').replace(/\s+/g, ' ').trim().toLowerCase();
    if (!t || t.length > 22) return null;
    if (PERIOD_LABELS[t]) return PERIOD_LABELS[t];
    for (const key of Object.keys(PERIOD_LABELS)) {
      if (t.startsWith(key)) return PERIOD_LABELS[key];
    }
    return null;
  }

  function periodFromTrigger() {
    let best = null;
    let bestArea = Infinity;
    const nodes = document.querySelectorAll('button, [role="button"], span, div, p');
    for (const el of nodes) {
      if (el.closest('[data-dp-chart], [role="listbox"], [role="menu"], [data-radix-popper-content-wrapper]')) continue;
      let direct = '';
      for (const n of el.childNodes) {
        if (n.nodeType === 3) direct += n.nodeValue;
      }
      const period = periodFromLabel(direct);
      if (!period) continue;
      const r = el.getBoundingClientRect();
      if (r.top < 0 || r.top > 460 || r.width < 36) continue;
      const area = r.width * r.height;
      if (area > 0 && area < bestArea) {
        bestArea = area;
        best = period;
      }
    }
    return best;
  }

  function daySerial(label) {
    const months = { jan: 1, feb: 2, mar: 3, apr: 4, may: 5, jun: 6, jul: 7, aug: 8, sep: 9, oct: 10, nov: 11, dec: 12 };
    const m = String(label).trim().match(/^([A-Za-z]{3})\s+(\d{1,2})$/);
    if (!m || !months[m[1].toLowerCase()]) return null;
    return months[m[1].toLowerCase()] * 31 + Number(m[2]);
  }

  function periodFromChart() {
    const svg = chartSvgEl();
    if (!svg) return null;
    const zone = svg.getBoundingClientRect();
    const texts = [];
    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    let n;
    while ((n = walker.nextNode())) {
      const el = n.parentElement;
      if (!el || el.closest('[data-dp-chart]')) continue;
      const style = getComputedStyle(el);
      if (style.visibility === 'hidden' || style.display === 'none') continue;
      const t = n.nodeValue.trim();
      if (!t || t.length > 14) continue;
      const r = el.getBoundingClientRect();
      const cx = r.left + r.width / 2;
      const cy = r.top + r.height / 2;
      if (cx < zone.left - 30 || cx > zone.right + 30) continue;
      if (cy < zone.top - 8 || cy > zone.bottom + 48) continue;
      texts.push(t);
    }
    const hours = texts.filter((t) => /^\d{1,2}\s*(am|pm)$/i.test(t));
    const dates = texts.map(daySerial).filter((v) => v != null);
    if (hours.length >= 2) return '24h';
    if (dates.length >= 2) {
      const span = Math.max(...dates) - Math.min(...dates);
      return span >= 12 ? '30d' : '7d';
    }
    return null;
  }

  function selectedPeriod() {
    // A click on the menu is the choice the user just made. The address bar
    // stays on ?period=24h, which is why both charts were identical.
    if (pinnedPeriod) return pinnedPeriod;
    const trigger = periodFromTrigger();
    if (trigger) return trigger;
    const axis = periodFromChart();
    if (axis) return axis;
    const q = new URLSearchParams(location.search).get('period') || '';
    if (q === '24h' || q === '7d' || q === '30d') return q;
    return '24h';
  }

  document.addEventListener('click', (event) => {
    let el = event.target;
    for (let i = 0; i < 6 && el; i++) {
      const period = periodFromLabel(el.innerText);
      if (period) {
        pinnedPeriod = period;
        schedule();
        return;
      }
      el = el.parentElement;
    }
  }, true);

  let observer;
  let scheduled = false;

  function fontSize(el) {
    try {
      return parseFloat(getComputedStyle(el).fontSize) || 0;
    } catch (_) {
      return 0;
    }
  }

  function exactTextNodes(root, label) {
    const out = [];
    const want = label.toLowerCase();
    const it = document.createNodeIterator(root, NodeFilter.SHOW_TEXT);
    let n;
    while ((n = it.nextNode())) {
      if (n.nodeValue.trim().toLowerCase() === want) out.push(n);
    }
    return out;
  }

  function hasExact(root, label) {
    return exactTextNodes(root, label).length > 0;
  }

  function numericLeaves(root, percent) {
    const out = [];
    for (const el of root.querySelectorAll('*')) {
      if (el.children.length) continue;
      if (el.closest('[data-dp-metric], [data-dp-owned-delta]')) continue;
      const t = el.textContent.trim();
      if (!/^[+-]?[\d,.]+%?$/.test(t)) continue;
      const isPct = t.includes('%');
      if (percent === true && !isPct) continue;
      if (percent === false && isPct) continue;
      out.push(el);
    }
    out.sort((a, b) => fontSize(b) - fontSize(a));
    return out;
  }

  function paintDelta(badge, delta) {
    const down = String(delta).trim().startsWith('-');
    badge.textContent = delta;
    // Short rounded rectangle. A full pill radius turns "+4%" into a circle.
    const color = down ? '#d98986' : '#5dbe8c';
    const bg = down ? '#2c2020' : '#202c22';
    badge.style.cssText = [
      'display:inline-flex',
      'align-items:center',
      'justify-content:center',
      'flex:none',
      'position:static',
      'width:auto',
      'height:20px',
      'min-width:0',
      'aspect-ratio:auto',
      'margin:0 0 0 14px',
      'align-self:center',
      'padding:0 6px',
      'border-radius:6px',
      'font-size:12px',
      'font-weight:500',
      'line-height:16px',
      'letter-spacing:0',
      'white-space:nowrap',
      'vertical-align:middle',
      'box-sizing:border-box',
      'border:0',
      `color:${color}`,
      `background:${bg}`
    ].map((rule) => rule + ' !important').join(';');
  }

  function hideNumberFragments(root, metric, badge) {
    for (const el of root.querySelectorAll('*')) {
      if (el === metric || el === badge || el.dataset.dpMetricRow) continue;
      if (el.contains(metric) || el.contains(badge)) continue;
      const t = el.textContent.replace(/\s+/g, '');
      if (t === '%' || /^[+-]?[\d,.]+%?$/.test(t)) {
        el.style.setProperty('display', 'none', 'important');
      }
    }
  }

  // One number and one pill, on the same line as the big figure.
  // The label stays above the line. Leftover digits, split % marks, and the
  // native 0% pill are hidden so they cannot sit on top of either.
  function writeMetric(box, value, delta) {
    const leaves = numericLeaves(box, null);
    const main = leaves[0];
    let metric = box.querySelector('[data-dp-metric]');
    const row = (main && main.parentElement) || (metric && metric.parentElement);
    if (!row) return;
    if (!metric) {
      metric = document.createElement('span');
      metric.dataset.dpMetric = '1';
      if (main) row.insertBefore(metric, main);
      else row.appendChild(metric);
    }
    if (main) {
      const cs = getComputedStyle(main);
      metric.style.fontSize = cs.fontSize;
      metric.style.fontWeight = cs.fontWeight;
      metric.style.fontFamily = cs.fontFamily;
      metric.style.letterSpacing = cs.letterSpacing;
      metric.style.lineHeight = cs.lineHeight;
      metric.style.color = cs.color;
    }
    metric.style.whiteSpace = 'nowrap';
    metric.style.display = 'inline';
    metric.style.flex = 'none';
    metric.textContent = value;

    let badge = box.querySelector('[data-dp-owned-delta]');
    if (!badge) {
      badge = document.createElement('span');
      badge.dataset.dpOwnedDelta = '1';
    }
    paintDelta(badge, delta);

    const labelInRow = Array.from(row.children).some((child) => {
      if (child === metric || child === badge || child.dataset.dpMetricRow) return false;
      const t = child.textContent.trim().toLowerCase();
      return t === 'visitors' || t === 'page views' || t === 'bounce rate';
    });
    if (labelInRow) {
      let group = row.querySelector('[data-dp-metric-row]');
      if (!group) {
        group = document.createElement('span');
        group.dataset.dpMetricRow = '1';
        group.style.cssText = 'display:inline-flex;align-items:center;flex-wrap:nowrap;white-space:nowrap;overflow:visible;';
        row.insertBefore(group, metric);
      }
      if (metric.parentElement !== group) group.appendChild(metric);
      if (badge.parentElement !== group) group.appendChild(badge);
    } else {
      if (badge.previousElementSibling !== metric) metric.after(badge);
      row.style.display = 'flex';
      row.style.flexDirection = 'row';
      row.style.alignItems = 'center';
      row.style.flexWrap = 'nowrap';
      row.style.overflow = 'visible';
      row.style.whiteSpace = 'nowrap';
    }

    hideNumberFragments(row, metric, badge);
    if (row !== box) hideNumberFragments(box, metric, badge);
  }

  function setText(el, value) {
    if (!el || el.textContent.trim() === value) return;
    el.textContent = value;
  }

  function cardBox(label) {
    const others = ['visitors', 'page views', 'bounce rate'].filter(
      (h) => h !== label.toLowerCase()
    );
    for (const tn of exactTextNodes(document.body, label)) {
      let el = tn.parentElement;
      let prev = el;
      while (el && el !== document.body) {
        el = el.parentElement;
        if (!el) break;
        if (others.some((o) => hasExact(el, o))) return prev;
        prev = el;
      }
    }
    return null;
  }

  function updateCards() {
    const spec = PERIODS[selectedPeriod()];
    const CARD = {
      Visitors: { value: spec.visitors, delta: spec.dV },
      'Page Views': { value: spec.views, delta: spec.dP },
      'Bounce Rate': { value: spec.bounce, delta: spec.dB }
    };
    for (const [label, spec] of Object.entries(CARD)) {
      const box = cardBox(label);
      if (!box) continue;
      writeMetric(box, spec.value, spec.delta);
    }
  }

  function rowBox(textNode) {
    let el = textNode.parentElement;
    let best = el;
    while (el && el !== document.body) {
      const r = el.getBoundingClientRect();
      if (r.height > 88) return best;
      if (r.height >= 18 && r.width >= 120) best = el;
      el = el.parentElement;
    }
    return best;
  }

  function setBar(row, pct) {
    if (pct == null) return;
    for (const el of row.querySelectorAll('div, span')) {
      const style = el.getAttribute('style') || '';
      if (/width\s*:\s*[\d.]+%/.test(style)) {
        el.style.width = pct + '%';
        return;
      }
    }
  }

  function routeText(el) {
    return (el.textContent || '').replace(/[\d,%+\s]/g, '').toLowerCase();
  }

  function findLabelRow(label) {
    for (const tn of exactTextNodes(document.body, label)) {
      const host = tn.parentElement;
      if (!host || host.closest('[data-dp-chart], [data-dp-ref], [data-dp-country], [role="dialog"], [data-dp-detail-root]')) continue;
      const row = rowBox(tn);
      if (!row || row.dataset.dpNativeRef || row.dataset.dpRef) continue;
      if (row.getBoundingClientRect().height < 16) continue;
      return row;
    }
    return null;
  }

  function findRouteRows(label) {
    const want = label.toLowerCase();
    const found = [];
    for (const el of document.body.querySelectorAll('a, span, div, p, td')) {
      if (el.closest('[data-dp-chart], [role="dialog"], [data-dp-detail-root]')) continue;
      if (routeText(el) !== want) continue;
      let tighter = false;
      for (const child of el.children) {
        if (routeText(child) === want) tighter = true;
      }
      if (tighter) continue;
      const row = rowBox(el.firstChild && el.firstChild.nodeType === 3 ? el.firstChild : el);
      if (!row || found.includes(row)) continue;
      // A lone "/" inside /fraud must not claim that row.
      if (routeText(row) !== want) continue;
      found.push(row);
    }
    return found;
  }

  function updateRows() {
    const rows = PERIODS[selectedPeriod()].rows.concat(SHARE_ROWS);
    const specs = rows.slice().sort((a, b) => b.label.length - a.label.length);
    for (const spec of specs) {
      for (const row of findRouteRows(spec.label)) {
        const wantPct = spec.value.includes('%');
        const mains = numericLeaves(row, wantPct);
        if (mains[0]) setText(mains[0], spec.value);
        setBar(row, spec.bar);
      }
    }
    ensureReferrers();
    ensureCountries();
  }

  let countryTemplateHtml = null;
  let countryParent = null;

  function ensureCountries() {
    if (!countryTemplateHtml) {
      const native = findRouteRows('India').find((row) => !row.dataset.dpCountry);
      if (!native) return;
      countryTemplateHtml = native.outerHTML;
      countryParent = native.parentElement;
      native.style.display = 'none';
      native.dataset.dpNativeCountry = '1';
    }
    if (!countryParent || !countryParent.isConnected) {
      countryTemplateHtml = null;
      countryParent = null;
      return;
    }
    countryParent.querySelectorAll('[data-dp-country]').forEach((row) => row.remove());
    (COUNTRIES[selectedPeriod()] || []).forEach((country) => {
      const holder = document.createElement('div');
      holder.innerHTML = countryTemplateHtml;
      const row = holder.firstElementChild;
      if (!row) return;
      row.dataset.dpCountry = country.label;
      const walker = document.createTreeWalker(row, NodeFilter.SHOW_TEXT);
      let node;
      while ((node = walker.nextNode())) {
        if (node.nodeValue.trim().toLowerCase() === 'india') {
          node.nodeValue = country.label;
          break;
        }
      }
      const flagImg = row.querySelector('img');
      const flag = document.createElement('span');
      flag.textContent = country.flag;
      flag.style.cssText = 'font-size:16px;line-height:1;margin-right:8px';
      if (flagImg) flagImg.replaceWith(flag);
      else row.insertBefore(flag, row.firstChild);
      const mains = numericLeaves(row, true).concat(numericLeaves(row, false));
      if (mains[0]) setText(mains[0], country.value);
      setBar(row, country.bar);
      countryParent.appendChild(row);
    });
  }

  const REF_LOGOS = {
    'vercel.com': '<svg viewBox="0 0 16 16" width="16" height="16"><path fill="#fff" d="M8 1.4 14.8 14H1.2L8 1.4z"/></svg>',
    'linkedin.com': '<svg viewBox="0 0 16 16" width="16" height="16"><rect width="16" height="16" rx="2" fill="#0A66C2"/><path fill="#fff" d="M3.5 6.2h1.6v6.2H3.5V6.2zM4.3 3.3a1 1 0 1 1 0 2 1 1 0 0 1 0-2zM6.7 6.2H8.2v.9h.1c.2-.4.8-.9 1.7-.9 1.8 0 2.1 1.2 2.1 2.7v3.5H10.5V9.2c0-.8 0-1.7-1.1-1.7s-1.2.8-1.2 1.7v2.2H6.7V6.2z"/></svg>',
    'x.com': '<svg viewBox="0 0 16 16" width="16" height="16"><path fill="#fff" d="M9.2 7 13.8 2h-1.1L8.7 6.3 5.5 2H2.2l4.8 7L2.2 14h1.1l4.2-4.5L10.5 14h3.3L9.2 7zm-1.5 1.6-.5-.7L3.7 2.8h1.7l3.1 4.4.5.7 4 5.7h-1.7l-3.6-5z"/></svg>',
    'google.com': '<svg viewBox="0 0 16 16" width="16" height="16"><path fill="#4285F4" d="M15 8.2c0-.5-.1-1-.2-1.5H8.2v2.8h3.8a3.3 3.3 0 0 1-1.4 2.2v1.8h2.3C14.4 12.2 15 10.3 15 8.2z"/><path fill="#34A853" d="M8.2 15c2 0 3.6-.6 4.8-1.7l-2.3-1.8c-.7.4-1.5.7-2.5.7-1.9 0-3.6-1.3-4.1-3.1H1.7v1.9A7 7 0 0 0 8.2 15z"/><path fill="#FBBC05" d="M4.1 9.1a4.2 4.2 0 0 1 0-2.7V4.5H1.7a7 7 0 0 0 0 6.5l2.4-1.9z"/><path fill="#EA4335" d="M8.2 3.7c1.1 0 2 .4 2.7 1.1L13.1 2.6A7 7 0 0 0 1.7 4.5l2.4 1.9c.5-1.8 2.2-2.7 4.1-2.7z"/></svg>',
    'github.com': '<svg viewBox="0 0 16 16" width="16" height="16"><path fill="#fff" d="M8 1.3a6.7 6.7 0 0 0-2.1 13c.3.1.5-.1.5-.3v-1.2c-1.7.4-2.1-.7-2.1-.7-.3-.7-.7-.8-.7-.8-.5-.4 0-.4 0-.4.6.1.9.6.9.6.5 1 1.4.7 1.8.5.1-.4.2-.7.4-.8-1.4-.2-2.8-.7-2.8-3 0-.7.3-1.2.7-1.6-.1-.2-.3-.8 0-1.7 0 0 .5-.2 1.8.6a6 6 0 0 1 3.2 0c1.3-.8 1.8-.6 1.8-.6.3.9.1 1.5 0 1.7.4.4.7.9.7 1.6 0 2.3-1.5 2.8-2.9 3 .3.2.5.6.5 1.2v1.7c0 .2.1.4.5.3A6.7 6.7 0 0 0 8 1.3z"/></svg>',
    'bing.com': '<svg viewBox="0 0 16 16" width="16" height="16"><path fill="#258FFA" d="M3.2 2.2 6.4 3.3v6.8L9.5 8.7 13 11 6.4 14V5.4L3.2 4.4V2.2z"/></svg>',
    'v0.dev': '<svg viewBox="0 0 16 16" width="16" height="16"><text x="0.5" y="12" fill="#fff" font-size="9" font-family="ui-sans-serif,system-ui,sans-serif" font-weight="700">v0</text></svg>'
  };

  let referrerTemplateHtml = null;
  let referrerParent = null;

  function ensureReferrers() {
    if (!referrerTemplateHtml) {
      const native = findLabelRow('vercel.com');
      if (!native) return;
      referrerTemplateHtml = native.outerHTML;
      referrerParent = native.parentElement;
      native.style.display = 'none';
      native.dataset.dpNativeRef = '1';
    }
    if (!referrerParent || !referrerParent.isConnected) {
      referrerTemplateHtml = null;
      referrerParent = null;
      return;
    }
    referrerParent.querySelectorAll('[data-dp-ref]').forEach((row) => row.remove());
    const refs = PERIODS[selectedPeriod()].refs || [];
    refs.forEach((ref) => {
      const holder = document.createElement('div');
      holder.innerHTML = referrerTemplateHtml;
      const row = holder.firstElementChild;
      if (!row) return;
      row.dataset.dpRef = ref.label;
      const walker = document.createTreeWalker(row, NodeFilter.SHOW_TEXT);
      let node;
      while ((node = walker.nextNode())) {
        if (node.nodeValue.trim().toLowerCase() === 'vercel.com') {
          node.nodeValue = ref.label;
          break;
        }
      }
      const mark = row.querySelector('img, svg');
      if (mark) {
        const icon = document.createElement('span');
        icon.dataset.dpLogo = ref.label;
        icon.style.cssText = 'display:inline-flex;width:16px;height:16px;align-items:center;justify-content:center;flex:none';
        icon.innerHTML = REF_LOGOS[ref.label] || '';
        mark.replaceWith(icon);
      }
      const mains = numericLeaves(row, false);
      if (mains[0]) setText(mains[0], ref.value);
      setBar(row, ref.bar);
      referrerParent.appendChild(row);
    });
  }

  const detailTemplates = new WeakMap();

  function periodTotals() {
    const spec = PERIODS[selectedPeriod()];
    return {
      visitors: Number(spec.visitors.replace(/,/g, '')),
      views: Number(spec.views.replace(/,/g, ''))
    };
  }

  function comma(n) {
    return Math.round(n).toLocaleString('en-US');
  }

  function viewsFor(count) {
    const totals = periodTotals();
    return comma(count * totals.views / totals.visitors);
  }

  function shareOf(count) {
    const totals = periodTotals();
    return Math.max(1, Math.round((count * 100) / totals.visitors));
  }

  function countFrom(value) {
    return Number(String(value).replace(/[^\d]/g, '')) || 0;
  }

  function detailItems(title) {
    const period = selectedPeriod();
    if (title === 'Referrers') {
      return (PERIODS[period].refs || []).map((ref) => {
        const count = countFrom(ref.value);
        return { label: ref.label, visitors: ref.value, views: viewsFor(count), pct: shareOf(count), logo: REF_LOGOS[ref.label] };
      });
    }
    if (title === 'Countries') {
      return (COUNTRIES[period] || []).map((country) => {
        const count = countFrom(country.value);
        return { label: country.label, visitors: country.value, views: viewsFor(count), pct: country.bar, flag: country.flag };
      });
    }
    const totals = periodTotals();
    const shares = title === 'Devices'
      ? [{ label: 'Desktop', pct: 67 }, { label: 'Mobile', pct: 33 }]
      : [{ label: 'Windows', pct: 44 }, { label: 'Android', pct: 33 }, { label: 'GNU/Linux', pct: 23 }];
    return shares.map((row) => {
      const count = Math.round(totals.visitors * row.pct / 100);
      return { label: row.label, visitors: comma(count), views: viewsFor(count), pct: row.pct };
    });
  }

  function detailTitle(root) {
    for (const title of ['Referrers', 'Countries', 'Devices', 'Operating Systems']) {
      if (exactTextNodes(root, title).length) return title;
    }
    return null;
  }

  function detailRoots() {
    const found = [];
    const seen = new Set();
    for (const tn of exactTextNodes(document.body, 'Close')) {
      let el = tn.parentElement;
      for (let i = 0; i < 12 && el && el !== document.body; i++) {
        const title = detailTitle(el);
        if (title) {
          if (!seen.has(el)) {
            seen.add(el);
            found.push({ el, title });
          }
          break;
        }
        el = el.parentElement;
      }
    }
    return found;
  }

  function rowLabelText(row) {
    const walker = document.createTreeWalker(row, NodeFilter.SHOW_TEXT);
    let node;
    while ((node = walker.nextNode())) {
      const text = node.nodeValue.trim();
      if (!text || /^[+-]?[\d,.]+%?$/.test(text)) continue;
      if (/^(visitors|page views|close|referrers|countries|devices|operating systems)$/i.test(text)) continue;
      return text;
    }
    return '';
  }

  function orderedNumbers(row) {
    const out = [];
    for (const el of row.querySelectorAll('*')) {
      if (el.children.length) continue;
      if (!/^[+-]?[\d,.]+%?$/.test(el.textContent.trim())) continue;
      out.push(el);
    }
    return out;
  }

  function isDetailRow(el) {
    if (!el || el.dataset.dpDetailRow) return false;
    const box = el.getBoundingClientRect();
    if (box.height < 18 || box.height > 80 || box.width < 160) return false;
    if (!orderedNumbers(el).length) return false;
    const label = rowLabelText(el);
    return label.length > 0 && label.length < 40;
  }

  function firstDetailRow(root) {
    for (const el of root.querySelectorAll('div, li, tr, a')) {
      if (!isDetailRow(el)) continue;
      if ([...el.querySelectorAll('div, li, tr, a')].some(isDetailRow)) continue;
      return el;
    }
    return null;
  }

  function paintDetailRow(row, item, templateLabel) {
    const walker = document.createTreeWalker(row, NodeFilter.SHOW_TEXT);
    let node;
    while ((node = walker.nextNode())) {
      if (node.nodeValue.trim() === templateLabel) {
        node.nodeValue = item.label;
        break;
      }
    }
    const mark = row.querySelector('img, svg');
    if (item.flag) {
      const flag = document.createElement('span');
      flag.textContent = item.flag;
      flag.style.cssText = 'font-size:16px;line-height:1;margin-right:8px';
      if (mark) mark.replaceWith(flag);
      else row.insertBefore(flag, row.firstChild);
    } else if (item.logo && mark) {
      const icon = document.createElement('span');
      icon.style.cssText = 'display:inline-flex;width:16px;height:16px;align-items:center;justify-content:center;flex:none';
      icon.innerHTML = item.logo;
      mark.replaceWith(icon);
    }
    const leaves = orderedNumbers(row);
    const pct = leaves.find((el) => el.textContent.includes('%'));
    const counts = leaves.filter((el) => el !== pct);
    counts.sort((a, b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left);
    if (pct) setText(pct, item.pct + '%');
    if (counts[0]) setText(counts[0], item.visitors);
    if (counts[1]) setText(counts[1], item.views);
    setBar(row, item.pct);
  }

  function fillDetailDialogs() {
    for (const { el, title } of detailRoots()) {
      el.dataset.dpDetailRoot = '1';
      const native = firstDetailRow(el);
      let saved = detailTemplates.get(el);
      if (native) {
        saved = {
          html: native.outerHTML,
          label: rowLabelText(native),
          parent: native.parentElement
        };
        detailTemplates.set(el, saved);
      }
      if (!saved || !saved.parent || !saved.parent.isConnected || !saved.label) continue;
      for (const child of saved.parent.children) {
        if (child.dataset.dpDetailRow) continue;
        if (isDetailRow(child) || child.dataset.dpNativeDetail) {
          child.style.setProperty('display', 'none', 'important');
          child.dataset.dpNativeDetail = '1';
        }
      }
      saved.parent.querySelectorAll('[data-dp-detail-row]').forEach((row) => row.remove());
      for (const item of detailItems(title)) {
        const holder = document.createElement('div');
        holder.innerHTML = saved.html;
        const row = holder.firstElementChild;
        if (!row) continue;
        row.dataset.dpDetailRow = '1';
        row.style.display = '';
        saved.parent.appendChild(row);
        paintDetailRow(row, item, saved.label);
      }
    }
  }

  function seriesFor(metric, period) {
    if (metric === 'Page Views') {
      if (period === '24h') {
        const sum = HOURLY.reduce((a, b) => a + b, 0);
        const out = HOURLY.map((v) => Math.round((v * 286) / sum));
        out[out.length - 2] += 286 - out.reduce((a, b) => a + b, 0);
        return out;
      }
      if (period === '7d') return PAGEVIEWS.slice(-7);
      return PAGEVIEWS;
    }
    if (metric === 'Bounce Rate') {
      const n = period === '24h' ? 24 : period === '7d' ? 7 : 30;
      const center = period === '24h' ? 27.1 : period === '7d' ? 32.4 : 34.2;
      return Array.from({ length: n }, (_, i) =>
        Math.round((center + Math.sin(i * 0.9) * 2.4 + Math.sin(i * 0.35) * 1.1) * 10) / 10
      );
    }
    if (period === '24h') return HOURLY.slice();
    if (period === '7d') return DAILY.slice(-7);
    return DAILY.slice();
  }

  function axisLabels(period) {
    if (period === '24h') {
      return [
        { i: 0, text: '12am' },
        { i: 6, text: '6am' },
        { i: 12, text: '12pm' },
        { i: 18, text: '6pm' },
        { i: 23, text: '11pm' }
      ];
    }
    if (period === '7d') {
      return [
        { i: 0, text: 'Nov 20' },
        { i: 2, text: 'Nov 22' },
        { i: 4, text: 'Nov 24' },
        { i: 6, text: 'Nov 26' }
      ];
    }
    return [
      { i: 0, text: 'Oct 28' },
      { i: 10, text: 'Nov 7' },
      { i: 20, text: 'Nov 17' },
      { i: 29, text: 'Nov 26' }
    ];
  }

  function niceMax(peak) {
    if (peak <= 8) return 8;
    if (peak <= 16) return 16;
    if (peak <= 40) return 40;
    if (peak <= 80) return 80;
    if (peak <= 160) return 200;
    if (peak <= 400) return 500;
    if (peak <= 700) return 800;
    return Math.ceil((peak * 1.2) / 100) * 100;
  }

  function activeMetric() {
    for (const label of ['Visitors', 'Page Views', 'Bounce Rate']) {
      const box = cardBox(label);
      if (!box) continue;
      for (const el of box.querySelectorAll('*')) {
        const r = el.getBoundingClientRect();
        if (r.height <= 0 || r.height > 3 || r.width < 36) continue;
        const bg = getComputedStyle(el).backgroundColor || '';
        if (bg.includes('255, 255, 255')) return label;
      }
    }
    return 'Visitors';
  }

  function chartSvgEl() {
    const list = Array.from(document.querySelectorAll('svg')).filter((svg) => {
      if (svg.closest('[data-dp-chart]')) return false;
      const r = svg.getBoundingClientRect();
      return r.width > 320 && r.height > 90 && r.height < 480;
    });
    list.sort((a, b) => {
      const ra = a.getBoundingClientRect();
      const rb = b.getBoundingClientRect();
      return rb.width * rb.height - ra.width * ra.height;
    });
    return list[0] || null;
  }

  function hideLabelsIn(rect) {
    const it = document.createNodeIterator(document.body, NodeFilter.SHOW_TEXT);
    let n;
    while ((n = it.nextNode())) {
      const t = n.nodeValue.trim();
      if (!/^(\d{1,2}\s?(am|pm)|[0-9]{1,3}|[A-Z][a-z]{2}\s+\d{1,2})$/i.test(t)) continue;
      const el = n.parentElement;
      if (!el || el.closest('[data-dp-chart]')) continue;
      const b = el.getBoundingClientRect();
      const cx = b.left + b.width / 2;
      const cy = b.top + b.height / 2;
      if (cx < rect.left - 6 || cx > rect.right + 6) continue;
      if (cy < rect.top - 6 || cy > rect.bottom + 6) continue;
      el.style.visibility = 'hidden';
    }
  }

  function paintChart() {
    const svg = chartSvgEl();
    if (!svg) return;
    svg.style.pointerEvents = 'none';
    const parent = svg.parentElement;
    if (!parent) return;

    const sr = svg.getBoundingClientRect();
    const pr = parent.getBoundingClientRect();
    if (sr.width < 200 || sr.height < 80) return;

    const left = Math.max(0, sr.left - pr.left - 46);
    const top = Math.max(0, sr.top - pr.top - 4);
    const width = Math.min(pr.width - left, sr.width + 46 + 12);
    const height = Math.min(pr.height - top, sr.height + 32);
    // Never cover the metric cards or the panels under the chart.
    if (height > sr.height + 80 || width > sr.width + 120) return;

    if (getComputedStyle(parent).position === 'static') parent.style.position = 'relative';

    let overlay = parent.querySelector(':scope > [data-dp-chart]');
    if (!overlay) {
      overlay = document.createElement('div');
      overlay.dataset.dpChart = '1';
      overlay.style.position = 'absolute';
      overlay.style.zIndex = '30';
      overlay.style.background = '#000';
      overlay.style.cursor = 'crosshair';
      overlay.style.pointerEvents = 'auto';
      parent.appendChild(overlay);
    }
    overlay.style.left = left + 'px';
    overlay.style.top = top + 'px';
    overlay.style.width = width + 'px';
    overlay.style.height = height + 'px';

    const period = selectedPeriod();
    const box = overlay.getBoundingClientRect();
    hideLabelsIn(box);

    const metric = activeMetric();
    const data = seriesFor(metric, period);
    const sig = period + ':' + metric + ':' + Math.round(width) + 'x' + Math.round(height) + ':tip';
    if (overlay.dataset.sig === sig) return;
    overlay.dataset.sig = sig;

    const w = Math.max(Math.round(width), 1);
    const h = Math.max(Math.round(height), 1);
    const padL = 42;
    const padR = 10;
    const padT = 14;
    const padB = 26;
    const yMax = metric === 'Bounce Rate'
      ? 60
      : period === '24h'
        ? niceMax(Math.max(...data, 1))
        : metric === 'Page Views'
          ? 800
          : 200;
    const ticks = metric === 'Bounce Rate' ? [0, 20, 40, 60] : [0, Math.round(yMax / 2), yMax];
    const fmt = (v) => (metric === 'Bounce Rate' ? v + '%' : String(v));

    const xs = data.map((_, i) => padL + (i * (w - padL - padR)) / (data.length - 1));
    const ys = data.map((v) => padT + (1 - v / yMax) * (h - padT - padB));
    const baseY = h - padB;
    const toPt = (i) => xs[i].toFixed(1) + ',' + ys[i].toFixed(1);
    const solid = data
      .slice(0, -1)
      .map((_, i) => (i === 0 ? 'M' : 'L') + toPt(i))
      .join(' ');
    const area =
      data.map((_, i) => (i === 0 ? 'M' : 'L') + toPt(i)).join(' ') +
      ' L' + xs[xs.length - 1].toFixed(1) + ',' + baseY.toFixed(1) +
      ' L' + xs[0].toFixed(1) + ',' + baseY.toFixed(1) + ' Z';
    const dash = 'M' + toPt(data.length - 2) + ' L' + toPt(data.length - 1);
    const labels = axisLabels(period);

    overlay.innerHTML =
      '<svg width="' + w + '" height="' + h + '" viewBox="0 0 ' + w + ' ' + h + '" xmlns="http://www.w3.org/2000/svg">' +
      '<defs><linearGradient id="dpArea" x1="0" y1="0" x2="0" y2="1">' +
      '<stop offset="0%" stop-color="#0070f3" stop-opacity="0.35"/>' +
      '<stop offset="100%" stop-color="#0070f3" stop-opacity="0"/>' +
      '</linearGradient></defs>' +
      ticks.map((tick) => {
        const y = padT + (1 - tick / yMax) * (h - padT - padB);
        return '<line x1="' + padL + '" y1="' + y + '" x2="' + (w - padR) + '" y2="' + y + '" stroke="rgba(255,255,255,0.08)"/>' +
          '<text x="' + (padL - 8) + '" y="' + (y + 4) + '" fill="#666" font-size="11" text-anchor="end">' + fmt(tick) + '</text>';
      }).join('') +
      '<path d="' + area + '" fill="url(#dpArea)"/>' +
      '<path d="' + solid + '" fill="none" stroke="#0070f3" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"/>' +
      '<path d="' + dash + '" fill="none" stroke="#0070f3" stroke-width="2" stroke-dasharray="4 4" stroke-linecap="round"/>' +
      labels.map((lab, i) => {
        const x = padL + (lab.i * (w - padL - padR)) / (data.length - 1);
        const anchor = i === 0 ? 'start' : i === labels.length - 1 ? 'end' : 'middle';
        return '<text x="' + x + '" y="' + (h - 6) + '" fill="#666" font-size="11" text-anchor="' + anchor + '">' + lab.text + '</text>';
      }).join('') +
      '</svg><div data-dp-tip style="position:absolute;inset:0;display:none;pointer-events:none"></div>';

    const tip = overlay.querySelector('[data-dp-tip]');
    overlay.onmousemove = (event) => {
      const rect = overlay.getBoundingClientRect();
      const x = event.clientX - rect.left;
      let nearest = 0;
      let best = Infinity;
      xs.forEach((px, i) => {
        const dist = Math.abs(px - x);
        if (dist < best) {
          best = dist;
          nearest = i;
        }
      });
      const px = xs[nearest];
      const py = ys[nearest];
      const value = data[nearest];
      const shown = metric === 'Bounce Rate'
        ? Number(value).toFixed(1) + '%'
        : Math.round(value).toLocaleString('en-US');
      const when = pointWhen(period, nearest);
      const tipLeft = px > w - 168 ? px - 156 : px + 14;
      const tipTop = Math.max(8, py - 34);
      tip.style.display = 'block';
      tip.innerHTML =
        '<div style="position:absolute;left:' + px + 'px;top:' + padT + 'px;width:1px;height:' + (baseY - padT) + 'px;background:rgba(255,255,255,.92)"></div>' +
        '<div style="position:absolute;left:' + (px - 4) + 'px;top:' + (py - 4) + 'px;width:8px;height:8px;border-radius:50%;background:#0070f3;box-shadow:0 0 0 2px #000"></div>' +
        '<div style="position:absolute;left:' + tipLeft + 'px;top:' + tipTop + 'px;background:#0a0a0a;border:1px solid #2a2a2a;border-radius:8px;padding:8px 10px;font:12px/1.35 -apple-system,BlinkMacSystemFont,Segoe UI,sans-serif;color:#fff;white-space:nowrap">' +
          '<div style="display:flex;align-items:center;gap:6px"><span style="width:7px;height:7px;border-radius:50%;background:#0070f3;display:inline-block"></span><span style="color:#a1a1aa">' + metric + '</span> <b>' + shown + '</b></div>' +
          '<div style="color:#888;margin-top:2px;padding-left:13px">' + when + '</div>' +
        '</div>';
    };
    overlay.onmouseleave = () => {
      tip.style.display = 'none';
      tip.innerHTML = '';
    };
  }

  function pointWhen(period, index) {
    if (period === '24h') {
      const label = (hour) => {
        const h = ((hour % 24) + 24) % 24;
        if (h === 0) return '12am';
        if (h === 12) return '12pm';
        if (h < 12) return h + 'am';
        return (h - 12) + 'pm';
      };
      return label(index) + ' – ' + label(index + 1);
    }
    const start = new Date(2026, 9, 28);
    const day = new Date(start);
    day.setDate(start.getDate() + (period === '7d' ? 23 + index : index));
    const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    return months[day.getMonth()] + ' ' + day.getDate();
  }

  function updateOnline() {
    const it = document.createNodeIterator(document.body, NodeFilter.SHOW_TEXT);
    let n;
    while ((n = it.nextNode())) {
      if (/^\s*\d+\s+online\s*$/i.test(n.nodeValue)) {
        const next = n.nodeValue.replace(/\d+/, '4');
        if (next !== n.nodeValue) n.nodeValue = next;
      }
    }
  }

  function apply() {
    if (observer) observer.disconnect();
    try {
      updateCards();
      updateRows();
      fillDetailDialogs();
      updateOnline();
      paintChart();
    } catch (err) {
      console.error('[Dashboard Presenter]', err);
    }
    if (observer) {
      observer.observe(document.documentElement, {
        childList: true,
        subtree: true,
        characterData: true
      });
    }
  }

  function schedule() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(() => {
      scheduled = false;
      apply();
    });
  }

  const pushState = history.pushState;
  history.pushState = function () {
    const result = pushState.apply(this, arguments);
    schedule();
    return result;
  };
  window.addEventListener('popstate', schedule);

  observer = new MutationObserver((mutations) => {
    const insideChart = mutations.every((mutation) => {
      const node = mutation.target.nodeType === 1 ? mutation.target : mutation.target.parentElement;
      return node && node.closest && node.closest('[data-dp-chart]');
    });
    if (insideChart) return;
    schedule();
  });
  observer.observe(document.documentElement, {
    childList: true,
    subtree: true,
    characterData: true
  });

  schedule();
  setTimeout(schedule, 600);
  setTimeout(schedule, 1800);
})();
