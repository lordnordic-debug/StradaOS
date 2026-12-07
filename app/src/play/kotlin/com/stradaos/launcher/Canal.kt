package com.stradaos.launcher

/**
 * Google Play version (built with -Pplay): updates arrive through Play, without Ko-fi/Sponsors or unlock codes
 * (Play does not allow directing users to other payments), and paid themes are bought with Google billing.
 * The GitHub one uses src/github/kotlin/…/Canal.kt. PLAY is a constant: the compiler removes the other channel's code.
 */
object Canal {
    const val PLAY = true
}
