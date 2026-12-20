package dev.levyvix.anitupi.data.model

/** Opções de quanto o botão "Pular intro" avança no episódio. */
object IntroSkip {
    val OPTIONS: List<Int> = listOf(60, 80, 90, 120)
    const val DEFAULT_SECONDS: Int = 80

    fun sanitize(seconds: Int): Int = if (seconds in OPTIONS) seconds else DEFAULT_SECONDS
}
