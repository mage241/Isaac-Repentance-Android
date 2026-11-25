package com.mage241.isaacandroid

import android.app.Activity
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import kotlin.math.*

/**
 * First native Android gameplay slice.
 * This is an original prototype of the room/combat loop, not yet Repentance+.
 * It uses Canvas primitives so it has no runtime, emulator, or external engine.
 */
class PrototypeGameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.requestFeature(Window.FEATURE_NO_TITLE)
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        setContentView(PrototypeRoomView(this))
    }
}

private class PrototypeRoomView(context: android.content.Context) : View(context) {
    private data class Enemy(var x: Float, var y: Float, var hp: Int = 3, var hitFlash: Float = 0f)
    private data class Tear(var x: Float, var y: Float, val vx: Float, val vy: Float, var life: Float = 1.4f)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val enemies = mutableListOf<Enemy>()
    private val tears = mutableListOf<Tear>()
    private var playerX = 0f
    private var playerY = 0f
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
    private var fireCooldown = 0f
    private var invulnerable = 0f
    private var hp = 6
    private var score = 0
    private var lastTime = 0L
    private var roomW = 0f
    private var roomH = 0f
    private var room = RectF()
    private var gameOver = false
    private var wave = 1
    private var spawnTimer = 0f

    init {
        isFocusable = true
        contentDescription = "Playable top-down room prototype. Drag left side to move and right side to aim and shoot."
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        roomW = w.toFloat()
        roomH = h.toFloat()
        room = RectF(w * .08f, h * .09f, w * .92f, h * .88f)
        playerX = w * .5f
        playerY = h * .52f
        if (enemies.isEmpty()) spawnWave()
    }

    private fun spawnWave() {
        val count = min(2 + wave, 8)
        repeat(count) { i ->
            val angle = (i.toFloat() / count) * (PI * 2.0)
            val radius = min(room.width(), room.height()) * .30f
            enemies.add(Enemy(
                (room.centerX() + cos(angle).toFloat() * radius).coerceIn(room.left + 30f, room.right - 30f),
                (room.centerY() + sin(angle).toFloat() * radius).coerceIn(room.top + 30f, room.bottom - 30f),
                2 + wave / 3
            ))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = if (lastTime == 0L) 0.016f else ((now - lastTime) / 1_000_000_000f).coerceIn(0f, 0.04f)
        lastTime = now
        if (!gameOver) update(dt)
        drawRoom(canvas)
        drawActors(canvas)
        drawControls(canvas)
        drawHud(canvas)
        if (!gameOver) postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        fireCooldown = max(0f, fireCooldown - dt)
        invulnerable = max(0f, invulnerable - dt)
        spawnTimer += dt

        val speed = min(roomW, roomH) * .43f
        playerX = (playerX + moveX * speed * dt).coerceIn(room.left + 22f, room.right - 22f)
        playerY = (playerY + moveY * speed * dt).coerceIn(room.top + 22f, room.bottom - 22f)

        if (aimPointer != -1 && fireCooldown <= 0f) {
            val len = hypot(aimX, aimY).coerceAtLeast(.001f)
            val nx = aimX / len
            val ny = aimY / len
            val tearSpeed = min(roomW, roomH) * 1.0f
            tears.add(Tear(playerX + nx * 20f, playerY + ny * 20f, nx * tearSpeed, ny * tearSpeed))
            fireCooldown = .22f
        }

        val enemySpeed = min(roomW, roomH) * (.10f + wave * .008f)
        enemies.forEach { enemy ->
            val dx = playerX - enemy.x
            val dy = playerY - enemy.y
            val d = hypot(dx, dy).coerceAtLeast(.001f)
            enemy.x += dx / d * enemySpeed * dt
            enemy.y += dy / d * enemySpeed * dt
            enemy.hitFlash = max(0f, enemy.hitFlash - dt)
            if (d < 27f && invulnerable <= 0f) {
                hp--
                invulnerable = .85f
                if (hp <= 0) gameOver = true
            }
        }

        val iterator = tears.iterator()
        while (iterator.hasNext()) {
            val tear = iterator.next()
            tear.x += tear.vx * dt
            tear.y += tear.vy * dt
            tear.life -= dt
            var hit = false
            val enemyIterator = enemies.iterator()
            while (enemyIterator.hasNext()) {
                val enemy = enemyIterator.next()
                if (hypot(tear.x - enemy.x, tear.y - enemy.y) < 22f) {
                    enemy.hp--
                    enemy.hitFlash = .12f
                    hit = true
                    if (enemy.hp <= 0) {
                        enemyIterator.remove()
                        score += 10
                    }
                    break
                }
            }
            if (hit || tear.life <= 0f || !room.contains(tear.x, tear.y)) iterator.remove()
        }

        if (enemies.isEmpty()) {
            wave++
            spawnTimer = 0f
            spawnWave()
        }
    }

    private fun drawRoom(c: Canvas) {
        c.drawColor(0xFF15131A.toInt())
        paint.color = 0xFF28232B.toInt()
        c.drawRoundRect(room, 12f, 12f, paint)
        paint.color = 0xFF453B3D.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        c.drawRoundRect(room, 12f, 12f, paint)
        paint.style = Paint.Style.FILL
        // Floor tiles
        paint.color = 0x183F3435
        val tile = min(roomW, roomH) * .075f
        var x = room.left + tile
        while (x < room.right) {
            c.drawLine(x, room.top, x, room.bottom, paint)
            x += tile
        }
        var y = room.top + tile
        while (y < room.bottom) {
            c.drawLine(room.left, y, room.right, y, paint)
            y += tile
        }
        // Door openings
        paint.color = 0xFF17151B.toInt()
        c.drawRect(room.centerX() - 24f, room.top - 5f, room.centerX() + 24f, room.top + 7f, paint)
        c.drawRect(room.centerX() - 24f, room.bottom - 7f, room.centerX() + 24f, room.bottom + 5f, paint)
        c.drawRect(room.left - 5f, room.centerY() - 24f, room.left + 7f, room.centerY() + 24f, paint)
        c.drawRect(room.right - 7f, room.centerY() - 24f, room.right + 5f, room.centerY() + 24f, paint)
    }

    private fun drawActors(c: Canvas) {
        tears.forEach {
            paint.color = 0xFF83D8E8.toInt()
            c.drawCircle(it.x, it.y, 6.5f, paint)
            paint.color = 0x6683D8E8
            c.drawCircle(it.x, it.y, 10f, paint)
        }
        enemies.forEach { e ->
            paint.color = if (e.hitFlash > 0f) 0xFFFFE6A6.toInt() else 0xFFB64E59.toInt()
            c.drawCircle(e.x, e.y, 17f, paint)
            paint.color = 0xFF542D3B.toInt()
            c.drawCircle(e.x - 5f, e.y - 3f, 3f, paint)
            c.drawCircle(e.x + 5f, e.y - 3f, 3f, paint)
            paint.color = 0xFF211820.toInt()
            c.drawCircle(e.x, e.y + 5f, 3f, paint)
        }
        paint.color = if (invulnerable > 0f && (invulnerable * 14).toInt() % 2 == 0) 0x88FFFFFF.toInt() else 0xFFFFD6A0.toInt()
        c.drawCircle(playerX, playerY, 16f, paint)
        paint.color = 0xFF7D4C50.toInt()
        c.drawCircle(playerX - 5f, playerY - 3f, 3f, paint)
        c.drawCircle(playerX + 5f, playerY - 3f, 3f, paint)
    }

    private fun drawControls(c: Canvas) {
        if (movePointer != -1) {
            paint.color = 0x553FA8D5
            c.drawCircle(moveOriginX, moveOriginY, 52f, paint)
            paint.color = 0xAA8DDCF0.toInt()
            c.drawCircle(moveOriginX + moveX * 35f, moveOriginY + moveY * 35f, 19f, paint)
        } else {
            paint.color = 0x224FA6C8
            c.drawCircle(room.left + 65f, room.bottom - 62f, 37f, paint)
            paint.color = 0x668DDCF0
            c.drawCircle(room.left + 65f, room.bottom - 62f, 13f, paint)
        }
        if (aimPointer != -1) {
            paint.color = 0x55E3A16F
            c.drawCircle(aimOriginX, aimOriginY, 52f, paint)
            paint.color = 0xAAFFD0A0.toInt()
            c.drawCircle(aimOriginX + aimX.coerceIn(-1f, 1f) * 35f, aimOriginY + aimY.coerceIn(-1f, 1f) * 35f, 19f, paint)
        } else {
            paint.color = 0x224FA6C8
            c.drawCircle(room.right - 65f, room.bottom - 62f, 37f, paint)
            paint.color = 0x66FFD0A0
            c.drawCircle(room.right - 65f, room.bottom - 62f, 13f, paint)
        }
    }

    private fun drawHud(c: Canvas) {
        paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        paint.textSize = 18f
        paint.color = 0xFFFFE6C2.toInt()
        c.drawText("TEST ROOM  •  WAVE $wave", room.left, 28f, paint)
        paint.textSize = 15f
        c.drawText("HP " + "♥".repeat(hp.coerceAtLeast(0)) + "   SCORE $score", room.right - 180f, 28f, paint)
        paint.typeface = android.graphics.Typeface.DEFAULT
        paint.textSize = 12f
        paint.color = 0xFFB9AEB9.toInt()
        c.drawText("LEFT: MOVE     RIGHT: AIM + SHOOT", room.left + 8f, room.bottom + 22f, paint)
        if (gameOver) {
            paint.color = 0xCC100E14.toInt()
            c.drawRect(0f, 0f, roomW, roomH, paint)
            paint.color = 0xFFFFD6A0.toInt()
            paint.textSize = 34f
            paint.textAlign = Paint.Align.CENTER
            c.drawText("ROOM FAILED", roomW / 2f, roomH / 2f - 12f, paint)
            paint.textSize = 17f
            c.drawText("Tap anywhere to restart", roomW / 2f, roomH / 2f + 25f, paint)
            paint.textAlign = Paint.Align.LEFT
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        val x = event.getX(index)
        val y = event.getY(index)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (gameOver) {
                    restart()
                    return true
                }
                if (x < width * .5f && movePointer == -1) {
                    movePointer = event.getPointerId(index)
                    moveOriginX = x
                    moveOriginY = y
                    updateMove(x, y)
                } else if (aimPointer == -1) {
                    aimPointer = event.getPointerId(index)
                    aimOriginX = x
                    aimOriginY = y
                    updateAim(x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    if (id == movePointer) updateMove(event.getX(i), event.getY(i))
                    if (id == aimPointer) updateAim(event.getX(i), event.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val id = event.getPointerId(index)
                if (id == movePointer) {
                    movePointer = -1
                    moveX = 0f
                    moveY = 0f
                }
                if (id == aimPointer) {
                    aimPointer = -1
                }
            }
        }
        return true
    }

    private fun updateMove(x: Float, y: Float) {
        val dx = x - moveOriginX
        val dy = y - moveOriginY
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val scale = min(1f, len / 48f) / len
        moveX = dx * scale
        moveY = dy * scale
    }

    private fun updateAim(x: Float, y: Float) {
        val dx = x - aimOriginX
        val dy = y - aimOriginY
        val len = hypot(dx, dy).coerceAtLeast(1f)
        aimX = dx / len
        aimY = dy / len
        if (hypot(dx, dy) < 10f) {
            aimX = if (x >= width * .5f) 1f else -1f
            aimY = 0f
        }
    }

    private fun restart() {
        enemies.clear()
        tears.clear()
        hp = 6
        score = 0
        wave = 1
        gameOver = false
        playerX = room.centerX()
        playerY = room.centerY()
        spawnWave()
        invalidate()
    }
}
