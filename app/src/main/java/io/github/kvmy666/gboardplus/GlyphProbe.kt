package io.github.kvmy666.gboardplus

import android.view.View

/**
 * Test seam: the most recently built clipboard-history content view.
 *
 * The vault is created inside a PopupWindow that nothing keeps a reference to, so a
 * Robolectric test cannot walk it without this. Production never reads the field; it is
 * only written in [GboardPlusHook.showClipboardPopup] after the view tree is built.
 */
internal object GlyphProbe {
    @Volatile var lastVaultContent: View? = null
    @Volatile var lastEntryOptionsContent: View? = null
}
