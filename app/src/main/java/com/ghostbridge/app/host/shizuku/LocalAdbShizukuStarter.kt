package com.ghostbridge.app.host.shizuku

import android.content.Context
import android.util.Base64
import com.ghostbridge.app.data.log.DiagnosticLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

/**
 * 100% Pure-Kotlin local ADB client (no C++/NDK/libadb.so) that connects to
 * adbd on 127.0.0.1:5555 (when TCP/IP ADB is enabled via `adb tcpip 5555` or Wireless ADB)
 * and executes Shizuku's startup script over Bluetooth command.
 */
class LocalAdbShizukuStarter(private val context: Context) {
    private val tag = "LocalADB"

    suspend fun startShizuku(port: Int = 5555): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safePort = port.coerceIn(1, 65535)
        var socket: Socket? = null
        try {
            val keyPair = loadOrGenerateKeyPair()
            socket = Socket().apply {
                soTimeout = 20_000
                connect(InetSocketAddress("127.0.0.1", safePort), 3_000)
            }
            val dis = DataInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            // Send CNXN handshake
            sendPacket(out, CMD_CNXN, ADB_VERSION, ADB_MAX_DATA, "host::ghostbridge\u0000".toByteArray(Charsets.UTF_8))

            var sentPubKey = false
            var connected = false
            var attempts = 0
            while (!connected && attempts < 6) {
                attempts++
                val pkt = readPacket(dis)
                when (pkt.command) {
                    CMD_CNXN -> connected = true
                    CMD_AUTH -> {
                        if (pkt.arg0 == AUTH_TOKEN) {
                            if (!sentPubKey) {
                                // Try saved signature first (silent if already authorized!)
                                val sig = signAdbToken(pkt.data, keyPair)
                                sendPacket(out, CMD_AUTH, AUTH_SIGNATURE, 0, sig)
                                sentPubKey = true
                            } else {
                                // Ask user to approve RSA key ONCE on Redmi ("Always allow")
                                val pubBytes = encodeAndroidAdbPublicKey(keyPair.public as RSAPublicKey)
                                sendPacket(out, CMD_AUTH, AUTH_RSAPUBLICKEY, 0, pubBytes)
                                DiagnosticLog.info(tag, "Sent RSA public key; approve 'Allow USB debugging' on Redmi once.")
                            }
                        }
                    }
                    else -> throw IllegalStateException("Unexpected ADB reply: 0x${pkt.command.toString(16)}")
                }
            }

            if (!connected) {
                return@withContext false to "Approve 'Allow USB debugging?' on Redmi & retry"
            }

            // Launch Shizuku startup script (supports both standard privileged.api & legacy manager path)
            val shellCmd = "sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh " +
                "|| sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh " +
                "|| sh /sdcard/Android/data/moe.shizuku.manager/start.sh\u0000"
            sendPacket(out, CMD_OPEN, 1, 0, "shell:$shellCmd".toByteArray(Charsets.UTF_8))

            val output = StringBuilder()
            val deadline = System.currentTimeMillis() + 8_000L
            while (System.currentTimeMillis() < deadline) {
                val pkt = runCatching { readPacket(dis) }.getOrNull() ?: break
                when (pkt.command) {
                    CMD_OKAY -> Unit
                    CMD_WRTE -> {
                        if (pkt.data.isNotEmpty() && output.length < 2048) {
                            output.append(String(pkt.data, Charsets.UTF_8))
                        }
                        sendPacket(out, CMD_OKAY, 1, pkt.arg0, ByteArray(0))
                    }
                    CMD_CLSE -> {
                        sendPacket(out, CMD_CLSE, 1, pkt.arg0, ByteArray(0))
                        break
                    }
                }
            }

            val summary = output.toString().trim()
            DiagnosticLog.info(tag, "Shizuku restart command output: ${summary.ifBlank { "OK" }}")
            true to if (summary.contains("info:", ignoreCase = true) || summary.isBlank()) {
                "Shizuku started via local ADB :$safePort"
            } else {
                summary.take(160)
            }
        } catch (e: java.net.ConnectException) {
            val msg = "Local ADB port $safePort closed. Enable TCP ADB (adb tcpip 5555) first."
            DiagnosticLog.error(tag, msg)
            false to msg
        } catch (e: Throwable) {
            val msg = "ADB start failed: ${e.message ?: e.javaClass.simpleName}"
            DiagnosticLog.error(tag, msg, e)
            false to msg
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun loadOrGenerateKeyPair(): KeyPair {
        val privFile = File(context.filesDir, "adb_rsa_priv.der")
        val pubFile = File(context.filesDir, "adb_rsa_pub.der")
        if (privFile.exists() && pubFile.exists()) {
            val existing = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            }.getOrNull()
            if (existing != null) return existing
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        runCatching {
            privFile.writeBytes(kp.private.encoded)
            pubFile.writeBytes(kp.public.encoded)
        }
        return kp
    }

    private fun signAdbToken(token: ByteArray, keyPair: KeyPair): ByteArray {
        val payload = ByteArray(SHA1_DIGEST_INFO.size + token.size)
        System.arraycopy(SHA1_DIGEST_INFO, 0, payload, 0, SHA1_DIGEST_INFO.size)
        System.arraycopy(token, 0, payload, SHA1_DIGEST_INFO.size, token.size)
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keyPair.private)
        return cipher.doFinal(payload)
    }

    private fun encodeAndroidAdbPublicKey(pub: RSAPublicKey): ByteArray {
        val modulus = pub.modulus
        val exponent = pub.publicExponent
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = r32.subtract(modulus.modInverse(r32)).toInt()
        val r = BigInteger.ONE.shiftLeft(2048)
        val rr = r.multiply(r).mod(modulus)

        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(64) // len in uint32 words (2048 / 32)
        buf.putInt(n0inv)
        buf.put(bigIntToLeBytes(modulus, 256))
        buf.put(bigIntToLeBytes(rr, 256))
        buf.putInt(exponent.toInt())

        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 ghostbridge@host\u0000".toByteArray(Charsets.UTF_8)
    }

    private fun bigIntToLeBytes(value: BigInteger, size: Int): ByteArray {
        val be = value.toByteArray()
        val out = ByteArray(size)
        var srcIdx = be.size - 1
        var dstIdx = 0
        while (srcIdx >= 0 && dstIdx < size) {
            out[dstIdx++] = be[srcIdx--]
        }
        return out
    }

    private fun sendPacket(out: OutputStream, command: Int, arg0: Int, arg1: Int, data: ByteArray) {
        var check = 0
        for (b in data) check += (b.toInt() and 0xFF)
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(data.size)
        header.putInt(check)
        header.putInt(command xor -1)
        out.write(header.array())
        if (data.isNotEmpty()) out.write(data)
        out.flush()
    }

    private fun readPacket(dis: DataInputStream): AdbPacket {
        val headerBytes = ByteArray(24)
        dis.readFully(headerBytes)
        val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = header.int
        val arg0 = header.int
        val arg1 = header.int
        val len = header.int
        header.int // checksum
        header.int // magic
        val data = if (len in 1..ADB_MAX_DATA) {
            ByteArray(len).also { dis.readFully(it) }
        } else {
            ByteArray(0)
        }
        return AdbPacket(cmd, arg0, arg1, data)
    }

    private data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val data: ByteArray
    )

    companion object {
        private const val ADB_VERSION = 0x01000000
        private const val ADB_MAX_DATA = 4096 * 4

        private const val CMD_CNXN = 0x4e584e43
        private const val CMD_AUTH = 0x48545541
        private const val CMD_OPEN = 0x4e45504f
        private const val CMD_OKAY = 0x59414b4f
        private const val CMD_CLSE = 0x45534c43
        private const val CMD_WRTE = 0x45545257

        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
        )
    }
}
