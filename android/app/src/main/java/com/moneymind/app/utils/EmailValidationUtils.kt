package com.moneymind.app.utils

data class EmailValidationResult(
    val isValid: Boolean,
    val normalizedEmail: String = "",
    val errorMessage: String? = null
)

/**
 * Validates email syntax and checks that the domain ends with a recognized IANA TLD
 * (or common country/organizational second-level domain) while rejecting obvious typos
 * such as .cok, .con, .cpm, .coom.
 *
 * Note: Domain/TLD validation catches syntax and domain-ending typos locally before
 * calling Firebase Authentication; actual mailbox ownership is verified via Firebase
 * Email Verification.
 */
object EmailValidationUtils {

    private const val GENERIC_DOMAIN_ERROR =
        "Please enter a valid email address. Check your email domain and try again."

    private val EMAIL_SYNTAX_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+$"
    )

    private val BLOCKED_TYPO_TLDS = setOf(
        "cok", "con", "cpm", "coom", "comm", "vom", "ocm", "xom",
        "cm", "orgg", "nett", "eddu", "gvo", "myy"
    )

    private val BLOCKED_TYPO_DOMAINS = setOf(
        "gmial.com", "gmal.com", "gamil.com", "gnail.com", "gmai.com",
        "yaho.com", "yahooo.com", "yhoo.com",
        "hotmal.com", "hotmai.com", "outlok.com", "outloo.com"
    )

    // Recognized IANA gTLDs and ccTLDs covering global, privacy, regional, and org domains
    private val VALID_TLDS = setOf(
        // Generic & sponsored TLDs
        "com", "net", "org", "edu", "gov", "mil", "int", "info", "biz", "name", "pro",
        "aero", "coop", "museum", "jobs", "mobi", "travel", "tel", "cat", "asia", "post",
        // Modern common gTLDs
        "app", "dev", "io", "ai", "co", "me", "tv", "cc", "ws", "xyz", "online", "site",
        "tech", "store", "cloud", "email", "mail", "club", "life", "world", "space",
        "digital", "studio", "agency", "solutions", "services", "network", "systems",
        "finance", "money", "fund", "bank", "academy", "school", "university",
        // Country-code TLDs (ccTLDs)
        "my", "sg", "id", "th", "ph", "vn", "bn", "kh", "la", "mm",
        "uk", "us", "ca", "au", "nz", "ie",
        "cn", "hk", "tw", "mo", "jp", "kr", "in", "pk", "bd", "lk",
        "de", "fr", "it", "es", "pt", "nl", "be", "ch", "at", "se", "no", "dk", "fi",
        "pl", "cz", "sk", "hu", "ro", "bg", "gr", "tr", "ru", "ua", "by",
        "br", "ar", "cl", "co", "mx", "pe", "za", "ng", "ke", "eg", "ae", "sa", "qa", "il"
    )

    fun validate(rawEmail: String): EmailValidationResult {
        val email = rawEmail.replace("\n", "").replace("\r", "").trim().lowercase()
        if (email.isBlank() || !EMAIL_SYNTAX_REGEX.matches(email)) {
            return EmailValidationResult(
                isValid = false,
                normalizedEmail = email,
                errorMessage = GENERIC_DOMAIN_ERROR
            )
        }

        val parts = email.split("@")
        if (parts.size != 2) {
            return EmailValidationResult(false, email, GENERIC_DOMAIN_ERROR)
        }

        val local = parts[0]
        val domain = parts[1]
        if (local.startsWith(".") || local.endsWith(".") || local.contains("..")) {
            return EmailValidationResult(false, email, GENERIC_DOMAIN_ERROR)
        }

        val labels = domain.split(".")
        if (labels.size < 2 || labels.any { it.isBlank() || it.startsWith("-") || it.endsWith("-") }) {
            return EmailValidationResult(false, email, GENERIC_DOMAIN_ERROR)
        }

        if (domain in BLOCKED_TYPO_DOMAINS) {
            return EmailValidationResult(false, email, GENERIC_DOMAIN_ERROR)
        }

        val tld = labels.last()
        if (tld in BLOCKED_TYPO_TLDS || tld !in VALID_TLDS) {
            return EmailValidationResult(false, email, GENERIC_DOMAIN_ERROR)
        }

        return EmailValidationResult(isValid = true, normalizedEmail = email)
    }
}
