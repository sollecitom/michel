package sollecitom.michel.commands.codimango

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class SpawnGateTests {

    @Test
    fun `withLock returns the block result`() {
        val gate = SpawnGate()
        val result = gate.withLock { 42 }
        assertThat(result).isEqualTo(42)
    }

    @Test
    fun `concurrent withLock calls are serialised`() {
        val gate = SpawnGate()
        val concurrent = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val ready = CountDownLatch(5)
        val done = CountDownLatch(5)

        repeat(5) {
            thread {
                ready.countDown()
                ready.await()
                gate.withLock {
                    val now = concurrent.incrementAndGet()
                    maxConcurrent.updateAndGet { existing -> maxOf(existing, now) }
                    Thread.sleep(50)
                    concurrent.decrementAndGet()
                }
                done.countDown()
            }
        }

        done.await(10, TimeUnit.SECONDS)
        assertThat(maxConcurrent.get()).isEqualTo(1)
    }

    @Test
    fun `second caller waits for first to complete`() {
        val gate = SpawnGate()
        val firstReleasedAt = AtomicInteger(0)
        val secondAcquiredAt = AtomicInteger(0)

        val t1 = thread {
            gate.withLock {
                Thread.sleep(200)
                firstReleasedAt.set(System.currentTimeMillis().toInt())
            }
        }
        Thread.sleep(20)
        val t2 = thread {
            gate.withLock {
                secondAcquiredAt.set(System.currentTimeMillis().toInt())
            }
        }

        t1.join()
        t2.join()
        assertThat(secondAcquiredAt.get()).isGreaterThanOrEqualTo(firstReleasedAt.get())
    }
}
