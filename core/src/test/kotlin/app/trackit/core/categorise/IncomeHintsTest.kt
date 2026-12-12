package app.trackit.core.categorise

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IncomeHintsTest {
    @Test fun salaryWordingIsSpotted() {
        assertTrue(IncomeHints.looksLikeSalary("INR 85,000.00 deposited in HDFC Bank A/c XX4410 for NEFT Cr-CITI0000001-ACME TECHNOLOGIES PVT LTD-SALARY DEC"))
        assertTrue(IncomeHints.looksLikeSalary("Rs 52000 credited to a/c XX1234 by SAL CR SAMPLE CORP"))
        assertTrue(IncomeHints.looksLikeSalary("Your account is credited with payroll from Sample Employer"))
    }

    @Test fun otherCreditsAreNot() {
        assertFalse(IncomeHints.looksLikeSalary("INR 5000.00 credited A/c no. XX4567 UPI/P2A/434512341175/SITA M"))
        assertFalse(IncomeHints.looksLikeSalary("Refund of Rs 499 from SALSA STORES credited"))
    }
}

class CategoryLooksTest {
    @Test fun guessesFromNames() {
        kotlin.test.assertEquals("food", CategoryLooks.guess("Food and drinks").icon)
        kotlin.test.assertEquals("cart", CategoryLooks.guess("GROCERIES").icon)
        kotlin.test.assertEquals("spark", CategoryLooks.guess("AI").icon)
        kotlin.test.assertEquals("water", CategoryLooks.guess("Ro recharge").icon)
        kotlin.test.assertEquals("people", CategoryLooks.guess("Maid").icon)
        kotlin.test.assertEquals("brief", CategoryLooks.guess("Salary").icon)
        kotlin.test.assertEquals("dots", CategoryLooks.guess("Something else").icon)
    }
}
