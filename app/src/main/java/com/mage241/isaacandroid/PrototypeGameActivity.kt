package com.mage241.isaacandroid

import android.app.Activity
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import kotlin.math.*
import java.util.Random

/** Native Android gameplay prototype. Game artwork must come from the selected original resources. */
class PrototypeGameActivity : Activity() {
    private var roomView: PrototypeRoomView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.requestFeature(Window.FEATURE_NO_TITLE)
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val view = PrototypeRoomView(this)
        roomView = view
        setContentView(view)
        // Use the separately selected classic asset folder first; the original game folder is only a fallback.\n        val gameTree = GameInstallManager(this).getAssetsFolder() ?: GameInstallManager(this).getGameFolder()
        if (gameTree != null) {
            Thread {
                val playerResult = runCatching { Anm2CanvasRenderer.load(this, gameTree) }
                val enemyResult = runCatching {
                    Anm2CanvasRenderer.load(this, gameTree, "gfx/010.000_frowning gaper.anm2", "WalkVert")
                }
                val backdropResult = runCatching { StageBackdropAssets.load(this, gameTree, 1) }
                val catalogResult = runCatching { IsaacResourceLoader(this).load(gameTree) }
                val layoutResult = catalogResult.mapCatching { catalog ->
                    when (val loaded = RunSaveFileRepository(this).load(catalog.roomLibrary)) {
                        is RunSaveResult.Success -> Triple(loaded.save.layout, catalog.entityCatalog, loaded.save)
                        is RunSaveResult.Failure -> {
                            val stageRooms = catalog.xmlCatalog.roomsForStage(1, catalog.roomSelectionLibrary)
                            val templates = stageRooms.ifEmpty { catalog.roomLibrary }
                            val generated = SeededFloorLayoutGenerator(templates).generate(java.security.SecureRandom().nextLong(), 9)
                            Triple(generated, catalog.entityCatalog, null)
                        }
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        playerResult.getOrNull()?.close()
                        enemyResult.getOrNull()?.close()
                        backdropResult.getOrNull()?.close()
                    } else {
                        view.setStageBackdropAssets(backdropResult.getOrNull())
                        layoutResult.getOrNull()?.let { (layout, entities, savedRun) -> view.setGeneratedFloor(layout, entities, savedRun) }
                        view.setSpriteRenderers(
                            playerResult.getOrNull(),
                            enemyResult.getOrNull(),
                            listOfNotNull(
                                playerResult.exceptionOrNull()?.let { "Isaac: ${it.message}" },
                                enemyResult.exceptionOrNull()?.let { "Gaper: ${it.message}" },
                                backdropResult.exceptionOrNull()?.let { "Basement backdrop: ${it.message}" },
                                catalogResult.exceptionOrNull()?.let { "Game metadata: ${it.message}" },
                                layoutResult.exceptionOrNull()?.let { "Floor layout: ${it.message}" }
                            ).joinToString("\n")
                        )
                        if (playerResult.isFailure || enemyResult.isFailure) {
                            Toast.makeText(
                                this,
                                "Some original Repentance base sprites could not be loaded. Check that the selected folder contains the game resources directory.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }.start()
        }
    }

    override fun onPause() {
        roomView?.saveRun()
        super.onPause()
    }

    override fun onDestroy() {
        roomView?.releaseRenderer()
        roomView = null
        super.onDestroy()
    }
}

private class PrototypeRoomView(context: android.content.Context) : View(context) {
    private data class Enemy(var x: Float, var y: Float, var hp: Float, var hitFlash: Float = 0f, var phase: Float = 0f)
    private data class Tear(var x: Float, var y: Float)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val enemies = mutableListOf<Enemy>()
    private val tears = mutableListOf<Tear>()
    private var playerX = 0f
    private var playerY = 0f
    private var nativeHandle = 0L
    private var moveX = 0f
    private var moveY = 0f
    private var aimX = 1f
    private var aimY = 0f
    private var movePointer = -1
    private var aimPointer = -1
    private var moveOriginX = 0f
    private var moveOriginY = 0f
    private var aimOriginX = 0f
    private var aimOriginY = 0f
    private var invulnerable = 0f
    private var hp = 6
    private var previousHp = 6
    private var lastEnemyCount = 0
    private var score = 0
    private var lastTime = 0L
    private var elapsed = 0f
    private var roomW = 0f
    private var roomH = 0f
    private var room = RectF()
    private var gameOver = false
    private var wave = 1
    private var spriteRenderer: Anm2CanvasRenderer? = null
    private var enemySpriteRenderer: Anm2CanvasRenderer? = null
    private var spriteLoadError: String = "Select your original Repentance resources folder to load the shared base sprites."
    private var stageBackdropAssets: StageBackdropAssets? = null
    private var roomShapeId: Int = 1
    private var floorLayout: GeneratedFloorLayout? = null
    private var currentFloorRoomId: Int = 0
    private var roomSpawnPlans: Map<Int, RoomSpawnPlan> = emptyMap()
    private val visitedFloorRooms = linkedSetOf<Int>()
    private val runSaveRepository = RunSaveFileRepository(context)

    fun setGeneratedFloor(layout: GeneratedFloorLayout, entities: IsaacEntityCatalog, restored: NativeRunSave? = null) {
        floorLayout = layout
        currentFloorRoomId = restored?.currentRoomId ?: layout.rooms.first().id
        visitedFloorRooms.clear()
        visitedFloorRooms.addAll(restored?.roomStates?.filter { it.visited }?.map { it.roomId }.orEmpty())
        visitedFloorRooms.add(currentFloorRoomId)
        roomSpawnPlans = layout.rooms.associate { room ->
            room.id to RoomSpawnPlanner(entities).plan(room.template, Random(layout.seed xor room.id.toLong()))
        }
        roomShapeId = layout.rooms.first().template.shape.let { if (it == 0) 1 else it }
        restored?.let { save ->
            if (nativeHandle != 0L) NativeEngine.nativeSetPlayerHealth(nativeHandle, save.health.toFloat())
            hp = save.health.coerceIn(0, 6)
            previousHp = hp
            score = save.coins
        }
        saveRun()
        invalidate()
    }

    fun saveRun() {
        val layout = floorLayout ?: return
        if (nativeHandle == 0L) return
        val currentHealth = NativeEngine.nativePlayerHealth(nativeHandle).roundToInt().coerceIn(0, 6)
        val roomStates = layout.rooms.map { room ->
            SavedRoomState(
                roomId = room.id,
                visited = room.id in visitedFloorRooms,
                cleared = false
            )
        }
        val snapshot = NativeRunSave(
            seed = layout.seed,
            stageId = 1,
            characterId = 0,
            currentRoomId = currentFloorRoomId,
            health = currentHealth,
            maxHealth = 6,
            coins = score.coerceAtLeast(0),
            keys = 0,
            bombs = 0,
            collectedItemIds = emptyList(),
            layout = layout,
            roomStates = roomStates
        )
        runCatching { runSaveRepository.save(snapshot) }
    }

    fun setStageBackdropAssets(assets: StageBackdropAssets?) {
        stageBackdropAssets?.close()
        stageBackdropAssets = assets
        invalidate()
    }

    fun setRoomShape(shapeId: Int) {
        require(RoomShapeCatalog.get(shapeId) != null) { "Unknown room shape: $shapeId" }
        roomShapeId = shapeId
        invalidate()
    }

    fun setSpriteRenderers(player: Anm2CanvasRenderer?, enemy: Anm2CanvasRenderer?, error: String = "") {
        spriteRenderer?.close()
        enemySpriteRenderer?.close()
        spriteRenderer = player
        enemySpriteRenderer = enemy
        spriteLoadError = error
        invalidate()
    }

    fun releaseRenderer() {
        spriteRenderer?.close()
        enemySpriteRenderer?.close()
        stageBackdropAssets?.close()
        spriteRenderer = null
        enemySpriteRenderer = null
        stageBackdropAssets = null
    }

    private val unit get() = min(roomW, roomH) / 240f
    private fun color(value: Long) = value.toInt()
    private fun fill(c: Canvas, value: Long) { p.style = Paint.Style.FILL; p.color = color(value); p.strokeWidth = 1f }
    private fun stroke(c: Canvas, value: Long, width: Float) { p.style = Paint.Style.STROKE; p.color = color(value); p.strokeWidth = width }
    private fun rect(c: Canvas, l: Float, t: Float, r: Float, b: Float, col: Long) { fill(c, col); c.drawRect(l, t, r, b, p) }
    private fun oval(c: Canvas, l: Float, t: Float, r: Float, b: Float, col: Long) { fill(c, col); c.drawOval(l, t, r, b, p) }

    init {
        isFocusable = true
        nativeHandle = NativeEngine.nativeCreateWorld()
        contentDescription = "Native C++ simulation room prototype. Drag the left side to move and the right side to aim and shoot."
    }

    override fun onDetachedFromWindow() {
        releaseRenderer()
        if (nativeHandle != 0L) {
            NativeEngine.nativeDestroyWorld(nativeHandle)
            nativeHandle = 0L
        }
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        roomW = w.toFloat()
        roomH = h.toFloat()
        room = RectF(w * .075f, h * .105f, w * .925f, h * .89f)
        playerX = room.centerX()
        playerY = room.centerY()
        // No synthetic enemies: room occupants must come from the decoded room data.
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = if (lastTime == 0L) .016f else ((now - lastTime) / 1_000_000_000f).coerceIn(0f, .04f)
        lastTime = now
        elapsed += dt
        if (!gameOver) update(dt)
        drawRoom(canvas)
        drawActors(canvas)
        drawControls(canvas)
        drawHud(canvas)
        if (!gameOver) postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        invulnerable = max(0f, invulnerable - dt)
        if (nativeHandle == 0L) return

        NativeEngine.nativeSetInput(
            nativeHandle, moveX, moveY,
            if (aimPointer != -1) aimX else 0f,
            if (aimPointer != -1) aimY else 0f
        )
        NativeEngine.nativeTick(nativeHandle, dt)

        playerX = room.centerX() + NativeEngine.nativePlayerX(nativeHandle) * unit
        playerY = room.centerY() + NativeEngine.nativePlayerY(nativeHandle) * unit
        hp = NativeEngine.nativePlayerHealth(nativeHandle).roundToInt().coerceIn(0, 6)
        if (hp < previousHp) invulnerable = .55f
        previousHp = hp
        if (hp <= 0) gameOver = true

        val snapshot = NativeEngine.nativeSnapshot(nativeHandle)
        enemies.clear()
        tears.clear()
        var enemyCount = 0
        var offset = 0
        while (offset + 5 < snapshot.size) {
            val kind = snapshot[offset].toInt()
            val x = room.centerX() + snapshot[offset + 2] * unit
            val y = room.centerY() + snapshot[offset + 3] * unit
            val health = snapshot[offset + 5]
            when (kind) {
                1 -> tears.add(Tear(x, y))
                2 -> {
                    enemies.add(Enemy(x, y, health, phase = elapsed * 4f + snapshot[offset + 1] * .37f))
                    enemyCount++
                }
            }
            offset += 6
        }

        // Room-clear progression is disabled until decoded STB spawn entries are
        // instantiated. Never invent a wave or award kills for a test simulation.
        lastEnemyCount = enemyCount
    }

    private fun drawRoom(c: Canvas) {
        c.drawColor(color(0xFF100E13))
        val current = floorLayout?.rooms?.firstOrNull { it.id == currentFloorRoomId }
        val activeShape = current?.template?.shape?.let { if (it == 0) 1 else it } ?: roomShapeId
        val floorDrawn = stageBackdropAssets?.drawRoomFloor(c, room, activeShape) == true
        // Missing artwork is reported in the launcher/logs, never painted over gameplay.
        // Keep the room visually quiet until the original floor texture is available.
        drawRoomDoors(c, current)
    }

    private fun drawRoomDoors(c: Canvas, current: PlacedRoom?) {
        val layout = floorLayout ?: return
        current ?: return
        val u = unit
        val connected = layout.connections.filter { it.fromRoomId == current.id || it.toRoomId == current.id }
        connected.forEach { edge ->
            val direction = if (edge.fromRoomId == current.id) edge.direction else edge.direction.opposite()
            val cx: Float
            val cy: Float
            when (direction) {
                CardinalDirection.UP -> { cx = room.centerX(); cy = room.top }
                CardinalDirection.RIGHT -> { cx = room.right; cy = room.centerY() }
                CardinalDirection.DOWN -> { cx = room.centerX(); cy = room.bottom }
                CardinalDirection.LEFT -> { cx = room.left; cy = room.centerY() }
            }
            fill(c, 0xFF241B20)
            if (direction == CardinalDirection.UP || direction == CardinalDirection.DOWN) {
                c.drawRect(cx - 17f*u, cy - 4f*u, cx + 17f*u, cy + 7f*u, p)
            } else {
                c.drawRect(cx - 5f*u, cy - 17f*u, cx + 7f*u, cy + 17f*u, p)
            }
            stroke(c, 0xFFB78B58, 2f*u)
            if (direction == CardinalDirection.UP || direction == CardinalDirection.DOWN) {
                c.drawLine(cx - 17f*u, cy, cx + 17f*u, cy, p)
            } else {
                c.drawLine(cx, cy - 17f*u, cx, cy + 17f*u, p)
            }
            p.style = Paint.Style.FILL
        }
    }

    private fun drawIsaac(c: Canvas) {
        val u = unit
        val bob = if (abs(moveX)+abs(moveY) > .05f) sin(elapsed*13f)*1.5f*u else sin(elapsed*2.4f)*.5f*u
        val x = playerX
        val y = playerY + bob
        // Ground shadow.
        oval(c, x-13*u, y+10*u, x+13*u, y+16*u, 0x550D0B0D)
        val moving = abs(moveX) + abs(moveY) > .05f
        val animation = if (moving) {
            if (abs(moveX) > abs(moveY)) {
                if (moveX < 0f) "WalkLeft" else "WalkRight"
            } else {
                if (moveY < 0f) "WalkUp" else "WalkDown"
            }
        } else {
            if (abs(aimX) > abs(aimY)) {
                if (aimX < 0f) "HeadLeft" else "HeadRight"
            } else {
                if (aimY < 0f) "HeadUp" else "HeadDown"
            }
        }
        val spriteAlpha = if (invulnerable > 0f && (invulnerable * 14).toInt() % 2 == 0) 110 else 255
        if (spriteRenderer?.draw(c, animation, elapsed, x, y, u, spriteAlpha) == true) return

        // No hand-made Isaac substitute: original ANM2 artwork is required.
    }

    private fun drawEnemy(c: Canvas, e: Enemy) {
        val u = unit
        val x = e.x
        val y = e.y + sin(e.phase) * 1.2f * u
        val dx = playerX - e.x
        val dy = playerY - e.y
        val animation = if (abs(dx) > abs(dy)) "WalkHori" else "WalkVert"
        val alpha = if (e.hitFlash > 0f) 150 else 255
        // Never substitute hand-drawn enemies for missing original ANM2 art.
        enemySpriteRenderer?.draw(c, animation, elapsed + e.phase, x, y, u, alpha)
    }

    private fun drawActors(c: Canvas) {
        val u=unit
        // Projectile artwork is omitted until the original projectile ANM2 is loaded.
        enemies.forEach { drawEnemy(c,it) }
        drawIsaac(c)
    }

    private fun drawControls(c: Canvas) {
        val u=unit
        if (movePointer!=-1) {
            fill(c,0x553FA8D5); c.drawCircle(moveOriginX,moveOriginY,42*u,p)
            fill(c,0xAA9BDCEB); c.drawCircle(moveOriginX+moveX*28*u,moveOriginY+moveY*28*u,15*u,p)
        } else {
            fill(c,0x183A9DB8); c.drawCircle(room.left+49*u,room.bottom-44*u,29*u,p)
            fill(c,0x4D9BDCEB); c.drawCircle(room.left+49*u,room.bottom-44*u,10*u,p)
        }
        if (aimPointer!=-1) {
            fill(c,0x55E3A16F); c.drawCircle(aimOriginX,aimOriginY,42*u,p)
            fill(c,0xAAFFD0A0); c.drawCircle(aimOriginX+aimX.coerceIn(-1f,1f)*28*u,aimOriginY+aimY.coerceIn(-1f,1f)*28*u,15*u,p)
        } else {
            fill(c,0x183A9DB8); c.drawCircle(room.right-49*u,room.bottom-44*u,29*u,p)
            fill(c,0x4DFFD0A0); c.drawCircle(room.right-49*u,room.bottom-44*u,10*u,p)
        }
    }

    private fun drawHud(c: Canvas) {
        drawDiscoveredRoomMap(c)
        // Prototype room labels, wave counters and hand-drawn HUD placeholders are
        // intentionally hidden. The production HUD will be rendered from original
        // Repentance+ assets once its atlas/layout implementation is in place.
        if (gameOver) {
            val u = unit
            fill(c, 0xCC100D13)
            c.drawRect(0f, 0f, roomW, roomH, p)
            p.color = color(0xFFFFD6A0)
            p.textAlign = Paint.Align.CENTER
            p.textSize = 28f * u
            c.drawText("ROOM FAILED", roomW / 2f, roomH / 2f - 10f * u, p)
            p.textSize = 14f * u
            c.drawText("Tap anywhere to try again", roomW / 2f, roomH / 2f + 18f * u, p)
            p.textAlign = Paint.Align.LEFT
        }
    }

    /**
     * Small map built only from the generated floor graph and rooms the player has
     * actually visited. Unvisited rooms are deliberately hidden rather than revealed.
     */
    private fun drawDiscoveredRoomMap(c: Canvas) {
        val layout = floorLayout ?: return
        val discovered = layout.rooms.filter { it.id in visitedFloorRooms }
        if (discovered.isEmpty()) return

        val u = unit
        val panelWidth = 112f * u
        val panelHeight = 76f * u
        val panel = RectF(
            room.right - panelWidth - 7f * u,
            room.top + 7f * u,
            room.right - 7f * u,
            room.top + panelHeight + 7f * u
        )
        fill(c, 0xC918151D)
        c.drawRoundRect(panel, 5f * u, 5f * u, p)
        stroke(c, 0x887C6A5A, 1f * u)
        c.drawRoundRect(panel, 5f * u, 5f * u, p)

        p.color = color(0xFFE7D4B7)
        p.textAlign = Paint.Align.LEFT
        p.textSize = 6.5f * u
        c.drawText("MAP", panel.left + 6f * u, panel.top + 10f * u, p)

        val minX = discovered.minOf { it.mapX }
        val maxX = discovered.maxOf { it.mapX }
        val minY = discovered.minOf { it.mapY }
        val maxY = discovered.maxOf { it.mapY }
        val cellW = 7f * u
        val cellH = 6f * u
        val gap = 2.5f * u
        val contentWidth = (maxX - minX + 1) * (cellW + gap) - gap
        val contentHeight = (maxY - minY + 1) * (cellH + gap) - gap
        val availableWidth = panel.width() - 14f * u
        val availableHeight = panel.height() - 22f * u
        val scale = minOf(1f, availableWidth / contentWidth.coerceAtLeast(1f),
            availableHeight / contentHeight.coerceAtLeast(1f))
        val drawW = cellW * scale
        val drawH = cellH * scale
        val drawGap = gap * scale
        val originX = panel.centerX() - contentWidth * scale / 2f
        val originY = panel.top + 16f * u + (availableHeight - contentHeight * scale) / 2f

        fun center(roomId: Int): Pair<Float, Float>? {
            val item = discovered.firstOrNull { it.id == roomId } ?: return null
            val x = originX + (item.mapX - minX) * (drawW + drawGap) + drawW / 2f
            val y = originY + (item.mapY - minY) * (drawH + drawGap) + drawH / 2f
            return x to y
        }

        // Draw only links whose two endpoints have both been discovered.
        layout.connections.forEach { edge ->
            val from = center(edge.fromRoomId) ?: return@forEach
            val to = center(edge.toRoomId) ?: return@forEach
            stroke(c, 0xFF8B8178, max(1f, .8f * u * scale))
            c.drawLine(from.first, from.second, to.first, to.second, p)
        }

        discovered.forEach { item ->
            val x = originX + (item.mapX - minX) * (drawW + drawGap)
            val y = originY + (item.mapY - minY) * (drawH + drawGap)
            val color = if (item.id == currentFloorRoomId) 0xFFFFD477 else 0xFFB8ADB0
            fill(c, color)
            c.drawRect(x, y, x + drawW, y + drawH, p)
        }
        p.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index=event.actionIndex
        val x=event.getX(index); val y=event.getY(index)
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN && enterDoorAt(x, y)) return true
                if(gameOver) { restart(); return true }
                if(x<width*.5f && movePointer==-1) {
                    movePointer=event.getPointerId(index); moveOriginX=x; moveOriginY=y; updateMove(x,y)
                } else if(aimPointer==-1) {
                    aimPointer=event.getPointerId(index); aimOriginX=x; aimOriginY=y; updateAim(x,y)
                }
            }
            MotionEvent.ACTION_MOVE -> for(i in 0 until event.pointerCount) {
                val id=event.getPointerId(i)
                if(id==movePointer) updateMove(event.getX(i),event.getY(i))
                if(id==aimPointer) updateAim(event.getX(i),event.getY(i))
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP,MotionEvent.ACTION_CANCEL -> {
                val id=event.getPointerId(index)
                if(id==movePointer) { movePointer=-1; moveX=0f; moveY=0f }
                if(id==aimPointer) aimPointer=-1
            }
        }
        return true
    }

    private fun enterDoorAt(x: Float, y: Float): Boolean {
        val layout = floorLayout ?: return false
        val current = layout.rooms.firstOrNull { it.id == currentFloorRoomId } ?: return false
        val u = unit
        val nearby = layout.connections.firstOrNull { edge ->
            val direction = if (edge.fromRoomId == current.id) edge.direction
                else if (edge.toRoomId == current.id) edge.direction.opposite() else return@firstOrNull false
            val targetX = when (direction) {
                CardinalDirection.LEFT -> room.left
                CardinalDirection.RIGHT -> room.right
                else -> room.centerX()
            }
            val targetY = when (direction) {
                CardinalDirection.UP -> room.top
                CardinalDirection.DOWN -> room.bottom
                else -> room.centerY()
            }
            abs(x - targetX) <= 27f * u && abs(y - targetY) <= 27f * u
        } ?: return false

        val nextRoomId = if (nearby.fromRoomId == current.id) nearby.toRoomId else nearby.fromRoomId
        if (nextRoomId !in visitedFloorRooms) visitedFloorRooms.add(nextRoomId)
        currentFloorRoomId = nextRoomId
        if (nativeHandle != 0L) NativeEngine.nativeClearRoom(nativeHandle)
        enemies.clear()
        tears.clear()
        lastEnemyCount = 0
        playerX = room.centerX()
        playerY = room.centerY()
        moveX = 0f
        moveY = 0f
        movePointer = -1
        aimPointer = -1
        saveRun()
        invalidate()
        return true
    }

    private fun updateMove(x:Float,y:Float) {
        val dx=x-moveOriginX; val dy=y-moveOriginY
        val len=hypot(dx,dy).coerceAtLeast(1f)
        val scale=min(1f,len/(48f*unit))/len
        moveX=dx*scale; moveY=dy*scale
    }

    private fun updateAim(x:Float,y:Float) {
        val dx=x-aimOriginX; val dy=y-aimOriginY
        val len=hypot(dx,dy).coerceAtLeast(1f)
        aimX=dx/len; aimY=dy/len
        if(hypot(dx,dy)<10f*unit) { aimX=if(x>=width*.5f) 1f else -1f; aimY=0f }
    }

    private fun restart() {
        if (nativeHandle != 0L) NativeEngine.nativeDestroyWorld(nativeHandle)
        nativeHandle = NativeEngine.nativeCreateWorld()
        enemies.clear(); tears.clear()
        hp=6; previousHp=6; score=0; gameOver=false
        playerX=room.centerX(); playerY=room.centerY()
        lastEnemyCount=0
        invalidate()
    }
}
