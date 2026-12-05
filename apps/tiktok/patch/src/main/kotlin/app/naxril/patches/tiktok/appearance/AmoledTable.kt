// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.patches.tiktok.appearance

private const val PACKAGE_TYPE = 0x0200
private const val TYPE_TYPE = 0x0201
private const val DARK_MAX = 0x60
private const val COLOR_ARGB8 = 0x1c
private const val COLOR_RGB8 = 0x1d
private const val OPAQUE = 0xFF000000.toInt()

/**
 * Replaces every dark simple colour in resources.arsc with black, keeping alpha.
 *
 * The Reseam resource scope opens only the first dynamic-feature package of this APK, while the
 * theme colours live in the main package (and in other feature packages). The table file itself
 * can be read and written, so this walks every package and every type chunk and edits the
 * `Res_value` of each simple entry whose RGB channels are all at most [DARK_MAX].
 */
internal fun amoledResourceTable(bytes: ByteArray): Int {
    if (bytes.size < 12) return 0
    val tableSize = u32(bytes, 4)
    val headerSize = u16(bytes, 2)
    if (tableSize <= 12 || headerSize < 12) return 0

    var offset = headerSize
    var changed = 0
    while (offset >= 12 && offset + 8 <= tableSize && offset + 8 <= bytes.size) {
        val type = u16(bytes, offset)
        val size = u32(bytes, offset + 4)
        if (type < 0 || size <= 0) break
        if (type == PACKAGE_TYPE) {
            changed += processPackage(bytes, offset, u16(bytes, offset + 2), size)
        }
        offset += size
    }
    return changed
}

private fun processPackage(bytes: ByteArray, start: Int, headerSize: Int, size: Int): Int {
    val end = minOf(start + size, bytes.size)
    var offset = start + headerSize
    var changed = 0
    while (offset >= start + headerSize && offset + 8 <= end) {
        val type = u16(bytes, offset)
        val chunkSize = u32(bytes, offset + 4)
        if (type < 0 || chunkSize <= 0) break
        if (type == TYPE_TYPE) {
            changed += processType(bytes, offset, u16(bytes, offset + 2))
        }
        offset += chunkSize
    }
    return changed
}

private fun processType(bytes: ByteArray, start: Int, headerSize: Int): Int {
    if (start + 20 > bytes.size) return 0
    val flags = bytes[start + 9].toInt() and 0xff
    val entryCount = u32(bytes, start + 12)
    val entriesStart = u32(bytes, start + 16)
    if (entryCount <= 0 || entryCount > 0x100000 || entriesStart <= 0) return 0

    val offsetsStart = start + headerSize
    val entriesBase = start + entriesStart
    if (entriesBase < start || entriesBase >= bytes.size) return 0

    var changed = 0
    for (index in 0 until entryCount) {
        val entryOffset =
            when {
                flags and 0x01 != 0 -> {
                    val value = u16(bytes, offsetsStart + index * 4 + 2)
                    if (value < 0 || value == 0xffff) -1 else value * 4
                }
                flags and 0x02 != 0 -> {
                    val value = u16(bytes, offsetsStart + index * 2)
                    if (value < 0 || value == 0xffff) -1 else value * 4
                }
                else -> {
                    val value = u32(bytes, offsetsStart + index * 4)
                    if (value < 0) -1 else value
                }
            }
        if (entryOffset < 0) continue

        val entryStart = entriesBase + entryOffset
        if (entryStart < 0 || entryStart + 8 > bytes.size) continue
        val entrySize = u16(bytes, entryStart)
        val entryFlags = u16(bytes, entryStart + 2)
        if (entrySize < 8 || entryFlags < 0) continue
        if (entryFlags and 0x0001 != 0) {
            changed += processComplex(bytes, entryStart, entrySize)
            continue
        }

        val valueStart = entryStart + entrySize
        if (valueStart < 0 || valueStart + 8 > bytes.size) continue
        val dataType = bytes[valueStart + 3].toInt() and 0xff
        if (dataType != COLOR_ARGB8 && dataType != COLOR_RGB8) continue

        val data = u32(bytes, valueStart + 4)
        val alpha = if (dataType == COLOR_ARGB8) data and 0xff000000.toInt() else OPAQUE
        val rgb = data and 0x00ffffff
        val red = (rgb ushr 16) and 0xff
        val green = (rgb ushr 8) and 0xff
        val blue = rgb and 0xff
        if (maxOf(red, green, blue) > DARK_MAX || data == alpha) continue

        setU32(bytes, valueStart + 4, alpha)
        changed++
    }
    return changed
}

/** Colour state lists and style/theme maps keep their colours in the map's `Res_value`s. */
private fun processComplex(bytes: ByteArray, entryStart: Int, entrySize: Int): Int {
    if (entrySize < 16 || entryStart + 16 > bytes.size) return 0
    val count = u32(bytes, entryStart + 12)
    if (count <= 0 || count > 0x100000) return 0
    val mapsStart = entryStart + entrySize
    var changed = 0
    for (index in 0 until count) {
        val mapStart = mapsStart + index * 12
        if (mapStart < 0 || mapStart + 12 > bytes.size) break
        val valueStart = mapStart + 4
        val dataType = bytes[valueStart + 3].toInt() and 0xff
        if (dataType != COLOR_ARGB8 && dataType != COLOR_RGB8) continue
        val data = u32(bytes, valueStart + 4)
        val alpha = if (dataType == COLOR_ARGB8) data and 0xff000000.toInt() else OPAQUE
        val rgb = data and 0x00ffffff
        val red = (rgb ushr 16) and 0xff
        val green = (rgb ushr 8) and 0xff
        val blue = rgb and 0xff
        if (maxOf(red, green, blue) > DARK_MAX || data == alpha) continue
        setU32(bytes, valueStart + 4, alpha)
        changed++
    }
    return changed
}

private fun u16(bytes: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 2 > bytes.size) return -1
    return (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
}

private fun u32(bytes: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 4 > bytes.size) return -1
    return (bytes[offset].toInt() and 0xff) or
        ((bytes[offset + 1].toInt() and 0xff) shl 8) or
        ((bytes[offset + 2].toInt() and 0xff) shl 16) or
        ((bytes[offset + 3].toInt() and 0xff) shl 24)
}

private fun setU32(bytes: ByteArray, offset: Int, value: Int) {
    if (offset < 0 || offset + 4 > bytes.size) return
    bytes[offset] = value.toByte()
    bytes[offset + 1] = (value ushr 8).toByte()
    bytes[offset + 2] = (value ushr 16).toByte()
    bytes[offset + 3] = (value ushr 24).toByte()
}
