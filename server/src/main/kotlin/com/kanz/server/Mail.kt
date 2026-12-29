package com.kanz.server

import jakarta.mail.*
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import java.util.Properties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface EmailSender {
    /** Throws when the message could not be handed over. */
    suspend fun send(to: String, subject: String, body: String)
    /** Same connection work without a message, so "forgot password" behaves the same for unknown addresses. */
    suspend fun probe()
}

/** Plain SMTP. Goes to Mailpit today; a real provider only needs different settings. */
class SmtpEmailSender(private val config: Config) : EmailSender {
    private val session: Session = Session.getInstance(Properties().apply {
        put("mail.smtp.host", config.smtpHost); put("mail.smtp.port", config.smtpPort.toString())
        put("mail.smtp.connectiontimeout", "5000"); put("mail.smtp.timeout", "5000"); put("mail.smtp.writetimeout", "5000")
        put("mail.smtp.auth", (config.smtpUser != null).toString()); put("mail.smtp.starttls.enable", (config.smtpUser != null).toString())
    })
    private fun Transport.open() = connect(config.smtpHost, config.smtpPort, config.smtpUser, config.smtpPassword)

    override suspend fun send(to: String, subject: String, body: String) = withContext(Dispatchers.IO) {
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(config.mailFrom, "Kanz", "UTF-8")); setRecipient(Message.RecipientType.TO, InternetAddress(to))
            setSubject(subject, "UTF-8"); setText(body, "UTF-8"); saveChanges()
        }
        session.getTransport("smtp").use { it.open(); it.sendMessage(message, message.allRecipients) }
    }
    override suspend fun probe() = withContext(Dispatchers.IO) { session.getTransport("smtp").use { it.open() } }
}

/** Wording of every message, in both languages. No links, so nobody learns to click links from a bank. */
object MailText {
    fun code(ar: Boolean, code: String, minutes: Int) = if (ar) "رمز التحقق من كنز" to "رمزك هو: $code\nصالح لمدة $minutes دقائق ولاستخدام واحد.\n\nلا تشارك هذا الرمز مع أحد. كنز تطبيق تجريبي وليس بنكًا حقيقيًا."
        else "Your Kanz code" to "Your code is: $code\nIt works once and expires in $minutes minutes.\n\nDon't share it with anyone. Kanz is a concept app, not a real bank."
    fun reset(ar: Boolean, code: String, minutes: Int) = if (ar) "إعادة تعيين كلمة المرور في كنز" to "رمز إعادة التعيين: $code\nصالح لمدة $minutes دقائق ولاستخدام واحد.\n\nإن لم تطلبه فتجاهل هذه الرسالة."
        else "Reset your Kanz password" to "Your reset code is: $code\nIt works once and expires in $minutes minutes.\n\nIf you didn't ask for it, ignore this message."
    fun alreadyRegistered(ar: Boolean) = if (ar) "لديك حساب في كنز" to "حاول أحدهم فتح حساب بهذا البريد، ولديك حساب بالفعل.\nإن كنت أنت فسجّل الدخول، أو استخدم \"نسيت كلمة المرور\"."
        else "You already have a Kanz account" to "Someone tried to open an account with this email, but you already have one.\nIf it was you, sign in or use \"Forgot password\"."
    fun newSignIn(ar: Boolean, device: String) = if (ar) "تسجيل دخول جديد إلى كنز" to "تم تسجيل الدخول من جهاز جديد: $device.\nإن لم تكن أنت فغيّر كلمة المرور فورًا."
        else "New sign-in to Kanz" to "A new phone signed in: $device.\nIf it wasn't you, change your password now."
    fun passwordChanged(ar: Boolean) = if (ar) "تم تغيير كلمة المرور في كنز" to "تم تغيير كلمة المرور وتسجيل الخروج من كل الأجهزة.\nإن لم تكن أنت فأعد تعيينها فورًا."
        else "Your Kanz password changed" to "Your password was changed and every device was signed out.\nIf it wasn't you, reset it now."
}
