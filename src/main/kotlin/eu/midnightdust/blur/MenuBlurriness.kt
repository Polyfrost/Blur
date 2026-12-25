package eu.midnightdust.blur

import java.util.function.IntConsumer

object MenuBlurriness {
    const val KEY = "menuBackgroundBlurriness"
    const val DEFAULT = 5
    const val MAX = 20
    private const val OLD_DEFAULT = 8

    private var value = DEFAULT
    private var listener: IntConsumer? = null
    private var fromOptions = false
    private var pendingSave = false

    @JvmStatic
    fun get(): Int = value

    @JvmStatic
    fun load(raw: String) {
        val parsed = raw.trim().toIntOrNull()
        if (parsed == null) {
            Blur.LOGGER.warn("Ignoring invalid {} value {}", KEY, raw)
            return
        }
        value = clamp(parsed)
        fromOptions = true
        pendingSave = false
        listener?.accept(value)
    }

    fun importOld(radius: Int) {
        if (fromOptions) return
        value = if (radius == OLD_DEFAULT) DEFAULT else clamp(radius)
        pendingSave = true
        listener?.accept(value)
    }

    @JvmStatic
    fun takePendingSave(): Boolean {
        val save = pendingSave
        pendingSave = false
        return save
    }

    fun set(radius: Int): Boolean {
        val clamped = clamp(radius)
        if (clamped == value) return false
        value = clamped
        return true
    }

    fun listen(listener: IntConsumer) {
        this.listener = listener
        listener.accept(value)
    }

    fun clamp(radius: Int): Int = radius.coerceIn(0, MAX)
}
