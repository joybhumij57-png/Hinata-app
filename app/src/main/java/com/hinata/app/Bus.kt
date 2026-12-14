package com.hinata.app

/** Service aur screen ke beech ka chhota sandesh-raasta. */
object Bus {
    @Volatile var running = false
    @Volatile var state = "तैयार"
    @Volatile
    var onLine: ((String) -> Unit)? = null
    private val log = StringBuilder()

    @Synchronized
    fun line(s: String) {
        log.append(s).append('\n')
        if (log.length > 6000) log.delete(0, log.length - 4000)
        onLine?.invoke(s)
    }

    @Synchronized
    fun all(): String = log.toString()
}
