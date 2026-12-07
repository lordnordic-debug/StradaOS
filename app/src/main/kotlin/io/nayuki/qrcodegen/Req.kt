/* Ayudante añadido por StradaOS: reemplaza java.util.Objects (API 19+) para funcionar en Android 4.1+. */
package io.nayuki.qrcodegen

object Req {
	@JvmStatic
	fun <T : Any> nn(o: T?): T { if (o == null) throw NullPointerException(); return o }
}
