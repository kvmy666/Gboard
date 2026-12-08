package io.github.kvmy666.gboardplus

/**
 * One emoji site on a module surface, and the Lucide vector used for it in icon mode.
 *
 * This table is the single source the unit tests read: every drawable named here must
 * exist, and no two toolbar buttons may share one. The Hook maps the same emoji to the
 * same drawable at build time; [site] keeps duplicate emoji (📋 is both the toolbar
 * clipboard button and the selection-bar Copy chip) distinguishable for the tests.
 */
object GlyphTable {

    data class Glyph(val site: String, val emoji: String, val drawable: String)

    /** Toolbar buttons, in the order buildToolbar adds them. */
    val toolbar: List<Glyph> = listOf(
        Glyph("toolbar.clipboard", "📋", "ic_clipboard"),
        Glyph("toolbar.select", "✂️", "ic_select_all"),
        // Distinct arrows: one shared drawable made left and right look identical, and a
        // mirrored copy would point the right arrow the wrong way.
        Glyph("toolbar.cursor_left", "⬅️", "ic_lucide_arrow_left"),
        Glyph("toolbar.cursor_right", "➡️", "ic_lucide_arrow_right"),
        Glyph("toolbar.select_mode", "🖍️", "ic_select_mode"),
        Glyph("toolbar.trackpad", "🕹️", "ic_trackpad"),
        Glyph("toolbar.undo", "↩️", "ic_undo_2"),
        Glyph("toolbar.shortcut", "⭐", "ic_shortcut"),
        Glyph("toolbar.paste", "📥", "ic_paste"),
    )

    /** Floating selection bar, vault, entry options and settings row glyphs. */
    val otherSites: List<Glyph> = listOf(
        // Floating selection bar
        Glyph("selection.grip", "⋮⋮", "ic_lucide_grip_vertical"),
        Glyph("selection.cut", "✂️", "ic_lucide_scissors"),
        Glyph("selection.copy", "📋", "ic_copy"),
        Glyph("selection.paste", "📥", "ic_paste"),
        Glyph("selection.all", "🔳", "ic_lucide_square_dashed"),
        // Clipboard history (vault) chrome
        Glyph("vault.header", "📋", "ic_clipboard"),
        Glyph("vault.close", "✕", "ic_lucide_x"),
        Glyph("vault.tab_all", "🗂️", "ic_lucide_list"),
        Glyph("vault.tab_favorites", "❣️", "ic_lucide_heart"),
        Glyph("vault.sort", "⇅", "ic_lucide_arrow_up_down"),
        Glyph("vault.search", "🔍", "ic_lucide_search"),
        Glyph("vault.delete", "🗑", "ic_lucide_trash_2"),
        Glyph("vault.undo", "↩", "ic_undo_button"),
        Glyph("vault.load_more", "♾️", "ic_lucide_chevrons_down"),
        Glyph("vault.search_close", "✕", "ic_lucide_x"),
        Glyph("vault.row_pinned", "📌", "ic_lucide_pin"),
        Glyph("vault.row_favorite", "❣️", "ic_lucide_heart"),
        Glyph("vault.row_menu", "⋮", "ic_lucide_ellipsis_vertical"),
        // Entry options
        Glyph("entry.pin", "📌", "ic_lucide_pin"),
        Glyph("entry.unpin", "📌", "ic_lucide_pin_off"),
        Glyph("entry.favorite", "❣️", "ic_lucide_heart"),
        Glyph("entry.unfavorite", "❣️", "ic_lucide_heart_off"),
        Glyph("entry.delete", "🗑", "ic_lucide_trash_2"),
        // Settings Lead() rows (drawable passed by resource id in MainActivity)
        Glyph("settings.toolbar", "⌨️", "ic_toolbar"),
        Glyph("settings.icons", "🎨", "ic_icons"),
        Glyph("settings.height", "📏", "ic_height"),
        Glyph("settings.button_size", "🔘", "ic_button_size"),
        Glyph("settings.clipboard", "📋", "ic_clipboard"),
        Glyph("settings.paste", "📥", "ic_paste"),
        Glyph("settings.select_all", "⬛", "ic_select_all"),
        Glyph("settings.cursor", "↔️", "ic_cursor"),
        Glyph("settings.trackpad", "🕹️", "ic_trackpad"),
        Glyph("settings.vibration", "📳", "ic_vibration"),
        Glyph("settings.sensitivity", "🎚️", "ic_sensitivity"),
        Glyph("settings.select_mode", "🖍️", "ic_select_mode"),
        Glyph("settings.shortcut", "⭐", "ic_shortcut"),
        Glyph("settings.full_text", "📝", "ic_full_text"),
        Glyph("settings.images", "🖼️", "ic_images"),
        Glyph("settings.screenshots", "📸", "ic_screenshots"),
        Glyph("settings.copy", "📎", "ic_copy"),
        Glyph("settings.undo", "↩️", "ic_undo"),
        Glyph("settings.undo_button", "↩️", "ic_undo_button"),
        Glyph("settings.shake", "📱", "ic_shake"),
        Glyph("settings.speed", "🌀", "ic_speed"),
    )

    val sites: List<Glyph> = toolbar + otherSites
}

/**
 * Static icon resource -> its one-shot animated-vector.
 *
 * Compose needs a compile-time resource id, so this mirror of res/drawable stays explicit
 * rather than string-built. Every entry has an avd_* companion (AnimatedVectorRulesTest).
 */
object GlyphAvds {
    private val byIcon: Map<Int, Int> = mapOf(
        R.drawable.ic_toolbar to R.drawable.avd_ic_toolbar,
        R.drawable.ic_icons to R.drawable.avd_ic_icons,
        R.drawable.ic_height to R.drawable.avd_ic_height,
        R.drawable.ic_button_size to R.drawable.avd_ic_button_size,
        R.drawable.ic_clipboard to R.drawable.avd_ic_clipboard,
        R.drawable.ic_paste to R.drawable.avd_ic_paste,
        R.drawable.ic_select_all to R.drawable.avd_ic_select_all,
        R.drawable.ic_cursor to R.drawable.avd_ic_cursor,
        R.drawable.ic_trackpad to R.drawable.avd_ic_trackpad,
        R.drawable.ic_vibration to R.drawable.avd_ic_vibration,
        R.drawable.ic_sensitivity to R.drawable.avd_ic_sensitivity,
        R.drawable.ic_select_mode to R.drawable.avd_ic_select_mode,
        R.drawable.ic_shortcut to R.drawable.avd_ic_shortcut,
        R.drawable.ic_full_text to R.drawable.avd_ic_full_text,
        R.drawable.ic_images to R.drawable.avd_ic_images,
        R.drawable.ic_screenshots to R.drawable.avd_ic_screenshots,
        R.drawable.ic_copy to R.drawable.avd_ic_copy,
        R.drawable.ic_undo to R.drawable.avd_ic_undo,
        R.drawable.ic_undo_button to R.drawable.avd_ic_undo_button,
        R.drawable.ic_shake to R.drawable.avd_ic_shake,
        R.drawable.ic_speed to R.drawable.avd_ic_speed,
    )

    fun forIcon(icon: Int): Int? = byIcon[icon]
}
