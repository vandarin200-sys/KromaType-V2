package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `parse Google Fonts metadata strips XSSI prefix and reads families`() {
    val raw = """
      )]}'
      {
        "familyMetadataList": [
          {
            "family": "Bangers",
            "category": "display",
            "fonts": { "400": {} }
          },
          {
            "family": "Comic Neue",
            "category": "handwriting",
            "fonts": { "400": {}, "700": {} }
          }
        ]
      }
    """.trimIndent()
    val results = com.example.engine.data.FontRepository.parseGoogleFontsMetadata(raw)
    org.junit.Assert.assertEquals(2, results.size)
    org.junit.Assert.assertEquals("Bangers", results[0].family)
    org.junit.Assert.assertEquals("Display", results[0].category)
    org.junit.Assert.assertEquals("Comic Neue", results[1].family)
    org.junit.Assert.assertTrue(results[1].variants.contains("700"))
  }

  @Test
  fun `project repository persists and restores non-destructive text layer with full transform`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val ts = com.example.engine.model.TextBoxState(
      id = "txt_obj_1",
      text = "Panel Satu",
      centerNormX = 0.42f,
      centerNormY = 0.68f,
      boxWidthNorm = 0.55f,
      rotationDeg = 45f,
      scaleX = 1.4f,
      scaleY = 0.9f,
      lockAspectRatio = false,
      fontWeight = 900,
      bold = true,
      italic = true,
      underline = true,
      strikethrough = true,
      shadowEnabled = true,
      shadowBlurPx = 12f,
      bgEnabled = true,
      bgAlpha = 0.8f,
      bgPaddingPx = 22f,
      bgCornerRadiusPx = 18f,
      letterSpacing = 0.15f,
      lineHeightMul = 1.4f,
      paragraphSpacingPx = 16f
    )
    val doc = com.example.engine.model.KromaDocument(
      id = "proj_text_roundtrip",
      name = "Komik Test",
      width = 400,
      height = 600,
      layers = listOf(
        com.example.engine.model.LayerNode(
          id = "base_layer",
          name = "Base",
          kind = com.example.engine.model.LayerKind.SOLID_COLOR,
          solidColor = android.graphics.Color.WHITE
        ),
        com.example.engine.model.LayerNode(
          id = "layer_txt_1",
          name = ts.layerDisplayName(),
          kind = com.example.engine.model.LayerKind.TYPE_LAYER,
          bitmap = null,
          textState = ts
        )
      )
    )
    val records = com.example.engine.data.ProjectRepository.saveSnapshot(context, doc, null)
    val rec = records.first { it.id == doc.id }
    val reloaded = com.example.engine.data.ProjectRepository.loadSavedDocument(context, rec)
    org.junit.Assert.assertNotNull(reloaded)
    org.junit.Assert.assertEquals(2, reloaded!!.layers.size)
    val restoredLayer = reloaded.layers[1]
    org.junit.Assert.assertEquals(com.example.engine.model.LayerKind.TYPE_LAYER, restoredLayer.kind)
    org.junit.Assert.assertEquals("Panel Satu", restoredLayer.name)
    val rts = restoredLayer.textState!!
    org.junit.Assert.assertEquals("txt_obj_1", rts.id)
    org.junit.Assert.assertEquals(45f, rts.rotationDeg, 1e-3f)
    org.junit.Assert.assertEquals(1.4f, rts.scaleX, 1e-3f)
    org.junit.Assert.assertEquals(0.9f, rts.scaleY, 1e-3f)
    org.junit.Assert.assertEquals(false, rts.lockAspectRatio)
    org.junit.Assert.assertEquals(900, rts.fontWeight)
    assertTrue(rts.bold && rts.italic && rts.underline && rts.strikethrough && rts.shadowEnabled && rts.bgEnabled)
    org.junit.Assert.assertEquals(16f, rts.paragraphSpacingPx, 1e-3f)
    com.example.engine.data.ProjectRepository.deleteProject(context, doc.id)
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  fun `compositor excludes actively edited text layer to prevent duplication`() {
    val ts = com.example.engine.model.TextBoxState(
      id = "t_dedup",
      text = "TEST",
      centerNormX = 0.5f,
      centerNormY = 0.5f,
      fontSizePx = 120f,
      textColor = android.graphics.Color.BLACK,
      bgEnabled = true,
      bgColor = android.graphics.Color.RED,
      bgAlpha = 1f,
      bgPaddingPx = 28f
    )
    val doc = com.example.engine.model.KromaDocument(
      id = "doc_dedup",
      name = "Dedup",
      width = 200,
      height = 200,
      layers = listOf(
        com.example.engine.model.LayerNode(
          id = "bg",
          name = "White",
          kind = com.example.engine.model.LayerKind.SOLID_COLOR,
          solidColor = android.graphics.Color.WHITE
        ),
        com.example.engine.model.LayerNode(
          id = "txt_1",
          name = "TEST",
          kind = com.example.engine.model.LayerKind.TYPE_LAYER,
          textState = ts
        )
      )
    )
    val withText = com.example.engine.shader.CompositorEngine.composite(doc, emptyMap(), maxDim = 200, showFallbackWireframe = false)
    val excluded = com.example.engine.shader.CompositorEngine.composite(
      doc, emptyMap(), maxDim = 200, showFallbackWireframe = false, excludedLayerIds = setOf("txt_1")
    )
    var nonWhiteExcluded = 0
    for (y in 0 until excluded.height) {
      for (x in 0 until excluded.width) {
        if (excluded.getPixel(x, y) != android.graphics.Color.WHITE) nonWhiteExcluded++
      }
    }
    var nonWhiteIncluded = 0
    for (y in 0 until withText.height) {
      for (x in 0 until withText.width) {
        if (withText.getPixel(x, y) != android.graphics.Color.WHITE) nonWhiteIncluded++
      }
    }
    org.junit.Assert.assertEquals(0, nonWhiteExcluded)
    assertTrue("Expected text box pixels rendered when not excluded, got $nonWhiteIncluded", nonWhiteIncluded > 0)
  }

  @Test
  fun `textRenderer vertical measurement expands with content instead of fixed box`() {
    val shortVert = com.example.engine.model.TextBoxState(
      text = "A",
      orientation = com.example.engine.model.TextOrientation.VERTICAL,
      fontSizePx = 64f
    )
    val longVert = com.example.engine.model.TextBoxState(
      text = "ABCDEF\nGHIJKL",
      orientation = com.example.engine.model.TextOrientation.VERTICAL,
      fontSizePx = 64f
    )
    val shortBox = com.example.engine.shader.TextRenderer.measure(shortVert, 960f)
    val longBox = com.example.engine.shader.TextRenderer.measure(longVert, 960f)
    assertTrue("Short box (${shortBox.widthPx}x${shortBox.heightPx}) should be smaller than long box (${longBox.widthPx}x${longBox.heightPx})",
      shortBox.widthPx < longBox.widthPx && shortBox.heightPx < longBox.heightPx)
  }

  @Test
  fun `action and style json library round trip preserves all parameters`() {
    val origStyle = com.example.engine.model.LayerStyleSpec(
      blendIfThisBlack = 0.2f,
      blendIfUnderWhite = 0.85f,
      dropShadowEnabled = true,
      dropShadowBlurPx = 19f,
      dropShadowContour = com.example.engine.model.ContourCurve.CONE,
      outerGlowEnabled = true,
      outerGlowTechnique = com.example.engine.model.GlowTechnique.PRECISE,
      gradientOverlayEnabled = true,
      gradientOverlayStyle = com.example.engine.model.GradientOverlayStyle.DIAMOND,
      gradientOverlayReverse = true,
      patternOverlayEnabled = true,
      patternOverlayKind = com.example.engine.model.PatternStyleKind.CHECKER,
      strokeEnabled = true,
      strokeFillType = com.example.engine.model.StrokeFillType.GRADIENT,
      bevelEmbossDeclared = true,
      bevelStyle = com.example.engine.model.BevelStyle.EMBOSS,
      bevelDirection = com.example.engine.model.BevelDirection.DOWN
    )
    val json = com.example.engine.data.ActionStyleLibraryRepository.styleSpecToJson(origStyle)
    val restored = com.example.engine.data.ActionStyleLibraryRepository.styleSpecFromJson(json)
    org.junit.Assert.assertEquals(0.2f, restored.blendIfThisBlack, 1e-3f)
    org.junit.Assert.assertEquals(0.85f, restored.blendIfUnderWhite, 1e-3f)
    org.junit.Assert.assertEquals(com.example.engine.model.ContourCurve.CONE, restored.dropShadowContour)
    org.junit.Assert.assertEquals(com.example.engine.model.GlowTechnique.PRECISE, restored.outerGlowTechnique)
    org.junit.Assert.assertEquals(com.example.engine.model.GradientOverlayStyle.DIAMOND, restored.gradientOverlayStyle)
    assertTrue(restored.gradientOverlayReverse && restored.patternOverlayEnabled && restored.bevelEmbossDeclared)
    org.junit.Assert.assertEquals(com.example.engine.model.PatternStyleKind.CHECKER, restored.patternOverlayKind)
    org.junit.Assert.assertEquals(com.example.engine.model.StrokeFillType.GRADIENT, restored.strokeFillType)
    org.junit.Assert.assertEquals(com.example.engine.model.BevelStyle.EMBOSS, restored.bevelStyle)
    org.junit.Assert.assertEquals(com.example.engine.model.BevelDirection.DOWN, restored.bevelDirection)

    val actions = listOf(
      com.example.engine.model.ActionSet(
        name = "Replay Set",
        folderName = "Custom",
        favorite = true,
        category = com.example.engine.model.LibrarySourceCategory.USER,
        steps = listOf(
          com.example.engine.model.ActionStep(
            name = "Apply Gold",
            eventId = "setd",
            tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
            op = com.example.engine.model.ActionOp.ApplyLayerStyle("Gold", origStyle),
            withDialog = true
          )
        )
      )
    )
    val rawActions = com.example.engine.data.ActionStyleLibraryRepository.serializeActionsJson(actions)
    val decodedActions = com.example.engine.data.ActionStyleLibraryRepository.deserializeActionsJson(rawActions).getOrThrow()
    org.junit.Assert.assertEquals(1, decodedActions.size)
    assertTrue(decodedActions[0].favorite && decodedActions[0].steps[0].withDialog)
    assertTrue(decodedActions[0].steps[0].op is com.example.engine.model.ActionOp.ApplyLayerStyle)
  }

  @Test
  fun `blendIf attenuates shadow pixels below threshold`() {
    val style = com.example.engine.model.LayerStyleSpec(blendIfThisBlack = 0.4f, blendIfFeather = 0.05f)
    val dark = com.example.engine.shader.LayerStyleRenderer.computeBlendIfAlpha(0.1f, 0.5f, style)
    val bright = com.example.engine.shader.LayerStyleRenderer.computeBlendIfAlpha(0.8f, 0.5f, style)
    org.junit.Assert.assertEquals(0f, dark, 1e-4f)
    org.junit.Assert.assertEquals(1f, bright, 1e-4f)
  }

  @Test
  fun `brush json library round trip preserves all parameters`() {
    val orig = listOf(
      com.example.engine.model.BrushTipPreset(
        id = "br_custom_1",
        name = "Manga G-Pen",
        diameterPx = 14f,
        hardness = 0.96f,
        spacing = 0.05f,
        opacity = 0.95f,
        scatter = 0.12f,
        source = "Kustom"
      )
    )
    val raw = com.example.engine.data.ActionStyleLibraryRepository.serializeBrushesJson(orig)
    assertTrue(com.example.engine.data.ActionStyleLibraryRepository.looksLikeBrushJson(raw))
    val restored = com.example.engine.data.ActionStyleLibraryRepository.deserializeBrushesJson(raw).getOrThrow()
    org.junit.Assert.assertEquals(1, restored.size)
    org.junit.Assert.assertEquals("Manga G-Pen", restored[0].name)
    org.junit.Assert.assertEquals(14f, restored[0].diameterPx, 1e-3f)
    org.junit.Assert.assertEquals(0.96f, restored[0].hardness, 1e-3f)
    org.junit.Assert.assertEquals(0.05f, restored[0].spacing, 1e-3f)
    org.junit.Assert.assertEquals(0.95f, restored[0].opacity, 1e-3f)
    org.junit.Assert.assertEquals(0.12f, restored[0].scatter, 1e-3f)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `imageImportProcessor preserves tall strip width and extracts line art`() {
    val tall = Bitmap.createBitmap(720, 7200, Bitmap.Config.ARGB_8888)
    val bounded = com.example.engine.retouch.ImageImportProcessor.boundBitmapPreservingAspect(tall)
    // Must keep crisp readable width (> 600px) rather than crushing down to 120px
    assertTrue("Expected tall strip width > 600, got ${bounded.width}", bounded.width > 600)
    assertTrue("Expected tall strip height > 6000, got ${bounded.height}", bounded.height > 6000)

    val page = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
    page.eraseColor(android.graphics.Color.WHITE)
    page.setPixel(12, 12, android.graphics.Color.BLACK)
    val lineArt = com.example.engine.retouch.ImageImportProcessor.extractLineArt(page)
    org.junit.Assert.assertEquals(0, android.graphics.Color.alpha(lineArt.getPixel(0, 0)))
    assertTrue(android.graphics.Color.alpha(lineArt.getPixel(12, 12)) > 230)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `imageImportProcessor flood-fill removes border background while keeping interior white`() {
    val bmp = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.WHITE)
    // Draw a closed dark ring containing an interior white pixel at (10, 10)
    for (i in 6..14) {
      bmp.setPixel(i, 6, android.graphics.Color.BLACK)
      bmp.setPixel(i, 14, android.graphics.Color.BLACK)
      bmp.setPixel(6, i, android.graphics.Color.BLACK)
      bmp.setPixel(14, i, android.graphics.Color.BLACK)
    }
    val out = com.example.engine.retouch.ImageImportProcessor.removeBackgroundFloodFill(bmp)
    org.junit.Assert.assertEquals(0, android.graphics.Color.alpha(out.getPixel(0, 0)))
    org.junit.Assert.assertEquals(255, android.graphics.Color.alpha(out.getPixel(10, 10)))
    org.junit.Assert.assertEquals(255, android.graphics.Color.alpha(out.getPixel(6, 6)))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `psd exporter and parser round-trip groups masks styles fills locks and editable text`() {
    val docW = 64
    val docH = 64

    val rasterBmp = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
    for (y in 8 until 24) {
      for (x in 12 until 36) {
        rasterBmp.setPixel(x, y, android.graphics.Color.argb(255, 220, 64, 48))
      }
    }
    val maskBmp = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
    maskBmp.eraseColor(android.graphics.Color.BLACK)
    for (y in 10 until 20) {
      for (x in 14 until 30) {
        maskBmp.setPixel(x, y, android.graphics.Color.WHITE)
      }
    }

    val solid = com.example.engine.model.LayerNode(
      id = "l_solid",
      name = "Latar Warna",
      kind = com.example.engine.model.LayerKind.SOLID_COLOR,
      solidColor = android.graphics.Color.rgb(24, 38, 60)
    )
    val grad = com.example.engine.model.LayerNode(
      id = "l_grad",
      name = "Gradasi Langit",
      kind = com.example.engine.model.LayerKind.GRADIENT_FILL,
      gradientColors = intArrayOf(android.graphics.Color.rgb(10, 20, 40), android.graphics.Color.rgb(240, 180, 60)),
      gradientAngleDeg = 45f
    )
    val grp = com.example.engine.model.LayerNode(
      id = "l_grp",
      name = "Grup Karakter",
      kind = com.example.engine.model.LayerKind.GROUP,
      blendMode = com.example.engine.model.BlendMode.PASS_THROUGH,
      expanded = true
    )
    val sketch = com.example.engine.model.LayerNode(
      id = "l_sketch",
      name = "Sketsa Utama",
      kind = com.example.engine.model.LayerKind.RASTER,
      parentId = "l_grp",
      blendMode = com.example.engine.model.BlendMode.MULTIPLY,
      opacity = 0.72f,
      fill = 0.85f,
      clippedToBelow = true,
      alphaLock = true,
      locked = true,
      bitmap = rasterBmp,
      mask = com.example.engine.model.LayerMask(enabled = true, inverted = true, bitmap = maskBmp)
    )
    val ts = com.example.engine.model.TextBoxState(
      id = "tx_psd_1",
      text = "HALO PSD",
      centerNormX = 0.5f,
      centerNormY = 0.5f,
      rotationDeg = -22.5f,
      scaleX = 1.25f,
      scaleY = 1.25f,
      fontSizePx = 120f,
      textColor = android.graphics.Color.WHITE,
      bgEnabled = true,
      bgColor = android.graphics.Color.rgb(20, 20, 24)
    )
    val styleSpec = com.example.engine.model.LayerStyleSpec(
      colorOverlayEnabled = true,
      colorOverlayColor = android.graphics.Color.rgb(255, 200, 40),
      colorOverlayOpacity = 0.9f,
      colorOverlayBlend = com.example.engine.model.BlendMode.NORMAL,
      dropShadowEnabled = true,
      dropShadowDistancePx = 10f,
      dropShadowBlurPx = 14f,
      strokeEnabled = true,
      strokeWidthPx = 4f,
      strokeColor = android.graphics.Color.rgb(30, 30, 30)
    )
    val textLayer = com.example.engine.model.LayerNode(
      id = "l_text",
      name = "Judul Komik",
      kind = com.example.engine.model.LayerKind.TYPE_LAYER,
      parentId = "l_grp",
      textState = ts,
      style = styleSpec,
      effectsVisible = false,
      appliedStyleId = "st_gold",
      appliedStyleName = "Emas Komik",
      stylesExpanded = false
    )

    val doc = com.example.engine.model.KromaDocument(
      id = "doc_psd_rt",
      name = "RoundTrip.psd",
      width = docW,
      height = docH,
      layers = listOf(solid, grad, grp, sketch, textLayer)
    )
    val merged = com.example.engine.shader.CompositorEngine.composite(doc, emptyMap(), maxDim = docW, showFallbackWireframe = false)
    val baos = java.io.ByteArrayOutputStream()
    com.example.engine.export.PsdExporter.writeLayeredPsdV1(doc, merged, baos)
    val psdBytes = baos.toByteArray()
    assertTrue("PSD bytes should be non-empty", psdBytes.size > 100)

    val parsed = com.example.engine.parser.PsdParser.parse("RoundTrip.psd", psdBytes).getOrThrow()
    org.junit.Assert.assertEquals(docW, parsed.width)
    org.junit.Assert.assertEquals(docH, parsed.height)
    org.junit.Assert.assertNotNull("Merged PackBits composite should decode", parsed.referenceComposite)

    val pSolid = parsed.layers.first { it.name == "Latar Warna" }
    org.junit.Assert.assertEquals(com.example.engine.model.LayerKind.SOLID_COLOR, pSolid.kind)
    org.junit.Assert.assertEquals(android.graphics.Color.rgb(24, 38, 60), pSolid.solidColor)

    val pGrad = parsed.layers.first { it.name == "Gradasi Langit" }
    org.junit.Assert.assertEquals(com.example.engine.model.LayerKind.GRADIENT_FILL, pGrad.kind)
    org.junit.Assert.assertEquals(45f, pGrad.gradientAngleDeg, 0.5f)
    org.junit.Assert.assertEquals(android.graphics.Color.rgb(10, 20, 40), pGrad.gradientColors[0])
    org.junit.Assert.assertEquals(android.graphics.Color.rgb(240, 180, 60), pGrad.gradientColors[1])

    val pGroup = parsed.layers.first { it.name == "Grup Karakter" }
    org.junit.Assert.assertEquals(com.example.engine.model.LayerKind.GROUP, pGroup.kind)
    org.junit.Assert.assertEquals(com.example.engine.model.BlendMode.PASS_THROUGH, pGroup.blendMode)
    assertTrue(pGroup.expanded)

    val pSketch = parsed.layers.first { it.name == "Sketsa Utama" }
    org.junit.Assert.assertEquals(pGroup.id, pSketch.parentId)
    org.junit.Assert.assertEquals(com.example.engine.model.BlendMode.MULTIPLY, pSketch.blendMode)
    org.junit.Assert.assertEquals(0.72f, pSketch.opacity, 0.02f)
    org.junit.Assert.assertEquals(0.85f, pSketch.fill, 0.02f)
    assertTrue(pSketch.clippedToBelow && pSketch.alphaLock && pSketch.locked)
    org.junit.Assert.assertNotNull(pSketch.bitmap)
    org.junit.Assert.assertEquals(12, pSketch.offsetX)
    org.junit.Assert.assertEquals(8, pSketch.offsetY)
    val pMask = pSketch.mask!!
    assertTrue(pMask.enabled && pMask.inverted)
    org.junit.Assert.assertNotNull(pMask.bitmap)
    org.junit.Assert.assertEquals(255, android.graphics.Color.red(pMask.bitmap!!.getPixel(18, 15)))
    org.junit.Assert.assertEquals(0, android.graphics.Color.red(pMask.bitmap.getPixel(2, 2)))

    val pText = parsed.layers.first { it.name == "Judul Komik" }
    org.junit.Assert.assertEquals(pGroup.id, pText.parentId)
    org.junit.Assert.assertEquals(com.example.engine.model.LayerKind.TYPE_LAYER, pText.kind)
    val pts = pText.textState!!
    org.junit.Assert.assertEquals("HALO PSD", pts.text)
    org.junit.Assert.assertEquals(-22.5f, pts.rotationDeg, 0.01f)
    org.junit.Assert.assertEquals(1.25f, pts.scaleX, 0.01f)
    assertTrue(pts.bgEnabled)
    assertTrue(pText.style.colorOverlayEnabled && pText.style.dropShadowEnabled && pText.style.strokeEnabled)
    org.junit.Assert.assertEquals(android.graphics.Color.rgb(255, 200, 40), pText.style.colorOverlayColor)
    org.junit.Assert.assertEquals(false, pText.effectsVisible)
    org.junit.Assert.assertEquals("st_gold", pText.appliedStyleId)
    org.junit.Assert.assertEquals("Emas Komik", pText.appliedStyleName)
    org.junit.Assert.assertEquals(false, pText.stylesExpanded)
  }

  @org.junit.Test
  fun psdBinarySpecAndAllExportsAreValid() {
    val docW = 32
    val docH = 24
    val grp = com.example.engine.model.LayerNode(
      id = "g1",
      name = "Grup Utama",
      kind = com.example.engine.model.LayerKind.GROUP,
      blendMode = com.example.engine.model.BlendMode.PASS_THROUGH,
      expanded = true
    )
    val childBmp = android.graphics.Bitmap.createBitmap(docW, docH, android.graphics.Bitmap.Config.ARGB_8888).apply {
      eraseColor(android.graphics.Color.argb(180, 200, 80, 40))
    }
    val child = com.example.engine.model.LayerNode(
      id = "l1",
      name = "Lapisan Warna é",
      kind = com.example.engine.model.LayerKind.RASTER,
      parentId = "g1",
      bitmap = childBmp,
      blendMode = com.example.engine.model.BlendMode.NORMAL
    )
    val doc = com.example.engine.model.KromaDocument(
      id = "d_spec",
      name = "SpecCheck.psd",
      width = docW,
      height = docH,
      layers = listOf(grp, child)
    )
    val merged = com.example.engine.shader.CompositorEngine.composite(doc, emptyMap(), maxDim = docW, showFallbackWireframe = false)

    // 1. Validate layered PSD binary structure against Adobe Photoshop spec
    val psdOut = java.io.ByteArrayOutputStream()
    com.example.engine.export.PsdExporter.writeLayeredPsdV1(doc, merged, psdOut)
    val psdBytes = psdOut.toByteArray()
    val dis = java.io.DataInputStream(java.io.ByteArrayInputStream(psdBytes))
    val sig = ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII)
    org.junit.Assert.assertEquals("8BPS", sig)
    org.junit.Assert.assertEquals(1, dis.readUnsignedShort()) // PSD v1
    dis.skipBytes(6)
    org.junit.Assert.assertEquals(4, dis.readUnsignedShort()) // RGBA
    org.junit.Assert.assertEquals(docH, dis.readInt())
    org.junit.Assert.assertEquals(docW, dis.readInt())
    org.junit.Assert.assertEquals(8, dis.readUnsignedShort()) // 8 bpc
    org.junit.Assert.assertEquals(3, dis.readUnsignedShort()) // RGB mode

    org.junit.Assert.assertEquals(0, dis.readInt()) // Color mode data = 0
    val imgResLen = dis.readInt()
    org.junit.Assert.assertEquals(28, imgResLen)
    org.junit.Assert.assertEquals("8BIM", ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII))
    org.junit.Assert.assertEquals(0x03ED, dis.readUnsignedShort()) // 1005 ResolutionInfo
    org.junit.Assert.assertEquals(0, dis.readUnsignedShort()) // empty Pascal name
    org.junit.Assert.assertEquals(16, dis.readInt())
    org.junit.Assert.assertEquals(72 shl 16, dis.readInt()) // hRes 72 PPI
    dis.skipBytes(4)
    org.junit.Assert.assertEquals(72 shl 16, dis.readInt()) // vRes 72 PPI
    dis.skipBytes(4)

    val layerMaskLen = dis.readInt()
    org.junit.Assert.assertEquals(0, layerMaskLen % 2)
    val layerInfoLen = dis.readInt()
    org.junit.Assert.assertEquals(0, layerInfoLen % 4)
    val layerCount = kotlin.math.abs(dis.readShort().toInt())
    org.junit.Assert.assertEquals(3, layerCount) // divider + child + group header

    // Verify no Layer Record uses "pass" directly (Photoshop requires "norm" in Layer Record)
    for (i in 0 until layerCount) {
      dis.skipBytes(16) // bounds
      val chCount = dis.readUnsignedShort()
      dis.skipBytes(chCount * 6) // channel id + length
      val bSig = ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII)
      val bKey = ByteArray(4).also { dis.readFully(it) }.toString(Charsets.US_ASCII)
      org.junit.Assert.assertEquals("8BIM", bSig)
      org.junit.Assert.assertNotEquals("Layer record must not use 'pass' directly", "pass", bKey)
      dis.skipBytes(4) // opacity, clipping, flags, filler
      val extraLen = dis.readInt()
      org.junit.Assert.assertEquals(0, extraLen % 2)
      dis.skipBytes(extraLen)
    }

    // 2. Verify all other export writers produce valid magic headers
    val png = java.io.ByteArrayOutputStream().also {
      assertTrue(com.example.engine.export.PsdExporter.writePng(merged, it))
    }.toByteArray()
    org.junit.Assert.assertEquals(0x89, png[0].toInt() and 0xFF)
    org.junit.Assert.assertEquals('P'.code, png[1].toInt() and 0xFF)

    val jpg = java.io.ByteArrayOutputStream().also {
      assertTrue(com.example.engine.export.PsdExporter.writeJpg(merged, it))
    }.toByteArray()
    org.junit.Assert.assertEquals(0xFF, jpg[0].toInt() and 0xFF)
    org.junit.Assert.assertEquals(0xD8, jpg[1].toInt() and 0xFF)

    val webp = java.io.ByteArrayOutputStream().also {
      assertTrue(com.example.engine.export.PsdExporter.writeWebp(merged, it))
    }.toByteArray()
    // Robolectric ShadowBitmap emits PNG fallback bytes for WebP; verify non-empty encoded payload
    assertTrue("WebP output should be non-empty", webp.isNotEmpty())

    val gif = java.io.ByteArrayOutputStream().also {
      assertTrue(com.example.engine.export.PsdExporter.writeGif(merged, it))
    }.toByteArray()
    org.junit.Assert.assertEquals("GIF89a", gif.copyOfRange(0, 6).toString(Charsets.US_ASCII))

    val pdf = java.io.ByteArrayOutputStream().also {
      assertTrue(com.example.engine.export.PsdExporter.writePdf(merged, it))
    }.toByteArray()
    org.junit.Assert.assertEquals("%PDF-", pdf.copyOfRange(0, 5).toString(Charsets.US_ASCII))

    val basicPsd = java.io.ByteArrayOutputStream().also {
      com.example.engine.export.PsdExporter.writeBasicPsdV1(merged, it)
    }.toByteArray()
    org.junit.Assert.assertEquals("8BPS", basicPsd.copyOfRange(0, 4).toString(Charsets.US_ASCII))
  }

  @Test
  fun `actionRunner executes comic cleaning selection CAF canvas and align ops`() {
    val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(40, 60, 80))
    // Draw a white speech bubble rectangle in the center
    for (y in 20..44) {
      for (x in 20..44) {
        bmp.setPixel(x, y, android.graphics.Color.WHITE)
      }
    }
    val doc = com.example.engine.model.KromaDocument(
      name = "ComicTest",
      width = 64,
      height = 64,
      layers = listOf(
        com.example.engine.model.LayerNode(
          id = "bg",
          name = "Background",
          kind = com.example.engine.model.LayerKind.RASTER,
          bitmap = bmp
        )
      )
    )
    val set = com.example.engine.model.ActionSet(
      name = "Comic Ops",
      steps = listOf(
        com.example.engine.model.ActionStep(
          name = "Color Range",
          eventId = "ClrR",
          tier = com.example.engine.model.CompatibilityTier.EMULATED,
          op = com.example.engine.model.ActionOp.ColorRangeSelect(tone = "Hghl", limit = 200, fuzziness = 20)
        ),
        com.example.engine.model.ActionStep(
          name = "Expand",
          eventId = "Expn",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.ModifySelection(deltaPx = 2f)
        ),
        com.example.engine.model.ActionStep(
          name = "Layer via Copy",
          eventId = "CpTL",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.LayerViaCopy
        ),
        com.example.engine.model.ActionStep(
          name = "Align Center H",
          eventId = "Algn",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.AlignLayer("AdCH")
        ),
        com.example.engine.model.ActionStep(
          name = "Select Background",
          eventId = "slct",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.SelectLayerByName("Background", addToSelection = false)
        ),
        com.example.engine.model.ActionStep(
          name = "Fill Red",
          eventId = "Fl  ",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.FillColor(android.graphics.Color.RED, 1f)
        ),
        com.example.engine.model.ActionStep(
          name = "Invert",
          eventId = "Invs",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.InvertSelection
        ),
        com.example.engine.model.ActionStep(
          name = "CAF",
          eventId = "cafW",
          tier = com.example.engine.model.CompatibilityTier.EMULATED,
          op = com.example.engine.model.ActionOp.ContentAwareFill(sampleAllLayers = false)
        ),
        com.example.engine.model.ActionStep(
          name = "Canvas Expand",
          eventId = "CnvS",
          tier = com.example.engine.model.CompatibilityTier.NATIVE_GPU,
          op = com.example.engine.model.ActionOp.CanvasSizeAdjust(
            deltaWidthPx = 16,
            deltaHeightPx = 32,
            relative = true,
            extensionColor = android.graphics.Color.WHITE
          )
        )
      )
    )
    val result = com.example.engine.shader.ActionRunner.executeSet(doc, set, activeLayerId = "bg")
    org.junit.Assert.assertNull("Action set failed: ${result.report.failureReason}", result.report.failedStepName)
    org.junit.Assert.assertEquals(80, result.document.width)
    org.junit.Assert.assertEquals(96, result.document.height)
    org.junit.Assert.assertEquals(2, result.document.layers.size)
  }

  @Test
  fun `layerStyleRenderer renders multiFX and embedded pattern without crashing`() {
    val pat = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
    pat.eraseColor(android.graphics.Color.rgb(20, 180, 220))
    com.example.engine.shader.LayerStyleRenderer.registerEmbeddedPattern("test_pat_id", pat)
    org.junit.Assert.assertNotNull(com.example.engine.shader.LayerStyleRenderer.getEmbeddedPattern("test_pat_id"))

    val spec = com.example.engine.model.LayerStyleSpec(
      dropShadowEnabled = true,
      extraDropShadows = listOf(
        com.example.engine.model.ExtraDropShadow(color = android.graphics.Color.RED, opacity = 0.6f, distancePx = 10f, blurPx = 6f)
      ),
      strokeEnabled = true,
      strokeFillType = com.example.engine.model.StrokeFillType.GRADIENT,
      strokeGradientColors = intArrayOf(android.graphics.Color.YELLOW, android.graphics.Color.MAGENTA),
      strokeGradientAngleDeg = 45f,
      strokeGradientReverse = true,
      extraStrokes = listOf(
        com.example.engine.model.ExtraStroke(widthPx = 6f, color = android.graphics.Color.BLACK, position = com.example.engine.model.StrokePosition.OUTSIDE),
        com.example.engine.model.ExtraStroke(widthPx = 3f, color = android.graphics.Color.CYAN, position = com.example.engine.model.StrokePosition.INSIDE)
      ),
      gradientOverlayEnabled = true,
      extraGradientOverlays = listOf(
        com.example.engine.model.ExtraGradientOverlay(
          colors = intArrayOf(android.graphics.Color.BLUE, android.graphics.Color.GREEN),
          style = com.example.engine.model.GradientOverlayStyle.RADIAL,
          opacity = 0.5f
        )
      ),
      patternOverlayEnabled = true,
      patternOverlayId = "test_pat_id",
      patternOverlayName = "Test Pat"
    )
    assertTrue(spec.hasAnyActive())
    val preview = com.example.engine.shader.LayerStyleRenderer.renderStylePreviewBitmap(spec, 64)
    org.junit.Assert.assertEquals(64, preview.width)
    org.junit.Assert.assertEquals(64, preview.height)
    preview.recycle()
  }

  @Test
  fun `real king_stl asl and SiiKomik atn parse cleanly when present`() {
    val aslFile = java.io.File("/tmp/kroma_inspect/king_stl.asl")
    if (aslFile.exists()) {
      val styles = com.example.engine.parser.AslParser.parseLibrary("king stl.asl", aslFile.readBytes()).getOrThrow()
      println("ASL parsed styles: ${styles.size}")
      org.junit.Assert.assertEquals("Expected all 533 styles from king stl.asl", 533, styles.size)
      val multiStroke = styles.count { it.spec.extraStrokes.isNotEmpty() }
      val multiShadow = styles.count { it.spec.extraDropShadows.isNotEmpty() }
      val multiGrad = styles.count { it.spec.extraGradientOverlays.isNotEmpty() }
      val gradStroke = styles.count { it.spec.strokeEnabled && it.spec.strokeFillType == com.example.engine.model.StrokeFillType.GRADIENT }
      val patStyles = styles.filter { it.spec.patternOverlayEnabled }
      val patResolved = patStyles.count { com.example.engine.shader.LayerStyleRenderer.getEmbeddedPattern(it.spec.patternOverlayId) != null }
      println("ASL multiStroke=$multiStroke multiShadow=$multiShadow multiGrad=$multiGrad gradStroke=$gradStroke patStyles=${patStyles.size} patResolved=$patResolved")
      assertTrue("Expected extraStrokes from frameFXMulti", multiStroke > 0)
      assertTrue("Expected extraDropShadows from dropShadowMulti", multiShadow > 0)
      assertTrue("Expected extraGradientOverlays from gradientFillMulti", multiGrad > 0)
      assertTrue("Expected gradient strokes", gradStroke > 0)
      assertTrue("Expected embedded patterns registered for patternFill styles", patStyles.isNotEmpty() && patResolved > 0)
      // Spot-check rendering the first 15 styles + multi-stroke + pattern styles
      val samples = styles.take(15) + styles.filter { it.spec.extraStrokes.isNotEmpty() }.take(3) + patStyles.take(3)
      for (s in samples) {
        val bmp = com.example.engine.shader.LayerStyleRenderer.renderStylePreviewBitmap(s.spec, 64)
        org.junit.Assert.assertEquals(64, bmp.width)
        bmp.recycle()
      }
    }

    val atnFile = java.io.File("/tmp/kroma_inspect/SiiKomik.atn")
    if (atnFile.exists()) {
      val sets = com.example.engine.parser.AtnParser.parseAll("SiiKomik.atn", atnFile.readBytes()).getOrThrow()
      println("ATN parsed sets: ${sets.size} -> ${sets.map { "${it.name}(${it.steps.size})" }}")
      org.junit.Assert.assertEquals("Expected all 15 actions from SiiKomik.atn", 15, sets.size)
      val allOps = sets.flatMap { it.steps }.map { it.op }
      assertTrue("Expected ColorRangeSelect", allOps.any { it is com.example.engine.model.ActionOp.ColorRangeSelect })
      assertTrue("Expected ModifySelection", allOps.any { it is com.example.engine.model.ActionOp.ModifySelection })
      assertTrue("Expected InvertSelection", allOps.any { it is com.example.engine.model.ActionOp.InvertSelection })
      assertTrue("Expected ContentAwareFill", allOps.any { it is com.example.engine.model.ActionOp.ContentAwareFill })
      assertTrue("Expected CanvasSizeAdjust", allOps.any { it is com.example.engine.model.ActionOp.CanvasSizeAdjust })
      assertTrue("Expected MagicWandSelect", allOps.any { it is com.example.engine.model.ActionOp.MagicWandSelect })
      assertTrue("Expected AlignLayer", allOps.any { it is com.example.engine.model.ActionOp.AlignLayer })
      assertTrue("Expected SelectLayerByName", allOps.any { it is com.example.engine.model.ActionOp.SelectLayerByName })
      assertTrue("Expected LayerViaCopy", allOps.any { it is com.example.engine.model.ActionOp.LayerViaCopy })

      // Verify executing key SiiKomik actions against a sample comic page
      val page = android.graphics.Bitmap.createBitmap(128, 192, android.graphics.Bitmap.Config.ARGB_8888)
      page.eraseColor(android.graphics.Color.WHITE)
      for (y in 40..150) for (x in 20..108) page.setPixel(x, y, android.graphics.Color.rgb(90, 90, 110))
      for (y in 60..90) for (x in 35..90) page.setPixel(x, y, android.graphics.Color.WHITE)
      val doc = com.example.engine.model.KromaDocument(
        name = "Page1",
        width = 128,
        height = 192,
        layers = listOf(
          com.example.engine.model.LayerNode(id = "bg", name = "Background", kind = com.example.engine.model.LayerKind.RASTER, bitmap = page)
        )
      )
      for (name in listOf("B. Balon Putih JPG White", "CAF", "First Banner")) {
        val actionSet = sets.first { it.name.trim().endsWith(name, ignoreCase = true) }
        val res = com.example.engine.shader.ActionRunner.executeSet(doc, actionSet, activeLayerId = "bg")
        println("Executed '${actionSet.name}': executed=${res.report.executedSteps.size} skipped=${res.report.skippedSteps.size} fail=${res.report.failedStepName}:${res.report.failureReason}")
        org.junit.Assert.assertNull("Action '$name' failed: ${res.report.failureReason}", res.report.failedStepName)
      }
    }
  }
}
