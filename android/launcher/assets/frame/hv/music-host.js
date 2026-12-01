(function () {
  'use strict';
  var visible = true;
  var pending = {};
  var sequence = 0;
  if (/Chrome\/(\d+)/.test(navigator.userAgent) && Number(RegExp.$1) < 84) {
    document.documentElement.classList.add('legacy-webview');
  }

  function pad(value) {
    return value < 10 ? '0' + value : String(value);
  }

  function escapeText(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (char) {
      return {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[char];
    });
  }

  window.HV = {
    canWork: function () { return visible && !document.hidden; },
    deferUI: function (key, callback) {
      if (visible && !document.hidden && typeof callback === 'function') requestAnimationFrame(callback);
    },
    setHostState: function (shown) { visible = shown; },
    esc: escapeText,
    pad: pad,
    mmss: function (value) {
      var seconds = Math.max(0, Math.floor(Number(value) || 0));
      return Math.floor(seconds / 60) + ':' + pad(seconds % 60);
    },
    local: function () {
      var date = new Date();
      return {y: date.getFullYear(), mo: pad(date.getMonth() + 1), d: pad(date.getDate()),
        h: pad(date.getHours()), mi: pad(date.getMinutes())};
    },
    toast: function (message) {
      var node = document.getElementById('vibe-music-toast');
      node.textContent = message;
      node.hidden = false;
      clearTimeout(node.timeout);
      node.timeout = setTimeout(function () { node.hidden = true; }, 2400);
    },
    post: function (path, body) {
      return new Promise(function (resolve, reject) {
        var id = ++sequence;
        var timeout = setTimeout(function () {
          delete pending[id];
          reject(new Error('音乐操作超时'));
        }, 45000);
        pending[id] = function (text) {
          clearTimeout(timeout);
          try {
            var data = JSON.parse(text);
            if (data.ok === false) reject(new Error(data.error || '音乐操作失败'));
            else resolve(data);
          } catch (error) { reject(error); }
        };
        VibeMusic.post(id, path, JSON.stringify(body || {}));
      });
    }
  };

  window.vibeMusicComplete = function (id, response) {
    var callback = pending[id];
    if (!callback) return;
    delete pending[id];
    callback(response);
  };

  window.addEventListener('message', function (event) {
    if (event.origin === location.origin && event.source === window &&
        event.data && event.data.type === 'hv-music:home') VibeMusic.home();
  });
})();
