package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.PortalAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortalAuthTest {
    private val jwt = "aaa.bbb_c-d.eee"

    @Test fun plain_link() =
        assertEquals(jwt, PortalAuth.extractLoginToken("https://portal.eg-austria.at/login?token=$jwt"))

    @Test fun link_in_text() =
        assertEquals(jwt, PortalAuth.extractLoginToken("Hier anmelden: https://portal.eg-austria.at/login?token=$jwt&x=1 Danke"))

    @Test fun wrapped_safelink() =
        assertEquals(jwt, PortalAuth.extractLoginToken(
            "https://eur01.safelinks.protection.outlook.com/?url=https%3A%2F%2Fportal.eg-austria.at%2Flogin%3Ftoken%3D$jwt&data=x"))

    @Test fun not_a_link() {
        assertNull(PortalAuth.extractLoginToken("Einkaufsliste: Milch"))
        assertNull(PortalAuth.extractLoginToken(null))
        assertNull(PortalAuth.extractLoginToken("https://portal.eg-austria.at/home"))
    }

    @Test fun first_url_and_safe_description() {
        val shared = "Anmelden bei EG Austria: https://click.example.com/ls/click?upn=abc123&x=1."
        assertEquals("https://click.example.com/ls/click?upn=abc123&x=1", PortalAuth.firstUrl(shared))
        assertEquals("https://click.example.com/ls/click", PortalAuth.describe(shared))
        assertEquals("https://portal.eg-austria.at/login", PortalAuth.describe("https://portal.eg-austria.at/login?token=$jwt"))
        assertNull(PortalAuth.firstUrl("kein Link"))
    }

    @Test fun cookie_header() {
        assertEquals("portal.jwtToken" to "abc.def", PortalAuth.parseCookie("portal.jwtToken=abc.def; Path=/; HttpOnly; Secure"))
        assertNull(PortalAuth.parseCookie("portal.jwtToken=; Max-Age=0"))
    }
}
