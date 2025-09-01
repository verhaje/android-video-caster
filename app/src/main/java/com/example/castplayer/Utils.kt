package com.example.castplayer

import java.net.InetAddress
import java.net.NetworkInterface

object Utils {
    /**
     * Returns the local IP address of the device (IPv4, not loopback).
     */
    fun getLocalIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            for (intf in interfaces) {
                val addrs = intf.inetAddresses
                for (addr in addrs) {
                    if (!addr.isLoopbackAddress && addr is InetAddress) {
                        val ip = addr.hostAddress
                        // Only return IPv4 address
                        if (ip.indexOf(':') < 0) {
                            return ip
                        }
                    }
                }
            }
        } catch (ex: Exception) {
            // Ignore
        }
        return null
    }
}
