package com.handlehunt.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ProfileRulesTest {
    private val site = Site("Example", "https://example.com/u/{username}", "status_code", null)
    private val target = ProfileRules.profileUrl(site, "sample")
    @Test fun encoding() {
        val handle = "a/b?#&+é"
        val url = ProfileRules.profileUrl(site, handle)
        assertEquals("example.com", url.host)
        assertEquals(handle, url.pathSegments.last())
        assertNull(url.query)
        val query = Site("Query", "https://example.com/user?id={username}", "message", "Missing")
        assertEquals(handle, ProfileRules.profileUrl(query, handle).queryParameter("id"))
    }
    @Test fun rejectDotAndControl() {
        assertNotNull(ProfileRules.validate(".."))
        assertNotNull(ProfileRules.validate("a\nb"))
        assertNull(ProfileRules.validate("valid_user"))
    }
    @Test fun statusAndBlock() {
        assertEquals(Status.FOUND, ProfileRules.classify(site, target, "sample", Page(200,target,"<title>Sample</title>")).status)
        assertEquals(Status.NOT_FOUND, ProfileRules.classify(site, target, "sample", Page(404,target,"")).status)
        for (code in listOf(401,403,429,503)) assertEquals(Status.UNKNOWN,
            ProfileRules.classify(site,target,"sample",Page(code,target,"")).status)
        assertEquals(Status.UNKNOWN, ProfileRules.classify(site,target,"sample",Page(200,target,"verify you are human")).status)
        assertEquals(Status.UNKNOWN, ProfileRules.classify(site,target,"sample",Page(200,"https://example.com/login".toHttpUrl(),"")).status)
    }
    @Test fun messageAndTruncated() {
        val m = site.copy(check="message", errorMsg="No such user")
        assertEquals(Status.NOT_FOUND, ProfileRules.classify(m,target,"sample",Page(200,target,"NO SUCH USER")).status)
        assertEquals(Status.UNKNOWN, ProfileRules.classify(m,target,"sample",Page(200,target,"partial",truncated=true)).status)
        assertEquals(Status.UNKNOWN, ProfileRules.classify(m,target,"sample",Page(200,target,"",challenged=true)).status)
    }
    @Test fun genericSocialShell() {
        val m = site.copy(name="Instagram")
        assertEquals(Status.UNKNOWN, ProfileRules.classify(m,target,"sample",Page(200,target,"<title>Instagram</title>")).status)
        assertEquals(Status.FOUND, ProfileRules.classify(m,target,"sample",Page(200,target,"<title>Someone (@sample)</title>")).status)
    }
}
