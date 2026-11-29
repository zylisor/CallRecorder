package com.sakib.callrecorder

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * One look for the app: the header gradient and the accent colours that the buttons, tabs and
 * highlights are drawn with. The Settings screen has one swatch per entry.
 */
data class Accent(
    val id: String,
    val label: String,
    val headerStart: Color,
    val headerEnd: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color
)

object Accents {
    val all = listOf(
        Accent(
            "pink", "Pink",
            Color(0xFFD81B60), Color(0xFF4A0A24),
            Color(0xFFF06292), Color(0xFF3B0A1D), Color(0xFF5A1F36), Color(0xFFFFD9E4),
            Color(0xFFC2185B), Color(0xFFFFFFFF), Color(0xFFFFD9E4), Color(0xFF3B0A1D)
        ),
        Accent(
            "blue", "Blue",
            Color(0xFF1565C0), Color(0xFF08203A),
            Color(0xFF64B5F6), Color(0xFF06131F), Color(0xFF15344F), Color(0xFFD6E9FF),
            Color(0xFF1565C0), Color(0xFFFFFFFF), Color(0xFFD7E8FF), Color(0xFF0A2A47)
        ),
        Accent(
            "teal", "Teal",
            Color(0xFF00897B), Color(0xFF04241F),
            Color(0xFF4DB6AC), Color(0xFF03211D), Color(0xFF0F3B35), Color(0xFFC9F3ED),
            Color(0xFF00796B), Color(0xFFFFFFFF), Color(0xFFCCEFE9), Color(0xFF00332D)
        ),
        Accent(
            "purple", "Purple",
            Color(0xFF8E24AA), Color(0xFF2A0733),
            Color(0xFFCE93D8), Color(0xFF2A0A33), Color(0xFF452050), Color(0xFFF3DDF8),
            Color(0xFF7B1FA2), Color(0xFFFFFFFF), Color(0xFFF1DDF7), Color(0xFF3B0A45)
        ),
        Accent(
            "orange", "Orange",
            Color(0xFFE65100), Color(0xFF38180A),
            Color(0xFFFFB074), Color(0xFF3A1A00), Color(0xFF552D12), Color(0xFFFFE2CC),
            Color(0xFFE65100), Color(0xFFFFFFFF), Color(0xFFFFE3CC), Color(0xFF4A1A00)
        ),
        Accent(
            "graphite", "Graphite",
            Color(0xFF455A64), Color(0xFF0D1418),
            Color(0xFF90A4AE), Color(0xFF0B1114), Color(0xFF2A363C), Color(0xFFDCE6EA),
            Color(0xFF37474F), Color(0xFFFFFFFF), Color(0xFFE2E9EC), Color(0xFF16232A)
        )
    )

    fun byId(id: String): Accent = all.firstOrNull { it.id == id } ?: all[0]

    /** Read while the theme is built, so picking a colour redraws every screen. */
    val current: Accent get() = byId(AppState.accentMode)
}

/** The header gradient follows the chosen accent colour. */
object Palette {
    val HeaderStart: Color get() = Accents.current.headerStart
    val HeaderEnd: Color get() = Accents.current.headerEnd

    /** Call direction: incoming calls are green, outgoing calls red, in every list and the player. */
    val CallIn = Color(0xFF34C759)
    val CallOut = Color(0xFFFF453A)
}

/**
 * The launcher icon colours. Each colour is an activity-alias in the manifest showing the same
 * handset art on a different background; exactly one of them is switched on at a time.
 */
object IconSwitch {
    val variants: List<Pair<String, String>> = listOf(
        "pink" to "Pink",
        "black" to "Black",
        "white" to "White",
        "blue" to "Blue",
        "teal" to "Teal",
        "purple" to "Purple",
        "orange" to "Orange",
        "graphite" to "Graphite"
    )

    fun label(id: String): String = variants.firstOrNull { it.first == id }?.second ?: variants[0].second

    fun isEnabled(ctx: Context, id: String): Boolean = try {
        ctx.packageManager.getComponentEnabledSetting(component(ctx, id)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } catch (t: Throwable) {
        false
    }

    /** Colour of the dot used in the picker. */
    fun swatch(id: String): Color = when (id) {
        "black" -> Color(0xFF141414)
        "white" -> Color(0xFFFFFFFF)
        "blue" -> Color(0xFF1565C0)
        "teal" -> Color(0xFF00897B)
        "purple" -> Color(0xFF8E24AA)
        "orange" -> Color(0xFFE65100)
        "graphite" -> Color(0xFF455A64)
        else -> Color(0xFFD81B60)
    }

    private fun component(ctx: Context, id: String) =
        ComponentName(ctx.packageName, ctx.packageName + ".Icon" + id.replaceFirstChar { it.uppercase() })

    /**
     * Switches the launcher to [id]. The alias that is turned off while the app is running can make
     * the launcher restart the app or take a moment to show the new icon, so the caller tells the
     * user about it.
     */
    fun apply(ctx: Context, id: String) {
        val pm = ctx.packageManager
        val want = variants.firstOrNull { it.first == id }?.first ?: variants[0].first
        // Turn the new one on first, so there is never a moment with no launcher icon at all.
        try {
            pm.setComponentEnabledSetting(
                component(ctx, want),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (t: Throwable) {
            AppLog.d(ctx, "IconSwitch: could not enable " + want + ": " + t.javaClass.simpleName)
            return
        }
        for (v in variants) {
            if (v.first == want) continue
            try {
                pm.setComponentEnabledSetting(
                    component(ctx, v.first),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            } catch (t: Throwable) {
                AppLog.d(ctx, "IconSwitch: could not disable " + v.first + ": " + t.javaClass.simpleName)
            }
        }
        Prefs(ctx).iconVariant = want
    }
}

/** A row of round colour dots; the chosen one gets a ring and a tick. */
@Composable
fun ColourSwatches(
    items: List<Pair<String, Color>>,
    selectedId: String?,
    onPick: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for ((id, colour) in items) {
            val chosen = id == selectedId
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colour)
                    .border(
                        width = if (chosen) 3.dp else 1.dp,
                        color = if (chosen) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
                    .clickable { onPick(id) },
                contentAlignment = Alignment.Center
            ) {
                if (chosen) {
                    AppIcon(Ico.CHECK, if (colour.luminance() > 0.5f) Color(0xFF1C1B1F) else Color.White, 20.dp)
                }
            }
        }
    }
}
