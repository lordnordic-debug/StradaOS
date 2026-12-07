package com.stradaos.launcher

/**
 * Colores del tema, en un solo sitio (antes eran estáticos de `Main`). Los cambia
 * `applyThemeNow`/`applyAccent` al entrar y al girar la pantalla; todas las demás clases los leen.
 */
internal object Theme {
    @JvmField var RED = 0xFFFE3211.toInt()   // color de acento (configurable)
    @JvmField var BG = 0xFF15171C.toInt()
    @JvmField var CARD = 0xFF1E2128.toInt()
    @JvmField var INNER = 0xFF262A33.toInt()
    @JvmField var BTN = 0xFF2A2E37.toInt()
    @JvmField var DOCK = 0xFF0D0E11.toInt()
    @JvmField var TEXT = 0xFFF2F3F5.toInt()
    @JvmField var MUTED = 0xFF8B9099.toInt()
    @JvmField var SOFT = 0xFFC5C8CE.toInt()
    @JvmField var CIRCLE = 0xFF23262E.toInt()
    @JvmField var ICON = 0xFFFFFFFF.toInt()
    @JvmField var LIGHT = false

    /** #86: modo del mapa (Ajustes → Mapa y clima → «Modo del mapa»); de fábrica igual que la interfaz. */
    @JvmField var MAP_LIGHT = false
    @JvmField var RED_DARK = 0xFF2A1416.toInt()

    /** Tamaño de la letra (2.19, Tinoyevski #18): multiplica todos los textos. 1 = el de siempre. */
    @JvmField var FONT = 1f
}
