package com.moneymind.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailValidationUtilsTest {

    @Test
    fun acceptsValidGlobalPrivacyRegionalAndOrgEmails() {
        val validEmails = listOf(
            "student@gmail.com",
            "user@googlemail.com",
            "user@outlook.my",
            "user@yahoo.com.my",
            "user@icloud.com",
            "privacy@proton.me",
            "privacy@protonmail.com",
            "user@tuta.com",
            "user@tm.net.my",
            "user@qq.com",
            "user@163.com",
            "user@yandex.ru",
            "user@naver.com",
            "user@docomo.ne.jp",
            "user@web.de",
            "student@siswa.upsi.edu.my",
            "teacher@moe-dl.edu.my",
            "officer@agency.gov.my",
            "member@organization.org",
            "custom@my-startup.io"
        )
        validEmails.forEach { email ->
            assertTrue("Expected valid email: $email", EmailValidationUtils.validate(email).isValid)
        }
    }

    @Test
    fun rejectsObviousTypoTldsAndDomains() {
        val invalidEmails = listOf(
            "abc@aixnw19.cok",
            "example@gmail.cok",
            "example@gmail.con",
            "example@gmail.cpm",
            "example@gmail.coom",
            "example@gmial.com",
            "example@yaho.com",
            "bad-email",
            "@gmail.com",
            "user@.com",
            "user@domain..com",
            "user@-domain.com"
        )
        invalidEmails.forEach { email ->
            assertFalse("Expected invalid email: $email", EmailValidationUtils.validate(email).isValid)
        }
    }
}
