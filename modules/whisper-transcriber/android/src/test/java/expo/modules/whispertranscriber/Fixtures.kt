package expo.modules.whispertranscriber

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Loads test fixtures from src/test/resources (written by scripts/make_fixtures.py). */
object Fixtures {
  fun bytes(name: String): ByteArray =
    Fixtures::class.java.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }

  fun floats(name: String): FloatArray {
    val bb = ByteBuffer.wrap(bytes(name)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    return FloatArray(bb.remaining()).also { bb.get(it) }
  }

  fun file(name: String): File = File(Fixtures::class.java.classLoader!!.getResource(name)!!.toURI())
}
