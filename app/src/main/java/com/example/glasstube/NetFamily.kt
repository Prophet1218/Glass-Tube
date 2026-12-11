package com.example.glasstube

import android.content.Context
import okhttp3.Dns
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * YouTube's "Sign in to confirm that you're not a bot" block is per address AND per address
 * family: when the phone is blocked over IPv6 it often still works over IPv4 (and the other way
 * round). All of Lucent's traffic (the extractor and the video itself, which must come from the
 * same address) goes through this resolver, so switching the family moves everything at once.
 */
object NetFamily : Dns {
    const val SYSTEM = 0
    const val IPV4 = 1
    const val IPV6 = 2

    @Volatile
    var mode = SYSTEM
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        prefs = ctx.getSharedPreferences("network", Context.MODE_PRIVATE)
        mode = prefs?.getInt("family", SYSTEM) ?: SYSTEM
    }

    /** After a bot-check block: the next family to try (IPv4, then IPv6). */
    fun next(): Int = if (mode == IPV4) IPV6 else IPV4

    fun set(m: Int) {
        mode = m
        prefs?.edit()?.putInt("family", m)?.apply()
        // drop open connections, so the next request really goes the new way
        NetDownloader.instance.client.connectionPool.evictAll()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val all = Dns.SYSTEM.lookup(hostname)
        val m = mode
        if (m == SYSTEM) return all
        val v4 = all.filterIsInstance<Inet4Address>()
        val v6 = all.filterIsInstance<Inet6Address>()
        // only the chosen family when the host has it, so it can't silently fall back to the
        // blocked one; otherwise whatever there is
        val pick = if (m == IPV4) v4 else v6
        return pick.ifEmpty { all }
    }
}
