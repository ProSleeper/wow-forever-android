package app.gamenative.ui.screen.wow

import android.content.Context
import java.io.File

/**
 * The WoW game account to log into, for a Battle.net login that holds several (WoW1, WoW2, ...). WoW keeps the
 * accounts it has seen in Config.wtf as `SET accountList "!WoW1|WoW2|WoW3|"`, the `!` marking the chosen one. The
 * launcher moves the `!` to the account picked here before every launch, so WoW starts with it chosen. Whether WoW
 * then skips its account picker or only preselects the account is up to WoW (user request, 2026-12-07; an old post
 * says it skips it). Auto leaves the line as WoW wrote it.
 */
internal object GameAccount {
    private const val KEY = "game_account"
    internal const val CONFIG_KEY = "accountList"

    /** The account picked in the launcher, or null for Auto. */
    fun saved(context: Context): String? = prefs(context).getString(KEY, null)

    fun save(context: Context, account: String?) {
        prefs(context).edit().apply { if (account == null) remove(KEY) else putString(KEY, account) }.apply()
    }

    /** The accounts WoW has listed in the install at [root], in its order; empty before the first login. */
    fun listed(root: File): List<String> =
        runCatching { File(root, "${WowClientDownloader.FLAVOR_DIR}/WTF/Config.wtf").takeIf { it.isFile }?.readLines() }
            .getOrNull()
            ?.let(::accountListValue)
            ?.let(::accounts)
            .orEmpty()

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

    private fun prefs(context: Context) = context.getSharedPreferences("wow_forever", Context.MODE_PRIVATE)
}
