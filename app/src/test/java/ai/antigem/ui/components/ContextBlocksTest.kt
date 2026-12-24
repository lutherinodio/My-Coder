package ai.antigem.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** The user-message marker counts the context blocks My Coder added to a sent prompt (a plain search, no regex). */
class ContextBlocksTest {

    @Test
    fun countsWholeExpansionTagsOnly() {
        assertEquals(0, countContextBlocks("just a prompt"))
        assertEquals(1, countContextBlocks("<mycoder-expansion command=\"\">ctx</mycoder-expansion>\nhi"))
        assertEquals(2, countContextBlocks("<mycoder-expansion>a</mycoder-expansion><mycoder-expansion>b</mycoder-expansion>"))
        // the old tag name still counts: old chats keep their antigem-expansion blocks
        assertEquals(1, countContextBlocks("<antigem-expansion command=\"\">ctx</antigem-expansion>\nhi"))
        // a longer tag name is another tag (as the old `\b` pattern had it); the closing tag is not counted
        assertEquals(0, countContextBlocks("<mycoder-expansions>x</mycoder-expansions>"))
        assertEquals(0, countContextBlocks("<antigem-expansions>x</antigem-expansions>"))
        // at the very end, and before a non-word character
        assertEquals(1, countContextBlocks("text <mycoder-expansion"))
        assertEquals(1, countContextBlocks("<mycoder-expansion-v2>"))
        assertEquals(1, countContextBlocks("<antigem-expansion-v2>"))
        // both names in one prompt count separately
        assertEquals(2, countContextBlocks("<mycoder-expansion>a</mycoder-expansion><antigem-expansion>b</antigem-expansion>"))
    }
}
