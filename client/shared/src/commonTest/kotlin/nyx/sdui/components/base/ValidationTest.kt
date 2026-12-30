package nyx.sdui.components.base

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertSame

class ValidationTest {

    @Test
    fun requiredEmptyFails() {
        assertEquals("Required", Validation(required = true).errorFor(""))
    }

    @Test
    fun optionalEmptyPasses() {
        assertNull(Validation(minLength = 3).errorFor(""))
    }

    @Test
    fun minLengthAndCustomMessage() {
        assertEquals("Too short", Validation(minLength = 2, message = "Too short").errorFor("a"))
        assertNull(Validation(minLength = 2).errorFor("ab"))
    }

    @Test
    fun patternMustMatchFully() {
        val validation = Validation(pattern = "\\d+")
        assertEquals("Invalid format", validation.errorFor("12a"))
        assertNull(validation.errorFor("123"))
    }

    @Test
    fun patternRegexIsCompiledOncePerValidation() {
        val validation = Validation(pattern = "\\d+")
        assertNull(validation.errorFor("123"))
        val first = validation.compiledPattern
        assertSame(first, validation.compiledPattern)
        assertEquals("Invalid format", validation.errorFor("12a"))
    }

    @Test
    fun invalidPatternOnlyFailsWhenPatternCheckRuns() {
        val optional = Validation(pattern = "[")
        assertNull(optional.errorFor(""))
        val minLengthFirst = Validation(minLength = 5, pattern = "[")
        assertEquals("At least 5 characters", minLengthFirst.errorFor("a"))
        assertFails { Validation(pattern = "[").errorFor("a") }
    }

    @Test
    fun numericRange() {
        val validation = Validation(min = 1.0, max = 10.0)
        assertEquals("Not a number", validation.errorFor("x"))
        assertNull(validation.errorFor("5"))
        assertEquals("Must be at most 10.0", validation.errorFor("11"))
    }
}
