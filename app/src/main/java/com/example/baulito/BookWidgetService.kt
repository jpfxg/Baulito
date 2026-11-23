package com.example.baulito

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import android.widget.RemoteViewsService

class BookWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return BookVerticalFactory(this.applicationContext)
    }
}

class BookVerticalFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {

    private var displayBooks: List<PdfBook> = emptyList()

    override fun onCreate() {
        loadData()
    }

    override fun onDataSetChanged() {
        loadData()
    }

    private fun loadData() {
        val storage = LocalLibraryStorage(context)
        val allBooks = storage.loadBooks()
        val favorites = allBooks.filter { it.isFavorite }
        displayBooks = favorites.ifEmpty { allBooks }
    }

    override fun onDestroy() {
        displayBooks = emptyList()
    }

    override fun getCount(): Int = displayBooks.size

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_carousel_item)
        if (displayBooks.isEmpty() || position !in displayBooks.indices) return views

        val book = displayBooks[position]
        views.setImageViewBitmap(
            R.id.item_book_cover,
            loadOriginalRatioRoundedBitmap(book)
        )

        val fillInIntent = Intent().apply {
            putExtra(BookWidgetProvider.EXTRA_OPEN_BOOK_ID, book.id)
        }
        views.setOnClickFillInIntent(R.id.item_book_cover, fillInIntent)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = displayBooks.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()
    override fun hasStableIds(): Boolean = true

    private fun loadOriginalRatioRoundedBitmap(book: PdfBook): Bitmap {
        val coverFile = PdfCoverManager.getCoverFile(context, book.id)
        if (coverFile.exists()) {
            val raw = BitmapFactory.decodeFile(coverFile.absolutePath)
            if (raw != null) {
                return roundCornersPreservingAspectRatio(raw)
            }
        }
        return createPlaceholder(book.title)
    }

    private fun roundCornersPreservingAspectRatio(source: Bitmap): Bitmap {
        // Resolución alta (hasta 900px) para que llene el 100% del ancho del widget sin pixelarse
        val maxHeight = 900f
        val scale = if (source.height > maxHeight) maxHeight / source.height.toFloat() else 1f
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)

        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Radio proporcional al ancho de la portada
        val radius = targetW * 0.08f
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        return output
    }

    private fun createPlaceholder(title: String): Bitmap {
        val w = 340
        val h = 500
        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#344E0E") }
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 28f, 28f, bgPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D4F798")
            textSize = 32f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val shortTitle = if (title.length > 16) title.take(16) + "…" else title
        canvas.drawText(shortTitle, w / 2f, h / 2f, textPaint)
        return output
    }
}