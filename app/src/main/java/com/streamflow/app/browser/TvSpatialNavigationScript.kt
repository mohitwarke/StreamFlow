package com.streamflow.app.browser

/**
 * Adaptive, cursor-free JavaScript spatial navigation engine for Android TV WebView pages.
 * - Uses a floating position:fixed overlay focus ring (z-index: 2147483647) so website
 *   overflow:hidden or z-index rules can NEVER clip or hide the focus indicator.
 * - Zero background MutationObserver/timers (0% idle CPU during movie playback).
 * - Adapts to both standard semantic HTML and JS/SPA card layouts (SvelteKit, React, Vue).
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
                window.__streamFlowNav.ensureRing();
                return 'already_installed';
              }

              var STYLE_ID = '__streamflow_tv_focus_style';
              if (!document.getElementById(STYLE_ID)) {
                var style = document.createElement('style');
                style.id = STYLE_ID;
                style.textContent = [
                  $perfCss
                  'html, body { cursor: none !important; }',
                  '*:not(input):not(textarea):focus, *:not(input):not(textarea):focus-visible {',
                  '  outline: none !important;',
                  '}',
                  '#__streamflow_focus_ring {',
                  '  position: fixed !important;',
                  '  left: 0 !important;',
                  '  top: 0 !important;',
                  '  pointer-events: none !important;',
                  '  z-index: 2147483647 !important;',
                  '  border: 3px solid #38BDF8 !important;',
                  '  border-radius: 10px !important;',
                  '  background: rgba(56, 189, 248, 0.10) !important;',
                  '  box-sizing: border-box !important;',
                  '  will-change: transform;',
                  '  display: none;',
                  '}',
                  '#__streamflow_video_hud {',
                  '  position: fixed !important;',
                  '  left: 50% !important;',
                  '  bottom: 48px !important;',
                  '  transform: translateX(-50%) !important;',
                  '  pointer-events: none !important;',
                  '  z-index: 2147483647 !important;',
                  '  background: rgba(0, 0, 0, 0.85) !important;',
                  '  color: #F8FAFC !important;',
                  '  border: 1px solid #38BDF8 !important;',
                  '  border-radius: 12px !important;',
                  '  padding: 10px 20px !important;',
                  '  font-family: sans-serif !important;',
                  '  font-size: 18px !important;',
                  '  font-weight: 600 !important;',
                  '  display: none;',
                  '}'
                ].join('\n');
                (document.head || document.documentElement).appendChild(style);
              }

              var SEMANTIC_SELECTOR = [
                'a[href]',
                'button:not([disabled])',
                'input:not([disabled]):not([type="hidden"])',
                'select:not([disabled])',
                'textarea:not([disabled])',
                '[role="button"]',
                '[role="link"]',
                '[role="tab"]',
                '[role="menuitem"]',
                '[tabindex]:not([tabindex="-1"])',
                '[onclick]',
                'summary',
                'video'
              ].join(',');

              var ADAPTIVE_CARD_SELECTOR = [
                'article',
                '[class*="card"]',
                '[class*="movie"]',
                '[class*="poster"]',
                '[class*="tile"]',
                '[class*="play"]',
                '[class*="btn"]'
              ].join(',');

              var currentEl = null;
              var lastCenterX = (window.innerWidth || 1280) * 0.25;
              var lastCenterY = (window.innerHeight || 720) * 0.25;
              var ringEl = null;
              var hudEl = null;
              var hudTimer = null;
              var rafPending = false;

              function ensureRing() {
                if (ringEl && ringEl.isConnected) return ringEl;
                ringEl = document.getElementById('__streamflow_focus_ring');
                if (!ringEl) {
                  ringEl = document.createElement('div');
                  ringEl.id = '__streamflow_focus_ring';
                  (document.documentElement || document.body).appendChild(ringEl);
                }
                return ringEl;
              }

              function hideRing() {
                var ring = ensureRing();
                ring.style.display = 'none';
              }

              function resetFocus() {
                currentEl = null;
                hideRing();
              }

              function formatTime(sec) {
                if (!isFinite(sec) || sec < 0) return '0:00';
                var s = Math.floor(sec);
                var h = Math.floor(s / 3600);
                var m = Math.floor((s % 3600) / 60);
                var r = s % 60;
                var mm = h > 0 ? String(m).padStart(2, '0') : String(m);
                var ss = String(r).padStart(2, '0');
                return h > 0 ? (h + ':' + mm + ':' + ss) : (mm + ':' + ss);
              }

              function showHud(text) {
                if (!hudEl || !hudEl.isConnected) {
                  hudEl = document.getElementById('__streamflow_video_hud');
                  if (!hudEl) {
                    hudEl = document.createElement('div');
                    hudEl.id = '__streamflow_video_hud';
                    (document.documentElement || document.body).appendChild(hudEl);
                  }
                }
                hudEl.textContent = text;
                hudEl.style.display = 'block';
                if (hudTimer) clearTimeout(hudTimer);
                hudTimer = setTimeout(function() {
                  if (hudEl) hudEl.style.display = 'none';
                }, 1400);
              }

              function updateRing() {
                var ring = ensureRing();
                if (document.fullscreenElement) {
                  ring.style.display = 'none';
                  return;
                }
                if (!currentEl || !currentEl.isConnected) {
                  ring.style.display = 'none';
                  return;
                }
                // Never draw a giant blue box over a <video> surface itself; draw cleanly on buttons/cards/controls.
                if (currentEl.tagName === 'VIDEO') {
                  ring.style.display = 'none';
                  return;
                }
                var r = currentEl.getBoundingClientRect();
                if (r.width < 6 || r.height < 6 || r.bottom < 0 || r.top > (window.innerHeight || 720)) {
                  ring.style.display = 'none';
                  return;
                }
                ring.style.display = 'block';
                var rx = Math.max(0, Math.round(r.left - 3));
                var ry = Math.max(0, Math.round(r.top - 3));
                ring.style.transform = 'translate3d(' + rx + 'px,' + ry + 'px,0)';
                ring.style.width = Math.round(r.width + 6) + 'px';
                ring.style.height = Math.round(r.height + 6) + 'px';
                lastCenterX = r.left + r.width / 2;
                lastCenterY = r.top + r.height / 2;
              }

              function scheduleRingSync() {
                if (rafPending) return;
                rafPending = true;
                window.requestAnimationFrame(function() {
                  rafPending = false;
                  updateRing();
                });
              }

              window.addEventListener('scroll', scheduleRingSync, { passive: true, capture: true });
              window.addEventListener('resize', scheduleRingSync, { passive: true });

              function isVisibleQuick(el) {
                if (!el || !el.isConnected) return false;
                if (el.offsetWidth < 10 || el.offsetHeight < 10) return false;
                var r = el.getBoundingClientRect();
                return r.width >= 10 && r.height >= 10;
              }

              function findActiveRoot() {
                var modals = document.querySelectorAll('dialog[open], [role="dialog"], [aria-modal="true"]');
                for (var i = modals.length - 1; i >= 0; i--) {
                  var m = modals[i];
                  if (m.offsetWidth > 120 && m.offsetHeight > 80) {
                    var cs = window.getComputedStyle(m);
                    if (cs && cs.display !== 'none' && cs.visibility !== 'hidden' && parseFloat(cs.opacity) > 0.1) {
                      return m;
                    }
                  }
                }
                return document;
              }

              function collectCandidates() {
                var vw = window.innerWidth || 1280;
                var vh = window.innerHeight || 720;
                var minY = -vh * 0.4;
                var maxY = vh * 1.4;
                var root = findActiveRoot();
                var seen = new Set();
                var rawList = [];

                function addNode(el) {
                  if (!el || seen.has(el)) return;
                  if (el.offsetWidth < 12 || el.offsetHeight < 12) return;
                  var r = el.getBoundingClientRect();
                  if (r.width < 12 || r.height < 12) return;
                  if (r.width > vw * 0.96 && r.height > vh * 0.85 && el.tagName !== 'VIDEO') return;
                  if (r.bottom < minY || r.top > maxY || r.right < 0 || r.left > vw) return;
                  seen.add(el);
                  rawList.push({ el: el, rect: r, area: r.width * r.height });
                }

                var semantic = root.querySelectorAll(SEMANTIC_SELECTOR);
                for (var i = 0; i < semantic.length; i++) {
                  addNode(semantic[i]);
                }

                var adaptive = root.querySelectorAll(ADAPTIVE_CARD_SELECTOR);
                for (var j = 0; j < adaptive.length; j++) {
                  var node = adaptive[j];
                  if (!node.querySelector('a[href], button')) {
                    addNode(node);
                  }
                }

                // Universal deduplication across all sites/tabs/buttons:
                // 1) Skip hidden/transparent nodes
                // 2) Deduplicate ancestor/descendant wrappers (e.g., <li role="tab"><a href>Tab</a></li>)
                // 3) Deduplicate heavily overlapping bounding boxes (>50% overlap or centers within 20px)
                // 4) Deduplicate adjacent same-href movie links (poster thumbnail + title below it)
                function isSemanticPrimary(el) {
                  var tag = el.tagName;
                  return tag === 'A' || tag === 'BUTTON' || tag === 'INPUT' || tag === 'SELECT' || tag === 'TEXTAREA' || tag === 'VIDEO';
                }

                function overlapRatio(a, b) {
                  var x = Math.max(0, Math.min(a.right, b.right) - Math.max(a.left, b.left));
                  var y = Math.max(0, Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top));
                  var inter = x * y;
                  if (inter <= 0) return 0;
                  var minArea = Math.min(a.width * a.height, b.width * b.height);
                  return minArea > 0 ? inter / minArea : 0;
                }

                var byHref = {};
                var filtered = [];
                for (var k = 0; k < rawList.length; k++) {
                  var item = rawList[k];
                  var cs = window.getComputedStyle(item.el);
                  if (!cs || cs.visibility === 'hidden' || cs.display === 'none' || parseFloat(cs.opacity) < 0.05) {
                    continue;
                  }

                  var replacedOrSkipped = false;
                  for (var m = 0; m < filtered.length; m++) {
                    var prev = filtered[m];
                    var nested = prev.el.contains(item.el) || item.el.contains(prev.el);
                    var cx1 = prev.rect.left + prev.rect.width / 2;
                    var cy1 = prev.rect.top + prev.rect.height / 2;
                    var cx2 = item.rect.left + item.rect.width / 2;
                    var cy2 = item.rect.top + item.rect.height / 2;
                    var nearSameSpot = (Math.abs(cx1 - cx2) < 20 && Math.abs(cy1 - cy2) < 20) ||
                      overlapRatio(prev.rect, item.rect) > 0.5;

                    if (nested || nearSameSpot) {
                      var preferNew = isSemanticPrimary(item.el) && !isSemanticPrimary(prev.el);
                      if (preferNew) {
                        filtered[m] = item;
                      }
                      replacedOrSkipped = true;
                      break;
                    }
                  }
                  if (replacedOrSkipped) continue;

                  var href = item.el.tagName === 'A' ? item.el.getAttribute('href') : null;
                  if (href && href !== '#' && href.indexOf('javascript:') !== 0) {
                    var existing = byHref[href];
                    if (existing) {
                      var ex = existing.rect.left + existing.rect.width / 2;
                      var ey = existing.rect.top + existing.rect.height / 2;
                      var ix = item.rect.left + item.rect.width / 2;
                      var iy = item.rect.top + item.rect.height / 2;
                      if (Math.abs(ex - ix) < 180 && Math.abs(ey - iy) < 220) {
                        if (item.area > existing.area) {
                          var idx = filtered.indexOf(existing);
                          if (idx >= 0) filtered[idx] = item;
                          byHref[href] = item;
                        }
                        continue;
                      }
                    }
                    byHref[href] = item;
                  }
                  filtered.push(item);
                }
                return filtered;
              }

              function optimizeOffscreenImages() {
                var imgs = document.querySelectorAll('img:not([loading])');
                var vh = window.innerHeight || 720;
                for (var i = 0; i < imgs.length; i++) {
                  var r = imgs[i].getBoundingClientRect();
                  if (r.top > vh * 1.2) {
                    imgs[i].loading = 'lazy';
                  }
                  imgs[i].decoding = 'async';
                }
              }

              function setFocus(el) {
                currentEl = el;
                if (!el) {
                  updateRing();
                  return;
                }
                try { el.focus({ preventScroll: true }); } catch (e) {}
                try {
                  el.scrollIntoView({ behavior: 'auto', block: 'nearest', inline: 'nearest' });
                } catch (e) {
                  try { el.scrollIntoView(false); } catch (e2) {}
                }
                updateRing();
              }

              function recoverNearestFocus() {
                var candidates = collectCandidates();
                if (candidates.length === 0) {
                  setFocus(null);
                  return null;
                }
                var vh = window.innerHeight || 720;
                var best = null;
                var bestDist = Infinity;
                for (var i = 0; i < candidates.length; i++) {
                  var r = candidates[i].rect;
                  if (r.bottom < 0 || r.top > vh) continue;
                  var cx = r.left + r.width / 2;
                  var cy = r.top + r.height / 2;
                  var dist = Math.hypot(cx - lastCenterX, cy - lastCenterY);
                  if (dist < bestDist) {
                    bestDist = dist;
                    best = candidates[i].el;
                  }
                }
                setFocus(best || candidates[0].el);
                return currentEl;
              }

              function findBestInDirection(direction, candidates, origin, weight) {
                var ox = origin.left + origin.width / 2;
                var oy = origin.top + origin.height / 2;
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

                  var score = primary + secondary * weight;
                  if (score < bestScore) {
                    bestScore = score;
                    best = el;
                  }
                }
                return best;
              }

              function move(direction) {
                ensureRing();
                // Only seek on Left/Right when focus is directly on the <video> surface or in DOM fullscreen.
                // Pressing Up/Down moves cleanly onto the player's bottom controls (Quality, CC, Volume, Fullscreen)
                // where Left/Right navigates between those buttons normally!
                if ((document.fullscreenElement || (currentEl && currentEl.tagName === 'VIDEO')) &&
                    (direction === 'left' || direction === 'right')) {
                  hideRing();
                  mediaAction(direction === 'right' ? 'fast_forward' : 'rewind');
                  return 'video_seeked';
                }

                if (!isVisibleQuick(currentEl)) {
                  var recovered = recoverNearestFocus();
                  return recovered ? 'recovered' : (direction === 'up' ? 'at_top' : 'none');
                }

                var origin = currentEl.getBoundingClientRect();
                var candidates = collectCandidates();
                var best = findBestInDirection(direction, candidates, origin, 2.0)
                  || findBestInDirection(direction, candidates, origin, 0.8);

                if (best) {
                  setFocus(best);
                  return 'moved';
                }

                if (direction === 'up' && window.scrollY <= 8) {
                  return 'at_top';
                }
                if (direction === 'down') {
                  window.scrollBy(0, Math.round((window.innerHeight || 720) * 0.55));
                  var afterDown = findBestInDirection('down', collectCandidates(), currentEl.getBoundingClientRect(), 1.2);
                  if (afterDown) setFocus(afterDown); else updateRing();
                  return 'scrolled';
                }
                if (direction === 'up') {
                  window.scrollBy(0, -Math.round((window.innerHeight || 720) * 0.55));
                  var afterUp = findBestInDirection('up', collectCandidates(), currentEl.getBoundingClientRect(), 1.2);
                  if (afterUp) setFocus(afterUp); else updateRing();
                  return 'scrolled';
                }
                updateRing();
                return 'edge';
              }

              function activate() {
                if (!isVisibleQuick(currentEl)) {
                  recoverNearestFocus();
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
                try {
                  currentEl.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                } catch (e) {
                  try { currentEl.click(); } catch (e2) {}
                }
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

                hideRing();
                var dur = isFinite(target.duration) ? (' / ' + formatTime(target.duration)) : '';

                if (action === 'play_pause') {
                  if (target.paused) {
                    target.play();
                    showHud('▶  ' + formatTime(target.currentTime) + dur);
                  } else {
                    target.pause();
                    showHud('⏸  ' + formatTime(target.currentTime) + dur);
                  }
                  return 'toggled';
                }
                if (action === 'fast_forward') {
                  target.currentTime = Math.min(target.duration || (target.currentTime + 10), target.currentTime + 10);
                  showHud('⏩ +10s   ' + formatTime(target.currentTime) + dur);
                  return 'ff';
                }
                if (action === 'rewind') {
                  target.currentTime = Math.max(0, target.currentTime - 10);
                  showHud('⏪ -10s   ' + formatTime(target.currentTime) + dur);
                  return 'rw';
                }
                return 'unknown';
              }

              window.__streamFlowNav = {
                installed: true,
                ensureRing: ensureRing,
                hideRing: hideRing,
                resetFocus: resetFocus,
                move: move,
                activate: activate,
                mediaAction: mediaAction
              };

              ensureRing();
              optimizeOffscreenImages();
              recoverNearestFocus();
              return 'installed';
            })();
        """.trimIndent()
    }
}
