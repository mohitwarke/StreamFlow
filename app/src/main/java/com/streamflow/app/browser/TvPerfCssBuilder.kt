package com.streamflow.app.browser

/**
 * Generates lightweight, Mali-470-safe CSS rules for Android TV WebView pages.
 *
 * Intentionally avoids `transform: none` globally because that breaks CSS modals,
 * sticky headers, carousels, and our own GPU-composited `#__streamflow_focus_ring`.
 */
object TvPerfCssBuilder {

    fun buildStyleRules(
        tvPerformanceMode: Boolean,
        aggressiveGpuSaver: Boolean,
        lowRenderMode: Boolean,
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
            tvPerformanceMode || lowRenderMode -> """
              '*, *::before, *::after {',
              '  backdrop-filter: none !important;',
              '  -webkit-backdrop-filter: none !important;',
              '  box-shadow: none !important;',
              '  animation-duration: 0.001ms !important;',
              '  transition-duration: 0.001ms !important;',
              '  scroll-behavior: auto !important;',
              '}',
            """.trimIndent()
            else -> ""
        }

        val lowRenderCss = if (lowRenderMode) {
            """
              'img { image-rendering: auto !important; }',
              'video[poster] { filter: none !important; }',
            """.trimIndent()
        } else {
            ""
        }

        // Apple TV-style crisp focus ring: GPU-composited translate3d, subtle micro-glide on capable TVs.
        val ringTransition = if (tvPerformanceMode && aggressiveGpuSaver) {
            "'  transition: none !important;',"
        } else {
            "'  transition: transform 90ms cubic-bezier(0.2, 0.8, 0.2, 1) !important;',"
        }

        return listOf(perfCss, lowRenderCss).filter { it.isNotBlank() }.joinToString("\n") + "\n" +
            """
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
              '  border: 3px solid #FFFFFF !important;',
              '  border-radius: 12px !important;',
              '  background: rgba(255, 255, 255, 0.14) !important;',
              '  box-sizing: border-box !important;',
              '  will-change: transform;',
              $ringTransition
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
              '  color: #FFFFFF !important;',
              '  border: 1px solid #0A84FF !important;',
              '  border-radius: 12px !important;',
              '  padding: 10px 20px !important;',
              '  font-family: sans-serif !important;',
              '  font-size: 18px !important;',
              '  font-weight: 600 !important;',
              '  display: none;',
              '}'
            """.trimIndent()
    }
}
