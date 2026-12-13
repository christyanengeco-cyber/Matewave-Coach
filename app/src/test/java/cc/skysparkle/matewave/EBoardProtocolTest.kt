package cc.skysparkle.matewave

import cc.skysparkle.matewave.eboard.ChessLinkDriver
import cc.skysparkle.matewave.eboard.ChessnutDriver
import cc.skysparkle.matewave.eboard.EBoardSync
import cc.skysparkle.matewave.eboard.PegasusDriver
import cc.skysparkle.matewave.engine.Board
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** The board protocols read the starting position the way their documents describe it. */
class EBoardProtocolTest {
    @Test
    fun chessnutStartingPosition() {
        // h8 first, right to left, rank by rank; two squares per byte, the even square in the low nibble.
        val rank8 = intArrayOf(8, 5, 3, 2, 1, 3, 5, 8) // r n b k q b n r from h8 to a8
        val rank7 = IntArray(8) { 4 }
        val rank2 = IntArray(8) { 7 }
        val rank1 = intArrayOf(6, 10, 9, 12, 11, 9, 10, 6) // R N B K Q B N R from h1 to a1
        val codes = rank8 + rank7 + IntArray(32) + rank2 + rank1
        val packet = ByteArray(38)
        packet[0] = 0x01
        packet[1] = 0x24
        for (i in 0 until 32) packet[2 + i] = ((codes[2 * i + 1] shl 4) or codes[2 * i]).toByte()
        assertTrue(packet[2] == 0x58.toByte())
        val reading = ChessnutDriver().onData(UUID.fromString("1b7e8262-2877-41c3-b46e-cf057c562023"), packet)
        assertNotNull(reading)
        assertTrue(EBoardSync.matches(Board.startPosition(), reading!!))
    }

    @Test
    fun chessnutLedsForE2AndE4() {
        val write = ChessnutDriver().leds(setOf(12, 28)).single()
        val expected = byteArrayOf(0x0A, 0x08, 0, 0, 0, 0, 0x08, 0, 0x08, 0)
        assertArrayEquals(expected, write.bytes)
    }

    @Test
    fun chessLinkStatus() {
        val squares = "rnbqkbnr" + "pppppppp" + ".".repeat(32) + "PPPPPPPP" + "RNBQKBNR"
        val body = "s$squares"
        var parity = 0
        for (c in body) parity = parity xor c.code
        val msg = body + "%02X".format(parity)
        val bytes = ByteArray(msg.length) { i ->
            val v = msg[i].code
            (if (Integer.bitCount(v) % 2 == 0) v or 0x80 else v).toByte()
        }
        val driver = ChessLinkDriver()
        // Sent in two pieces, as BLE notifications may split it.
        val uuid = UUID.fromString("49535343-1e4d-4bd9-ba61-23c647249616")
        val first = driver.onData(uuid, bytes.copyOfRange(0, 20))
        val reading = first ?: driver.onData(uuid, bytes.copyOfRange(20, bytes.size))
        assertNotNull(reading)
        assertTrue(EBoardSync.matches(Board.startPosition(), reading!!))
    }

    @Test
    fun pegasusBoardDump() {
        val dump = ByteArray(67)
        dump[0] = 0x86.toByte(); dump[1] = 0; dump[2] = 67
        // a8 first, across then down: ranks 8, 7, 2 and 1 are taken.
        for (f in 0 until 16) dump[3 + f] = 1
        for (f in 48 until 64) dump[3 + f] = 1
        val reading = PegasusDriver().onData(UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e"), dump)
        assertNotNull(reading)
        assertTrue(EBoardSync.matches(Board.startPosition(), reading!!))
    }
}
