package com.kanz.core

/** Rules checked by the server and shown early by the app. The server's answer is the one that counts. */
object Rules {
    const val PIN_LENGTH = 4
    const val EMAIL_CODE_LENGTH = 6
    const val PASSWORD_MIN = 10
    const val PASSWORD_MAX = 128
    const val NAME_MAX = 60
    const val NOTE_MAX = 140
    const val TITLE_MAX = 40
    const val PIN_TRIES = 5

    private val email = Regex("""[A-Za-z0-9._%+\-]{1,64}@[A-Za-z0-9\-]+(\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}""")
    private val phone = Regex("""5\d{8}""")
    private val kanzId = Regex("""KZ[0-9A-HJKMNP-TV-Z]{8}""")

    fun isEmail(value: String) = value.length <= 254 && email.matches(value)
    /** Saudi mobile without +966. Only used for the top-up screen. */
    fun isMobile(value: String) = phone.matches(value)
    fun isKanzId(value: String) = kanzId.matches(value)
    fun isName(value: String) = value.trim().length in 2..NAME_MAX
    fun isPassword(value: String) = value.length in PASSWORD_MIN..PASSWORD_MAX
    fun isPin(value: String) = value.length == PIN_LENGTH && value.all { it in '0'..'9' }
    /** 1111 and 1234 style PINs are the first ones anybody tries. */
    fun isWeakPin(value: String) =
        value.toSet().size == 1 || value in "0123456789" || value in "9876543210"

    /** Fee for a transfer abroad: 15 riyals flat. The one place this rule lives. */
    fun abroadFee(@Suppress("UNUSED_PARAMETER") amount: Money): Money = Money.riyals(15)

    /** What the recipient gets, in the smallest unit of their currency, rounded down. [rateMicros] = rate x 1,000,000. */
    fun convert(amount: Money, rateMicros: Long): Long {
        val whole = amount.halalas / 1_000
        val rest = amount.halalas % 1_000
        return whole * rateMicros / 1_000 + rest * rateMicros / 1_000_000
    }

    private val wholeCurrencies = setOf("BIF", "CLP", "DJF", "GNF", "ISK", "JPY", "KMF", "KRW", "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF")
    /** Digits shown after the point. Kanz never shows more than two. */
    fun currencyDigits(currency: String) = if (currency in wholeCurrencies) 0 else 2

    /** A rate older than this blocks sending. The provider publishes once a day. */
    const val RATE_MAX_AGE_HOURS = 48

    const val QR_PREFIX = "kanz:"
    fun qrText(kanzId: String) = QR_PREFIX + kanzId
    fun kanzIdFromQr(text: String): String? =
        text.takeIf { it.startsWith(QR_PREFIX) }?.removePrefix(QR_PREFIX)?.takeIf(::isKanzId)
}

object PhotoRules {
    /** Pictures stay under 1 MB. */
    const val MAX_BYTES = 1_000_000
    /** What the app sends. */
    const val SIDE = 512
    const val MAX_SIDE = 1024
    /** The bytes that are signed: the purpose, the owner and the picture. */
    fun signed(userId: String, image: ByteArray): ByteArray = "kanz-photo-v1\n$userId\n".encodeToByteArray() + image
}
