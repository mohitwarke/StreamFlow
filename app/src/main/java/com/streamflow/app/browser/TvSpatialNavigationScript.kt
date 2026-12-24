package com.streamflow.app.browser

/**
 * Lightweight, cursor-free JavaScript spatial navigation helper for Android TV WebView pages.
 * Uses zero background observers/timers (0% CPU during video playback) and scans focusable
 * elements lazily on D-pad input with viewport culling for low-end TV CPUs/GPUs.
 */
object TvSpatialNavigationScript {

    fun buildInjectionScript(
        tvPerformanceMode: Boolean,
        aggressiveGpuSaver: Boolean = false,
    ): String {
        val perfCss = when {
            tvPerformanceMode && aggressiveGpuSaver -> """
              '*, *::before, *::after {',
              '  backdrop-filter: none !important;',
              '  -webkit-backdrop-filter: none !important;',
              '  box-shadow: none !important;',
              '  animation-duration: 0.001ms !important;',
              '  transition-duration: 0.001ms !important;',
              '  scroll-behavior: auto !important;',
              '}',
            """.trimIndent()
            tvPerformanceMode -> """
              '*, *::before, *::after {',
              '  backdrop-filter: none !important;',
              '  -webkit-backdrop-filter: none !important;',
              '  scroll-behavior: auto !important;',
              '}',
            """.trimIndent()
            else -> ""
        }

        return """
            (function() {
              if (window.__streamFlowNav && window.__streamFlowNav.installed) {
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
                  $perfCss
                  'html, body { cursor: none !important; }'
                ].join('\n');
                (document.head || document.documentElement).appendChild(style);
              }

              var SELECTOR = 'a[href],button:not([disabled]),input:not([disabled]):not([type="hidden"]),select:not([disabled]),textarea:not([disabled]),[role="button"],[role="link"],[tabindex]:not([tabindex="-1"]),video';
              var currentEl = null;

              function isVisibleQuick(el) {
                if (!el || !el.isConnected) return false;
                if (el.offsetWidth < 8 || el.offsetHeight < 8) return false;
                return true;
              }

              function collectNearViewportCandidates() {
                var nodes = document.querySelectorAll(SELECTOR);
                var vh = window.innerHeight || 720;
                var minY = -vh * 0.5;
                var maxY = vh * 1.5;
                var list = [];
                for (var i = 0; i < nodes.length; i++) {
                  var el = nodes[i];
                  if (el.offsetWidth < 8 || el.offsetHeight < 8) continue;
                  var r = el.getBoundingClientRect();
                  if (r.width < 8 || r.height < 8) continue;
                  if (r.bottom < minY || r.top > maxY) continue;
                  list.push({ el: el, rect: r });
                }
                return list;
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
                  el.scrollIntoView({ behavior: 'auto', block: 'nearest', inline: 'nearest' });
                } catch (e) {
                  try { el.scrollIntoView(false); } catch (e2) {}
                }
              }

              function ensureInitialFocus() {
                if (isVisibleQuick(currentEl)) return currentEl;
                var candidates = collectNearViewportCandidates();
                var vh = window.innerHeight || 720;
                for (var i = 0; i < candidates.length; i++) {
                  var r = candidates[i].rect;
                  if (r.bottom >= 0 && r.top <= vh) {
                    setFocus(candidates[i].el);
                    return currentEl;
                  }
                }
                if (candidates.length > 0) {
                  setFocus(candidates[0].el);
                }
                return currentEl;
              }

              function move(direction) {
                if (!isVisibleQuick(currentEl)) {
                  if (currentEl) currentEl.classList.remove('sf-tv-focused');
                  currentEl = null;
                  ensureInitialFocus();
                  return currentEl ? 'focused' : (direction === 'up' ? 'at_top' : 'none');
                }

                var origin = currentEl.getBoundingClientRect();
                var ox = origin.left + origin.width / 2;
                var oy = origin.top + origin.height / 2;
                var candidates = collectNearViewportCandidates();

                var best = null;
                var bestScore = Infinity;

                for (var i = 0; i < candidates.length; i++) {
                  var el = candidates[i].el;
                  if (el === currentEl) continue;
                  var r = candidates[i].rect;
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
                  window.scrollBy(0, Math.round((window.innerHeight || 720) * 0.45));
                  return 'scrolled';
                }
                if (direction === 'up') {
                  window.scrollBy(0, -Math.round((window.innerHeight || 720) * 0.45));
                  return 'scrolled';
                }
                return 'edge';
              }

              function activate() {
                if (!isVisibleQuick(currentEl)) {
                  ensureInitialFocus();
                }
                if (!currentEl) return 'none';
                if (currentEl.tagName === 'VIDEO') {
                  if (currentEl.paused) currentEl.play(); else currentEl.pause();
                  return 'video_toggled';
                }
                if (currentEl.tagName === 'INPUT' || currentEl.tagName === 'TEXTAREA') {
                  try { currentEl.focus(); currentEl.click(); } catch (e) {}
                  return 'input_focused';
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

              window.__streamFlowNav = {
                installed: true,
                move: move,
                activate: activate,
                mediaAction: mediaAction
              };

              ensureInitialFocus();
              return 'installed';
            })();
        """.trimIndent()
    }
}
