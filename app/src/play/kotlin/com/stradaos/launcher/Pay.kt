package com.stradaos.launcher

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.UnfetchedProduct
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Google Play billing for the paid themes (P4). It exists only in the Play version (src/play); the GitHub
 * one uses src/github/kotlin/…/Pay.kt, which does nothing, and keeps using Ko-fi and STRD codes.
 *
 * Each paid theme is a one-time product in Play Console with the ID «tema_<theme id>» (tema_faro,
 * tema_carbono, tema_cards, tema_cockpit, tema_mirage), 5 USD each. The purchase stays in the Google
 * account: it works on every head unit and phone with that account and comes back after reinstalling
 * («Restore purchases»).
 *
 * Bought themes are stored in the preferences («play_owned») so they work without internet; every time Play
 * answers they are replaced by what Play says (a refund removes the theme). Purchases are acknowledged as
 * soon as they arrive: otherwise Google refunds them after 3 days. Pending payments (cash, for example): the
 * theme unlocks only when Google confirms the payment. All library responses arrive on the main thread.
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

    // Llave pública de licencias de la app en Play Console (Monetizar → Configuración de monetización). Es pública:
    // con ella se revisa la firma de cada compra (copiada de Play Console el 7 dic. 2026).
    private const val PLAY_KEY =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuG+z2wudJPLJS87L7mAIXFXSokI7S4Fg" +
            "2biFHK76//1cqK1GaNIY0MVU8ZmdqTMrUmCPcBOXhQmS3YAQQjE1Nrw3O45nC9wyxqkGmT8tLlcL" +
            "nn5A23KOsERLvzRIADiAugqkq4AMCvw4yfL6KJzVu0vXCPmyM+kqIzAOUTdcNjIEFCslb0G2s5nK" +
            "2RcZVNPr60Y5BdkL2vUh5GROCKfWsfKWMuIr0/avlijWrGKdZJiprDBNVRZQXjBls1fME180netM" +
            "/OLjksGLYzEpJ9yvhCWPlcF1RjWPTVt9njE43LGTM6jNqIaAplKBgrucY/i9Ukckw3s3wBFJG4hix6hqBwIDAQAB"

    private const val PREF_OWNED = "play_owned"
    private const val PREF_PENDING = "play_pending"
    private val H = Handler(Looper.getMainLooper())

    private var client: BillingClient? = null
    private var ready = false
    private var connecting = false
    private val waiting = ArrayList<Runnable>()
    private val failWaiting = ArrayList<Cb>()
    private val details = HashMap<String, ProductDetails>()
    private val notForSale = HashSet<String>()
    private var prefs: SharedPreferences? = null
    private var buying: String? = null
    private var buyCb: Cb? = null
    private var onChange: Runnable? = null

    @JvmField
    var lastDebug = ""

    private fun product(theme: String): String = "tema_$theme"

    private fun theme(product: String?): String? {
        if (product == null || !product.startsWith("tema_")) return null
        val t = product.substring(5)
        return if (Prem.known(t) && !Prem.free(t)) t else null
    }

    private fun paid(): List<String> {
        val l = ArrayList<String>()
        for (id in Prem.IDS) if (!Prem.free(id)) l.add(id)
        return l
    }

    // ── Stored state (works without internet) ──

    private fun p(c: Context?): SharedPreferences {
        if (prefs == null) {
            prefs = c!!.applicationContext.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        }
        return prefs!!
    }

    private fun read(c: Context?, key: String): HashSet<String> {
        val s = HashSet<String>()
        for (t in p(c).getString(key, "")!!.split(",")) if (t.isNotEmpty()) s.add(t)
        return s
    }

    private fun write(c: Context?, key: String, s: HashSet<String>) {
        val b = StringBuilder()
        for (t in s) {
            if (b.isNotEmpty()) b.append(',')
            b.append(t)
        }
        p(c).edit().putString(key, b.toString()).apply()
    }

    @JvmStatic
    fun owns(c: Context, theme: String): Boolean = read(c, PREF_OWNED).contains(theme)

    @JvmStatic
    fun pending(c: Context, theme: String): Boolean = read(c, PREF_PENDING).contains(theme)

    @JvmStatic
    fun ownedCount(c: Context): Int = read(c, PREF_OWNED).size

    // ── Connection ──

    /** On opening StradaOS: connects to Play and reviews the purchases. onChange runs if a bought theme changed. */
    @JvmStatic
    fun init(c: Context, changed: Runnable?) {
        onChange = changed
        p(c)
        connect(c, Runnable { refresh(c, null) }, null)
    }

    @JvmStatic
    fun end() {
        onChange = null
        // the client stays alive: it belongs to the application (app context), not to the activity
    }

    private fun connect(c: Context?, then: Runnable?, fail: Cb?) {
        var bc = client
        if (bc == null) {
            bc = BillingClient.newBuilder(c!!.applicationContext)
                .setListener { r, list -> updated(r, list) }
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build()
            client = bc
        }
        if (ready && bc.isReady) {
            then?.run()
            return
        }
        if (then != null) waiting.add(then)
        if (fail != null) failWaiting.add(fail)
        if (connecting) return
        connecting = true
        try {
            bc.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(r: BillingResult) {
                    connecting = false
                    ready = r.responseCode == BillingClient.BillingResponseCode.OK
                    lastDebug = r.responseCode.toString() + " " + r.debugMessage
                    val ok = ArrayList(waiting)
                    val ko = ArrayList(failWaiting)
                    waiting.clear()
                    failWaiting.clear()
                    if (ready) for (x in ok) safe(x) else for (x in ko) done(x, code(r))
                }

                override fun onBillingServiceDisconnected() {
                    connecting = false
                    ready = false
                }
            })
        } catch (_: Throwable) {
            connecting = false
            val ko = ArrayList(failWaiting)
            waiting.clear()
            failWaiting.clear()
            for (x in ko) done(x, UNAVAILABLE)
        }
    }

    private fun safe(r: Runnable) {
        try {
            r.run()
        } catch (_: Throwable) {
        }
    }

    private fun done(cb: Cb?, code: Int) {
        if (cb != null) try {
            cb.done(code)
        } catch (_: Throwable) {
        }
    }

    private fun code(r: BillingResult): Int = when (r.responseCode) {
        BillingClient.BillingResponseCode.OK -> OK
        BillingClient.BillingResponseCode.USER_CANCELED -> CANCEL
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> NOT_FOR_SALE
        BillingClient.BillingResponseCode.NETWORK_ERROR,
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> NET
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> UNAVAILABLE
        else -> ERROR
    }

    // ── Prices ──

    /** Asks Play for the theme prices (in the person's currency). cb: OK if at least one arrived. */
    @JvmStatic
    fun prices(c: Context, cb: Cb?) {
        connect(c, Runnable {
            val list = ArrayList<QueryProductDetailsParams.Product>()
            for (id in paid()) {
                list.add(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(product(id))
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            }
            client?.queryProductDetailsAsync(
                QueryProductDetailsParams.newBuilder().setProductList(list).build()
            ) { r, res ->
                H.post {
                    lastDebug = r.responseCode.toString() + " " + r.debugMessage
                    if (r.responseCode != BillingClient.BillingResponseCode.OK) {
                        done(cb, code(r))
                        return@post
                    }
                    val got = res.productDetailsList
                    notForSale.clear()
                    for (id in paid()) notForSale.add(id)
                    if (got != null) for (d in got) {
                        val t = theme(d.productId)
                        if (t == null) continue
                        details[t] = d
                        notForSale.remove(t)
                    }
                    if (details.isEmpty()) {
                        // Why they did not arrive (Billing 8+): 3 = does not exist for this package/account, 4 = no valid purchase option, 2 = invalid ID.
                        val sb = StringBuilder("0 · ").append(c.packageName)
                        try {
                            val miss: List<UnfetchedProduct>? = res.unfetchedProductList
                            if (miss != null) for (u in miss) sb.append(" · ").append(u.productId).append('=').append(u.statusCode)
                        } catch (ignored: Throwable) {
                        }
                        lastDebug = sb.toString()
                    }
                    done(cb, if (details.isEmpty()) NOT_FOR_SALE else OK)
                }
            }
        }, cb)
    }

    /** Theme price as Play shows it («US$ 4.99», «$ 19.900»), or null if it has not arrived yet. */
    @JvmStatic
    fun price(theme: String): String? {
        val d = details[theme] ?: return null
        val o = d.oneTimePurchaseOfferDetails ?: return null
        return o.formattedPrice
    }

    @JvmStatic
    fun forSale(theme: String): Boolean = details.containsKey(theme) && !notForSale.contains(theme)

    // ── Buy ──

    @JvmStatic
    fun buy(a: Activity, theme: String, cb: Cb?) {
        connect(a, Runnable {
            if (details[theme] == null) {
                prices(a, object : Cb {
                    override fun done(code: Int) {
                        if (details.containsKey(theme)) launch(a, theme, cb)
                        else done(cb, if (code == OK) NOT_FOR_SALE else code)
                    }
                })
                return@Runnable
            }
            launch(a, theme, cb)
        }, cb)
    }

    private fun launch(a: Activity, theme: String, cb: Cb?) {
        val d = details[theme] ?: return
        val pb = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d)
        val o = d.oneTimePurchaseOfferDetails
        val tok = o?.offerToken
        if (!tok.isNullOrEmpty()) pb.setOfferToken(tok)
        val list = ArrayList<BillingFlowParams.ProductDetailsParams>()
        list.add(pb.build())
        buying = theme
        buyCb = cb
        val r: BillingResult
        try {
            r = client!!.launchBillingFlow(
                a,
                BillingFlowParams.newBuilder().setProductDetailsParamsList(list).build()
            )
        } catch (_: Throwable) {
            buying = null
            buyCb = null
            done(cb, ERROR)
            return
        }
        lastDebug = r.responseCode.toString() + " " + r.debugMessage
        if (r.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            buying = null
            buyCb = null
            refresh(a, cb)
        } else if (r.responseCode != BillingClient.BillingResponseCode.OK) {
            buying = null
            buyCb = null
            done(cb, code(r))
        }
        // OK: the Google window is open; the response arrives in updated()
    }

    private fun updated(r: BillingResult, list: List<Purchase>?) {
        val t = buying
        val cb = buyCb
        buying = null
        buyCb = null
        lastDebug = r.responseCode.toString() + " " + r.debugMessage
        val rc = r.responseCode
        if (rc == BillingClient.BillingResponseCode.OK && list != null) {
            handle(list, false)
            val out = if (t != null) {
                if (prefs != null && read(null, PREF_OWNED).contains(t)) OK
                else if (prefs != null && read(null, PREF_PENDING).contains(t)) PENDING
                else ERROR
            } else OK
            done(cb, out)
        } else if (rc == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            if (prefs != null) refresh(null, cb) else done(cb, OK)
        } else {
            done(cb, code(r))
        }
    }

    // ── Restore / review purchases ──

    /** Asks Play which themes this account has. cb: OK (with Play's data already stored) or the error. */
    @JvmStatic
    fun refresh(c: Context?, cb: Cb?) {
        if (c != null) p(c)
        val ctx = c
        if (ctx == null && client == null) {
            done(cb, UNAVAILABLE)
            return
        }
        val q = Runnable {
            client?.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            ) { r, list ->
                H.post {
                    lastDebug = r.responseCode.toString() + " " + r.debugMessage
                    if (r.responseCode != BillingClient.BillingResponseCode.OK) {
                        done(cb, code(r))
                        return@post
                    }
                    handle(list ?: ArrayList(), true)
                    done(cb, OK)
                }
            }
        }
        if (ctx != null) connect(ctx, q, cb)
        else if (ready && client?.isReady() == true) q.run()
        else done(cb, UNAVAILABLE)
    }

    /** full: the list is EVERYTHING the account has (replaces the stored data); otherwise only what arrived is added. */
    private fun handle(list: List<Purchase>, full: Boolean) {
        if (prefs == null) return
        val before = read(null, PREF_OWNED)
        val owned = if (full) HashSet<String>() else HashSet(before)
        val pend = if (full) HashSet<String>() else read(null, PREF_PENDING)
        for (pu in list) {
            val prods = pu.products ?: continue
            when (pu.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    if (!verify(pu.originalJson, pu.signature)) continue
                    for (pr in prods) {
                        val t = theme(pr)
                        if (t != null) {
                            owned.add(t)
                            pend.remove(t)
                        }
                    }
                    if (!pu.isAcknowledged) ack(pu.purchaseToken)
                }
                Purchase.PurchaseState.PENDING -> {
                    for (pr in prods) {
                        val t = theme(pr)
                        if (t != null && !owned.contains(t)) pend.add(t)
                    }
                }
            }
        }
        write(null, PREF_OWNED, owned)
        write(null, PREF_PENDING, pend)
        if (owned != before && onChange != null) safe(onChange!!)
    }

    private fun ack(token: String) {
        try {
            client?.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()
            ) { r ->
                // if it fails, the next review (on opening StradaOS or restoring) tries again
                lastDebug = "ack " + r.responseCode + " " + r.debugMessage
            }
        } catch (_: Throwable) {
        }
    }

    /** Google signature over the purchase (SHA1withRSA with the app's licence key). */
    private fun verify(json: String?, sig: String?): Boolean {
        if (PLAY_KEY.isEmpty()) return true
        if (json == null || sig == null || sig.isEmpty()) return false
        return try {
            val k = KeyFactory.getInstance("RSA")
                .generatePublic(X509EncodedKeySpec(Base64.decode(PLAY_KEY, Base64.DEFAULT)))
            val s = Signature.getInstance("SHA1withRSA")
            s.initVerify(k)
            s.update(json.toByteArray(Charsets.UTF_8))
            s.verify(Base64.decode(sig, Base64.DEFAULT))
        } catch (_: Throwable) {
            false
        }
    }
}
