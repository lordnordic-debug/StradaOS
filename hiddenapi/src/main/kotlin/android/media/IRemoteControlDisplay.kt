package android.media

// Solo para compilar (no se empaqueta): en el equipo se usa la clase oculta real de Android 4.0–4.3.
interface IRemoteControlDisplay : android.os.IInterface {
    fun setCurrentClientId(
        clientGeneration: Int,
        clientMediaIntent: android.app.PendingIntent,
        clearing: Boolean
    )

    fun setPlaybackState(generationId: Int, state: Int, stateChangeTimeMs: Long)
    fun setTransportControlFlags(generationId: Int, transportControlFlags: Int)
    fun setMetadata(generationId: Int, metadata: android.os.Bundle)
    fun setArtwork(generationId: Int, artwork: android.graphics.Bitmap)
    fun setAllMetadata(generationId: Int, metadata: android.os.Bundle, artwork: android.graphics.Bitmap)

    abstract class Stub : android.os.Binder(), IRemoteControlDisplay {
        override fun asBinder(): android.os.IBinder = this
    }
}
