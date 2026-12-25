package com.delfan.tv.data.oskolkhan

import android.util.Base64

/**
 * One media/API endpoint row from the server route table (`interfacess`),
 * verified against live `/init/Peak/<MMddHH>X` responses and the reference APK.
 */
data class OskolKhanRouteEndpoint(
    /** Pinned IPv4 address of the endpoint. Null means normal DNS resolution. */
    val ip: String?,
    /** Host name used for the URL, the TLS SNI and the Host header. */
    val host: String,
    /** Base64 SHA-256 of the server certificate SPKI. Required when TLS is used. */
    val pinSha256Base64: String?,
    val useTls: Boolean = true,
    /** Protocol port. Route rows carry 443/80; this field is explicit for tests. */
    val port: Int = if (useTls) 443 else 80,
)

/**
 * Decoded route table. Group ids identify API and media CDN endpoint groups.
 * The urn selector maps each urn to one or more media groups.
 */
data class OskolKhanRouteTable(
    val groups: Map<Long, List<OskolKhanRouteEndpoint>>,
) {
    fun endpoints(groupIds: List<Long>): List<OskolKhanRouteEndpoint> =
        groupIds.flatMap { groups[it].orEmpty() }.distinct()

    fun groupIds(): List<Long> = groups.keys.sorted()

    companion object {
        /**
         * Decodes the `interfacess` protobuf returned by `/init/Peak/<seed>`.
         * Strings and SPKI pins are XOR-obfuscated with `key & 0xff`.
         */
        fun decode(bytes: ByteArray): OskolKhanRouteTable {
            var key = 0
            val hosts = mutableListOf<String>()
            val pins = mutableListOf<ByteArray>()
            val rawGroups = mutableListOf<ByteArray>()
            protoFields(bytes) { tag, reader ->
                when (tag) {
                    1 -> if (reader.lastWireType == 0) key = (reader.readVarint().toInt() and 0xFF)
                    2 -> if (reader.lastWireType == 2) rawGroups.add(reader.readBytes())
                    3 -> if (reader.lastWireType == 2) hosts.add(decodeString(reader.readBytes(), key))
                    5 -> if (reader.lastWireType == 2) pins.add(xor(reader.readBytes(), key))
                    else -> return@protoFields false
                }
                true
            }
            val groups = LinkedHashMap<Long, List<OskolKhanRouteEndpoint>>()
            for (groupBytes in rawGroups) {
                var id: Long? = null
                val endpointBytes = mutableListOf<ByteArray>()
                protoFields(groupBytes) { tag, reader ->
                    when (tag) {
                        1 -> if (reader.lastWireType == 0) id = reader.readVarint()
                        2 -> if (reader.lastWireType == 2) endpointBytes.add(reader.readBytes())
                        else -> return@protoFields false
                    }
                    true
                }
                val groupId = id ?: continue
                val endpoints = endpointBytes.mapNotNull { decodeEndpoint(it, hosts, pins) }
                if (endpoints.isNotEmpty()) groups[groupId] = endpoints
            }
            return OskolKhanRouteTable(groups)
        }

        private fun decodeEndpoint(
            bytes: ByteArray,
            hosts: List<String>,
            pins: List<ByteArray>,
        ): OskolKhanRouteEndpoint? {
            var ip: String? = null
            var hostIndex = -1
            var pinIndex = -1
            var useTls = false
            protoFields(bytes) { tag, reader ->
                when (tag) {
                    2 -> if (reader.lastWireType == 2) {
                        val raw = reader.readBytes()
                        if (raw.size == 4) {
                            ip = raw.joinToString(".") { (it.toInt() and 0xFF).toString() }
                                .takeIf { value -> value != "0.0.0.0" }
                        }
                    }
                    4 -> if (reader.lastWireType == 0) hostIndex = reader.readInt()
                    10 -> if (reader.lastWireType == 0) pinIndex = reader.readInt()
                    16 -> if (reader.lastWireType == 0) useTls = reader.readBool()
                    else -> return@protoFields false
                }
                true
            }
            val host = hosts.getOrNull(hostIndex)?.takeIf { it.isNotBlank() } ?: return null
            val pin = pins.getOrNull(pinIndex)?.takeIf { it.isNotEmpty() }
                ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
            // A TLS endpoint without a SPKI pin is not usable. Never fall back
            // to an unpinned TLS connection.
            if (useTls && pin.isNullOrBlank()) return null
            return OskolKhanRouteEndpoint(
                ip = ip,
                host = host,
                pinSha256Base64 = pin,
                useTls = useTls,
            )
        }

        private fun xor(bytes: ByteArray, key: Int): ByteArray =
            ByteArray(bytes.size) { index -> (bytes[index].toInt() xor key).toByte() }

        private fun decodeString(bytes: ByteArray, key: Int): String =
            String(xor(bytes, key), Charsets.UTF_8)
    }
}
