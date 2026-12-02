package com.fmswitch.fm1kit.wl82

/**
 * Blocks NOR flash erase/program opcodes on read-only WL82 paths (diagnostics, detection, backup read).
 * RAM loader upload (`FB06`/`FB08`) and flash read (`FD05`) remain allowed.
 */
class FlashMutationGuard(private val inner: ScsiTransport) : ScsiTransport {
    val recordedOpcodes: List<Int>
        get() = _recordedOpcodes.toList()

    private val _recordedOpcodes = mutableListOf<Int>()

    override fun execute(cdb: ByteArray, inputLength: Int, output: ByteArray): ByteArray {
        val opcode = jieliOpcode(cdb)
        if (opcode != null) {
            if (opcode in FORBIDDEN_FLASH_MUTATIONS) {
                throw ProtocolException("Blocked flash mutation opcode %04X on read-only path".format(opcode))
            }
            _recordedOpcodes.add(opcode)
        }
        return inner.execute(cdb, inputLength, output)
    }

    companion object {
        val FORBIDDEN_FLASH_MUTATIONS = setOf(0xfb00, 0xfb01, 0xfb04)

        fun jieliOpcode(cdb: ByteArray): Int? {
            if (cdb.size < 2) return null
            // USB inquiry and other SCSI commands are not JieLi opcodes.
            if (cdb[0] == 0x12.toByte()) return null
            return ((cdb[0].toInt() and 0xff) shl 8) or (cdb[1].toInt() and 0xff)
        }

        fun assertNoFlashMutations(opcodes: List<Int>) {
            val bad = opcodes.filter { it in FORBIDDEN_FLASH_MUTATIONS }
            check(bad.isEmpty()) { "Read-only path issued flash mutation: ${bad.joinToString { "%04X".format(it) }}" }
        }
    }
}