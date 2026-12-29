package com.djape1.player

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Οδηγός Party: 4 βήματα, ένα πράγμα ανά οθόνη, μεγάλα κουμπιά για μικρές οθόνες.
 * 1 Όνομα και στυλ ροής · 2 Είδη · 3 Κομμάτια · 4 Έλεγχος και δημιουργία.
 * Χρησιμοποιεί μόνο το υπάρχον API της Party zone (create, add, sort).
 */
class PartyWizardActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var p: Palette
    private lateinit var inv: Invite
    private lateinit var body: LinearLayout
    private lateinit var title: TextView
    private lateinit var progress: TextView
    private lateinit var backBtn: TextView
    private lateinit var nextBtn: TextView
    private var alive = true

    private var step = 0
    private var loaded = false
    private var hasParty = false
    private var maxTracks = 60
    private var styles: List<Pair<String, String>> = emptyList()
    private var styleId = ""
    private var name = ""
    private var allGenres: List<Pair<String, Int>> = emptyList()
    private val pickedGenres = linkedSetOf<String>()
    private val picked = LinkedHashMap<String, JSONObject>()
    private var curGenre = ""
    private var q = ""
    private var gen = 0
    private var busy = false

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
    private fun dpi(v: Float): Int = dp(v).toInt()
    private fun shape(fill: Int, r: Float, stroke: Int = 0) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r); if (stroke != 0) setStroke(dpi(1.5f), stroke)
    }
    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT) = LinearLayout.LayoutParams(w, h)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun bigBtn(text: String, primary: Boolean, fn: () -> Unit) = tv(text, 17f, if (primary) p.accentFg else p.fg, true).apply {
        gravity = Gravity.CENTER; setPadding(dpi(12f), dpi(14f), dpi(12f), dpi(14f))
        background = if (primary) shape(p.accent, 14f) else shape(p.field, 14f, p.line); setOnClickListener { fn() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val i = Prefs.invite(this)
        if (i == null) { finish(); return }
        inv = i
        val dark = Prefs.dark(this)
        p = Mood.palette(intent.getStringExtra("mood") ?: "ape1", dark)
        window.statusBarColor = p.page; window.navigationBarColor = p.page
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(p.page); fitsSystemWindows = true }
        try { WindowInsetsControllerCompat(window, root).isAppearanceLightStatusBars = !dark } catch (e: Exception) { }
        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(20f), dpi(14f), dpi(20f), dpi(6f)) }
        progress = tv("", 13f, p.sub, true); title = tv("", 24f, p.fg, true)
        head.addView(progress); head.addView(title)
        root.addView(head)
        val scroll = ScrollView(this)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(20f), dpi(8f), dpi(20f), dpi(20f)) }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(16f), dpi(8f), dpi(16f), dpi(12f)) }
        backBtn = bigBtn("Back", false) { if (!busy) { if (step == firstStep()) finish() else { step--; render() } } }
        nextBtn = bigBtn("Next", true) { if (!busy) next() }
        bar.addView(backBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dpi(8f) })
        bar.addView(nextBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
        root.addView(bar)
        setContentView(root)
        body.addView(tv("Loading…", 15f, p.sub))
        io.execute {
            try {
                val v = PartyApi.state(inv)
                val j = PartyApi.browse(inv, "", "", 0)
                main.post { if (alive) init(v, j) }
            } catch (e: Exception) { main.post { toast(e.message ?: "Error"); finish() } }
        }
    }

    override fun onDestroy() { super.onDestroy(); alive = false; io.shutdownNow() }

    private fun firstStep() = if (hasParty) 1 else 0

    private fun init(v: JSONObject, j: JSONObject) {
        if (!v.optBoolean("enabled")) { toast("Party zone is turned off."); finish(); return }
        val mine = v.optJSONObject("mine")
        hasParty = mine != null
        maxTracks = v.optJSONObject("limits")?.optInt("maxTracks", 60) ?: 60
        val sa = v.optJSONArray("styles") ?: JSONArray()
        styles = (0 until sa.length()).map { sa.getJSONObject(it).let { s -> s.optString("id") to s.optString("label") } }
        styleId = mine?.optString("style", "") ?: ""
        if (styleId.isEmpty()) styleId = styles.firstOrNull()?.first ?: "harmonic"
        val ga = j.optJSONArray("genres") ?: JSONArray()
        allGenres = (0 until ga.length()).mapNotNull { ga.optJSONObject(it)?.let { x -> x.optString("name") to x.optInt("count") } }.sortedByDescending { it.second }
        if (hasParty) name = mine!!.optString("name")
        loaded = true; step = firstStep(); render()
    }

    private fun render() {
        if (!loaded) return
        body.removeAllViews()
        val total = if (hasParty) 3 else 4
        val n = if (hasParty) step else step + 1
        progress.text = "STEP $n OF $total"
        backBtn.text = if (step == firstStep()) "Cancel" else "Back"
        nextBtn.text = if (step == 3) (if (hasParty) "Add to my party" else "Create my party") else "Next"
        when (step) { 0 -> s1(); 1 -> s2(); 2 -> s3(); else -> s4() }
    }

    private fun input(hint: String) = EditText(this).apply {
        this.hint = hint; setHintTextColor(p.sub); setTextColor(p.fg); textSize = 17f; inputType = InputType.TYPE_CLASS_TEXT
        background = shape(p.field, 12f, p.line); setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
    }

    private fun s1() {
        title.text = "Name your party"
        body.addView(tv("Friends will join with a code. You can change the name later.", 14f, p.sub))
        val e = input("Party name (optional)").apply { setText(name); setOnFocusChangeListener { _, _ -> name = text.toString() } }
        e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { name = s.toString() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        body.addView(e, lp().apply { topMargin = dpi(12f) })
        body.addView(tv("How should the songs flow?", 17f, p.fg, true), lp().apply { topMargin = dpi(22f) })
        body.addView(tv("This is how the playlist will be ordered so it mixes smoothly.", 13f, p.sub))
        for ((id, label) in styles) {
            val on = id == styleId
            val c = tv((if (on) "●  " else "○  ") + label, 16f, p.fg, on).apply {
                background = shape(p.field, 12f, if (on) p.accent else p.line); setPadding(dpi(14f), dpi(14f), dpi(14f), dpi(14f))
                setOnClickListener { styleId = id; render() }
            }
            body.addView(c, lp().apply { topMargin = dpi(8f) })
        }
    }

    private fun s2() {
        title.text = "Pick the vibe"
        body.addView(tv("Tap the genres you like. You can pick several, or skip to search songs directly.", 14f, p.sub))
        if (allGenres.isEmpty()) { body.addView(tv("No genres found in the library.", 14f, p.sub)); return }
        val fl = FlowLayout(this)
        for ((g, c) in allGenres.take(120)) {
            val on = g in pickedGenres
            val chip = tv("$g · $c", 15f, if (on) p.accentFg else p.fg, on).apply {
                background = if (on) shape(p.accent, 999f) else shape(p.field, 999f, p.line)
                setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(10f))
                setOnClickListener { if (on) pickedGenres.remove(g) else pickedGenres.add(g); render() }
            }
            fl.addView(chip, ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dpi(8f), dpi(8f), 0) })
        }
        body.addView(fl, lp().apply { topMargin = dpi(8f) })
    }

    private lateinit var resBox: LinearLayout
    private lateinit var countTv: TextView

    private fun s3() {
        title.text = "Choose songs"
        countTv = tv("", 14f, p.accent, true)
        body.addView(countTv)
        val tabs = FlowLayout(this)
        val opts = listOf("") + pickedGenres.toList()
        if (curGenre !in opts) curGenre = opts.first()
        for (g in opts) {
            val on = g == curGenre
            val chip = tv(if (g.isEmpty()) "All songs" else g, 14f, if (on) p.accentFg else p.fg, true).apply {
                background = if (on) shape(p.accent, 999f) else shape(p.field, 999f, p.line); setPadding(dpi(14f), dpi(8f), dpi(14f), dpi(8f))
                setOnClickListener { curGenre = g; render() }
            }
            tabs.addView(chip, ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dpi(8f), dpi(8f), 0) })
        }
        body.addView(tabs, lp())
        val s = input("Search title or artist").apply { setText(q) }
        s.setOnEditorActionListener { _, _, _ -> q = s.text.toString().trim(); load(); true }
        s.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        body.addView(s, lp().apply { topMargin = dpi(8f) })
        body.addView(bigBtn("Surprise me: add 10 songs", false) { surprise() }, lp().apply { topMargin = dpi(8f) })
        resBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(resBox, lp().apply { topMargin = dpi(8f) })
        upd(); load()
    }

    private fun upd() { if (::countTv.isInitialized && step == 2) countTv.text = "${picked.size} of $maxTracks songs selected" }

    private fun row(t: JSONObject): View {
        val id = t.optString("id")
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(12f), dpi(10f), dpi(10f), dpi(10f)) }
        val d = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        d.addView(tv(t.optString("title"), 15.5f, p.fg, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        val bpm = t.optInt("bpm")
        d.addView(tv(listOf(t.optString("artist"), if (bpm > 0) "$bpm BPM" else "").filter { it.isNotEmpty() }.joinToString(" · "), 13f, p.sub).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        r.addView(d, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val inParty = t.optBoolean("inParty")
        val b = tv("", 20f, p.fg, true).apply { gravity = Gravity.CENTER; minWidth = dpi(48f); setPadding(0, dpi(8f), 0, dpi(8f)) }
        fun paint() {
            val on = inParty || picked.containsKey(id)
            b.text = if (on) "✓" else "＋"; b.setTextColor(if (on) p.accentFg else p.fg)
            b.background = if (on) shape(p.accent, 12f) else shape(p.field, 12f, p.line); b.alpha = if (inParty) 0.5f else 1f
        }
        paint()
        if (!inParty) b.setOnClickListener {
            if (picked.containsKey(id)) picked.remove(id)
            else if (picked.size >= maxTracks) { toast("Maximum $maxTracks songs"); return@setOnClickListener }
            else picked[id] = t
            paint(); upd()
        }
        r.addView(b)
        r.background = shape(p.field, 12f, p.line)
        return r
    }

    private fun load(then: ((JSONArray) -> Unit)? = null) {
        val my = ++gen; val g = curGenre; val qq = q
        if (then == null) { resBox.removeAllViews(); resBox.addView(tv("Loading…", 13.5f, p.sub)) }
        io.execute {
            try {
                val j = PartyApi.browse(inv, g, qq, 0)
                val items = j.optJSONArray("items") ?: JSONArray()
                main.post {
                    if (!alive || my != gen) return@post
                    if (then != null) { then(items); return@post }
                    resBox.removeAllViews()
                    if (items.length() == 0) resBox.addView(tv("No songs found.", 13.5f, p.sub))
                    for (k in 0 until items.length()) resBox.addView(row(items.getJSONObject(k)), lp().apply { topMargin = dpi(6f) })
                    if (j.optInt("total") > items.length()) resBox.addView(tv("Showing the first ${items.length()} of ${j.optInt("total")}. Use search to find more.", 12.5f, p.sub).apply { setPadding(0, dpi(8f), 0, 0) })
                }
            } catch (e: Exception) { main.post { toast(e.message ?: "Error") } }
        }
    }

    private fun surprise() {
        val pool = if (pickedGenres.isEmpty() || curGenre.isNotEmpty()) listOf(curGenre) else pickedGenres.toList()
        var left = pool.size; val got = ArrayList<JSONObject>()
        for (g in pool) io.execute {
            try {
                val items = PartyApi.browse(inv, g, "", 0).optJSONArray("items") ?: JSONArray()
                synchronized(got) { for (k in 0 until items.length()) got.add(items.getJSONObject(k)); left-- }
                if (left == 0) main.post {
                    if (!alive) return@post
                    var n = 0
                    for (t in got.filter { !it.optBoolean("inParty") && !picked.containsKey(it.optString("id")) }.shuffled()) {
                        if (n >= 10 || picked.size >= maxTracks) break
                        picked[t.optString("id")] = t; n++
                    }
                    toast("$n songs added"); render()
                }
            } catch (e: Exception) { main.post { toast(e.message ?: "Error") } }
        }
    }

    private fun s4() {
        title.text = if (hasParty) "Ready to add" else "Ready to start"
        val label = styles.firstOrNull { it.first == styleId }?.second ?: styleId
        if (!hasParty) body.addView(tv("Party: " + (name.ifBlank { "My party" }), 17f, p.fg, true))
        body.addView(tv("${picked.size} songs selected", 17f, p.fg, true))
        body.addView(tv("Flow: $label", 14f, p.sub))
        if (pickedGenres.isNotEmpty()) body.addView(tv("Genres: " + pickedGenres.joinToString(", "), 14f, p.sub))
        if (picked.isEmpty()) body.addView(tv("You haven't picked any songs. You can add them later inside the party.", 14f, p.accent, true), lp().apply { topMargin = dpi(12f) })
        body.addView(tv("The playlist is sorted automatically so neighbouring songs mix well. You and your friends can change it any time.", 13.5f, p.sub), lp().apply { topMargin = dpi(14f) })
    }

    private fun next() {
        if (step < 3) { step++; render(); return }
        busy = true; nextBtn.text = "Working…"
        io.execute {
            try {
                if (!hasParty) PartyApi.act(inv, "create", JSONObject().put("name", name.trim()))
                val ids = picked.keys.toList()
                for (c in ids.chunked(50)) PartyApi.act(inv, "add", JSONObject().put("ids", JSONArray(c)))
                if (ids.size > 1) PartyApi.act(inv, "sort", JSONObject().put("style", styleId).put("lockFirst", false))
                main.post { toast(if (hasParty) "Songs added" else "Your party is ready"); finish() }
            } catch (e: Exception) { main.post { busy = false; render(); toast(e.message ?: "Error") } }
        }
    }
}
