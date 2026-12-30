package com.moneymind.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategorySuggestionUtilsTest {

    @Test
    fun suggestsMalaysianAndCommonExpenseCategories() {
        assertEquals("Transportation", CategorySuggestionUtils.suggestCategory("Grab ride to campus", "expense"))
        assertEquals("Transportation", CategorySuggestionUtils.suggestCategory("Shell RON95", "expense"))
        assertEquals("Food & Dining", CategorySuggestionUtils.suggestCategory("McDonald's Dinner", "expense"))
        assertEquals("Food & Dining", CategorySuggestionUtils.suggestCategory("Starbucks Latte", "expense"))
        assertEquals("Entertainment", CategorySuggestionUtils.suggestCategory("Netflix Monthly", "expense"))
        assertEquals("Bills & Utilities", CategorySuggestionUtils.suggestCategory("TNB Electricity", "expense"))
        assertEquals("Bills & Utilities", CategorySuggestionUtils.suggestCategory("Unifi Home Fibre", "expense"))
        assertEquals("Shopping", CategorySuggestionUtils.suggestCategory("Grocery at Jaya Grocer", "expense"))
        assertEquals("Education", CategorySuggestionUtils.suggestCategory("UPSI Tuition Fee", "expense"))
        assertEquals("Healthcare", CategorySuggestionUtils.suggestCategory("Klinik Mediviron", "expense"))
    }

    @Test
    fun suggestsIncomeCategories() {
        assertEquals("Salary", CategorySuggestionUtils.suggestCategory("Monthly Salary", "income"))
        assertEquals("Scholarship", CategorySuggestionUtils.suggestCategory("JPA Scholarship", "income"))
        assertEquals("Allowance", CategorySuggestionUtils.suggestCategory("Monthly Allowance", "income"))
    }

    @Test
    fun returnsNullForUnknownOrBlankTitles() {
        assertNull(CategorySuggestionUtils.suggestCategory("", "expense"))
        assertNull(CategorySuggestionUtils.suggestCategory("Miscellaneous XYZ", "expense"))
    }
}
