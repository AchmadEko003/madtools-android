package id.madko.madtools.engine.xlsx

import id.madko.madtools.engine.docx.DocxAlign
import id.madko.madtools.engine.docx.DocxVAlign
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class XlsLegacyParser {

    fun parseOle2Xls(file: File): XlsxWorkbook {
        val bytes = file.readBytes()
        val entries = readOle2Directory(bytes)

        val names = entries.map { it.name.lowercase(Locale.ROOT) }.toSet()
        if ("encryptedpackage" in names || "encryptioninfo" in names) {
            throw IllegalArgumentException(
                "File Excel ini diproteksi password/enkripsi. Hapus password di Excel terlebih dahulu sebelum konversi."
            )
        }

        val wbEntry = entries.firstOrNull {
            it.type == 2 && (it.name.equals("Workbook", ignoreCase = true) || it.name.equals("Book", ignoreCase = true))
        } ?: throw IllegalArgumentException(
            "File Excel lama (.xls/OLE2) ini tidak memiliki stream Workbook yang valid."
        )

        val streamBytes = readOle2Stream(bytes, wbEntry)
        return parseBiff8Workbook(streamBytes)
    }

    fun isEncryptedOle2(file: File): Boolean {
        return runCatching {
            val bytes = file.readBytes()
            val entries = readOle2Directory(bytes)
            val names = entries.map { it.name.lowercase(Locale.ROOT) }.toSet()
            "encryptedpackage" in names || "encryptioninfo" in names
        }.getOrDefault(false)
    }

    fun parseMarkupSpreadsheet(file: File): XlsxWorkbook {
        val text = file.readText(Charsets.UTF_8).trimStart('\uFEFF').trim()
        val lower = text.lowercase(Locale.ROOT)
        return if (lower.contains("<workbook") || lower.contains("<ss:workbook") || lower.contains("<worksheet")) {
            parseSpreadsheetMl(text)
        } else if (lower.contains("<table") || lower.contains("<tr")) {
            parseHtmlTable(text)
        } else {
            throw IllegalArgumentException(
                "Format file Excel tidak didukung atau rusak. Simpan ulang sebagai .xlsx."
            )
        }
    }

    private fun parseHtmlTable(html: String): XlsxWorkbook {
        val doc = Jsoup.parse(html)
        val tables = doc.select("table")
        if (tables.isEmpty()) {
            throw IllegalArgumentException("Tidak ditemukan tabel pada file HTML/Excel ini.")
        }

        val sheets = tables.mapIndexedNotNull { tIdx, table ->
            val cells = LinkedHashMap<Pair<Int, Int>, XlsxCell>()
            val merges = mutableListOf<XlsxMergeRange>()
            val occupied = HashSet<Pair<Int, Int>>()
            var maxRow = -1
            var maxCol = -1

            val rows = table.select("tr")
            rows.forEachIndexed { rIdx, tr ->
                var cIdx = 0
                for (cellEl in tr.children()) {
                    if (cellEl.tagName() != "td" && cellEl.tagName() != "th") continue
                    while ((rIdx to cIdx) in occupied) cIdx++
                    val colSpan = cellEl.attr("colspan").toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val rowSpan = cellEl.attr("rowspan").toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val isHeader = cellEl.tagName() == "th"
                    val rawText = cellEl.text().trim()
                    val num = if (!isHeader) rawText.replace(",", "").toDoubleOrNull() else null
                    val style = if (isHeader) {
                        XlsxCellStyle(
                            font = XlsxFont(bold = true, sizePt = 10f, colorHex = "0F172A"),
                            fillHex = "E3F3FE",
                            borders = thinBorderBox(),
                            hAlign = DocxAlign.CENTER,
                            vAlign = DocxVAlign.CENTER,
                            wrapText = true
                        )
                    } else {
                        XlsxCellStyle(
                            font = XlsxFont(sizePt = 10f),
                            borders = thinBorderBox(),
                            hAlign = if (num != null) DocxAlign.RIGHT else DocxAlign.LEFT,
                            vAlign = DocxVAlign.CENTER,
                            wrapText = true
                        )
                    }

                    cells[rIdx to cIdx] = XlsxCell(rIdx, cIdx, rawText, isNumeric = num != null, style = style)
                    for (mr in rIdx until (rIdx + rowSpan)) {
                        for (mc in cIdx until (cIdx + colSpan)) {
                            occupied.add(mr to mc)
                            if (mr > maxRow) maxRow = mr
                            if (mc > maxCol) maxCol = mc
                        }
                    }
                    if (rowSpan > 1 || colSpan > 1) {
                        merges.add(XlsxMergeRange(rIdx, cIdx, rIdx + rowSpan - 1, cIdx + colSpan - 1))
                    }
                    cIdx += colSpan
                }
            }
            if (maxRow < 0 || maxCol < 0) return@mapIndexedNotNull null
            val colCount = maxCol + 1
            val rowCount = maxRow + 1
            val name = if (tables.size == 1) "Sheet1" else "Table ${tIdx + 1}"
            XlsxSheet(
                name = name,
                cells = cells,
                rowCount = rowCount,
                colCount = colCount,
                colWidthsPt = autoFitColWidths(cells, rowCount, colCount),
                merges = merges,
                isLandscape = colCount > 7
            )
        }

        return XlsxWorkbook(sheets)
    }

    private fun parseSpreadsheetMl(xml: String): XlsxWorkbook {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val wsElements = doc.select("Worksheet, ss|Worksheet")
        if (wsElements.isEmpty()) {
            throw IllegalArgumentException("Tidak ditemukan Worksheet pada file XML Excel ini.")
        }

        val sheets = wsElements.mapIndexedNotNull { sIdx, ws ->
            val name = ws.attr("ss:Name").ifBlank { ws.attr("Name") }.ifBlank { "Sheet${sIdx + 1}" }
            val cells = LinkedHashMap<Pair<Int, Int>, XlsxCell>()
            val merges = mutableListOf<XlsxMergeRange>()
            var maxRow = -1
            var maxCol = -1
            var rowIdx = 0

            val table = ws.selectFirst("Table, ss|Table") ?: return@mapIndexedNotNull null
            for (rowEl in table.children()) {
                val tag = rowEl.tagName().substringAfter(':')
                if (tag != "Row") continue
                rowEl.attr("ss:Index").toIntOrNull()?.let { rowIdx = (it - 1).coerceAtLeast(0) }
                var colIdx = 0
                for (cEl in rowEl.children()) {
                    if (cEl.tagName().substringAfter(':') != "Cell") continue
                    cEl.attr("ss:Index").toIntOrNull()?.let { colIdx = (it - 1).coerceAtLeast(0) }
                    val mergeAcross = cEl.attr("ss:MergeAcross").toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val mergeDown = cEl.attr("ss:MergeDown").toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val dataEl = cEl.children().firstOrNull { it.tagName().substringAfter(':') == "Data" }
                    val type = dataEl?.attr("ss:Type").orEmpty()
                    val text = dataEl?.wholeText().orEmpty()
                    val isNum = type.equals("Number", true)

                    if (text.isNotEmpty() || mergeAcross > 0 || mergeDown > 0) {
                        val isHeader = rowIdx == 0
                        val style = XlsxCellStyle(
                            font = XlsxFont(bold = isHeader, sizePt = 10f),
                            fillHex = if (isHeader) "E3F3FE" else null,
                            borders = thinBorderBox(),
                            hAlign = if (isNum) DocxAlign.RIGHT else DocxAlign.LEFT,
                            vAlign = DocxVAlign.CENTER,
                            wrapText = true
                        )
                        cells[rowIdx to colIdx] = XlsxCell(rowIdx, colIdx, text, isNum, style)
                        if (rowIdx + mergeDown > maxRow) maxRow = rowIdx + mergeDown
                        if (colIdx + mergeAcross > maxCol) maxCol = colIdx + mergeAcross
                        if (mergeAcross > 0 || mergeDown > 0) {
                            merges.add(XlsxMergeRange(rowIdx, colIdx, rowIdx + mergeDown, colIdx + mergeAcross))
                        }
                    }
                    colIdx += 1 + mergeAcross
                }
                rowIdx++
            }
            if (maxRow < 0 || maxCol < 0) return@mapIndexedNotNull null
            val rc = maxRow + 1
            val cc = maxCol + 1
            XlsxSheet(
                name = name,
                cells = cells,
                rowCount = rc,
                colCount = cc,
                colWidthsPt = autoFitColWidths(cells, rc, cc),
                merges = merges,
                isLandscape = cc > 7
            )
        }
        return XlsxWorkbook(sheets)
    }

    // --- OLE2 Compound File Reader ---

    private data class Ole2Entry(
        val name: String,
        val type: Int,
        val startSector: Int,
        val size: Long
    )

    private fun readOle2Directory(bytes: ByteArray): List<Ole2Entry> {
        if (bytes.size < 512) {
            throw IllegalArgumentException("Header OLE2 tidak valid atau file terpotong.")
        }
        val hdr = ByteBuffer.wrap(bytes, 0, 512).order(ByteOrder.LITTLE_ENDIAN)
        val sectorShift = hdr.getShort(0x1E).toInt() and 0xFFFF
        val sectorSize = 1 shl sectorShift
        val fatSectorCount = hdr.getInt(0x2C)
        val firstDirSector = hdr.getInt(0x30)
        val firstDifatSector = hdr.getInt(0x44)
        val difatSectorCount = hdr.getInt(0x48)

        val fat = readFat(bytes, hdr, sectorSize, fatSectorCount, firstDifatSector, difatSectorCount)
        val dirBytes = readChain(bytes, firstDirSector, sectorSize, fat, maxBytes = 256 * 1024)

        val entries = mutableListOf<Ole2Entry>()
        var off = 0
        while (off + 128 <= dirBytes.size) {
            val eb = ByteBuffer.wrap(dirBytes, off, 128).slice().order(ByteOrder.LITTLE_ENDIAN)
            val nameLen = eb.getShort(0x40).toInt() and 0xFFFF
            val type = eb.get(0x42).toInt() and 0xFF
            if (type != 0 && nameLen in 2..64) {
                val rawName = String(dirBytes, off, nameLen - 2, Charsets.UTF_16LE)
                val startSector = eb.getInt(0x74)
                val size = eb.getInt(0x78).toLong() and 0xFFFFFFFFL
                entries.add(Ole2Entry(rawName, type, startSector, size))
            }
            off += 128
        }
        return entries
    }

    private fun readOle2Stream(bytes: ByteArray, target: Ole2Entry): ByteArray {
        val hdr = ByteBuffer.wrap(bytes, 0, 512).order(ByteOrder.LITTLE_ENDIAN)
        val sectorShift = hdr.getShort(0x1E).toInt() and 0xFFFF
        val miniSectorShift = hdr.getShort(0x20).toInt() and 0xFFFF
        val sectorSize = 1 shl sectorShift
        val miniSectorSize = 1 shl miniSectorShift
        val fatSectorCount = hdr.getInt(0x2C)
        val miniCutoff = hdr.getInt(0x38).toLong() and 0xFFFFFFFFL
        val firstMiniFatSector = hdr.getInt(0x3C)
        val miniFatCount = hdr.getInt(0x40)
        val firstDifatSector = hdr.getInt(0x44)
        val difatSectorCount = hdr.getInt(0x48)
        val firstDirSector = hdr.getInt(0x30)

        val fat = readFat(bytes, hdr, sectorSize, fatSectorCount, firstDifatSector, difatSectorCount)
        if (target.size >= miniCutoff || miniFatCount == 0 || firstMiniFatSector < 0) {
            return readChain(bytes, target.startSector, sectorSize, fat, maxBytes = target.size.toInt())
        }

        // Read from Mini-Stream inside Root Entry
        val dirBytes = readChain(bytes, firstDirSector, sectorSize, fat, maxBytes = 256 * 1024)
        val rootStart = ByteBuffer.wrap(dirBytes, 0, 128).order(ByteOrder.LITTLE_ENDIAN).getInt(0x74)
        val rootSize = ByteBuffer.wrap(dirBytes, 0, 128).order(ByteOrder.LITTLE_ENDIAN).getInt(0x78)
        val miniStream = readChain(bytes, rootStart, sectorSize, fat, maxBytes = rootSize)
        val miniFatBytes = readChain(bytes, firstMiniFatSector, sectorSize, fat, maxBytes = miniFatCount * sectorSize)
        val miniFat = IntArray(miniFatBytes.size / 4)
        ByteBuffer.wrap(miniFatBytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(miniFat)

        val out = ByteArrayOutputStream(target.size.toInt().coerceAtLeast(16))
        var sec = target.startSector
        var remaining = target.size.toInt()
        val visited = HashSet<Int>()
        while (sec >= 0 && remaining > 0 && sec !in visited) {
            visited.add(sec)
            val srcOff = sec * miniSectorSize
            if (srcOff >= miniStream.size) break
            val take = min(remaining, min(miniSectorSize, miniStream.size - srcOff))
            out.write(miniStream, srcOff, take)
            remaining -= take
            sec = if (sec < miniFat.size) miniFat[sec] else -2
        }
        return out.toByteArray()
    }

    private fun readFat(
        bytes: ByteArray,
        hdr: ByteBuffer,
        sectorSize: Int,
        fatSectorCount: Int,
        firstDifatSector: Int,
        difatSectorCount: Int
    ): IntArray {
        val fatSectors = mutableListOf<Int>()
        for (i in 0 until 109) {
            val s = hdr.getInt(0x4C + i * 4)
            if (s >= 0 && fatSectors.size < fatSectorCount) {
                fatSectors.add(s)
            }
        }
        var difatSec = firstDifatSector
        var remainingDifat = difatSectorCount
        while (difatSec >= 0 && remainingDifat > 0 && fatSectors.size < fatSectorCount) {
            val off = (difatSec + 1) * sectorSize
            if (off + sectorSize > bytes.size) break
            val buf = ByteBuffer.wrap(bytes, off, sectorSize).slice().order(ByteOrder.LITTLE_ENDIAN)
            val entriesPerSec = sectorSize / 4 - 1
            for (i in 0 until entriesPerSec) {
                val s = buf.getInt(i * 4)
                if (s >= 0 && fatSectors.size < fatSectorCount) fatSectors.add(s)
            }
            difatSec = buf.getInt(entriesPerSec * 4)
            remainingDifat--
        }

        val intsPerSec = sectorSize / 4
        val fat = IntArray(fatSectors.size * intsPerSec)
        fatSectors.forEachIndexed { idx, s ->
            val off = (s + 1) * sectorSize
            if (off + sectorSize <= bytes.size) {
                ByteBuffer.wrap(bytes, off, sectorSize).slice().order(ByteOrder.LITTLE_ENDIAN)
                    .asIntBuffer()
                    .get(fat, idx * intsPerSec, intsPerSec)
            }
        }
        return fat
    }

    private fun readChain(
        bytes: ByteArray,
        startSector: Int,
        sectorSize: Int,
        fat: IntArray,
        maxBytes: Int
    ): ByteArray {
        val out = ByteArrayOutputStream()
        var sec = startSector
        var remaining = maxBytes
        val visited = HashSet<Int>()
        while (sec >= 0 && remaining > 0 && sec !in visited) {
            visited.add(sec)
            val off = (sec + 1) * sectorSize
            if (off >= bytes.size) break
            val take = min(remaining, min(sectorSize, bytes.size - off))
            out.write(bytes, off, take)
            remaining -= take
            sec = if (sec < fat.size) fat[sec] else -2
        }
        return out.toByteArray()
    }

    // --- Minimal BIFF8 Workbook Parser ---

    private fun parseBiff8Workbook(stream: ByteArray): XlsxWorkbook {
        val boundSheets = mutableListOf<Pair<String, Int>>() // name to stream offset
        var sst = emptyList<String>()

        var pos = 0
        while (pos + 4 <= stream.size) {
            val recId = u16(stream, pos)
            val recLen = u16(stream, pos + 2)
            val dataStart = pos + 4
            if (dataStart + recLen > stream.size) break

            when (recId) {
                0x0085 -> { // BOUNDSHEET
                    if (recLen >= 8) {
                        val offset = i32(stream, dataStart)
                        val nameLen = stream[dataStart + 6].toInt() and 0xFF
                        val flags = stream[dataStart + 7].toInt() and 0xFF
                        val isUtf16 = (flags and 0x01) != 0
                        val byteLen = if (isUtf16) nameLen * 2 else nameLen
                        if (dataStart + 8 + byteLen <= stream.size) {
                            val name = if (isUtf16) {
                                String(stream, dataStart + 8, byteLen, Charsets.UTF_16LE)
                            } else {
                                String(stream, dataStart + 8, byteLen, Charsets.ISO_8859_1)
                            }
                            boundSheets.add(name to offset)
                        }
                    }
                }
                0x00FC -> { // SST + following CONTINUE (0x003C) records
                    val chunks = mutableListOf(stream.copyOfRange(dataStart, dataStart + recLen))
                    var next = dataStart + recLen
                    while (next + 4 <= stream.size && u16(stream, next) == 0x003C) {
                        val cLen = u16(stream, next + 2)
                        val cStart = next + 4
                        if (cStart + cLen > stream.size) break
                        chunks.add(stream.copyOfRange(cStart, cStart + cLen))
                        next = cStart + cLen
                    }
                    sst = parseBiff8Sst(chunks)
                    pos = next
                    continue
                }
            }
            pos = dataStart + recLen
        }

        val sheets = boundSheets.mapNotNull { (name, startOffset) ->
            if (startOffset < 0 || startOffset >= stream.size) return@mapNotNull null
            parseBiff8Sheet(name, stream, startOffset, sst)
        }

        if (sheets.isEmpty()) {
            throw IllegalArgumentException("Tidak ditemukan worksheet valid di dalam file Excel lama (.xls).")
        }
        return XlsxWorkbook(sheets)
    }

    private fun parseBiff8Sst(chunks: List<ByteArray>): List<String> {
        if (chunks.isEmpty() || chunks[0].size < 8) return emptyList()
        val reader = ChunkedBiffReader(chunks)
        reader.readInt() // total strings
        val uniqueCount = reader.readInt().coerceIn(0, 200_000)
        val out = ArrayList<String>(uniqueCount)
        for (i in 0 until uniqueCount) {
            val s = reader.readUnicodeString16() ?: break
            out.add(s)
        }
        return out
    }

    private class ChunkedBiffReader(private val chunks: List<ByteArray>) {
        private var chunkIdx = 0
        private var off = 0

        private fun ensureChunk(): Boolean {
            while (chunkIdx < chunks.size && off >= chunks[chunkIdx].size) {
                chunkIdx++
                off = 0
            }
            return chunkIdx < chunks.size
        }

        fun readByte(): Int? {
            if (!ensureChunk()) return null
            return chunks[chunkIdx][off++].toInt() and 0xFF
        }

        fun readU16(): Int? {
            val lo = readByte() ?: return null
            val hi = readByte() ?: return null
            return lo or (hi shl 8)
        }

        fun readInt(): Int {
            val b0 = readByte() ?: return 0
            val b1 = readByte() ?: return 0
            val b2 = readByte() ?: return 0
            val b3 = readByte() ?: return 0
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        fun skip(count: Int) {
            var left = count
            while (left > 0 && ensureChunk()) {
                val avail = chunks[chunkIdx].size - off
                val step = min(left, avail)
                off += step
                left -= step
            }
        }

        fun readUnicodeString16(): String? {
            val charCount = readU16() ?: return null
            var flags = readByte() ?: return null
            var isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0
            val rtRuns = if (hasRich) (readU16() ?: 0) else 0
            val extLen = if (hasExt) readInt() else 0

            val sb = StringBuilder(charCount)
            var remaining = charCount
            while (remaining > 0) {
                if (!ensureChunk()) break
                if (off == 0 && remaining < charCount) {
                    // CONTINUE boundary carries a 1-byte compression flag
                    flags = readByte() ?: break
                    isUtf16 = (flags and 0x01) != 0
                }
                val avail = chunks[chunkIdx].size - off
                val bpc = if (isUtf16) 2 else 1
                val charsNow = min(remaining, avail / bpc)
                if (charsNow <= 0) break
                if (isUtf16) {
                    sb.append(String(chunks[chunkIdx], off, charsNow * 2, Charsets.UTF_16LE))
                    off += charsNow * 2
                } else {
                    sb.append(String(chunks[chunkIdx], off, charsNow, Charsets.ISO_8859_1))
                    off += charsNow
                }
                remaining -= charsNow
            }
            if (rtRuns > 0) skip(rtRuns * 4)
            if (extLen > 0) skip(extLen)
            return sb.toString()
        }
    }

    private fun parseBiff8Sheet(
        name: String,
        stream: ByteArray,
        startOffset: Int,
        sst: List<String>
    ): XlsxSheet? {
        val cells = LinkedHashMap<Pair<Int, Int>, XlsxCell>()
        val merges = mutableListOf<XlsxMergeRange>()
        val colWidths = HashMap<Int, Float>()
        var maxRow = -1
        var maxCol = -1
        var lastFormulaPos: Pair<Int, Int>? = null
        var started = false
        var pos = startOffset

        fun putCell(r: Int, c: Int, text: String, isNumeric: Boolean) {
            if (r < 0 || c < 0 || text.isEmpty()) return
            val isHeader = r == 0
            val style = XlsxCellStyle(
                font = XlsxFont(bold = isHeader, sizePt = 10f),
                fillHex = if (isHeader) "E3F3FE" else null,
                borders = thinBorderBox(),
                hAlign = if (isNumeric) DocxAlign.RIGHT else DocxAlign.LEFT,
                vAlign = DocxVAlign.CENTER,
                wrapText = true
            )
            cells[r to c] = XlsxCell(r, c, text, isNumeric, style)
            if (r > maxRow) maxRow = r
            if (c > maxCol) maxCol = c
        }

        while (pos + 4 <= stream.size) {
            val recId = u16(stream, pos)
            val recLen = u16(stream, pos + 2)
            val d = pos + 4
            if (d + recLen > stream.size) break

            when (recId) {
                0x0809 -> { // BOF
                    if (started) break
                    started = true
                }
                0x000A -> { // EOF
                    if (started) break
                }
                0x00FD -> if (recLen >= 10) { // LABELSST
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    val sstIdx = i32(stream, d + 6)
                    sst.getOrNull(sstIdx)?.let { putCell(r, c, it, false) }
                }
                0x0204 -> if (recLen >= 8) { // LABEL
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    readBiff8InlineString(stream, d + 6, recLen - 6)?.let { putCell(r, c, it, false) }
                }
                0x00D6 -> if (recLen >= 8) { // RSTRING
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    readBiff8InlineString(stream, d + 6, recLen - 6)?.let { putCell(r, c, it, false) }
                }
                0x0203 -> if (recLen >= 14) { // NUMBER
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    val v = f64(stream, d + 6)
                    putCell(r, c, formatSimpleNumber(v), true)
                }
                0x027E -> if (recLen >= 10) { // RK
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    val rk = i32(stream, d + 6)
                    putCell(r, c, formatSimpleNumber(decodeRk(rk)), true)
                }
                0x00BD -> if (recLen >= 10) { // MULRK
                    val r = u16(stream, d)
                    val firstCol = u16(stream, d + 2)
                    val lastCol = u16(stream, d + recLen - 2)
                    var cOff = d + 4
                    for (c in firstCol..lastCol) {
                        if (cOff + 6 > d + recLen - 2) break
                        val rk = i32(stream, cOff + 2)
                        putCell(r, c, formatSimpleNumber(decodeRk(rk)), true)
                        cOff += 6
                    }
                }
                0x0205 -> if (recLen >= 8) { // BOOLERR
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    val valByte = stream[d + 6].toInt() and 0xFF
                    val isErr = stream[d + 7].toInt() != 0
                    if (!isErr) putCell(r, c, if (valByte != 0) "TRUE" else "FALSE", false)
                }
                0x0006 -> if (recLen >= 20) { // FORMULA cached value
                    val r = u16(stream, d)
                    val c = u16(stream, d + 2)
                    val isSpecial = (stream[d + 12].toInt() and 0xFF) == 0xFF &&
                        (stream[d + 13].toInt() and 0xFF) == 0xFF
                    if (isSpecial) {
                        when (stream[d + 6].toInt() and 0xFF) {
                            0x00 -> lastFormulaPos = r to c // string follows in 0x0207
                            0x01 -> putCell(r, c, if (stream[d + 8].toInt() != 0) "TRUE" else "FALSE", false)
                        }
                    } else {
                        putCell(r, c, formatSimpleNumber(f64(stream, d + 6)), true)
                    }
                }
                0x0207 -> { // STRING (formula result)
                    val target = lastFormulaPos
                    if (target != null && recLen >= 3) {
                        readBiff8InlineString(stream, d, recLen)?.let { putCell(target.first, target.second, it, false) }
                        lastFormulaPos = null
                    }
                }
                0x00E5 -> if (recLen >= 2) { // MERGEDCELLS
                    val count = u16(stream, d)
                    var mOff = d + 2
                    for (i in 0 until count) {
                        if (mOff + 8 > d + recLen) break
                        val r1 = u16(stream, mOff)
                        val r2 = u16(stream, mOff + 2)
                        val c1 = u16(stream, mOff + 4)
                        val c2 = u16(stream, mOff + 6)
                        merges.add(XlsxMergeRange(r1, c1, r2, c2))
                        if (r2 > maxRow) maxRow = r2
                        if (c2 > maxCol) maxCol = c2
                        mOff += 8
                    }
                }
                0x007D -> if (recLen >= 6) { // COLINFO
                    val firstC = u16(stream, d)
                    val lastC = u16(stream, d + 2)
                    val w256 = u16(stream, d + 4)
                    val wPt = ((w256 / 256f) * 5.6f).coerceIn(18f, 360f)
                    for (c in firstC..lastC.coerceAtMost(firstC + 64)) {
                        colWidths[c] = wPt
                    }
                }
            }
            pos = d + recLen
        }

        if (maxRow < 0 || maxCol < 0) return null
        val rowCount = maxRow + 1
        val colCount = maxCol + 1
        val widths = autoFitColWidths(cells, rowCount, colCount).also { arr ->
            colWidths.forEach { (c, w) -> if (c in arr.indices) arr[c] = w }
        }
        return XlsxSheet(
            name = name,
            cells = cells,
            rowCount = rowCount,
            colCount = colCount,
            colWidthsPt = widths,
            merges = merges,
            isLandscape = colCount > 7
        )
    }

    private fun readBiff8InlineString(stream: ByteArray, offset: Int, maxLen: Int): String? {
        if (maxLen < 3 || offset + 3 > stream.size) return null
        val charCount = u16(stream, offset)
        val flags = stream[offset + 2].toInt() and 0xFF
        val isUtf16 = (flags and 0x01) != 0
        val byteLen = if (isUtf16) charCount * 2 else charCount
        if (offset + 3 + byteLen > stream.size) return null
        return if (isUtf16) {
            String(stream, offset + 3, byteLen, Charsets.UTF_16LE)
        } else {
            String(stream, offset + 3, byteLen, Charsets.ISO_8859_1)
        }
    }

    private fun decodeRk(rk: Int): Double {
        val isInt = (rk and 0x02) != 0
        val div100 = (rk and 0x01) != 0
        val raw = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits = (rk and 0xFFFFFFFC.toInt()).toLong() shl 32
            java.lang.Double.longBitsToDouble(bits)
        }
        return if (div100) raw / 100.0 else raw
    }

    private fun formatSimpleNumber(num: Double): String {
        if (!num.isFinite()) return ""
        return if (num % 1.0 == 0.0 && num in -1e12..1e12) {
            num.toLong().toString()
        } else {
            DecimalFormat("0.####", DecimalFormatSymbols(Locale.US)).format(num)
        }
    }

    private fun u16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun i32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun f64(b: ByteArray, off: Int): Double =
        ByteBuffer.wrap(b, off, 8).slice().order(ByteOrder.LITTLE_ENDIAN).double

    private fun autoFitColWidths(
        cells: Map<Pair<Int, Int>, XlsxCell>,
        rowCount: Int,
        colCount: Int
    ): FloatArray = FloatArray(colCount) { col ->
        var maxChars = 6
        for (r in 0 until rowCount) {
            val len = cells[r to col]?.text?.lines()?.maxOfOrNull { it.length } ?: 0
            if (len > maxChars) maxChars = len
        }
        (maxChars.coerceAtMost(38) * 5.6f + 12f).coerceIn(36f, 220f)
    }

    private fun thinBorderBox(): XlsxBorders {
        val side = XlsxBorder("thin", 0.45f, "CBD5E1")
        return XlsxBorders(side, side, side, side)
    }
}
