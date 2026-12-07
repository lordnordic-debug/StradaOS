package com.stradaos.launcher

import android.graphics.Bitmap
import android.graphics.Canvas

/**
 * Temas premium (2.24): el tema en uso y sus colores. Main pide aquí los colores y el fondo, así Aurora y Cobalto
 * comparten la barra de arriba, «Solo mapa», las transiciones y la barra de apps.
 */
object Prem {
    @JvmField
    val IDS = arrayOf(Aurora.ID, Cobalto.ID, Faro.ID, Carbono.ID, Cards.ID, Cockpit.ID, Mirage.ID)

    @JvmField
    var style: String = Aurora.ID

    @JvmStatic
    fun known(id: String?): Boolean = Aurora.ID == id || Cobalto.ID == id || Faro.ID == id || Carbono.ID == id || Cards.ID == id || Cockpit.ID == id || Mirage.ID == id

    /** Temas premium que se regalan a todos (lanzamiento de la 2.24). Los que vengan después se desbloquean con una donación (Fase 3). */
    @JvmStatic
    fun free(id: String?): Boolean = Aurora.ID == id || Cobalto.ID == id

    /** Cuántos temas se desbloquean con donación. Con dos o más, la app ofrece sola el paquete de 8 USD por dos temas. */
    @JvmStatic
    fun paidCount(): Int {
        var n = 0
        for (id in IDS) if (!free(id)) n++
        return n
    }

    /** Solo para las pruebas en el emulador (gancho «paquete:1»): ver el paquete antes de que exista el segundo tema. */
    @JvmField
    var forceBundle = false

    @JvmStatic
    fun bundle(): Boolean = forceBundle || paidCount() >= 2

    @JvmStatic
    fun cob(): Boolean = Cobalto.ID == style

    @JvmStatic
    fun faro(): Boolean = Faro.ID == style

    @JvmStatic
    fun carb(): Boolean = Carbono.ID == style

    @JvmStatic
    fun cards(): Boolean = Cards.ID == style

    @JvmStatic
    fun cockpit(): Boolean = Cockpit.ID == style

    /** Mirage Glass (2.46): vidrio sobre un fondo elegido; no es de la familia Faro (arma todo con sus propias piezas). */
    @JvmStatic
    fun mirage(): Boolean = Mirage.ID == style

    /** Faro, Carbono, Premium Cards y Sport Cockpit comparten el mapa limpio y las piezas de las tarjetas. */
    @JvmStatic
    fun faroFam(): Boolean = faro() || carb() || cards() || cockpit()

    /** Solo Aurora tiene «Solo mapa» (Cobalto y Faro son fijos). */
    @JvmStatic
    fun mapOnlyOk(): Boolean = Aurora.ID == style

    @JvmStatic
    fun name(id: String?): String = if (Cobalto.ID == id) "Cobalto" else if (Faro.ID == id) "Faro" else if (Carbono.ID == id) "Carbono" else if (Cards.ID == id) "Premium Cards" else if (Cockpit.ID == id) "Sport Cockpit" else if (Mirage.ID == id) "Mirage Glass" else "Aurora"

    @JvmStatic
    fun desc(id: String?): String {
        if (Mirage.ID == id)
            return "Tarjetas de vidrio sobre el fondo de pantalla que elijas (9 incluidos o una imagen tuya). La ventana del celular de StradaOS Link va a un costado y, sin celular, muestra el mapa en vivo. La hora, el clima, el velocímetro en sus tres estilos y el reproductor con la carátula detrás del vidrio. Toca sostenido un espacio libre del fondo para cambiarlo."
        if (Cockpit.ID == id)
            return "Un tablero en píldora con tu color de acento: el velocímetro deportivo y el mapa redondos con el logo al medio, y la hora, el clima y la fecha en su pestaña. Desliza la píldora para agrandar el mapa o ver un video. Abajo, el reproductor con la carátula redonda y tus próximos mantenimientos (cámbialos de lado). La barra de apps va a un costado o abajo."
        if (Cards.ID == id)
            return "Tarjetas sobrias en tres columnas con tu color de acento: el reproductor alto con la carátula grande (se esconde hacia un lado y el mapa se agranda), el mapa con la ciudad, la hora en grande, el clima de los próximos días y el próximo mantenimiento con tres accesos a tus apps. La barra de apps va abajo o a un costado."
        if (Carbono.ID == id)
            return "Tarjetas limpias sobre un fondo carbón con textura y una luz suave desde abajo (o gris perla en claro). Tu vehículo en grande con el velocímetro y los dos mantenimientos más cercanos, el mapa con el reproductor y el clima flotando encima, y una barra de apps tipo píldora."
        if (Faro.ID == id)
            return "Fondo carbón (o perla en claro) con un haz de luz diagonal. A la izquierda, el velocímetro y un carro visto desde arriba que enciende los faros de noche; en el centro, el mapa integrado al fondo; a la derecha, el clima por horas y tus próximos mantenimientos, con el reproductor y la barra de apps debajo."
        return if (Cobalto.ID == id)
            "Azul noche en tres columnas: el mapa se difumina hasta el reproductor de carátula redonda, y tu vehículo muestra el velocímetro arriba, su foto en el medio y el mantenimiento abajo. La temperatura va sobre el mapa."
        else
            "Fondo con un arco de color difuminado y granulado, tarjetas translúcidas, la hora en grande con música, vehículo y clima arriba, el mapa a lo ancho y una barra tipo píldora. El botón «Solo mapa» agranda el mapa."
    }

    @JvmStatic
    fun base(l: Boolean): Int = if (mirage()) Mirage.base(l) else if (faroFam()) Faro.base(l) else if (cob()) Cobalto.base(l) else Aurora.base(l)

    @JvmStatic
    fun glass(l: Boolean): Int = if (faroFam()) Faro.glass(l) else if (cob()) Cobalto.glassTop(l) else Aurora.glass(l)

    @JvmStatic
    fun glassEdge(l: Boolean): Int = if (faroFam()) Faro.glassEdge(l) else if (cob()) Cobalto.glassEdge(l) else Aurora.glassEdge(l)

    @JvmStatic
    fun pill(l: Boolean): Int = if (faroFam()) Faro.pill(l) else if (cob()) Cobalto.pill(l) else Aurora.pill(l)

    @JvmStatic
    fun pillEdge(l: Boolean): Int = if (faroFam()) Faro.pillEdge(l) else if (cob()) Cobalto.pillEdge(l) else Aurora.pillEdge(l)

    @JvmStatic
    fun pillIcon(l: Boolean): Int = if (faroFam()) Faro.pillIcon(l) else if (cob()) Cobalto.pillIcon(l) else Aurora.pillIcon(l)

    @JvmStatic
    fun soft(l: Boolean): Int = if (faroFam()) Faro.soft(l) else if (cob()) Cobalto.soft(l) else Aurora.soft(l)

    @JvmStatic
    fun mapAlpha(l: Boolean): Float = if (faroFam()) Faro.mapAlpha(l) else if (cob()) Cobalto.mapAlpha(l) else Aurora.mapAlpha(l)

    private var cache: Bitmap? = null
    private var cacheKey: String? = null

    /** Fondo del tema en uso a media resolución, con grano; se guarda hasta que cambie el tamaño, el modo o el tema. */
    @JvmStatic
    fun background(w: Int, h: Int, light: Boolean, accent: Int): Bitmap? {
        if (mirage() && Mirage.app != null) {
            // Mirage Glass: el fondo elegido casi a resolución completa (es lo que más se ve) y su copia desenfocada
            val mk = "$style:${w}x$h:$light:${Mirage.key()}"
            val cch = cache
            if (cch != null && !cch.isRecycled && mk == cacheKey && Mirage.blur != null) return cch
            val mb = Mirage.background(Math.max(64, w), Math.max(64, h), light)
            cache = mb
            cacheKey = mk
            return mb
        }
        val bw = Math.max(64, w / 2)
        val bh = Math.max(64, h / 2)
        val key = "$style:${bw}x$bh:$light:$accent"
        val cch = cache
        if (cch != null && !cch.isRecycled && key == cacheKey) return cch
        val b: Bitmap = try {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        } catch (e: Throwable) {
            val one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            one.eraseColor(base(light))
            return one
        }
        val c = Canvas(b)
        if (cockpit()) Cockpit.paint(c, bw.toFloat(), bh.toFloat(), light, accent)
        else if (cards()) Cards.paint(c, bw.toFloat(), bh.toFloat(), light, accent)
        else if (carb()) Carbono.paint(c, bw.toFloat(), bh.toFloat(), light, accent)
        else if (faro()) Faro.paint(c, bw.toFloat(), bh.toFloat(), light, accent)
        else if (cob()) Cobalto.paint(c, bw.toFloat(), bh.toFloat(), light, accent)
        else Aurora.paint(c, bw.toFloat(), bh.toFloat(), light, accent)
        if (cockpit()) Aurora.grain(b, Cockpit.grain(light))
        else if (cards()) Aurora.grain(b, Cards.grain(light))
        else if (carb()) Carbono.texture(b, light)
        else if (faro()) Aurora.grain(b, Faro.grain(light)) else Aurora.grain(b, light)
        cache = b
        cacheKey = key
        return b
    }
}
