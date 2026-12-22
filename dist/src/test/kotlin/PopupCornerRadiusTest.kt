package kr.toxicity.hud.test

import kr.toxicity.command.BetterCommandSource
import kr.toxicity.hud.animation.AnimationElementRegistry
import kr.toxicity.hud.animation.AnimationMode
import kr.toxicity.hud.api.BetterHud
import kr.toxicity.hud.api.BetterHudAPI
import kr.toxicity.hud.api.BetterHudBootstrap
import kr.toxicity.hud.api.BetterHudLogger
import kr.toxicity.hud.api.plugin.ReloadInfo
import kr.toxicity.hud.element.ImageElement
import kr.toxicity.hud.image.LoadedImage
import kr.toxicity.hud.image.NamedLoadedImage
import kr.toxicity.hud.image.enums.ImageType
import kr.toxicity.hud.layout.LayoutGroup
import kr.toxicity.hud.manager.ImageManager
import kr.toxicity.hud.manager.LayoutManager
import kr.toxicity.hud.manager.ShaderManagerImpl
import kr.toxicity.hud.popup.PopupImpl
import kr.toxicity.hud.popup.PopupLayout
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.yaml.YamlObjectImpl
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Proxy

class PopupCornerRadiusTest {
    @BeforeEach
    fun setUp() {
        AnimationElementRegistry.clear()
    }

    private fun createMockSource(): BetterCommandSource {
        return Proxy.newProxyInstance(
            BetterCommandSource::class.java.classLoader,
            arrayOf(BetterCommandSource::class.java)
        ) { _, _, _ -> null } as BetterCommandSource
    }

    @Test
    fun testPopupClientAnimationWithImageCornerRadiusGetsValidShader() {
        val tempDir = File("build/tmp/test-popup-corner-radius").apply {
            deleteRecursively()
            mkdirs()
        }

        val mockLogger = Proxy.newProxyInstance(
            BetterHudLogger::class.java.classLoader,
            arrayOf(BetterHudLogger::class.java)
        ) { _, _, _ -> null } as BetterHudLogger

        val mockSource = createMockSource()

        val mockBootstrap = Proxy.newProxyInstance(
            BetterHudBootstrap::class.java.classLoader,
            arrayOf(BetterHudBootstrap::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "dataFolder" -> tempDir
                "logger" -> mockLogger
                "consoleSource" -> mockSource
                "version" -> "2.2.0-fork.12"
                else -> null
            }
        } as BetterHudBootstrap

        val mockHud = Proxy.newProxyInstance(
            BetterHud::class.java.classLoader,
            arrayOf(BetterHud::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "bootstrap" -> mockBootstrap
                else -> null
            }
        } as BetterHud

        val mainField = BetterHudAPI::class.java.getDeclaredField("main")
        mainField.isAccessible = true
        mainField.set(null, mockHud)

        val bi = java.awt.image.BufferedImage(64, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val loadedImage = LoadedImage(bi, 0, 0)
        val namedImage = NamedLoadedImage("test.png", loadedImage)
        val roundedImage = ImageElement(
            "test_img",
            listOf(namedImage),
            ImageType.SINGLE,
            YamlObjectImpl("img", mutableMapOf<String, Any>()),
            cornerRadius = 4.0
        )
        val imageMapField = ImageManager::class.java.getDeclaredField("imageMap")
        imageMapField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (imageMapField.get(ImageManager) as MutableMap<String, ImageElement>)["test_img"] = roundedImage

        val layoutYaml = YamlObjectImpl("test_layout", mutableMapOf(
            "images" to mutableMapOf("bg" to mutableMapOf("name" to "test_img")),
            "animations" to mutableMapOf(
                "mode" to "client",
                "type" to "play_once",
                "duration" to 40,
                "x-equation" to "10",
                "y-equation" to "0",
                "opacity-equation" to "1"
            )
        ))
        val layoutGroup = LayoutGroup("test_layout", mockSource, layoutYaml)
        val layoutMapField = LayoutManager::class.java.getDeclaredField("layoutMap")
        layoutMapField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (layoutMapField.get(LayoutManager) as MutableMap<String, LayoutGroup>)["test_layout"] = layoutGroup

        val hudShadersField = ShaderManagerImpl::class.java.getDeclaredField("hudShaders")
        hudShadersField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val hudShaders = hudShadersField.get(ShaderManagerImpl) as MutableMap<HudShader, MutableList<(Int) -> Unit>>
        val before = hudShaders.keys.toSet()

        val reloadInfo = ReloadInfo(mockSource, emptySet())
        val globalResource = GlobalResource(reloadInfo)
        val popupYaml = YamlObjectImpl("test_rounded_popup", mutableMapOf(
            "duration" to 40,
            "layouts" to mutableMapOf(
                "layout1" to mutableMapOf("name" to "test_layout")
            )
        ))
        val popup = PopupImpl("test_rounded_popup", globalResource, popupYaml)

        try {
            val entry = AnimationElementRegistry.getAll()["popup_test_rounded_popup/test_layout/animation"]
            assertNotNull(entry)
            assertTrue(entry?.mode == AnimationMode.CLIENT, "Popup layout must stay in CLIENT mode, got: ${entry?.mode}")

            val clientLayoutsField = PopupImpl::class.java.getDeclaredField("clientLayouts")
            clientLayoutsField.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            val clientLayouts = clientLayoutsField.get(popup) as List<PopupLayout>
            val layout = clientLayouts.first()

            val newShaders = hudShaders.filterKeys { it !in before }
            val imageShaderKey = newShaders.keys.firstOrNull { it.cornerRadius > 0.0 && it.clientAnimation != null }
            assertNotNull(imageShaderKey, "Rounded image shader with client animation must be registered, got: ${newShaders.keys}")

            val layoutLines = ShaderManagerImpl.generateShaderLayout(newShaders.mapValues { it.value.toList() })
            val layoutGlsl = layoutLines.joinToString("\n")
            assertTrue(layoutGlsl.contains("hudCornerRadius = 0.25;"), "Rounded image shader case must set hudCornerRadius, got:\n$layoutGlsl")
            assertTrue(
                layoutGlsl.contains("getElapsedTicks") || layoutGlsl.contains("elapsed"),
                "Rounded image shader case must contain client animation logic"
            )

            val imageShaderId = ShaderManagerImpl.getShaderId(imageShaderKey!!)
            assertTrue(imageShaderId > 0, "Rounded image shader must receive non-zero layout id, got $imageShaderId")
            assertFalse(layout.isClientShaderOverflown(), "Popup layout must not be marked as client shader overflowed")
        } finally {
            val newKeys = hudShaders.keys.filter { it !in before }
            newKeys.forEach { hudShaders.remove(it) }
        }
    }
}
