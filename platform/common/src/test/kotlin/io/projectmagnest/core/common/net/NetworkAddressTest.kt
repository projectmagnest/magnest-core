package io.projectmagnest.core.common.net

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class NetworkAddressTest {
    @Test
    fun `an IPv4 address counts attempts on its own`() {
        NetworkAddress.parse("192.168.1.20")!!.attemptKey() shouldBe "192.168.1.20"
    }

    @Test
    fun `IPv6 addresses of one 64 bit network count as one`() {
        val first = NetworkAddress.parse("2001:db8:1:2:aaaa::1")!!.attemptKey()
        val second = NetworkAddress.parse("[2001:db8:1:2:ffff::9]")!!.attemptKey()

        first shouldBe second
        first shouldBe "2001:db8:1:2:0:0:0:0/64"
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "localhost", "example.com", "1.2.3", "not an address"])
    fun `does not accept host names or garbage`(text: String) {
        NetworkAddress.parse(text).shouldBeNull()
    }

    @ParameterizedTest
    @CsvSource(
        "10.0.0.0/8, 10.20.30.40, true",
        "10.0.0.0/8, 11.0.0.1, false",
        "172.16.0.0/12, 172.31.255.255, true",
        "172.16.0.0/12, 172.32.0.1, false",
        "192.168.1.5, 192.168.1.5, true",
        "192.168.1.5, 192.168.1.6, false",
        "fd00::/8, fd12:3456::1, true",
        "fd00::/8, fe80::1, false",
        "10.0.0.0/8, ::1, false",
        "0.0.0.0/0, 8.8.8.8, true",
    )
    fun `matches addresses against ranges`(
        range: String,
        address: String,
        expected: Boolean,
    ) {
        AddressRange.parse(range).contains(NetworkAddress.parse(address)!!) shouldBe expected
    }

    @ParameterizedTest
    @ValueSource(strings = ["proxy.local", "10.0.0.0/33", "10.0.0.0/x", "1.2.3.4/8/9"])
    fun `refuses invalid ranges`(text: String) {
        shouldThrow<IllegalArgumentException> { AddressRange.parse(text) }
    }
}
