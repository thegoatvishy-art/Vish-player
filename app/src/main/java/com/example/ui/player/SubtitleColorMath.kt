package com.example.ui.player

import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Editable subtitle color properties in the Advanced Color Picker.
 */
enum class SubtitleColorProperty(val label: String) {
    TEXT("Text"),
    SHADOW("Shadow"),
    BACKGROUND("Background")
}

/**
 * Three interactive modes inside the Advanced Color Picker.
 */
enum class SubtitleColorPickerMode(val label: String) {
    WHEEL("Wheel"),
    PICKER("Picker"),
    SLIDERS("Sliders")
}

/**
 * Lossless-friendly HSV + Alpha representation used to keep Wheel, Picker, Sliders,
 * and HEX input synchronized without hue collapsing at low saturation or brightness.
 */
data class HsvColor(
    val hue: Float,         // 0f..360f
    val saturation: Float,  // 0f..1f
    val value: Float,       // 0f..1f
    val alpha: Float        // 0f..1f
)

data class RgbChannels(
    val red: Int,   // 0..255
    val green: Int, // 0..255
    val blue: Int,  // 0..255
    val alpha: Int  // 0..255
)

object SubtitleColorMath {

    fun argbToRgbChannels(argb: Long): RgbChannels {
        val a = ((argb ushr 24) and 0xFFL).toInt()
        val r = ((argb ushr 16) and 0xFFL).toInt()
        val g = ((argb ushr 8) and 0xFFL).toInt()
        val b = (argb and 0xFFL).toInt()
        return RgbChannels(red = r, green = g, blue = b, alpha = a)
    }

    fun rgbChannelsToArgb(red: Int, green: Int, blue: Int, alpha: Int): Long {
        val a = alpha.coerceIn(0, 255).toLong()
        val r = red.coerceIn(0, 255).toLong()
        val g = green.coerceIn(0, 255).toLong()
        val b = blue.coerceIn(0, 255).toLong()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argbToHsv(argb: Long, fallbackHue: Float = 0f): HsvColor {
        val ch = argbToRgbChannels(argb)
        val rf = ch.red / 255f
        val gf = ch.green / 255f
        val bf = ch.blue / 255f
        val maxC = maxOf(rf, gf, bf)
        val minC = minOf(rf, gf, bf)
        val delta = maxC - minC

        val hue = when {
            delta < 1e-5f -> fallbackHue.coerceIn(0f, 360f)
            maxC == rf -> (((gf - bf) / delta) % 6f) * 60f
            maxC == gf -> (((bf - rf) / delta) + 2f) * 60f
            else -> (((rf - gf) / delta) + 4f) * 60f
        }.let { h -> if (h < 0f) h + 360f else h }.coerceIn(0f, 360f)

        val saturation = if (maxC < 1e-5f) 0f else (delta / maxC).coerceIn(0f, 1f)
        val value = maxC.coerceIn(0f, 1f)
        val alpha = (ch.alpha / 255f).coerceIn(0f, 1f)

        return HsvColor(hue = hue, saturation = saturation, value = value, alpha = alpha)
    }

    fun hsvToArgb(hsv: HsvColor): Long {
        val h = ((hsv.hue % 360f) + 360f) % 360f
        val s = hsv.saturation.coerceIn(0f, 1f)
        val v = hsv.value.coerceIn(0f, 1f)
        val a = (hsv.alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)

        val c = v * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = v - c

        val (rp, gp, bp) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((rp + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gp + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bp + m) * 255f).roundToInt().coerceIn(0, 255)
        return rgbChannelsToArgb(r, g, b, a)
    }

    /**
     * Formats 32-bit ARGB as uppercase `#AARRGGBB` (e.g. `#25E31C77`).
     */
    fun formatArgbHex(argb: Long): String {
        val masked = argb and 0xFFFFFFFFL
        return "#%08X".format(masked)
    }

    /**
     * Parses user-entered HEX strings (`#RGB`, `#RRGGBB`, `#AARRGGBB`, with or without leading `#`).
     * Returns `null` if invalid so invalid keystrokes never corrupt the active subtitle color.
     */
    fun parseHexColor(rawInput: String, fallbackAlpha: Int = 255): Long? {
        val cleaned = rawInput.trim().removePrefix("#").uppercase()
        if (cleaned.isEmpty() || !cleaned.all { it in '0'..'9' || it in 'A'..'F' }) {
            return null
        }
        return when (cleaned.length) {
            3 -> {
                val r = cleaned[0].digitToInt(16) * 17
                val g = cleaned[1].digitToInt(16) * 17
                val b = cleaned[2].digitToInt(16) * 17
                rgbChannelsToArgb(r, g, b, fallbackAlpha)
            }
            6 -> {
                val rgb = cleaned.toLongOrNull(16) ?: return null
                val a = fallbackAlpha.coerceIn(0, 255).toLong()
                (a shl 24) or (rgb and 0x00FFFFFFL)
            }
            8 -> {
                cleaned.toLongOrNull(16)?.let { it and 0xFFFFFFFFL }
            }
            else -> null
        }
    }

    fun extractPropertyArgb(style: SubtitleStyleConfig, property: SubtitleColorProperty): Long {
        return when (property) {
            SubtitleColorProperty.TEXT -> style.textColorArgb and 0xFFFFFFFFL
            SubtitleColorProperty.SHADOW -> style.shadowColorArgb and 0xFFFFFFFFL
            SubtitleColorProperty.BACKGROUND -> style.effectiveBackgroundArgb
        }
    }

    /**
     * When the user picks a hue/saturation/brightness/RGB color for Background or Shadow
     * while its current alpha is 0% (completely invisible), lift alpha to a visible default
     * so the chosen color is immediately visible over the video. Explicit alpha/transparency
     * slider changes pass `isAlphaAdjustment = true` and can freely reach 0%.
     */
    fun applyPropertyColorPick(
        style: SubtitleStyleConfig,
        property: SubtitleColorProperty,
        argb: Long,
        isAlphaAdjustment: Boolean = false
    ): SubtitleStyleConfig {
        val safeArgb = argb and 0xFFFFFFFFL
        val currentAlpha = ((safeArgb ushr 24) and 0xFFL).toInt()
        val adjustedArgb = if (!isAlphaAdjustment && currentAlpha == 0) {
            val liftAlpha = when (property) {
                SubtitleColorProperty.BACKGROUND -> 166L // ~65% visible backdrop
                SubtitleColorProperty.SHADOW -> 217L     // ~85% visible shadow
                SubtitleColorProperty.TEXT -> 255L       // 100% opaque text
            }
            (liftAlpha shl 24) or (safeArgb and 0x00FFFFFFL)
        } else {
            safeArgb
        }
        val applied = applyPropertyArgb(style, property, adjustedArgb)
        return if (!isAlphaAdjustment && property == SubtitleColorProperty.SHADOW && applied.shadowIntensity < 0.05f) {
            applied.copy(shadowIntensity = 0.50f)
        } else {
            applied
        }
    }

    /**
     * Updates ONLY the selected [property] on [style], leaving the other two properties
     * completely untouched.
     */
    fun applyPropertyArgb(
        style: SubtitleStyleConfig,
        property: SubtitleColorProperty,
        argb: Long
    ): SubtitleStyleConfig {
        val safeArgb = argb and 0xFFFFFFFFL
        return when (property) {
            SubtitleColorProperty.TEXT -> style.copy(textColorArgb = safeArgb)
            SubtitleColorProperty.SHADOW -> style.copy(
                shadowColorArgb = safeArgb,
                edgeStyle = if (style.edgeStyle == SubtitleEdgeStyle.NONE) {
                    SubtitleEdgeStyle.SHADOW
                } else {
                    style.edgeStyle
                }
            )
            SubtitleColorProperty.BACKGROUND -> {
                val alphaFrac = (((safeArgb ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)
                val opaqueRgb = 0xFF000000L or (safeArgb and 0x00FFFFFFL)
                style.copy(
                    backgroundColorArgb = opaqueRgb,
                    backgroundOpacity = alphaFrac
                )
            }
        }
    }

    /**
     * Resets ONLY the selected [property] back to its Primary or Secondary default value.
     */
    fun resetPropertyToDefault(
        style: SubtitleStyleConfig,
        slot: SubtitleSlot,
        property: SubtitleColorProperty
    ): SubtitleStyleConfig {
        val defaults = if (slot == SubtitleSlot.PRIMARY) {
            SubtitleStyleConfig.DefaultPrimary
        } else {
            SubtitleStyleConfig.DefaultSecondary
        }
        return when (property) {
            SubtitleColorProperty.TEXT -> style.copy(textColorArgb = defaults.textColorArgb)
            SubtitleColorProperty.SHADOW -> style.copy(
                shadowColorArgb = defaults.shadowColorArgb,
                shadowIntensity = defaults.shadowIntensity
            )
            SubtitleColorProperty.BACKGROUND -> style.copy(
                backgroundColorArgb = defaults.backgroundColorArgb,
                backgroundOpacity = defaults.backgroundOpacity
            )
        }
    }
}
