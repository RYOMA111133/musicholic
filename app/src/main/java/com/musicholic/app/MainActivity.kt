package com.musicholic.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Html
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

class Song(val id: String, val name: String)
class PL(val name: String, val songs: MutableList<Song>)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("mh", MODE_PRIVATE) }
    private var hue = 270f
    private var player: YouTubePlayer? = null
    private var queue = listOf<Song>()
    private var cur = -1
    private var playing = false
    private val keep = mutableListOf<Button>()
    private lateinit var root: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var nowTv: TextView
    private lateinit var playBtn: ImageButton
    private lateinit var bigSearch: ImageButton
    private lateinit var home: LinearLayout
    private lateinit var searchPage: ScrollView
    private lateinit var pageHost: ScrollView
    private lateinit var pageBox: LinearLayout
    private lateinit var yt: YouTubePlayerView
    private lateinit var results: LinearLayout
    private lateinit var msg: TextView
    private lateinit var current: View

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun accent() = Color.HSVToColor(floatArrayOf(hue, 0.4f, 1f))
    private fun bg() = Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.09f))
    private fun panel() = Color.HSVToColor(floatArrayOf(hue, 0.3f, 0.22f))
    private fun round(c: Int, r: Int = 14) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    private fun btn(t: String, main: Boolean, persist: Boolean = false, f: () -> Unit): Button {
        val b = Button(this)
        b.text = t; b.isAllCaps = false; b.tag = main
        b.setTextColor(if (main) Color.BLACK else Color.WHITE)
        b.background = round(if (main) accent() else panel())
        b.setOnClickListener { f() }
        if (persist) keep.add(b)
        return b
    }
    private fun label(t: String) = TextView(this).apply { text = t; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(10), 0, dp(6)) }

    private fun load(k: String): MutableList<Song> {
        val a = JSONArray(prefs.getString(k, "[]"))
        return MutableList(a.length()) { val o = a.getJSONObject(it); Song(o.getString("id"), o.getString("name")) }
    }
    private fun toJson(l: List<Song>) = JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name) })
    private fun save(k: String, l: List<Song>) = prefs.edit().putString(k, toJson(l).toString()).apply()
    private fun loadPL(): MutableList<PL> {
        val a = JSONArray(prefs.getString("lists", "[]"))
        return MutableList(a.length()) { i ->
            val o = a.getJSONObject(i); val s = o.getJSONArray("songs")
            PL(o.getString("name"), MutableList(s.length()) { j -> Song(s.getJSONObject(j).getString("id"), s.getJSONObject(j).getString("name")) })
        }
    }
    private fun savePL(l: List<PL>) = prefs.edit().putString("lists", JSONArray(l.map { JSONObject().put("name", it.name).put("songs", toJson(it.songs)) }).toString()).apply()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        hue = prefs.getFloat("hue", 270f)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        home = buildHome(); searchPage = buildSearch()
        pageBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        pageHost = ScrollView(this).apply { addView(pageBox) }
        for (v in listOf<View>(home, searchPage, pageHost)) { content.addView(v, FrameLayout.LayoutParams(-1, -1)); v.visibility = View.INVISIBLE }
        home.visibility = View.VISIBLE; current = home
        bar = buildBar(); root.addView(bar)
        setContentView(root); applyTheme()
    }

    private fun applyTheme() {
        root.setBackgroundColor(bg()); bar.background = round(panel(), 22)
        window.statusBarColor = bg(); window.navigationBarColor = bg()
        for (b in keep) b.background = round(if (b.tag == true) accent() else panel())
        bigSearch.background = round(accent(), 32)
        playBtn.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent()) }
    }

    private fun buildHome(): LinearLayout {
        val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) }
        fun tab(t: String, w: Float, f: () -> Unit) =
            top.addView(btn(t, false, true, f), LinearLayout.LayoutParams(0, -2, w).apply { setMargins(dp(3), 0, dp(3), 0) })
        tab("Saved songs", 1f) { openSongs("Saved songs", "saved") }
        tab("Liked songs", 1f) { openSongs("Liked songs", "liked") }
        tab("Playlists", 1f) { openPlaylists() }
        tab("⚙", 0.4f) { openSettings() }
        h.addView(top, LinearLayout.LayoutParams(-1, -2))
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val s = minOf((resources.displayMetrics.widthPixels * 0.6f).toInt(), dp(230))
        bigSearch = ImageButton(this).apply {
            setImageResource(R.drawable.ic_search); scaleType = ImageView.ScaleType.CENTER_INSIDE
            setColorFilter(Color.BLACK); setPadding(dp(45), dp(45), dp(45), dp(45)); contentDescription = "Search songs"
            setOnClickListener { go(searchPage) }
        }
        mid.addView(bigSearch, LinearLayout.LayoutParams(s, s))
        mid.addView(TextView(this).apply { text = "Search songs"; textSize = 18f; setTextColor(Color.WHITE); setPadding(0, dp(14), 0, 0) })
        h.addView(mid, LinearLayout.LayoutParams(-1, 0, 1f))
        return h
    }

    private fun buildSearch(): ScrollView {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(14)) }
        col.addView(btn("←", false, true) { go(home) })
        yt = YouTubePlayerView(this)
        yt.enableAutomaticInitialization = false
        yt.initialize(object : AbstractYouTubePlayerListener() {
            override fun onReady(youTubePlayer: YouTubePlayer) { player = youTubePlayer }
            override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                runOnUiThread {
                    when (state) {
                        PlayerConstants.PlayerState.ENDED -> next(1)
                        PlayerConstants.PlayerState.PLAYING -> setPlaying(true)
                        PlayerConstants.PlayerState.PAUSED -> setPlaying(false)
                        else -> {}
                    }
                }
            }
        })
        col.addView(yt, LinearLayout.LayoutParams(-1, dp(210)).apply { topMargin = dp(10) })
        val acts = LinearLayout(this)
        acts.addView(btn("Save this song", false, true) { addCurrent("saved") })
        acts.addView(btn("♡ Like", false, true) { addCurrent("liked") })
        col.addView(acts)
        val q = EditText(this).apply {
            hint = "Search a song or artist"; setSingleLine(); setTextColor(Color.WHITE)
            setHintTextColor(0x99FFFFFF.toInt()); imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        q.setOnEditorActionListener { _, _, _ -> search(q.text.toString()); true }
        val line = LinearLayout(this)
        line.addView(q, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(btn("Search", true, true) { search(q.text.toString()) })
        col.addView(line)
        msg = label("")
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(msg); col.addView(results)
        return ScrollView(this).apply { addView(col) }
    }

    private fun buildBar(): LinearLayout {
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(8), dp(10), dp(8)) }
        nowTv = TextView(this).apply { text = "Nothing playing"; setTextColor(Color.WHITE); setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
        r.addView(nowTv, LinearLayout.LayoutParams(0, -2, 1f))
        fun ib(res: Int, d: String, f: () -> Unit) = ImageButton(this).apply {
            setImageResource(res); setColorFilter(Color.WHITE); background = null; contentDescription = d
            setOnClickListener { f() }
        }
        r.addView(ib(R.drawable.ic_prev, "Back") { next(-1) }, LinearLayout.LayoutParams(dp(46), dp(46)))
        playBtn = ib(R.drawable.ic_play, "Play") {
            if (player == null || cur < 0) go(searchPage) else if (playing) player?.pause() else player?.play()
        }
        playBtn.setColorFilter(Color.BLACK)
        r.addView(playBtn, LinearLayout.LayoutParams(dp(46), dp(46)).apply { setMargins(dp(4), 0, dp(4), 0) })
        r.addView(ib(R.drawable.ic_next, "Next") { next(1) }, LinearLayout.LayoutParams(dp(46), dp(46)))
        return r
    }

    private fun setPlaying(p: Boolean) { playing = p; playBtn.setImageResource(if (p) R.drawable.ic_pause else R.drawable.ic_play) }

    private fun playAt(list: List<Song>, i: Int) {
        queue = list.toList(); cur = i
        nowTv.text = queue[i].name
        player?.loadVideo(queue[i].id, 0f) ?: run { msg.text = "Player is still loading. Try again in a moment." }
        renderResults()
    }
    private fun next(d: Int) { if (queue.isNotEmpty()) playAt(queue, (cur + d + queue.size) % queue.size) }

    private fun addCurrent(k: String) {
        val s = queue.getOrNull(cur)
        if (s == null) { msg.text = "Play a song first."; return }
        val l = load(k)
        if (l.none { it.id == s.id }) { l.add(s); save(k, l) }
        msg.text = if (k == "saved") "Song saved." else "Added to Liked songs."
    }

    private fun search(q: String) {
        val key = prefs.getString("key", "") ?: ""
        if (key.isBlank()) { msg.text = "Add your API key in Settings (⚙ on the home screen) first."; return }
        if (q.isBlank()) return
        msg.text = "Searching…"
        Thread {
            try {
                val u = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoCategoryId=10&videoEmbeddable=true&maxResults=20" +
                    "&q=" + URLEncoder.encode(q, "UTF-8") + "&key=" + URLEncoder.encode(key, "UTF-8")
                val a = JSONObject(URL(u).readText()).getJSONArray("items")
                val l = List(a.length()) { i ->
                    val v = a.getJSONObject(i)
                    Song(v.getJSONObject("id").getString("videoId"),
                        Html.fromHtml(v.getJSONObject("snippet").getString("title"), Html.FROM_HTML_MODE_LEGACY).toString())
                }
                runOnUiThread { queue = l; cur = -1; msg.text = if (l.isEmpty()) "No songs found." else ""; renderResults() }
            } catch (e: Exception) {
                runOnUiThread { msg.text = "Search failed. Check your API key and internet." }
            }
        }.start()
    }

    private fun renderResults() {
        results.removeAllViews()
        queue.forEachIndexed { i, s -> results.addView(row(s.name, i == cur, { playAt(queue, i) }, null)) }
    }

    private fun row(t: String, on: Boolean, open: () -> Unit, del: (() -> Unit)?): View {
        val r = LinearLayout(this).apply { setPadding(0, dp(4), 0, dp(4)) }
        val b = Button(this)
        b.text = t; b.isAllCaps = false; b.gravity = Gravity.START or Gravity.CENTER_VERTICAL; b.setTextColor(Color.WHITE)
        b.background = round(if (on) Color.HSVToColor(floatArrayOf(hue, 0.4f, 0.5f)) else panel())
        b.setOnClickListener { open() }
        r.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        if (del != null) {
            val d = Button(this)
            d.text = "🗑"; d.contentDescription = "Delete"; d.background = round(panel()); d.setOnClickListener { del() }
            r.addView(d, LinearLayout.LayoutParams(dp(52), -1).apply { leftMargin = dp(6) })
        }
        return r
    }

    private fun go(v: View) {
        for (c in arrayOf<View>(home, searchPage, pageHost)) {
            if (c === v) {
                c.animate().cancel(); c.visibility = View.VISIBLE; c.alpha = 0f; c.translationY = dp(16).toFloat()
                c.animate().alpha(1f).translationY(0f).setDuration(250).start()
            } else if (c.visibility == View.VISIBLE) {
                c.animate().alpha(0f).setDuration(200).withEndAction { if (current !== c) c.visibility = View.INVISIBLE }.start()
            }
        }
        current = v
    }

    private fun page(t: String, back: () -> Unit = { go(home) }, fill: LinearLayout.() -> Unit) {
        pageBox.removeAllViews()
        val h = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        h.addView(btn("←", false) { back() })
        h.addView(TextView(this).apply { text = t; textSize = 20f; setTextColor(Color.WHITE); setPadding(dp(14), 0, 0, 0) })
        pageBox.addView(h); pageBox.fill()
        pageHost.scrollTo(0, 0); go(pageHost)
    }

    private fun openSongs(t: String, k: String) {
        page(t) {
            val l = load(k)
            if (l.isEmpty()) addView(label("No songs here yet."))
            l.forEachIndexed { i, s ->
                addView(row(s.name, false, { playAt(l, i); go(searchPage) }, { l.removeAt(i); save(k, l); openSongs(t, k) }))
            }
        }
    }

    private fun openPlaylists() {
        page("Playlists") {
            val all = loadPL()
            addView(btn("+\nMake a playlist", false) {
                nameDialog { n -> all.add(PL(n, mutableListOf())); savePL(all); openPlaylists() }
            }, LinearLayout.LayoutParams(-1, dp(120)).apply { topMargin = dp(10); bottomMargin = dp(10) })
            all.forEachIndexed { i, p ->
                addView(row(p.name, false, { openPlaylist(all, i, false) },
                    { confirm { all.removeAt(i); savePL(all); openPlaylists() } }))
            }
        }
    }

    private fun openPlaylist(all: MutableList<PL>, i: Int, adding: Boolean) {
        val p = all[i]
        page(p.name, { openPlaylists() }) {
            addView(btn("+\nAdd songs", false) { openPlaylist(all, i, !adding) }, LinearLayout.LayoutParams(-1, dp(90)))
            if (adding) {
                val pool = (load("saved") + load("liked")).distinctBy { it.id }.filter { s -> p.songs.none { x -> x.id == s.id } }
                if (pool.isEmpty()) addView(label("No more songs to add. Save or like some first."))
                pool.forEach { s -> addView(row("+ " + s.name, false, { p.songs.add(s); savePL(all); openPlaylist(all, i, true) }, null)) }
            }
            p.songs.forEachIndexed { j, s ->
                addView(row(s.name, false, { playAt(p.songs, j); go(searchPage) },
                    { p.songs.removeAt(j); savePL(all); openPlaylist(all, i, adding) }))
            }
        }
    }

    private fun openSettings() {
        page("Settings") {
            addView(label("YouTube API key"))
            val k = EditText(this@MainActivity)
            k.setText(prefs.getString("key", "")); k.setSingleLine(); k.setTextColor(Color.WHITE)
            k.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            addView(k)
            val st = label("")
            addView(btn("Save key", true) { prefs.edit().putString("key", k.text.toString().trim()).apply(); st.text = "Key saved." })
            addView(st)
            addView(label("App color"))
            val sb = SeekBar(this@MainActivity)
            sb.max = 360; sb.progress = hue.toInt()
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { hue = p.toFloat(); prefs.edit().putFloat("hue", hue).apply(); applyTheme() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            addView(sb)
        }
    }

    private fun nameDialog(ok: (String) -> Unit) {
        val e = EditText(this)
        AlertDialog.Builder(this).setTitle("Name ur playlist").setView(e)
            .setPositiveButton("OK!") { _, _ -> val n = e.text.toString().trim(); if (n.isNotEmpty()) ok(n) }
            .setNegativeButton("Cancel", null).show()
    }
    private fun confirm(yes: () -> Unit) {
        AlertDialog.Builder(this).setMessage("Are u sure u want to delete this playlist?")
            .setPositiveButton("Yes") { _, _ -> yes() }.setNegativeButton("Cancel", null).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (current !== home) go(home) else super.onBackPressed() }
    override fun onDestroy() { yt.release(); super.onDestroy() }
}
