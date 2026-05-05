package sollecitom.michel.core

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsSubList
import assertk.assertions.hasMessage
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.messageContains
import kotlin.test.Test

class CommandRegistryTests {

    @Test
    fun `lookup returns the registered handler`() {
        val a = stubHandler("a")
        val b = stubHandler("b")
        val registry = CommandRegistry.Builder().register(a).register(b).build()

        assertThat(registry.handlerFor("a")).isNotNull().isEqualTo(a)
        assertThat(registry.handlerFor("b")).isNotNull().isEqualTo(b)
    }

    @Test
    fun `lookup returns null for unknown type`() {
        val registry = CommandRegistry.Builder().register(stubHandler("a")).build()

        assertThat(registry.handlerFor("missing")).isNull()
    }

    @Test
    fun `allowed types is the registered set`() {
        val registry = CommandRegistry.Builder()
            .register(stubHandler("a"))
            .register(stubHandler("b"))
            .build()

        assertThat(registry.allowedTypes.toList().sorted()).containsExactly("a", "b")
    }

    @Test
    fun `duplicate registration is rejected`() {
        val builder = CommandRegistry.Builder().register(stubHandler("a"))

        assertFailure { builder.register(stubHandler("a")) }
            .isInstanceOf(IllegalArgumentException::class)
            .messageContains("duplicate")
    }

    @Test
    fun `blank type is rejected`() {
        assertFailure { CommandRegistry.Builder().register(stubHandler("")) }
            .isInstanceOf(IllegalArgumentException::class)
            .hasMessage("handler.type must be non-blank")
    }

    private fun stubHandler(handlerType: String): CommandHandler = object : CommandHandler {
        override val type = handlerType
        override fun handle(command: Command, emitter: EventEmitter): HandlerResult = HandlerResult.Continue
    }
}
