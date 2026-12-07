package app.gamenative.ui.screen.wow

import android.content.Context

/**
 * The WoW game account to sign in with, for a Battle.net login that holds several (user request, 2026-12-07). With
 * browser login the launcher hands the name to the session helper, which writes it to Battle.net's `GAME_ACCOUNT`
 * launch option the way the Battle.net app does, so WoW signs straight into that account without its account list.
 * Auto leaves the value out, and WoW asks as before.
 *
 * The name is the one WoW's account list shows, such as an old account's own name; for accounts without one that is
 * WoW1, WoW2 and so on. The account's place in the list doesn't work for named ones (tested on the user's phone).
 * Marking the account in Config.wtf's accountList, tried first, made no difference, and was removed.
 */
internal object GameAccount {
    private const val KEY = "game_account"

    /** The menu item that asks for the name. */
    const val TYPE_IN = "\u0000type-in"

    /** The most UTF-8 bytes the browser-login helper takes for a name (BRIDGE_ACCOUNT_LIMIT in protocol.h). */
    private const val HELPER_LIMIT = 64

    /** The account picked in the launcher, or null for Auto. */
    fun saved(context: Context): String? = prefs(context).getString(KEY, null)

    fun save(context: Context, account: String?) {
        prefs(context).edit().apply { if (account == null) remove(KEY) else putString(KEY, account) }.apply()
    }

    /** [input] as an account name, or null when it's empty or has a character the helper refuses. */
    fun cleanName(input: String): String? =
        input.trim().removePrefix("!").trim().takeIf { it.isNotEmpty() && it.none { c -> c == '|' || c == '"' || c.isISOControl() } }

    /**
     * The line the browser-login helper reads after its port and nonce: the picked account and LF, which it writes to
     * Battle.net's `GAME_ACCOUNT`. Empty for Auto, or a name the helper would refuse, so WoW asks as before.
     */
    fun requestLine(context: Context): ByteArray = requestLine(saved(context))

    fun requestLine(account: String?): ByteArray =
        account?.let(::cleanName)?.toByteArray(Charsets.UTF_8)?.takeIf { it.size <= HELPER_LIMIT }
            ?.plus('\n'.code.toByte()) ?: ByteArray(0)

    private fun prefs(context: Context) =
        context.getSharedPreferences("wow_forever", Context.MODE_PRIVATE)
}
