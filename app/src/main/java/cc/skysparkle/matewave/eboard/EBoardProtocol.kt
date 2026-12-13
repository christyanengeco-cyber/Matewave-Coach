package cc.skysparkle.matewave.eboard

import cc.skysparkle.matewave.engine.Piece
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import java.util.UUID

/**
 * What the board reports: which squares hold a piece, and which piece when the board can tell
 * pieces apart. Squares are numbered as in the app: a1 = 0, h1 = 7, a8 = 56.
 */
class BoardReading(val occupied: BooleanArray, val pieces: Array<Piece?>?) {
    fun sameAs(other: BoardReading?): Boolean {
        if (other == null) return false
        if (!occupied.contentEquals(other.occupied)) return false
        if (pieces == null || other.pieces == null) return pieces == null && other.pieces == null
        return pieces.contentEquals(other.pieces)
    }

    companion object {
        fun fromPieces(pieces: Array<Piece?>) = BoardReading(BooleanArray(64) { pieces[it] != null }, pieces)
    }
}

/** A write to the board: the characteristic and the bytes. */
class BoardWrite(val characteristic: UUID, val bytes: ByteArray, val withResponse: Boolean = true)

/** One make of board: how to find it, start it, read it and light its LEDs. */
interface EBoardDriver {
    val displayName: String
    val service: UUID
    /** Characteristics to receive notifications from. */
    val notify: List<UUID>
    /** Whether the board can tell pieces apart, or only sees that a square is taken. */
    val identifiesPieces: Boolean
    /** The size of the largest packet; a bigger BLE MTU is asked for when it does not fit in 20 bytes. */
    val mtu: Int

    /** Writes to send once connected, in order. */
    fun startup(): List<BoardWrite>

    /** Takes notified bytes; returns a full reading when one is complete. */
    fun onData(characteristic: UUID, data: ByteArray): BoardReading?

    /** Lights [squares] (empty: all off). */
    fun leds(squares: Set<Int>): List<BoardWrite>

    /** A periodic write some boards need to stay awake, or null. */
    fun keepAlive(): BoardWrite? = null

    companion object {
        /** The driver for a board advertising [name], or null if the app does not know it. */
        fun forName(name: String?): EBoardDriver? {
            val n = name?.lowercase() ?: return null
            return when {
                n.startsWith("chessnut") -> ChessnutDriver()
                n.contains("millennium") || n.contains("chesslink") || n.contains("mchess") -> ChessLinkDriver()
                n.contains("pegasus") || n.startsWith("dgt_") || n.startsWith("dgt ") -> PegasusDriver()
                else -> null
            }
        }

        fun uuid(s: String): UUID = UUID.fromString(s)
    }
}

/**
 * Chessnut Air, Air+, Pro and Evo over Bluetooth LE. The board streams the whole position (with
 * piece identities) in a 38-byte packet; LEDs are one bit per square.
 */
class ChessnutDriver : EBoardDriver {
    override val displayName = "Chessnut"
    override val service: UUID = EBoardDriver.uuid("1b7e8271-2877-41c3-b46e-cf057c562023")
    private val boardChar: UUID = EBoardDriver.uuid("1b7e8262-2877-41c3-b46e-cf057c562023")
    private val writeChar: UUID = EBoardDriver.uuid("1b7e8272-2877-41c3-b46e-cf057c562023")
    private val ackChar: UUID = EBoardDriver.uuid("1b7e8273-2877-41c3-b46e-cf057c562023")
    override val notify = listOf(boardChar, ackChar)
    override val identifiesPieces = true
    override val mtu = 64

    /** The board's 4-bit piece codes: lower case black, upper case white. */
    private val codes: Array<Piece?> = arrayOf(
        null,
        Piece(PieceType.QUEEN, PieceColor.BLACK), Piece(PieceType.KING, PieceColor.BLACK),
        Piece(PieceType.BISHOP, PieceColor.BLACK), Piece(PieceType.PAWN, PieceColor.BLACK),
        Piece(PieceType.KNIGHT, PieceColor.BLACK), Piece(PieceType.ROOK, PieceColor.WHITE),
        Piece(PieceType.PAWN, PieceColor.WHITE), Piece(PieceType.ROOK, PieceColor.BLACK),
        Piece(PieceType.BISHOP, PieceColor.WHITE), Piece(PieceType.KNIGHT, PieceColor.WHITE),
        Piece(PieceType.QUEEN, PieceColor.WHITE), Piece(PieceType.KING, PieceColor.WHITE)
    )

    // Real-time mode: the board starts streaming its position.
    override fun startup() = listOf(BoardWrite(writeChar, byteArrayOf(0x21, 0x01, 0x00)))

    override fun onData(characteristic: UUID, data: ByteArray): BoardReading? {
        if (characteristic != boardChar) return null
        if (data.size < 34 || data[0] != 0x01.toByte()) return null
        val pieces = arrayOfNulls<Piece>(64)
        // Index 0 is h8, then right to left along rank 8, down to a1; two squares per byte.
        for (i in 0 until 64) {
            val b = data[2 + i / 2].toInt() and 0xFF
            val code = if (i % 2 == 0) b and 0x0F else (b shr 4) and 0x0F
            val rank = 7 - i / 8
            val file = 7 - i % 8
            pieces[rank * 8 + file] = codes.getOrNull(code)
        }
        return BoardReading.fromPieces(pieces)
    }

    override fun leds(squares: Set<Int>): List<BoardWrite> {
        val bytes = ByteArray(10)
        bytes[0] = 0x0A
        bytes[1] = 0x08
        // One byte per rank from rank 8 down; bit 7 is file a.
        for (sq in squares) {
            if (sq !in 0..63) continue
            val rank = sq / 8
            val file = sq % 8
            val index = 2 + (7 - rank)
            bytes[index] = (bytes[index].toInt() or (0x80 shr file)).toByte()
        }
        return listOf(BoardWrite(writeChar, bytes))
    }
}

/**
 * Millennium boards with ChessLink (eONE, Exclusive, Performance, Supreme Tournament) over
 * Bluetooth LE. ASCII messages, each character with an odd parity bit, closed by a block
 * parity in two hex digits. The board reports all 64 squares with piece identities.
 */
class ChessLinkDriver : EBoardDriver {
    override val displayName = "Millennium ChessLink"
    override val service: UUID = EBoardDriver.uuid("49535343-fe7d-4ae5-8fa9-9fafd205e455")
    private val rxChar: UUID = EBoardDriver.uuid("49535343-1e4d-4bd9-ba61-23c647249616")
    private val txChar: UUID = EBoardDriver.uuid("49535343-8841-43f4-a8d4-ecbe34729bb3")
    override val notify = listOf(rxChar)
    override val identifiesPieces = true
    override val mtu = 128

    private val buffer = StringBuilder()
    private val replyLength = mapOf('v' to 7, 's' to 67, 'l' to 3, 'x' to 3, 'w' to 7, 'r' to 7)

    /** The board may stand the other way round; found from the starting position. */
    var rotated = false
        private set

    private fun encode(message: String): ByteArray {
        var parity = 0
        for (c in message) parity = parity xor c.code
        val full = message + "%02X".format(parity)
        return ByteArray(full.length) { i -> withOddParity(full[i].code) }
    }

    private fun withOddParity(c: Int): Byte {
        val v = c and 0x7F
        return (if (Integer.bitCount(v) % 2 == 0) v or 0x80 else v).toByte()
    }

    override fun startup() = listOf(
        // Version, then: status report on every change with a two-scan debounce, full LED brightness.
        BoardWrite(txChar, encode("V")),
        BoardWrite(txChar, encode("W0204")),
        BoardWrite(txChar, encode("W040F")),
        BoardWrite(txChar, encode("S"))
    )

    override fun onData(characteristic: UUID, data: ByteArray): BoardReading? {
        if (characteristic != rxChar) return null
        for (b in data) buffer.append(((b.toInt() and 0x7F)).toChar())
        var result: BoardReading? = null
        while (buffer.isNotEmpty()) {
            val len = replyLength[buffer[0]]
            if (len == null) {
                buffer.deleteCharAt(0)
                continue
            }
            if (buffer.length < len) break
            val msg = buffer.substring(0, len)
            buffer.delete(0, len)
            if (msg[0] == 's' && checksumOk(msg)) result = parseStatus(msg)
        }
        return result
    }

    private fun checksumOk(msg: String): Boolean {
        var parity = 0
        for (i in 0 until msg.length - 2) parity = parity xor msg[i].code
        return msg.substring(msg.length - 2).equals("%02X".format(parity), ignoreCase = true)
    }

    private fun parseStatus(msg: String): BoardReading {
        val raw = arrayOfNulls<Piece>(64)
        // Order a8…h8, a7…h7, … a1…h1.
        for (i in 0 until 64) {
            val rank = 7 - i / 8
            val file = i % 8
            raw[rank * 8 + file] = when (msg[1 + i]) {
                'K' -> Piece(PieceType.KING, PieceColor.WHITE); 'Q' -> Piece(PieceType.QUEEN, PieceColor.WHITE)
                'R' -> Piece(PieceType.ROOK, PieceColor.WHITE); 'B' -> Piece(PieceType.BISHOP, PieceColor.WHITE)
                'N' -> Piece(PieceType.KNIGHT, PieceColor.WHITE); 'P' -> Piece(PieceType.PAWN, PieceColor.WHITE)
                'k' -> Piece(PieceType.KING, PieceColor.BLACK); 'q' -> Piece(PieceType.QUEEN, PieceColor.BLACK)
                'r' -> Piece(PieceType.ROOK, PieceColor.BLACK); 'b' -> Piece(PieceType.BISHOP, PieceColor.BLACK)
                'n' -> Piece(PieceType.KNIGHT, PieceColor.BLACK); 'p' -> Piece(PieceType.PAWN, PieceColor.BLACK)
                else -> null
            }
        }
        // The starting position upside down means the board stands the other way round.
        if (isStart(rotate(raw))) rotated = true else if (isStart(raw)) rotated = false
        return BoardReading.fromPieces(if (rotated) rotate(raw) else raw)
    }

    private fun rotate(p: Array<Piece?>): Array<Piece?> = Array(64) { p[63 - it] }

    private fun isStart(p: Array<Piece?>): Boolean {
        val start = cc.skysparkle.matewave.engine.Board.startPosition()
        return (0 until 64).all { p[it] == start.pieceAt(it) }
    }

    override fun leds(squares: Set<Int>): List<BoardWrite> {
        if (squares.isEmpty()) return listOf(BoardWrite(txChar, encode("X")))
        // 81 LEDs on the square corners, column by column from the a8 corner; a square lights
        // its four corners.
        val on = BooleanArray(81)
        for (sq0 in squares) {
            if (sq0 !in 0..63) continue
            val sq = if (rotated) 63 - sq0 else sq0
            val file = sq % 8
            val row = 7 - sq / 8
            for (dc in 0..1) for (dr in 0..1) on[(file + dc) * 9 + row + dr] = true
        }
        val sb = StringBuilder("L").append("23")
        for (i in 0 until 81) sb.append(if (on[i]) "FF" else "00")
        return listOf(BoardWrite(txChar, encode(sb.toString())))
    }
}

/**
 * DGT Pegasus over Bluetooth LE (Nordic UART). The board only sees whether a square is taken;
 * moves are told apart by which legal move leads to the new set of taken squares.
 */
class PegasusDriver : EBoardDriver {
    override val displayName = "DGT Pegasus"
    override val service: UUID = EBoardDriver.uuid("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    private val rxChar: UUID = EBoardDriver.uuid("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    private val txChar: UUID = EBoardDriver.uuid("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
    override val notify = listOf(txChar)
    override val identifiesPieces = false
    override val mtu = 80

    private val occupied = BooleanArray(64)
    private var haveDump = false
    private val buffer = java.io.ByteArrayOutputStream()

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** Field numbers count from a8 (0) across and down to h1 (63). */
    private fun field(sq: Int) = (7 - sq / 8) * 8 + sq % 8
    private fun square(field: Int) = (7 - field / 8) * 8 + field % 8

    override fun startup() = listOf(
        // The key published for third-party apps; without it the board reports nothing.
        BoardWrite(rxChar, bytes(0x63, 0x07, 0xBE, 0xF5, 0xAE, 0xDD, 0xA9, 0x5F, 0x00)),
        BoardWrite(rxChar, bytes(0x40)),
        BoardWrite(rxChar, bytes(0x44)),
        BoardWrite(rxChar, bytes(0x60, 0x02, 0x00, 0x00)),
        BoardWrite(rxChar, bytes(0x42))
    )

    override fun onData(characteristic: UUID, data: ByteArray): BoardReading? {
        if (characteristic != txChar) return null
        buffer.write(data)
        var bufferBytes = buffer.toByteArray()
        var changed = false
        while (bufferBytes.size >= 3) {
            val len = bufferBytes[2].toInt() and 0xFF
            if (len < 3) {
                bufferBytes = bufferBytes.copyOfRange(1, bufferBytes.size)
                continue
            }
            if (bufferBytes.size < len) break
            val msg = bufferBytes.copyOfRange(0, len)
            bufferBytes = bufferBytes.copyOfRange(len, bufferBytes.size)
            when (msg[0].toInt() and 0xFF) {
                0x86 -> if (len >= 67) {
                    for (f in 0 until 64) occupied[square(f)] = msg[3 + f].toInt() != 0
                    haveDump = true
                    changed = true
                }
                0x8E -> if (len >= 5 && haveDump) {
                    val f = msg[3].toInt() and 0xFF
                    if (f in 0..63) {
                        occupied[square(f)] = msg[4].toInt() != 0
                        changed = true
                    }
                }
            }
        }
        buffer.reset()
        buffer.write(bufferBytes)
        return if (changed) BoardReading(occupied.copyOf(), null) else null
    }

    override fun leds(squares: Set<Int>): List<BoardWrite> {
        if (squares.isEmpty()) return listOf(BoardWrite(rxChar, bytes(0x60, 0x02, 0x00, 0x00)))
        val fields = squares.filter { it in 0..63 }.map { field(it) }
        // 96, length, 5, speed, blink (0 = steady pulse), intensity, fields…, 0
        val body = intArrayOf(0x05, 0x07, 0x00, 0x03) + fields.toIntArray() + intArrayOf(0x00)
        return listOf(BoardWrite(rxChar, bytes(0x60, body.size, *body)))
    }
}
