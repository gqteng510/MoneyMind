package com.moneymind.app.utils

/**
 * Rule-based smart category suggestion for transaction titles,
 * tailored for Malaysian merchants, student/young-adult spending, and common income sources.
 */
object CategorySuggestionUtils {

    private val EXPENSE_RULES: List<Pair<String, List<String>>> = listOf(
        "Transportation" to listOf(
            "grab", "grabcar", "indrive", "maxim", "uber",
            "shell", "petronas", "petron", "caltex", "bhp", "petrol", "fuel", "diesel",
            "tng", "touch n go", "touch 'n go", "rfid", "smarttag", "toll",
            "lrt", "mrt", "ktm", "monorail", "rapidkl", "myrapid", "erl", "klia",
            "bus", "bas", "train", "flight", "airasia", "parking", "car wash", "service car"
        ),
        "Food & Dining" to listOf(
            "mcdonald", "mcd", "kfc", "burger king", "texas chicken", "marrybrown", "a&w",
            "starbucks", "zus", "tealive", "chatime", "mixue", "chagee", "oldtown", "kopitiam",
            "mamak", "nasi", "roti", "mee", "laksa", "satay", "ramen", "sushi", "pizza",
            "dominos", "secret recipe", "familymart", "foodpanda", "grabfood", "shopeefood",
            "lunch", "dinner", "breakfast", "supper", "cafe", "coffee", "restaurant", "bakery"
        ),
        "Entertainment" to listOf(
            "netflix", "spotify", "disney", "youtube", "hbo", "viu", "iqiyi",
            "cinema", "gsc", "tgv", "mbo", "movie", "concert", "karaoke",
            "steam", "playstation", "ps5", "xbox", "nintendo", "valorant", "mlbb", "game", "bowling"
        ),
        "Bills & Utilities" to listOf(
            "tnb", "tenaga", "unifi", "time", "maxis", "celcom", "digi", "celcomdigi",
            "umobile", "u mobile", "yes 4g", "yes 5g", "astro",
            "syabas", "air selangor", "saj", "indah water", "iwk",
            "electricity", "electric", "water bill", "internet", "wifi", "broadband", "topup", "prepaid", "postpaid", "bill"
        ),
        "Education" to listOf(
            "tuition", "yuran", "upsi", "uitm", "um", "ukm", "upm", "utm", "usm",
            "ptptn", "book", "textbook", "course", "udemy", "coursera", "exam",
            "stationery", "popular", "mph", "printing", "photostat", "assignment", "lab"
        ),
        "Healthcare" to listOf(
            "clinic", "klinik", "hospital", "pharmacy", "farmasi", "caring", "big pharmacy",
            "doctor", "dentist", "dental", "medicine", "ubat", "vitamin", "medical", "checkup", "optical"
        ),
        "Housing" to listOf(
            "rent", "sewa", "rental", "condo", "apartment", "hostel", "kolej", "dorm",
            "room", "bilik", "maintenance fee", "mortgage", "deposit"
        ),
        "Shopping" to listOf(
            "grocery", "groceries", "jaya grocer", "village grocer", "lotus", "tesco",
            "mydin", "aeon", "giant", "econsave", "nskmart", "99 speedmart", "speedmart", "kk mart", "7-eleven", "7e",
            "mr diy", "mr.diy", "watson", "watsons", "guardian", "shopee", "lazada", "tiktok shop",
            "uniqlo", "h&m", "padini", "ikea", "daiso", "supermarket", "mall", "shopping"
        )
    )

    private val INCOME_RULES: List<Pair<String, List<String>>> = listOf(
        "Salary" to listOf("salary", "gaji", "payroll", "paycheck", "wage"),
        "Allowance" to listOf("allowance", "elaun", "pocket money", "duit belanja", "parents", "mom", "dad"),
        "Scholarship" to listOf("scholarship", "biasiswa", "jpa", "mara", "ptptn", "grant", "bursary", "stipend"),
        "Freelance" to listOf("freelance", "upwork", "fiverr", "commission", "side job", "part time", "part-time", "tutor"),
        "Investment" to listOf("investment", "dividend", "dividen", "asb", "tabung haji", "stock", "crypto", "interest", "profit"),
        "Bonus" to listOf("bonus", "angpow", "angpao", "duit raya", "gift", "reward", "cashback", "refund")
    )

    fun suggestCategory(title: String, type: String): String? {
        val clean = title.trim().lowercase()
        if (clean.length < 2) return null

        val rules = if (type.equals("income", ignoreCase = true)) INCOME_RULES else EXPENSE_RULES
        for ((category, keywords) in rules) {
            for (kw in keywords) {
                if (containsKeyword(clean, kw)) {
                    return category
                }
            }
        }
        return null
    }

    private fun containsKeyword(text: String, keyword: String): Boolean {
        if (keyword.length <= 3 && !keyword.contains(" ")) {
            // Short abbreviations like "tng", "tnb", "mcd", "um" should match word boundaries
            val regex = Regex("\\b${Regex.escape(keyword)}\\b")
            return regex.containsMatchIn(text)
        }
        return text.contains(keyword)
    }
}
