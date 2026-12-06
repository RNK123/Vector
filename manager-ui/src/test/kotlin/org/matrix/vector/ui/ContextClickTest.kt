package org.matrix.vector.ui

import android.view.Window
import java.lang.reflect.Proxy
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class ContextClickTest {

    @Test
    fun wrapSecondaryButtonCallback_isIdempotent() {
        val base =
            Proxy.newProxyInstance(
                Window.Callback::class.java.classLoader,
                arrayOf(Window.Callback::class.java),
            ) { _, method, _ ->
                when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    else -> null
                }
            } as Window.Callback

        val wrappedOnce = wrapSecondaryButtonCallback(base)
        val wrappedTwice = wrapSecondaryButtonCallback(wrappedOnce)

        assertNotSame(base, wrappedOnce)
        assertSame(wrappedOnce, wrappedTwice)
    }
}
