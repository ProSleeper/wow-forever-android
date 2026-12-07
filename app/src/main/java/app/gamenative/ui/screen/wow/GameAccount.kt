package app.gamenative.ui.screen.wow

import android.content.Context
import java.io.File

/**
 * The WoW game account to log into, for a Battle.net login that holds several (WoW1, WoW2, ...). WoW can keep the
 * accounts it has seen in Config.wtf as `SET accountList "!WoW1|WoW2|WoW3|"`, the `!` marking the chosen one. The
 * launcher marks the account picked here before every launch, so WoW starts with it chosen. Whether WoW then skips its
 * account picker or only preselects the account is up to WoW (user request, 2026-12-07; an old post says it skips it).
 * Auto leaves Config.wtf as WoW wrote it.
 *
 * With the launcher's password login (login.txt) WoW writes no accountList at all, so the menu falls back to the
 * names Battle.net gives game accounts, WoW1 to WoW5, and the launcher writes the line with just the picked one.
 */
internal object GameAccount {
    private const val KEY = "game_account"
    internal const val CONFIG_KEY = "accountList"

    /** Battle.net's names for a login's game accounts, offered while WoW hasn't listed the real ones. */
    val DEFAULT_NAMES = (1..5).map { "WoW$it" }

    /** The account picked in the launcher, or null for Auto. */
    fun saved(context: Context): String? = prefs(context).getString(KEY, null)

    fun save(context: Context, account: String?) {
        prefs(context).edit().apply { if (account == null) remove(KEY) else putString(KEY, account) }.apply()
    }

    /** The accounts WoW has listed in the install at [root], in its order; empty when it hasn't listed any. */
    fun listed(root: File): List<String> =
        runCatching { File(root, "${WowClientDownloader.FLAVOR_DIR}/WTF/Config.wtf").takeIf { it.isFile }?.readLines() }
            .getOrNull()
            ?.let(::accountListValue)
            ?.let(::accounts)
            .orEmpty()

    /** What the menu offers: the accounts WoW listed, or Battle.net's usual names when it listed none. */
    fun choices(root: File): List<String> = listed(root).ifEmpty { DEFAULT_NAMES }

    /**
     * The menu item that asks for the name instead: game accounts made before Battle.net (or renamed ones) have their
     * own names, like the ones WoW's account picker shows, so WoW1.. doesn't fit them (user, 2026-12-07).
     */
    const val TYPE_IN = "\u0000type-in"

    /** [input] as an account name, or null when it's empty or has a character that would break the accountList line. */
    fun cleanName(input: String): String? =
        input.trim().removePrefix("!").trim().takeIf { it.isNotEmpty() && it.none { c -> c == '|' || c == '"' || c.isISOControl() } }

    /** What's between the quotes of the `SET accountList` line in [lines], if there is one. */
    fun accountListValue(lines: List<String>): String? =
        lines.firstOrNull { it.startsWith("SET $CONFIG_KEY ", ignoreCase = true) }
            ?.substringAfter(' ')?.substringAfter(' ')?.trim()?.trim('"')

    /** The account names in an accountList value, without the `!` mark. */
    fun accounts(value: String): List<String> =
        value.split('|').map { it.trim().removePrefix("!") }.filter { it.isNotEmpty() }

    /** [value] with only [account] marked, or null when the list doesn't have it (so the line is left alone). */
    fun markChosen(value: String, account: String): String? {
        val names = accounts(value)
        if (account !in names) return null
        return names.joinToString("") { if (it == account) "!$it|" else "$it|" }
    }

    /**
     * The accountList value to write for [account] given the [lines] of Config.wtf: the list WoW wrote with [account]
     * marked, or just [account] when WoW wrote none. Null to leave the file alone (WoW's list doesn't have it).
     */
    fun valueFor(lines: List<String>, account: String): String? {
        val written = accountListValue(lines)
        return if (written == null || accounts(written).isEmpty()) "!$account|" else markChosen(written, account)
    }

    /** The most UTF-8 bytes the browser-login helper takes for a name (BRIDGE_ACCOUNT_LIMIT in protocol.h). */
    private const val HELPER_LIMIT = 64

    /**
     * The line the browser-login helper reads after its port and nonce: the picked account and LF, which it writes to
     * Battle.net's `GAME_ACCOUNT`. Empty for Auto, or a name the helper would refuse, so WoW asks as before.
     */
    fun requestLine(context: Context): ByteArray = requestLine(saved(context))

    fun requestLine(account: String?): ByteArray =
        account?.let(::cleanName)?.toByteArray(Charsets.UTF_8)?.takeIf { it.size <= HELPER_LIMIT }
            ?.plus('\n'.code.toByte()) ?: ByteArray(0)

    private fun prefs(context: Context) = context.getSharedPreferences("wow_forever", Context.MODE_PRIVATE)
}
