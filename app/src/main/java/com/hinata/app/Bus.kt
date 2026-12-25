package com.hinata.app

/** Service aur screen ke beech ka chhota sandesh-raasta. */
object Bus {
    @Volatile var running = false
    @Volatile var state = "तैयार"
    @Volatile
    var onLine: ((String) -> Unit)? = null
    /** Hinata ne aakhri baar jo bola, "Replay" button ke liye yaad rakha hua. */
    @Volatile var lastReply: String = ""
    /** Bolne ki raftaar: 1x, 1.5x, 2x — call-control "Speed" button isse badalta hai. */
    @Volatile var speakRate: Float = 1f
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
