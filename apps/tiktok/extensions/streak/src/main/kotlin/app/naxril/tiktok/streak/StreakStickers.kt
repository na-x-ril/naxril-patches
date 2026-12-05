// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

@file:JvmName("StreakStickers")

package app.naxril.tiktok.streak

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.nio.ByteBuffer
import app.naxril.bundle.Logger
import app.naxril.bundle.ReseamPatches
import app.naxril.bundle.openHttp
import app.naxril.bundle.postToMainThread
import app.naxril.tiktok.settings.StreakSettings
import app.naxril.tiktok.settings.TikTokStrings
import app.reseam.runtime.Export
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val FILE_NAME = "reseam/streak-sticker"
private const val SEND_WAIT_MILLIS = 15_000L

private val images = Executors.newFixedThreadPool(4)
private val picking = AtomicBoolean()

/** Text mode is the default and keeps the quick-reply path. */
@Export fun textMode(): Boolean = StreakSettings.streakMessageType.value != "sticker"

@Export fun stickerMode(): Boolean = !textMode()

@Export fun hasSticker(context: Context): Boolean = load(context) != null

/** The selected sticker's title for the row summary, or null before one is picked. */
@Export
fun title(context: Context): String? = load(context)?.let(::stickerTitle)

/** Opens the favorite-sticker picker. */
@Export
fun pick(activity: Activity) {
    if (!picking.compareAndSet(false, true)) return
    Thread(
        {
            val items =
                runCatching { favoriteStickersWithRetry() }
                    .onFailure { Logger.warn(it) { "Streak: favorites unavailable" } }
                    .getOrDefault(emptyList())
            postToMainThread {
                picking.set(false)
                if (!activity.isFinishing) showPicker(activity, items)
            }
        },
        "naxril-sticker-picker",
    ).start()
}

private fun showPicker(activity: Activity, items: List<Any>) {
    val ui = runCatching { ReseamPatches.bundle().ui(activity) }.getOrNull()
    if (ui == null) return
    if (items.isNotEmpty()) {
        val first = items.first()
        Logger.info {
            "Streak: ${items.size} favorite stickers, first='${stickerTitle(first)}', " +
                "thumb=${thumbnailUrl(first)}"
        }
        Log.e("StreakSticker", "first=${first.javaClass.name} $first")
    }
    if (items.isEmpty()) {
        ui.dialog()
            .title(TikTokStrings.streakStickerPickTitle)
            .message(TikTokStrings.streakStickerPickEmpty)
            .dismissAction(TikTokStrings.streakStickerPickCancel)
            .show()
        return
    }

    val stickers =
        items.mapNotNull { item -> thumbnailUrl(item)?.let { item to it } }
    if (stickers.isEmpty()) {
        ui.dialog()
            .title(TikTokStrings.streakStickerPickTitle)
            .message(TikTokStrings.streakStickerPickEmpty)
            .dismissAction(TikTokStrings.streakStickerPickCancel)
            .show()
        return
    }

    val column =
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
    val selected = load(activity)
    val holder = arrayOfNulls<Dialog>(1)
    val cellSize = ui.px(84f)
    stickers.chunked(3).forEach { chunk ->
        val row =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(ui.px(4f), ui.px(4f), ui.px(4f), ui.px(4f))
            }
        chunk.forEach { (item, url) ->
            val cell =
                ImageView(activity).apply {
                    layoutParams =
                        LinearLayout.LayoutParams(0, cellSize, 1f).apply {
                            marginEnd = ui.px(6f)
                        }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(ui.px(6f), ui.px(6f), ui.px(6f), ui.px(6f))
                    val chosen = sameSticker(item, selected)
                    background =
                        if (chosen) {
                            ui.shape(ui.colors.surfaceContainerHigh, 12f).apply {
                                setStroke(ui.px(2f), ui.colors.primary)
                            }
                        } else {
                            ui.ripple(null, 12f, 12f, ui.colors.onSurfaceVariant)
                        }
                    contentDescription = if (chosen) "Selected sticker" else "Sticker"
                }
            cell.setOnClickListener {
                runCatching { save(activity, item) }
                    .onSuccess {
                        holder[0]?.dismiss()
                        ReseamPatches.bundle().refreshRows()
                    }
                    .onFailure { Logger.warn(it) { "Streak: sticker save failed" } }
            }
            row.addView(cell)
            loadThumbnail(activity, url, cell)
        }
        repeat(3 - chunk.size) {
            row.addView(
                View(activity),
                LinearLayout.LayoutParams(0, cellSize, 1f),
            )
        }
        column.addView(row)
    }

    val dialog =
        ui.dialog()
            .title(TikTokStrings.streakStickerPickTitle)
            .view(column)
            .dismissAction(TikTokStrings.streakStickerPickCancel)
            .show()
    holder[0] = dialog
    findScroll(dialog.window?.decorView)?.let { scroll ->
        scroll.setPadding(
            scroll.paddingLeft,
            ui.px(16f),
            scroll.paddingRight,
            0,
        )
        scroll.getChildAt(0)?.let { body ->
            body.setPadding(body.paddingLeft, 0, body.paddingRight, body.paddingBottom)
        }
    }
    tightenButtonBar(dialog, ui.px(8f), TikTokStrings.streakStickerPickCancel)
}

private fun findScroll(view: View?): ScrollView? {
    if (view is ScrollView) return view
    if (view is ViewGroup) {
        for (index in 0 until view.childCount) {
            findScroll(view.getChildAt(index))?.let { return it }
        }
    }
    return null
}

private fun tightenButtonBar(dialog: Dialog, padding: Int, label: String) {
    val root = dialog.window?.decorView as? ViewGroup ?: return
    val button = findText(root, label) ?: return
    val bar = button.parent as? ViewGroup ?: return
    bar.setPadding(bar.paddingLeft, padding, bar.paddingRight, padding)
}

private fun findText(view: View, label: String): TextView? {
    if (view is TextView && view.text?.toString() == label) return view
    if (view is ViewGroup) {
        for (index in 0 until view.childCount) {
            findText(view.getChildAt(index), label)?.let { return it }
        }
    }
    return null
}

/** Sends the saved sticker into [conversationId] through TikTok's own sticker pipeline. */
internal fun send(context: Context, conversationId: String) {
    val item = load(context) ?: error("No sticker selected")
    val done = CountDownLatch(1)
    val failure = arrayOfNulls<Throwable>(1)
    Handler(Looper.getMainLooper()).post {
        try {
            val apiType = Class.forName("com.ss.android.ugc.aweme.im.sticker.api.IMStickerApi")
            val provider = apiType.getField("LIZ").get(null)
            val api = provider.javaClass.getMethod("LIZ").invoke(provider)
            val service = apiType.getMethod("getImStickerMessageService").invoke(api)

            val stickerType =
                Class.forName("com.ss.android.ugc.aweme.im.common.model.StickerItem")
            val sendMethod =
                service.javaClass.methods.firstOrNull { method ->
                    method.parameterCount == 13 &&
                        method.parameterTypes[0] == Context::class.java &&
                        method.parameterTypes.any { it == stickerType } &&
                        method.parameterTypes.any { it == String::class.java } &&
                        method.parameterTypes.last() == java.lang.Boolean.TYPE &&
                        method.returnType == Void.TYPE
                } ?: error("No sticker send method")
            val args =
                sendMethod.parameterTypes
                    .map { type ->
                        when {
                            type == Context::class.java -> context
                            type == stickerType -> item
                            type == String::class.java -> conversationId
                            type == java.lang.Boolean.TYPE -> false
                            type.isInterface &&
                                type.methods.any { it.name == "getValue" && it.parameterCount == 0 } ->
                                Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                                    if (method.name == "getValue") "sticker" else null
                                }
                            else -> null
                        }
                    }
                    .toTypedArray()
            sendMethod.invoke(service, *args)
        } catch (error: Throwable) {
            failure[0] = error
        } finally {
            done.countDown()
        }
    }
    if (!done.await(SEND_WAIT_MILLIS, TimeUnit.MILLISECONDS)) {
        error("TikTok sticker send timed out")
    }
    failure[0]?.let { throw IllegalStateException(it) }
}

private fun favoriteStickersWithRetry(): List<Any> {
    var items = favoriteStickers()
    if (items.isNotEmpty()) return items
    runCatching { refreshFavorites() }
    repeat(12) {
        SystemClock.sleep(250)
        items = favoriteStickers()
        if (items.isNotEmpty()) return items
    }
    return items
}

private fun refreshFavorites() {
    val repository = stickerRepository()
    repository.javaClass
        .getMethod(
            "refreshFavouriteStickers",
            java.lang.Boolean.TYPE,
            java.lang.Boolean.TYPE,
            String::class.java,
        )
        .invoke(repository, true, true, "streak")
}

private fun favoriteStickers(): List<Any> {
    val repository = stickerRepository()
    val flow = repository.javaClass.getMethod("getFavouriteStickersFlow").invoke(repository)
    val state = flow.javaClass.getMethod("getValue").invoke(flow) ?: return emptyList()
    val list = state.javaClass.getMethod("LIZ").invoke(state) as? List<*> ?: return emptyList()
    return list.filterNotNull()
}

private fun stickerRepository(): Any {
    val helper = Class.forName("com.ss.android.ugc.aweme.im.sticker.basic.stickerstore.BasicStickerStoreHelper")
    val instance = helper.getField("LIZLLL").get(null)
    return runCatching { helper.getMethod("LJIIIZ").invoke(instance) }
        .getOrElse { helper.getMethod("LJIIIIZZ").invoke(instance) }
}

private fun stickerTitle(item: Any): String {
    val base = field(item, "stickerBase")
    return listOf(
            field(base, "title"),
            field(item, "description"),
            field(base, "thirdPartyStickerId"),
        )
        .asSequence()
        .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        .firstOrNull()
        ?: "Sticker"
}

private fun sameSticker(left: Any?, right: Any?): Boolean {
    if (left == null || right == null) return false
    val leftId = field(field(left, "stickerBase"), "id")?.toString()
    val rightId = field(field(right, "stickerBase"), "id")?.toString()
    return (leftId != null && leftId == rightId) || left === right
}

private fun thumbnailUrl(item: Any): String? {
    val base = field(item, "stickerBase")
    val images =
        mutableListOf(
            method(item, "currentImage"),
            method(item, "currentThumbnail"),
            field(base, "image"),
            field(base, "thumbnail"),
        )
    val variants = field(item, "stickerVariantItems") as? List<*> ?: emptyList<Any>()
    variants.filterNotNull().forEach { variant ->
        images += field(variant, "thumbnail")
        images += field(variant, "image")
    }
    for (image in images) {
        if (image == null) continue
        val list = field(image, "urlList") as? List<*>
        list?.firstOrNull { it is String && it.startsWith("http") }?.let { return it as String }
        val uri = field(image, "uri") as? String
        if (!uri.isNullOrBlank() && uri.startsWith("http")) return uri
    }
    return null
}

private fun field(value: Any?, name: String): Any? =
    runCatching { value?.javaClass?.getField(name)?.get(value) }.getOrNull()

private fun method(value: Any?, name: String): Any? =
    runCatching { value?.javaClass?.getMethod(name)?.invoke(value) }.getOrNull()

private fun loadThumbnail(context: Context, url: String, view: ImageView) {
    val cache = File(context.cacheDir, "streak-stickers").apply { mkdirs() }
    val file = File(cache, Integer.toHexString(url.hashCode()))
    images.execute {
        val bytes =
            runCatching {
                if (file.isFile) return@runCatching file.readBytes()
                val downloaded =
                    openHttp(url) {
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        inputStream.use { it.readBytes() }
                    }
                if (downloaded.isNotEmpty()) {
                    val temp = File(cache, "${file.name}.tmp")
                    temp.writeBytes(downloaded)
                    temp.renameTo(file)
                }
                downloaded
            }
                .getOrDefault(ByteArray(0))
        if (bytes.isEmpty()) return@execute
        val drawable = decode(bytes) ?: return@execute
        view.post { view.setImageDrawable(drawable) }
    }
}

private fun decode(bytes: ByteArray): Drawable? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        runCatching {
                ImageDecoder.decodeDrawable(
                    ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                )
            }
            .getOrNull()
            ?.let { drawable ->
                if (drawable is AnimatedImageDrawable) drawable.start()
                return drawable
            }
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?.let { BitmapDrawable(null, it) }
}

private fun save(context: Context, item: Any) {
    val file = File(context.filesDir, FILE_NAME)
    file.parentFile?.mkdirs()
    ObjectOutputStream(file.outputStream()).use { it.writeObject(item) }
}

private fun load(context: Context): Any? =
    runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return null
        ObjectInputStream(file.inputStream()).use { it.readObject() }
    }.getOrNull()


