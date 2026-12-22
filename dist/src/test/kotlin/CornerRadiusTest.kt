import kr.toxicity.hud.location.GuiLocation
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.shader.RenderScale
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class CornerRadiusTest {
    private val renderScale = RenderScale(PixelLocation(0, 0, 1.0), RenderScale.Scale(1.0, 1.0, false))

    @Test
    fun testCornerRadiusParticipatesInEqualityAndOrdering() {
        val plain = HudShader(GuiLocation(0.0, 0.0), renderScale, 0, 0, 1.0, 0)
        val rounded = HudShader(GuiLocation(0.0, 0.0), renderScale, 0, 0, 1.0, 0, cornerRadius = 0.25)
        assertEquals(0.0, plain.cornerRadius)
        assertNotEquals(plain, rounded)
        assertNotEquals(0, plain.compareTo(rounded))
        assertEquals(rounded, rounded.copy())
    }

    @Test
    fun testCornerRadiusPreservedByDerivedShaders() {
        val rounded = HudShader(GuiLocation(0.0, 0.0), renderScale, 0, 0, 1.0, 0, cornerRadius = 0.25)
        assertEquals(0.25, rounded.toBackground(0.5).cornerRadius)
        assertEquals(0.25, rounded.toFancyHead().cornerRadius)
    }
}
