
package com.example.duckaitexthelper

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val pickFilesRequest = 4102
    private val maxFileBytes = 1L * 1024 * 1024
    private val maxTotalChars = 100_000
    private var preparedText = ""

    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var copyButton: Button
    private lateinit var shareButton: Button
    private lateinit var openButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }

        val title = TextView(this).apply {
            text = "DuckAI File Helper"
            textSize = 24f
            gravity = Gravity.CENTER_VERTICAL
        }
        layout.addView(title)

        val description = TextView(this).apply {
            text = "اختر ملفات نصية أو برمجية، ثم انسخ محتواها والصقه في محادثة Duck.ai. التطبيق لا يرفع الملفات إلى Duck.ai تلقائياً."
            textSize = 15f
            setPadding(0, 12, 0, 18)
        }
        layout.addView(description)

        val chooseButton = Button(this).apply {
            text = "اختيار الملفات"
            setOnClickListener { chooseFiles() }
        }
        layout.addView(chooseButton, matchWidth())

        status = TextView(this).apply {
            text = "لم يتم اختيار ملفات بعد."
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        layout.addView(status)

        preview = TextView(this).apply {
            text = "ستظهر معاينة الملفات هنا."
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(12, 12, 12, 12)
        }

        val scroll = ScrollView(this).apply {
            addView(preview)
        }
        layout.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        copyButton = Button(this).apply {
            text = "نسخ المحتوى"
            isEnabled = false
            setOnClickListener { copyPreparedText() }
        }
        layout.addView(copyButton, matchWidth())

        shareButton = Button(this).apply {
            text = "مشاركة النص"
            isEnabled = false
            setOnClickListener { sharePreparedText() }
        }
        layout.addView(shareButton, matchWidth())

        openButton = Button(this).apply {
            text = "فتح Duck.ai"
            setOnClickListener { openDuckAi() }
        }
        layout.addView(openButton, matchWidth())

        setContentView(layout)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun chooseFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, pickFilesRequest)
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != pickFilesRequest ||
            resultCode != RESULT_OK ||
            data == null
        ) return

        val uris = mutableListOf<Uri>()

        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                uris.add(clip.getItemAt(i).uri)
            }
        }

        if (uris.isEmpty()) {
            data.data?.let { uris.add(it) }
        }

        if (uris.isEmpty()) {
            Toast.makeText(
                this,
                "لم يتم اختيار ملفات.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        processFiles(uris)
    }

    private fun processFiles(uris: List<Uri>) {
        val output = StringBuilder()
        var totalChars = 0
        var accepted = 0
        val skipped = mutableListOf<String>()

        for (uri in uris) {
            val name = getDisplayName(uri)

            try {
                val size = contentResolver
                    .openFileDescriptor(uri, "r")
                    ?.use { it.statSize } ?: -1L

                if (size > maxFileBytes) {
                    skipped.add("$name (أكبر من 1 MB)")
                    continue
                }

                val inputStream = contentResolver.openInputStream(uri)

                if (inputStream == null) {
                    skipped.add("$name (تعذرت القراءة)")
                    continue
                }

                val content = inputStream.bufferedReader(
                    Charsets.UTF_8
                ).use {
                    it.readText()
                }

                if (content.contains('\u0000')) {
                    skipped.add("$name (يبدو أنه ملف ثنائي)")
                    continue
                }

                if (totalChars + content.length > maxTotalChars) {
                    skipped.add("$name (تجاوز حد 100,000 حرف)")
                    continue
                }

                output.append("\n\n### File: ")
                    .append(name)
                    .append('\n')

                output.append("```text\n")
                output.append(content)
                output.append("\n```\n")

                totalChars += content.length
                accepted++

            } catch (e: Exception) {
                skipped.add("$name (خطأ في القراءة)")
            }
        }

        if (accepted == 0) {
            preparedText = ""
            status.text =
                "لم يتم قبول أي ملف. الملفات المتجاوزة: ${skipped.joinToString()}"

            preview.text = "لا يوجد محتوى جاهز."
            copyButton.isEnabled = false
            shareButton.isEnabled = false
            return
        }

        preparedText =
            "يرجى تحليل الملفات التالية. حافظ على أسماء الملفات، واشرح أي تغييرات تقترحها:\n" +
            output.toString()

        status.text =
            "تمت قراءة $accepted ملف/ملفات. الحجم النصي: $totalChars حرف." +
            if (skipped.isNotEmpty()) {
                "\nتم تجاوز: ${skipped.joinToString()}"
            } else {
                ""
            }

        preview.text = preparedText.take(6000) +
            if (preparedText.length > 6000) {
                "\n\n… (المعاينة مختصرة؛ سيتم نسخ النص كاملاً)"
            } else {
                ""
            }

        copyButton.isEnabled = true
        shareButton.isEnabled = true
    }

    private fun getDisplayName(uri: Uri): String {
        var name = "file"

        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                if (index >= 0) {
                    name = cursor.getString(index) ?: name
                }
            }
        }

        return name
    }

    private fun copyPreparedText() {
        val clipboard =
            getSystemService(CLIPBOARD_SERVICE) as ClipboardManager

        clipboard.setPrimaryClip(
            ClipData.newPlainText("Duck.ai files", preparedText)
        )

        Toast.makeText(
            this,
            "تم نسخ المحتوى. افتح Duck.ai والصقه في المحادثة.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun sharePreparedText() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, preparedText)
        }

        startActivity(
            Intent.createChooser(intent, "مشاركة محتوى الملفات")
        )
    }

    private fun openDuckAi() {
        val launch = packageManager.getLaunchIntentForPackage(
            "com.duckduckgo.mobile.android"
        )

        if (launch != null) {
            startActivity(launch)
        } else {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://duck.ai")
                )
            )
        }
    }
}

