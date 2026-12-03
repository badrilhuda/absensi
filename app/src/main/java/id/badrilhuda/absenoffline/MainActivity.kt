package id.badrilhuda.absenoffline

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import com.google.zxing.integration.android.IntentIntegrator
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var db: AttendanceDb
    private lateinit var list: LinearLayout
    private lateinit var info: TextView
    private lateinit var timerText: TextView
    private var countdown: CountDownTimer? = null
    private var secondsLeft = 60

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = AttendanceDb(this)
        buildScreen()
        refresh()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 20, 18, 18)
            setBackgroundColor(0xFFF4F7F5.toInt())
        }
        val title = TextView(this).apply {
            text = "ABSEN OFFLINE"
            textSize = 25f
            setTextColor(0xFF145C3A.toInt())
            gravity = Gravity.CENTER
        }
        info = TextView(this).apply { textSize = 14f; gravity = Gravity.CENTER; setPadding(0, 8, 0, 12) }
        timerText = TextView(this).apply {
            text = "Timer: 01:00"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(0xFF145C3A.toInt())
            setPadding(0, 6, 0, 8)
        }
        root.addView(title)
        root.addView(info)
        root.addView(timerText)
        val timerRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        timerRow.addView(button("Mulai Timer") { startTimer() })
        timerRow.addView(button("Reset") { resetTimer() })
        root.addView(timerRow)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        actions.addView(button("＋ Tambah Peserta") { addParticipant() })
        val row = LinearLayout(this)
        row.addView(button("Scan QR") { scanQr() }, weight())
        row.addView(button("Rekap Bulanan") { showMonthly() }, weight())
        actions.addView(row)
        val row2 = LinearLayout(this)
        row2.addView(button("Ekspor Excel/CSV") { exportCsv() }, weight())
        row2.addView(button("Backup Data") { backupJson() }, weight())
        actions.addView(row2)
        actions.addView(button("Pulihkan Backup JSON") { restoreJson() })
        root.addView(actions)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 8, 0, 0) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 13f
        setOnClickListener { action() }
    }

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun refresh() {
        list.removeAllViews()
        val people = db.people()
        val present = db.presentIds(today())
        info.text = "${today()}   •   Hadir ${present.size}/${people.size}   •   Peserta ${people.size}/100"
        if (people.isEmpty()) {
            list.addView(TextView(this).apply { text = "Belum ada peserta. Tekan Tambah Peserta."; textSize = 16f; setPadding(8, 18, 8, 8) })
        }
        people.forEach { p ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(4, 3, 4, 3)
            }
            val name = TextView(this).apply {
                text = "${p.second}\nID: ${p.first}"
                textSize = 15f
                setTextColor(0xFF202820.toInt())
            }
            line.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
            line.addView(TextView(this).apply {
                text = if (p.first in present) "✓ HADIR" else "BELUM"
                setTextColor(if (p.first in present) 0xFF168447.toInt() else 0xFF777777.toInt())
                textSize = 12f
            })
            line.addView(button("Hadir") { mark(p.first) })
            line.addView(button("QR") { showQr(p.first, p.second) })
            list.addView(line)
            list.addView(ViewDivider(this))
        }
    }

    private fun addParticipant() {
        val input = EditText(this).apply { hint = "Nama peserta"; singleLine = true }
        AlertDialog.Builder(this).setTitle("Tambah Peserta").setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    if (db.people().size >= 100) toast("Maksimal 100 peserta")
                    else { db.addPerson(name); refresh() }
                }
            }.setNegativeButton("Batal", null).show()
    }

    private fun mark(id: Long) {
        db.mark(id, today())
        refresh()
        toast("Presensi tersimpan")
    }

    private fun scanQr() {
        IntentIntegrator(this).setCaptureActivity(com.journeyapps.barcodescanner.CaptureActivity::class.java)
            .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE).setPrompt("Arahkan kamera ke QR peserta")
            .setBeepEnabled(false).initiateScan()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (result != null) {
            val raw = result.contents
            if (raw != null && raw.startsWith("ABSEN:")) {
                val id = raw.removePrefix("ABSEN:").toLongOrNull()
                if (id != null && db.personName(id) != null) mark(id) else toast("QR peserta tidak dikenal")
            } else if (raw != null) toast("QR tidak valid. Gunakan QR dari tombol QR di daftar peserta.")
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun showQr(id: Long, name: String) {
        try {
            val bitmap: Bitmap = BarcodeEncoder().encodeBitmap("ABSEN:$id", BarcodeFormat.QR_CODE, 600, 600)
            val image = ImageView(this).apply { setImageBitmap(bitmap); adjustViewBounds = true }
            AlertDialog.Builder(this).setTitle("QR • $name").setView(image).setPositiveButton("Tutup", null).show()
        } catch (_: Exception) { toast("QR gagal dibuat") }
    }

    private fun startTimer() {
        countdown?.cancel()
        countdown = object : CountDownTimer(secondsLeft * 1000L, 1000) {
            override fun onTick(ms: Long) {
                secondsLeft = (ms / 1000L).toInt()
                timerText.text = "Timer: %02d:%02d".format(secondsLeft / 60, secondsLeft % 60)
            }
            override fun onFinish() { secondsLeft = 0; timerText.text = "Waktu presensi habis" }
        }.start()
    }

    private fun resetTimer() {
        countdown?.cancel(); secondsLeft = 60
        timerText.text = "Timer: 01:00"
    }

    private fun showMonthly() {
        val month = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        val rows = db.monthly(month)
        val message = if (rows.isEmpty()) "Belum ada data presensi bulan ini." else
            rows.joinToString("\n") { "${it.first}: ${it.second} kali hadir" }
        AlertDialog.Builder(this).setTitle("Rekap $month").setMessage(message)
            .setPositiveButton("Tutup", null).show()
    }

    private fun exportCsv() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "rekap-presensi-${today()}.csv")
        }
        startActivityForResult(intent, 41)
    }

    private fun backupJson() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "backup-absen-${today()}.json")
        }
        startActivityForResult(intent, 42)
    }

    private fun restoreJson() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
        }
        startActivityForResult(intent, 43)
    }

    override fun onResume() { super.onResume(); if (::list.isInitialized) refresh() }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun writeDocument(uri: android.net.Uri, text: String) {
        contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(text) }
        toast("File berhasil disimpan")
    }

    private fun csv(): String {
        val out = StringBuilder("\uFEFFTanggal,ID,Nama,Status\r\n")
        db.allAttendance().forEach { out.append("${it.date},${it.id},\"${it.name.replace("\"", "\"\"")}\",HADIR\r\n") }
        return out.toString()
    }

    private fun backup(): String {
        val root = JSONObject()
        val people = JSONArray()
        db.people().forEach { people.put(JSONObject().put("id", it.first).put("name", it.second)) }
        val attendance = JSONArray()
        db.allAttendance().forEach { attendance.put(JSONObject().put("id", it.id).put("name", it.name).put("date", it.date)) }
        root.put("people", people).put("attendance", attendance)
        return root.toString(2)
    }

    private fun handleDocument(request: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data!!
        try {
            when (request) {
                41 -> writeDocument(uri, csv())
                42 -> writeDocument(uri, backup())
                43 -> {
                    val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    val json = JSONObject(text)
                    db.restore(json)
                    refresh()
                    toast("Backup berhasil dipulihkan")
                }
            }
        } catch (e: Exception) { toast("Gagal: ${e.message}") }
    }

    private fun exportCsv() = handleExport(41)
    private fun backupJson() = handleExport(42)
    private fun handleExport(code: Int) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (code == 41) "text/csv" else "application/json"
            putExtra(Intent.EXTRA_TITLE, if (code == 41) "rekap-presensi-${today()}.csv" else "backup-absen-${today()}.json")
        }
        startActivityForResult(intent, code)
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode in 41..43) { handleDocument(requestCode, resultCode, data); return }
        val result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (result != null) {
            val raw = result.contents
            if (raw != null && raw.startsWith("ABSEN:")) {
                val id = raw.removePrefix("ABSEN:").toLongOrNull()
                if (id != null && db.personName(id) != null) mark(id) else toast("QR peserta tidak dikenal")
            } else if (raw != null) toast("QR tidak valid")
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }
}

private class ViewDivider(context: android.content.Context) : android.view.View(context) {
    init { setBackgroundColor(0xFFDDE5DF.toInt()) }
    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(w, 1) }
}

private class AttendanceDb(context: android.content.Context) : android.database.sqlite.SQLiteOpenHelper(context, "absen.db", null, 1) {
    override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
        db.execSQL("CREATE TABLE people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE attendance(id INTEGER PRIMARY KEY AUTOINCREMENT, person_id INTEGER NOT NULL, date TEXT NOT NULL, UNIQUE(person_id,date))")
    }
    override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun addPerson(name: String) { writableDatabase.execSQL("INSERT INTO people(name) VALUES(?)", arrayOf(name)) }
    fun people(): List<Pair<Long,String>> {
        val out = mutableListOf<Pair<Long,String>>()
        readableDatabase.rawQuery("SELECT id,name FROM people ORDER BY name", null).use { while(it.moveToNext()) out.add(it.getLong(0) to it.getString(1)) }
        return out
    }
    fun personName(id: Long): String? = readableDatabase.rawQuery("SELECT name FROM people WHERE id=?", arrayOf(id.toString())).use { if(it.moveToFirst()) it.getString(0) else null }
    fun mark(id: Long, date: String) { writableDatabase.execSQL("INSERT OR IGNORE INTO attendance(person_id,date) VALUES(?,?)", arrayOf(id,date)) }
    fun presentIds(date: String): Set<Long> {
        val out = mutableSetOf<Long>()
        readableDatabase.rawQuery("SELECT person_id FROM attendance WHERE date=?", arrayOf(date)).use { while(it.moveToNext()) out.add(it.getLong(0)) }
        return out
    }
    data class Attendance(val id: Long, val name: String, val date: String)
    fun allAttendance(): List<Attendance> {
        val out = mutableListOf<Attendance>()
        readableDatabase.rawQuery("SELECT p.id,p.name,a.date FROM attendance a JOIN people p ON p.id=a.person_id ORDER BY a.date DESC,p.name", null).use {
            while(it.moveToNext()) out.add(Attendance(it.getLong(0),it.getString(1),it.getString(2)))
        }
        return out
    }
    fun monthly(month: String): List<Pair<String,Int>> {
        val out = mutableListOf<Pair<String,Int>>()
        readableDatabase.rawQuery("SELECT p.name,COUNT(*) FROM attendance a JOIN people p ON p.id=a.person_id WHERE a.date LIKE ? GROUP BY p.id ORDER BY p.name", arrayOf("$month%")).use {
            while(it.moveToNext()) out.add(it.getString(0) to it.getInt(1))
        }
        return out
    }
    fun restore(json: JSONObject) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("attendance", null, null); db.delete("people", null, null)
            val people = json.getJSONArray("people")
            val ids = mutableMapOf<Long,Long>()
            for (i in 0 until people.length()) {
                val p = people.getJSONObject(i)
                db.execSQL("INSERT INTO people(name) VALUES(?)", arrayOf(p.getString("name")))
                val newId = android.database.DatabaseUtils.longForQuery(db, "SELECT last_insert_rowid()", null)
                ids[p.getLong("id")] = newId
            }
            val attendance = json.getJSONArray("attendance")
            for (i in 0 until attendance.length()) {
                val a = attendance.getJSONObject(i)
                val newId = ids[a.getLong("id")] ?: continue
                db.execSQL("INSERT OR IGNORE INTO attendance(person_id,date) VALUES(?,?)", arrayOf(newId,a.getString("date")))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
