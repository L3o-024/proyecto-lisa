package io.github.l3o024.lisa.widgetkit

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pantalla "Configurar widget" (modelo único de Leo, igual en todas sus apps).
 * Arriba: volver sin cambiar y "Restablecer". Después la vista previa en vivo sobre el fondo de
 * pantalla real (el tema de la actividad usa windowShowWallpaper; no pide permisos), dos pestañas
 * (Personalizar y Temas) y el botón "Listo".
 *
 * Cada app hereda de esta clase y dice cómo dibujar su widget ([renderPreview]), dónde guardar la
 * apariencia ([loadLook] y [saveLook]) y, si hace falta, qué casillas de CONTENIDO mostrar.
 */
abstract class WidgetLookActivity : Activity() {
    protected var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        private set
    protected lateinit var look: WidgetLook
        private set

    /** Dibuja el widget con [look] en un bitmap de [wPx] × [hPx]. */
    protected abstract fun renderPreview(look: WidgetLook, wPx: Int, hPx: Int): Bitmap
    /** Tamaño del widget en dp (para la proporción de la vista previa). */
    protected abstract fun previewSizeDp(): Pair<Int, Int>
    protected abstract fun loadLook(widgetId: Int): WidgetLook
    protected abstract fun saveLook(widgetId: Int, look: WidgetLook)
    /** Vuelve a dibujar los widgets de la app después de guardar. */
    protected abstract fun updateWidgets()
    /** false si [widgetId] no es un widget que esta pantalla sepa configurar. */
    protected open fun accepts(widgetId: Int): Boolean = true
    /** Subtítulo bajo el título (por ejemplo, el nombre del widget y la versión de la app). */
    protected open fun subtitle(): String? = null
    /** Nombre de la opción del estilo de los ítems (por ejemplo "Productos"). */
    protected open val itemsLabel: String = "Estilo de los ítems"
    /** Nombre de la opción del color de resaltado (por ejemplo "Lo nuevo"). */
    protected open val accentLabel: String = "Color de resaltado"
    /** Arma el apartado CONTENIDO; no hace nada si la app no lo necesita. Llamar a [refreshPreview] al cambiar algo. */
    protected open fun buildContent(section: ContentSection) {}
    /** Se llama al tocar "Listo", antes de cerrar (para guardar lo de CONTENIDO). */
    protected open fun saveContent(widgetId: Int) {}
    /** Se llama al tocar "Restablecer" (para volver CONTENIDO a lo de fábrica). */
    protected open fun resetContent() {}

    private val violet = Color.parseColor("#6750A4")
    private val violetSoft = Color.parseColor("#E8DEF8")
    private val surface = Color.parseColor("#FEF7FF")
    private val onSurface = Color.parseColor("#1D1B20")
    private val onSurfaceDim = Color.parseColor("#49454F")
    private val outline = Color.parseColor("#79747E")

    private lateinit var preview: ImageView
    private lateinit var previewBox: FrameLayout
    private lateinit var tabCustomize: TextView
    private lateinit var tabThemes: TextView
    private lateinit var customizePage: View
    private lateinit var themesPage: View
    private val refreshers = mutableListOf<() -> Unit>()
    private val themeCards = mutableListOf<Triple<WidgetLook, LinearLayout, Pair<ImageView, TextView>>>()
    private var themesDrawn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || info?.provider?.packageName != packageName || !accepts(widgetId)) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        // Con "atrás" no cambia nada: un widget nuevo queda con su apariencia de fábrica.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        look = loadLook(widgetId)
        setContentView(buildUi())
        refreshAll()
    }

    // ---------------------------------------------------------------- armado

    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Barra de arriba
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(surface)
            setPadding(dp(4), 0, dp(8), 0)
        }
        bar.addView(TextView(this).apply {
            text = "←"; textSize = 22f; setTextColor(onSurface); gravity = Gravity.CENTER
            contentDescription = "Volver sin cambiar"
            setOnClickListener { finish() }
            background = rippleless()
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply { text = "Configurar widget"; textSize = 20f; setTextColor(onSurface) })
        subtitle()?.let { s -> titles.addView(TextView(this).apply { text = s; textSize = 12f; setTextColor(onSurfaceDim) }) }
        bar.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            text = "Restablecer"; textSize = 14f; setTextColor(violet); typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { look = WidgetLook.STANDARD; resetContent(); refreshAll() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Vista previa sobre el fondo de pantalla (zona transparente)
        previewBox = FrameLayout(this).apply { setPadding(dp(24), dp(16), dp(24), dp(16)) }
        preview = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = "Vista previa del widget" }
        previewBox.addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(previewBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)))

        // Pestañas
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(surface) }
        tabCustomize = tab("Personalizar") { showTab(0) }
        tabThemes = tab("Temas") { showTab(1) }
        tabs.addView(tabCustomize, LinearLayout.LayoutParams(0, dp(46), 1f))
        tabs.addView(tabThemes, LinearLayout.LayoutParams(0, dp(46), 1f))
        root.addView(tabs)
        root.addView(View(this).apply { setBackgroundColor(Color.parseColor("#CAC4D0")) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        val pages = FrameLayout(this).apply { setBackgroundColor(surface) }
        customizePage = ScrollView(this).apply { addView(buildCustomize()) }
        themesPage = ScrollView(this).apply { addView(buildThemes()); visibility = View.GONE }
        pages.addView(customizePage)
        pages.addView(themesPage)
        root.addView(pages, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Botón Listo
        val bottom = FrameLayout(this).apply { setBackgroundColor(surface); setPadding(dp(16), dp(8), dp(16), dp(12)) }
        bottom.addView(TextView(this).apply {
            text = "Listo"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply { setColor(violet); cornerRadius = dp(24).toFloat() }
            setOnClickListener { done() }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        root.addView(bottom)

        // Barras del sistema: la de estado sobre la barra de arriba, la de navegación bajo "Listo".
        root.setOnApplyWindowInsetsListener { _, insets ->
            val (top, bot) = if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                i.top to i.bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop to insets.systemWindowInsetBottom
            }
            bar.setPadding(dp(4), top, dp(8), 0)
            bottom.setPadding(dp(16), dp(8), dp(16), dp(12) + bot)
            insets
        }
        showTab(0)
        return root
    }

    private fun buildCustomize(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(2), dp(16), dp(16)) }

        col.addView(title("Color de fondo"))
        col.addView(swatches(WidgetLook.backgrounds, { look.background }) {
            look = look.copy(background = it, backgroundOpacity = if (look.backgroundOpacity == 0) 10 else look.backgroundOpacity)
        })
        col.addView(slider("Opacidad del fondo", { look.backgroundOpacity }) { look = look.copy(backgroundOpacity = it) })
        col.addView(title("Color de letras"))
        col.addView(swatches(WidgetLook.textColors, { look.text }) { look = look.copy(text = it) })
        col.addView(title("Tamaño de letra"))
        col.addView(segmented(TextSize.entries.map { it.label }, { look.textSize.ordinal }) { look = look.copy(textSize = TextSize.entries[it]) })
        col.addView(title("Línea del borde"))
        col.addView(segmented(LineWidth.entries.map { it.label }, { look.lineWidth.ordinal }) { look = look.copy(lineWidth = LineWidth.entries[it]) })
        val lineGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lineGroup.addView(title("Color de línea"))
        lineGroup.addView(swatches(WidgetLook.lineColors, { look.lineColor }) { look = look.copy(lineColor = it) })
        lineGroup.addView(slider("Opacidad de la línea", { look.lineOpacity }) { look = look.copy(lineOpacity = it) })
        col.addView(lineGroup)
        refreshers += { lineGroup.visibility = if (look.lineWidth == LineWidth.NONE) View.GONE else View.VISIBLE }
        col.addView(title("Esquinas"))
        col.addView(segmented(CornerStyle.entries.map { it.label }, { look.corners.ordinal }) { look = look.copy(corners = CornerStyle.entries[it]) })
        col.addView(title(itemsLabel))
        col.addView(segmented(ItemStyle.entries.map { it.label }, { look.items.ordinal }) { look = look.copy(items = ItemStyle.entries[it]) })
        val chipGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chipGroup.addView(title("Color de pastillas"))
        chipGroup.addView(swatches(WidgetLook.chipColors, { look.chipColor }) { look = look.copy(chipColor = it) })
        col.addView(chipGroup)
        refreshers += { chipGroup.visibility = if (look.items == ItemStyle.TEXT) View.GONE else View.VISIBLE }
        col.addView(title(accentLabel))
        col.addView(swatches(WidgetLook.accentColors, { look.accent }) { look = look.copy(accent = it) })

        val content = ContentSection(col)
        buildContent(content)
        return col
    }

    private fun buildThemes(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(16)) }
        listOf("OSCUROS" to WidgetLook.darkThemes, "CLAROS" to WidgetLook.lightThemes).forEach { (group, list) ->
            col.addView(subheader(group))
            list.chunked(2).forEach { pair ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { i, (name, theme) ->
                    row.addView(themeCard(name, theme), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (i == 0) marginEnd = dp(6) else marginStart = dp(6)
                        bottomMargin = dp(12)
                    })
                }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                col.addView(row)
            }
        }
        return col
    }

    private fun themeCard(name: String, theme: WidgetLook): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { look = theme; refreshAll() }
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                Color.parseColor("#3A5A7C"), Color.parseColor("#7A8F6A"), Color.parseColor("#C9A27A"),
            )).apply { cornerRadius = dp(11).toFloat() }
        }
        card.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)))
        val label = TextView(this).apply { text = name; textSize = 14f; setTextColor(onSurface); setPadding(dp(8), dp(5), dp(8), dp(4)) }
        card.addView(label)
        themeCards += Triple(theme, card, img to label)
        return card
    }

    // ---------------------------------------------------------------- controles

    private fun title(s: String, value: TextView? = null): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(9), 0, dp(5)) }
        row.addView(TextView(this).apply { text = s; textSize = 14f; setTextColor(onSurface); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value != null) row.addView(value)
        return row
    }

    private fun subheader(s: String) = TextView(this).apply {
        text = s; textSize = 12f; setTextColor(violet); typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.08f
        setPadding(dp(2), dp(12), 0, dp(8))
    }

    private fun slider(label: String, get: () -> Int, set: (Int) -> Unit): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val value = TextView(this).apply { textSize = 14f; setTextColor(violet); typeface = Typeface.DEFAULT_BOLD }
        col.addView(title(label, value))
        val seek = SeekBar(this).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(violet)
            thumbTintList = ColorStateList.valueOf(violet)
            progressBackgroundTintList = ColorStateList.valueOf(violetSoft)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, v: Int, fromUser: Boolean) {
                    if (fromUser) { set(v); refreshAll() }
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }
        col.addView(seek, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
        refreshers += { val v = get(); if (seek.progress != v) seek.progress = v; value.text = "$v %" }
        return col
    }

    private fun segmented(labels: List<String>, selected: () -> Int, pick: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val views = labels.mapIndexed { i, s ->
            TextView(this).apply {
                textSize = 13f; gravity = Gravity.CENTER; maxLines = 1; setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener { pick(i); refreshAll() }
                tag = s
            }.also { row.addView(it, LinearLayout.LayoutParams(0, dp(36), 1f).apply { if (i > 0) marginStart = -dp(1) }) }
        }
        refreshers += {
            val sel = selected()
            views.forEachIndexed { i, v ->
                val on = i == sel
                v.text = if (on) "✓ ${v.tag}" else v.tag as String
                v.setTextColor(if (on) Color.parseColor("#4A4458") else onSurface)
                val r = dp(18).toFloat()
                val radii = when (i) {
                    0 -> floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                    views.size - 1 -> floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
                    else -> FloatArray(8)
                }
                v.background = GradientDrawable().apply {
                    cornerRadii = radii
                    setColor(if (on) violetSoft else Color.TRANSPARENT)
                    setStroke(dp(1), outline)
                }
            }
        }
        return row
    }

    private fun swatches(colors: List<Int>, get: () -> Int, set: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val views = colors.map { c ->
            SwatchView(this, c).apply {
                contentDescription = "Color #%06X".format(c)
                setOnClickListener { set(c); refreshAll() }
            }
        }
        val rainbow = SwatchView(this, null).apply {
            contentDescription = "Elegir otro color"
            setOnClickListener { pickColor(get()) { set(it); refreshAll() } }
        }
        (views + rainbow).forEach { row.addView(it, LinearLayout.LayoutParams(0, dp(32), 1f)) }
        refreshers += {
            val cur = get() and 0xFFFFFF
            var found = false
            views.forEach { v -> v.selectedRing = (v.rgb == cur).also { if (it) found = true }; v.invalidate() }
            rainbow.selectedRing = !found
            rainbow.custom = if (found) null else cur
            rainbow.invalidate()
        }
        return row
    }

    private fun tab(s: String, onClick: () -> Unit) = TextView(this).apply {
        text = s; textSize = 14f; gravity = Gravity.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setOnClickListener { onClick() }
    }

    private fun showTab(i: Int) {
        customizePage.visibility = if (i == 0) View.VISIBLE else View.GONE
        themesPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        listOf(tabCustomize, tabThemes).forEachIndexed { k, t ->
            val on = k == i
            t.setTextColor(if (on) violet else onSurfaceDim)
            t.background = if (on) UnderlineDrawable(violet, dp(3).toFloat()) else null
        }
        if (i == 1 && !themesDrawn) { themesDrawn = true; drawThemeCards() }
    }

    // ---------------------------------------------------------------- dibujo

    /** Vuelve a dibujar la vista previa (llamar después de cambiar algo de CONTENIDO). */
    protected fun refreshPreview() {
        val (wDp, hDp) = previewSizeDp()
        val availW = resources.displayMetrics.widthPixels - dp(48)
        val availH = dp(200 - 32)
        val scale = min(availW / dp(wDp).toFloat(), availH / dp(hDp).toFloat()).coerceAtMost(1.6f)
        val w = (dp(wDp) * scale).roundToInt().coerceAtLeast(1)
        val h = (dp(hDp) * scale).roundToInt().coerceAtLeast(1)
        // Dibujamos al tamaño real del widget y la imagen se agranda: así se ve igual que en el inicio.
        preview.setImageBitmap(renderPreview(look, dp(wDp), dp(hDp)))
        preview.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
        if (themesDrawn) drawThemeCards()
    }

    private fun drawThemeCards() {
        val (wDp, hDp) = previewSizeDp()
        themeCards.forEach { (theme, card, views) ->
            val (img, label) = views
            if (img.drawable == null) img.setImageBitmap(renderPreview(theme, dp(wDp), dp(hDp)))
            val on = theme == look
            card.background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setStroke(if (on) dp(3) else dp(1), if (on) violet else Color.parseColor("#CAC4D0"))
            }
            label.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun refreshAll() {
        refreshers.forEach { it() }
        refreshPreview()
    }

    private fun done() {
        saveLook(widgetId, look)
        saveContent(widgetId)
        updateWidgets()
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    // ---------------------------------------------------------------- paleta libre

    private fun pickColor(initial: Int, onPick: (Int) -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initial or 0xFF000000.toInt(), hsv)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(4)) }
        val wheel = ColorWheel(this, hsv)
        col.addView(wheel, LinearLayout.LayoutParams(dp(220), dp(220)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val brightness = SeekBar(this).apply {
            max = 100; progress = (hsv[2] * 100).roundToInt()
            progressTintList = ColorStateList.valueOf(violet); thumbTintList = ColorStateList.valueOf(violet)
        }
        col.addView(TextView(this).apply { text = "Brillo"; textSize = 14f; setTextColor(onSurface); setPadding(0, dp(12), 0, dp(2)) })
        col.addView(brightness, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, 0) }
        val sample = View(this)
        row.addView(sample, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(12) })
        val hex = EditText(this).apply {
            textSize = 16f; setSingleLine(); filters = arrayOf(InputFilter.LengthFilter(7)); hint = "#RRGGBB"
        }
        row.addView(hex, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(row)

        var updating = false
        fun current() = Color.HSVToColor(hsv) and 0xFFFFFF
        fun show(fromHex: Boolean = false) {
            sample.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(current() or 0xFF000000.toInt()); setStroke(dp(1), outline) }
            wheel.invalidate()
            if (!fromHex) { updating = true; hex.setText("#%06X".format(current())); updating = false }
        }
        wheel.onChange = { show() }
        brightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, v: Int, fromUser: Boolean) { if (fromUser) { hsv[2] = v / 100f; show() } }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (updating) return
                val t = s?.toString()?.trim()?.removePrefix("#") ?: return
                if (t.length != 6) return
                val c = t.toIntOrNull(16) ?: return
                Color.colorToHSV(c or 0xFF000000.toInt(), hsv)
                brightness.progress = (hsv[2] * 100).roundToInt()
                show(fromHex = true)
            }
        })
        show()
        AlertDialog.Builder(this)
            .setTitle("Elegir color")
            .setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("Elegir") { _, _ -> onPick(current()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------------------------------------------------------------- utilidades

    protected fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()
    protected fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun rippleless() = GradientDrawable().apply { setColor(Color.TRANSPARENT) }

    /** El apartado CONTENIDO: subtítulo y casillas. */
    inner class ContentSection(private val col: LinearLayout) {
        private var started = false

        private fun start() {
            if (started) return
            started = true
            col.addView(subheader("CONTENIDO").apply { setPadding(dp(2), dp(18), 0, dp(4)) })
        }

        /** Una casilla. [onChange] recibe el nuevo estado; la vista previa se redibuja sola. */
        fun checkbox(label: String, checked: Boolean, onChange: (Boolean) -> Unit): CheckBox {
            start()
            val cb = CheckBox(this@WidgetLookActivity).apply {
                text = label; textSize = 14f; setTextColor(onSurface); isChecked = checked
                buttonTintList = ColorStateList.valueOf(violet)
                setOnCheckedChangeListener { _, on -> onChange(on); refreshPreview() }
            }
            col.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
            return cb
        }

        /** Un texto aclaratorio. */
        fun note(text: String) {
            start()
            col.addView(TextView(this@WidgetLookActivity).apply {
                this.text = text; textSize = 13f; setTextColor(onSurfaceDim); setLineSpacing(0f, 1.2f); setPadding(dp(2), dp(2), 0, dp(4))
            })
        }

        /** Una opción con botones segmentados. */
        fun choice(label: String, options: List<String>, selected: () -> Int, pick: (Int) -> Unit) {
            start()
            col.addView(title(label))
            col.addView(segmented(options, selected) { pick(it) })
        }
    }

    /** Círculo de color (o arcoíris si [rgb] es null) con anillo violeta cuando está elegido. */
    private inner class SwatchView(context: Context, val rgb: Int?) : View(context) {
        var selectedRing = false
        var custom: Int? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val d = min(width, height).toFloat()
            val cx = width / 2f; val cy = height / 2f
            val r = d / 2
            val inner = if (selectedRing) r - dp(5f) else r - dp(1f)
            p.reset(); p.isAntiAlias = true
            if (rgb == null) {
                p.shader = SweepGradient(cx, cy, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null)
                canvas.drawCircle(cx, cy, inner, p)
                p.shader = null
                custom?.let { c -> p.color = c or 0xFF000000.toInt(); canvas.drawCircle(cx, cy, inner * 0.5f, p) }
            } else {
                p.color = rgb or 0xFF000000.toInt()
                canvas.drawCircle(cx, cy, inner, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = dp(1f); p.color = 0x33000000
                canvas.drawCircle(cx, cy, inner, p)
            }
            if (selectedRing) {
                p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = dp(2.5f); p.color = violet
                canvas.drawCircle(cx, cy, r - dp(1.5f), p)
            }
        }
    }

    /** Rueda de tono (ángulo) y saturación (distancia al centro). */
    private inner class ColorWheel(context: Context, private val hsv: FloatArray) : View(context) {
        var onChange: (() -> Unit)? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var wheel: Bitmap? = null

        override fun onDraw(canvas: Canvas) {
            val r = min(width, height) / 2f
            val cx = width / 2f; val cy = height / 2f
            val bmp = wheel ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                val sweep = SweepGradient(cx, cy, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null)
                val radial = RadialGradient(cx, cy, r, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP)
                val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = ComposeShader(sweep, radial, PorterDuff.Mode.SRC_OVER) }
                c.drawCircle(cx, cy, r, pp)
                wheel = b
            }
            canvas.drawBitmap(bmp, 0f, 0f, null)
            // Oscurecer según el brillo
            p.reset(); p.isAntiAlias = true; p.color = Color.argb(((1f - hsv[2]) * 255).roundToInt(), 0, 0, 0)
            canvas.drawCircle(cx, cy, r, p)
            val ang = Math.toRadians(-hsv[0].toDouble())
            val x = cx + (cos(ang) * hsv[1] * r).toFloat()
            val y = cy + (sin(ang) * hsv[1] * r).toFloat()
            p.color = Color.HSVToColor(hsv); canvas.drawCircle(x, y, dp(10f), p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(3f); p.color = Color.WHITE; canvas.drawCircle(x, y, dp(10f), p)
            p.strokeWidth = dp(1f); p.color = 0x66000000; canvas.drawCircle(x, y, dp(11.5f), p)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) {
                parent?.requestDisallowInterceptTouchEvent(true)
                val r = min(width, height) / 2f
                val dx = e.x - width / 2f; val dy = e.y - height / 2f
                var h = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())).toFloat()
                if (h < 0) h += 360f
                hsv[0] = h
                hsv[1] = (hypot(dx, dy) / r).coerceIn(0f, 1f)
                if (hsv[2] < 0.05f) hsv[2] = 1f
                onChange?.invoke()
                return true
            }
            return super.onTouchEvent(e)
        }
    }

    /** Raya debajo de la pestaña elegida. */
    private class UnderlineDrawable(color: Int, private val h: Float) : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width() * 0.4f
            canvas.drawRoundRect(RectF(b.exactCenterX() - w / 2, b.bottom - h, b.exactCenterX() + w / 2, b.bottom.toFloat()), h, h, p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { p.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }
}
