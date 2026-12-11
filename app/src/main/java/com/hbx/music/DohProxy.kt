package com.hbx.music

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * Tiny local proxy (127.0.0.1 only) used by the private browser.
 * It resolves every hostname through DNS-over-HTTPS (Cloudflare, then Google),
 * so SIM / ISP DNS blocking and DNS hijack pages do not affect the browser.
 * HTTPS traffic is only tunnelled (CONNECT), never decrypted.
 */
object DohProxy {

    private class Entry(val addrs: List<InetAddress>, val exp: Long)

    @Volatile private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val cache = ConcurrentHashMap<String, Entry>()

    private val DOH = arrayOf(
        "https://1.1.1.1/dns-query?type=A&name=",
        "https://8.8.8.8/resolve?type=A&name=",
        "https://1.0.0.1/dns-query?type=A&name=",
        "https://8.8.4.4/resolve?type=A&name="
    )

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
            val s: Socket
            if (method.equals("CONNECT", ignoreCase = true)) {
                val host = target.substringBeforeLast(':').trim('[', ']')
                val port = target.substringAfterLast(':').toIntOrNull() ?: 443
                s = open(host, port)
                up = s
                cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                cout.flush()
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
                val uo = s.getOutputStream()
                uo.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                uo.flush()
            }
            c.soTimeout = 0
            s.soTimeout = 0
            s.tcpNoDelay = true
            val sIn = s.getInputStream()
            val sOut = s.getOutputStream()
            pool.execute { pipe(cin, sOut, c, s) }
            pipe(sIn, cout, c, s)
        } catch (e: Exception) {
            // ignore; sockets closed below
        } finally {
            closeQ(c)
            closeQ(up)
        }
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

    private fun open(host: String, port: Int): Socket {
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
        for (base in DOH) {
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
}
