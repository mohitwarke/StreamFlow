package com.streamflow.app.browser

/**
 * Lightweight, cursor-free JavaScript spatial navigation helper for Android TV WebView pages.
 * Uses a high-contrast focus ring (no visible mouse cursor) and a debounced MutationObserver
 * to support dynamically rendered SPAs (e.g. SvelteKit / React).
 */
object TvSpatialNavigationScript {

    val INJECTION_SCRIPT: String = """
        (function() {
          if (window.__streamFlowNav && window.__streamFlowNav.installed) {
            window.__streamFlowNav.refresh();
            return 'already_installed';
          }

          var STYLE_ID = '__streamflow_tv_focus_style';
          if (!document.getElementById(STYLE_ID)) {
            var style = document.createElement('style');
            style.id = STYLE_ID;
            style.textContent = [
              '.sf-tv-focused {',
              '  outline: 3px solid #7DD3FC !important;',
              '  outline-offset: 2px !important;',
              '  border-radius: 6px !important;',
              '}',
              'html, body { cursor: none !important; }'
            ].join('\n');
            (document.head || document.documentElement).appendChild(style);
          }

          var SELECTOR = [
            'a[href]',
            'button:not([disabled])',
            'input:not([disabled]):not([type="hidden"])',
            'select:not([disabled])',
            'textarea:not([disabled])',
            '[role="button"]',
            '[role="link"]',
            '[tabindex]:not([tabindex="-1"])',
            'video'
          ].join(',');

          var currentEl = null;
          var candidates = [];
          var refreshTimer = null;

          function isVisible(el) {
            if (!el || !el.isConnected) return false;
            var rect = el.getBoundingClientRect();
            if (rect.width < 8 || rect.height < 8) return false;
            var cs = window.getComputedStyle(el);
            if (!cs || cs.visibility === 'hidden' || cs.display === 'none' || parseFloat(cs.opacity) < 0.05) {
              return false;
            }
            return true;
          }

          function refresh() {
            var nodes = document.querySelectorAll(SELECTOR);
            var list = [];
            for (var i = 0; i < nodes.length; i++) {
              if (isVisible(nodes[i])) {
                list.push(nodes[i]);
              }
            }
            candidates = list;
            if (currentEl && !isVisible(currentEl)) {
              currentEl.classList.remove('sf-tv-focused');
              currentEl = null;
            }
          }

          function scheduleRefresh() {
            if (refreshTimer) clearTimeout(refreshTimer);
            refreshTimer = setTimeout(refresh, 150);
          }

          function setFocus(el) {
            if (currentEl && currentEl !== el) {
              currentEl.classList.remove('sf-tv-focused');
            }
            currentEl = el;
            if (!el) return;
            el.classList.add('sf-tv-focused');
            try { el.focus({ preventScroll: true }); } catch (e) {}
            try {
              el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'center' });
            } catch (e) {
              try { el.scrollIntoView(false); } catch (e2) {}
            }
          }

          function ensureInitialFocus() {
            refresh();
            if (currentEl && isVisible(currentEl)) return currentEl;
            for (var i = 0; i < candidates.length; i++) {
              var rect = candidates[i].getBoundingClientRect();
              if (rect.bottom >= 0 && rect.top <= window.innerHeight) {
                setFocus(candidates[i]);
                return currentEl;
              }
            }
            if (candidates.length > 0) {
              setFocus(candidates[0]);
            }
            return currentEl;
          }

          function move(direction) {
            refresh();
            if (!currentEl || !isVisible(currentEl)) {
              ensureInitialFocus();
              return currentEl ? 'focused' : (direction === 'up' ? 'at_top' : 'none');
            }

            var origin = currentEl.getBoundingClientRect();
            var ox = origin.left + origin.width / 2;
            var oy = origin.top + origin.height / 2;

            var best = null;
            var bestScore = Infinity;

            for (var i = 0; i < candidates.length; i++) {
              var el = candidates[i];
              if (el === currentEl) continue;
              var r = el.getBoundingClientRect();
              var cx = r.left + r.width / 2;
              var cy = r.top + r.height / 2;
              var dx = cx - ox;
              var dy = cy - oy;

              var primary = 0;
              var secondary = 0;
              if (direction === 'up') {
                if (dy >= -4) continue;
                primary = -dy;
                secondary = Math.abs(dx);
              } else if (direction === 'down') {
                if (dy <= 4) continue;
                primary = dy;
                secondary = Math.abs(dx);
              } else if (direction === 'left') {
                if (dx >= -4) continue;
                primary = -dx;
                secondary = Math.abs(dy);
              } else if (direction === 'right') {
                if (dx <= 4) continue;
                primary = dx;
                secondary = Math.abs(dy);
              } else {
                continue;
              }

              var score = primary + secondary * 2.2;
              if (score < bestScore) {
                bestScore = score;
                best = el;
              }
            }

            if (best) {
              setFocus(best);
              return 'moved';
            }

            if (direction === 'up' && window.scrollY <= 8) {
              return 'at_top';
            }
            if (direction === 'down') {
              window.scrollBy({ top: Math.round(window.innerHeight * 0.45), behavior: 'smooth' });
              return 'scrolled';
            }
            if (direction === 'up') {
              window.scrollBy({ top: -Math.round(window.innerHeight * 0.45), behavior: 'smooth' });
              return 'scrolled';
            }
            return 'edge';
          }

          function activate() {
            if (!currentEl || !isVisible(currentEl)) {
              ensureInitialFocus();
            }
            if (!currentEl) return 'none';
            if (currentEl.tagName === 'VIDEO') {
              if (currentEl.paused) currentEl.play(); else currentEl.pause();
              return 'video_toggled';
            }
            try { currentEl.click(); } catch (e) {}
            return 'clicked';
          }

          function mediaAction(action) {
            var videos = document.querySelectorAll('video');
            var target = null;
            for (var i = 0; i < videos.length; i++) {
              if (!videos[i].paused) {
                target = videos[i];
                break;
              }
            }
            if (!target && videos.length > 0) target = videos[0];
            if (!target) return 'no_video';

            if (action === 'play_pause') {
              if (target.paused) target.play(); else target.pause();
              return 'toggled';
            }
            if (action === 'fast_forward') {
              target.currentTime = Math.min(target.duration || (target.currentTime + 10), target.currentTime + 10);
              return 'ff';
            }
            if (action === 'rewind') {
              target.currentTime = Math.max(0, target.currentTime - 10);
              return 'rw';
            }
            return 'unknown';
          }

          var observer = new MutationObserver(scheduleRefresh);
          if (document.body) {
            observer.observe(document.body, { childList: true, subtree: true });
          }

          window.__streamFlowNav = {
            installed: true,
            refresh: refresh,
            move: move,
            activate: activate,
            mediaAction: mediaAction
          };

          ensureInitialFocus();
          return 'installed';
        })();
    """.trimIndent()
}
