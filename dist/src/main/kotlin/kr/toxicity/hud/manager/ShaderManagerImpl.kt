package kr.toxicity.hud.manager

import kr.toxicity.hud.animation.EasingType
import kr.toxicity.hud.api.manager.ShaderManager
import kr.toxicity.hud.api.manager.ShaderManager.*
import kr.toxicity.hud.api.plugin.ReloadInfo
import kr.toxicity.hud.configuration.PluginConfiguration
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.pack.PackOverlay
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.util.*
import net.kyori.adventure.bossbar.BossBar
import java.awt.image.BufferedImage
import java.io.File
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

object ShaderManagerImpl : BetterHudManager, ShaderManager {

    override val managerName: String = "Shader"
    override val supportExternalPacks: Boolean = false

    var barColor = BossBar.Color.YELLOW
        private set

    private val tagPattern = Pattern.compile("#(?<name>[a-zA-Z]+)")
    internal val tagBuilders: MutableMap<String, (ShaderType) -> List<String>> = mutableMapOf(
        "CreateConstant" to { _ ->
            constants["L"] = "${ConfigManagerImpl.animationLookaheadWindow}.0"
            constants.map {
                "#define ${it.key} ${it.value}"
            }
        },
        "CreateLayout" to { _ ->
            compiledLayout
        },
        "GenerateOtherDefinedMethod" to { type ->
            when (type) {
                ShaderType.TEXT_VERTEX -> {
                    val slowmo = ConfigManagerImpl.animationDebugSlowmo
                    val slowmoStr = if (slowmo != 1.0) " * ${slowmo.toFloat()}" else ""
                    val base = listOf(
                        "#if defined(VULKAN) || defined(HUD_USE_LOCATION)",
                        "#ifndef gl_VertexID",
                        "#define gl_VertexID gl_VertexIndex",
                        "#endif",
                        "layout(location = 5) out vec2 hudFill;",
                        "layout(location = 6) out vec2 hudQuadUV;",
                        "layout(location = 7) out float hudCornerRadius;",
                        "layout(location = 8) out vec2 hudScreenPos;",
                        "#else",
                        "out vec2 hudFill;",
                        "out vec2 hudQuadUV;",
                        "out float hudCornerRadius;",
                        "out vec2 hudScreenPos;",
                        "#endif",
                        "float jmod(float x, float y) { float m = x - y * floor(x / y); return m >= y ? m - y : (m < 0.0 ? m + y : m); }",
                        "float getElapsedTicks(float tStart, float gameTimeTicks) {",
                        "    return (jmod(gameTimeTicks - tStart + L, 240.0) - L)$slowmoStr;",
                        "}",
                        "float getElapsedTicks(float tStart, float gameTimeTicks, float M) {",
                        "    return (jmod(gameTimeTicks - tStart + L, M) - L)$slowmoStr;",
                        "}",
                        "float getElapsedTicks(float tStart, float gameTimeTicks, float M, float lookaheadWindow) {",
                        "    return (jmod(gameTimeTicks - tStart + lookaheadWindow, M) - lookaheadWindow)$slowmoStr;",
                        "}",
                        "float easeLinear(float x) { return x; }",
                        "float easeOutCubic(float x) { float f = x - 1.0; return f * f * f + 1.0; }",
                        "float easeInOutCubic(float x) { if (x < 0.5) return 4.0 * x * x * x; float f = 2.0 * x - 2.0; return (x - 1.0) * f * f + 1.0; }",
                        "float easeOutQuad(float x) { return x * (2.0 - x); }",
                        "float easeInOutQuad(float x) { if (x < 0.5) return 2.0 * x * x; return -1.0 + (4.0 - 2.0 * x) * x; }",
                        "float easeOutSine(float x) { return sin((x * 3.1415926535) / 2.0); }",
                        "float easeInOutSine(float x) { return -(cos(3.1415926535 * x) - 1.0) / 2.0; }",
                        "float bh_pow(float b, float e) {",
                        "    if (b == 0.0) return 0.0;",
                        "    if (floor(e) == e) {",
                        "        if (floor(e * 0.5) * 2.0 == e) return pow(abs(b), e);",
                        "        else return sign(b) * pow(abs(b), e);",
                        "    }",
                        "    return b >= 0.0 ? pow(b, e) : 0.0;",
                        "}"
                    )
                    base
                }
                ShaderType.TEXT_FRAGMENT -> listOf(
                    "#if defined(VULKAN) || defined(HUD_USE_LOCATION)",
                    "layout(location = 5) in vec2 hudFill;",
                    "layout(location = 6) in vec2 hudQuadUV;",
                    "layout(location = 7) in float hudCornerRadius;",
                    "layout(location = 8) in vec2 hudScreenPos;",
                    "#else",
                    "in vec2 hudFill;",
                    "in vec2 hudQuadUV;",
                    "in float hudCornerRadius;",
                    "in vec2 hudScreenPos;",
                    "#endif",
                    "bool shouldDiscard(vec2 uv, float fill, int splitType) {",
                    "    if (fill <= 0.0) return true;",
                    "    if (fill >= 1.0) return false;",
                    "    if (splitType == 0) return uv.x > fill;",
                    "    if (splitType == 1) return uv.x < (1.0 - fill);",
                    "    if (splitType == 2) return uv.y < (1.0 - fill);",
                    "    if (splitType == 3) return uv.y > fill;",
                    "    float PI = 3.1415926535;",
                    "    float d = -(atan(uv.y - 0.5, uv.x - 0.5) + PI / 2.0);",
                    "    if (splitType == 5) d = -d;",
                    "    if (d < 0.0) d += 2.0 * PI;",
                    "    if (d > 2.0 * PI) d -= 2.0 * PI;",
                    "    return d > (fill * 2.0 * PI);",
                    "}"
                )
            }
        },
        "GenerateOtherStartMethod" to { type ->
            when (type) {
                ShaderType.TEXT_VERTEX -> listOf(
                    "hudFill = vec2(-1.0, -1.0);",
                    "hudCornerRadius = 0.0;",
                    "hudScreenPos = vec2(0.0);",
                    "int hudCorner = int(gl_VertexID) & 3;",
                    "hudQuadUV = vec2(float((hudCorner == 2 || hudCorner == 3) ? 1.0 : 0.0), float((hudCorner == 1 || hudCorner == 2) ? 1.0 : 0.0));"
                )
                ShaderType.TEXT_FRAGMENT -> emptyList()
            }
        },
        "GenerateOtherMainMethod" to { type ->
            when (type) {
                ShaderType.TEXT_VERTEX -> emptyList()
                ShaderType.TEXT_FRAGMENT -> listOf(
                    "if (hudFill.x >= 0.0) {",
                    "    if (shouldDiscard(hudQuadUV, hudFill.x, int(hudFill.y + 0.5))) {",
                    "        discard;",
                    "    }",
                    "}",
                    "if (hudCornerRadius > 0.0) {",
                    "    vec2 hsx = dFdx(hudScreenPos);",
                    "    vec2 hsy = dFdy(hudScreenPos);",
                    "    vec2 hux = dFdx(hudQuadUV);",
                    "    vec2 huy = dFdy(hudQuadUV);",
                    "    mat2 huvJ = mat2(hux, huy);",
                    "    if (abs(determinant(huvJ)) >= 1e-12) {",
                    "        mat2 hJ = mat2(hsx, hsy) * inverse(huvJ);",
                    "        vec2 hc00 = hudScreenPos - hJ * hudQuadUV;",
                    "        vec2 hc10 = hc00 + hJ[0];",
                    "        vec2 hc01 = hc00 + hJ[1];",
                    "        vec2 hc11 = hc10 + hJ[1];",
                    "        vec2 hpmin = min(min(hc00, hc10), min(hc01, hc11));",
                    "        vec2 hpmax = max(max(hc00, hc10), max(hc01, hc11));",
                    "        vec2 hrmin = hpmin;",
                    "        vec2 hrmax = hpmax;",
                    "        if (hudFill.x >= 0.0) {",
                    "            float hfill = clamp(hudFill.x, 0.0, 1.0);",
                    "            int hsplit = int(hudFill.y + 0.5);",
                    "            if (hsplit == 0) hrmax.x = mix(hpmin.x, hpmax.x, hfill);",
                    "            else if (hsplit == 1) hrmin.x = mix(hpmax.x, hpmin.x, hfill);",
                    "            else if (hsplit == 2) hrmin.y = mix(hpmax.y, hpmin.y, hfill);",
                    "            else if (hsplit == 3) hrmax.y = mix(hpmin.y, hpmax.y, hfill);",
                    "        }",
                    "        float hw = hrmax.x - hrmin.x;",
                    "        float hh = hrmax.y - hrmin.y;",
                    "        float hfullH = hpmax.y - hpmin.y;",
                    "        float hr = clamp(hudCornerRadius * hfullH, 0.0, 0.5 * min(hw, hh));",
                    "        if (hr > 0.0) {",
                    "            vec2 hhalf = 0.5 * (hrmax - hrmin);",
                    "            vec2 hq = abs(hudScreenPos - 0.5 * (hrmin + hrmax)) - (hhalf - vec2(hr));",
                    "            float hd = length(max(hq, 0.0)) + min(max(hq.x, hq.y), 0.0) - hr;",
                    "            float hpx = max(fwidth(hudScreenPos.x), fwidth(hudScreenPos.y));",
                    "            color.a *= clamp(0.5 - hd / hpx, 0.0, 1.0);",
                    "        }",
                    "    }",
                    "}"
                )
            }
        }
    )

    private val hudShaders = TreeMap<HudShader, MutableList<(Int) -> Unit>>()
    private val shaderIdMap = ConcurrentHashMap<HudShader, Int>()
    fun getShaderId(shader: HudShader): Int = shaderIdMap[shader] ?: 0
    private var compiledLayout = arrayListOf<String>()

    private val tagSupplierMap = ConcurrentHashMap<ShaderType, ShaderTagSupplier>()


    @Synchronized
    fun addHudShader(shader: HudShader, consumer: (Int) -> Unit) {
        synchronized(hudShaders) {
            hudShaders.computeIfAbsent(shader) {
                ArrayList()
            }.add(consumer)
        }
    }

    override fun addTagSupplier(type: ShaderType, supplier: ShaderTagSupplier) {
        tagSupplierMap[type] = tagSupplierMap[type]?.let {
            it + supplier
        } ?: supplier
    }

    private val constants = mutableMapOf<String, String>(
        "HEIGHT_BIT" to HUD_DEFAULT_BIT.toString(),
        "MAX_BIT" to HUD_MAX_BIT.toString(),
        "ADD_OFFSET" to HUD_ADD_HEIGHT.toString(),
        "DEFAULT_OFFSET" to "10",
        "L" to "${ConfigManagerImpl.animationLookaheadWindow}.0"
    )
    private var replaceSet = mutableSetOf<String>()

    private val shaderConstants = mutableMapOf(
        "HEIGHT_BIT" to HUD_DEFAULT_BIT.toString(),
        "MAX_BIT" to HUD_MAX_BIT.toString(),
        "ADD_OFFSET" to HUD_ADD_HEIGHT.toString()
    )

    override fun addConstant(key: String, value: String) {
        shaderConstants[key] = value
    }

    private fun backupAndClearShaders(shadersDir: File) {
        if (!shadersDir.exists()) return
        val parent = shadersDir.parentFile ?: return
        val timestamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val backupDir = File(parent, "shaders.bak-$timestamp")
        val renamed = shadersDir.renameTo(backupDir)
        if (renamed) {
            info("Backed up existing shaders/ to ${backupDir.name}")
        } else {
            shadersDir.deleteRecursively()
        }
        parent.listFiles()?.filter { it.isDirectory && it.name.startsWith("shaders.bak-") }
            ?.sortedByDescending { it.name }
            ?.drop(3)
            ?.forEach { it.deleteRecursively() }
    }

    override fun start() {
        if (ConfigManagerImpl.deleteShadersOnStart) {
            File(DATA_FOLDER, "shaders").let { shadersDir ->
                backupAndClearShaders(shadersDir)
            }
        }
        ShaderType.entries.forEach {
            addTagSupplier(it, EMPTY_SUPPLIER)
        }
    }

    override fun preReload() {
        if (ConfigManagerImpl.deleteShadersOnStart) {
            File(DATA_FOLDER, "shaders").let { shadersDir ->
                backupAndClearShaders(shadersDir)
            }
        }
    }

    override fun reload(workingDirectory: File, info: ReloadInfo, resource: GlobalResource) {
        constants.clear()
        replaceSet = mutableSetOf()
        constants += shaderConstants
        constants["DEFAULT_OFFSET"] = "${10 + 17 * (ConfigManagerImpl.bossbarResourcePackLine - 1)}"
        constants["L"] = "${ConfigManagerImpl.animationLookaheadWindow}.0"
        runCatching {
            val yaml = PluginConfiguration.SHADER.create()
            barColor = yaml["bar-color"]?.asString()?.let {
                runCatching {
                    BossBar.Color.valueOf(it.uppercase())
                }.getOrNull()
            } ?: BossBar.Color.RED
            fun copy(suffix: String) {
                BOOTSTRAP.resource("background.png")?.buffered()?.use { input ->
                    val byte = input.readAllBytes()
                    PackGenerator.addTask(resource.bossBar + listOf("sprites", "boss_bar", "${barColor.name.lowercase()}_$suffix.png")) {
                        byte
                    }
                }
            }
            copy("background")
            copy("progress")
            BOOTSTRAP.resource("bars.png")?.buffered()?.use { target ->
                val oldImage = target.toImage()
                val yAxis = 10 * barColor.ordinal
                PackGenerator.addTask(resource.bossBar + "bars.png") {
                    BufferedImage(oldImage.width, oldImage.height, BufferedImage.TYPE_INT_ARGB).apply {
                        createGraphics().run {
                            if (barColor.ordinal > 0) drawImage(
                                oldImage.getSubimage(
                                    0,
                                    0,
                                    oldImage.width,
                                    yAxis
                                ), 0, 0, null
                            )
                            drawImage(
                                oldImage.getSubimage(
                                    0,
                                    yAxis + 10,
                                    oldImage.width,
                                    oldImage.height - yAxis - 10
                                ), 0, yAxis + 10, null
                            )
                            dispose()
                        }
                    }.toByteArray()
                }
            }
            if (yaml.getAsBoolean("disable-level-text", false)) replaceSet += "HideExp"
            compileShader(resource)
        }.handleFailure(info) {
            "Unable to load shader.yml"
        }
    }

    fun generateShaderLayout(shaders: Map<HudShader, List<(Int) -> Unit>>): List<String> {
        val maxLayouts = (1 shl HUD_MAX_BIT) - 1
        shaderIdMap.clear()

        // Priority Rule:
        // 1. Client animation shaders (clientAnimation != null) are prioritized first
        // 2. Server/static shaders (clientAnimation == null) follow
        // 3. Within each group, deterministic natural HudShader order is preserved
        val priorityComparator = Comparator.comparing<Map.Entry<HudShader, List<(Int) -> Unit>>, Boolean>(
            { it.key.clientAnimation != null },
            Comparator.reverseOrder() // true (client) comes before false (server)
        ).thenComparing { it.key }

        val sortedEntries = shaders.entries.sortedWith(priorityComparator)
        val totalCount = sortedEntries.size
        val clientCount = sortedEntries.count { it.key.clientAnimation != null }
        val serverCount = totalCount - clientCount

        if (totalCount > maxLayouts) {
            val allocatedEntries = sortedEntries.take(maxLayouts)
            val overflownEntries = sortedEntries.drop(maxLayouts)
            val allocatedClient = allocatedEntries.count { it.key.clientAnimation != null }
            val allocatedServer = allocatedEntries.count { it.key.clientAnimation == null }
            val overflownClientNames = overflownEntries.filter { it.key.clientAnimation != null }.map { it.key.name.ifEmpty { "shader#${it.key.hashCode()}" } }.distinct()
            val overflownServerNames = overflownEntries.filter { it.key.clientAnimation == null }.map { it.key.name.ifEmpty { "shader#${it.key.hashCode()}" } }.distinct()
            val details = buildList {
                if (overflownClientNames.isNotEmpty()) add("fallback to server: $overflownClientNames")
                if (overflownServerNames.isNotEmpty()) add("fallback to static: $overflownServerNames")
            }.joinToString("; ")
            runCatching {
                warn("Layout slot overflow: BetterHUD supports up to $maxLayouts unique shader layouts (requested: $totalCount = $clientCount client + $serverCount server). Allocated: $allocatedClient client, $allocatedServer server. The following ${overflownEntries.size} layouts fell back: $details")
            }
        }
        val arr = arrayListOf<String>()
        arr.add("case 0: {")
        arr.add("    // Reserved safe static fallback case for overflown layouts")
        arr.add("    break;")
        arr.add("}")
        val result = sortedEntries.foldIndexed(arr) { index, list, entry ->
            val shader = entry.key
            val id = index + 1
            if (id > maxLayouts) {
                shaderIdMap[shader] = 0
                entry.value.forEach { it(0) }
                return@foldIndexed list
            }
            shaderIdMap[shader] = id
            list.add("case ${id}: {")
            if (shader.property > 0) arr.add("    property = ${shader.property};")
            if (shader.opacity < 1.0) arr.add("    opacity = ${shader.opacity.toFloat()};")
            val isProbe = shader.isProbe || (shader.isText && ConfigManagerImpl.animationDebugProbe)
            if (isProbe) {
                arr.addAll(kr.toxicity.hud.debug.DebugProbeHelper.generateProbeShaderCase())
            } else {
                val anim = shader.clientAnimation
                val listenerAnim = shader.listenerAnimation
                val hasPlayOnce = anim?.type == kr.toxicity.hud.animation.AnimationType.PLAY_ONCE

                if (anim != null) {
                    if (hasPlayOnce) {
                        if (shader.isText) {
                            val M = shader.moduloM
                            arr.add("    int actualA = int(round(Color.a * 255.0));")
                            arr.add("    int actualR = int(round(Color.r * 255.0));")
                            arr.add("    int actualG = int(round(Color.g * 255.0));")
                            arr.add("    int actualB = int(round(Color.b * 255.0));")
                            if (M <= 120) {
                                arr.add("    if (actualA >= 1 && actualA <= $M) {")
                                arr.add("        float tStart = float(actualA - 1);")
                                arr.add("        float elapsed = getElapsedTicks(tStart, GameTime * 24000.0, ${M}.0);")
                                arr.add("        if (elapsed < 0.0) {")
                                arr.add("            pos.xy = vec2(-10000.0);")
                                arr.add("            vertexColor = vec4(0.0);")
                                arr.add("            opacity = 0.0;")
                                arr.add("        } else {")
                                arr.add("            float t = clamp(elapsed, 0.0, ${anim.duration}.0);")
                                arr.add("            pos.xy -= vec2(1.0, 1.0);")
                                if (anim.xGlsl != "0.0" && anim.xGlsl != "0") {
                                    arr.add("            pos.x += (${anim.xGlsl});")
                                }
                                if (anim.yGlsl != "0.0" && anim.yGlsl != "0") {
                                    arr.add("            pos.y += (${anim.yGlsl});")
                                }
                                if (anim.opacityGlsl != "1.0" && anim.opacityGlsl != "1") {
                                    arr.add("            opacity *= clamp(${anim.opacityGlsl}, 0.0, 1.0);")
                                }
                                arr.add("            vertexColor = vec4(float(actualR) / 255.0, float(actualG) / 255.0, float(actualB) / 255.0, 1.0);")
                                arr.add("        }")
                                arr.add("    } else if (actualA >= ${M + 1} && actualA <= ${2 * M}) {")
                                arr.add("        float tStart = float(actualA - 1 - $M);")
                                arr.add("        float elapsed = getElapsedTicks(tStart, GameTime * 24000.0, ${M}.0);")
                                arr.add("        if (elapsed < 0.0) {")
                                arr.add("            pos.xy = vec2(-10000.0);")
                                arr.add("            vertexColor = vec4(0.0);")
                                arr.add("            opacity = 0.0;")
                                arr.add("        } else {")
                                arr.add("            float t = clamp(elapsed, 0.0, ${anim.duration}.0);")
                                if (anim.xGlsl != "0.0" && anim.xGlsl != "0") {
                                    arr.add("            pos.x += (${anim.xGlsl});")
                                }
                                if (anim.yGlsl != "0.0" && anim.yGlsl != "0") {
                                    arr.add("            pos.y += (${anim.yGlsl});")
                                }
                                if (anim.opacityGlsl != "1.0" && anim.opacityGlsl != "1") {
                                    arr.add("            opacity *= clamp(${anim.opacityGlsl}, 0.0, 1.0);")
                                }
                                arr.add("            vertexColor = vec4(float(actualR) / 255.0, float(actualG) / 255.0, float(actualB) / 255.0, 1.0);")
                                arr.add("        }")
                                arr.add("    } else {")
                                arr.add("        pos.xy = vec2(-10000.0);")
                                arr.add("        vertexColor = vec4(0.0);")
                                arr.add("        opacity = 0.0;")
                                arr.add("    }")
                            } else {
                                arr.add("    if (actualA >= 1 && actualA <= 240) {")
                                arr.add("        float tStart = float(actualA - 1);")
                                arr.add("        float elapsed = getElapsedTicks(tStart, GameTime * 24000.0);")
                                arr.add("        if (elapsed < 0.0) {")
                                arr.add("            pos.xy = vec2(-10000.0);")
                                arr.add("            vertexColor = vec4(0.0);")
                                arr.add("            opacity = 0.0;")
                                arr.add("        } else {")
                                arr.add("            float t = clamp(elapsed, 0.0, ${anim.duration}.0);")
                                arr.add("            pos.xy -= vec2(1.0, 1.0);")
                                if (anim.xGlsl != "0.0" && anim.xGlsl != "0") {
                                    arr.add("            pos.x += (${anim.xGlsl});")
                                }
                                if (anim.yGlsl != "0.0" && anim.yGlsl != "0") {
                                    arr.add("            pos.y += (${anim.yGlsl});")
                                }
                                if (anim.opacityGlsl != "1.0" && anim.opacityGlsl != "1") {
                                    arr.add("            opacity *= clamp(${anim.opacityGlsl}, 0.0, 1.0);")
                                }
                                arr.add("            vertexColor = vec4(float(actualR) / 255.0, float(actualG) / 255.0, float(actualB) / 255.0, 1.0);")
                                arr.add("        }")
                                arr.add("    } else {")
                                arr.add("        pos.xy = vec2(-10000.0);")
                                arr.add("        vertexColor = vec4(0.0);")
                                arr.add("        opacity = 0.0;")
                                arr.add("    }")
                            }
                        } else {
                            val M = shader.moduloM
                            val elapsedCall = if (M == 240) "getElapsedTicks(tStart, GameTime * 24000.0)" else "getElapsedTicks(tStart, GameTime * 24000.0, ${M}.0)"
                            arr.add("    float tStart = floor(Color.r * 255.0 + 0.5);")
                            arr.add("    float elapsed = $elapsedCall;")
                            arr.add("    if (tStart < ${M}.0) {")
                            arr.add("        if (elapsed < 0.0) {")
                            arr.add("            pos.xy = vec2(-10000.0);")
                            arr.add("            vertexColor = vec4(0.0);")
                            arr.add("            opacity = 0.0;")
                            arr.add("        } else {")
                            arr.add("            float t = clamp(elapsed, 0.0, ${anim.duration}.0);")
                            if (anim.xGlsl != "0.0" && anim.xGlsl != "0") {
                                arr.add("            pos.x += (${anim.xGlsl});")
                            }
                            if (anim.yGlsl != "0.0" && anim.yGlsl != "0") {
                                arr.add("            pos.y += (${anim.yGlsl});")
                            }
                            if (anim.opacityGlsl != "1.0" && anim.opacityGlsl != "1") {
                                arr.add("            opacity *= clamp(${anim.opacityGlsl}, 0.0, 1.0);")
                            }
                            arr.add("            vertexColor = vec4(1.0, 1.0, 1.0, 1.0);")
                            arr.add("        }")
                            arr.add("    }")
                        }
                    } else {
                        arr.add("    float t = jmod(GameTime * 24000.0, ${anim.duration}.0);")
                        if (anim.xGlsl != "0.0" && anim.xGlsl != "0") {
                            arr.add("    pos.x += (${anim.xGlsl});")
                        }
                        if (anim.yGlsl != "0.0" && anim.yGlsl != "0") {
                            arr.add("    pos.y += (${anim.yGlsl});")
                        }
                        if (anim.opacityGlsl != "1.0" && anim.opacityGlsl != "1") {
                            arr.add("    opacity *= clamp(${anim.opacityGlsl}, 0.0, 1.0);")
                        }
                    }
                }
                if (listenerAnim != null) {
                    val dur = listenerAnim.duration
                    val easeFunc = listenerAnim.easing.glslFunction
                    if (!hasPlayOnce) {
                        val elapsedCall = if (shader.moduloM == 240) "getElapsedTicks(tStart, GameTime * 24000.0)" else "getElapsedTicks(tStart, GameTime * 24000.0, ${shader.moduloM}.0)"
                        arr.add("    float tStart = floor(Color.r * 255.0 + 0.5);")
                        arr.add("    float elapsed = $elapsedCall;")
                    }
                    arr.add("    float fromVal = Color.g;")
                    arr.add("    float toVal = Color.b;")
                    if (dur > 0) {
                        arr.add("    if (abs(fromVal - toVal) < 0.001) {")
                        arr.add("        hudFill = vec2(clamp(toVal, 0.0, 1.0), ${listenerAnim.splitType.ordinal}.0);")
                        arr.add("    } else {")
                        arr.add("        float progress = clamp(elapsed / ${dur}.0, 0.0, 1.0);")
                        arr.add("        float fill = clamp(fromVal + (toVal - fromVal) * $easeFunc(progress), 0.0, 1.0);")
                        arr.add("        hudFill = vec2(fill, ${listenerAnim.splitType.ordinal}.0);")
                        arr.add("    }")
                    } else {
                        arr.add("    hudFill = vec2(clamp(toVal, 0.0, 1.0), ${listenerAnim.splitType.ordinal}.0);")
                    }
                    arr.add("    vertexColor = vec4(1.0, 1.0, 1.0, 1.0);")
                }
                val seq = shader.sequenceAnimation
                if (seq != null) {
                    arr.add("    int activeFrame = int(jmod(GameTime * 24000.0, ${seq.totalFrames}.0));")
                    arr.add("    if (${seq.frameIndex} != activeFrame) {")
                    arr.add("        pos = vec3(-10000.0, -10000.0, -10000.0);")
                    arr.add("        vertexColor = vec4(0.0);")
                    arr.add("    }")
                }
            }
            val static = shader.renderScale.scale.staticScale
            fun applyScale(offset: Int, scale: Double, pos: String) {
                if (scale != 1.0 || static) {
                    val scaleFloat = scale.toFloat()
                    arr.add("    pos.$pos = (pos.$pos - (${offset})) * ${if (static) "$scaleFloat * uiScreen.$pos" else scaleFloat} + (${offset});")
                }
            }
            applyScale(shader.renderScale.relativeOffset.x, shader.renderScale.scale.x, "x")
            applyScale(shader.renderScale.relativeOffset.y, shader.renderScale.scale.y, "y")
            if (shader.gui.x != 0.0) arr.add("    xGui = ui.x * ${shader.gui.x.toFloat()} / 100.0;")
            if (shader.gui.y != 0.0) arr.add("    yGui = ui.y * ${shader.gui.y.toFloat()} / 100.0;")
            if (shader.layer != 0) arr.add("    layer = ${shader.layer};")
            if (shader.cornerRadius > 0.0) arr.add("    hudCornerRadius = ${shader.cornerRadius.toFloat()};")
            arr.add("    break;")
            arr.add("}")
            entry.value.forEach {
                it(id)
            }
            arr
        }
        result.add("default: {")
        result.add("    break;")
        result.add("}")
        return result
    }

    private fun compileShader(resource: GlobalResource) {
        compiledLayout = ArrayList(generateShaderLayout(hudShaders))
        for (overlay in PackOverlay.entries) {
            loadShaders(overlay).forEach { (key, byte) ->
                val path = resource.core + key
                PackGenerator.addTask(listOf(overlay.overlayName) + path) {
                    byte
                }
            }
            if (overlay == PackOverlay.V26_3) {
                buildTabGuiShaders()?.forEach { (key, byte) ->
                    val path = resource.core + key
                    PackGenerator.addTask(listOf(overlay.overlayName) + path) {
                        byte
                    }
                }
            }
        }
        compiledLayout = arrayListOf()
        hudShaders.clear()
    }

    private fun readGuiShaderTemplate(overlay: PackOverlay, extension: String): List<String> {
        val shaderLocation = File(DATA_FOLDER, "shaders/" + overlay.overlayName)
        if (!shaderLocation.exists() && !shaderLocation.mkdirs()) {
            BOOTSTRAP.logger().warn("Unable to create folder BetterHud/shaders.")
        }
        val fileName = "gui.$extension"
        val dataFile = File(shaderLocation, fileName)
        if (!dataFile.exists()) {
            val resourceStream = BOOTSTRAP.resource("shaders/${overlay.overlayName}/$fileName")
                ?: error("Unknown resource: shaders/${overlay.overlayName}/$fileName")
            resourceStream.buffered().use { stream ->
                dataFile.outputStream().buffered().use { output ->
                    stream.copyTo(output)
                }
            }
        }
        return dataFile.readLines(Charsets.UTF_8)
    }

    private fun buildTabGuiShaders(): List<Pair<String, ByteArray>>? {
        val solidBackground = ConfigManagerImpl.tabSolidBackground
        val roundedCorners = ConfigManagerImpl.tabRoundedCorners && ConfigManagerImpl.tabCornerRadius > 0.0
        if (!solidBackground && !roundedCorners) return null
        val overlay = PackOverlay.V26_3
        val radius = String.format(Locale.ROOT, "%.3f", if (roundedCorners) ConfigManagerImpl.tabCornerRadius else 0.0)
        val defines = listOf(
            "#define TAB_REMOVE_ROW_BACKGROUND ${if (solidBackground) 1 else 0}",
            "#define TAB_ROUNDED_CORNERS ${if (roundedCorners) 1 else 0}",
            "#define TAB_CORNER_RADIUS $radius"
        )
        return listOf("vsh", "fsh").map { extension ->
            val lines = readGuiShaderTemplate(overlay, extension).flatMap { line ->
                if (line.trim() == "#TabSettings") defines else listOf(line)
            }
            "gui.$extension" to lines.joinToString("\n").toByteArray(Charsets.UTF_8)
        }
    }

    private fun loadShaders(overlay: PackOverlay): List<Pair<String, ByteArray>> {
        val shaders = ShaderType.entries.map {
            it to it.lines(overlay.overlayName)
        }
        return shaders.map { (key, args) ->
            val tagSupplier = (tagSupplierMap[key] ?: EMPTY_SUPPLIER).get()
            val bytes = buildString {
                args.forEach write@ { string ->
                    var s = string
                    if (s.startsWith("//")) {
                        val get = s.substringBefore(' ')
                        if (replaceSet.contains(get.substring(2))) s = s.substring(get.length)
                    }
                    if (s.isEmpty()) return@write
                    val tagMatcher = tagPattern.matcher(s)
                    if (tagMatcher.find()) {
                        val group = tagMatcher.group("name")
                        val built = tagBuilders[group]?.invoke(key)
                        val supplied = tagSupplier[group]
                        val list = if (built != null && supplied != null) built + supplied else built ?: supplied
                        list?.let {
                            it.forEach apply@ { methodString ->
                                val trimmed = methodString.trim()
                                if (trimmed.isEmpty() || trimmed.startsWith("//")) return@apply
                                val appendEnter = trimmed.first() == '#'
                                if (appendEnter && (isEmpty() || last() != '\n')) append('\n')
                                append(trimmed)
                                if (appendEnter) append('\n')
                            }
                            return@write
                        }
                    }
                    var tr = s.trim()
                    if (tr.isNotEmpty()) {
                        if (isNotEmpty() && tr.first() == '#') {
                            if (last() != '\n') tr = '\n' + tr
                            tr += '\n'
                        }
                        append(tr.substringBeforeLast("//"))
                    }
                }
            }.toByteArray()
            "${overlay.shaderCoreName}.${key.extension}" to bytes
        }
    }

    override fun end() {
    }
}
