package com.brumeh.retrosetup.achievements

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The server refused the sign-in (wrong password, expired token), as opposed to no connection. */
class RaRejected(message: String) : Exception(message)

/** A RetroAchievements account as the server returned it ([user] is the case-corrected name). */
data class RaLogin(val user: String, val token: String, val score: Int = 0, val softcore: Int = 0)

/**
 * RetroAchievements' Connect API, the one emulators use: `login2` trades the password (once) or the
 * token for the account's token. One token per account serves every emulator; it lasts a year and
 * each token login extends it.
 */
object RaApi {
    private const val CONNECT = "https://retroachievements.org/dorequest.php"

    /** Signs in with [password] or [token]. The password goes in the POST body, never the URL. */
    fun login(user: String, userAgent: String, password: String? = null, token: String? = null): Result<RaLogin> = runCatching {
        val body = listOfNotNull("r" to "login2", "u" to user, password?.let { "p" to it }, token?.let { "t" to it })
            .joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
        val conn = (URL(CONNECT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val text = (if (conn.responseCode < 400) conn.inputStream else conn.errorStream).bufferedReader().use { it.readText() }
        parse(text).getOrThrow()
    }

    /** `{"Success":true,"User":..,"Token":..,"Score":..}`, or the server's error text. */
    fun parse(json: String): Result<RaLogin> = runCatching {
        val o = Json.parseToJsonElement(json).jsonObject
        fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        if (o["Success"]?.jsonPrimitive?.booleanOrNull != true) throw RaRejected(s("Error") ?: "sign-in failed")
        RaLogin(s("User") ?: error("no user"), s("Token") ?: error("no token"), o["Score"]?.jsonPrimitive?.intOrNull ?: 0, o["SoftcoreScore"]?.jsonPrimitive?.intOrNull ?: 0)
    }
}

/**
 * Achievement settings per emulator, from each one's source (see the research notes): the user
 * name and token, never the password. A null [login] signs out: achievements off, account cleared.
 */
object RaConfig {
    fun retroArch(login: RaLogin?, hardcore: Boolean): Map<String, String> = mapOf(
        "cheevos_enable" to (login != null).toString(),
        "cheevos_username" to login?.user.orEmpty(),
        "cheevos_token" to login?.token.orEmpty(),
        "cheevos_password" to "",
        "cheevos_hardcore_mode_enable" to hardcore.toString(),
    )

    /** ppsspp.ini; the token itself goes in PSP/SYSTEM/[PPSSPP_TOKEN_FILE]. */
    fun ppsspp(login: RaLogin?, hardcore: Boolean) = mapOf(
        "Achievements" to mapOf(
            "AchievementsEnable" to tf(login != null),
            "AchievementsUserName" to login?.user.orEmpty(),
            "AchievementsChallengeMode" to tf(hardcore),
        ),
    )

    const val PPSSPP_TOKEN_FILE = "ppsspp_retroachievements.dat"

    /** Config/RetroAchievements.ini. */
    fun dolphin(login: RaLogin?, hardcore: Boolean) = mapOf(
        "Achievements" to mapOf(
            "Enabled" to tf(login != null),
            "Username" to login?.user.orEmpty(),
            "ApiToken" to login?.token.orEmpty(),
            "HardcoreEnabled" to tf(hardcore),
        ),
    )

    /** emu.cfg (booleans as yes/no). */
    fun flycast(login: RaLogin?, hardcore: Boolean) = mapOf(
        "achievements" to mapOf(
            "Enabled" to if (login != null) "yes" else "no",
            "UserName" to login?.user.orEmpty(),
            "Token" to login?.token.orEmpty(),
            "HardcoreMode" to if (hardcore) "yes" else "no",
        ),
    )

    /** ARMSX2's achievements.ini (its hardcore switch lives in private prefs: set inside ARMSX2). */
    fun armsx2(login: RaLogin?) = mapOf(
        "Achievements" to mapOf("Enabled" to (login != null).toString(), "Username" to login?.user.orEmpty(), "Token" to login?.token.orEmpty()),
    )

    private fun tf(on: Boolean) = if (on) "True" else "False"
}
