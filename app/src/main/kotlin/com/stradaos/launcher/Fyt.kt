package com.stradaos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.RemoteException

/**
 * Pantallas FYT (UIS7862, UIS8581, SC9863…; app de sistema `com.syu.ms`).
 *
 * - **Luces del carro:** al encender las luces (cable ILL) la FYT pone `Settings.System car_mode = 1`
 *   (y baja el brillo); al apagarlas vuelve a 0. Se lee sin permisos.
 * - **Datos del carro:** `com.syu.ms` tiene un servicio Binder sin permisos (acción `com.syu.ms.toolkit`,
 *   AIDL `com.syu.ipc.IRemoteToolkit / IRemoteModule / IModuleCallback`). Módulo 0 (MAIN):
 *   código 114 = tensión de la batería medida por el MCU de la pantalla, en 0,1 V (no necesita caja CAN);
 *   código 40 = temperatura exterior `1000 + 10 × °C` (solo si la caja CAN la envía).
 *   Módulo 7 (CANBUS), código 1000 = tipo de caja CAN (16 bits bajos; 0 = sin caja).
 *
 * Probado en una EKIY T7 (UIS7862S, Android 10, ro.fyt.platform=6315) con caja XP Peugeot/Citroën (tipo 281):
 * 13,6–14,1 V con el motor encendido y 17,0 °C, iguales al tablero y a DuDu.
 * Sin lambdas ni APIs nuevas: compila y no hace nada en Android 4.1 ni en pantallas que no son FYT.
 */
class Fyt(c: Context, private val listener: Listener) : ServiceConnection {

    companion object {
        const val PKG = "com.syu.ms"
        const val CAR_MODE = "car_mode"

        private const val D_TOOLKIT = "com.syu.ipc.IRemoteToolkit"
        private const val D_MODULE = "com.syu.ipc.IRemoteModule"
        private const val D_CALLBACK = "com.syu.ipc.IModuleCallback"
        private const val M_MAIN = 0
        private const val M_CANBUS = 7
        private const val C_TEMP = 40
        private const val C_VOLT = 114
        private const val C_CANTYPE = 1000

        // ───────────────────────── detección ─────────────────────────

        private var detected: Boolean? = null
        private var plat = ""

        /** ¿Es una pantalla FYT? (app de sistema com.syu.ms o la propiedad ro.fyt.platform). Se calcula una vez. */
        @JvmStatic
        fun detect(c: Context): Boolean {
            val det = detected
            if (det != null) return det
            var d = false
            try {
                c.packageManager.getPackageInfo(PKG, 0)
                d = true
            } catch (ignored: Throwable) {
            }
            plat = prop("ro.fyt.platform")
            if (plat.isEmpty()) plat = prop("sys.fyt.platform")
            if (plat.isNotEmpty()) d = true
            detected = d
            return d
        }

        /** Plataforma FYT (p. ej. «6315» = UIS7862) o "" si no se sabe. */
        @JvmStatic
        fun platform(): String = plat

        private fun prop(key: String): String {
            try {
                val sp = Class.forName("android.os.SystemProperties")
                val v = sp.getMethod("get", String::class.java, String::class.java).invoke(null, key, "")
                return v?.toString()?.trim() ?: ""
            } catch (e: Throwable) {
                return ""
            }
        }

        /** Luces del carro: 1 encendidas, 0 apagadas, -1 si la pantalla no lo informa. */
        @JvmStatic
        fun lights(c: Context): Int {
            try {
                return android.provider.Settings.System.getInt(c.contentResolver, CAR_MODE, -1)
            } catch (e: Throwable) {
                return -1
            }
        }
    }

    // ───────────────────────── datos del carro (com.syu.ms) ─────────────────────────

    interface Listener {
        fun onCarData()
    }   // siempre en el hilo principal

    private val ctx: Context = c.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val cbMain = Callback(M_MAIN)
    private val cbCan = Callback(M_CANBUS)
    private var toolkit: IBinder? = null
    private var modMain: IBinder? = null
    private var modCan: IBinder? = null
    private var bound = false
    private var closed = false

    /** Tensión de la batería en décimas de voltio, o -1 si no llegó. */
    @Volatile
    @JvmField
    var voltDeci = -1

    /** Temperatura exterior en décimas de °C, o Integer.MIN_VALUE si no llegó (sin caja CAN no llega). */
    @Volatile
    @JvmField
    var tempDeci = Int.MIN_VALUE

    /** Tipo de caja CAN (0 = sin caja, -1 = no se sabe). */
    @Volatile
    @JvmField
    var canType = -1

    @Volatile
    @JvmField
    var state = "sin conectar"

    fun hasVolt(): Boolean = voltDeci > 0

    fun hasTemp(): Boolean = tempDeci != Int.MIN_VALUE

    private val death: IBinder.DeathRecipient = object : IBinder.DeathRecipient {
        override fun binderDied() {
            state = "com.syu.ms se reinició"
            main.postDelayed({ if (!closed) { stop(); start() } }, 3000)
        }
    }

    fun start() {
        closed = false
        var ok = false
        try {
            val i = Intent("com.syu.ms.toolkit")
            i.setPackage(PKG)
            ok = ctx.bindService(i, this, Context.BIND_AUTO_CREATE)
        } catch (ignored: Throwable) {
        }
        if (!ok) {
            try {
                ctx.unbindService(this)
            } catch (ignored: Throwable) {
            }
            try {
                val e = Intent()
                e.component = ComponentName(PKG, "app.ToolkitService")
                ok = ctx.bindService(e, this, Context.BIND_AUTO_CREATE)
            } catch (ignored: Throwable) {
            }
        }
        bound = ok
        state = if (ok) "conectando" else "no se encontró com.syu.ms"
    }

    fun stop() {
        closed = true
        main.removeCallbacksAndMessages(null)
        var mm: IBinder? = null
        var mc: IBinder? = null
        var tk: IBinder? = null
        synchronized(this) {
            mm = modMain
            mc = modCan
            tk = toolkit
            modMain = null
            modCan = null
            toolkit = null
        }
        val mMain = mm
        val mCan = mc
        val binder = tk
        if (mMain != null) {
            unregister(mMain, cbMain, C_TEMP)
            unregister(mMain, cbMain, C_VOLT)
        }
        if (mCan != null) unregister(mCan, cbCan, C_CANTYPE)
        if (binder != null) try {
            binder.unlinkToDeath(death, 0)
        } catch (ignored: Throwable) {
        }
        if (bound) {
            try {
                ctx.unbindService(this)
            } catch (ignored: Throwable) {
            }
            bound = false
        }
        state = "sin conectar"
    }

    override fun onServiceConnected(name: ComponentName?, service: IBinder) {
        try {
            service.linkToDeath(death, 0)
        } catch (ignored: Throwable) {
        }
        synchronized(this) { toolkit = service }
        val mm = module(service, M_MAIN)
        val mc = module(service, M_CANBUS)
        synchronized(this) {
            modMain = mm
            modCan = mc
        }
        if (mm != null) {
            register(mm, cbMain, C_VOLT)
            register(mm, cbMain, C_TEMP)
        }
        if (mc != null) register(mc, cbCan, C_CANTYPE)
        state = if (mm != null) "conectado" else "com.syu.ms no respondió"
        post()
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        synchronized(this) {
            toolkit = null
            modMain = null
            modCan = null
        }
        state = "desconectado"
        post()
    }

    private fun post() {
        main.post {
            try {
                if (!closed) listener.onCarData()
            } catch (e: Throwable) {
                Guard.log("FYT: " + e)
            }
        }
    }

    private fun onValue(module: Int, code: Int, v: IntArray?) {
        if (v == null || v.isEmpty()) return
        val x = v[0]
        if (module == M_MAIN && code == C_VOLT) {
            voltDeci = if (x >= 60 && x <= 200) x else -1          // 6–20 V; fuera de eso, dato inválido
        } else if (module == M_MAIN && code == C_TEMP) {
            tempDeci = if (x >= 500 && x <= 1700) x - 1000 else Int.MIN_VALUE   // −50…+70 °C
        } else if (module == M_CANBUS && code == C_CANTYPE) {
            canType = x and 0xFFFF
        } else return
        post()
    }

    // ───────────────────────── transacciones AIDL (a mano, sin stubs) ─────────────────────────

    private fun module(tk: IBinder, id: Int): IBinder? {
        val d = Parcel.obtain()
        val r = Parcel.obtain()
        try {
            d.writeInterfaceToken(D_TOOLKIT)
            d.writeInt(id)
            tk.transact(1, d, r, 0)
            r.readException()
            return r.readStrongBinder()
        } catch (e: Throwable) {
            return null
        } finally {
            d.recycle()
            r.recycle()
        }
    }

    private fun register(m: IBinder, cb: IBinder, code: Int) {
        val d = Parcel.obtain()
        try {
            d.writeInterfaceToken(D_MODULE)
            d.writeStrongBinder(cb)
            d.writeInt(code)
            d.writeInt(1)   // 1 = mandar también el valor actual
            m.transact(3, d, null, IBinder.FLAG_ONEWAY)
        } catch (ignored: Throwable) {
        } finally {
            d.recycle()
        }
    }

    private fun unregister(m: IBinder, cb: IBinder, code: Int) {
        val d = Parcel.obtain()
        try {
            d.writeInterfaceToken(D_MODULE)
            d.writeStrongBinder(cb)
            d.writeInt(code)
            m.transact(4, d, null, IBinder.FLAG_ONEWAY)
        } catch (ignored: Throwable) {
        } finally {
            d.recycle()
        }
    }

    private inner class Callback(private val module: Int) : Binder() {

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == Binder.INTERFACE_TRANSACTION) {
                reply?.writeString(D_CALLBACK)
                return true
            }
            if (code == 1) {
                try {
                    data.enforceInterface(D_CALLBACK)
                    val c = data.readInt()
                    val ints = data.createIntArray()
                    onValue(module, c, ints)
                } catch (ignored: Throwable) {
                }
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }
}
