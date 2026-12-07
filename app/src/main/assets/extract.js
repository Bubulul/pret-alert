/*
 * Preț Alert: citește produse și prețuri din pagina încărcată în browserul intern.
 * Rulează în pagina magazinului. Expune window.__pa.search(q) și window.__pa.product().
 * Nu modifică pagina.
 */
(function () {
  if (window.__pa) return;

  var NUM = '(\\d{1,3}(?:[.\\s\\u00a0\\u202f]\\d{3})+|\\d+)(?:[,.](\\d{1,2}))?';
  var RE_PRICE = new RegExp(NUM + '\\s*(?:lei|ron)\\b', 'i');
  var RE_PRICE_BEFORE = new RegExp('(?:lei|ron)\\s*' + NUM, 'i');
  var BAD_CLASS = /(?:^|[\s_-])(old|initial|strike|striked|strikethrough|rrp|vechi|was|economis\w*|saving\w*|rates?|installments?|monthly|voucher|cashback|loyalty|genius|shipping|transport)(?:$|[\s_-])/i;
  var BAD_TEXT = /(\/\s*lun|lun[aă]\b|\brate\b|economis|reducere|^\s*-\s*\d|^\s*\+|transport|livrare|voucher|cashback|puncte|pre[tț] vechi|pre[tț]ul anterior|PRP|PIR)/i;
  var GOOD_CLASS = /(new|current|final|special|sale|actual|nou|promo|selling|main)/i;
  var CHROME = 'nav,[role=navigation],[role=banner],[role=contentinfo],#header,#footer,.header,.footer,.site-header,.site-footer,.navbar,.cookie,[class*=cookie],[class*=megamenu],[class*=mega-menu]';
  var NOISE_ZONE = /(header|footer|navbar|nav-|menu|breadcrumb|related|similar|recommend|carousel|slider|upsell|cross-?sell|bundle|accesor|viewed|vazute|cookie|banner|modal)/i;

  function toNum(intPart, dec) {
    intPart = String(intPart).replace(/[.\s  ]/g, '');
    if (dec && dec.length === 1) dec += '0';
    var v = parseFloat(intPart + (dec ? '.' + dec : ''));
    return isNaN(v) ? -1 : v;
  }

  // Textul unui element, cu zecimalele din <sup> puse corect: 1.299<sup>99</sup> -> 1.299,99
  function textOf(el) {
    if (!el.querySelector || !el.querySelector('sup')) return el.textContent || '';
    var c = el.cloneNode(true);
    var sups = c.querySelectorAll('sup');
    for (var i = 0; i < sups.length; i++) {
      var t = sups[i].textContent.trim();
      if (/^\d{2}$/.test(t)) sups[i].textContent = ',' + t;
    }
    return c.textContent || '';
  }

  function parsePrice(t) {
    var m = RE_PRICE.exec(t);
    if (m) return toNum(m[1], m[2]);
    m = RE_PRICE_BEFORE.exec(t);
    if (m) return toNum(m[1], m[2]);
    return -1;
  }

  function classChain(el, stop, depth) {
    var s = '';
    for (var i = 0; el && el !== stop && i < depth; i++, el = el.parentElement) {
      s += ' ' + (typeof el.className === 'string' ? el.className : '') + ' ' + (el.id || '') + ' ' + el.tagName;
    }
    return s;
  }

  function isStruck(el, stop) {
    for (var i = 0; el && el !== stop && i < 4; i++, el = el.parentElement) {
      var tag = el.tagName;
      if (tag === 'DEL' || tag === 'S' || tag === 'STRIKE') return true;
      try {
        var cs = getComputedStyle(el);
        if ((cs.textDecorationLine || cs.textDecoration || '').indexOf('line-through') >= 0) return true;
      } catch (e) {}
    }
    return false;
  }

  function fontSize(el) {
    var best = 0;
    var nodes = [el].concat(Array.prototype.slice.call(el.querySelectorAll('*'), 0, 12));
    for (var i = 0; i < nodes.length; i++) {
      try {
        var f = parseFloat(getComputedStyle(nodes[i]).fontSize) || 0;
        if (f > best) best = f;
      } catch (e) {}
    }
    return best;
  }

  /** Elementele cele mai mici care conțin un preț complet („1.299,99 lei”). */
  function priceCandidates(root) {
    var all = root.querySelectorAll('*');
    var out = [];
    for (var i = 0; i < all.length; i++) {
      var el = all[i];
      var tag = el.tagName;
      if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT' || tag === 'svg' || tag === 'OPTION') continue;
      var raw = el.textContent;
      if (!raw || raw.length > 90) continue;
      var t = textOf(el).replace(/[\s  ]+/g, ' ').trim();
      if (t.length > 60) continue;
      var v = parsePrice(t);
      if (v <= 0 || v > 2000000) continue;
      out.push({ el: el, text: t, value: v });
    }
    // păstrează doar cele mai adânci elemente
    return out.filter(function (c) {
      for (var j = 0; j < out.length; j++) {
        if (out[j] !== c && c.el.contains(out[j].el)) return false;
      }
      return true;
    });
  }

  function isBad(c, stop) {
    if (BAD_TEXT.test(c.text)) return true;
    if (BAD_CLASS.test(classChain(c.el, stop, 4))) return true;
    return isStruck(c.el, stop);
  }

  function pickPrice(cands, stop) {
    var good = [], bad = [];
    for (var i = 0; i < cands.length; i++) (isBad(cands[i], stop) ? bad : good).push(cands[i]);
    if (!good.length) return null;
    good.forEach(function (c) {
      c.fs = fontSize(c.el);
      c.pref = GOOD_CLASS.test(classChain(c.el, stop, 3)) ? 1 : 0;
    });
    good.sort(function (a, b) {
      if (b.pref !== a.pref) return b.pref - a.pref;
      if (Math.abs(b.fs - a.fs) > 0.5) return b.fs - a.fs;
      return a.value - b.value;
    });
    var price = good[0].value;
    var old = -1;
    bad.forEach(function (c) {
      if (isStruck(c.el, stop) || /old|vechi|initial|rrp|was|PRP|PIR/i.test(classChain(c.el, stop, 3) + c.text)) {
        if (c.value > price && c.value < price * 3 && c.value > old) old = c.value;
      }
    });
    return { price: price, old: old };
  }

  function absUrl(u) {
    try { return new URL(u, location.href).href; } catch (e) { return null; }
  }

  function imgOf(root) {
    var imgs = root.querySelectorAll('img');
    for (var i = 0; i < imgs.length; i++) {
      var im = imgs[i];
      var cands = [im.getAttribute('data-src'), im.getAttribute('data-original'), im.getAttribute('data-lazy'),
        im.currentSrc, im.getAttribute('src')];
      var ss = im.getAttribute('data-srcset') || im.getAttribute('srcset');
      if (ss) cands.push(ss.split(',')[0].trim().split(' ')[0]);
      for (var j = 0; j < cands.length; j++) {
        var s = cands[j];
        if (s && s.indexOf('data:') !== 0 && !/\.svg(\?|$)|placeholder|blank|spacer|logo/i.test(s)) {
          var a = absUrl(s);
          if (a) return a;
        }
      }
    }
    return null;
  }

  function productLinks(node) {
    var set = {};
    var as = Array.prototype.slice.call(node.querySelectorAll('a[href]'));
    if (node.matches && node.matches('a[href]')) as.push(node);
    for (var i = 0; i < as.length; i++) {
      var h = as[i].href;
      if (!h || h.indexOf('javascript:') === 0 || h.indexOf('#') === h.length - 1) continue;
      try {
        var u = new URL(h);
        if (u.pathname.length > 8) set[u.origin + u.pathname] = 1;
      } catch (e) {}
    }
    return Object.keys(set).length;
  }

  function findCard(el) {
    var prev = el;
    var node = el.parentElement;
    for (var i = 0; node && node !== document.body && i < 12; i++) {
      var links = productLinks(node);
      if (links > 3) return prev;
      if (links >= 1 && node.querySelector('img')) return node;
      prev = node;
      node = node.parentElement;
    }
    return productLinks(prev) >= 1 ? prev : null;
  }

  function clean(t) { return (t || '').replace(/[\s\u00a0]+/g, ' ').trim(); }

  function goodLink(a) {
    if (!a || !a.href || a.href.indexOf('javascript:') === 0) return false;
    try { return new URL(a.href).pathname.length > 8; } catch (e) { return false; }
  }

  function titleAndLink(card) {
    var title = null, url = null;
    var dn = card.getAttribute('data-name') || (card.closest('[data-name]') && card.closest('[data-name]').getAttribute('data-name'));
    if (dn && clean(dn).length >= 8) title = clean(dn);
    if (!title) {
      var hs = card.querySelectorAll('h1,h2,h3,h4,[class*=title],[class*=Title],[class*=name],[class*=Name],[itemprop=name]');
      for (var i = 0; i < hs.length && !title; i++) {
        var t = clean(hs[i].getAttribute('title') || hs[i].textContent);
        if (t.length >= 8 && t.length <= 250 && !RE_PRICE.test(t)) {
          title = t;
          var a0 = hs[i].closest('a[href]') || hs[i].querySelector('a[href]');
          if (goodLink(a0)) url = a0.href;
        }
      }
    }
    var as = Array.prototype.slice.call(card.querySelectorAll('a[href]'));
    var up = card.closest('a[href]');
    if (up) as.unshift(up);
    if (!title) {
      var bestLen = 0;
      for (var j = 0; j < as.length; j++) {
        var a = as[j];
        if (!goodLink(a)) continue;
        var tt = clean(a.getAttribute('title'));
        var txt = clean(a.textContent);
        if (!RE_PRICE.test(txt) && txt.length > tt.length) tt = txt;
        if (!tt) { var im = a.querySelector('img[alt]'); if (im) tt = clean(im.getAttribute('alt')); }
        if (tt.length > bestLen && tt.length <= 250 && !RE_PRICE.test(tt)) { title = tt; url = a.href; bestLen = tt.length; }
      }
    }
    if (!title) {
      var im2 = card.querySelector('img[alt]');
      if (im2 && clean(im2.getAttribute('alt')).length >= 8) title = clean(im2.getAttribute('alt'));
    }
    if (!url) {
      for (var k = 0; k < as.length; k++) if (goodLink(as[k])) { url = as[k].href; break; }
    }
    return title && url && title.length >= 8 ? { title: title, url: url } : null;
  }

  function challengeState() {
    var t = (document.title || '') + ' ' + ((document.body && document.body.innerText) || '').slice(0, 600);
    if (/captcha|just a moment|attention required|verify you are|un moment|trafic neobi[sș]nuit|access denied|checking your browser|[iî]nainte de a continua|before you continue/i.test(t)) return 'challenge';
    return null;
  }

  function search(q) {
    var ch = challengeState();
    if (!document.body) return { state: 'loading', items: [] };
    var cands = priceCandidates(document.body);
    var groups = [];
    for (var i = 0; i < cands.length; i++) {
      var c = cands[i];
      if (c.el.closest(CHROME)) continue;
      var card = findCard(c.el);
      if (!card) continue;
      var g = null;
      for (var k = 0; k < groups.length; k++) if (groups[k].card === card) { g = groups[k]; break; }
      if (!g) { g = { card: card, cands: [] }; groups.push(g); }
      g.cands.push(c);
    }
    var items = [], seen = {};
    for (var j = 0; j < groups.length; j++) {
      var p = pickPrice(groups[j].cands, groups[j].card);
      if (!p) continue;
      var tl = titleAndLink(groups[j].card);
      if (!tl) continue;
      var key = tl.url.split('?')[0].split('#')[0];
      if (seen[key]) continue;
      seen[key] = 1;
      var text = groups[j].card.textContent || '';
      var stock = /stoc epuizat|indisponibil|nu este [îi]n stoc|out of stock/i.test(text) ? false : null;
      var sm = /\b([a-z0-9][a-z0-9-]{1,40}\.(?:ro|com|eu|net|shop|store|online))\b/i.exec(text);
      items.push({ title: tl.title, url: tl.url, price: p.price, old: p.old, img: imgOf(groups[j].card), stock: stock,
                   from: /\bde la\b/i.test(text), seller: sm ? sm[1].toLowerCase() : null });
      if (items.length >= 40) break;
    }
    return { state: items.length ? 'ok' : (ch || 'empty'), items: items, title: document.title, url: location.href };
  }

  /* ---------- pagina unui singur produs ---------- */

  function ldProduct() {
    var scripts = document.querySelectorAll('script[type="application/ld+json"]');
    var found = null;
    function walk(n, d) {
      if (!n || d > 8 || found) return;
      if (Array.isArray(n)) { n.forEach(function (x) { walk(x, d + 1); }); return; }
      if (typeof n !== 'object') return;
      var t = n['@type'];
      var isP = t === 'Product' || t === 'ProductGroup' || (Array.isArray(t) && t.indexOf('Product') >= 0);
      if (isP && n.offers) {
        var best = -1, cur = null, stock = null;
        (function offers(o, dd) {
          if (!o || dd > 4) return;
          if (Array.isArray(o)) { o.forEach(function (x) { offers(x, dd + 1); }); return; }
          var v = parseFloat(o.price || o.lowPrice || (o.priceSpecification && o.priceSpecification.price));
          if (v > 0 && (best < 0 || v < best)) {
            best = v; cur = o.priceCurrency || cur;
            if (o.availability) stock = /InStock|LimitedAvailability/.test(o.availability);
          }
          if (o.offers) offers(o.offers, dd + 1);
        })(n.offers, 0);
        if (best > 0) {
          var img = n.image;
          if (Array.isArray(img)) img = img[0];
          if (img && typeof img === 'object') img = img.url;
          found = { price: best, currency: cur || 'RON', title: n.name, img: img, stock: stock, method: 'date structurate' };
          return;
        }
      }
      ['@graph', 'mainEntity', 'hasVariant'].forEach(function (k) { if (n[k]) walk(n[k], d + 1); });
    }
    for (var i = 0; i < scripts.length && !found; i++) {
      try { walk(JSON.parse(scripts[i].textContent), 0); } catch (e) {}
    }
    return found;
  }

  function meta(name) {
    var m = document.querySelector('meta[property="' + name + '"],meta[name="' + name + '"],[itemprop="' + name + '"]');
    if (!m) return null;
    return m.getAttribute('content') || m.textContent;
  }

  function domMainPrice() {
    var main = document.querySelector('main,[role=main],#main,#content,.product-page,.product-main') || document.body;
    var cands = priceCandidates(main).filter(function (c) {
      return !NOISE_ZONE.test(classChain(c.el, document.body, 14).replace(/product-?(page|main|info|details?)/gi, ''));
    });
    if (!cands.length) return null;
    var vis = cands.filter(function (c) {
      var r = c.el.getBoundingClientRect();
      return r.width > 0 && r.top + window.scrollY < 1800;
    });
    var p = pickPrice(vis.length ? vis : cands, document.body);
    return p ? { price: p.price, old: p.old, method: 'pagina' } : null;
  }

  function product() {
    var r = ldProduct();
    if (!r) {
      var v = meta('product:price:amount') || meta('og:price:amount') || meta('price');
      var n = v ? parseFloat(String(v).replace(',', '.')) : -1;
      if (n > 0) r = { price: n, currency: meta('product:price:currency') || meta('priceCurrency') || 'RON', method: 'etichete meta' };
    }
    var dom = domMainPrice();
    if (!r && dom) r = dom;
    r = r || { price: -1 };
    if (dom && dom.old > r.price) r.old = dom.old;
    var h1 = document.querySelector('h1');
    r.title = r.title || meta('og:title') || (h1 && h1.textContent.replace(/\s+/g, ' ').trim()) || document.title;
    r.img = r.img || meta('og:image');
    if (r.img) r.img = absUrl(r.img);
    if (r.currency && /^(lei|ron)$/i.test(r.currency)) r.currency = 'RON';
    r.state = r.price > 0 ? 'ok' : (challengeState() || 'empty');
    r.url = location.href;
    return r;
  }

  /** Text pentru verificarea de siguranță: textul vizibil + linkurile (ANPC, SOL). */
  function safetyText() {
    var t = (document.body && document.body.innerText) || '';
    if (t.length > 300000) t = t.slice(0, 150000) + ' ' + t.slice(-150000);
    var links = [];
    var as = document.querySelectorAll('a[href*="anpc"],a[href*="europa.eu"],a[href*="trusted"],img[src*="anpc"],img[alt*="ANPC"]');
    for (var i = 0; i < as.length && i < 20; i++) links.push(as[i].getAttribute('href') || as[i].getAttribute('src') || 'ANPC');
    return t + '\n' + links.join('\n');
  }

  /** Găsește adresa de căutare a unui magazin necunoscut, din caseta lui de căutare. */
  function searchForm() {
    var MARK = 'PAQUERYPA';
    var sel = 'input[type=search],input[name=q],input[name=s],input[name=search],input[name=query],input[name=keyword],' +
      'input[name=keywords],input[name=term],input[name=text],input[name=searchword],input[name=search_query],' +
      'input[name="sn.q"],input[name=k],input[name=cauta],input[name=searchTerm],input[name=filter_name],input[name=phrase]';
    var inputs = document.querySelectorAll(sel);
    for (var i = 0; i < inputs.length; i++) {
      var inp = inputs[i], f = inp.form;
      if (!inp.name || !f) continue;
      if ((f.getAttribute('method') || 'get').toLowerCase() !== 'get') continue;
      try {
        var u = new URL(f.getAttribute('action') || location.pathname, location.href);
        if (u.hostname.replace(/^www\./, '') !== location.hostname.replace(/^www\./, '')) continue;
        var hidden = f.querySelectorAll('input[type=hidden][name]');
        for (var h = 0; h < hidden.length; h++) u.searchParams.set(hidden[h].name, hidden[h].value);
        u.searchParams.set(inp.name, MARK);
        return { state: 'ok', price: 1, template: u.href.replace(MARK, '{q}'), how: 'form' };
      } catch (e) {}
    }
    // Fără formular: platforma magazinului are o adresă de căutare standard.
    var html = document.documentElement.innerHTML.slice(0, 400000);
    var base = location.origin;
    var t = null, how = null;
    if (window.Shopify) { t = '/search?type=product&q={q}'; how = 'shopify'; }
    else if (/Magento|mage\/cookies|catalogsearch/i.test(html)) { t = '/catalogsearch/result/?q={q}'; how = 'magento'; }
    else if (window.prestashop || /prestashop/i.test(html)) { t = '/index.php?controller=search&s={q}'; how = 'prestashop'; }
    else if (/woocommerce|wp-content/i.test(html)) { t = '/?s={q}&post_type=product'; how = 'woocommerce'; }
    else if (/route=product\/search|catalog\/view\/theme/i.test(html)) { t = '/index.php?route=product/search&search={q}'; how = 'opencart'; }
    else if (/gomag/i.test(html)) { t = '/search?q={q}'; how = 'gomag'; }
    else if (/merchantpro/i.test(html)) { t = '/search?q={q}'; how = 'merchantpro'; }
    if (t) return { state: 'ok', price: 1, template: base + t, how: how };
    if (!document.body) return { state: 'loading', price: -1 };
    return { state: 'empty', price: -1, template: base + '/search?q={q}', how: 'guess' };
  }

  window.__pa = { search: search, product: product, safetyText: safetyText, parsePrice: parsePrice, searchForm: searchForm };
})();
