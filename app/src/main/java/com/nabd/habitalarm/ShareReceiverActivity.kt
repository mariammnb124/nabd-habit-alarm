package com.nabd.habitalarm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * شاشة بتستقبل نص مشترك من تطبيق تاني (زي رفيق لما تبعت الخطوات)،
 * تقرأ الخطوات المرقّمة، تعرضها للمراجعة والتعديل، وتحفظها مهام في التطبيق.
 */
class ShareReceiverActivity : ComponentActivity() {

    private var sharedText by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedText = readSharedText(intent)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    ShareImportScreen(sharedText = sharedText, onClose = { finish() })
                }
            }
        }
    }

    // التطبيق مفتوح بالفعل ووصلته مشاركة تانية
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedText = readSharedText(intent)
    }

    /** النص ممكن ييجي في EXTRA_TEXT أو EXTRA_SUBJECT حسب التطبيق اللي بيشارك. */
    private fun readSharedText(intent: Intent?): String {
        if (intent == null) return ""
        val fromText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)
        val fromSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        return (fromText ?: fromSubject ?: "").trim()
    }
}

/** بيحوّل النص المشترك لقائمة خطوات، بيتجاهل علامات الإنجاز وسطر عنوان المهمة. */
object SharedTextParser {

    data class Parsed(val title: String?, val steps: List<String>)

    private val numberedLine =
        Regex("^\\s*([0-9\u0660-\u0669]+)\\s*[\\.\\)\\:\\-\u2013\u2014]\\s*(.+)$")
    private val doneMarks = Regex("[\u2713\u2714\u2705\u2611\u2610]")
    private val bulletPrefix = Regex("^\\s*[\u2022\\-\\*]\\s+")

    fun cleanLine(raw: String): String {
        return raw
            .replace(doneMarks, "")
            .replace(bulletPrefix, "")
            .trim()
            .trim('-', '\u2013', '\u2014', ' ')
            .trim()
    }

    fun parse(raw: String): Parsed {
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return Parsed(null, emptyList())

        val numbered = mutableListOf<String>()
        var title: String? = null
        var sawNumberedLine = false

        for (line in lines) {
            val match = numberedLine.find(line)
            if (match != null) {
                sawNumberedLine = true
                val step = cleanLine(match.groupValues[2])
                if (step.isNotEmpty()) numbered.add(step)
            } else if (!sawNumberedLine && title == null) {
                val maybeTitle = cleanLine(line)
                if (maybeTitle.isNotEmpty()) title = maybeTitle
            }
        }

        if (numbered.isNotEmpty()) return Parsed(title, numbered)

        // مفيش ترقيم: أول سطر عنوان المهمة والباقي خطوات، ولو سطر واحد يبقى هو الخطوة نفسها
        val cleaned = lines.map { cleanLine(it) }.filter { it.isNotEmpty() }
        return when {
            cleaned.isEmpty() -> Parsed(null, emptyList())
            cleaned.size == 1 -> Parsed(null, cleaned)
            else -> Parsed(cleaned.first(), cleaned.drop(1))
        }
    }
}

/** بيحفظ الخطوات كمهام متابعة (بدون منبه) ويرجّع عدد اللي اتحفظ. */
object SharedStepsSaver {

    fun save(context: Context, steps: List<String>): Int {
        val existing = HabitStorage.loadHabits(context)
        val existingTitles = existing.map { it.title.trim() }.toSet()
        var nextId = (existing.maxOfOrNull { it.id } ?: 0) + 1
        val fresh = steps
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { !existingTitles.contains(it) }
            .distinct()
            .map { step ->
                HabitAlarm(
                    id = nextId++,
                    title = step,
                    hasAlarm = false,
                    isEnabled = false
                )
            }
        if (fresh.isNotEmpty()) {
            HabitStorage.saveHabits(context, existing + fresh)
        }
        return fresh.size
    }
}

@Composable
fun ShareImportScreen(sharedText: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val parsed = remember(sharedText) { SharedTextParser.parse(sharedText) }
    val sourceTitle = remember(sharedText) { parsed.title }
    val steps = remember(sharedText) {
        mutableStateListOf<String>().apply { addAll(parsed.steps) }
    }
    var blankNotice by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "خطوات جاهزة للحفظ",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = DeepSlate
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = DeepSlate)
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            "راجعي الخطوات، عدّلي أي واحدة، وبعدها احفظيها مهام في التطبيق.",
            fontSize = 13.sp,
            color = DeepSlate.copy(alpha = 0.75f),
            lineHeight = 19.sp
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (sourceTitle != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SageGreen.copy(alpha = 0.22f))
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("المهمة", fontSize = 11.sp, color = DeepSlate.copy(alpha = 0.7f))
                    Text(
                        sourceTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeepSlate
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (steps.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "النص المشترك مفيهوش خطوات مفهومة.\nتقدري تضيفيها بإيدك من هنا.",
                    textAlign = TextAlign.Center,
                    color = DeepSlate.copy(alpha = 0.6f),
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { steps.add("") },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkSage)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إضافة خطوة")
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                steps.forEachIndexed { index, step ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = CardWhite)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}.",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkSage,
                                modifier = Modifier.width(24.dp)
                            )
                            OutlinedTextField(
                                value = step,
                                onValueChange = { steps[index] = it },
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                singleLine = false
                            )
                            IconButton(onClick = { steps.removeAt(index) }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "حذف الخطوة",
                                    tint = SoftRed
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { steps.add("") },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkSage),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إضافة خطوة")
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (blankNotice) {
                    Text(
                        "اكتبي نص الخطوة الأول أو امسحيها.",
                        fontSize = 12.sp,
                        color = SoftRed
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = {
                val ready = steps.map { it.trim() }.filter { it.isNotEmpty() }
                if (ready.isEmpty()) {
                    blankNotice = true
                    return@Button
                }
                val saved = SharedStepsSaver.save(context, ready)
                if (saved > 0) {
                    Toast.makeText(
                        context,
                        "اتحفظت $saved خطوة في التطبيق ✅",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "الخطوات دي موجودة عندك بالفعل.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                onClose()
            },
            colors = ButtonDefaults.buttonColors(containerColor = DarkSage),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("حفظ في التطبيق", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            "بتتحفظ كمهام متابعة من غير منبه، وتلاقيها في تاب «اليوم».",
            fontSize = 11.sp,
            color = DeepSlate.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
