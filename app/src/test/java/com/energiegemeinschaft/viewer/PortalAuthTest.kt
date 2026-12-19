package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.data.PortalAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortalAuthTest {
    private val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4In0.c2lnbmF0dXJl_x-1"

    @Test fun plain_link() =
        assertEquals(jwt, PortalAuth.extractLoginToken("https://portal.eg-austria.at/login?token=$jwt"))

    @Test fun link_in_text() =
        assertEquals(jwt, PortalAuth.extractLoginToken("Hier anmelden: https://portal.eg-austria.at/login?token=$jwt&x=1 Danke"))

    @Test fun wrapped_safelink() =
        assertEquals(jwt, PortalAuth.extractLoginToken(
            "https://eur01.safelinks.protection.outlook.com/?url=https%3A%2F%2Fportal.eg-austria.at%2Flogin%3Ftoken%3D$jwt&data=x"))

    @Test fun opaque_token_and_encoded_chars() {
        assertEquals("Ab3_xY9-kLmN0pQrS7tU", PortalAuth.extractLoginToken("https://portal.eg-austria.at/login?token=Ab3_xY9-kLmN0pQrS7tU"))
        assertEquals("abc+def/ghi=jkl0123456", PortalAuth.extractLoginToken("https://portal.eg-austria.at/login?loginHint=a%40b.at&token=abc%2Bdef%2Fghi%3Djkl0123456#x"))
        assertNull(PortalAuth.extractLoginToken("https://tracker.example.com/click?token=abcdefghijklmnopqrstuvwxyz"))
    }

    @Test fun token_in_fragment() {
        assertEquals("Ab3_xY9-kLmN0pQrS7tU", PortalAuth.extractLoginToken("https://portal.eg-austria.at/login#t=Ab3_xY9-kLmN0pQrS7tU"))
        assertEquals("Ab3_xY9-kLmN0pQrS7tU", PortalAuth.extractLoginToken("Hier anmelden: https://portal.eg-austria.at/login?login_hint=a%40b.at#x=1&t=Ab3_xY9-kLmN0pQrS7tU\nDanke"))
        assertEquals("abc/def=ghijklmnop12", PortalAuth.extractLoginToken("https%3A%2F%2Fportal.eg-austria.at%2Flogin%23t%3Dabc%252Fdef%253Dghijklmnop12"))
        assertNull(PortalAuth.extractLoginToken("https://portal.eg-austria.at/login#tab=abcdefghijklmnopqrstuvwxyz"))
    }

    @Test fun link_in_html() =
        assertEquals(jwt, PortalAuth.extractLoginToken(
            "<meta http-equiv=\"refresh\" content=\"0;url=https://portal.eg-austria.at/login?token=$jwt\">"))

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
