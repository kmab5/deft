package com.kmab.deft.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackUrlTest {
    @Test fun bugReportCarriesProductTypeSourceVersionAndAndroidRelease() {
        assertEquals(
            "https://kmab5.github.io/kmab-feedback/?product=deft&type=bug&source=android" +
                "&version=1.1.0-2&ctx_android=16",
            feedbackUrl(FeedbackType.Bug, "1.1.0-2", "16"),
        )
    }

    @Test fun eachActionSendsItsOwnType() {
        assertEquals(listOf("bug", "idea", "other"), FeedbackType.entries.map { it.query })
        assertEquals(
            listOf("report a bug", "suggest an idea", "other feedback"),
            FeedbackType.entries.map { it.label },
        )
        FeedbackType.entries.forEach { type ->
            assertTrue(feedbackUrl(type, "1.1.0", "15").contains("&type=${type.query}&"))
        }
    }

    @Test fun valuesAreEncodedSoTheyCannotAddParameters() {
        val url = feedbackUrl(FeedbackType.Idea, "1.1.0 beta+3&type=bug", "16 (QPR1)#x")
        assertTrue(url.endsWith("&version=1.1.0%20beta%2B3%26type%3Dbug&ctx_android=16%20%28QPR1%29%23x"))
        assertEquals(5, url.substringAfter('?').split('&').size)
        assertFalse(url.contains(' '))
    }

    @Test fun onlyTheFiveAgreedParametersAreSent() {
        val names =
            feedbackUrl(FeedbackType.Other, "1.1.0", "16")
                .substringAfter('?')
                .split('&')
                .map { it.substringBefore('=') }
        assertEquals(listOf("product", "type", "source", "version", "ctx_android"), names)
    }
}
