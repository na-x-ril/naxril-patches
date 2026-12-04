// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.appearance

import app.reseam.patch.XmlElement
import app.reseam.patch.dex.literal
import app.reseam.patch.methodTarget
import app.reseam.patch.patch
import app.naxril.patches.tiktok.TikTokPatchStrings
import app.naxril.patches.tiktok.core.TIKTOK_PACKAGES

private const val BLACK = 0xFF000000L
private const val DARK_MAX = 0x60

/** The whole-dex constant pass needs more heap than the default engine run provides. */
private const val CODE_PASS = true

private val HEX = Regex("^#([0-9a-fA-F]{8}|[0-9a-fA-F]{6})$")

/** Opaque dark surface colours that appear as constants in code rather than as resources. */
private val DARK_LITERALS =
    setOf(
        0xFF121212L,
        0xFF161616L,
        0xFF161823L,
        0xFF1A1A1AL,
        0xFF1B1B1BL,
        0xFF1C1C1CL,
        0xFF1E1E1EL,
        0xFF202020L,
        0xFF212121L,
        0xFF222222L,
        0xFF252525L,
        0xFF262626L,
        0xFF282828L,
        0xFF2C2C2CL,
        0xFF2E2E2EL,
        0xFF303030L,
        0xFF333333L,
        0xFF3A3A3AL,
        0xFF404040L,
        0xFF454545L,
        0xFF545454L,
    )

val amoled =
    patch(TikTokPatchStrings.amoled) {
        description(TikTokPatchStrings.amoledDescription)
        compatibleWith(*TIKTOK_PACKAGES)
        enabledByDefault(true)

        execute {
            var codeChanges = 0
            var arscChanges = 0
            var xmlChanges = 0

            // Compose colours and hand-built views keep their surface in a literal.
            if (CODE_PASS) {
                AMOLED_METHODS.forEachIndexed { index, signature ->
                    val owner = signature.substringBefore("->")
                    val rest = signature.substringAfter("->")
                    val name = rest.substringBefore("(")
                    val proto = rest.substringAfter(name)
                    val holder = bytecode.findClass(owner) ?: return@forEachIndexed
                    val method =
                        holder.methods.firstOrNull { it.name == name && it.proto == proto }
                            ?: return@forEachIndexed
                    val resolved = methodTarget("amoled-$index") { method }.method
                    val matches = HashSet<Long>()
                    for (instruction in resolved.instructions) {
                        val value = instruction.literal ?: continue
                        if ((value and 0xFFFFFFFFL) in DARK_LITERALS) matches.add(value)
                    }
                    if (matches.isEmpty()) return@forEachIndexed
                    for (value in matches) {
                        val replacement = if (value < 0) BLACK.toInt().toLong() else BLACK
                        codeChanges += resolved.replaceAllLiterals(value, replacement)
                    }
                }
            }

            // The theme colours live in resources.arsc. The Reseam resource scope only opens the
            // first dynamic feature package, so edit the table file directly instead.
            runCatching {
                val table = files.read("resources.arsc") ?: return@runCatching
                arscChanges = amoledResourceTable(table)
                if (arscChanges > 0) files.writeStored("resources.arsc", table)
            }.onFailure { log.info("AMOLED: resources.arsc failed: $it") }

            // Shape and selector fills in the raw drawable and colour XML files.
            for (path in files.list()) {
                if (!path.endsWith(".xml")) continue
                if (!path.startsWith("res/drawable") && !path.startsWith("res/color")) continue
                runCatching {
                    files.editXml(path) { xmlChanges += replaceFillColors(root) }
                }
            }

            val changed = codeChanges + arscChanges + xmlChanges
            log.info("AMOLED: code=$codeChanges arsc=$arscChanges xml=$xmlChanges")
            if (changed == 0) {
                error("AMOLED: no dark colour was found in resources or code")
            }
        }
    }

private fun replaceFillColors(root: XmlElement): Int {
    var changes = 0
    val fillTags = setOf("solid", "item", "gradient")
    val attributes =
        listOf(
            "color",
            "android:color",
            "startColor",
            "android:startColor",
            "endColor",
            "android:endColor",
            "centerColor",
            "android:centerColor",
        )

    fun walk(element: XmlElement) {
        if (element.tag.substringAfter(':').lowercase() in fillTags) {
            for (attribute in attributes) {
                val value = element.get(attribute) ?: continue
                val replaced = replaceHex(value) ?: continue
                element.set(attribute, replaced)
                changes++
            }
        }
        element.children.forEach(::walk)
    }

    walk(root)
    return changes
}

private fun replaceHex(value: String?): String? {
    val hex = HEX.matchEntire(value?.trim() ?: return null)?.groupValues?.get(1) ?: return null
    val rgb = if (hex.length == 8) hex.substring(2) else hex
    val red = rgb.substring(0, 2).toInt(16)
    val green = rgb.substring(2, 4).toInt(16)
    val blue = rgb.substring(4, 6).toInt(16)
    if (maxOf(red, green, blue) > DARK_MAX) return null
    return if (hex.length == 8) "#${hex.substring(0, 2)}000000" else "#000000"
}
