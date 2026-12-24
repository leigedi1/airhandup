package app.airhand.android.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountValidatorTest {
    @Test
    fun passwordRules() {
        assertFalse(AccountValidator.validatePassword("Abcdef1").ok) // 7 chars
        assertTrue(AccountValidator.validatePassword("Abcdefgh").ok) // 8 chars, upper+lower, no special
        assertFalse(AccountValidator.validatePassword("abcdefgh").ok) // missing upper
        assertFalse(AccountValidator.validatePassword("ABCDEFGH").ok) // missing lower
        assertTrue(AccountValidator.validatePassword("Aa1!@#\$%").ok) // with special chars
        assertTrue(AccountValidator.validatePassword("A" + "a".repeat(31)).ok) // 32 chars
        assertFalse(AccountValidator.validatePassword("A" + "a".repeat(32)).ok) // 33 chars
    }

    @Test
    fun emailAndUsernameRules() {
        assertTrue(AccountValidator.validEmail("user@example.com"))
        assertFalse(AccountValidator.validEmail("bad-email"))
        assertTrue(AccountValidator.validUsername("user_01.a"))
        assertFalse(AccountValidator.validUsername("ab"))
        assertFalse(AccountValidator.validUsername("bad name"))
    }
}
