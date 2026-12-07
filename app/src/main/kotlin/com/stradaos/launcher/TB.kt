package com.stradaos.launcher

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.widget.ListAdapter

/**
 * Constructor de las ventanas de StradaOS. Se usa igual que AlertDialog.Builder (por eso lo extiende: el resto del
 * código no cambia), pero no arma la ventana del sistema: guarda lo pedido y lo dibuja [Dlg] con el estilo
 * del launcher (tarjeta redondeada, colores del tema y botones con el acento). Además traduce títulos, mensajes,
 * botones y listas al idioma elegido (ver I18n).
 */
class TB(c: Context, @JvmField val theme: Int) : AlertDialog.Builder(c, theme) {
    @JvmField
    val ctx: Context = c

    @JvmField
    var title: CharSequence? = null

    @JvmField
    var message: CharSequence? = null

    @JvmField
    var posT: CharSequence? = null

    @JvmField
    var negT: CharSequence? = null

    @JvmField
    var neuT: CharSequence? = null

    @JvmField
    var posL: DialogInterface.OnClickListener? = null

    @JvmField
    var negL: DialogInterface.OnClickListener? = null

    @JvmField
    var neuL: DialogInterface.OnClickListener? = null

    @JvmField
    var itemsL: DialogInterface.OnClickListener? = null

    @JvmField
    var items: Array<CharSequence>? = null

    @JvmField
    var checked = -1

    @JvmField
    var single = false

    @JvmField
    var adapter: ListAdapter? = null

    @JvmField
    var view: View? = null

    @JvmField
    var cancelable = true

    @JvmField
    var translate = true

    @JvmField
    var diag = false

    @JvmField
    var wide = false

    @JvmField
    var onCancel: DialogInterface.OnCancelListener? = null

    /** Encabezado propio (el menú del aceite y de cada mantenimiento: nombre, kilometraje y cuánto falta). */
    @JvmField
    var customTitle: View? = null

    /** Los textos ya vienen en el idioma del usuario (nombres propios o textos traducidos antes): no se traducen. */
    fun raw(): TB {
        translate = false
        return this
    }

    /** Ventana de diagnóstico: el mensaje se traduce línea por línea y se muestra como «dato: valor». */
    fun diag(): TB {
        diag = true
        wide = true
        return this
    }

    /** Ventana más ancha (listas con íconos, textos largos). */
    fun wide(): TB {
        wide = true
        return this
    }

    fun t(s: CharSequence?): CharSequence? = if (translate && s != null) I18n.t(s) else s

    override fun setTitle(t: CharSequence?): TB {
        title = t
        return this
    }

    override fun setMessage(m: CharSequence?): TB {
        message = m
        return this
    }

    override fun setPositiveButton(t: CharSequence?, l: DialogInterface.OnClickListener?): TB {
        posT = t
        posL = l
        return this
    }

    override fun setNegativeButton(t: CharSequence?, l: DialogInterface.OnClickListener?): TB {
        negT = t
        negL = l
        return this
    }

    override fun setNeutralButton(t: CharSequence?, l: DialogInterface.OnClickListener?): TB {
        neuT = t
        neuL = l
        return this
    }

    override fun setItems(it: Array<CharSequence>?, l: DialogInterface.OnClickListener?): TB {
        items = it
        itemsL = l
        single = false
        return this
    }

    override fun setSingleChoiceItems(it: Array<CharSequence>?, sel: Int, l: DialogInterface.OnClickListener?): TB {
        items = it
        checked = sel
        itemsL = l
        single = true
        return this
    }

    override fun setAdapter(a: ListAdapter?, l: DialogInterface.OnClickListener?): TB {
        adapter = a
        itemsL = l
        wide = true
        return this
    }

    override fun setView(v: View?): TB {
        view = v
        return this
    }

    override fun setCustomTitle(v: View?): TB {
        customTitle = v
        return this
    }

    override fun setCancelable(c: Boolean): TB {
        cancelable = c
        return this
    }

    override fun setOnCancelListener(l: DialogInterface.OnCancelListener?): TB {
        onCancel = l
        return this
    }

    override fun create(): AlertDialog = Dlg(this)

    override fun show(): AlertDialog {
        val d = create()
        d.show()
        return d
    }
}
