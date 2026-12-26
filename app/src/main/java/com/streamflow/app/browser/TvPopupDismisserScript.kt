package com.streamflow.app.browser

/**
 * Lightweight, throttled JavaScript popup/cookie-banner/overlay auto-dismisser.
 *
 * Unlike a naive `MutationObserver` that scans the whole DOM on every SPA update,
 * this runs once on inject, once after a short settle delay, and at most once per
 * 800 ms when an added element looks like a popup/consent overlay.
 */
object TvPopupDismisserScript {

    fun buildScript(enabled: Boolean): String {
        if (!enabled) {
            return "function dismissPopups() { return 0; } function schedulePopupSweep() {}"
        }
        return """
          // Suppress browser notification permission prompts on TV startup.
          try {
            if (window.Notification && typeof window.Notification.requestPermission === 'function') {
              window.Notification.requestPermission = function() { return Promise.resolve('denied'); };
            }
          } catch (e) {}

          var popupTimer = null;
          var POPUP_HINT_RE = /cookie|consent|gdpr|popup|pop-up|overlay|modal|notif|newsletter|push|subscribe|toast|ad-banner|advertisement/i;
          var POPUP_SELECTORS = [
            '[class*="cookie"]', '[id*="cookie"]',
            '[class*="consent"]', '[id*="consent"]',
            '[class*="gdpr"]', '[id*="gdpr"]',
            '[class*="newsletter"]', '[class*="ad-banner"]',
            '[class*="advertisement"]', '[class*="popup"]',
            '[class*="notification-prompt"]', '[class*="age-gate"]',
            '[class*="push-notif"]', '[id*="notif"]',
            '[class*="telegram"]', '[class*="discord-banner"]'
          ];
          var CLOSE_BTN_SELECTOR = [
            '[aria-label*="close" i]',
            '[aria-label*="dismiss" i]',
            '[aria-label*="accept" i]',
            'button[class*="close" i]',
            'button[class*="dismiss" i]',
            'button[class*="accept" i]',
            '.close', '.dismiss'
          ].join(',');

          function isSafeToDismiss(el) {
            if (!el || !el.isConnected) return false;
            // Never remove the page root, main content, navigation, video, or StreamFlow UI.
            var tag = el.tagName;
            if (tag === 'HTML' || tag === 'BODY' || tag === 'MAIN' || tag === 'VIDEO' || tag === 'NAV' || tag === 'HEADER') {
              return false;
            }
            if (el.id && el.id.indexOf('__streamflow_') === 0) return false;
            if (el.querySelector && el.querySelector('video, iframe[src], input[type="search"], input[name*="search" i]')) {
              return false;
            }
            // Protect movie detail modals (e.g. Flixer popup containing a Play/Watch button).
            if (el.querySelector && el.querySelector('[aria-label*="play" i], [title*="play" i], [class*="play-btn" i], [class*="watch-btn" i]')) {
              return false;
            }
            var btns = el.querySelectorAll ? el.querySelectorAll('a, button') : [];
            for (var b = 0; b < btns.length && b < 12; b++) {
              var txt = (btns[b].textContent || '').trim();
              if (txt.length > 0 && txt.length <= 24 && /^(play|watch|resume|stream)(\s+now)?$/i.test(txt)) {
                return false;
              }
            }
            return true;
          }

          function dismissPopups() {
            var vw = window.innerWidth || 1280;
            var vh = window.innerHeight || 720;
            var removed = 0;
            var seen = new Set();

            for (var s = 0; s < POPUP_SELECTORS.length; s++) {
              var nodes;
              try { nodes = document.querySelectorAll(POPUP_SELECTORS[s]); } catch (e) { continue; }
              for (var i = nodes.length - 1; i >= 0; i--) {
                var n = nodes[i];
                if (seen.has(n) || !isSafeToDismiss(n)) continue;
                seen.add(n);
                var r = n.getBoundingClientRect();
                if (r.width < 120 || r.height < 60) continue;
                var cs = window.getComputedStyle(n);
                if (!cs || cs.display === 'none' || cs.visibility === 'hidden') continue;

                var isFloating = (cs.position === 'fixed' || cs.position === 'sticky');
                var z = parseInt(cs.zIndex, 10);
                var isHighZ = !isNaN(z) && z >= 999;
                var coversLarge = (r.width > vw * 0.55 && r.height > vh * 0.35);

                if (!isFloating && !isHighZ && !coversLarge) continue;

                var closeBtn = n.querySelector(CLOSE_BTN_SELECTOR);
                if (closeBtn) {
                  try { closeBtn.click(); } catch (e) {}
                }
                if (n.isConnected && (isFloating || isHighZ || coversLarge)) {
                  try {
                    n.style.setProperty('display', 'none', 'important');
                    removed++;
                  } catch (e) {}
                }
              }
            }

            // Also unlock body scroll if a dismissed modal left overflow:hidden on body/html.
            if (removed > 0) {
              try {
                if (document.body && document.body.style.overflow === 'hidden') {
                  document.body.style.overflow = '';
                }
                if (document.documentElement && document.documentElement.style.overflow === 'hidden') {
                  document.documentElement.style.overflow = '';
                }
              } catch (e) {}
            }
            return removed;
          }

          function schedulePopupSweep(delayMs) {
            if (popupTimer) return;
            popupTimer = setTimeout(function() {
              popupTimer = null;
              dismissPopups();
            }, delayMs || 800);
          }

          function stripPrefetchLinks() {
            try {
              var links = document.querySelectorAll('link[rel="prefetch"], link[rel="prerender"]');
              for (var i = links.length - 1; i >= 0; i--) {
                links[i].parentNode && links[i].parentNode.removeChild(links[i]);
              }
            } catch (e) {}
          }
          stripPrefetchLinks();
        """.trimIndent()
    }
}
