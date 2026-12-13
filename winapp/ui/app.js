/* رونق الأنمي · shared UI logic (Android WebView shell + Windows Electron) */
(function () {
  'use strict';

  var PRESET_SOURCES = [
    { id: 'preset-mknov', name: 'مملكة الدونغهوا', url: 'https://d.mknov.com/', note: 'دونغهوا مترجمة · مجاني' },
    { id: 'preset-emixap', name: 'Emixap', url: 'https://emixap.com/', note: 'دونغهوا وأنمي صيني بترجمة · مجاني' }
  ];

  /* المصادر الرسمية اللي بتحتاج اشتراك اتشالت من الافتراضي (طلب حمدي، ديسمبر 2026).
     لو حب يضيف أي موقع تاني، بيضيفه بنفسه من «ضيف مصدر». */
  /* مواقع اتشالت بعد ما اتأكد إنها مش بتشتغل بشكل موثوق */
  var REMOVED_PRESETS = ['https://www.donghuarabic.com/'];

  var OLD_OFFICIAL = [
    'https://www.crunchyroll.com/', 'https://shahid.mbc.net/', 'https://www.netflix.com/browse/genre/7424',
    'https://www.primevideo.com/', 'https://www.disneyplus.com/', 'https://www.bilibili.tv/',
    'https://www.iq.com/', 'https://wetv.vip/', 'https://www.youku.tv/', 'https://www.viki.com/',
    'https://animationdigitalnetwork.com/', 'https://www.youtube.com/@MuseAsia', 'https://www.youtube.com/@AniOneAsia'
  ];

  var DEFAULT_SOURCES = [];

  var el = function (id) { return document.getElementById(id); };
  var lib = { version: 1, series: [], settings: { subScale: 1, subBg: true, autoNext: true }, lastWatched: null };
  var tab = 'library';
  var route = { name: 'library', id: null };
  var query = '';
  var coverCache = {};
  var info = { version: '1.0', platform: '', name: 'رونق الأنمي' };

  /* ---------- bridge ---------- */
  function B() { return window.App || window.MockBridge || null; }
  function call(name) {
    var b = B(); if (!b || typeof b[name] !== 'function') return null;
    var args = Array.prototype.slice.call(arguments, 1);
    try { return b[name].apply(b, args); } catch (e) { console.warn('bridge', name, e); return null; }
  }
  function has(name) { var b = B(); return !!(b && typeof b[name] === 'function'); }

  function norm(raw) {
    var d = raw;
    if (typeof raw === 'string') { try { d = JSON.parse(raw); } catch (e) { d = null; } }
    if (!d || typeof d !== 'object') d = {};
    lib.version = d.version || 1;
    lib.series = Array.isArray(d.series) ? d.series : [];
    lib.settings = Object.assign({ subScale: 1, subBg: true, autoNext: true, subColor: '#ffffff' }, d.settings || {});
    lib.lastWatched = d.lastWatched || null;
    var hadSources = Array.isArray(d.sources);
    lib.sources = hadSources ? d.sources : DEFAULT_SOURCES.map(function (x, i) {
      return { id: 'src' + i, name: x.name, url: x.url, note: x.note || '', addedAt: Date.now() - (1000 - i) };
    });
    lib.removedPresets = Array.isArray(d.removedPresets) ? d.removedPresets : [];
    lib.favorites = Array.isArray(d.favorites) ? d.favorites : [];
    lib.ideas = Array.isArray(d.ideas) ? d.ideas : [];
    var added = false;
    if (!lib.settings.removedClean) {
      var b2 = lib.sources.length;
      lib.sources = lib.sources.filter(function (x) {
        var u = String(x.url || '').replace(/\/+$/, '');
        return REMOVED_PRESETS.indexOf(u) < 0;
      });
      lib.settings.removedClean = true;
      saveSettings();
      if (lib.sources.length !== b2) added = true;
    }
    if (!lib.settings.officialCleaned) {
      var before = lib.sources.length;
      lib.sources = lib.sources.filter(function (x) {
        var u = String(x.url || '').replace(/\/+$/, '');
        return OLD_OFFICIAL.indexOf(u) < 0;
      });
      lib.settings.officialCleaned = true;
      saveSettings();
      if (lib.sources.length !== before) added = true;
    }
    PRESET_SOURCES.forEach(function (p) {
      if (lib.removedPresets.indexOf(p.id) >= 0) return;
      var exists = lib.sources.some(function (x) {
        return x.id === p.id || String(x.url || '').replace(/\/+$/, '') === p.url.replace(/\/+$/, '');
      });
      if (!exists) {
        lib.sources.push({ id: p.id, name: p.name, url: p.url, note: p.note, addedAt: Date.now() });
        added = true;
      }
    });
    lib.sources.sort(function (a, b) {
      var pa = String(a.id).indexOf('preset-') === 0 ? 0 : 1;
      var pb = String(b.id).indexOf('preset-') === 0 ? 0 : 1;
      return pa - pb;
    });
    if (!hadSources || added) persistSources();
  }
  function reload() { norm(call('getLibrary')); render(); }

  window.onLibraryChanged = function (json) { norm(json); render(); toast('تم تحديث المكتبة'); };
  window.onScanProgress = function (msg) { var t = el('scanTxt'); if (t) t.textContent = msg; };

  /* ---------- helpers ---------- */
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]; }); }
  function fmtDur(ms) {
    if (!ms || ms < 0) return '';
    var t = Math.round(ms / 1000), h = Math.floor(t / 3600), m = Math.floor((t % 3600) / 60), s = t % 60;
    var p = function (n) { return (n < 10 ? '0' : '') + n; };
    return h ? h + ':' + p(m) + ':' + p(s) : m + ':' + p(s);
  }
  function fmtSize(b) { if (!b) return ''; var u = ['بايت', 'ك.ب', 'م.ب', 'ج.ب'], i = 0; while (b >= 1024 && i < 3) { b /= 1024; i++; } return (b >= 10 ? Math.round(b) : b.toFixed(1)) + ' ' + u[i]; }
  function epCount(s) { return (s.seasons || []).reduce(function (a, x) { return a + (x.episodes || []).length; }, 0); }
  function allEpisodes(s) { var out = []; (s.seasons || []).forEach(function (se) { (se.episodes || []).forEach(function (e) { out.push(e); }); }); return out; }
  function findEpisode(id) {
    for (var i = 0; i < lib.series.length; i++) {
      var eps = allEpisodes(lib.series[i]);
      for (var j = 0; j < eps.length; j++) if (eps[j].id === id) return { series: lib.series[i], ep: eps[j] };
    }
    return null;
  }
  function seriesById(id) { for (var i = 0; i < lib.series.length; i++) if (lib.series[i].id === id) return lib.series[i]; return null; }
  function pct(e) { return e && e.durMs ? Math.min(100, Math.max(0, (e.posMs || 0) / e.durMs * 100)) : 0; }

  function coverUrl(s) {
    if (coverCache[s.id] !== undefined) return coverCache[s.id];
    coverCache[s.id] = '';
    if (s.coverPath || s.cover) {
      var d = call('getCover', s.id);
      if (typeof d === 'string' && d) coverCache[s.id] = d;
    }
    return coverCache[s.id];
  }
  function applyCovers(root) {
    var imgs = (root || document).querySelectorAll('img[data-cover]');
    for (var i = 0; i < imgs.length; i++) {
      var id = imgs[i].getAttribute('data-cover');
      var s = seriesById(id); if (!s) continue;
      var u = coverUrl(s);
      if (u) { imgs[i].src = u; imgs[i].style.display = 'block'; var ph = imgs[i].parentNode.querySelector('.ph'); if (ph) ph.style.display = 'none'; }
    }
  }

  function toast(msg) {
    var t = el('toast'); t.textContent = msg; t.classList.add('on');
    clearTimeout(t._h); t._h = setTimeout(function () { t.classList.remove('on'); }, 2400);
  }
  function dialog(html) { el('dlg').innerHTML = html; el('scrim').classList.add('on'); }
  function closeDialog() { el('scrim').classList.remove('on'); }

  /* ---------- nav / render ---------- */
  function setTab(t) {
    tab = t; route = { name: t === 'library' ? 'library' : t, id: null };
    var btns = document.querySelectorAll('#nav button');
    for (var i = 0; i < btns.length; i++) btns[i].classList.toggle('on', btns[i].getAttribute('data-tab') === t);
    el('searchWrap').style.display = (t === 'library') ? '' : 'none';
    window.scrollTo(0, 0);
    render();
  }

  function render() {
    var v = el('view');
    if (route.name === 'series') v.innerHTML = viewSeries(seriesById(route.id));
    else if (tab === 'sites') v.innerHTML = viewSources();
    else if (tab === 'settings') v.innerHTML = viewSettings();
    else v.innerHTML = viewLibrary();
    applyCovers(v);
    bind(v);
  }

  function viewLibrary() {
    var list = lib.series.slice().sort(function (a, b) { return (b.addedAt || 0) - (a.addedAt || 0); });
    if (query.trim()) {
      var q = query.trim().toLowerCase();
      list = list.filter(function (s) { return (s.title || '').toLowerCase().indexOf(q) >= 0; });
    }
    var h = '';
    if (lib.lastWatched) {
      var f = findEpisode(lib.lastWatched.episodeId);
      if (f) {
        h += '<div class="continue" data-open="' + esc(f.series.id) + '">' +
          '<div class="thumb">' + coverImg(f.series, '') + '<div class="play-badge">▶</div></div>' +
          '<div class="info"><div class="k">كمّل من حيث ما وقفت</div>' +
          '<div class="t">' + esc(f.series.title) + ' · ' + esc(f.ep.title) + '</div>' +
          '<div class="bar"><i style="width:' + pct(f.ep).toFixed(1) + '%"></i></div></div>' +
          '<div class="go">تشغيل</div></div>';
      }
    }
    if (!lib.series.length) {
      h += '<div class="empty"><div class="ring">◍</div><h3>مكتبتك فاضية</h3>' +
        '<p>ضيف مجلد مسلسل من جهازك، والبرنامج يرتّب المواسم والحلقات لوحده ويلاقي ملفات الترجمة العربية اللي جنب كل حلقة.</p>' +
        '<button class="btn gold" data-act="add">＋ إضافة مسلسل</button></div>' +
        '<div class="note"><span class="ic">ⓘ</span><span>البرنامج يشغّل ملفاتك اللي عندك على الجهاز ويفتح مواقع المشاهدة الرسمية بس · مفيش أي تحميل أو توزيع لمحتوى.</span></div>';
      return h;
    }
    if (!query.trim() && (lib.favorites || []).length) {
      h += '<div class="sect"><h2>المفضلة</h2><div class="line"></div><span class="count">' + lib.favorites.length + '</span></div><div class="favrow">';
      lib.favorites.forEach(function (f) {
        var isSeries = f.kind === 'series';
        var s2 = isSeries ? seriesById(f.ref) : null;
        var title = f.title || (s2 ? s2.title : '') || 'مفضلة';
        var sub = isSeries ? 'مسلسل في مكتبتك' : (f.note || String(f.ref || '').replace(/^https?:\/\//, '').split('/')[0]);
        var tile = '';
        if (s2) tile = '<div class="favcover">' + coverImg(s2, esc((title || '؟').charAt(0))) + '</div>';
        else tile = '<div class="favcover link"><span>' + esc((title || '؟').trim().charAt(0)) + '</span></div>';
        h += '<div class="fav" data-fav="' + esc(f.id) + '">' + tile +
          '<div class="ft">' + esc(title) + '</div><div class="fs">' + esc(sub) + '</div>' +
          '<button class="favx" data-act="delfav" data-id="' + esc(f.id) + '" title="شيل من المفضلة">✕</button></div>';
      });
      h += '</div>';
    }
    h += '<div class="sect"><h2>' + (query.trim() ? 'نتيجة البحث' : 'مكتبتك') + '</h2><div class="line"></div><span class="count">' + list.length + ' مسلسل</span></div>';
    if (!list.length) h += '<div class="empty"><div class="ring">⌕</div><h3>مفيش نتيجة</h3><p>جرّب اسم تاني.</p></div>';
    h += '<div class="grid">';
    list.forEach(function (s) {
      var eps = epCount(s);
      h += '<div class="card" data-open="' + esc(s.id) + '">' +
        '<div class="cover">' + coverImg(s, esc((s.title || '؟').charAt(0))) +
        '<span class="badge">' + (s.seasons || []).length + ' موسم</span>' +
        '<div class="meta"><div class="t">' + esc(s.title) + '</div><div class="s">' + eps + ' حلقة</div></div></div></div>';
    });
    h += '</div>';
    h += '<div class="footnote">رونق الأنمي · يشغّل ملفاتك المحلية ويفتح المصادر الرسمية فقط</div>';
    return h;
  }

  function coverImg(s, ph) {
    var u = coverUrl(s);
    var img = '<img data-cover="' + esc(s.id) + '" alt="" style="display:' + (u ? 'block' : 'none') + '"' + (u ? ' src="' + u + '"' : '') + '>';
    return img + (ph !== '' ? '<div class="ph" style="display:' + (u ? 'none' : 'grid') + '">' + esc(ph) + '</div>' : '');
  }

  function viewSeries(s) {
    if (!s) return '<div class="empty"><div class="ring">؟</div><h3>المسلسل مش موجود</h3></div>';
    var eps = allEpisodes(s);
    var next = null;
    for (var i = 0; i < eps.length; i++) { if (!eps[i].durMs || pct(eps[i]) < 96) { next = eps[i]; break; } }
    next = next || eps[0];
    var h = '<button class="btn ghost sm" data-act="back">→ رجوع للمكتبة</button>';
    h += '<div class="hero"><div class="back">' + coverImg(s, '') + '</div><div class="in">' +
      '<div class="poster">' + coverImg(s, esc((s.title || '؟').charAt(0))) + '</div>' +
      '<div style="flex:1;min-width:0"><h2>' + esc(s.title) + '</h2>' +
      '<div class="chips"><span class="chip">' + (s.seasons || []).length + ' موسم</span><span class="chip">' + eps.length + ' حلقة</span>' +
      (s.size ? '<span class="chip plain">' + fmtSize(s.size) + '</span>' : '') + '</div>' +
      '<div class="desc">' + esc(s.desc || 'مفيش وصف. ضيفه من زرار تعديل الاسم والوصف.') + '</div>' +
      '<div class="acts" style="margin-top:14px">' +
      (next ? '<button class="btn gold" data-act="play" data-id="' + esc(next.id) + '">▶ ' + (pct(next) > 0 ? 'كمّل التشغيل' : 'تشغيل') + '</button>' : '') +
      '<button class="btn ' + (isFav('series', s.id) ? 'gold' : 'ghost') + ' sm" data-act="fav" data-id="' + esc(s.id) + '">' + (isFav('series', s.id) ? '★ في المفضلة' : '☆ أضف للمفضلة') + '</button>' +
      '<button class="btn ghost sm" data-act="rename" data-id="' + esc(s.id) + '">تعديل الاسم والوصف</button>' +
      '<button class="btn ghost sm" data-act="cover" data-id="' + esc(s.id) + '">تغيير الغلاف</button>' +
      '<button class="btn danger sm" data-act="del" data-id="' + esc(s.id) + '">حذف من المكتبة</button>' +
      '</div></div></div></div>';
    (s.seasons || []).forEach(function (se, si) {
      var open = si === 0 || s.seasons.length === 1;
      h += '<div class="season' + (open ? ' open' : '') + '" data-season="' + si + '">' +
        '<div class="head"><span class="n">' + esc(se.title || ('الموسم ' + (si + 1))) + '</span>' +
        '<span class="c">' + (se.episodes || []).length + ' حلقة</span><span class="arrow">⌄</span></div><div class="body"' + (open ? '' : ' style="display:none"') + '>';
      (se.episodes || []).forEach(function (e, ei) {
        var p = pct(e);
        h += '<div class="ep" data-act="play" data-id="' + esc(e.id) + '">' +
          '<div class="num">' + (ei + 1) + '</div>' +
          '<div class="info"><div class="t">' + esc(e.title || ('الحلقة ' + (ei + 1))) + '</div>' +
          '<div class="sub"><span>' + (e.durMs ? fmtDur(e.durMs) : '·') + '</span>' +
          (e.subUri ? '<span class="ok">● ' + esc(e.subLabel || 'مترجمة') + '</span>' : '<span class="no">● بدون ترجمة</span>') +
          (p > 1 ? '<span>' + Math.round(p) + '٪</span>' : '') + '</div></div>' +
          (p > 1 ? '<div class="prog"><i style="width:' + p.toFixed(0) + '%"></i></div>' : '') +
          '<div class="pl">▶</div></div>';
      });
      h += '</div></div>';
    });
    return h;
  }

  function viewSources() {
    var list = lib.sources || [];
    var h = '<div class="sect"><h2>إدارة المصادر</h2><div class="line"></div><span class="count">' + list.length + ' مصدر</span></div>' +
      '<div class="urlbar"><input id="urlIn" type="text" placeholder="اكتب رابط أو اسم موقع والمتصفح يفتحه جواه" autocomplete="off"><button class="btn gold sm" data-act="openurl">افتح</button></div>' +
      '<div class="sites">' +
      '<div class="site add" data-act="addsrc"><div class="logo" style="background:linear-gradient(150deg,#2a2f3d,#171a24);color:#f6e3a8;border:1px dashed rgba(216,180,90,.5)">＋</div>' +
      '<div style="flex:1;min-width:0"><div class="n">ضيف مصدر</div><div class="d">الموقع اللي بتتفرج منه</div></div></div>';
    list.forEach(function (src) {
      var letter = (src.name || '?').trim().charAt(0);
      var host = '';
      try { host = src.url.replace(/^https?:\/\//, '').split('/')[0]; } catch (e) {}
      h += '<div class="site" data-src="' + esc(src.id) + '">' +
        '<div class="logo">' + esc(letter) + '</div>' +
        '<div style="flex:1;min-width:0"><div class="n">' + esc(src.name) + '</div><div class="d">' + esc(src.note || host) + '</div></div>' +
        '<button class="srcx" data-act="delsrc" data-id="' + esc(src.id) + '" title="حذف">✕</button></div>';
    });
    h += '</div>';
    h += '<div class="note"><span class="ic">★</span><span>مواقع الدونغهوا العربي المجانية جاهزة فوق (مملكة الدونغهوا، Emixap). ضغطة واحدة بتفتحها جوه البرنامج.</span></div>';
    h += '<div class="note"><span class="ic">ⓘ</span><span>المصادر دي مواقع بتضيفها انت مرة واحدة، والبرنامج يفتحها جواه في المتصفح. لو الصفحة فيها فيديو مباشر تقدر تشغّله في المشغّل بالترجمة. البرنامج مبيحمّلش ولا بيوزّع أي محتوى.</span></div>';
    return h;
  }

  function viewSettings() {
    var eps = 0; lib.series.forEach(function (s) { eps += epCount(s); });
    var sc = Math.round(lib.settings.subScale * 100);
    var h = '<div class="sect"><h2>الإعدادات</h2><div class="line"></div></div>' +
      '<div class="panelbox">' +
      '<div class="row"><div class="lab"><div class="n">حجم الترجمة</div><div class="d">يظهر في المشغّل</div></div>' +
      '<div class="stepper"><button data-act="sub-" >−</button><span class="v">' + sc + '٪</span><button data-act="sub+">＋</button></div></div>' +
      '<div class="row"><div class="lab"><div class="n">خلفية الترجمة</div><div class="d">صندوق داكن ورا الكلام لسهولة القراءة</div></div>' +
      '<div class="switch ' + (lib.settings.subBg ? 'on' : '') + '" data-act="bg"><i></i></div></div>' +
      '<div class="row"><div class="lab"><div class="n">لون الترجمة</div><div class="d">يتغيّر من هنا أو من زرار ◐ في المشغّل</div></div>' +
      '<div class="colors">' + SUBCOLORS.map(function (c) {
        return '<button class="sw' + (lib.settings.subColor === c.v ? ' on' : '') + '" data-act="color" data-c="' + c.v + '" style="background:' + c.v + '" title="' + c.n + '"></button>';
      }).join('') + '</div></div>' +
      '<div class="row"><div class="lab"><div class="n">الحلقة التالية تلقائيًا</div><div class="d">يشغّل اللي بعدها أول ما الحلقة تخلص</div></div>' +
      '<div class="switch ' + (lib.settings.autoNext ? 'on' : '') + '" data-act="next"><i></i></div></div>' +
      '</div>' +
      '<div class="panelbox">' +
      '<div class="row"><div class="lab"><div class="n">المكتبة</div><div class="d">' + lib.series.length + ' مسلسل · ' + eps + ' حلقة</div></div>' +
      '<button class="btn ghost sm" data-act="add">＋ إضافة</button></div>' +
      '<div class="row"><div class="lab"><div class="n">اقترح فكرة</div><div class="d">' +
        ((lib.ideas || []).length ? ('في ' + lib.ideas.length + ' اقتراح مستني الإرسال') : 'ابعت اقتراحك لصاحب التطبيق') +
        '</div></div><button class="btn gold sm" data-act="idea">اقترح</button></div>' +
      '<div class="row"><div class="lab"><div class="n">المفضلة</div><div class="d">' + (lib.favorites || []).length + ' عنصر محفوظ</div></div>' +
      '<button class="btn ghost sm" data-act="back">عرض</button></div>' +
      '<div class="row"><div class="lab"><div class="n">المصادر</div><div class="d">' + (lib.sources || []).length + ' مصدر مضافة</div></div>' +
      '<button class="btn ghost sm" data-act="gotosrc">إدارة</button></div>' +
      '<div class="row"><div class="lab"><div class="n">سجل المشاهدة</div><div class="d">يمسح «كمّل من حيث ما وقفت» وكل مواضع التوقف</div></div>' +
      '<button class="btn danger sm" data-act="clear">مسح</button></div>' +
      '</div>' +
      '<div class="panelbox"><div class="row"><div class="lab"><div class="n">' + esc(info.name) + '</div>' +
      '<div class="d">الإصدار ' + esc(info.version) + (info.platform ? ' · ' + esc(info.platform) : '') + '</div></div></div>' +
      '<div class="row"><div class="lab"><div class="d" style="font-size:12px;line-height:1.9">' +
      'البرنامج مشغّل ملفات: بيفتح فيديوهاتك وملفات الترجمة (SRT و ASS) اللي عندك على الجهاز، ويفتح مواقع المشاهدة الرسمية المرخّصة جواه. ' +
      'مفيش أي تحميل أو توزيع لمحتوى محمي بحقوق نشر.</div></div></div></div>' +
      '<div class="footnote">صُنع لـ حمدي خالد · رونق الأنمي</div>';
    return h;
  }

  /* ---------- events ---------- */
  function bind(root) {
    var open = root.querySelectorAll('[data-open]');
    for (var i = 0; i < open.length; i++) {
      open[i].onclick = function () {
        var id = this.getAttribute('data-open');
        if (this.classList.contains('continue')) {
          var f = findEpisode(lib.lastWatched.episodeId); if (f) return play(f.ep.id);
        }
        route = { name: 'series', id: id }; window.scrollTo(0, 0); render();
      };
    }
    var seasons = root.querySelectorAll('.season>.head');
    for (var k = 0; k < seasons.length; k++) {
      seasons[k].onclick = function () {
        var box = this.parentNode, body = box.querySelector('.body');
        box.classList.toggle('open');
        body.style.display = box.classList.contains('open') ? '' : 'none';
      };
    }
    var acts = root.querySelectorAll('[data-act]');
    for (var j = 0; j < acts.length; j++) {
      acts[j].onclick = function (ev) {
        ev.stopPropagation();
        var a = this.getAttribute('data-act'), id = this.getAttribute('data-id');
        if (a === 'add') return addSeries();
        if (a === 'back') { route = { name: 'library', id: null }; render(); return; }
        if (a === 'play') return play(id);
        if (a === 'del') return delSeries(id);
        if (a === 'rename') return renameSeries(id);
        if (a === 'cover') return changeCover(id);
        if (a === 'sub+') return setSubScale(lib.settings.subScale + 0.1);
        if (a === 'sub-') return setSubScale(lib.settings.subScale - 0.1);
        if (a === 'bg') { lib.settings.subBg = !lib.settings.subBg; saveSettings(); render(); return; }
        if (a === 'next') { lib.settings.autoNext = !lib.settings.autoNext; saveSettings(); render(); return; }
        if (a === 'color') { lib.settings.subColor = this.getAttribute('data-c'); saveSettings(); render(); return; }
        if (a === 'openurl') { return openUrl(); }
        if (a === 'addsrc') { return sourceDialog(null); }
        if (a === 'delsrc') { return delSource(id); }
        if (a === 'gotosrc') { return setTab('sites'); }
        if (a === 'idea') { return ideaDialog(); }
        if (a === 'fav') {
          var sr = seriesById(id);
          return toggleFav('series', id, sr ? sr.title : '', '');
        }
        if (a === 'delfav') {
          var fid = this.getAttribute('data-id');
          lib.favorites = (lib.favorites || []).filter(function (y) { return y.id !== fid; });
          persistFavorites(); render(); toast('اتشال من المفضلة');
          return;
        }
        if (a === 'clear') return clearProgress();
      };
    }
    var favs = root.querySelectorAll('[data-fav]');
    for (var fi = 0; fi < favs.length; fi++) {
      favs[fi].onclick = function (ev) {
        if (ev.target && ev.target.getAttribute && ev.target.getAttribute('data-act')) return;
        openFav(this.getAttribute('data-fav'));
      };
    }
    var srcs = root.querySelectorAll('[data-src]');
    for (var m = 0; m < srcs.length; m++) {
      srcs[m].onclick = function (ev) {
        if (ev.target && ev.target.getAttribute && ev.target.getAttribute('data-act')) return;
        var id = this.getAttribute('data-src');
        var src = (lib.sources || []).filter(function (x) { return x.id === id; })[0];
        if (!src) return;
        if (has('openSite')) call('openSite', src.url, src.name);
        else window.open(src.url, '_blank');
      };
    }
  }

  var SUBCOLORS = [
    { v: '#ffffff', n: 'أبيض' }, { v: '#ffe066', n: 'أصفر' },
    { v: '#a8f0c6', n: 'أخضر فاتح' }, { v: '#9ad8ff', n: 'أزرق فاتح' }
  ];
  function openUrl() {
    var i = el('urlIn'); if (!i) return;
    var u = i.value.trim();
    if (!u) { toast('اكتب رابط الأول'); return; }
    if (u.indexOf('://') < 0) u = u.indexOf('.') >= 0 && u.indexOf(' ') < 0 ? 'https://' + u : u;
    if (has('openBrowser')) call('openBrowser', u);
    else if (has('openSite')) call('openSite', u, 'متصفح');
    else window.open(u, '_blank');
  }
  function saveSettings() { call('saveSettings', JSON.stringify(lib.settings)); }
  var SUGGEST_URL = 'https://seemoova-source.github.io/rawnaq-anime/suggest.html';
  function ideaDialog() {
    var pending = (lib.ideas || []).length;
    dialog('<h3>اقترح فكرة</h3>' +
      '<p style="color:var(--muted);font-size:12.5px;margin:0 0 6px">فكرتك بتوصل لصاحب التطبيق مع اسم التطبيق.</p>' +
      (pending ? '<p style="color:var(--gold2);font-size:12px;margin:0 0 8px">عندك ' + pending + ' اقتراح مستني الإرسال. لو النت رجع، اضغط «إرسال المعلّق».</p>' : '') +
      '<input id="iN" placeholder="اسمك (اختياري)">' +
      '<textarea id="iT" placeholder="اكتب فكرتك..." style="margin-top:8px;min-height:110px;width:100%;padding:11px 13px;border-radius:12px;background:rgba(0,0,0,.35);border:1px solid var(--line-2);color:var(--text);font-family:inherit;font-size:14px;resize:vertical"></textarea>' +
      '<div class="foot"><button class="btn gold sm" data-x="ideasend">إرسال</button>' +
      (pending ? '<button class="btn ghost sm" data-x="ideapending">إرسال المعلّق (' + pending + ')</button>' : '') +
      '<button class="btn ghost sm" data-x="close">إلغاء</button></div>');
  }

  function ideaSendNow(name, text) {
    var url = SUGGEST_URL + '?app=' + encodeURIComponent('رونق الأنمي') +
      '&name=' + encodeURIComponent(name || '') + '&idea=' + encodeURIComponent(text) + '&auto=1';
    if (has('openSite')) call('openSite', url, 'اقترح فكرة');
    else window.open(url, '_blank');
  }

  function ideaSubmit() {
    var name = (el('iN').value || '').trim();
    var text = (el('iT').value || '').trim();
    if (text.length < 3) { toast('اكتب الفكرة الأول'); return; }
    if (has('queueIdea')) call('queueIdea', name, text);
    closeDialog();
    var online = (typeof navigator.onLine === 'undefined') ? true : navigator.onLine;
    if (online) {
      ideaSendNow(name, text);
      toast('هتفتح صفحة الإرسال، دوس إرسال وهتوصل');
    } else {
      toast('اتحفظت. هتتبعت لما النت يرجع');
      render();
    }
  }

  function ideaSendPending() {
    var list = lib.ideas || [];
    if (!list.length) return;
    closeDialog();
    ideaSendNow(list[0].name || '', list[0].text || '');
    toast('بتبعت الاقتراحات المعلّقة');
  }

  function persistFavorites() { if (has('setFavorites')) call('setFavorites', JSON.stringify(lib.favorites || [])); }
  function isFav(kind, ref) {
    return (lib.favorites || []).some(function (f) { return f.kind === kind && f.ref === ref; });
  }
  function toggleFav(kind, ref, title, note) {
    lib.favorites = lib.favorites || [];
    var i = -1;
    for (var k = 0; k < lib.favorites.length; k++) {
      if (lib.favorites[k].kind === kind && lib.favorites[k].ref === ref) { i = k; break; }
    }
    if (i >= 0) { lib.favorites.splice(i, 1); toast('اتشال من المفضلة'); }
    else {
      lib.favorites.unshift({
        id: 'fav' + Date.now(), kind: kind, ref: ref, title: title || '',
        note: note || '', addedAt: Date.now()
      });
      toast('اتضاف للمفضلة ★');
    }
    persistFavorites(); render();
  }
  function openFav(id) {
    var f = (lib.favorites || []).filter(function (x) { return x.id === id; })[0];
    if (!f) return;
    if (f.kind === 'series') { route = { name: 'series', id: f.ref }; window.scrollTo(0, 0); render(); }
    else if (has('openSite')) call('openSite', f.ref, f.title || '');
    else window.open(f.ref, '_blank');
  }
  function persistSources() {
    if (has('setSources')) call('setSources', JSON.stringify(lib.sources || []));
    if (has('setRemovedPresets')) call('setRemovedPresets', JSON.stringify(lib.removedPresets || []));
  }
  function sourceDialog(id) {
    var src = null;
    if (id) { src = (lib.sources || []).filter(function (x) { return x.id === id; })[0]; }
    dialog('<h3>' + (src ? 'تعديل المصدر' : 'مصدر جديد') + '</h3>' +
      '<input id="sN" placeholder="اسم الموقع" value="' + esc(src ? src.name : '') + '">' +
      '<input id="sU" placeholder="الرابط (https://...)" value="' + esc(src ? src.url : '') + '" style="margin-top:8px;direction:ltr;text-align:left">' +
      '<input id="sD" placeholder="ملاحظة قصيرة (اختياري)" value="' + esc(src && src.note ? src.note : '') + '" style="margin-top:8px">' +
      '<div class="foot"><button class="btn gold sm" data-x="srcok" data-id="' + (src ? esc(src.id) : '') + '">حفظ</button>' +
      '<button class="btn ghost sm" data-x="close">إلغاء</button></div>');
  }
  function delSource(id) {
    var src = (lib.sources || []).filter(function (x) { return x.id === id; })[0];
    if (!src) return;
    dialog('<h3>حذف «' + esc(src.name) + '» من المصادر؟</h3><p style="color:var(--muted);font-size:13px">ده بيشيل الاختصار بس، مش بيمسح حاجة من الموقع.</p>' +
      '<div class="foot"><button class="btn danger sm" data-x="srcdel" data-id="' + esc(id) + '">احذف</button><button class="btn ghost sm" data-x="close">إلغاء</button></div>');
  }
  function setSubScale(v) {
    v = Math.max(0.6, Math.min(2, Math.round(v * 10) / 10));
    lib.settings.subScale = v; saveSettings(); render();
  }

  function addSeries() {
    if (has('pickFolder')) { call('pickFolder'); dialog('<h3>جاري فحص المجلد</h3><p style="color:var(--muted);font-size:13px"><span class="spin"></span> <span id="scanTxt">بندوّر على الفيديوهات وملفات الترجمة...</span></p><div class="foot"><button class="btn ghost sm" data-x="close">تم</button></div>'); }
    else toast('إضافة المجلدات متاحة في نسخة التطبيق');
  }
  function delSeries(id) {
    var s = seriesById(id); if (!s) return;
    dialog('<h3>حذف «' + esc(s.title) + '»؟</h3><p style="color:var(--muted);font-size:13px">هيتشال من المكتبة بس · الملفات على جهازك مش هتتمسح.</p>' +
      '<div class="foot"><button class="btn danger sm" data-x="delok" data-id="' + esc(id) + '">احذف</button><button class="btn ghost sm" data-x="close">إلغاء</button></div>');
  }
  function renameSeries(id) {
    var s = seriesById(id); if (!s) return;
    dialog('<h3>بيانات المسلسل</h3>' +
      '<input id="rT" placeholder="الاسم" value="' + esc(s.title) + '">' +
      '<textarea id="rD" placeholder="وصف قصير (اختياري)" style="margin-top:8px;min-height:76px;resize:vertical">' + esc(s.desc || '') + '</textarea>' +
      '<div class="foot"><button class="btn gold sm" data-x="renok" data-id="' + esc(id) + '">حفظ</button><button class="btn ghost sm" data-x="close">إلغاء</button></div>');
  }
  function changeCover(id) {
    if (has('pickCover')) { call('pickCover', id); closeDialog(); }
    else toast('تغيير الغلاف متاح في التطبيق');
  }
  function clearProgress() {
    call('clearProgress'); lib.lastWatched = null;
    lib.series.forEach(function (s) { allEpisodes(s).forEach(function (e) { e.posMs = 0; }); });
    toast('تم مسح سجل المشاهدة'); render();
  }

  /* ---------- dialogs wiring ---------- */
  el('scrim').addEventListener('click', function (ev) {
    if (ev.target === el('scrim')) return closeDialog();
    var x = ev.target.getAttribute && ev.target.getAttribute('data-x');
    if (!x) return;
    if (x === 'close') return closeDialog();
    if (x === 'delok') {
      var json = call('removeSeries', ev.target.getAttribute('data-id'));
      if (json) norm(json); closeDialog(); route = { name: 'library', id: null }; render(); toast('اتحذف من المكتبة');
      return;
    }
    if (x === 'ideasend') { ideaSubmit(); return; }
    if (x === 'ideapending') { ideaSendPending(); return; }
    if (x === 'srcdel') {
      var did = ev.target.getAttribute('data-id');
      lib.sources = (lib.sources || []).filter(function (y) { return y.id !== did; });
      if (String(did).indexOf('preset-') === 0) {
        lib.removedPresets = lib.removedPresets || [];
        if (lib.removedPresets.indexOf(did) < 0) lib.removedPresets.push(did);
        if (has('setRemovedPresets')) call('setRemovedPresets', JSON.stringify(lib.removedPresets));
      }
      persistSources(); closeDialog(); render(); toast('اتشال من المصادر');
      return;
    }
    if (x === 'srcok') {
      var sid = ev.target.getAttribute('data-id');
      var nm = (el('sN').value || '').trim();
      var url = (el('sU').value || '').trim();
      var note = (el('sD').value || '').trim();
      if (!nm) { toast('اكتب اسم الموقع'); return; }
      if (!url) { toast('اكتب الرابط'); return; }
      if (url.indexOf('://') < 0) url = 'https://' + url;
      if (sid) {
        (lib.sources || []).forEach(function (y) { if (y.id === sid) { y.name = nm; y.url = url; y.note = note; } });
      } else {
        lib.sources = lib.sources || [];
        lib.sources.unshift({ id: 'src' + Date.now(), name: nm, url: url, note: note, addedAt: Date.now() });
      }
      persistSources(); closeDialog(); render(); toast('اتحفظ');
      return;
    }
    if (x === 'renok') {
      var id = ev.target.getAttribute('data-id');
      var patch = JSON.stringify({ title: el('rT').value.trim() || 'بدون اسم', desc: el('rD').value.trim() });
      var j = call('updateSeries', id, patch);
      if (j) norm(j); closeDialog(); render(); toast('اتحفظ');
      return;
    }
  });

  el('q').addEventListener('input', function () {
    query = this.value; if (route.name !== 'library') { route = { name: 'library', id: null }; }
    if (tab !== 'library') setTab('library'); else render();
  });

  var navBtns = document.querySelectorAll('#nav button');
  for (var i = 0; i < navBtns.length; i++) navBtns[i].onclick = function () { setTab(this.getAttribute('data-tab')); };

  /* ---------- web player (Windows) ---------- */
  var P = { ep: null, cues: [], idx: 0, hideT: null, video: el('vid') };
  function mediaUrl(uri) { var u = call('mediaUrl', uri); return u || uri; }
  var hlsInst = null;
  function isHls(u) { return /\.m3u8(\?|$)/i.test(String(u || '')); }
  function setVideoSource(url) {
    if (hlsInst) { try { hlsInst.destroy(); } catch (e) {} hlsInst = null; }
    var v = P.video;
    var nativeHls = !!v.canPlayType('application/vnd.apple.mpegurl');
    if (isHls(url) && !nativeHls && window.Hls && window.Hls.isSupported()) {
      try {
        hlsInst = new window.Hls({ enableWorker: true });
        hlsInst.loadSource(url);
        hlsInst.attachMedia(v);
        hlsInst.on(window.Hls.Events.MANIFEST_PARSED, function () { try { v.play(); } catch (e) {} });
        return;
      } catch (e) { hlsInst = null; }
    }
    v.src = url;
    v.load();
  }

  function play(epId) {
    if (has('playEpisode')) { call('playEpisode', epId); return; }
    var f = findEpisode(epId); if (!f) return;
    P.ep = f.ep; P.cues = []; P.idx = 0;
    el('pTitle').textContent = f.series.title + ' · ' + f.ep.title;
    var pl = el('player'); pl.classList.add('on');
    var v = P.video;
    setVideoSource(mediaUrl(f.ep.uri));
    var start = (f.ep.posMs || 0) / 1000;
    v.addEventListener('loadedmetadata', function once() { v.removeEventListener('loadedmetadata', once); if (start > 3) v.currentTime = start; v.play(); });
    loadSubs(f.ep);
    applySubStyle();
    showCtl();
  }
  function loadSubs(ep) {
    P.cues = [];
    if (!has('getSubtitleText') || !ep.subUri) return;
    var raw = call('getSubtitleText', ep.id);
    if (!raw) return;
    var d = raw; if (typeof raw === 'string') { try { d = JSON.parse(raw); } catch (e) { d = null; } }
    if (!d) return;
    P.cues = (d.kind === 'ass' ? parseASS(d.text) : parseSRT(d.text));
  }
  function tsec(s) { // "00:00:01,200" or "0:00:01.20"
    s = String(s).trim().replace(',', '.');
    var p = s.split(':').map(parseFloat);
    if (p.length === 3) return p[0] * 3600 + p[1] * 60 + p[2];
    if (p.length === 2) return p[0] * 60 + p[1];
    return parseFloat(s) || 0;
  }
  function parseSRT(txt) {
    var out = [], blocks = String(txt).replace(/\r/g, '').split(/\n{2,}/);
    blocks.forEach(function (b) {
      var lines = b.split('\n').filter(function (l) { return l.trim() !== ''; });
      if (!lines.length) return;
      var ti = -1;
      for (var i = 0; i < lines.length; i++) if (lines[i].indexOf('-->') > 0) { ti = i; break; }
      if (ti < 0) return;
      var m = lines[ti].split('-->');
      var s = tsec(m[0]), e = tsec(m[1].split(' ')[0]);
      var body = lines.slice(ti + 1).join('\n').replace(/<[^>]+>/g, '').replace(/\{[^}]*\}/g, '');
      if (body.trim()) out.push({ s: s, e: e, t: body.trim() });
    });
    return out.sort(function (a, b) { return a.s - b.s; });
  }
  function parseASS(txt) {
    var out = [], lines = String(txt).replace(/\r/g, '').split('\n');
    var inEvents = false, fmt = null;
    for (var i = 0; i < lines.length; i++) {
      var L = lines[i].trim();
      if (/^\[events\]/i.test(L)) { inEvents = true; continue; }
      if (/^\[/.test(L)) { inEvents = false; continue; }
      if (!inEvents) continue;
      if (/^format:/i.test(L)) { fmt = L.substring(7).split(',').map(function (x) { return x.trim().toLowerCase(); }); continue; }
      if (!/^dialogue:/i.test(L)) continue;
      var parts = L.substring(9).split(',');
      var f = fmt || ['layer', 'start', 'end', 'style', 'name', 'marginl', 'marginr', 'marginv', 'effect', 'text'];
      var o = {};
      for (var k = 0; k < f.length - 1; k++) o[f[k]] = (parts[k] || '').trim();
      var body = parts.slice(f.length - 1).join(',');
      body = body.replace(/\{[^}]*\}/g, '').replace(/\\N/g, '\n').replace(/\\n/g, '\n').replace(/\\h/g, ' ');
      body = body.replace(/\\[a-zA-Z]+\(?[^)]*\)?/g, '').trim();
      if (!body) continue;
      out.push({ s: tsec(o.start), e: tsec(o.end), t: body });
    }
    return out.sort(function (a, b) { return a.s - b.s; });
  }
  function applySubStyle() {
    var sc = lib.settings.subScale || 1;
    var sz = Math.round(window.innerHeight * 0.036 * sc);
    var subs = el('subs');
    subs.style.fontSize = sz + 'px';
    subs.style.color = lib.settings.subColor || '#ffffff';
    subs.classList.toggle('bg', !!lib.settings.subBg);
  }
  function tick() {
    var v = P.video, t = v.currentTime;
    var cue = null;
    for (var i = 0; i < P.cues.length; i++) { if (t >= P.cues[i].s && t <= P.cues[i].e) { cue = P.cues[i]; break; } if (P.cues[i].s > t) break; }
    var subs = el('subs');
    var txt = cue ? cue.t : '';
    if (subs._t !== txt) { subs._t = txt; subs.innerHTML = txt ? '<span>' + esc(txt).replace(/\n/g, '</span><br><span>') + '</span>' : ''; }
    var d = v.duration || 0;
    el('pCur').textContent = fmtDur(t * 1000);
    el('pDur').textContent = fmtDur(d * 1000);
    var p = d ? (t / d * 100) : 0;
    el('pFill').style.width = p + '%'; el('pKnob').style.left = p + '%';
    el('pPlay').textContent = v.paused ? '▶' : '❚❚';
    if (P.ep && Math.round(t * 1000) % 5000 < 60) call('saveProgress', P.ep.id, Math.round(t * 1000), Math.round(d * 1000));
    requestAnimationFrame(tick);
  }
  function showCtl() {
    el('pctl').classList.remove('hide');
    clearTimeout(P.hideT);
    P.hideT = setTimeout(function () { if (!P.video.paused) el('pctl').classList.add('hide'); }, 3500);
  }
  function closePlayer() {
    if (P.ep) call('saveProgress', P.ep.id, Math.round(P.video.currentTime * 1000), Math.round((P.video.duration || 0) * 1000));
    P.video.pause();
    if (hlsInst) { try { hlsInst.destroy(); } catch (e) {} hlsInst = null; }
    P.video.removeAttribute('src'); P.video.load();
    el('player').classList.remove('on'); el('subs').innerHTML = '';
    P.ep = null; reload();
  }
  el('pClose').onclick = closePlayer;
  el('pPlay').onclick = function () { if (P.video.paused) P.video.play(); else P.video.pause(); showCtl(); };
  el('pMinus').onclick = function () { setSubScale(lib.settings.subScale - 0.1); applySubStyle(); showCtl(); };
  el('pPlus').onclick = function () { setSubScale(lib.settings.subScale + 0.1); applySubStyle(); showCtl(); };
  el('pBg').onclick = function () { lib.settings.subBg = !lib.settings.subBg; saveSettings(); applySubStyle(); showCtl(); };
  el('pColor').onclick = function () {
    var i = 0; for (var k = 0; k < SUBCOLORS.length; k++) if (SUBCOLORS[k].v === lib.settings.subColor) i = k;
    i = (i + 1) % SUBCOLORS.length; lib.settings.subColor = SUBCOLORS[i].v; saveSettings(); applySubStyle(); showCtl();
    toast('لون الترجمة: ' + SUBCOLORS[i].n);
  };
  el('pNext').onclick = function () {
    if (!P.ep) return;
    var f = findEpisode(P.ep.id); if (!f) return;
    var eps = allEpisodes(f.series), i = eps.findIndex(function (x) { return x.id === P.ep.id; });
    if (i >= 0 && eps[i + 1]) { closePlayer(); setTimeout(function () { play(eps[i + 1].id); }, 120); }
    else toast('دي آخر حلقة');
  };
  el('pSubFile').onclick = function () { el('pSubInput').click(); };
  el('pSubInput').onchange = function () {
    var f = this.files && this.files[0];
    if (!f) return;
    var r = new FileReader();
    r.onload = function () {
      var txt = String(r.result || '');
      var kind = /\.ass$|\.ssa$/i.test(f.name) ? 'ass' : 'srt';
      P.cues = kind === 'ass' ? parseASS(txt) : parseSRT(txt);
      toast(P.cues.length ? ('اتحمّلت الترجمة: ' + P.cues.length + ' سطر') : 'ملف الترجمة فاضي أو مش مقروء');
      showCtl();
    };
    r.readAsText(f, 'UTF-8');
    this.value = '';
  };
  el('pSeek').onclick = function (ev) {
    var r = this.getBoundingClientRect();
    var x = (ev.clientX - r.left) / r.width; // rtl: left = end
    var frac = 1 - Math.min(1, Math.max(0, x));
    if (P.video.duration) P.video.currentTime = frac * P.video.duration;
  };
  P.video.addEventListener('ended', function () {
    if (P.ep) call('saveProgress', P.ep.id, Math.round((P.video.duration || 0) * 1000), Math.round((P.video.duration || 0) * 1000));
    if (lib.settings.autoNext) el('pNext').click(); else showCtl();
  });
  P.video.addEventListener('mousemove', showCtl);
  el('player').addEventListener('mousemove', showCtl);
  document.addEventListener('keydown', function (e) {
    if (!el('player').classList.contains('on')) return;
    if (e.code === 'Space') { e.preventDefault(); el('pPlay').click(); }
    if (e.code === 'Escape') closePlayer();
    if (e.code === 'ArrowRight') P.video.currentTime += 5;
    if (e.code === 'ArrowLeft') P.video.currentTime -= 5;
  });

  /* ---------- remote playback (from the in-app browser) ---------- */
  window.playRemote = function (url, title) {
    P.ep = null; P.cues = [];
    el('pTitle').textContent = title || '';
    el('player').classList.add('on');
    setVideoSource(url);
    try { P.video.play(); } catch (e) {}
    applySubStyle(); showCtl();
  };

  /* ---------- boot ---------- */
  var raw = call('getLibrary');
  norm(raw);
  var inf = call('appInfo'); if (inf) { try { info = Object.assign(info, JSON.parse(inf)); } catch (e) {} }
  render();
  requestAnimationFrame(tick);
  setInterval(function () { if (P.ep) return; }, 1000);
})();
