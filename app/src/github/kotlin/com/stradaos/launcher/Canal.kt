package com.stradaos.launcher

/**
 * GitHub version (also F-Droid): it updates itself from GitHub, has Ko-fi/Sponsors and unlocks the paid
 * themes with the donation code. The Google Play version uses src/play/kotlin/…/Canal.kt (built with -Pplay).
 * PLAY is a constant: the compiler removes the code of the other channel.
 */
object Canal {
    const val PLAY = false
}
