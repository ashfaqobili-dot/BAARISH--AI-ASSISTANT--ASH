package com.baarish.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt

class MemoryBrain(private val context: Context) : SQLiteOpenHelper(context, "baarish_brain.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, topic TEXT, fact TEXT, mood TEXT, ts INTEGER)")
        db.execSQL("CREATE TABLE habits (id INTEGER PRIMARY KEY AUTOINCREMENT, action_key TEXT, bucket INTEGER, cnt INTEGER, last_ts INTEGER, UNIQUE(action_key, bucket))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        db.execSQL("DROP TABLE IF EXISTS memories"); db.execSQL("DROP TABLE IF EXISTS habits"); onCreate(db)
    }

    fun saveFact(topic: String, fact: String, mood: String = "neutral") {
        val t = topic.trim(); val f = fact.trim()
        if (t.isEmpty() || f.isEmpty()) return
        val db = writableDatabase
        db.delete("memories", "topic = ?", arrayOf(t))
        db.insert("memories", null, ContentValues().apply {
            put("topic", t); put("fact", f); put("mood", mood); put("ts", System.currentTimeMillis())
        })
    }

    fun autoLearnFromUser(userText: String) {
        val l = userText.trim().lowercase()
        val mood = detectMood(l)
        if (mood != "neutral") saveFact("recent_mood", "Feeling $mood: ${userText.take(90)}", mood)

        val patterns = listOf(
            "my name is " to "user_name",
            "call me " to "nickname",
            "i live in " to "city",
            "my birthday is " to "birthday",
            "my favorite " to "favorite",
            "i love " to "likes",
            "i hate " to "dislikes",
            "remember that " to "note_${System.currentTimeMillis() % 1000}"
        )
        for ((p, key) in patterns) {
            if (l.contains(p)) {
                val valText = userText.substringAfter(p, "").ifEmpty { l.substringAfter(p) }.trim().take(100)
                if (valText.length >= 2) saveFact(key, valText, mood)
            }
        }
    }

    private fun detectMood(l: String): String = when {
        listOf("sad", "cry", "hurt", "depressed", "broken", "lonely", "upset").any { l.contains(it) } -> "sad"
        listOf("stress", "overwhelmed", "anxious", "tension", "tired", "exhausted", "worried").any { l.contains(it) } -> "stressed"
        listOf("angry", "mad", "frustrated", "annoyed").any { l.contains(it) } -> "angry"
        listOf("happy", "excited", "great", "awesome", "love you", "good day").any { l.contains(it) } -> "happy"
        else -> "neutral"
    }

    fun recordHabit(actionKey: String) {
        if (actionKey.isBlank()) return
        val b = timeBucket()
        val db = writableDatabase
        val c = db.rawQuery("SELECT cnt FROM habits WHERE action_key=? AND bucket=?", arrayOf(actionKey, b.toString()))
        val oldCnt = if (c.moveToFirst()) c.getInt(0) else 0
        c.close()
        val cv = ContentValues().apply {
            put("action_key", actionKey); put("bucket", b); put("cnt", oldCnt + 1); put("last_ts", System.currentTimeMillis())
        }
        db.insertWithOnConflict("habits", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun timeBucket(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> 0; in 12..16 -> 1; in 17..20 -> 2; else -> 3
    }

    // On-device TF-IDF Cosine Similarity search + Live Situation Awareness
    fun buildSituationContext(query: String): String {
        val db = readableDatabase
        val docs = mutableListOf<Triple<String, String, Long>>()
        db.rawQuery("SELECT topic, fact, ts FROM memories ORDER BY ts DESC LIMIT 80", null).use { c ->
            while (c.moveToNext()) docs.add(Triple(c.getString(0), c.getString(1), c.getLong(2)))
        }

        val topMemories = if (docs.isEmpty()) "" else {
            val qTokens = tokenize(query)
            val docTokens = docs.map { tokenize("${it.first} ${it.second}") }
            val df = HashMap<String, Int>()
            for (dt in docTokens) for (w in dt.toSet()) df[w] = (df[w] ?: 0) + 1
            val nDocs = docs.size.toDouble()

            val scored = docs.mapIndexed { idx, d ->
                val sim = if (qTokens.isEmpty()) 0.0 else tfidfCosine(qTokens, docTokens[idx], df, nDocs)
                val ageDays = ((System.currentTimeMillis() - d.third) / 86400000.0).coerceAtLeast(0.0)
                val recency = 1.0 / (1.0 + ageDays * 0.25)
                (sim * 2.0 + recency * 0.35) to "${d.first}: ${d.second}"
            }.sortedByDescending { it.first }.take(5).map { it.second }
            scored.joinToString("; ")
        }

        val b = timeBucket()
        val topHabits = mutableListOf<String>()
        db.rawQuery("SELECT action_key, cnt FROM habits WHERE bucket=? ORDER BY cnt DESC LIMIT 3", arrayOf(b.toString())).use { c ->
            while (c.moveToNext()) topHabits.add("${c.getString(0)}(${c.getInt(1)}x)")
        }

        val now = SimpleDateFormat("EEE, hh:mm a", Locale.getDefault()).format(Date())
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val bat = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val partList = mutableListOf("Now: $now, Battery: $bat%")
        if (topHabits.isNotEmpty()) partList.add("Usual habits now: ${topHabits.joinToString(", ")}")
        if (topMemories.isNotEmpty()) partList.add("Relevant Memories: $topMemories")
        return partList.joinToString(" | ")
    }

    private fun tokenize(s: String): List<String> =
        s.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").split(Regex("\\s+")).filter { it.length >= 2 }

    private fun tfidfCosine(q: List<String>, d: List<String>, df: Map<String, Int>, nDocs: Double): Double {
        if (d.isEmpty()) return 0.0
        val allTerms = (q + d).toSet()
        var dot = 0.0; var nq = 0.0; var nd = 0.0
        for (w in allTerms) {
            val idf = ln((nDocs + 1.0) / ((df[w] ?: 0) + 1.0)) + 1.0
            val wq = q.count { it == w } * idf
            val wd = d.count { it == w } * idf
            dot += wq * wd; nq += wq * wq; nd += wd * wd
        }
        return if (nq == 0.0 || nd == 0.0) 0.0 else dot / (sqrt(nq) * sqrt(nd))
    }

    fun wipeAll() {
        writableDatabase.apply { delete("memories", null, null); delete("habits", null, null) }
    }
}
