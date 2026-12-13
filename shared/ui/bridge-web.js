/* جسر نسخة ويندوز (تطبيق .NET + WebView2): كل النداءات على سيرفر محلي داخل البرنامج.
   يُحمَّل قبل app.js، ولو فيه جسر أصلي (Electron) بيسيب المكان له. */
(function () {
  if (window.App) return;

  function sync(url, method, body) {
    var x = new XMLHttpRequest();
    x.open(method || 'GET', url, false);
    try {
      if (body != null) x.setRequestHeader('Content-Type', 'application/json');
    } catch (e) {}
    x.send(body == null ? null : body);
    if (x.status >= 400) return '';
    return x.responseText;
  }
  function enc(v) { return encodeURIComponent(v == null ? '' : v); }

  window.App = {
    getLibrary: function () { return sync('/api/library'); },
    appInfo: function () { return sync('/api/info'); },
    getCover: function (id) { return '/api/cover?id=' + enc(id) + '&t=' + Date.now(); },
    mediaUrl: function (uri) { return '/media?p=' + enc(uri); },
    getSubtitleText: function (id) { return sync('/api/subtitle?id=' + enc(id)); },
    saveSettings: function (j) { return sync('/api/settings', 'POST', j); },
    saveProgress: function (id, pos, dur) {
      return sync('/api/progress?id=' + enc(id) + '&pos=' + (pos | 0) + '&dur=' + (dur | 0), 'POST');
    },
    clearProgress: function () { return sync('/api/clearprogress', 'POST'); },
    removeSeries: function (id) { return sync('/api/removeseries?id=' + enc(id), 'POST'); },
    updateSeries: function (id, patch) { return sync('/api/updateseries?id=' + enc(id), 'POST', patch); },
    setSources: function (j) { return sync('/api/sources', 'POST', j); },
    setFavorites: function (j) { return sync('/api/favorites', 'POST', j); },
    queueIdea: function (n, t) { return sync('/api/queueidea?name=' + enc(n) + '&text=' + enc(t), 'POST'); },
    sendIdea: function (n, t) { return sync('/api/sendidea?name=' + enc(n) + '&text=' + enc(t), 'POST'); },
    pickFolder: function () { sync('/api/pickfolder', 'POST'); },
    pickCover: function (id) { sync('/api/pickcover?id=' + enc(id), 'POST'); },
    openSite: function (u, n) { sync('/api/opensite?url=' + enc(u) + '&name=' + enc(n || ''), 'POST'); },
    openBrowser: function (u) { sync('/api/openbrowser?url=' + enc(u || ''), 'POST'); },
    toastMsg: function () {}
  };
})();
