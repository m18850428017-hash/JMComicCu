package com.jmcomiccu.feature.main

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.data.AppSettings
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.GridView

/** Top-level tabs; [removable] tabs can be hidden from the navigation bar. */
enum class MainTab(@StringRes val labelRes: Int, val removable: Boolean) {
    Home(R.string.tab_home, false),
    Discover(R.string.tab_discover, true),
    Shelf(R.string.tab_shelf, true),
    Mine(R.string.tab_mine, false),
}

/** Icon of a tab. */
fun mainTabIcon(tab: MainTab): ImageVector = when (tab) {
    MainTab.Home -> MiuixIcons.Symbol.HomeScreen.vector()
    MainTab.Discover -> MiuixIcons.Symbol.GridView.vector()
    MainTab.Shelf -> MiuixIcons.Symbol.Book.vector()
    MainTab.Mine -> MiuixIcons.Symbol.Profile.vector()
}

/** Visible tabs in order and hidden tabs. */
data class NavLayout(val order: List<MainTab>, val hidden: List<MainTab>)

private fun parseTabs(csv: String): List<MainTab> =
    csv.split(",").mapNotNull { name -> MainTab.entries.firstOrNull { it.name == name } }.distinct()

/** Reads the navigation layout; tabs missing from both lists return to their default position. */
fun AppSettings.navLayout(): NavLayout {
    val all = MainTab.entries.toList()
    // Stored text is not trusted: a hand-edited or imported value must not be able
    // to hide Home or Mine and lock the user out.
    val hidden = parseTabs(navHidden).filter { it.removable }
    val saved = parseTabs(navOrder).filterNot { it in hidden }
    val order = saved.toMutableList()
    // A tab added in a later version is in neither saved list.
    all.filterNot { it in saved || it in hidden }.forEach { tab ->
        order.add(all.indexOf(tab).coerceAtMost(order.size), tab)
    }
    return NavLayout(order, hidden)
}
