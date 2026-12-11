package com.hbx.music

import android.util.Base64
import org.json.JSONObject
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * Local proxy (127.0.0.1 only) used by the private browser. Three anti-block tools:
 *  1. Secure DNS: every hostname is resolved with DNS-over-HTTPS (Cloudflare / Google).
 *  2. DPI bypass: the TLS ClientHello is cut in the middle of the site name (SNI) so simple
 *     ISP / SIM-company filters cannot read it.
 *  3. Optional upstream proxy (SOCKS5 or HTTP) = your own VPN/proxy server, used in-app only.
 * HTTPS is only tunnelled (CONNECT), never decrypted.
 */
object DohProxy {

    class Upstream(val socks: Boolean, val host: String, val port: Int, val user: String?, val pass: String?)

    private class Entry(val addrs: List<InetAddress>, val exp: Long)

    @Volatile private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val cache = ConcurrentHashMap<String, Entry>()

    /** 0 = auto (Cloudflare + Google), 1 = Cloudflare, 2 = Google, 3 = system DNS only */
    @Volatile var dnsMode = 0
    @Volatile var fragment = true
    @Volatile var upstream: Upstream? = null

    private val CF = arrayOf(
        "https://1.1.1.1/dns-query?type=A&name=",
        "https://1.0.0.1/dns-query?type=A&name=",
        "https://cloudflare-dns.com/dns-query?type=A&name="
    )
    private val GG = arrayOf(
        "https://8.8.8.8/resolve?type=A&name=",
        "https://8.8.4.4/resolve?type=A&name=",
        "https://dns.google/resolve?type=A&name="
    )

    private fun dohList(): List<String> = when (dnsMode) {
        1 -> CF.toList()
        2 -> GG.toList()
        3 -> emptyList()
        else -> listOf(CF[0], GG[0], CF[1], GG[1], CF[2], GG[2])
    }

    fun parseUpstream(raw: String): Upstream? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        return try {
            val u = URI(if (t.contains("://")) t else "socks5://$t")
            val sch = (u.scheme ?: "").lowercase()
            val socks = sch.startsWith("socks")
            if (!socks && sch != "http") return null
            val h = u.host ?: return null
            if (u.port <= 0) return null
            var user: String? = null
            var pass: String? = null
            val ui = u.userInfo
            if (ui != null) {
                user = ui.substringBefore(':')
                pass = if (ui.contains(':')) ui.substringAfter(':') else ""
            }
            Upstream(socks, h, u.port, user, pass)
        } catch (e: Exception) {
            null
        }
    }

    fun clearCache() = cache.clear()

    @Synchronized
    fun start(): Int {
        val old = server
        if (old != null && !old.isClosed) return old.localPort
        val ss = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        server = ss
        val t = Thread {
            while (!ss.isClosed) {
                val c = try { ss.accept() } catch (e: Exception) { break }
                pool.execute { handle(c) }
            }
        }
        t.isDaemon = true
        t.start()
        return ss.localPort
    }

    @Synchronized
    fun stop() {
        try { server?.close() } catch (e: Exception) { }
        server = null
        cache.clear()
    }

    // ---------------- request handling ----------------

    private fun readHead(inp: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 32768) {
            val b = inp.read()
            if (b < 0) return null
            sb.append(b.toChar())
            val n = sb.length
            if (n >= 4 && sb[n - 1] == '\n' && sb[n - 2] == '\r' && sb[n - 3] == '\n' && sb[n - 4] == '\r') {
                return sb.substring(0, n - 4)
            }
        }
        return null
    }

    private fun handle(c: Socket) {
        var up: Socket? = null
        try {
            c.soTimeout = 30000
            c.tcpNoDelay = true
            val cin = c.getInputStream()
            val cout = c.getOutputStream()
            val head = readHead(cin) ?: return
            val lines = head.split("\r\n")
            val first = lines[0].split(" ")
            if (first.size < 3) return
            val method = first[0]
            val target = first[1]
            val useSplit = fragment && upstream == null
            val s: Socket
            var tunnel = false
            if (method.equals("CONNECT", ignoreCase = true)) {
                val host = target.substringBeforeLast(':').trim('[', ']')
                val port = target.substringAfterLast(':').toIntOrNull() ?: 443
                s = open(host, port)
                up = s
                cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                cout.flush()
                tunnel = true
            } else {
                val u = URL(target)
                val port = if (u.port == -1) 80 else u.port
                s = open(u.host, port)
                up = s
                val path = if (u.file.isNullOrEmpty()) "/" else u.file
                val sb = StringBuilder()
                sb.append(method).append(' ').append(path).append(' ').append(first[2]).append("\r\n")
                for (i in 1 until lines.size) {
                    val l = lines[i]
                    if (l.isEmpty()) continue
                    val name = l.substringBefore(':').trim().lowercase()
                    if (name == "proxy-connection" || name == "connection") continue
                    sb.append(l).append("\r\n")
                }
                sb.append("Connection: close\r\n\r\n")
                val bytes = sb.toString().toByteArray(Charsets.ISO_8859_1)
                val uo = s.getOutputStream()
                val hostAt = sb.indexOf("Host:")
                if (useSplit && hostAt > 0 && hostAt + 2 < bytes.size) {
                    uo.write(bytes, 0, hostAt + 2)
                    uo.flush()
                    try { Thread.sleep(10) } catch (e: Exception) { }
                    uo.write(bytes, hostAt + 2, bytes.size - hostAt - 2)
                } else {
                    uo.write(bytes)
                }
                uo.flush()
            }
            c.soTimeout = 0
            s.soTimeout = 0
            s.tcpNoDelay = true
            val sIn = s.getInputStream()
            val sOut = s.getOutputStream()
            val split = tunnel && useSplit
            pool.execute { upPipe(cin, sOut, c, s, split) }
            pipe(sIn, cout, c, s)
        } catch (e: Exception) {
            // ignore; sockets closed below
        } finally {
            closeQ(c)
            closeQ(up)
        }
    }

    /** client -> server. For the first TLS record, optionally cut it inside the SNI. */
    private fun upPipe(i: InputStream, o: OutputStream, a: Socket, b: Socket, split: Boolean) {
        try {
            if (split) {
                val buf = ByteArray(16384 + 5)
                var n = i.read(buf, 0, buf.size)
                if (n <= 0) return
                if (buf[0] == 0x16.toByte() && n >= 5) {
                    val need = 5 + (((buf[3].toInt() and 0xff) shl 8) or (buf[4].toInt() and 0xff))
                    while (n < need && need <= buf.size) {
                        val r = i.read(buf, n, need - n)
                        if (r < 0) break
                        n += r
                    }
                    val sni = sniRange(buf, n)
                    val cut = if (sni != null) sni.first + sni.second / 2 else 1
                    if (cut in 1 until n) {
                        o.write(buf, 0, cut)
                        o.flush()
                        try { Thread.sleep(10) } catch (e: Exception) { }
                        o.write(buf, cut, n - cut)
                        o.flush()
                    } else {
                        o.write(buf, 0, n)
                        o.flush()
                    }
                } else {
                    o.write(buf, 0, n)
                    o.flush()
                }
            }
            val buf = ByteArray(16384)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                o.write(buf, 0, n)
                o.flush()
            }
        } catch (e: Exception) {
        } finally {
            closeQ(a)
            closeQ(b)
        }
    }

    private fun u16(d: ByteArray, i: Int): Int = ((d[i].toInt() and 0xff) shl 8) or (d[i + 1].toInt() and 0xff)

    /** Returns (offset, length) of the host name inside a TLS ClientHello, or null. */
    private fun sniRange(d: ByteArray, n: Int): Pair<Int, Int>? {
        try {
            if (n < 48 || d[0] != 0x16.toByte() || d[5] != 1.toByte()) return null
            var p = 43
            p += 1 + (d[p].toInt() and 0xff)
            p += 2 + u16(d, p)
            p += 1 + (d[p].toInt() and 0xff)
            val extEnd = p + 2 + u16(d, p)
            p += 2
            while (p + 4 <= extEnd && p + 4 <= n) {
                val t = u16(d, p)
                val l = u16(d, p + 2)
                p += 4
                if (t == 0) {
                    val nl = u16(d, p + 3)
                    if (p + 5 + nl <= n) return Pair(p + 5, nl)
                    return null
                }
                p += l
            }
        } catch (e: Exception) {
        }
        return null
    }

    private fun pipe(i: InputStream, o: OutputStream, a: Socket, b: Socket) {
        val buf = ByteArray(16384)
        try {
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                o.write(buf, 0, n)
                o.flush()
            }
        } catch (e: Exception) {
        } finally {
            closeQ(a)
            closeQ(b)
        }
    }

    private fun closeQ(s: Socket?) {
        try { s?.close() } catch (e: Exception) { }
    }

    // ---------------- outgoing connections ----------------

    private fun open(host: String, port: Int): Socket {
        val upx = upstream
        if (upx != null) return openVia(upx, host, port)
        return direct(host, port)
    }

    private fun direct(host: String, port: Int): Socket {
        val addrs = resolve(host)
        var last: Exception? = null
        for (a in addrs) {
            val s = Socket()
            try {
                s.connect(InetSocketAddress(a, port), 10000)
                return s
            } catch (e: Exception) {
                last = e
                closeQ(s)
            }
        }
        throw IOException("connect failed: $host", last)
    }

    private fun openVia(up: Upstream, host: String, port: Int): Socket {
        val s = direct(up.host, up.port)
        try {
            s.soTimeout = 15000
            s.tcpNoDelay = true
            val o = s.getOutputStream()
            val i = DataInputStream(s.getInputStream())
            if (up.socks) {
                val hasAuth = up.user != null
                o.write(if (hasAuth) byteArrayOf(5, 2, 0, 2) else byteArrayOf(5, 1, 0))
                o.flush()
                val r = ByteArray(2)
                i.readFully(r)
                if (r[0].toInt() != 5) throw IOException("bad socks reply")
                if (r[1].toInt() == 2) {
                    val u = (up.user ?: "").toByteArray()
                    val p = (up.pass ?: "").toByteArray()
                    val m = ByteArray(3 + u.size + p.size)
                    m[0] = 1
                    m[1] = u.size.toByte()
                    System.arraycopy(u, 0, m, 2, u.size)
                    m[2 + u.size] = p.size.toByte()
                    System.arraycopy(p, 0, m, 3 + u.size, p.size)
                    o.write(m)
                    o.flush()
                    val ar = ByteArray(2)
                    i.readFully(ar)
                    if (ar[1].toInt() != 0) throw IOException("socks auth failed")
                } else if (r[1].toInt() != 0) {
                    throw IOException("socks method refused")
                }
                val hb = host.toByteArray()
                val q = ByteArray(7 + hb.size)
                q[0] = 5; q[1] = 1; q[2] = 0; q[3] = 3
                q[4] = hb.size.toByte()
                System.arraycopy(hb, 0, q, 5, hb.size)
                q[5 + hb.size] = (port shr 8).toByte()
                q[6 + hb.size] = (port and 0xff).toByte()
                o.write(q)
                o.flush()
                val h = ByteArray(4)
                i.readFully(h)
                if (h[1].toInt() != 0) throw IOException("socks connect failed: ${h[1]}")
                val skip = when (h[3].toInt()) {
                    1 -> 4 + 2
                    4 -> 16 + 2
                    else -> (i.readUnsignedByte()) + 2
                }
                i.skipBytes(skip)
            } else {
                val sb = StringBuilder()
                sb.append("CONNECT ").append(host).append(':').append(port).append(" HTTP/1.1\r\n")
                sb.append("Host: ").append(host).append(':').append(port).append("\r\n")
                if (up.user != null) {
                    val cred = Base64.encodeToString(
                        "${up.user}:${up.pass ?: ""}".toByteArray(), Base64.NO_WRAP
                    )
                    sb.append("Proxy-Authorization: Basic ").append(cred).append("\r\n")
                }
                sb.append("\r\n")
                o.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                o.flush()
                val resp = readHead(i) ?: throw IOException("proxy closed")
                val code = resp.lineSequence().first().split(" ").getOrNull(1)
                if (code != "200") throw IOException("proxy refused: $code")
            }
            s.soTimeout = 0
            return s
        } catch (e: Exception) {
            closeQ(s)
            throw e
        }
    }

    // ---------------- DNS over HTTPS ----------------

    private fun isLiteral(h: String): Boolean =
        h.contains(':') || h.all { it.isDigit() || it == '.' }

    private fun resolve(host: String): List<InetAddress> {
        if (isLiteral(host)) return listOf(InetAddress.getByName(host))
        val key = host.lowercase()
        val now = System.currentTimeMillis()
        val hit = cache[key]
        if (hit != null && hit.exp > now) return hit.addrs
        var res: List<InetAddress> = emptyList()
        for (base in dohList()) {
            res = try { doh(base, key) } catch (e: Exception) { emptyList() }
            if (res.isNotEmpty()) break
        }
        if (res.isEmpty()) {
            res = InetAddress.getAllByName(host).toList()
            cache[key] = Entry(res, now + 30000)
        }
        return res
    }

    private fun doh(base: String, name: String): List<InetAddress> {
        val conn = URL(base + name).openConnection() as HttpsURLConnection
        conn.connectTimeout = 4000
        conn.readTimeout = 4000
        conn.setRequestProperty("Accept", "application/dns-json")
        try {
            if (conn.responseCode != 200) return emptyList()
            val txt = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(txt).optJSONArray("Answer") ?: return emptyList()
            val out = ArrayList<InetAddress>()
            var ttl = 300
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optInt("type") == 1) {
                    out.add(InetAddress.getByName(o.getString("data")))
                    ttl = minOf(ttl, o.optInt("TTL", 300))
                }
            }
            if (out.isNotEmpty()) {
                cache[name] = Entry(out, System.currentTimeMillis() + maxOf(ttl, 30) * 1000L)
            }
            return out
        } finally {
            conn.disconnect()
        }
    }

    // ---------------- diagnostics ----------------

    /** Blocking; call from a background thread. */
    fun test(): String {
        val sb = StringBuilder()
        val probe = "example.com"
        val all = linkedMapOf(
            "Cloudflare" to CF[0], "Cloudflare 2" to CF[1], "Google" to GG[0], "Google 2" to GG[1]
        )
        for ((n, base) in all) {
            val t0 = System.currentTimeMillis()
            val ok = try { doh(base, probe).isNotEmpty() } catch (e: Exception) { false }
            sb.append("DoH ").append(n).append(": ")
                .append(if (ok) "OK (${System.currentTimeMillis() - t0} ms)" else "FAIL").append('\n')
        }
        val sys = try { InetAddress.getAllByName(probe).isNotEmpty() } catch (e: Exception) { false }
        sb.append("System DNS: ").append(if (sys) "OK" else "FAIL").append('\n')
        val up = upstream
        if (up == null) {
            sb.append("Custom proxy: not set\n")
        } else {
            val t0 = System.currentTimeMillis()
            val ok = try { openVia(up, probe, 80).close(); true } catch (e: Exception) { false }
            sb.append("Custom proxy ${up.host}:${up.port}: ")
                .append(if (ok) "OK (${System.currentTimeMillis() - t0} ms)" else "FAIL").append('\n')
        }
        return sb.toString().trim()
    }
}
