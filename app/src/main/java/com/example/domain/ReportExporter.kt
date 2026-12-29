package com.example.domain

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.firebase.ExamDoc
import com.example.data.firebase.ExamResultDoc
import java.io.File
import java.io.FileOutputStream

object ReportExporter {

    private fun csvCell(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw[0] in listOf('=', '+', '-', '@')) "'$raw" else raw
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    fun buildConsolidatedCsv(
        exam: ExamDoc?,
        results: List<ExamResultDoc>,
    ): String {
        val sb = StringBuilder()
        sb.appendLine(
            listOf(
                "Exam",
                "Subject",
                "Student ID",
                "OMR Roll Number",
                "Full Name",
                "Grade",
                "Section",
                "Correct",
                "Incorrect",
                "Blank",
                "Multiple",
                "Obtained Marks",
                "Total Marks",
                "Percentage",
                "Performance Band",
                "Verified",
            ).joinToString(",")
        )
        results.sortedByDescending { it.percentage }.forEach { r ->
            sb.appendLine(
                listOf(
                    csvCell(exam?.title ?: r.examId),
                    csvCell(exam?.subject ?: ""),
                    csvCell(r.studentId),
                    csvCell(r.omrRollNumber),
                    csvCell(r.studentName),
                    csvCell(r.grade),
                    csvCell(r.section),
                    r.correctCount.toString(),
                    r.incorrectCount.toString(),
                    r.blankCount.toString(),
                    r.multiCount.toString(),
                    MarkingEngine.formatMark(r.obtainedMarks),
                    MarkingEngine.formatMark(r.totalMarks),
                    "${r.percentage}%",
                    csvCell(r.gradeBand),
                    if (r.verified) "Yes" else "Pending",
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun shareCsvFile(context: Context, fileName: String, csvContent: String): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, fileName.ifBlank { "arabsa_report.csv" })
        file.writeText(csvContent, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Arabsa Exam Report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export CSV / Excel Report"))
    }

    fun shareConsolidatedPdf(
        context: Context,
        title: String,
        subtitle: String,
        results: List<ExamResultDoc>,
    ): Result<Unit> = runCatching {
        val pdf = PdfDocument()
        val pageWidth = 595 // A4 points
        val pageHeight = 842
        val margin = 36f

        val headerPaint = Paint().apply {
            color = Color.rgb(10, 96, 71)
            style = Paint.Style.FILL
        }
        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subPaint = Paint().apply {
            color = Color.rgb(200, 240, 223)
            textSize = 11f
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(24, 34, 30)
            textSize = 9.5f
            isAntiAlias = true
        }
        val boldPaint = Paint().apply {
            color = Color.rgb(10, 96, 71)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val linePaint = Paint().apply {
            color = Color.rgb(205, 218, 212)
            strokeWidth = 0.8f
        }

        val rowsPerPage = 24
        val sorted = results.sortedByDescending { it.percentage }
        val chunks = if (sorted.isEmpty()) listOf(emptyList()) else sorted.chunked(rowsPerPage)

        chunks.forEachIndexed { pageIndex, pageRows ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas

            // Branded Header Banner
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 88f, headerPaint)
            canvas.drawText("ARABSA PRIMARY & MIDDLE SCHOOL", margin, 34f, titlePaint)
            canvas.drawText(title, margin, 54f, subPaint)
            canvas.drawText(subtitle, margin, 72f, subPaint)

            var y = 118f
            // Summary strip on page 1
            if (pageIndex == 0 && sorted.isNotEmpty()) {
                val avg = sorted.map { it.percentage }.average()
                val highest = sorted.maxOf { it.percentage }
                val passCount = sorted.count { it.percentage >= 50.0 }
                val passRate = (passCount * 100.0 / sorted.size)
                canvas.drawText(
                    "Total Scanned: ${sorted.size}   •   Average: ${String.format("%.1f", avg)}%   •   Highest: ${String.format("%.1f", highest)}%   •   Pass Rate: ${String.format("%.1f", passRate)}%",
                    margin,
                    y,
                    boldPaint,
                )
                y += 24f
            }

            // Table Header
            canvas.drawText("ID", margin, y, boldPaint)
            canvas.drawText("Student Name", margin + 82f, y, boldPaint)
            canvas.drawText("Gr/Sec", margin + 265f, y, boldPaint)
            canvas.drawText("Score", margin + 325f, y, boldPaint)
            canvas.drawText("%", margin + 402f, y, boldPaint)
            canvas.drawText("Band", margin + 448f, y, boldPaint)
            y += 8f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 18f

            if (pageRows.isEmpty()) {
                canvas.drawText("No examination results recorded for this filter.", margin, y, bodyPaint)
            } else {
                pageRows.forEach { r ->
                    canvas.drawText(r.studentId.take(12), margin, y, bodyPaint)
                    canvas.drawText(r.studentName.take(28), margin + 82f, y, bodyPaint)
                    canvas.drawText("${r.grade.removePrefix("Grade ")}-${r.section}", margin + 265f, y, bodyPaint)
                    canvas.drawText(
                        "${MarkingEngine.formatMark(r.obtainedMarks)}/${MarkingEngine.formatMark(r.totalMarks)}",
                        margin + 325f,
                        y,
                        bodyPaint,
                    )
                    canvas.drawText("${r.percentage}%", margin + 402f, y, bodyPaint)
                    canvas.drawText(r.gradeBand.take(14), margin + 448f, y, bodyPaint)
                    y += 10f
                    canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                    y += 16f
                }
            }

            // Footer
            canvas.drawText(
                "Generated by Arabsa Exams  •  Page ${pageIndex + 1} of ${chunks.size}",
                margin,
                pageHeight - 24f,
                bodyPaint,
            )
            pdf.finishPage(page)
        }

        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "arabsa_exam_report.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Arabsa Exam PDF Report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export PDF Report"))
    }

    fun sharePrintableOmrSheetPdf(
        context: Context,
        schoolName: String,
        exam: ExamDoc,
    ): Result<Unit> = runCatching {
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val cornerPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val titlePaint = Paint().apply {
            color = Color.rgb(10, 96, 71)
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subPaint = Paint().apply {
            color = Color.rgb(50, 62, 58)
            textSize = 10f
            isAntiAlias = true
        }
        val bubbleStroke = Paint().apply {
            color = Color.rgb(30, 40, 36)
            style = Paint.Style.STROKE
            strokeWidth = 1f
            isAntiAlias = true
        }
        val qTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 8.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            isAntiAlias = true
        }
        val letterPaint = Paint().apply {
            color = Color.rgb(50, 60, 56)
            textSize = 7.5f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val boxStroke = Paint().apply {
            color = Color.rgb(120, 135, 128)
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }

        // OMR Corner Alignment Fiducials
        val fidSize = 14f
        val pad = 22f
        canvas.drawRect(pad, pad, pad + fidSize, pad + fidSize, cornerPaint)
        canvas.drawRect(pageWidth - pad - fidSize, pad, pageWidth - pad, pad + fidSize, cornerPaint)
        canvas.drawRect(pad, pageHeight - pad - fidSize, pad + fidSize, pageHeight - pad, cornerPaint)
        canvas.drawRect(pageWidth - pad - fidSize, pageHeight - pad - fidSize, pageWidth - pad, pageHeight - pad, cornerPaint)

        // Header
        canvas.drawText(schoolName.uppercase(), 48f, 44f, titlePaint)
        canvas.drawText("${exam.title}  •  ${exam.subject}  •  ${exam.grade} (${exam.section})", 48f, 60f, subPaint)

        // Student ID & OMR Roll Number boxes
        canvas.drawRect(48f, 72f, 305f, 110f, boxStroke)
        canvas.drawText("Student Name: ___________________________", 56f, 88f, subPaint)
        canvas.drawText("Student ID:   ___________________________", 56f, 103f, subPaint)

        canvas.drawRect(315f, 72f, 547f, 110f, boxStroke)
        canvas.drawText("OMR Roll No: _____________________", 323f, 88f, subPaint)
        canvas.drawText("Grade / Sec: _____ / _____", 323f, 103f, subPaint)

        canvas.drawText(
            "Shade ONE bubble completely (A, B, C, D). Avoid stray marks. Questions: ${exam.questionCount}",
            48f,
            128f,
            subPaint,
        )

        // 4-Column Bubble Grid (supports up to 100 questions cleanly on 1 A4 page)
        val totalQ = exam.questionCount.toInt().coerceIn(1, 100)
        val colCount = 4
        val perCol = 25
        val startX = 48f
        val colWidth = 126f
        val startY = 152f
        val rowHeight = 25.5f
        val radius = 6.2f
        val options = listOf("A", "B", "C", "D")

        for (q in 1..totalQ) {
            val idx = q - 1
            val col = idx / perCol
            val row = idx % perCol
            if (col >= colCount) break
            val xBase = startX + col * colWidth
            val yCenter = startY + row * rowHeight

            canvas.drawText(String.format("%3d.", q), xBase, yCenter + 3f, qTextPaint)
            options.forEachIndexed { oIdx, letter ->
                val cx = xBase + 34f + oIdx * 20f
                canvas.drawCircle(cx, yCenter, radius, bubbleStroke)
                canvas.drawText(letter, cx, yCenter + 2.5f, letterPaint)
            }
        }

        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "arabsa_omr_sheet_${exam.questionCount}q.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "OMR Answer Sheet - ${exam.title}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Print / Share OMR Answer Sheet"))
    }
}
