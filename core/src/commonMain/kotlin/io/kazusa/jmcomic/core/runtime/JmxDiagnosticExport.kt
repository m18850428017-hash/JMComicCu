package io.kazusa.jmcomic.core.runtime

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult
import io.kazusa.jmcomic.core.session.SessionManager
import io.kazusa.jmcomic.core.platform.child
import io.kazusa.jmcomic.core.platform.ensureDirectory
import io.kazusa.jmcomic.core.platform.writeBytes
import okio.Path

data class JmxDiagnosticExportRequest(
    val issues: List<JmxDiagnosticIssue> = emptyList(),
    val includeMarkdown: Boolean = true,
    val includeHealthText: Boolean = true,
    val includeCookieMeta: Boolean = true,
    val includeTaskSummary: Boolean = true
)

data class JmxDiagnosticExportResult(
    val archivePath: Path,
    val entryNames: List<String>,
    val byteSize: Long
)

class JmxDiagnosticExporter(
    private val core: JmxCore,
    private val clockMillis: () -> Long = { platformCurrentTimeMillis() }
) {
    fun exportToDirectory(
        directory: Path,
        request: JmxDiagnosticExportRequest = JmxDiagnosticExportRequest()
    ): JmxResult<JmxDiagnosticExportResult> {
        return runCatching {
            directory.ensureDirectory()
            val stamp = clockMillis()
            val archive = directory.child("jmx-diagnostics-$stamp.zip")
            val entries = linkedMapOf<String, ByteArray>()

            val report = core.diagnosticReport(issues = request.issues, generatedAtMillis = stamp)
            if (request.includeMarkdown) {
                entries["summary.md"] = JmxDiagnosticMarkdownRenderer()
                    .render(report)
                    .toByteArray(Charsets.UTF_8)
            }
            if (request.includeHealthText) {
                entries["health.txt"] = renderHealthText(report).toByteArray(Charsets.UTF_8)
            }
            if (request.includeCookieMeta) {
                entries["cookies-meta.txt"] = renderCookieMeta(core.sessionManager)
                    .toByteArray(Charsets.UTF_8)
            }
            if (request.includeTaskSummary) {
                entries["download-tasks.txt"] = renderTaskSummary(core)
                    .toByteArray(Charsets.UTF_8)
            }
            entries["request-metrics.txt"] = renderRequestMetrics(core)
                .toByteArray(Charsets.UTF_8)
            entries["redaction-note.txt"] = (
                "This package is redacted.\n" +
                    "No passwords, AVS values, or raw cookie values are included.\n" +
                    "Cookie section lists names/domains/paths only.\n"
                ).toByteArray(Charsets.UTF_8)

            val bytes = zipEntries(entries)
            archive.writeBytes(bytes)
            JmxDiagnosticExportResult(
                archivePath = archive,
                entryNames = entries.keys.toList(),
                byteSize = bytes.size.toLong()
            )
        }.fold(
            onSuccess = { JmxResult.Success(it) },
            onFailure = {
                JmxResult.Failure(
                    JmxError.Unknown(it.message ?: "诊断导出失败", it)
                )
            }
        )
    }

    fun exportBytes(
        request: JmxDiagnosticExportRequest = JmxDiagnosticExportRequest()
    ): JmxResult<Pair<ByteArray, List<String>>> {
        return runCatching {
            val stamp = clockMillis()
            val report = core.diagnosticReport(issues = request.issues, generatedAtMillis = stamp)
            val entries = linkedMapOf<String, ByteArray>()
            if (request.includeMarkdown) {
                entries["summary.md"] = JmxDiagnosticMarkdownRenderer()
                    .render(report)
                    .toByteArray(Charsets.UTF_8)
            }
            if (request.includeHealthText) {
                entries["health.txt"] = renderHealthText(report).toByteArray(Charsets.UTF_8)
            }
            if (request.includeCookieMeta) {
                entries["cookies-meta.txt"] = renderCookieMeta(core.sessionManager)
                    .toByteArray(Charsets.UTF_8)
            }
            if (request.includeTaskSummary) {
                entries["download-tasks.txt"] = renderTaskSummary(core)
                    .toByteArray(Charsets.UTF_8)
            }
            entries["request-metrics.txt"] = renderRequestMetrics(core)
                .toByteArray(Charsets.UTF_8)
            entries["redaction-note.txt"] = "redacted package\n".toByteArray(Charsets.UTF_8)
            zipEntries(entries) to entries.keys.toList()
        }.fold(
            onSuccess = { JmxResult.Success(it) },
            onFailure = { JmxResult.Failure(JmxError.Unknown(it.message ?: "诊断导出失败", it)) }
        )
    }

    private fun renderRequestMetrics(core: JmxCore): String {
        return buildString {
            appendLine("deduplicatedRequests=${core.apiClient.deduplicatedRequestCount}")
            val summaries = core.requestMetricsRecorder.summarize()
            appendLine("routes=${summaries.size}")
            summaries.forEach { s ->
                appendLine(
                    "route=${sanitizeDiagnosticText(s.route)} count=${s.requestCount} " +
                        "fail=${s.failureCount} avgMs=${s.averageDurationMillis} " +
                        "maxMs=${s.maxDurationMillis} retries=${s.retryCount}"
                )
            }
            appendLine("recentFailures:")
            core.requestMetricsRecorder.snapshot()
                .filter { !it.success }
                .takeLast(20)
                .forEach { r ->
                    appendLine(
                        "  route=${sanitizeDiagnosticText(r.route)} host=${sanitizeDiagnosticText(r.endpointHost)} " +
                            "attempts=${r.attempts} durationMs=${r.durationMillis} error=${r.errorKind ?: "unknown"}"
                    )
                }
        }
    }

    private fun renderHealthText(report: JmxDiagnosticReport): String {
        return buildString {
            appendLine("apiVersion=${sanitizeDiagnosticText(report.health.apiVersion)}")
            appendLine("endpointMode=${report.health.endpointSelection.mode}")
            appendLine("manualEndpoint=${sanitizeNullable(report.health.endpointSelection.manualUrl)}")
            appendLine("sessionEndpoint=${sanitizeNullable(report.health.endpointSelection.sessionUrl)}")
            appendLine("cookieCount=${report.health.cookieCount}")
            appendLine("downloadConcurrency=${report.health.downloadConcurrency}")
            appendLine("endpoints=${report.health.endpoints.size}")
            report.health.endpoints.forEach { ep ->
                appendLine(
                    "endpoint url=${sanitizeDiagnosticText(ep.url)} " +
                        "available=${ep.isAvailable} score=${ep.healthScore} " +
                        "success=${ep.successCount} failure=${ep.failureCount} " +
                        "lastFailure=${sanitizeNullable(ep.lastFailureMessage)}"
                )
            }
            appendLine("issues=${report.issues.size}")
            report.issues.forEach { issue ->
                appendLine(
                    "issue step=${sanitizeDiagnosticText(issue.step)} " +
                        "severity=${issue.severity} msg=${sanitizeDiagnosticText(issue.message)}"
                )
                issue.descriptor?.let { d ->
                    appendLine(
                        "  kind=${d.kind} retryable=${d.retryable} actions=${d.actions.joinToString(",")}"
                    )
                }
            }
        }
    }

    private fun renderCookieMeta(sessionManager: SessionManager): String {
        val cookies = sessionManager.cookies()
        return buildString {
            appendLine("count=${cookies.size}")
            cookies.forEach { cookie ->

                appendLine(
                    "cookie name=${cookie.name} domain=${cookie.domain} path=${cookie.path} " +
                        "hostOnly=${cookie.hostOnly} httpOnly=${cookie.httpOnly} " +
                        "valueLength=${cookie.value.length}"
                )
            }
        }
    }

    private fun renderTaskSummary(core: JmxCore): String {
        val tasks = core.chapterDownloadTasks.list()
        return buildString {
            appendLine("taskCount=${tasks.size}")
            tasks.forEach { task ->
                appendLine(
                    "task id=${task.id} state=${task.state} " +
                        "album=${task.spec.albumId} chapter=${task.spec.chapterId} " +
                        "progress=${task.progress?.completed ?: 0}/${task.progress?.total ?: 0} " +
                        "completedFiles=${task.completedImageFileNames.size} " +
                        "error=${sanitizeNullable(task.error?.message)}"
                )
            }
        }
    }

    private fun zipEntries(entries: Map<String, ByteArray>): ByteArray {
        // Store-only ZIP archive (no compression): sufficient for small diagnostic text files.
        val out = ByteArrayBuilder()
        val central = mutableListOf<ByteArray>()
        val now = clockMillis()
        val dosTime = dosTime(now)
        val dosDate = dosDate(now)
        for ((name, data) in entries) {
            val nameBytes = name.encodeToByteArray()
            val crc = crc32(data)
            val offset = out.size
            out.u32(0x04034b50)
            out.u16(20)
            out.u16(0x0800)
            out.u16(0)
            out.u16(dosTime)
            out.u16(dosDate)
            out.u32(crc)
            out.u32(data.size.toLong())
            out.u32(data.size.toLong())
            out.u16(nameBytes.size)
            out.u16(0)
            out.bytes(nameBytes)
            out.bytes(data)
            val entry = ByteArrayBuilder()
            entry.u32(0x02014b50)
            entry.u16(20)
            entry.u16(20)
            entry.u16(0x0800)
            entry.u16(0)
            entry.u16(dosTime)
            entry.u16(dosDate)
            entry.u32(crc)
            entry.u32(data.size.toLong())
            entry.u32(data.size.toLong())
            entry.u16(nameBytes.size)
            entry.u16(0)
            entry.u16(0)
            entry.u16(0)
            entry.u16(0)
            entry.u32(0)
            entry.u32(offset.toLong())
            entry.bytes(nameBytes)
            central += entry.toByteArray()
        }
        val centralStart = out.size
        central.forEach { out.bytes(it) }
        val centralSize = out.size - centralStart
        out.u32(0x06054b50)
        out.u16(0)
        out.u16(0)
        out.u16(entries.size)
        out.u16(entries.size)
        out.u32(centralSize.toLong())
        out.u32(centralStart.toLong())
        out.u16(0)
        return out.toByteArray()
    }

    private fun dosTime(millis: Long): Int {
        val secondsOfDay = ((millis / 1000L) % 86400L).toInt()
        val hour = secondsOfDay / 3600
        val minute = (secondsOfDay % 3600) / 60
        val second = secondsOfDay % 60
        return (hour shl 11) or (minute shl 5) or (second / 2)
    }

    private fun dosDate(millis: Long): Int {
        val days = (millis / 86_400_000L).toInt()
        // Converge to an arbitrary recent date; timestamp inside the archive is informational only.
        val year = 2026
        val month = 1
        val day = 1
        return ((year - 1980) shl 9) or (month shl 5) or day
    }

    private fun crc32(data: ByteArray): Long {
        var crc = 0xFFFFFFFFL
        for (b in data) {
            crc = crc xor (b.toLong() and 0xFF)
            repeat(8) {
                crc = if (crc and 1L != 0L) (crc ushr 1) xor 0xEDB88320L else crc ushr 1
            }
        }
        return crc xor 0xFFFFFFFFL
    }

    private fun sanitizeNullable(value: String?): String {
        return value?.let(::sanitizeDiagnosticText) ?: "-"
    }
}

fun JmxCore.exportDiagnostics(
    directory: Path,
    issues: List<JmxDiagnosticIssue> = emptyList()
): JmxResult<JmxDiagnosticExportResult> {
    return JmxDiagnosticExporter(this).exportToDirectory(
        directory = directory,
        request = JmxDiagnosticExportRequest(issues = issues)
    )
}

private class ByteArrayBuilder {
    private var buffer = ByteArray(1024)
    var size: Int = 0
        private set

    private fun ensure(extra: Int) {
        if (size + extra <= buffer.size) return
        var next = buffer.size * 2
        while (next < size + extra) next *= 2
        buffer = buffer.copyOf(next)
    }

    fun bytes(value: ByteArray) {
        ensure(value.size)
        value.copyInto(buffer, size)
        size += value.size
    }

    fun u16(value: Int) {
        ensure(2)
        buffer[size++] = (value and 0xFF).toByte()
        buffer[size++] = ((value ushr 8) and 0xFF).toByte()
    }

    fun u32(value: Long) {
        ensure(4)
        buffer[size++] = (value and 0xFF).toByte()
        buffer[size++] = ((value ushr 8) and 0xFF).toByte()
        buffer[size++] = ((value ushr 16) and 0xFF).toByte()
        buffer[size++] = ((value ushr 24) and 0xFF).toByte()
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)
}
