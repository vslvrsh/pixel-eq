package dev.pixeleq.app.domain.audioflinger

data class GlobalSessionRef(
    val sessionId: Int,
    val count: Int,
    val pid: Int,
    val uid: Int,
    val packageName: String
)

data class ParsedEffectInstance(
    val effectId: Int,
    val sessionId: Int,
    val enabled: Boolean,
    val suspended: Boolean,
    val name: String,
    val clientPids: Set<Int>,
    val halNonOffloadSkip: Boolean
)

data class ParsedTrack(
    val trackId: Int,
    val active: Boolean,
    val pid: Int,
    val uid: Int,
    val sessionId: Int,
    val usageHex: String,
    val packageName: String?
)

data class ParsedOutputThread(
    val name: String,
    val ioHandle: Int,
    val typeName: String,
    val outputDeviceFlags: Set<String>,
    val streamFlags: Set<String>,
    val tracks: List<ParsedTrack>,
    val effects: List<ParsedEffectInstance>
)

data class AudioFlingerSnapshot(
    val clientsByPid: Map<Int, GlobalSessionRef>,
    val globalSessions: Map<Int, GlobalSessionRef>,
    val outputThreads: List<ParsedOutputThread>
)

private enum class ParseSection {
    NONE, NOTIFICATION_CLIENTS, GLOBAL_SESSIONS, THREAD, THREAD_DEVICE_FLAGS, THREAD_STREAM_FLAGS,
    TRACKS, EFFECT, EFFECT_CLIENTS, EFFECT_HAL_DUMP
}

private class MutableThread(
    val name: String,
    val typeName: String,
    var ioHandle: Int = -1,
    val outputDeviceFlags: MutableSet<String> = linkedSetOf(),
    val streamFlags: MutableSet<String> = linkedSetOf(),
    val tracks: MutableList<ParsedTrack> = mutableListOf(),
    val effects: MutableList<MutableEffect> = mutableListOf()
)

private class MutableEffect(
    val effectId: Int,
    var sessionId: Int = -1,
    var enabled: Boolean = false,
    var suspended: Boolean = false,
    var name: String = "",
    val clientPids: MutableSet<Int> = linkedSetOf(),
    var halNonOffloadSkip: Boolean = false
)

object AudioFlingerDumpParser {
    private val CLIENT_LINE = Regex("""^\s*(\d+)\s+(\d+)\s+(\S+)\s*$""")
    private val GLOBAL_SESSION_LINE = Regex("""^\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\S+)\s*$""")
    private val THREAD_HEADER = Regex("""^[\s\-]*Output thread\s+\S+,\s*name\s+(\S+),\s*tid\s+\d+,\s*type\s+\d+\s*\(([^)]+)\):""")
    private val IO_HANDLE_LINE = Regex("""I/O handle:\s*(\d+)""")
    private val PAREN_FLAGS = Regex("""\(([^)]+)\)""")
    private val TRACK_LINE = Regex(
        """^[\s\-]*(?:([A-Za-z])\s+)?(\d+)\s+(yes|no)\s+(\d+)\s*/\s*(\d+)\s+(\d+)\s+\d+\s+\S+\s+\S+\s+\S+\s+\S+\s+\d+\s+\S+\s+\S+\s+([0-9a-fA-F]+)\s+"""
    )
    private val EFFECT_HEADER = Regex("""Effect ID\s+(\d+)\s*:""")
    private val EFFECT_HAL_HEADER = Regex("""Effect ID\s+(\d+)\s+HAL dump:""")
    private val EFFECT_STATE_LINE = Regex("""^\s*(\d+)\s+\d+\s+[yn]\s+[yn]\s+([yn])\s+([yn])\s*$""")
    private val EFFECT_CLIENT_LINE = Regex("""^\s*(\d+)\s+-?\d+\s+(?:yes|no)\s+(?:yes|no)\s+\d+\s+\d+\s*$""")

    fun parse(rawDump: String): AudioFlingerSnapshot {
        val clientsByPid = linkedMapOf<Int, GlobalSessionRef>()
        val globalSessions = linkedMapOf<Int, GlobalSessionRef>()
        val threads = mutableListOf<MutableThread>()
        var section = ParseSection.NONE
        var currentThread: MutableThread? = null
        var currentEffect: MutableEffect? = null

        for (rawLine in rawDump.lineSequence()) {
            val line = rawLine.trimEnd()
            val trimmed = line.trim()

            if (trimmed == "Notification Clients:") {
                section = ParseSection.NOTIFICATION_CLIENTS; currentThread = null; currentEffect = null; continue
            }
            if (trimmed == "Global session refs:") {
                section = ParseSection.GLOBAL_SESSIONS; currentThread = null; currentEffect = null; continue
            }
            if (trimmed.startsWith("Input thread ") || trimmed.startsWith("- Input thread ")) {
                section = ParseSection.NONE; currentThread = null; currentEffect = null; continue
            }

            THREAD_HEADER.find(line)?.let { m ->
                val t = MutableThread(name = m.groupValues[1], typeName = m.groupValues[2])
                threads.add(t); currentThread = t; currentEffect = null; section = ParseSection.THREAD; continue
            }

            when (section) {
                ParseSection.NOTIFICATION_CLIENTS -> {
                    CLIENT_LINE.matchEntire(line)?.let { m ->
                        val pid = m.groupValues[1].toIntOrNull() ?: return@let
                        val uid = m.groupValues[2].toIntOrNull() ?: return@let
                        clientsByPid[pid] = GlobalSessionRef(-1, 0, pid, uid, m.groupValues[3])
                    } ?: run { if (trimmed.isNotEmpty() && !trimmed.startsWith("pid")) section = ParseSection.NONE }
                }
                ParseSection.GLOBAL_SESSIONS -> {
                    GLOBAL_SESSION_LINE.matchEntire(line)?.let { m ->
                        val sid = m.groupValues[1].toIntOrNull() ?: return@let
                        val cnt = m.groupValues[2].toIntOrNull() ?: 1
                        val pid = m.groupValues[3].toIntOrNull() ?: -1
                        val uid = m.groupValues[4].toIntOrNull() ?: -1
                        globalSessions.putIfAbsent(sid, GlobalSessionRef(sid, cnt, pid, uid, m.groupValues[5]))
                    } ?: run { if (trimmed.isNotEmpty() && !trimmed.startsWith("session")) section = ParseSection.NONE }
                }
                else -> {
                    val t = currentThread ?: continue
                    val next = parseThreadLine(line, trimmed, section, t, currentEffect, globalSessions, clientsByPid)
                    section = next.first
                    currentEffect = next.second
                }
            }
        }
        return AudioFlingerSnapshot(
            clientsByPid = clientsByPid,
            globalSessions = globalSessions,
            outputThreads = threads.map { t ->
                ParsedOutputThread(
                    t.name, t.ioHandle, t.typeName, t.outputDeviceFlags.toSet(), t.streamFlags.toSet(),
                    t.tracks.toList(),
                    t.effects.map { e ->
                        ParsedEffectInstance(e.effectId, e.sessionId, e.enabled, e.suspended, e.name, e.clientPids.toSet(), e.halNonOffloadSkip)
                    }
                )
            }
        )
    }

    private fun parseThreadLine(
        line: String,
        trimmed: String,
        section: ParseSection,
        t: MutableThread,
        currentEffect: MutableEffect?,
        globalSessions: Map<Int, GlobalSessionRef>,
        clientsByPid: Map<Int, GlobalSessionRef>
    ): Pair<ParseSection, MutableEffect?> {
        if (trimmed.contains("I/O handle:")) {
            IO_HANDLE_LINE.find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { t.ioHandle = it }
            return ParseSection.THREAD to currentEffect
        }
        if (section == ParseSection.THREAD_DEVICE_FLAGS) {
            extractFlags(trimmed, "AUDIO_DEVICE_").forEach { t.outputDeviceFlags.add(it) }
            return (if (trimmed.contains(')')) ParseSection.THREAD else ParseSection.THREAD_DEVICE_FLAGS) to currentEffect
        }
        if (section == ParseSection.THREAD_STREAM_FLAGS) {
            extractFlags(trimmed, "AUDIO_OUTPUT_FLAG_").forEach { t.streamFlags.add(it) }
            return (if (trimmed.contains(')')) ParseSection.THREAD else ParseSection.THREAD_STREAM_FLAGS) to currentEffect
        }
        if (trimmed.contains("Output devices:")) {
            val openIdx = trimmed.indexOf('(')
            if (openIdx >= 0) {
                val tail = trimmed.substring(openIdx + 1)
                if (!tail.contains("Empty", ignoreCase = true)) {
                    extractFlags(tail, "AUDIO_DEVICE_").forEach { t.outputDeviceFlags.add(it) }
                }
                if (!tail.contains(')')) return ParseSection.THREAD_DEVICE_FLAGS to currentEffect
            }
            return ParseSection.THREAD to currentEffect
        }
        if (trimmed.contains("AudioStreamOut:") && trimmed.contains("flags")) {
            val openIdx = trimmed.indexOf('(')
            if (openIdx >= 0) {
                val tail = trimmed.substring(openIdx + 1)
                extractFlags(tail, "AUDIO_OUTPUT_FLAG_").forEach { t.streamFlags.add(it) }
                if (!tail.contains(')')) return ParseSection.THREAD_STREAM_FLAGS to currentEffect
            }
            return ParseSection.THREAD to currentEffect
        }
        if (trimmed.startsWith("Type") && trimmed.contains("Session") && trimmed.contains("Active")) {
            return ParseSection.TRACKS to null
        }
        if (trimmed.contains("Effect Chains")) {
            return ParseSection.THREAD to null
        }
        EFFECT_HAL_HEADER.find(trimmed)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()
            val target = t.effects.lastOrNull { it.effectId == id } ?: currentEffect
            return ParseSection.EFFECT_HAL_DUMP to target
        }
        EFFECT_HEADER.find(trimmed)?.let { m ->
            val id = m.groupValues[1].toIntOrNull() ?: return ParseSection.THREAD to null
            val eff = MutableEffect(effectId = id)
            t.effects.add(eff)
            return ParseSection.EFFECT to eff
        }

        return when (section) {
            ParseSection.TRACKS -> {
                TRACK_LINE.find(line)?.let { m ->
                    val id = m.groupValues[2].toIntOrNull() ?: return ParseSection.TRACKS to null
                    val active = m.groupValues[3] == "yes"
                    val pid = m.groupValues[4].toIntOrNull() ?: -1
                    val uid = m.groupValues[5].toIntOrNull() ?: -1
                    val sid = m.groupValues[6].toIntOrNull() ?: -1
                    val usg = m.groupValues[7].lowercase()
                    val pkg = clientsByPid[pid]?.packageName ?: globalSessions[sid]?.packageName
                    t.tracks.add(ParsedTrack(id, active, pid, uid, sid, usg, pkg))
                    ParseSection.TRACKS to null
                } ?: (ParseSection.THREAD to null)
            }
            ParseSection.EFFECT -> {
                val eff = currentEffect ?: return ParseSection.THREAD to null
                EFFECT_STATE_LINE.matchEntire(trimmed)?.let { m ->
                    eff.sessionId = m.groupValues[1].toIntOrNull() ?: eff.sessionId
                    eff.enabled = m.groupValues[2] == "y"
                    eff.suspended = m.groupValues[3] == "y"
                }
                if (trimmed.startsWith("- name:")) eff.name = trimmed.removePrefix("- name:").trim()
                if (trimmed.endsWith("Clients:")) return ParseSection.EFFECT_CLIENTS to eff
                ParseSection.EFFECT to eff
            }
            ParseSection.EFFECT_CLIENTS -> {
                val eff = currentEffect ?: return ParseSection.THREAD to null
                if (trimmed.startsWith("Pid ")) return ParseSection.EFFECT_CLIENTS to eff
                EFFECT_CLIENT_LINE.matchEntire(trimmed)?.let { m ->
                    m.groupValues[1].toIntOrNull()?.let { eff.clientPids.add(it) }
                    ParseSection.EFFECT_CLIENTS to eff
                } ?: (ParseSection.EFFECT to eff)
            }
            ParseSection.EFFECT_HAL_DUMP -> {
                if (trimmed.contains("Do not apply effect on non-offload", ignoreCase = true)) {
                    currentEffect?.halNonOffloadSkip = true
                }
                ParseSection.EFFECT_HAL_DUMP to currentEffect
            }
            else -> section to currentEffect
        }
    }

    private fun extractFlags(text: String, prefix: String): List<String> =
        text.substringBefore(')')
            .split('|', ',', ' ')
            .map { it.trim() }
            .filter { it.startsWith(prefix) }
}
