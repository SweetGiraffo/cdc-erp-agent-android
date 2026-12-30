package com.iitkgp.cdcagent.network

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Pure Kotlin SSL IMAP client for imap.gmail.com:993.
 * Uses Google App Password (16 chars) for zero-click ERP OTP retrieval with zero external dependencies.
 */
object GmailOtpClient {
    private const val HOST = "imap.gmail.com"
    private const val PORT = 993
    private val otpSixDigit = Regex("\\b(\\d{6})\\b")
    private val otpContextRegex = Regex("(?:is|OTP|Code)[:\\s]+(\\d{6})\\b", RegexOption.IGNORE_CASE)
    private val mimeEncodedWord = Regex("=\\?([^?]+)\\?([bBqQ])\\?([^?]+)\\?=")

    private class ImapSession(private val socket: SSLSocket) : AutoCloseable {
        private val reader = BufferedReader(InputStreamReader(socket.inputStream, StandardCharsets.UTF_8))
        private val writer = BufferedWriter(OutputStreamWriter(socket.outputStream, StandardCharsets.UTF_8))
        private var tagCounter = 0

        init {
            socket.soTimeout = 15000
            // Read server greeting
            reader.readLine()
        }

        fun command(cmd: String): List<String> {
            tagCounter++
            val tag = "A%04d".format(tagCounter)
            writer.write("$tag $cmd\r\n")
            writer.flush()

            val lines = mutableListOf<String>()
            while (true) {
                val line = reader.readLine() ?: break
                lines.add(line)
                if (line.startsWith("$tag ")) {
                    val upper = line.uppercase()
                    if (!upper.startsWith("$tag OK")) {
                        throw IOException("IMAP error: $line")
                    }
                    break
                }
            }
            return lines
        }

        fun login(email: String, appPassword: String) {
            val cleanEmail = escapeImap(email.trim())
            val cleanPwd = escapeImap(appPassword.replace(" ", "").trim())
            command("LOGIN \"$cleanEmail\" \"$cleanPwd\"")
        }

        fun selectInbox() {
            command("SELECT \"INBOX\"")
        }

        fun searchUids(criteria: String): Set<Long> {
            val result = mutableSetOf<Long>()
            try {
                val lines = command("UID SEARCH $criteria")
                for (line in lines) {
                    if (line.startsWith("* SEARCH", ignoreCase = true)) {
                        line.substringAfter("SEARCH", "")
                            .trim()
                            .split(Regex("\\s+"))
                            .mapNotNull { it.toLongOrNull() }
                            .forEach { result.add(it) }
                    }
                }
            } catch (_: Exception) {
            }
            return result
        }

        fun fetchMessageText(uid: Long): String {
            val lines = command("UID FETCH $uid (BODY.PEEK[HEADER.FIELDS (SUBJECT DATE FROM)] BODY.PEEK[TEXT])")
            return lines.joinToString("\n")
        }

        fun deleteUid(uid: Long) {
            try {
                command("UID STORE $uid +FLAGS (\\Deleted)")
                command("EXPUNGE")
            } catch (_: Exception) {
            }
        }

        private fun escapeImap(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"")

        override fun close() {
            try {
                command("LOGOUT")
            } catch (_: Exception) {
            }
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun openSession(gmail: String, appPassword: String): ImapSession {
        val cleanEmail = gmail.trim()
        val cleanPwd = appPassword.replace(" ", "").trim()
        if (cleanEmail.isBlank() || cleanPwd.isBlank()) {
            throw IOException("Gmail address and 16-character App Password are required.")
        }
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val socket = factory.createSocket(HOST, PORT) as SSLSocket
        socket.startHandshake()
        val session = ImapSession(socket)
        return try {
            session.login(cleanEmail, cleanPwd)
            session.selectInbox()
            session
        } catch (e: Exception) {
            session.close()
            throw IOException("Gmail IMAP login failed. Check your Gmail address and 16-character App Password. (${e.message})")
        }
    }

    private fun getAllOtpUids(session: ImapSession): Set<Long> {
        val uids = mutableSetOf<Long>()
        val queries = listOf(
            "SUBJECT \"OTP for Sign In\"",
            "SUBJECT \"OTP\"",
            "FROM \"erpkgp@iitkgp.ac.in\"",
            "FROM \"admin.erp@iitkgp.ac.in\"",
            "FROM \"iitkgp.ac.in\""
        )
        for (q in queries) {
            uids.addAll(session.searchUids(q))
        }
        return uids
    }

    suspend fun snapshotExistingOtpUids(gmail: String, appPassword: String): Set<Long> =
        withContext(Dispatchers.IO) {
            openSession(gmail, appPassword).use { session ->
                getAllOtpUids(session)
            }
        }

    suspend fun waitForNewOtp(
        gmail: String,
        appPassword: String,
        knownUids: Set<Long>,
        timeoutMs: Long = 55_000L,
        pollIntervalMs: Long = 2_000L
    ): Pair<String, Long> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val prevMax = knownUids.maxOrNull() ?: 0L
        openSession(gmail, appPassword).use { session ->
            while (System.currentTimeMillis() - start < timeoutMs) {
                delay(pollIntervalMs)
                session.selectInbox()
                val current = getAllOtpUids(session)
                if (current.isEmpty()) continue

                var candidates = current
                    .filter { it !in knownUids && it > prevMax }
                    .sortedDescending()

                if (candidates.isEmpty() && (System.currentTimeMillis() - start) > 12_000L) {
                    val newest = current.maxOrNull()
                    if (newest != null) candidates = listOf(newest)
                }

                for (uid in candidates) {
                    try {
                        val raw = session.fetchMessageText(uid)
                        val otp = extractOtp(raw)
                        if (!otp.isNullOrBlank()) {
                            return@withContext otp to uid
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        throw IOException("Timed out waiting for a new ERP OTP email in Gmail. Please try again or enter OTP manually.")
    }

    suspend fun deleteOtpEmail(gmail: String, appPassword: String, uid: Long) =
        withContext(Dispatchers.IO) {
            try {
                openSession(gmail, appPassword).use { session ->
                    session.deleteUid(uid)
                }
            } catch (_: Exception) {
            }
        }

    private fun decodeMimeWords(input: String): String {
        return mimeEncodedWord.replace(input) { match ->
            val encoding = match.groupValues[2].uppercase()
            val payload = match.groupValues[3]
            try {
                when (encoding) {
                    "B" -> String(Base64.decode(payload, Base64.DEFAULT), StandardCharsets.UTF_8)
                    "Q" -> payload.replace("_", " ").replace(Regex("=([0-9A-Fa-f]{2})")) {
                        it.groupValues[1].toInt(16).toChar().toString()
                    }
                    else -> match.value
                }
            } catch (_: Exception) {
                match.value
            }
        }
    }

    private fun extractOtp(rawMessage: String): String? {
        val decoded = decodeMimeWords(rawMessage)
        // 1. Check subject line first (skip IIT KGP pincode 721302)
        val subjectLine = decoded.lineSequence()
            .firstOrNull { it.trimStart().startsWith("Subject:", ignoreCase = true) } ?: ""
        otpSixDigit.findAll(subjectLine)
            .map { it.groupValues[1] }
            .firstOrNull { it != "721302" }
            ?.let { return it }

        // 2. Check explicit context pattern in body
        otpContextRegex.findAll(decoded)
            .map { it.groupValues[1] }
            .firstOrNull { it != "721302" }
            ?.let { return it }

        // 3. Fallback: first 6-digit number excluding 721302
        return otpSixDigit.findAll(decoded)
            .map { it.groupValues[1] }
            .firstOrNull { it != "721302" }
    }
}
