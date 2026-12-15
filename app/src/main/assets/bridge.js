(function () {
  'use strict';
  if (window.top !== window || window.__ytafBridge) return;
  window.__ytafBridge = true;

  function video() { return document.querySelector('video'); }
  function isAd() { return !!document.querySelector('.ad-showing, .ad-interrupting'); }

  function title() {
    var t = (document.title || '').replace(/\s*-\s*YouTube\s*$/, '');
    return t === 'YouTube' ? '' : t;
  }

  function report() {
    var v = video();
    if (!window.YTAF) return;
    var playing = !!(v && !v.paused && !v.ended && v.readyState > 2);
    try { YTAF.onState(playing, title()); } catch (e) {}
  }

  ['play', 'playing', 'pause', 'ended', 'emptied'].forEach(function (ev) {
    document.addEventListener(ev, report, true);
  });
  document.addEventListener('ended', function (e) {
    if (e.target && e.target.tagName === 'VIDEO' && !isAd() && window.YTAF) {
      try { YTAF.onEnded(); } catch (err) {}
    }
  }, true);
  setInterval(report, 2000);

  // ---- Tự phát lại nếu video bị dừng khi app đang chạy nền (tắt màn hình) ----
  var wantPause = false;      // dừng do người dùng hoặc do lệnh từ app
  var lastTouch = 0;
  ['touchstart', 'mousedown', 'keydown'].forEach(function (ev) {
    document.addEventListener(ev, function () { lastTouch = Date.now(); }, true);
  });
  document.addEventListener('play', function () { wantPause = false; }, true);
  document.addEventListener('pause', function (e) {
    var v = e.target;
    if (!v || v.tagName !== 'VIDEO') return;
    if (!window.__ytafBg || wantPause || v.ended || isAd()) return;
    if (Date.now() - lastTouch < 1500) return;
    setTimeout(function () {
      if (window.__ytafBg && v.paused && !wantPause && !v.ended) {
        var p = v.play(); if (p && p.catch) p.catch(function () {});
      }
    }, 300);
  }, true);

  // Lệnh từ app (thông báo, màn hình khoá, hẹn giờ)
  window.__ytafCmd = function (cmd) {
    var v = video();
    if (!v) return;
    if (cmd === 'play') { wantPause = false; v.play(); }
    else if (cmd === 'pause') { wantPause = true; v.pause(); }
    else if (cmd === 'toggle') {
      if (v.paused) { wantPause = false; v.play(); } else { wantPause = true; v.pause(); }
    }
    else if (cmd.indexOf('vol:') === 0) {
      var x = parseFloat(cmd.slice(4));
      if (isFinite(x)) v.volume = Math.max(0, Math.min(1, x));
    }
    setTimeout(report, 200);
  };

  // Nút micro của YouTube không chạy được trong WebView -> chuyển cho app nghe
  window.addEventListener('click', function (e) {
    var t = e.target;
    if (!t || !t.closest || !window.YTAF || !YTAF.onVoice) return;
    if (!t.closest('.icon-microphone_on, .mobile-topbar-header-voice-search-button')) return;
    e.preventDefault();
    e.stopImmediatePropagation();
    YTAF.onVoice();
  }, true);

  // YouTube đôi khi tự dừng khi trang "mất tiêu điểm" -> chặn các sự kiện đó
  ['blur', 'pagehide', 'freeze'].forEach(function (ev) {
    window.addEventListener(ev, function (e) { e.stopImmediatePropagation(); }, true);
  });
})();
