package com.stradaos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock

/**
 * Pantallas TW / Topway (chips Unisoc UIS8581A, UIS7862…; app Bluetooth de fábrica `com.tw.bt`), 2.47.
 *
 * Su Bluetooth del celular va por un módulo aparte: Android no ve el AVRCP ni hay sesión multimedia. Lo que suena
 * solo lo sabe `com.tw.bt`, que lo cuenta así (decompilado de la versión TW_THEME_Dev.20240827, exportada con
 * el botón del Diagnóstico del reproductor):
 * - Si alguien manda `com.unisound.intent.action.GET_ID3_INFO`, responde
 *   `com.unisound.intent.action.SEND_ID3_INFO` (musicTitle, musicArtist, musicProgress, musicDuration en ms)
 *   y desde ahí repite ese aviso con cada canción y cada segundo de avance, hasta que su proceso se reinicia.
 * - Al conectar un celular manda `com.android.bt.connected`: se vuelve a pedir.
 * - Los botones van por el servicio de comandos del equipo (`com.tw.service.xt/.CommandService`, interfaz
 *   `com.tw.service.xt.aidl.ITWCommandAidl`): btPlayMusic = 23 (play/pausa), btPre = 24, btNext = 25, que
 *   la app Bluetooth atiende. Si ese servicio no está o no deja conectarse, quedan las teclas multimedia de siempre.
 */
object Tw {
    const val PKG = "com.tw.bt"
    const val GET_ID3 = "com.unisound.intent.action.GET_ID3_INFO"
    const val SEND_ID3 = "com.unisound.intent.action.SEND_ID3_INFO"
    const val BT_CONNECTED = "com.android.bt.connected"
    private const val XT_PKG = "com.tw.service.xt"
    private const val XT_CLS = "com.tw.service.xt.CommandService"
    private const val XT_IFACE = "com.tw.service.xt.aidl.ITWCommandAidl"

    /** Para el diagnóstico. */
    @JvmField
    var present = false

    @JvmField
    var asked = 0

    @JvmField
    var got = 0

    @JvmField
    var lastAt = 0L

    @JvmField
    var last = "ninguno"

    @JvmField
    var xt = "sin conectar"

    private var xtBinder: IBinder? = null
    private var binding = false

    @JvmStatic
    fun check(c: Context): Boolean {
        try {
            c.packageManager.getPackageInfo(PKG, 0)
            present = true
        } catch (e: Throwable) {
            present = false
        }
        return present
    }

    /** Le pide a com.tw.bt la canción (y que siga avisando). */
    @JvmStatic
    fun ask(c: Context) {
        if (!present) return
        try {
            val i = Intent(GET_ID3)
            i.setPackage(PKG)
            c.sendBroadcast(i)
            asked++
        } catch (ignored: Throwable) {
        }
    }

    @JvmStatic
    fun noteReceived(title: String?, artist: String?, pos: Long, dur: Long) {
        got++
        lastAt = SystemClock.elapsedRealtime()
        last = "«" + title + "» — " + artist + (if (pos >= 0) " · " + (pos / 1000) + "/" + (dur / 1000) + " s" else "")
    }

    @JvmStatic
    fun bind(c: Context) {
        if (!present || binding || xtBinder != null) return
        binding = true
        try {
            val i = Intent("com.tw.service.xt.CommandService.Bind")
            i.setClassName(XT_PKG, XT_CLS)
            if (!c.applicationContext.bindService(i, conn, Context.BIND_AUTO_CREATE)) {
                xt = "no disponible"
                binding = false
            }
        } catch (e: Throwable) {
            xt = "sin permiso"
            binding = false
        }
    }

    private val conn: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, s: IBinder?) {
            xtBinder = s
            binding = false
            xt = "conectado"
        }

        override fun onServiceDisconnected(n: ComponentName?) {
            xtBinder = null
            binding = false
            xt = "desconectado"
        }
    }

    /** which: 1 siguiente, -1 anterior, 0 play/pausa. false = no se pudo (se usan las teclas multimedia). */
    @JvmStatic
    fun command(c: Context, which: Int): Boolean {
        if (!present) return false
        val b = xtBinder
        if (b == null || !b.isBinderAlive) {
            xtBinder = null
            bind(c)
            return false
        }
        val d = Parcel.obtain()
        val r = Parcel.obtain()
        try {
            d.writeInterfaceToken(XT_IFACE)
            b.transact(if (which > 0) 25 else if (which < 0) 24 else 23, d, r, 0)
            r.readException()
            BtBridge.log("TW: botón " + (if (which > 0) "siguiente" else if (which < 0) "anterior" else "play/pausa") + " por el servicio del equipo")
            return true
        } catch (e: Throwable) {
            xt = "error " + e.javaClass.simpleName
            return false
        } finally {
            d.recycle()
            r.recycle()
        }
    }

    @JvmStatic
    fun report(): String {
        if (!present) return "Pantalla TW (com.tw.bt): no aplica"
        return "Pantalla TW (com.tw.bt): pedidos " + asked + " · avisos " + got +
            (if (lastAt > 0) ", el último hace " + ((SystemClock.elapsedRealtime() - lastAt) / 1000) + " s: " + last else "") +
            "\n  botones por el servicio del equipo: " + xt
    }
}
