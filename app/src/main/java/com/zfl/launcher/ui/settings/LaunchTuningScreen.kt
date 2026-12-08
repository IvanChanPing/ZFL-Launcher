package com.zfl.launcher.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zfl.launcher.settings.LaunchTuning
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Purpose: sliders for every part of the app open/close card animation (Settings → Animation tuning).
 * Invocation: SettingsRoute.LaunchTuning, from the main settings list.
 * Contract: each slider keeps its dragged value locally and saves once released; the home screen
 * picks the new values up on the next app open/close. "Reset" restores the shipped defaults.
 */
@Composable
fun LaunchTuningScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val t = settings.launchTuning
    fun save(change: (LaunchTuning) -> LaunchTuning) = vm.settings.update { it.copy(launchTuning = change(it.launchTuning)) }
    SettingsPage("Animation tuning", onBack) {
        item { SectionHeader("Open") }
        item {
            SettingsCard {
                TuneSlider("Press time", t.pressMs, LaunchTuning.TIME_RANGE, ::ms) { v -> save { it.copy(pressMs = v) } }
                TuneSlider("Press size", t.pressScale, LaunchTuning.PRESS_SCALE_RANGE, ::percent) { v -> save { it.copy(pressScale = v) } }
                TuneSlider("Grow time", t.growMs, LaunchTuning.TIME_RANGE, ::ms) { v -> save { it.copy(growMs = v) } }
                TuneSlider("Easing x1", t.openX1, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(openX1 = v) } }
                TuneSlider("Easing y1", t.openY1, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(openY1 = v) } }
                TuneSlider("Easing x2", t.openX2, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(openX2 = v) } }
                TuneSlider("Easing y2", t.openY2, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(openY2 = v) } }
            }
            SectionFooter("Easing is a cubic-bezier(x1, y1, x2, y2) curve, used for both the press and the grow.")
        }
        item { SectionHeader("Close") }
        item {
            SettingsCard {
                SwitchRow(
                    title = "Per-ring close",
                    checked = t.perRingClose,
                    onCheckedChange = { on -> save { it.copy(perRingClose = on) } },
                    description = "Each card closes with its own ring of icons: middle fast, edge and dock slower (the earlier look). Close time sets the middle; easing is not used.",
                )
                TuneSlider("Close time", t.closeMs, LaunchTuning.TIME_RANGE, ::ms) { v -> save { it.copy(closeMs = v) } }
                TuneSlider("Easing x1", t.closeX1, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(closeX1 = v) } }
                TuneSlider("Easing y1", t.closeY1, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(closeY1 = v) } }
                TuneSlider("Easing x2", t.closeX2, LaunchTuning.CURVE_X_RANGE, ::decimal) { v -> save { it.copy(closeX2 = v) } }
                TuneSlider("Easing y2", t.closeY2, LaunchTuning.CURVE_Y_RANGE, ::decimal) { v -> save { it.copy(closeY2 = v) } }
            }
        }
        item { SectionHeader("Colour and corners") }
        item {
            SettingsCard {
                TuneSlider("Colour starts at", t.colorStart, LaunchTuning.FRACTION_RANGE, ::percent) { v -> save { it.copy(colorStart = v) } }
                TuneSlider("Colour full at", t.colorEnd, LaunchTuning.FRACTION_RANGE, ::percent) { v -> save { it.copy(colorEnd = v) } }
                TuneSlider("Full-screen corner", t.screenCornerDp, LaunchTuning.CORNER_RANGE, ::corner) { v -> save { it.copy(screenCornerDp = v) } }
            }
            SectionFooter("Colour points are how far the card has grown. Corner 0 = the phone screen's own corner.")
        }
        item { SectionHeader("Other icons and dock") }
        item {
            SettingsCard {
                TuneSlider("Icon timing", t.iconTime, LaunchTuning.ICON_TIME_RANGE, ::times) { v -> save { it.copy(iconTime = v) } }
                TuneSlider("Icon spread", t.iconSpread, LaunchTuning.ICON_SPREAD_RANGE, ::times) { v -> save { it.copy(iconSpread = v) } }
                TuneSlider("Dock delay", t.dockDelayMs, LaunchTuning.DOCK_DELAY_RANGE, ::ms) { v -> save { it.copy(dockDelayMs = v) } }
            }
        }
        item { SectionGap() }
        item {
            SettingsCard {
                NavRow(Icons.Rounded.Refresh, "Reset to defaults", onClick = { save { LaunchTuning() } }, showChevron = false)
            }
        }
    }
}

/** A slider that keeps its dragged value locally and saves it once released. */
@Composable
private fun TuneSlider(
    title: String,
    stored: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onSave: (Float) -> Unit,
) {
    var value by remember(stored) { mutableFloatStateOf(stored) }
    SliderRow(
        title = title,
        value = value,
        valueText = format(value),
        onValueChange = { value = it },
        onValueChangeFinished = { onSave(value) },
        valueRange = range,
        onValueChangeCancelled = { value = stored },
    )
}

private fun ms(v: Float): String = "${v.roundToInt()} ms"
private fun decimal(v: Float): String = String.format(Locale.US, "%.2f", v)
private fun times(v: Float): String = String.format(Locale.US, "%.2f×", v)
private fun corner(v: Float): String = if (v < 0.5f) "Screen" else "${v.roundToInt()} dp"
