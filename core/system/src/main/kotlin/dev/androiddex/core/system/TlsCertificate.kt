package dev.androiddex.core.system

import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * Certificado X.509 autofirmado generado en el propio teléfono.
 *
 * WebCodecs (usado por el receptor) solo está disponible en contextos
 * seguros, así que servimos la página por HTTPS. El certificado es efímero:
 * se crea cada vez que arranca el servidor y el navegador pedirá aceptarlo
 * una vez ("Continuar a ...").
 */
object TlsCertificate {

    private const val TAG = "AndroidDexTls"

    fun createContext(vararg extraHosts: String): SSLContext? = runCatching {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048)
        val keyPair = generator.generateKeyPair()

        val hosts = buildList {
            add("localhost")
            add("android-dex.local")
            addAll(extraHosts)
            addAll(localIpv4Addresses())
        }.filter { it.isNotBlank() }.distinct()

        val der = buildCertificate(keyPair.private, keyPair.public.encoded, hosts)
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)) as X509Certificate

        val keyStore = KeyStore.getInstance("PKCS12").apply { load(null, null) }
        keyStore.setKeyEntry("android-dex", keyPair.private, charArrayOf(), arrayOf(certificate))

        val keyManagerFactory =
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        keyManagerFactory.init(keyStore, charArrayOf())

        SSLContext.getInstance("TLS").apply {
            init(keyManagerFactory.keyManagers, null, null)
        }
    }.onFailure {
        Log.e(TAG, "No se pudo generar el certificado TLS", it)
    }.getOrNull()

    private fun localIpv4Addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    private fun buildCertificate(
        privateKey: java.security.PrivateKey,
        publicKeyInfo: ByteArray,
        hosts: List<String>,
    ): ByteArray {
        val notBefore = Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        val notAfter = Date(System.currentTimeMillis() + 10L * 365 * 24 * 60 * 60 * 1000)
        val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)
        val algorithm = algorithmIdentifier()

        val extensions = mutableListOf<ByteArray>()
        extensions += extension(OID_BASIC_CONSTRAINTS, critical = true, value = seq())
        extensions += extension(
            OID_KEY_USAGE,
            critical = true,
            value = bitString(byteArrayOf(0xA0.toByte())), // digitalSignature + keyEncipherment
        )
        extensions += extension(
            OID_EXT_KEY_USAGE,
            critical = false,
            value = seq(oid(OID_SERVER_AUTH)),
        )
        val generalNames = hosts.mapNotNull { host ->
            when {
                IPV4.matches(host) -> der(0x87, InetAddress.getByName(host).address)
                else -> der(0x82, host.toByteArray(Charsets.US_ASCII))
            }
        }
        if (generalNames.isNotEmpty()) {
            extensions += extension(
                OID_SUBJECT_ALT_NAME,
                critical = false,
                value = seq(*generalNames.toTypedArray()),
            )
        }

        val tbs = seq(
            der(0xA0, integer(2)), // version v3
            integer(serial),
            algorithm,
            name("Android-Dex"),
            seq(utcTime(notBefore), utcTime(notAfter)),
            name("Android-Dex"),
            publicKeyInfo,
            der(0xA3, seq(*extensions.toTypedArray())),
        )
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(tbs)
            sign()
        }
        return seq(tbs, algorithm, bitString(signature))
    }

    private fun algorithmIdentifier() = seq(oid(OID_SHA256_RSA), der(0x05, ByteArray(0)))

    private fun name(commonName: String) = seq(
        set(
            seq(oid(OID_COMMON_NAME), der(0x0C, commonName.toByteArray(Charsets.UTF_8))),
        ),
    )

    private fun utcTime(date: Date): ByteArray {
        val format = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return der(0x17, format.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun extension(oidBytes: ByteArray, critical: Boolean, value: ByteArray): ByteArray =
        if (critical) {
            seq(oid(oidBytes), der(0x01, byteArrayOf(0xFF.toByte())), octetString(value))
        } else {
            seq(oid(oidBytes), octetString(value))
        }

    private fun der(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val length = content.size
        when {
            length < 0x80 -> out.write(length)
            length <= 0xFF -> {
                out.write(0x81)
                out.write(length)
            }
            length <= 0xFFFF -> {
                out.write(0x82)
                out.write(length shr 8)
                out.write(length)
            }
            else -> {
                out.write(0x83)
                out.write(length shr 16)
                out.write(length shr 8)
                out.write(length)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun seq(vararg parts: ByteArray) = der(0x30, concat(parts))
    private fun set(vararg parts: ByteArray) = der(0x31, concat(parts))
    private fun oid(bytes: ByteArray) = der(0x06, bytes)
    private fun integer(value: BigInteger) = der(0x02, value.toByteArray())
    private fun integer(value: Int) = integer(BigInteger.valueOf(value.toLong()))
    private fun bitString(bytes: ByteArray) = der(0x03, byteArrayOf(0) + bytes)
    private fun octetString(bytes: ByteArray) = der(0x04, bytes)
    private fun concat(parts: Array<out ByteArray>): ByteArray {
        val size = parts.sumOf { it.size }
        val out = ByteArray(size)
        var offset = 0
        for (part in parts) {
            System.arraycopy(part, 0, out, offset, part.size)
            offset += part.size
        }
        return out
    }

    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    // OIDs en formato DER (incluyen etiqueta y longitud).
    private val OID_COMMON_NAME = byteArrayOf(0x55, 0x04, 0x03)
    private val OID_SHA256_RSA = byteArrayOf(
        0x2A, 0x86.toByte(), 0x48, 0x86.toByte(),
        0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
    )
    private val OID_BASIC_CONSTRAINTS = byteArrayOf(0x55, 0x1D, 0x13)
    private val OID_KEY_USAGE = byteArrayOf(0x55, 0x1D, 0x0F)
    private val OID_EXT_KEY_USAGE = byteArrayOf(0x55, 0x1D, 0x25)
    private val OID_SUBJECT_ALT_NAME = byteArrayOf(0x55, 0x1D, 0x11)
    private val OID_SERVER_AUTH = byteArrayOf(
        0x2B, 0x06, 0x01, 0x05, 0x05, 0x07, 0x03, 0x01,
    )
}
