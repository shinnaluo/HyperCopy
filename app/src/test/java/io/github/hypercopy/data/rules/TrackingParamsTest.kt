package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 洗参数的两条底线：只删公认的营销参数，签过名的链接一个都别碰。
 */
class TrackingParamsTest {

    @Test
    fun stripsUtmFamily() {
        assertEquals(
            "https://a.com/p?id=2",
            stripTrackingParams("https://a.com/p?utm_source=x&id=2&utm_medium=y"),
        )
    }

    @Test
    fun stripsNewlyAddedShareParams() {
        assertEquals(
            "https://youtu.be/x?t=3",
            stripTrackingParams("https://youtu.be/x?si=abc&t=3"),
        )
    }

    @Test
    fun signedLinkIsLeftAlone() {
        // 签名是对整串参数算的，删一个 utm 都会让服务端判成「链接被改过」
        val url = "https://pan.example.com/s/1?uk=88&sign=9f2c&utm_source=wx"
        assertEquals(url, stripTrackingParams(url))
    }

    @Test
    fun signatureKeyIsCaseInsensitive() {
        val url = "https://a.com/f?X-Amz-Signature=abc&utm_source=x"
        assertEquals(url, stripTrackingParams(url))
    }

    @Test
    fun keepsFragmentWhenQueryGoesAway() {
        assertEquals(
            "https://a.com/p#part",
            stripTrackingParams("https://a.com/p?utm_source=x&utm_campaign=y#part"),
        )
    }

    @Test
    fun urlWithoutQueryIsUntouched() {
        val url = "https://a.com/p"
        assertEquals(url, stripTrackingParams(url))
    }

    @Test
    fun uppercasedKeysAreRecognized() {
        assertEquals(
            "https://a.com/p?id=1",
            stripTrackingParams("https://a.com/p?UTM_Source=x&id=1"),
        )
    }

    @Test
    fun keepsHashWhenQueryHasNothingToStrip() {
        val url = "https://a.com/p?id=1#frag"
        assertEquals(url, stripTrackingParams(url))
    }
}
