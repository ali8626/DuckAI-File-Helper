
package com.example.duckaitexthelper

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

class MainActivity : Activity() {

    companion object {
        private const val PICK_FILES_REQUEST = 4102
        private const val MAX_FILE_BYTES = 2L * 1024 * 1024
        private const val MAX_TOTAL_CHARS = 200_000
    }

    private var preparedText = ""

    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var copyButton: Button
    private lateinit var shareButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }

        root.addView(TextView(this).apply {
            text = "DuckAI File Helper"
            textSize = 24f
        })

        root.addView(TextView(this).apply {
            text = "اختر ملفات نصية أو برمجية بأي امتداد. سيحاول التطبيق قراءة محتواها النصي وتجهيزه للنسخ أو المشاركة إلى Duck.ai."
            textSize = 15f
            setPadding(0, 12, 0, 16)
        })

        root.addView(Button(this).apply {
            text = "اختيار الملفات"
            setOnClickListener { chooseFiles() }
        }, matchWidth())

        status = TextView(this).apply {
            text = "لم يتم اختيار ملفات بعد."
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        root.addView(status)

        preview = TextView(this).apply {
            text = "ستظهر معاينة المحتوى هنا."
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(12, 12, 12, 12)
        }

        root.addView(ScrollView(this).apply {
            addView(preview)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        copyButton = Button(this).apply {
            text = "نسخ المحتوى"
            isEnabled = false
            setOnClickListener { copyPreparedText() }
        }
        root.addView(copyButton, matchWidth())

        shareButton = Button(this).apply {
            text = "مشاركة النص"
            isEnabled = false
            setOnClickListener { sharePreparedText() }
        }
        root.addView(shareButton, matchWidth())

        root.addView(Button(this).apply {
            text = "فتح Duck.ai"
            setOnClickListener { openDuckAi() }
        }, matchWidth())

        setContentView(root)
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
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, PICK_FILES_REQUEST)
    }

    @Deprecated("Deprecated Android callback retained for compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != PICK_FILES_REQUEST ||
            resultCode != RESULT_OK ||
            data == null
        ) {
            return
        }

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
            toast("لم يتم اختيار ملفات.")
            return
        }

        processFiles(uris)
    }

    private fun processFiles(uris: List<Uri>) {
        val combined = StringBuilder()
        val skipped = mutableListOf<String>()
        var accepted = 0
        var totalChars = 0

        for (uri in uris) {
            val name = getDisplayName(uri)

            try {
                val bytes = readLimited(uri, MAX_FILE_BYTES)
                val content = decodeUtf8(bytes)

                if (content.indexOf('\u0000') >= 0) {
                    skipped.add("$name: يبدو أنه ملف ثنائي وليس نصياً")
                    continue
                }

                if (content.length + totalChars > MAX_TOTAL_CHARS) {
                    skipped.add("$name: تجاوز الحد الإجمالي للنص")
                    continue
                }

                val extension = name.substringAfterLast('.', "")
                    .lowercase()

                val fence = if (
                    extension.matches(Regex("[a-z0-9_+-]{1,12}"))
                ) {
                    extension
                } else {
                    "text"
                }

                combined.append("\n\n### اسم الملف: ")
                    .append(name)
                    .append("\n```")
                    .append(fence)
                    .append('\n')
                    .append(content)
                    .append("\n```\n")

                totalChars += content.length
                accepted++

            } catch (e: TooLargeException) {
                skipped.add("$name: أكبر من 2 MB")
            } catch (e: Exception) {
                skipped.add("$name: تعذرت قراءته كنص UTF-8")
            }
        }

        if (accepted == 0) {
            preparedText = ""
            status.text =
                "لم تتم قراءة أي ملف نصي.\n" +
                skipped.joinToString("\n")

            preview.text = "لا يوجد محتوى جاهز."
            copyButton.isEnabled = false
            shareButton.isEnabled = false
            return
        }

        preparedText = """
            الرجاء قراءة الملفات التالية والتعامل معها كمشروع واحد عند الحاجة.
            حافظ على أسماء الملفات، ولا تفترض محتوى غير موجود. عند اقتراح تعديل، اذكر اسم الملف والتغييرات المطلوبة.

            $combined
        """.trimIndent()

        // تم تصحيح قوس الإغلاق المفقود هنا
        status.text =
            "تمت قراءة $accepted ملف/ملفات، بإجمالي $totalChars حرف." +
            if (skipped.isNotEmpty()) {
                "\nتم تجاوز:\n${skipped.joinToString("\n")}"
            } else {
                ""
            }

        preview.text = preparedText.take(8000) +
            if (preparedText.length > 8000) {
                "\n\n… المعاينة مختصرة؛ النسخ يشمل النص كاملاً."
            } else {
                ""
            }

        copyButton.isEnabled = true
        shareButton.isEnabled = true
    }

    private fun readLimited(uri: Uri, limit: Long): ByteArray {
        val input = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open file")

        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L

            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break

                total += count
                if (total > limit) throw TooLargeException()

                output.write(buffer, 0, count)
            }

            return output.toByteArray()
        }
    }

    private fun decodeUtf8(bytes: ByteArray): String {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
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
            ClipData.newPlainText(
                "Duck.ai project files",
                preparedText
            )
        )

        toast(
            "تم نسخ المحتوى. افتح Duck.ai واضغط مطولاً داخل مربع الكتابة للصق."
        )
    }

    private fun sharePreparedText() {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, preparedText)
        }

        startActivity(
            Intent.createChooser(
                sendIntent,
                "مشاركة محتوى الملفات"
            )
        )
    }

    private fun openDuckAi() {
        val launchIntent =
            packageManager.getLaunchIntentForPackage(
                "com.duckduckgo.mobile.android"
            )

        if (launchIntent != null) {
            startActivity(launchIntent)
        } else {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://duck.ai")
                )
            )
        }
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    private class TooLargeException : Exception()
}
