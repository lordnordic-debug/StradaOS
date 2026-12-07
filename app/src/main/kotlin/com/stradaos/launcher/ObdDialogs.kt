package com.stradaos.launcher

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import java.util.Locale

/**
 * Ventanas del escáner OBD-II que usan los Ajustes («Tu vehículo → Escáner OBD-II») y el panel del vehículo:
 * elegir y emparejar el escáner, umbrales de las alertas, detalle de un código, IA, protocolo y escaneo completo.
 * La lógica viene de la pantalla «Vehículo» del PR #42 (Jaacern); aquí no depende de ninguna pantalla en particular:
 * después de cada cambio llama a [refresh] para que quien la abrió se redibuje.
 */
class ObdDialogs(private val a: Activity, private val refresh: Runnable?) {

    private val prefs: SharedPreferences = Obd.prefs(a)

    private fun done() {
        refresh?.run()
    }

    private fun tb(): TB = TB(a, Main.dlg())

    fun toast(s: String) {
        Toast.makeText(a, I18n.t(s), Toast.LENGTH_LONG).show()
    }

    // ───────────────────────── encender y elegir el escáner ─────────────────────────

    /** Enciende el monitor; si todavía no hay escáner elegido, primero lo pide. */
    fun turnOn() {
        prefs.edit().putBoolean("obd_on", true).apply()
        if (!prefs.contains("obd_addr")) {
            pickAdapter()
            done()
            return
        }
        if (!Obd.running()) ObdService.start(a)
        done()
    }

    fun turnOff() {
        prefs.edit().putBoolean("obd_on", false).apply()
        if (Obd.running()) ObdService.stop(a)
        done()
    }

    /** Reconecta con el escáner elegido (después de cambiar el protocolo o si se cortó). */
    fun reconnect() {
        if (Obd.running()) ObdService.stop(a)
        if (prefs.getBoolean("obd_on", false) && prefs.contains("obd_addr")) ObdService.start(a)
        done()
    }

    fun pickAdapter() {
        val opts = ArrayList<Array<String>>()   // dirección, nombre
        try {
            val ad = BluetoothAdapter.getDefaultAdapter()
            if (ad != null) for (d in ad.bondedDevices) {
                val n = d.name ?: d.address
                val o = arrayOf("bt:" + d.address, n)
                if (looksObd(n)) opts.add(0, o)   // los escáneres primero
                else opts.add(o)
            }
        } catch (_: Throwable) {
        }
        val nBt = opts.size
        // 2.31 (#51): escáneres por cable USB conectados ahora mismo
        val usbs = UsbSerial.find(a)
        val nUsb = usbs.size
        val labels = Array<CharSequence>(nBt + nUsb + 4) { "" }
        for (i in 0 until nBt) labels[i] = "Bluetooth · " + opts[i][1]
        for (i in 0 until nUsb) labels[nBt + i] = "USB · " + UsbSerial.label(usbs[i])
        val base = nBt + nUsb
        labels[base] = I18n.t("Buscar escáneres Bluetooth cercanos")
        labels[base + 1] = I18n.t("Escáner por cable USB")
        labels[base + 2] = I18n.t("Escáner Wi-Fi (escribir IP y puerto)")
        labels[base + 3] = I18n.t("Auto simulado (para probar)")
        tb().raw().wide()
            .setTitle(I18n.t(if (nBt == 0 && nUsb == 0) "No hay escáneres Bluetooth emparejados: emparéjalo en los ajustes del equipo" else "Elige tu escáner"))
            .setItems(labels) { _, w ->
                if (w < nBt) choose(opts[w][0], opts[w][1])
                else if (w < base) chooseUsb(usbs[w - nBt])
                else if (w == base + 1) pickUsb()
                else if (w == base) discover()
                else if (w == base + 2) {
                    val cur = prefs.getString("obd_addr", "") ?: ""
                    askText(
                        I18n.t("IP y puerto del escáner Wi-Fi"), if (cur.startsWith("tcp:")) cur.substring(4) else "192.168.0.10:35000",
                        "192.168.0.10:35000"
                    ) { v0 ->
                        val v = v0.trim()
                        if (!WIFI_ADDR.matches(v)) {
                            toast("Escribe IP:puerto, por ejemplo 192.168.0.10:35000")
                            return@askText
                        }
                        choose("tcp:$v", "Wi-Fi $v")
                    }
                } else choose("demo", I18n.t("Auto simulado"))
            }
            .setNegativeButton(I18n.t("Cancelar"), null).show()
    }

    /** 2.31 (#51): cable USB elegido. Android pide permiso para usarlo (una ventana); StradaOS espera la respuesta. */
    fun chooseUsb(dev: android.hardware.usb.UsbDevice) {
        UsbSerial.askPermission(a, dev)
        choose(UsbSerial.addr(dev), "USB · " + UsbSerial.chipName(UsbSerial.chip(dev)))
    }

    /** «Escáner por cable USB»: el que esté conectado, o cómo conectarlo. */
    fun pickUsb() {
        val usbs = UsbSerial.find(a)
        if (usbs.size == 1) {
            chooseUsb(usbs[0])
            return
        }
        if (usbs.isEmpty()) {
            tb().setTitle(I18n.t("Escáner por cable USB"))
                .setMessage(I18n.t("No veo ningún escáner USB conectado. Conecta el cable ELM327 USB a la pantalla (si hace falta, con un adaptador OTG), enchúfalo en el conector OBD con el contacto puesto y vuelve a intentar. Sirven los cables con chip CH340, FTDI, PL2303 o CP2102."))
                .setNegativeButton(I18n.t("Cerrar"), null).show()
            return
        }
        pickAdapter()
    }

    fun choose(addr: String, name: String) {
        prefs.edit().putString("obd_addr", addr).putString("obd_name", name).putBoolean("obd_on", true).apply()
        if (Obd.running()) ObdService.stop(a)
        ObdService.start(a)
        done()
    }

    // ── buscar escáneres cercanos y emparejarlos sin salir de StradaOS ──

    private var btRx: BroadcastReceiver? = null
    private var btDlg: AlertDialog? = null
    private val found = ArrayList<BluetoothDevice>()
    private var pairing: BluetoothDevice? = null

    fun discover() {
        val ad = BluetoothAdapter.getDefaultAdapter()
        if (ad == null) {
            toast("Este equipo no tiene Bluetooth")
            return
        }
        if (!ad.isEnabled) {
            try {
                a.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (_: Throwable) {
                toast("El Bluetooth está apagado")
            }
            return
        }
        // Android 6+: buscar equipos Bluetooth pide el permiso de ubicación (versión Play en Android 12+: «Dispositivos cercanos»)
        val scan = if (Canal.PLAY && android.os.Build.VERSION.SDK_INT >= 31) "android.permission.BLUETOOTH_SCAN" else android.Manifest.permission.ACCESS_FINE_LOCATION
        if (!Modern.hasPermissions(a, scan)) {
            Modern.requestPermissions(a, REQ_BT_SCAN, scan)
            return
        }
        found.clear()
        stopDiscovery()
        btRx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val act = i.action
                val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                if (BluetoothDevice.ACTION_FOUND == act && d != null) {
                    for (x in found) if (x.address == d.address) return
                    found.add(d)
                    showFound(false)
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED == act) {
                    showFound(true)
                } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED == act && d != null && pairing != null && d.address == pairing?.address) {
                    if (d.bondState == BluetoothDevice.BOND_BONDED) {
                        toast(I18n.t("Emparejado") + ": " + name(d))
                        pairing = null
                        stopDiscovery()
                        choose("bt:" + d.address, name(d))
                    } else if (d.bondState == BluetoothDevice.BOND_NONE) {
                        pairing = null
                        toast("No se pudo emparejar. Prueba con la clave 1234 o 0000.")
                    }
                }
            }
        }
        val f = IntentFilter(BluetoothDevice.ACTION_FOUND)
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        a.registerReceiver(btRx, f)
        ad.startDiscovery()
        showFound(false)
    }

    fun onPermission(granted: Boolean) {
        if (granted) discover()
        else toast("Sin el permiso de ubicación Android no deja buscar equipos Bluetooth")
    }

    private fun showFound(finished: Boolean) {
        if (a.isFinishing) return
        try {
            btDlg?.dismiss()
        } catch (_: Throwable) {
        }
        val list = ArrayList<BluetoothDevice>()
        for (d in found) {
            if (looksObd(name(d))) list.add(0, d)
            else list.add(d)
        }
        val labels = Array<CharSequence>(list.size) { "" }
        for (i in labels.indices) {
            val d = list[i]
            labels[i] = (if (looksObd(name(d))) "★ " else "") + name(d) + (if (d.bondState == BluetoothDevice.BOND_BONDED) "  · " + I18n.t("emparejado") else "")
        }
        val b = tb().raw().wide()
            .setTitle(
                I18n.t(
                    if (finished) (if (list.isEmpty()) "No se encontraron equipos. ¿Está el escáner enchufado y el contacto puesto?" else "Elige tu escáner")
                    else "Buscando… (enchufa el escáner y pon el contacto)"
                )
            )
        if (labels.isNotEmpty()) b.setItems(labels) { _, w ->
            val dev = list[w]
            if (dev.bondState == BluetoothDevice.BOND_BONDED) {
                stopDiscovery()
                choose("bt:" + dev.address, name(dev))
                return@setItems
            }
            pairing = dev
            try {
                BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
            } catch (_: Throwable) {
            }
            var ok = false
            try {
                ok = dev.javaClass.getMethod("createBond").invoke(dev) as Boolean
            } catch (_: Throwable) {
            }   // API 19 (en 4.x por reflexión)
            if (ok) toast("Emparejando… si pide clave, escribe 1234 o 0000")
            else {
                pairing = null
                toast("Emparéjalo en los ajustes de Bluetooth del equipo")
                try {
                    a.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                } catch (_: Throwable) {
                }
            }
        }
        else b.setMessage(I18n.t("Los escáneres suelen llamarse OBDII, OBD2, V-LINK o Vgate."))
        if (finished) b.setPositiveButton(I18n.t("Buscar de nuevo")) { _, _ -> discover() }
        b.setNegativeButton(I18n.t("Cerrar")) { _, _ -> if (pairing == null) stopDiscovery() }
        btDlg = b.show()
    }

    fun stopDiscovery() {
        try {
            BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
        } catch (_: Throwable) {
        }
        val r = btRx
        if (r != null) try {
            a.unregisterReceiver(r)
        } catch (_: Throwable) {
        }
        btRx = null
    }

    // ───────────────────────── alertas ─────────────────────────

    fun showAlert(al: Obd.Alert) {
        if (al.key.startsWith("dtc_")) {
            showCode(al.key.substring(4))
            return
        }
        val sensor = sensorOf(al.key)
        val b = tb().raw().wide().setTitle(al.title()).setMessage(al.advice())
        b.setPositiveButton(I18n.t("Preguntar a la IA")) { _, _ -> askAiAlert(al) }
        if (sensor != null) b.setNeutralButton(I18n.t("Ajustar esta alerta")) { _, _ -> editAlert(sensor) }
        b.setNegativeButton(I18n.t("Cerrar"), null)
        b.show()
    }

    private fun askAiAlert(al: Obd.Alert) {
        if (!DtcInfo.aiReady(a)) {
            askAi(null)
            return
        }
        val wait = tb().setTitle(al.title()).setMessage("Preguntando a la IA…").setNegativeButton("Cerrar", null).show()
        DtcInfo.explainAlert(a, al.title(), DtcInfo.AiCb { text, error ->
            try {
                wait.dismiss()
            } catch (_: Throwable) {
            }
            if (!a.isFinishing) {
                tb().raw().wide().setTitle(if (text != null) al.title() else I18n.t("No se pudo consultar la IA"))
                    .setMessage(if (text != null) text else I18n.t(error)).setNegativeButton(I18n.t("Cerrar"), null).show()
            }
        })
    }

    /** Encender o apagar la alerta de un dato y cambiar sus umbrales. */
    fun editAlert(s: Obd.Sensor) {
        if (s.def == null) s.load(prefs)
        val def = s.def ?: return
        val fields = ArrayList<Array<String>>()   // sufijo, nombre
        if (!def[0].isNaN()) {
            fields.add(arrayOf("hi1", "Aviso sobre"))
            fields.add(arrayOf("hi2", "Alerta sobre"))
        }
        if (!def[2].isNaN()) {
            fields.add(arrayOf("lo1", "Aviso bajo"))
            fields.add(arrayOf("lo2", "Alerta bajo"))
        }
        if (!def[4].isNaN()) {
            fields.add(arrayOf("abs1", "Aviso sobre ±"))
            fields.add(arrayOf("abs2", "Alerta sobre ±"))
        }
        val cur = floatArrayOf(s.hi1, s.hi2, s.lo1, s.lo2, s.abs1, s.abs2)
        val sufs = arrayOf("hi1", "hi2", "lo1", "lo2", "abs1", "abs2")
        val labels = ArrayList<CharSequence>()
        labels.add(I18n.t("Vigilar") + ": " + I18n.t(if (s.enabled) "Sí" else "No"))
        for (f in fields) labels.add(I18n.t(f[1]) + ": " + num(cur[sufs.indexOf(f[0])]) + " " + s.unit)
        labels.add(I18n.t("Valores de fábrica"))
        tb().raw().wide().setTitle(I18n.t(s.label))
            .setItems(labels.toTypedArray()) { _, w ->
                if (w == 0) {
                    prefs.edit().putBoolean("obd_alert_" + s.key, !s.enabled).apply()
                    applyAlerts()
                    editAlert(s)
                } else if (w <= fields.size) {
                    val f = fields[w - 1]
                    val v = cur[sufs.indexOf(f[0])]
                    askText(I18n.t(f[1]) + " (" + s.unit + ")", num(v).replace(" ", ""), "") { t ->
                        try {
                            val nv = t.trim().replace(',', '.').toFloat()
                            prefs.edit().putFloat("obd_thr_" + s.key + "_" + f[0], nv).apply()
                            applyAlerts()
                        } catch (_: Throwable) {
                            toast("Escribe un número")
                        }
                        editAlert(s)
                    }
                } else {
                    val e = prefs.edit().remove("obd_alert_" + s.key)
                    for (suf in sufs) e.remove("obd_thr_" + s.key + "_" + suf)
                    e.apply()
                    applyAlerts()
                    editAlert(s)
                }
            }
            .setNegativeButton(I18n.t("Listo"), null)
            .show()
    }

    private fun applyAlerts() {
        Obd.reloadPrefs(a)
        done()
    }

    // ───────────────────────── códigos ─────────────────────────

    fun showCode(code: String) {
        val e = DtcInfo.get(a, code)
        val m = StringBuilder()
        m.append(DtcInfo.system(code)).append("\n\n")
        if (e.es != null) m.append(e.es).append("\n\n").append(I18n.t("Qué hacer")).append(": ").append(e.advice).append("\n\n")
        if (e.en != null) m.append("SAE: ").append(e.en).append("\n\n")
        val freeze = Obd.freeze
        if (Obd.freezeDone && code == Obd.freezeCode && freeze != null && !freeze.isEmpty()) {
            m.append(I18n.t("Datos del motor cuando se registró la falla")).append(":\n")
            for (f in freeze.entries) {
                val v = Scan.value(f.key, f.value)
                if (v != null) m.append("· ").append(I18n.t(Scan.name(f.key))).append(": ").append(v).append('\n')
            }
            m.append('\n')
        } else if (Obd.running() && !Obd.freezeDone) Obd.requestFreeze()
        if (e.ai != null) m.append(I18n.t("Explicación de la IA")).append(":\n").append(e.ai)
        else if (e.es == null && e.en == null) m.append(I18n.t("Este código no está en la tabla sin conexión: suele ser un código propio de la marca. La IA puede explicarlo."))
        if (code[0] == 'B' || code[0] == 'C')
            m.append("\n\n").append(I18n.t("Ojo: los códigos de airbag, ABS y carrocería normalmente no se leen con OBD-II genérico; si aparece aquí es porque el auto lo reporta al computador del motor."))
        val b = tb().raw().wide().setTitle(code).setMessage(m.toString().trim())
        b.setNegativeButton(I18n.t("Cerrar"), null)
        b.setPositiveButton(I18n.t(if (e.ai != null) "Volver a preguntar a la IA" else "Explicar con IA")) { _, _ -> askAi(code) }
        b.show()
    }

    fun askAi(code: String?) {
        if (!DtcInfo.aiReady(a)) {
            tb().setTitle("Explicar con IA")
                .setMessage("Para que una IA explique los códigos, pon tu API key (Claude, Groq, Gemini u otra) en Ajustes → Tu vehículo → Escáner OBD-II → Inteligencia artificial. Las explicaciones se guardan en el equipo y después funcionan sin internet.")
                .setNegativeButton("Cerrar", null).show()
            return
        }
        if (code == null) return
        val wait = tb().setTitle(code).setMessage("Preguntando a la IA…").setNegativeButton("Cerrar", null).show()
        DtcInfo.explain(a, code, DtcInfo.AiCb { text, error ->
            try {
                wait.dismiss()
            } catch (_: Throwable) {
            }
            if (!a.isFinishing) {
                if (text == null) {
                    tb().setTitle("No se pudo consultar la IA").setMessage(I18n.t(error)).setNegativeButton("Cerrar", null).show()
                } else {
                    done()
                    showCode(code)
                }
            }
        })
    }

    fun confirmClear() {
        if (Obd.RPM.has() && Obd.RPM.value > 400) {
            tb().setTitle("Borrar códigos").setMessage("Apaga el motor y deja solo el contacto puesto para borrar los códigos.")
                .setNegativeButton("Cerrar", null).show()
            return
        }
        tb().setTitle("¿Borrar los códigos de falla?")
            .setMessage("Se apaga la luz del motor y se borran los datos que usa el taller para diagnosticar; también se reinician los monitores de emisiones. No se puede deshacer y, si la falla sigue, el código volverá a aparecer. Anota los códigos antes.")
            .setPositiveButton("Borrar") { _, _ -> Obd.requestClear() }
            .setNegativeButton("Cancelar", null).show()
    }

    // ───────────────────────── motor y protocolo ─────────────────────────

    /** Cilindrada para calcular el consumo con el MAP en motores que no traen MAF. */
    fun askDisplacement() {
        askText(
            I18n.t("Cilindrada del motor (litros)"),
            String.format(Locale.US, "%.1f", prefs.getFloat("obd_displacement", 2.4f)), "2.4"
        ) { v ->
            try {
                val n = v.trim().replace(',', '.').toFloat()
                if (n < 0.5f || n > 8f) {
                    toast("Escribe un número entre 0,5 y 8")
                    return@askText
                }
                prefs.edit().putFloat("obd_displacement", n).apply()
                done()
            } catch (_: Throwable) {
                toast("Escribe un número")
            }
        }
    }

    fun pickProtocol() {
        val keys = arrayOf("auto", "6", "7", "8", "9")
        val labels = Array<CharSequence>(keys.size) { "" }
        var cur = 0
        val v = prefs.getString("obd_protocol", "auto")
        for (i in keys.indices) {
            labels[i] = protocolName(keys[i])
            if (keys[i] == v) cur = i
        }
        tb().raw().wide().setTitle(I18n.t("Protocolo"))
            .setSingleChoiceItems(labels, cur) { d, w ->
                d.dismiss()
                prefs.edit().putString("obd_protocol", keys[w]).apply()
                reconnect()
            }
            .setNegativeButton(I18n.t("Cancelar"), null).show()
    }

    fun askVehicle() {
        askText(
            I18n.t("Tu vehículo: marca, modelo, año, motor y caja"), prefs.getString("obd_vehicle", ""),
            "Ej.: Kia Picanto 2019 1.2 gasolina mecánico"
        ) { v ->
            prefs.edit().putString("obd_vehicle", v.trim()).apply()
            done()
        }
    }

    // ───────────────────────── IA ─────────────────────────

    fun askKey() {
        val pr = DtcInfo.preset(a)
        askText(
            I18n.t("API key"), "", if ("anthropic" == pr[0]) "sk-ant-…" else if ("groq" == pr[0]) "gsk_…" else "sk-…"
        ) { v ->
            prefs.edit().putString("ai_key", v.trim()).apply()
            done()
        }
    }

    fun askUrl() {
        askText(I18n.t("Dirección de la API"), DtcInfo.baseUrl(a), "https://…/v1") { v ->
            prefs.edit().putString("ai_url", v.trim()).apply()
            done()
        }
    }

    fun pickProvider() {
        val names = Array<CharSequence>(DtcInfo.PRESETS.size) { "" }
        var cur = 0
        for (i in names.indices) {
            names[i] = I18n.t(DtcInfo.PRESETS[i][1])
            if (DtcInfo.PRESETS[i][0] == DtcInfo.preset(a)[0]) cur = i
        }
        tb().raw().setTitle(I18n.t("Proveedor"))
            .setSingleChoiceItems(names, cur) { d, w ->
                d.dismiss()
                // otro proveedor: el modelo y la key del anterior no sirven
                if (DtcInfo.PRESETS[w][0] != DtcInfo.preset(a)[0])
                    prefs.edit().putString("ai_preset", DtcInfo.PRESETS[w][0]).remove("ai_model").remove("ai_key").apply()
                done()
            }
            .setNegativeButton(I18n.t("Cancelar"), null).show()
    }

    /** Lista de modelos que ofrece el proveedor (pide la API key primero); siempre se puede escribir otro a mano. */
    fun pickModel() {
        if (!DtcInfo.aiReady(a)) {
            toast("Primero escribe la API key")
            return
        }
        val wait = tb().setTitle("Modelo").setMessage("Buscando los modelos del proveedor…").setNegativeButton("Cerrar", null).show()
        DtcInfo.models(a, DtcInfo.AiCb { text, error ->
            try {
                wait.dismiss()
            } catch (_: Throwable) {
            }
            if (!a.isFinishing) {
                val ids = ArrayList<String>()
                if (text != null) for (id in text.split("\n")) if (id.isNotEmpty()) ids.add(id)
                if (error != null) toast(error)
                val rec = DtcInfo.preset(a)[3]
                val labels = Array<CharSequence>(ids.size + 1) { "" }
                var cur = -1
                for (i in ids.indices) {
                    labels[i] = ids[i] + (if (ids[i] == rec) "  · " + I18n.t("recomendado") else "")
                    if (ids[i] == DtcInfo.model(a)) cur = i
                }
                labels[ids.size] = I18n.t("Escribir otro…")
                tb().raw().wide().setTitle(I18n.t("Modelo"))
                    .setSingleChoiceItems(labels, cur) { d, w ->
                        d.dismiss()
                        if (w < ids.size) {
                            prefs.edit().putString("ai_model", ids[w]).apply()
                            done()
                        } else askText(I18n.t("Modelo"), DtcInfo.model(a), "") { v ->
                            prefs.edit().putString("ai_model", v.trim()).apply()
                            done()
                        }
                    }
                    .setNegativeButton(I18n.t("Cancelar"), null).show()
            }
        })
    }

    fun testAi() {
        if (!DtcInfo.aiReady(a)) {
            toast("Primero escribe la API key")
            return
        }
        val wait = tb().setTitle("Probar la IA").setMessage("Preguntando por el código de ejemplo P0711…").setNegativeButton("Cerrar", null).show()
        DtcInfo.test(a, DtcInfo.AiCb { text, error ->
            try {
                wait.dismiss()
            } catch (_: Throwable) {
            }
            if (!a.isFinishing) {
                tb().raw().wide()
                    .setTitle(I18n.t(if (text != null) "La IA funciona · P0711 de ejemplo" else "No se pudo consultar la IA"))
                    .setMessage(if (text != null) text else I18n.t(error))
                    .setNegativeButton(I18n.t("Cerrar"), null).show()
            }
        })
    }

    // ───────────────────────── escaneo completo y registro ─────────────────────────

    private var waitingScan = false

    fun scanAll() {
        if (Obd.status != Obd.LIVE) {
            tb().setTitle("Escanear todo lo que entrega el auto")
                .setMessage("Conecta el escáner con el contacto puesto (mejor con el motor en marcha) y vuelve a intentarlo.")
                .setNegativeButton("Cerrar", null).show()
            return
        }
        tb().setTitle("Escanear todo lo que entrega el auto")
            .setMessage("Pregunta al auto por cada dato estándar y por los datos propios de la marca del motor y la caja. Tarda hasta 2 minutos y mientras tanto las alertas se pausan: hazlo detenido. Solo lee, no cambia nada en el auto.")
            .setPositiveButton("Escanear") { _, _ ->
                Obd.report = null
                waitingScan = true
                Obd.requestScan()
                toast("Escaneando… el avance se ve en el estado del escáner")
            }
            .setNegativeButton("Cancelar", null).show()
    }

    /** Lo llama quien escucha a [Obd]: muestra el informe en cuanto termina el escaneo pedido aquí. */
    fun onObd() {
        if (waitingScan && !Obd.scanning && Obd.report != null) showReport()
    }

    fun showReport() {
        waitingScan = false
        val report = Obd.report
        if (report == null) {
            toast("Todavía no hay un informe")
            return
        }
        val text = report + (Obd.reportPath?.let { "\n\n" + I18n.t("Guardado en") + ":\n" + it } ?: "")
        tb().raw().wide().setTitle(I18n.t("Lo que entrega tu auto")).setMessage(text)
            .setNegativeButton(I18n.t("Cerrar"), null).show()
    }

    fun showLog() {
        val b = StringBuilder()
        b.append(I18n.t("Escáner")).append(": ").append(if (Obd.adapterInfo.isNotEmpty()) Obd.adapterInfo else "—").append('\n')
        synchronized(Obd.LOG) { for (l in Obd.LOG) b.append(l).append('\n') }
        tb().raw().wide().setTitle(I18n.t("Registro de la conexión")).setMessage(b.toString().trim())
            .setNegativeButton(I18n.t("Cerrar"), null).show()
    }

    private fun interface TextCb {
        fun on(v: String)
    }

    private fun askText(title: CharSequence?, value: CharSequence?, hint: CharSequence?, cb: TextCb) {
        val et = EditText(a)
        et.isSingleLine = true
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        et.setText(value)
        et.hint = I18n.t(hint)
        et.setTextColor(Theme.TEXT)
        et.setHintTextColor(Theme.MUTED)
        et.setSelection(et.text.length)
        val box = FrameLayout(a)
        val p = Math.round(8 * a.resources.displayMetrics.density)
        box.setPadding(p / 2, p, p / 2, 0)
        box.addView(et)
        tb().raw().wide().setTitle(title).setView(box)
            .setPositiveButton(I18n.t("Guardar")) { _, _ -> cb.on(et.text.toString()) }
            .setNegativeButton(I18n.t("Cancelar"), null).show()
    }

    companion object {
        const val AMBER = -20448       // 0xFFFFB020
        const val DANGER = -50384      // 0xFFFF3B30
        const val GOOD = -13318311     // 0xFF34C759
        const val REQ_BT_SCAN = 41

        private val WIFI_ADDR = Regex("[^:\\s]+:\\d{1,5}")

        @JvmStatic
        fun deviceName(c: Context): String {
            val p = Obd.prefs(c)
            val addr = p.getString("obd_addr", null) ?: return I18n.t("Sin elegir")
            return if ("demo" == addr) I18n.t("Auto simulado") else p.getString("obd_name", addr) ?: addr
        }

        private fun looksObd(n: String?): Boolean =
            n != null && OBD_NAME.matches(n.uppercase(Locale.US))

        private val OBD_NAME = Regex(".*(OBD|ELM|VLINK|V-LINK|VGATE|ICAR|KONNWEI|VEEPEAK|SCAN|327).*")

        private fun name(d: BluetoothDevice): String {
            var n: String? = null
            try {
                n = d.name
            } catch (_: Throwable) {
            }
            return if (n != null && n.isNotEmpty()) n else d.address
        }

        @JvmStatic
        fun sensorOf(key: String?): Obd.Sensor? {
            for (s in Obd.ALL) if (s.key == key) return s
            return if ("coolant_rise" == key) Obd.COOLANT else null
        }

        /** Datos que tienen alerta (para la lista de «Alertas»). */
        @JvmStatic
        fun alertSensors(p: SharedPreferences): List<Obd.Sensor> {
            val list = ArrayList<Obd.Sensor>()
            for (s in Obd.ALL) {
                if (s.def == null) s.load(p)
                val d = s.def
                if (!s.alerts() && (d == null || (d[0].isNaN() && d[2].isNaN() && d[4].isNaN()))) continue
                list.add(s)
            }
            return list
        }

        @JvmStatic
        fun limits(s: Obd.Sensor): String {
            if (!s.enabled) return I18n.t("Apagada")
            val b = StringBuilder()
            if (!s.hi1.isNaN()) b.append(num(s.hi1)).append(" / ").append(num(s.hi2)).append(' ').append(s.unit)
            if (!s.lo1.isNaN()) {
                if (b.isNotEmpty()) b.append(" · ")
                b.append("< ").append(num(s.lo1)).append(" / ").append(num(s.lo2)).append(' ').append(s.unit)
            }
            if (!s.abs1.isNaN()) {
                if (b.isNotEmpty()) b.append(" · ")
                b.append("±").append(num(s.abs1)).append(" / ±").append(num(s.abs2)).append(" %")
            }
            return b.toString()
        }

        @JvmStatic
        fun num(v: Float): String =
            if (v == Math.round(v).toFloat()) I18n.integer(Math.round(v).toLong()) else String.format(I18n.num, "%.1f", v)

        @JvmStatic
        fun protocolName(p: String?): String {
            if ("6" == p) return I18n.t("CAN 11 bits · 500 kbps")
            if ("7" == p) return I18n.t("CAN 29 bits · 500 kbps")
            if ("8" == p) return I18n.t("CAN 11 bits · 250 kbps")
            if ("9" == p) return I18n.t("CAN 29 bits · 250 kbps")
            return I18n.t("Automático")
        }

        @JvmStatic
        fun mask(k0: String?): String {
            val k = k0?.trim() ?: ""
            if (k.isEmpty()) return I18n.t("Sin poner")
            return if (k.length <= 8) "••••" else k.substring(0, 4) + "••••" + k.substring(k.length - 4)
        }
    }
}
