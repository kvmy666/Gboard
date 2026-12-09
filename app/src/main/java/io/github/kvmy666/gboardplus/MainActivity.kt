package io.github.kvmy666.gboardplus

import android.content.res.ColorStateList
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

private val Accent = Color(0xFFF03971)
private val LocalUseIcons = compositionLocalOf { false }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        GbpPrefs.ensureDefaults(this)
        GbpPrefs.publish(this)
        setContent {
            val ctx = LocalContext.current
            val dark = isSystemInDarkTheme()
            val scheme = when {
                Build.VERSION.SDK_INT >= 31 ->
                    if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                dark -> darkColorScheme(primary = Accent, secondary = Accent, tertiary = Accent)
                else -> lightColorScheme(primary = Accent, secondary = Accent, tertiary = Accent)
            }
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SettingsScreen()
                }
            }
        }
    }
}

private class PrefState(private val ctx: android.content.Context) {
    private val prefs = GbpPrefs.prefs(ctx)
    // Observable backing so the switches/rows recompose when a value changes.
    val map = mutableStateMapOf<String, String>()

    fun load(): PrefState { for ((k, v) in prefs.all) map[k] = v.toString(); return this }
    fun str(key: String, def: String) = map[key] ?: def
    fun bool(key: String, def: Boolean) = (map[key] ?: def.toString()).toBoolean()
    fun f(key: String, def: Float) = map[key]?.toFloatOrNull() ?: def
    fun i(key: String, def: Int) = map[key]?.toIntOrNull() ?: def

    fun setBool(key: String, v: Boolean) { prefs.edit().putBoolean(key, v).apply(); map[key] = v.toString(); publishAsync() }
    fun setStr(key: String, v: String) { prefs.edit().putString(key, v).apply(); map[key] = v; publishAsync() }

    // Publishing shells out to `su`, so never block the main thread on it.
    private fun publishAsync() { Thread { GbpPrefs.publish(ctx) }.start() }
}

@Composable
internal fun SettingsScreen() {
    val ctx = LocalContext.current
    val st = remember { PrefState(ctx).load() }
    var loaded by remember { mutableStateOf<Boolean?>(null) }
    var aeActive by remember { mutableStateOf(GbpPrefs.aeKeyboardTweakActive(ctx)) }
    var busy by remember { mutableStateOf(false) }
    val root = remember { GbpPrefs.isRootAvailable() }

    fun probe() { loaded = null; GbpPrefs.pingHook(ctx) { loaded = it } }
    LaunchedEffect(Unit) { probe() }

    var showRestart by remember { mutableStateOf(false) }
    if (showRestart) {
        AlertDialog(
            onDismissRequest = { showRestart = false },
            title = { Text(stringResource(R.string.restart_title)) },
            text = { Text(stringResource(R.string.restart_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    showRestart = false
                    if (root) { busy = true; Thread { GbpPrefs.forceStopGboardRoot(ctx); Thread.sleep(1000); busy = false }.start() }
                }) { Text(stringResource(if (root) R.string.gbp_force_stop else R.string.common_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showRestart = false; GbpPrefs.openAppInfo(ctx, GbpPrefs.GBOARD_PKG) }) { Text(stringResource(R.string.common_app_info)) }
            }
        )
    }

    CompositionLocalProvider(LocalUseIcons provides st.bool("toolbar_use_icons", false)) {
    LazyColumn(
        modifier = Modifier.testTag("settings_list"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Accent, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.settings_subtitle),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        item {
            InfoCard(tint = if (loaded == true) Accent.copy(alpha = 0.12f) else Color(0x22FF9800)) {
                Text(
                    stringResource(
                        when (loaded) {
                            true -> R.string.gbp_loaded_title
                            false -> R.string.gbp_not_loaded_title
                            null -> R.string.gbp_checking
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                )
                if (loaded == false) {
                    Text(stringResource(R.string.gbp_not_loaded_desc), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (root) {
                            CompactButton(stringResource(if (busy) R.string.common_working else R.string.gbp_force_stop), !busy) {
                                busy = true
                                Thread { GbpPrefs.forceStopGboardRoot(ctx); Thread.sleep(1200); busy = false; probe() }.start()
                            }
                        } else {
                            CompactOutline(stringResource(R.string.gbp_open_app_info)) { GbpPrefs.openAppInfo(ctx, GbpPrefs.GBOARD_PKG) }
                        }
                        CompactText(stringResource(R.string.gbp_recheck)) { probe() }
                    }
                }
            }
        }

        if (aeActive) {
            item {
                InfoCard(tint = Color(0x22FF9800)) {
                    Text(stringResource(R.string.ae_detected_title),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.ae_detected_desc),
                        style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (root) {
                            CompactButton(stringResource(if (busy) R.string.common_working else R.string.ae_disable), !busy) {
                                busy = true
                                Thread {
                                    GbpPrefs.disableAeKeyboardTweakRoot(ctx); Thread.sleep(400)
                                    aeActive = GbpPrefs.aeKeyboardTweakActive(ctx); busy = false
                                }.start()
                            }
                        }
                        CompactOutline(stringResource(R.string.ae_open_settings)) { GbpPrefs.openAppInfo(ctx, GbpPrefs.AE_PKG) }
                    }
                }
            }
        }

        item { SectionTitle(stringResource(R.string.section_toolbar)) }
        item { Toggle(R.drawable.ic_toolbar, stringResource(R.string.toolbar_title), stringResource(R.string.toolbar_desc), st.bool("keyboard_enhancer_enabled", true)) { st.setBool("keyboard_enhancer_enabled", it) } }
        item { Toggle(R.drawable.ic_icons, stringResource(R.string.icons_title), stringResource(R.string.icons_desc), st.bool("toolbar_use_icons", false), testTag = "toggle_icons") { st.setBool("toolbar_use_icons", it); showRestart = true } }
        item { Stepper(R.drawable.ic_height, stringResource(R.string.height_title), st.f("toolbar_height_multiplier", 1.0f)) { st.setStr("toolbar_height_multiplier", it.toString()) } }
        item { Stepper(R.drawable.ic_button_size, stringResource(R.string.button_size_title), st.f("toolbar_button_multiplier", 1.0f)) { st.setStr("toolbar_button_multiplier", it.toString()) } }

        item { SectionTitle(stringResource(R.string.section_buttons)) }
        item { Toggle(R.drawable.ic_clipboard, stringResource(R.string.clipboard_title), stringResource(R.string.clipboard_desc), st.bool("btn_clipboard_enabled", true)) { st.setBool("btn_clipboard_enabled", it) } }
        item { Toggle(R.drawable.ic_paste, stringResource(R.string.paste_title), stringResource(R.string.paste_desc), st.bool("btn_paste_enabled", true)) { st.setBool("btn_paste_enabled", it) } }
        item { Toggle(R.drawable.ic_select_all, stringResource(R.string.select_all_title), stringResource(R.string.select_all_desc), st.bool("btn_selectall_enabled", true)) { st.setBool("btn_selectall_enabled", it) } }
        item { Toggle(R.drawable.ic_cursor, stringResource(R.string.cursor_title), stringResource(R.string.cursor_desc), st.bool("btn_cursor_enabled", false)) { st.setBool("btn_cursor_enabled", it) } }
        item { Toggle(R.drawable.ic_trackpad, stringResource(R.string.trackpad_title), stringResource(R.string.trackpad_desc), st.bool("btn_trackpad_enabled", true)) { st.setBool("btn_trackpad_enabled", it) } }
        if (st.bool("btn_trackpad_enabled", true)) {
            item { Toggle(R.drawable.ic_vibration, stringResource(R.string.stick_vibration_title), stringResource(R.string.stick_vibration_desc), st.bool("trackpad_haptics_enabled", true)) { st.setBool("trackpad_haptics_enabled", it) } }
            item { Stepper(R.drawable.ic_sensitivity, stringResource(R.string.trackpad_sensitivity_title), st.f("trackpad_sensitivity", 1.0f)) { st.setStr("trackpad_sensitivity", it.toString()) } }
            item { Toggle(R.drawable.ic_select_mode, stringResource(R.string.select_mode_title), stringResource(R.string.select_mode_desc), st.bool("btn_selectmode_enabled", true)) { st.setBool("btn_selectmode_enabled", it) } }
        }
        item { Toggle(R.drawable.ic_shortcut, stringResource(R.string.shortcut_title), stringResource(R.string.shortcut_desc), st.bool("btn_shortcut_enabled", true)) { st.setBool("btn_shortcut_enabled", it) } }
        if (st.bool("btn_shortcut_enabled", true)) {
            item { TextField(stringResource(R.string.shortcut1_title), st.str("shortcut_text_1", "")) { st.setStr("shortcut_text_1", it) } }
            item { TextField(stringResource(R.string.shortcut2_title), st.str("shortcut_text_2", "")) { st.setStr("shortcut_text_2", it) } }
        }

        item { SectionTitle(stringResource(R.string.section_clipboard)) }
        if (st.bool("btn_clipboard_enabled", true)) {
            item { NumberField(stringResource(R.string.clipboard_max_title), st.str("clipboard_max_entries", "500")) { st.setStr("clipboard_max_entries", it) } }
        }
        item { Toggle(R.drawable.ic_full_text, stringResource(R.string.full_text_title), stringResource(R.string.full_text_desc), st.bool("clip_full_text_enabled", true)) { st.setBool("clip_full_text_enabled", it) } }

        item { SectionTitle(stringResource(R.string.section_images)) }
        item { Toggle(R.drawable.ic_images, stringResource(R.string.images_title), stringResource(R.string.images_desc), st.bool("clip_images_enabled", false)) { st.setBool("clip_images_enabled", it) } }
        if (st.bool("clip_images_enabled", false)) {
            item { Choice(stringResource(R.string.images_max_title), stringArrayResource(R.array.images_max_entries_values).toList(), st.str("clip_img_max_entries", "50")) { st.setStr("clip_img_max_entries", it) } }
            item { Choice(stringResource(R.string.images_max_mb_title), stringArrayResource(R.array.images_max_mb_values).toList(), st.str("clip_img_max_mb", "100")) { st.setStr("clip_img_max_mb", it) } }
        }
        item { Toggle(R.drawable.ic_screenshots, stringResource(R.string.screenshots_title), stringResource(R.string.screenshots_desc), st.bool("shot_capture_enabled", false)) { st.setBool("shot_capture_enabled", it) } }
        if (st.bool("shot_capture_enabled", false)) {
            item { Toggle(R.drawable.ic_copy, stringResource(R.string.screenshot_copy_title), stringResource(R.string.screenshot_copy_desc), st.bool("shot_to_clipboard_enabled", false)) { st.setBool("shot_to_clipboard_enabled", it) } }
        }

        item { SectionTitle(stringResource(R.string.section_vibration)) }
        item { IntSlider(R.drawable.ic_vibration, stringResource(R.string.vibration_title), st.i("vibration_strength", 100), 0..100, 19) { st.setStr("vibration_strength", it.toString()) } }

        item { SectionTitle(stringResource(R.string.section_undo)) }
        item { Toggle(R.drawable.ic_undo, stringResource(R.string.undo_title), stringResource(R.string.undo_desc), st.bool("undo_enabled", true)) { st.setBool("undo_enabled", it) } }
        if (st.bool("undo_enabled", true)) {
            item { Toggle(R.drawable.ic_undo_button, stringResource(R.string.undo_button_title), stringResource(R.string.undo_button_desc), st.bool("undo_button_enabled", true)) { st.setBool("undo_button_enabled", it) } }
            item { Toggle(R.drawable.ic_shake, stringResource(R.string.shake_undo_title), stringResource(R.string.shake_undo_desc), st.bool("shake_undo_enabled", true)) { st.setBool("shake_undo_enabled", it) } }
            if (st.bool("shake_undo_enabled", true)) {
                item { FloatSlider(R.drawable.ic_speed, stringResource(R.string.shake_sensitivity_title), st.f("shake_sensitivity", 1.0f), 0.1f..2.0f, 18) { st.setStr("shake_sensitivity", it.toString()) } }
            }
        }

        item {
            Text(
                stringResource(if (root) R.string.footer_root else R.string.footer_no_root),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
    }
}

@Composable
private fun InfoCard(tint: Color, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = tint)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = Accent, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp))
}

private val glyphLogOnce = java.util.Collections.synchronizedSet(HashSet<String>())

private fun logGlyphFailure(what: String, t: Throwable) {
    val key = "$what|${t.javaClass.name}|${t.message}"
    if (glyphLogOnce.add(key)) {
        Log.w("GboardPlus", "settings icon $what failed: ${t.javaClass.simpleName}: ${t.message}")
    }
}

/** Loads an AVD through the framework; any failure falls back to the static icon. */
private fun loadGlyphDrawable(ctx: android.content.Context, @DrawableRes id: Int): Drawable? =
    try {
        ctx.resources.getDrawable(id, ctx.theme)
    } catch (t: Throwable) {
        val name = try { ctx.resources.getResourceEntryName(id) } catch (_: Throwable) { "id=$id" }
        logGlyphFailure(name, t)
        null
    }

@Composable
private fun Lead(@DrawableRes icon: Int, pulse: Boolean = false) {
    // The row glyph mirrors the toolbar choice: icon when icons are on, emoji when off.
    val emoji = when (icon) {
        R.drawable.ic_toolbar -> "⌨️"
        R.drawable.ic_icons -> "🎨"
        R.drawable.ic_height -> "📏"
        R.drawable.ic_button_size -> "🔘"
        R.drawable.ic_clipboard -> "📋"
        R.drawable.ic_paste -> "📥"
        R.drawable.ic_select_all -> "⬛"
        R.drawable.ic_cursor -> "↔️"
        R.drawable.ic_trackpad -> "🕹️"
        R.drawable.ic_vibration -> "📳"
        R.drawable.ic_sensitivity -> "🎚️"
        R.drawable.ic_select_mode -> "🖍️"
        R.drawable.ic_shortcut -> "⭐"
        R.drawable.ic_full_text -> "📝"
        R.drawable.ic_images -> "🖼️"
        R.drawable.ic_screenshots -> "📸"
        R.drawable.ic_copy -> "📎"
        R.drawable.ic_undo -> "↩️"
        R.drawable.ic_undo_button -> "↩️"
        R.drawable.ic_shake -> "📱"
        R.drawable.ic_speed -> "🌀"
        else -> "•"
    }
    Box(Modifier.padding(end = 12.dp).size(24.dp), contentAlignment = Alignment.Center) {
        if (LocalUseIcons.current) {
            val ctx = LocalContext.current
            val avd = GlyphAvds.forIcon(icon)
            // Compose's animatedVectorResource throws at composition on a property it does
            // not know and has no catchable fallback; the framework loader is fail-silent.
            val drawable = remember(avd) { avd?.let { loadGlyphDrawable(ctx, it) } }
            if (drawable != null) {
                val tint = MaterialTheme.colorScheme.onSurface
                // Play once each time this row's toggle changes; start and end frames are
                // the static icon, so the row is still while untouched.
                var lastPulse by remember { mutableStateOf(pulse) }
                LaunchedEffect(pulse) {
                    if (pulse == lastPulse) return@LaunchedEffect
                    lastPulse = pulse
                    try {
                        (drawable as? Animatable)?.start()
                    } catch (t: Throwable) {
                        logGlyphFailure("avd start", t)
                    }
                }
                AndroidView(
                    factory = { c ->
                        ImageView(c).apply {
                            setImageDrawable(drawable)
                            scaleType = ImageView.ScaleType.CENTER_INSIDE
                            imageTintList = ColorStateList.valueOf(tint.toArgb())
                        }
                    },
                    modifier = Modifier.size(24.dp).testTag("settings_lead_icon")
                )
            } else {
                Icon(painterResource(icon), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
        } else {
            Text(emoji, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Toggle(@DrawableRes icon: Int, title: String, desc: String, checked: Boolean, testTag: String? = null, onChange: (Boolean) -> Unit) {
    var pulse by remember { mutableStateOf(false) }
    var lastChecked by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        if (checked != lastChecked) { lastChecked = checked; pulse = !pulse }
    }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Lead(icon, pulse)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange, modifier = if (testTag == null) Modifier else Modifier.testTag(testTag))
        }
    }
}

@Composable
private fun Stepper(@DrawableRes icon: Int, title: String, multiplier: Float, onChange: (Float) -> Unit) {
    var v by remember { mutableStateOf(multiplier) }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Lead(icon)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.stepper_value, "%.2f".format(v)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { v = (v / 1.12f).coerceAtLeast(0.35f); onChange(v) }) { Text(stringResource(R.string.stepper_decrease)) }
            Text("  ")
            OutlinedButton(onClick = { v = (v * 1.12f).coerceAtMost(3.0f); onChange(v) }) { Text(stringResource(R.string.stepper_increase)) }
        }
    }
}

@Composable
private fun IntSlider(@DrawableRes icon: Int, title: String, value: Int, range: IntRange, steps: Int, onChange: (Int) -> Unit) {
    var v by remember { mutableStateOf(value.toFloat()) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lead(icon); Text(stringResource(R.string.slider_value_int, title, v.toInt()), style = MaterialTheme.typography.bodyMedium)
            }
            Slider(value = v, onValueChange = { v = it }, valueRange = range.first.toFloat()..range.last.toFloat(),
                steps = steps, onValueChangeFinished = { onChange(v.toInt()) })
        }
    }
}

@Composable
private fun FloatSlider(@DrawableRes icon: Int, title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    var v by remember { mutableStateOf(value) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lead(icon); Text(stringResource(R.string.slider_value_float, title, "%.1f".format(v)), style = MaterialTheme.typography.bodyMedium)
            }
            Slider(value = v, onValueChange = { v = it }, valueRange = range, steps = steps,
                onValueChangeFinished = { onChange((Math.round(v * 10f) / 10f)) })
        }
    }
}

@Composable
private fun TextField(label: String, value: String, onChange: (String) -> Unit) {
    var v by remember { mutableStateOf(value) }
    Card(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = v, onValueChange = { v = it; onChange(it) },
            label = { Text(label) }, modifier = Modifier.fillMaxWidth().padding(8.dp), maxLines = 3
        )
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    var v by remember { mutableStateOf(value) }
    Card(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = v, onValueChange = { v = it.filter { c -> c.isDigit() }; onChange(v) },
            label = { Text(label) }, modifier = Modifier.fillMaxWidth().padding(8.dp), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
    }
}

@Composable
private fun Choice(title: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                options.forEach { opt ->
                    if (opt == selected) CompactButton(opt, true) { onSelect(opt) }
                    else CompactText(opt) { onSelect(opt) }
                }
            }
        }
    }
}

@Composable
private fun CompactButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled) { Text(text, style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun CompactOutline(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text(text, style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun CompactText(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(text, style = MaterialTheme.typography.labelMedium) }
}
