package com.stradaos.launcher

import android.app.Activity
import android.content.Context

/**
 * GitHub version: no Google billing (paid themes are unlocked with Ko-fi and STRD codes, see Lic).
 * It exists only so Main compiles the same in both versions; it is never called (everything is behind Canal.PLAY).
 * The Play one is in src/play/kotlin/…/Pay.kt.
 */
object Pay {
    const val OK = 0
    const val CANCEL = 1
    const val PENDING = 2
    const val UNAVAILABLE = 3
    const val ERROR = 4
    const val NOT_FOR_SALE = 5
    const val NET = 6

    interface Cb {
        fun done(code: Int)
    }

    @JvmField
    var lastDebug = ""

    @JvmStatic
    fun owns(c: Context, theme: String): Boolean = false

    @JvmStatic
    fun pending(c: Context, theme: String): Boolean = false

    @JvmStatic
    fun ownedCount(c: Context): Int = 0

    @JvmStatic
    fun init(c: Context, changed: Runnable?) {
    }

    @JvmStatic
    fun end() {
    }

    @JvmStatic
    fun prices(c: Context, cb: Cb?) {
        cb?.done(UNAVAILABLE)
    }

    @JvmStatic
    fun price(theme: String): String? = null

    @JvmStatic
    fun forSale(theme: String): Boolean = false

    @JvmStatic
    fun buy(a: Activity, theme: String, cb: Cb?) {
        cb?.done(UNAVAILABLE)
    }

    @JvmStatic
    fun refresh(c: Context, cb: Cb?) {
        cb?.done(UNAVAILABLE)
    }
}
