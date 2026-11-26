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

/**
 * Native Android room prototype.
 * Original placeholder artwork; no proprietary game assets are bundled.
 */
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
        val gameTree = GameInstallManager(this).getGameFolder()
        if (gameTree != null) {
            Thread {
                val playerResult = runCatching { Anm2CanvasRenderer.load(this, gameTree) }
                val enemyResult = runCatching {
                    Anm2CanvasRenderer.load(this, gameTree, "gfx/010.000_frowning gaper.anm2", "WalkVert")
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        playerResult.getOrNull()?.close()
                        enemyResult.getOrNull()?.close()
                    } else {
                        view.setSpriteRenderers(playerResult.getOrNull(), enemyResult.getOrNull())
                        if (playerResult.isFailure && enemyResult.isFailure) {
                            Toast.makeText(this, "Original sprites unavailable: ${playerResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }.start()
        }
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

    fun setSpriteRenderers(player: Anm2CanvasRenderer?, enemy: Anm2CanvasRenderer?) {
        releaseRenderer()
        spriteRenderer = player
        enemySpriteRenderer = enemy
        invalidate()
    }

    fun releaseRenderer() {
        spriteRenderer?.close()
        enemySpriteRenderer?.close()
        spriteRenderer = null
        enemySpriteRenderer = null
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
        if (enemies.isEmpty()) spawnWave()
    }

    private fun spawnWave() {
        if (nativeHandle == 0L) return
        val count = min(2 + wave, 7)
        repeat(count) { i ->
            val angle = (i.toFloat() / count) * (PI * 2.0)
            val radius = min(room.width(), room.height()) * .31f
            val screenX = (room.centerX() + cos(angle).toFloat() * radius)
                .coerceIn(room.left + 25f * unit, room.right - 25f * unit)
            val screenY = (room.centerY() + sin(angle).toFloat() * radius)
                .coerceIn(room.top + 25f * unit, room.bottom - 25f * unit)
            NativeEngine.nativeSpawnEnemy(
                nativeHandle,
                (screenX - room.centerX()) / unit,
                (screenY - room.centerY()) / unit,
                (2 + wave / 3).toFloat()
            )
        }
        lastEnemyCount = count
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

        if (enemyCount < lastEnemyCount) {
            score += (lastEnemyCount - enemyCount) * 10
        }
        if (enemyCount == 0 && lastEnemyCount > 0) {
            wave++
            spawnWave()
        } else {
            lastEnemyCount = enemyCount
        }
    }

    private fun drawRoom(c: Canvas) {
        c.drawColor(color(0xFF100E13))
        val u = unit
        // Dark outer frame and worn stone wall.
        rect(c, room.left - 9*u, room.top - 9*u, room.right + 9*u, room.bottom + 9*u, 0xFF17141A)
        rect(c, room.left - 7*u, room.top - 7*u, room.right + 7*u, room.bottom + 7*u, 0xFF514344)
        rect(c, room.left - 3*u, room.top - 3*u, room.right + 3*u, room.bottom + 3*u, 0xFF30272B)
        rect(c, room.left, room.top, room.right, room.bottom, 0xFF75615A)

        // Uneven stone floor tiles, grout and alternating warm/cool patches.
        val tile = 30f * u
        var row = 0
        var y = room.top
        while (y < room.bottom) {
            var col = 0
            var x = room.left
            while (x < room.right) {
                val shade = if ((row + col) % 2 == 0) 0xFF88766B else 0xFF806E65
                rect(c, x + .7f*u, y + .7f*u, min(x + tile - .7f*u, room.right), min(y + tile - .7f*u, room.bottom), shade)
                // Small deterministic scuffs and damp marks add texture without bitmaps.
                val seed = (row * 37 + col * 19) % 11
                if (seed == 2 || seed == 7) {
                    oval(c, x + tile*.25f, y + tile*.30f, x + tile*.55f, y + tile*.43f, 0x24704C49)
                }
                if (seed == 5) {
                    stroke(c, 0x36504443, .8f*u)
                    c.drawLine(x + tile*.25f, y + tile*.55f, x + tile*.42f, y + tile*.72f, p)
                    c.drawLine(x + tile*.42f, y + tile*.72f, x + tile*.62f, y + tile*.66f, p)
                }
                x += tile
                col++
            }
            y += tile
            row++
        }
        // Room inner bevel.
        stroke(c, 0xFFB39A85, 2f*u)
        c.drawRect(room.left + 2*u, room.top + 2*u, room.right - 2*u, room.bottom - 2*u, p)
        stroke(c, 0xFF51413F, 2f*u)
        c.drawRect(room.left + 5*u, room.top + 5*u, room.right - 5*u, room.bottom - 5*u, p)

        // Four doorways with recessed dark openings and stone lintels.
        val dw = 34f*u
        val dh = 13f*u
        val cx = room.centerX()
        val cy = room.centerY()
        rect(c, cx-dw/2, room.top-7*u, cx+dw/2, room.top+5*u, 0xFF151116)
        rect(c, cx-dw/2-2*u, room.top-8*u, cx+dw/2+2*u, room.top-5*u, 0xFFB0957D)
        rect(c, cx-dw/2, room.bottom-5*u, cx+dw/2, room.bottom+7*u, 0xFF151116)
        rect(c, cx-dw/2-2*u, room.bottom+5*u, cx+dw/2+2*u, room.bottom+8*u, 0xFFB0957D)
        rect(c, room.left-7*u, cy-dw/2, room.left+5*u, cy+dw/2, 0xFF151116)
        rect(c, room.left-8*u, cy-dw/2-2*u, room.left-5*u, cy+dw/2+2*u, 0xFFB0957D)
        rect(c, room.right-5*u, cy-dw/2, room.right+7*u, cy+dw/2, 0xFF151116)
        rect(c, room.right+5*u, cy-dw/2-2*u, room.right+8*u, cy+dw/2+2*u, 0xFFB0957D)

        // Corner grime and subtle vignette strips.
        rect(c, room.left, room.top, room.left+10*u, room.top+4*u, 0x24704B43)
        rect(c, room.right-12*u, room.bottom-5*u, room.right, room.bottom, 0x24704B43)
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

        // Fallback silhouette is used only until the selected game data's ANM2 sheets load.
        oval(c, x-8*u, y+3*u, x+8*u, y+15*u, 0xFF9B625B)
        oval(c, x-12*u, y-13*u, x+12*u, y+11*u, 0xFF4A3030)
        oval(c, x-10.5f*u, y-14*u, x+10.5f*u, y+8*u, if (invulnerable > 0f && (invulnerable*14).toInt()%2==0) 0xFFFFF0D9 else 0xFFE8BFA0)
        oval(c, x-5.5f*u, y-4*u, x-2.5f*u, y+1*u, 0xFF33232A)
        oval(c, x+2.5f*u, y-4*u, x+5.5f*u, y+1*u, 0xFF33232A)
        oval(c, x-5*u, y-5*u, x-3*u, y-2*u, 0xFFFFFFFF)
        oval(c, x+3*u, y-5*u, x+5*u, y-2*u, 0xFFFFFFFF)
        stroke(c, 0xFF8D514D, 1.2f*u)
        c.drawArc(x-2.5f*u, y+1*u, x+2.5f*u, y+5*u, 10f, 160f, false, p)
        oval(c, x-8*u, y+12*u, x-2*u, y+16*u, 0xFF5B3B3A)
        oval(c, x+2*u, y+12*u, x+8*u, y+16*u, 0xFF5B3B3A)
    }

    private fun drawEnemy(c: Canvas, e: Enemy) {
        val u = unit
        val bob = sin(e.phase)*1.2f*u
        val x=e.x; val y=e.y+bob
        oval(c, x-13*u, y+9*u, x+13*u, y+15*u, 0x550D0B0D)
        val dx = playerX - e.x
        val dy = playerY - e.y
        val animation = if (abs(dx) > abs(dy)) "WalkHori" else "WalkVert"
        val alpha = if (e.hitFlash > 0f) 150 else 255
        if (enemySpriteRenderer?.draw(c, animation, elapsed + e.phase, x, y, u, alpha) == true) return
        val body = if (e.hitFlash > 0f) 0xFFFFE4B4 else 0xFF9B6D70
        val path = Path().apply {
            moveTo(x-12*u,y+5*u)
            cubicTo(x-16*u,y-3*u,x-10*u,y-13*u,x,y-12*u)
            cubicTo(x+11*u,y-14*u,x+16*u,y-3*u,x+12*u,y+6*u)
            cubicTo(x+7*u,y+13*u,x-7*u,y+13*u,x-12*u,y+5*u)
            close()
        }
        fill(c, body); c.drawPath(path,p)
        stroke(c,0xFF50343D,1.8f*u); c.drawPath(path,p); p.style=Paint.Style.FILL
        oval(c,x-6*u,y-3*u,x-2*u,y+2*u,0xFF30212A)
        oval(c,x+2*u,y-3*u,x+6*u,y+2*u,0xFF30212A)
        oval(c,x-4.8f*u,y-3.5f*u,x-3*u,y-1.5f*u,0xFFFFFFFF)
        oval(c,x+3*u,y-3.5f*u,x+4.8f*u,y-1.5f*u,0xFFFFFFFF)
        oval(c,x-2*u,y+5*u,x+2*u,y+7*u,0xFF5A343A)
    }

    private fun drawActors(c: Canvas) {
        val u=unit
        tears.forEach { t ->
            // Teardrop silhouette with highlight.
            val r=4.5f*u
            oval(c,t.x-r,t.y-r,t.x+r,t.y+r,0xFF4D9DAE)
            oval(c,t.x-r*.55f,t.y-r*.55f,t.x+r*.55f,t.y+r*.55f,0xFFB8F0F1)
            oval(c,t.x-r*.45f,t.y-r*.65f,t.x-r*.1f,t.y-r*.3f,0xFFFFFFFF)
        }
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
        val u=unit
        p.typeface=android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD)
        p.textSize=14f*u
        p.color=color(0xFFFFE8D0)
        c.drawText("BASEMENT  I",room.left,room.top-13*u,p)
        p.textAlign=Paint.Align.RIGHT
        c.drawText("WAVE $wave",room.right,room.top-13*u,p)
        p.textAlign=Paint.Align.LEFT
        // Isaac-like compact heart row.
        for (i in 0 until 6) {
            val x=room.left+i*15*u
            val y=room.bottom+17*u
            val filled=i<hp
            val heart=Path().apply {
                moveTo(x,y+5*u)
                cubicTo(x-10*u,y-2*u,x-4*u,y-9*u,x,y-3*u)
                cubicTo(x+5*u,y-9*u,x+10*u,y-2*u,x,y+5*u)
                close()
            }
            fill(c,if(filled) 0xFFC95D66 else 0xFF514044); c.drawPath(heart,p)
            stroke(c,0xFF33252B,1f*u); c.drawPath(heart,p); p.style=Paint.Style.FILL
        }
        p.textSize=12f*u
        p.color=color(0xFFE9D4BE)
        p.textAlign=Paint.Align.RIGHT
        c.drawText("¢ $score",room.right,room.bottom+17*u,p)
        p.textAlign=Paint.Align.LEFT
        if(gameOver) {
            fill(c,0xCC100D13); c.drawRect(0f,0f,roomW,roomH,p)
            p.color=color(0xFFFFD6A0); p.textAlign=Paint.Align.CENTER
            p.textSize=28f*u; c.drawText("ROOM FAILED",roomW/2f,roomH/2f-10*u,p)
            p.textSize=14f*u; c.drawText("Tap anywhere to try again",roomW/2f,roomH/2f+18*u,p)
            p.textAlign=Paint.Align.LEFT
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index=event.actionIndex
        val x=event.getX(index); val y=event.getY(index)
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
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
        hp=6; previousHp=6; score=0; wave=1; gameOver=false
        playerX=room.centerX(); playerY=room.centerY()
        lastEnemyCount=0
        spawnWave(); invalidate()
    }
}
