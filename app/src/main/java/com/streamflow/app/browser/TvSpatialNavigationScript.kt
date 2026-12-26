package com.streamflow.app.browser

/**
 * Adaptive, cursor-free JavaScript spatial navigation engine for Android TV WebView pages.
 *
 * Key design choices:
 * - Floating `position: fixed` focus ring (`z-index: 2147483647`) never clipped by `overflow: hidden`.
 * - Content-first 3-tier navigation (Tier 1: search inputs, movie/poster cards, video, play actions;
 *   Tier 2: regular links/buttons; Tier 3: small icon chrome < 48x48 or hidden/decorative controls).
 * - Cached candidate list invalidated on scroll (>60px), resize, SPA route change, or debounced DOM updates.
 * - Composes [TvPerfCssBuilder] and [TvPopupDismisserScript] to keep each module focused and maintainable.
 */
object TvSpatialNavigationScript {

    fun buildInjectionScript(
        tvPerformanceMode: Boolean,
        aggressiveGpuSaver: Boolean = false,
        lowRenderMode: Boolean = false,
        blockPopups: Boolean = true,
    ): String {
        val styleLines = TvPerfCssBuilder.buildStyleRules(
            tvPerformanceMode = tvPerformanceMode,
            aggressiveGpuSaver = aggressiveGpuSaver,
            lowRenderMode = lowRenderMode,
        )
        val popupScript = TvPopupDismisserScript.buildScript(enabled = blockPopups)

        return """
            (function() {
              if (window.__streamFlowNav && window.__streamFlowNav.installed) {
                window.__streamFlowNav.ensureRing();
                window.__streamFlowNav.invalidateCache();
                return 'already_installed';
              }

              var STYLE_ID = '__streamflow_tv_focus_style';
              if (!document.getElementById(STYLE_ID)) {
                var style = document.createElement('style');
                style.id = STYLE_ID;
                style.textContent = [
                  $styleLines
                ].join('\n');
                (document.head || document.documentElement).appendChild(style);
              }

              $popupScript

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
                'figure',
                '[class*="card"]',
                '[class*="movie"]',
                '[class*="poster"]',
                '[class*="tile"]',
                '[class*="thumb"]',
                '[class*="episode"]',
                '[class*="season"]',
                '[class*="server"]',
                '[class*="play"]',
                '[class*="cursor-pointer"]',
                '[contenteditable="true"]'
              ].join(',');

              var CONTENT_CLASS_RE = /poster|movie|show|series|film|anime|tile|thumb|card|episode|season|server|play|watch|start/i;
              var CHROME_CLASS_RE = /close|dismiss|cookie|consent|share|social|footer|copyright|theme|lang|telegram|discord|donate|login|signup/i;
              var PLAY_TEXT_RE = /^(play|watch|start|resume|stream|search|next\s*ep|episode)(\s+(now|movie|show|trailer))?$/i;

              var currentEl = null;
              var lastCenterX = (window.innerWidth || 1280) * 0.25;
              var lastCenterY = (window.innerHeight || 720) * 0.25;
              var ringEl = null;
              var hudEl = null;
              var hudTimer = null;
              var rafPending = false;
              var candidateCache = null;
              var cacheDirty = true;
              var lastScrollY = 0;
              var lastScrollX = 0;

              function invalidateCache() {
                cacheDirty = true;
              }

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
                ensureRing().style.display = 'none';
              }

              function resetFocus() {
                currentEl = null;
                cacheDirty = true;
                candidateCache = null;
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
                if (document.fullscreenElement || !currentEl || !currentEl.isConnected || currentEl.tagName === 'VIDEO') {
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

              window.addEventListener('scroll', function() {
                scheduleRingSync();
                var sy = window.scrollY || window.pageYOffset || 0;
                var sx = window.scrollX || window.pageXOffset || 0;
                if (Math.abs(sy - lastScrollY) > 60 || Math.abs(sx - lastScrollX) > 60) {
                  lastScrollY = sy;
                  lastScrollX = sx;
                  cacheDirty = true;
                }
              }, { passive: true, capture: true });

              window.addEventListener('resize', function() {
                scheduleRingSync();
                cacheDirty = true;
              }, { passive: true });

              function isVisibleQuick(el) {
                if (!el || !el.isConnected) return false;
                if (el.offsetWidth < 10 || el.offsetHeight < 10) return false;
                var r = el.getBoundingClientRect();
                return r.width >= 10 && r.height >= 10;
              }

              function isEditableInput(el) {
                if (!el || !el.tagName) return false;
                if (el.isContentEditable) return true;
                var tag = el.tagName;
                if (tag === 'TEXTAREA') return true;
                if (tag === 'INPUT') {
                  var t = (el.type || 'text').toLowerCase();
                  return t !== 'button' && t !== 'submit' && t !== 'reset' &&
                    t !== 'checkbox' && t !== 'radio' && t !== 'hidden' &&
                    t !== 'file' && t !== 'image' && t !== 'range';
                }
                return false;
              }

              function classifyTier(el, rect) {
                if (el.getAttribute('aria-hidden') === 'true' || el.getAttribute('role') === 'presentation') {
                  return 3;
                }
                if (isEditableInput(el) || el.tagName === 'VIDEO' || el.tagName === 'IFRAME') {
                  return 1;
                }
                var ariaLabel = (el.getAttribute('aria-label') || el.getAttribute('title') || '').toLowerCase();
                if (ariaLabel.indexOf('search') >= 0 || ariaLabel.indexOf('play') >= 0 || ariaLabel.indexOf('watch') >= 0) {
                  return 1;
                }
                var shortText = (el.textContent || '').trim();
                if (shortText.length > 0 && shortText.length <= 28 && PLAY_TEXT_RE.test(shortText)) {
                  return 1;
                }
                var cls = (typeof el.className === 'string' ? el.className : '');
                if (el.tagName === 'ARTICLE' || el.tagName === 'FIGURE') {
                  return 1;
                }
                if (el.querySelector && el.querySelector('img') && rect.width >= 64 && rect.height >= 64) {
                  return 1;
                }
                if (CONTENT_CLASS_RE.test(cls) && rect.width >= 44 && rect.height >= 32) {
                  return 1;
                }
                var inChromeContainer = el.closest && el.closest('footer, [role="contentinfo"]');
                if (inChromeContainer || CHROME_CLASS_RE.test(cls) || (rect.width < 48 && rect.height < 48)) {
                  return 3;
                }
                return 2;
              }

              function findActiveRoot() {
                var vw = window.innerWidth || 1280;
                var vh = window.innerHeight || 720;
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
                // Universal fallback for React/Tailwind/Svelte popups (e.g. flixer.gd) that render
                // a high-z-index position:fixed overlay without role="dialog".
                var fixedCandidates = document.querySelectorAll('div, section, aside');
                var topModal = null;
                var topZ = -1;
                for (var j = fixedCandidates.length - 1; j >= 0; j--) {
                  var el = fixedCandidates[j];
                  if (!el || (el.id && el.id.indexOf('__streamflow_') === 0)) continue;
                  var r = el.getBoundingClientRect();
                  if (r.width < vw * 0.28 || r.height < vh * 0.22) continue;
                  if (r.width > vw * 0.99 && r.height > vh * 0.99) {
                    // Full-screen backdrop: only treat as modal root if it holds interactive controls
                    // and doesn't wrap the whole app body.
                    if (el.parentElement === document.body && el.querySelectorAll('a, button').length > 25) continue;
                  }
                  var fcs = window.getComputedStyle(el);
                  if (!fcs || fcs.position !== 'fixed' || fcs.display === 'none' || fcs.visibility === 'hidden' || parseFloat(fcs.opacity) < 0.1) {
                    continue;
                  }
                  var z = parseInt(fcs.zIndex, 10);
                  if (isNaN(z) || z < 20) continue;
                  if (!el.querySelector('button, a[href], input, iframe')) continue;
                  if (z >= topZ) {
                    topZ = z;
                    topModal = el;
                  }
                }
                return topModal || document;
              }

              function findScrollContainer(el, axis) {
                var node = el && el.parentElement ? el.parentElement : null;
                while (node && node !== document.body && node !== document.documentElement) {
                  var cs = window.getComputedStyle(node);
                  if (cs) {
                    var ov = axis === 'y' ? cs.overflowY : cs.overflowX;
                    var overflows = axis === 'y'
                      ? node.scrollHeight > node.clientHeight + 12
                      : node.scrollWidth > node.clientWidth + 12;
                    if ((ov === 'auto' || ov === 'scroll' || ov === 'overlay') && overflows) {
                      return node;
                    }
                  }
                  node = node.parentElement;
                }
                if (axis === 'x') return null;
                var rootScroll = document.scrollingElement || document.documentElement || document.body;
                if (rootScroll && rootScroll.scrollHeight > rootScroll.clientHeight + 12) {
                  return rootScroll;
                }
                var mains = document.querySelectorAll('main, #root > div, #app > div, #__next > div');
                for (var i = 0; i < mains.length; i++) {
                  var mc = mains[i];
                  if (mc.scrollHeight > mc.clientHeight + 24) {
                    var mcs = window.getComputedStyle(mc);
                    if (mcs && (mcs.overflowY === 'auto' || mcs.overflowY === 'scroll' || mcs.overflowY === 'overlay')) {
                      return mc;
                    }
                  }
                }
                return rootScroll;
              }

              function isAtVerticalTop(el) {
                if ((window.scrollY || window.pageYOffset || 0) > 8) return false;
                var sc = findScrollContainer(el, 'y');
                return !(sc && sc.scrollTop > 8);
              }

              function scrollVerticalBy(el, deltaY) {
                var sc = findScrollContainer(el, 'y');
                if (sc && sc !== document.body && sc !== document.documentElement && sc !== document.scrollingElement) {
                  var before = sc.scrollTop;
                  sc.scrollTop = before + deltaY;
                  if (Math.abs(sc.scrollTop - before) > 2) return true;
                }
                var winBefore = window.scrollY || window.pageYOffset || 0;
                window.scrollBy(0, deltaY);
                return Math.abs((window.scrollY || window.pageYOffset || 0) - winBefore) > 2;
              }

              function findClickableCardForImage(img, vw, vh) {
                var best = img;
                var node = img.parentElement;
                for (var depth = 0; depth < 4 && node && node !== document.body; depth++) {
                  var tag = node.tagName;
                  if (tag === 'A' || tag === 'BUTTON') return node;
                  var r = node.getBoundingClientRect();
                  if (r.width > vw * 0.65 || r.height > vh * 0.75) break;
                  var cs = window.getComputedStyle(node);
                  if (cs && cs.cursor === 'pointer') {
                    best = node;
                  } else if (node.getAttribute('role') === 'button' || node.getAttribute('role') === 'link' ||
                             node.hasAttribute('tabindex') || node.hasAttribute('onclick')) {
                    best = node;
                  }
                  node = node.parentElement;
                }
                return best;
              }

              function collectCandidates() {
                var vw = window.innerWidth || 1280;
                var vh = window.innerHeight || 720;
                var minY = -vh * 0.45;
                var maxY = vh * 1.45;
                var minX = -vw * 0.40;
                var maxX = vw * 1.40;
                var root = findActiveRoot();
                var seen = new Set();
                var rawList = [];

                function addNode(el) {
                  if (!el || seen.has(el)) return;
                  if (el.offsetWidth < 12 || el.offsetHeight < 12) return;
                  var r = el.getBoundingClientRect();
                  if (r.width < 12 || r.height < 12) return;
                  if (r.width > vw * 0.94 && r.height > vh * 0.82 && el.tagName !== 'VIDEO') return;
                  if (r.bottom < minY || r.top > maxY || r.right < minX || r.left > maxX) return;
                  seen.add(el);
                  rawList.push({ el: el, rect: r, area: r.width * r.height, tier: classifyTier(el, r) });
                }

                var semantic = root.querySelectorAll(SEMANTIC_SELECTOR);
                for (var i = 0; i < semantic.length; i++) addNode(semantic[i]);

                var adaptive = root.querySelectorAll(ADAPTIVE_CARD_SELECTOR);
                for (var j = 0; j < adaptive.length; j++) {
                  var node = adaptive[j];
                  if (!node.querySelector('a[href], button, input, textarea')) {
                    addNode(node);
                  }
                }

                var imgs = root.querySelectorAll('img');
                for (var p = 0; p < imgs.length; p++) {
                  var img = imgs[p];
                  if (img.offsetWidth < 48 || img.offsetHeight < 48) continue;
                  var ir = img.getBoundingClientRect();
                  if (ir.width < 48 || ir.height < 48) continue;
                  if (ir.width > vw * 0.85 && ir.height > vh * 0.72) continue;
                  if (ir.bottom < minY || ir.top > maxY || ir.right < minX || ir.left > maxX) continue;
                  var cardEl = findClickableCardForImage(img, vw, vh);
                  if (cardEl && !seen.has(cardEl)) addNode(cardEl);
                }

                function isSemanticPrimary(el) {
                  var tag = el.tagName;
                  return tag === 'A' || tag === 'BUTTON' || tag === 'INPUT' ||
                    tag === 'SELECT' || tag === 'TEXTAREA' || tag === 'VIDEO';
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
                      var preferNew = (item.tier < prev.tier) ||
                        (item.tier === prev.tier && isSemanticPrimary(item.el) && !isSemanticPrimary(prev.el));
                      if (preferNew) filtered[m] = item;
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

              function getCandidates() {
                if (cacheDirty || !candidateCache) {
                  candidateCache = collectCandidates();
                  cacheDirty = false;
                }
                return candidateCache;
              }

              function optimizeOffscreenImages() {
                var imgs = document.querySelectorAll('img:not([loading])');
                var vh = window.innerHeight || 720;
                for (var i = 0; i < imgs.length; i++) {
                  var r = imgs[i].getBoundingClientRect();
                  if (r.top > vh * 1.2) imgs[i].loading = 'lazy';
                  imgs[i].decoding = 'async';
                }
              }

              function setFocus(el, direction) {
                currentEl = el;
                if (!el) {
                  updateRing();
                  return;
                }
                try { el.focus({ preventScroll: true }); } catch (e) {}
                var vw = window.innerWidth || 1280;
                var vh = window.innerHeight || 720;
                var r = el.getBoundingClientRect();
                var needsVertical = r.top < vh * 0.12 || r.bottom > vh * 0.88;
                var needsHorizontal = r.left < vw * 0.05 || r.right > vw * 0.95;
                if (needsVertical || needsHorizontal) {
                  var blockMode = needsVertical ? 'center' : 'nearest';
                  var inlineMode = (direction === 'left' || direction === 'right') && needsHorizontal
                    ? 'center'
                    : 'nearest';
                  try {
                    el.scrollIntoView({ behavior: 'auto', block: blockMode, inline: inlineMode });
                  } catch (e) {
                    try { el.scrollIntoView(false); } catch (e2) {}
                  }
                }
                updateRing();
              }

              function recoverNearestFocus() {
                var candidates = getCandidates();
                if (candidates.length === 0) {
                  setFocus(null);
                  return null;
                }
                var vw = window.innerWidth || 1280;
                var vh = window.innerHeight || 720;
                // Prefer Tier 1 content/search when landing on a page.
                for (var maxTier = 1; maxTier <= 3; maxTier++) {
                  var best = null;
                  var bestDist = Infinity;
                  for (var i = 0; i < candidates.length; i++) {
                    var c = candidates[i];
                    if (c.tier > maxTier) continue;
                    var r = c.rect;
                    if (r.bottom < 0 || r.top > vh || r.right < 0 || r.left > vw) continue;
                    var dist = Math.hypot(r.left + r.width / 2 - lastCenterX, r.top + r.height / 2 - lastCenterY);
                    if (dist < bestDist) {
                      bestDist = dist;
                      best = c.el;
                    }
                  }
                  if (best) {
                    setFocus(best);
                    return currentEl;
                  }
                }
                setFocus(candidates[0].el);
                return currentEl;
              }

              function findBestInDirection(direction, candidates, origin, weight, strictAxis) {
                var ox = origin.left + origin.width / 2;
                var oy = origin.top + origin.height / 2;
                var minDy = Math.min(origin.height * 0.35, 22);
                var minDx = Math.min(origin.width * 0.35, 22);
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
                    var belowTop = r.bottom <= origin.top + 10;
                    if (!belowTop && dy >= -minDy) continue;
                    primary = belowTop ? Math.max(1, origin.top - r.bottom) : -dy;
                    var hOvU = Math.max(0, Math.min(origin.right, r.right) - Math.max(origin.left, r.left));
                    secondary = hOvU > 0 ? Math.abs(dx) * 0.25 : Math.abs(dx);
                    if (strictAxis && hOvU <= 0 && Math.abs(dx) > Math.max(origin.width, r.width) * 1.6) continue;
                  } else if (direction === 'down') {
                    var aboveBottom = r.top >= origin.bottom - 10;
                    if (!aboveBottom && dy <= minDy) continue;
                    primary = aboveBottom ? Math.max(1, r.top - origin.bottom) : dy;
                    var hOvD = Math.max(0, Math.min(origin.right, r.right) - Math.max(origin.left, r.left));
                    secondary = hOvD > 0 ? Math.abs(dx) * 0.25 : Math.abs(dx);
                    if (strictAxis && hOvD <= 0 && Math.abs(dx) > Math.max(origin.width, r.width) * 1.6) continue;
                  } else if (direction === 'left') {
                    var leftOfOrigin = r.right <= origin.left + 10;
                    if (!leftOfOrigin && dx >= -minDx) continue;
                    primary = leftOfOrigin ? Math.max(1, origin.left - r.right) : -dx;
                    var vOvL = Math.max(0, Math.min(origin.bottom, r.bottom) - Math.max(origin.top, r.top));
                    secondary = vOvL > 0 ? Math.abs(dy) * 0.25 : Math.abs(dy);
                    if (strictAxis && vOvL <= 0) continue;
                  } else if (direction === 'right') {
                    var rightOfOrigin = r.left >= origin.right - 10;
                    if (!rightOfOrigin && dx <= minDx) continue;
                    primary = rightOfOrigin ? Math.max(1, r.left - origin.right) : dx;
                    var vOvR = Math.max(0, Math.min(origin.bottom, r.bottom) - Math.max(origin.top, r.top));
                    secondary = vOvR > 0 ? Math.abs(dy) * 0.25 : Math.abs(dy);
                    if (strictAxis && vOvR <= 0) continue;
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

              function findTieredBest(direction, candidates, origin) {
                var tier1 = [];
                var tier12 = [];
                for (var i = 0; i < candidates.length; i++) {
                  var c = candidates[i];
                  if (c.tier === 1) tier1.push(c);
                  if (c.tier <= 2) tier12.push(c);
                }
                return findBestInDirection(direction, tier1, origin, 2.0, true)
                  || findBestInDirection(direction, tier1, origin, 1.3, false)
                  || findBestInDirection(direction, tier12, origin, 2.2, true)
                  || findBestInDirection(direction, tier12, origin, 1.4, false)
                  || findBestInDirection(direction, candidates, origin, 2.2, true)
                  || findBestInDirection(direction, candidates, origin, 1.4, false);
              }

              function move(direction) {
                ensureRing();
                if ((document.fullscreenElement || (currentEl && currentEl.tagName === 'VIDEO')) &&
                    (direction === 'left' || direction === 'right')) {
                  hideRing();
                  mediaAction(direction === 'right' ? 'fast_forward' : 'rewind');
                  return 'video_seeked';
                }

                if (!isVisibleQuick(currentEl)) {
                  var recovered = recoverNearestFocus();
                  return recovered ? 'recovered' : (direction === 'up' && isAtVerticalTop(null) ? 'at_top' : 'none');
                }

                var origin = currentEl.getBoundingClientRect();
                var candidates = getCandidates();
                var best = findTieredBest(direction, candidates, origin);

                if (best) {
                  setFocus(best, direction);
                  return 'moved';
                }

                if (direction === 'up' && isAtVerticalTop(currentEl)) {
                  return 'at_top';
                }
                if (direction === 'down') {
                  var stepDown = Math.round((window.innerHeight || 720) * 0.38);
                  if (scrollVerticalBy(currentEl, stepDown)) {
                    cacheDirty = true;
                    var afterDown = findTieredBest('down', getCandidates(), currentEl.getBoundingClientRect());
                    if (afterDown) setFocus(afterDown, 'down'); else updateRing();
                    return 'scrolled';
                  }
                }
                if (direction === 'up') {
                  var stepUp = Math.round((window.innerHeight || 720) * 0.38);
                  if (scrollVerticalBy(currentEl, -stepUp)) {
                    cacheDirty = true;
                    var afterUp = findTieredBest('up', getCandidates(), currentEl.getBoundingClientRect());
                    if (afterUp) setFocus(afterUp, 'up'); else updateRing();
                    return 'scrolled';
                  }
                  return 'at_top';
                }
                if (direction === 'right' || direction === 'left') {
                  var hScroll = findScrollContainer(currentEl, 'x');
                  if (hScroll) {
                    var hStep = Math.round(hScroll.clientWidth * 0.45) * (direction === 'right' ? 1 : -1);
                    var beforeX = hScroll.scrollLeft;
                    hScroll.scrollLeft = beforeX + hStep;
                    if (Math.abs(hScroll.scrollLeft - beforeX) > 2) {
                      cacheDirty = true;
                      var afterH = findTieredBest(direction, getCandidates(), currentEl.getBoundingClientRect());
                      if (afterH) setFocus(afterH, direction); else updateRing();
                      return 'scrolled';
                    }
                  }
                }
                updateRing();
                return 'edge';
              }

              function focusEditableResult(inputEl) {
                try {
                  inputEl.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'nearest' });
                } catch (e) {}
                try { inputEl.focus(); } catch (e) {}
                try { inputEl.click(); } catch (e) {}
                currentEl = inputEl;
                updateRing();
                var r = inputEl.getBoundingClientRect();
                var cx = Math.round(r.left + r.width / 2);
                var cy = Math.round(r.top + r.height / 2);
                return 'input_focused:' + cx + ':' + cy;
              }

              function activate() {
                if (!isVisibleQuick(currentEl)) recoverNearestFocus();
                if (!currentEl) return 'none';
                if (currentEl.tagName === 'VIDEO') {
                  if (currentEl.paused) currentEl.play(); else currentEl.pause();
                  return 'video_toggled';
                }
                if (isEditableInput(currentEl)) {
                  return focusEditableResult(currentEl);
                }
                var nestedInput = currentEl.querySelector && currentEl.querySelector(
                  'input:not([type="hidden"]):not([type="submit"]):not([type="button"]):not([type="checkbox"]):not([type="radio"]), textarea, [contenteditable="true"]'
                );
                if (nestedInput && isVisibleQuick(nestedInput)) {
                  return focusEditableResult(nestedInput);
                }
                var prevRoot = findActiveRoot();
                var clickTarget = currentEl;
                try {
                  if (typeof PointerEvent === 'function') {
                    clickTarget.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, view: window }));
                  }
                  clickTarget.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window }));
                  if (typeof PointerEvent === 'function') {
                    clickTarget.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, view: window }));
                  }
                  clickTarget.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window }));
                  if (typeof clickTarget.click === 'function') {
                    clickTarget.click();
                  } else {
                    clickTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                  }
                } catch (e) {
                  try { clickTarget.click(); } catch (e2) {}
                }
                cacheDirty = true;
                if (isEditableInput(document.activeElement)) {
                  return focusEditableResult(document.activeElement);
                }
                // After clicking a card on SPA sites (e.g. flixer.gd), if a modal opened,
                // automatically jump focus into the modal's Play/Watch button.
                setTimeout(function() {
                  cacheDirty = true;
                  var nextRoot = findActiveRoot();
                  if (nextRoot && nextRoot !== document && nextRoot !== prevRoot) {
                    var items = getCandidates();
                    var playItem = null;
                    for (var i = 0; i < items.length; i++) {
                      var t = (items[i].el.textContent || '').trim();
                      var lb = (items[i].el.getAttribute('aria-label') || items[i].el.getAttribute('title') || '').toLowerCase();
                      if ((t.length > 0 && t.length <= 28 && PLAY_TEXT_RE.test(t)) || lb.indexOf('play') >= 0 || lb.indexOf('watch') >= 0) {
                        playItem = items[i].el;
                        break;
                      }
                    }
                    setFocus(playItem || (items[0] && items[0].el) || null);
                  }
                }, 220);
                return 'clicked';
              }

              function mediaAction(action) {
                var videos = document.querySelectorAll('video');
                var target = null;
                for (var i = 0; i < videos.length; i++) {
                  if (!videos[i].paused) { target = videos[i]; break; }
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

              // Throttled observer: invalidates cache and schedules popup sweep at most once per 800ms.
              try {
                var moTimer = null;
                var observer = new MutationObserver(function(mutations) {
                  var sawPopup = false;
                  var sawElement = false;
                  for (var i = 0; i < mutations.length; i++) {
                    var added = mutations[i].addedNodes;
                    for (var j = 0; j < added.length; j++) {
                      var node = added[j];
                      if (node.nodeType === 1) {
                        sawElement = true;
                        var hay = ((typeof node.className === 'string' ? node.className : '') + ' ' + (node.id || ''));
                        if (hay.length > 1 && /cookie|consent|gdpr|popup|overlay|modal|notif|newsletter|ad-banner/i.test(hay)) {
                          sawPopup = true;
                        }
                      }
                    }
                  }
                  if (sawElement && !moTimer) {
                    moTimer = setTimeout(function() {
                      moTimer = null;
                      cacheDirty = true;
                    }, 350);
                  }
                  if (sawPopup) schedulePopupSweep(800);
                });
                observer.observe(document.documentElement || document.body, {
                  childList: true, subtree: true
                });
              } catch (e) {}

              window.__streamFlowNav = {
                installed: true,
                ensureRing: ensureRing,
                hideRing: hideRing,
                resetFocus: resetFocus,
                invalidateCache: invalidateCache,
                move: move,
                activate: activate,
                mediaAction: mediaAction
              };

              dismissPopups();
              schedulePopupSweep(250);
              schedulePopupSweep(1500);
              ensureRing();
              optimizeOffscreenImages();
              recoverNearestFocus();
              return 'installed';
            })();
        """.trimIndent()
    }
}
