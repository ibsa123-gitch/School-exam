package com.example.domain

/**
 * Parses and validates CSV student import files for Arabsa Primary & Middle School.
 * Required columns (header order flexible when headers match, otherwise fixed 1..6):
 * 1. Student ID
 * 2. OMR Roll Number
 * 3. Full Name
 * 4. Grade
 * 5. Section
 * 6. Gender
 */
object CsvStudentImporter {
    val SAMPLE_CSV = """
Student ID,OMR Roll Number,Full Name,Grade,Section,Gender
ARB-2026-101,80101,Abebe Bikila Tadesse,Grade 8,A,Male
ARB-2026-102,80102,Selamawit Girma Alemu,Grade 8,A,Female
ARB-2026-103,80103,Bonsa Chala Negassa,Grade 8,B,Male
ARB-2026-104,80104,Hanna Tesfaye Bekele,Grade 7,A,Female
ARB-2026-105,80105,Dawit Solomon Kebede,Grade 7,B,Male
ARB-2026-106,80106,Meron Desta Wolde,Grade 6,A,Female
""".trimIndent()

    fun parseAndValidate(
        csvContent: String,
        existingStudentIds: Set<String>,
        existingRollNumbers: Set<String>,
    ): CsvImportPreview {
        val rawLines = csvContent
            .replace("\uFEFF", "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (rawLines.isEmpty()) {
            return CsvImportPreview(emptyList(), emptyList(), emptyList(), 0)
        }

        val firstCols = splitCsvLine(rawLines.first()).map { it.trim().lowercase() }
        val hasHeader = firstCols.any {
            it.contains("student") || it.contains("roll") || it.contains("name") || it.contains("grade")
        }

        val idIdx = findIndex(firstCols, hasHeader, 0, "student id", "student_id", "studentid", "id")
        val rollIdx = findIndex(firstCols, hasHeader, 1, "omr roll number", "omr_roll", "roll number", "roll", "omr")
        val nameIdx = findIndex(firstCols, hasHeader, 2, "full name", "fullname", "name", "student name")
        val gradeIdx = findIndex(firstCols, hasHeader, 3, "grade", "class")
        val sectionIdx = findIndex(firstCols, hasHeader, 4, "section", "sec")
        val genderIdx = findIndex(firstCols, hasHeader, 5, "gender", "sex")

        val dataLines = if (hasHeader) rawLines.drop(1) else rawLines
        val seenIds = existingStudentIds.map { it.uppercase() }.toMutableSet()
        val seenRolls = existingRollNumbers.map { it.uppercase() }.toMutableSet()

        val valid = mutableListOf<StudentCsvCandidate>()
        val duplicates = mutableListOf<CsvRowIssue>()
        val invalid = mutableListOf<CsvRowIssue>()

        dataLines.forEachIndexed { idx, line ->
            val rowNumber = if (hasHeader) idx + 2 else idx + 1
            val cols = splitCsvLine(line)

            if (cols.size < 6) {
                invalid.add(
                    CsvRowIssue(
                        rowNumber = rowNumber,
                        rawSummary = line.take(60),
                        reason = "Expected 6 columns (Student ID, OMR Roll Number, Full Name, Grade, Section, Gender), found ${cols.size}.",
                        isDuplicate = false,
                    )
                )
                return@forEachIndexed
            }

            val studentId = cols.getOrNull(idIdx).orEmpty().trim()
            val rollNumber = cols.getOrNull(rollIdx).orEmpty().trim()
            val fullName = cols.getOrNull(nameIdx).orEmpty().trim()
            val rawGrade = cols.getOrNull(gradeIdx).orEmpty().trim()
            val rawSection = cols.getOrNull(sectionIdx).orEmpty().trim()
            val rawGender = cols.getOrNull(genderIdx).orEmpty().trim()

            val summary = "$studentId • $fullName"

            val errors = mutableListOf<String>()
            if (studentId.isBlank()) errors.add("Missing Student ID")
            if (rollNumber.isBlank()) errors.add("Missing OMR Roll Number")
            if (fullName.isBlank()) errors.add("Missing Full Name")

            val normalizedGrade = normalizeGrade(rawGrade)
            if (normalizedGrade == null) errors.add("Invalid Grade '$rawGrade' (use Grade 1–8)")

            val normalizedSection = rawSection.uppercase().removePrefix("SECTION ").trim()
            if (normalizedSection.isBlank() || normalizedSection.length > 2) {
                errors.add("Invalid Section '$rawSection'")
            }

            val normalizedGender = when (rawGender.lowercase()) {
                "m", "male", "boy" -> "Male"
                "f", "female", "girl" -> "Female"
                else -> null
            }
            if (normalizedGender == null) errors.add("Invalid Gender '$rawGender' (use Male/Female)")

            if (errors.isNotEmpty()) {
                invalid.add(
                    CsvRowIssue(
                        rowNumber = rowNumber,
                        rawSummary = summary.ifBlank { line.take(50) },
                        reason = errors.joinToString("; "),
                        isDuplicate = false,
                    )
                )
                return@forEachIndexed
            }

            val upperId = studentId.uppercase()
            val upperRoll = rollNumber.uppercase()
            when {
                upperId in seenIds -> duplicates.add(
                    CsvRowIssue(
                        rowNumber = rowNumber,
                        rawSummary = summary,
                        reason = "Duplicate Student ID '$studentId' already exists or repeated in file.",
                        isDuplicate = true,
                    )
                )
                upperRoll in seenRolls -> duplicates.add(
                    CsvRowIssue(
                        rowNumber = rowNumber,
                        rawSummary = summary,
                        reason = "Duplicate OMR Roll Number '$rollNumber' already exists or repeated in file.",
                        isDuplicate = true,
                    )
                )
                else -> {
                    seenIds.add(upperId)
                    seenRolls.add(upperRoll)
                    valid.add(
                        StudentCsvCandidate(
                            rowNumber = rowNumber,
                            studentId = studentId,
                            omrRollNumber = rollNumber,
                            fullName = fullName,
                            grade = normalizedGrade!!,
                            section = normalizedSection,
                            gender = normalizedGender!!,
                        )
                    )
                }
            }
        }

        return CsvImportPreview(
            validRows = valid,
            duplicateRows = duplicates,
            invalidRows = invalid,
            totalParsed = dataLines.size,
        )
    }

    private fun normalizeGrade(raw: String): String? {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return null
        val digit = Regex("\\d+").find(cleaned)?.value?.toIntOrNull()
        return if (digit != null && digit in 1..8) "Grade $digit" else null
    }

    private fun findIndex(headers: List<String>, hasHeader: Boolean, fallback: Int, vararg keys: String): Int {
        if (!hasHeader) return fallback
        val idx = headers.indexOfFirst { h -> keys.any { k -> h == k || h.contains(k) } }
        return if (idx >= 0) idx else fallback
    }

    private fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                (ch == ',' || ch == ';') && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
