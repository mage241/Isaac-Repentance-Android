from pathlib import Path

path = Path("app/src/main/java/com/mage/isaacnative/MenuView.java")
source = path.read_text()

anchor = "    private float scale = 1, ox, oy, time;\n"
replacement = """    private float scale = 1, ox, oy, time;
    private volatile Screen outgoing;
    private volatile long transitionStarted;
    private volatile int transitionDirection;
    private static final long MENU_TRANSITION_NS = 240_000_000L;
"""
if anchor not in source:
    raise SystemExit("MenuView state anchor not found")
source = source.replace(anchor, replacement, 1)

old_push = "    private void push(Screen s) { pending.add(() -> { stack.addLast(s); depth = stack.size(); }); }\n"
new_push = """    private void push(Screen s) {
        pending.add(() -> {
            outgoing = stack.peekLast();
            stack.addLast(s);
            depth = stack.size();
            transitionDirection = 1;
            transitionStarted = System.nanoTime();
        });
    }
"""
if old_push not in source:
    raise SystemExit("MenuView push anchor not found")
source = source.replace(old_push, new_push, 1)

old_pop = "    private void pop() { pending.add(() -> { if (stack.size() > 1) stack.removeLast(); depth = stack.size(); }); }\n"
new_pop = """    private void pop() {
        pending.add(() -> {
            if (stack.size() > 1) {
                outgoing = stack.peekLast();
                stack.removeLast();
                depth = stack.size();
                transitionDirection = -1;
                transitionStarted = System.nanoTime();
            }
        });
    }
"""
if old_pop not in source:
    raise SystemExit("MenuView pop anchor not found")
source = source.replace(old_pop, new_pop, 1)

old_draw = """        Screen s = stack.peekLast();
        if (s != null) s.draw(gfx, time);
        c.restore();
    }
"""
new_draw = """        Screen current = stack.peekLast();
        Screen previous = outgoing;
        if (current != null && previous != null) {
            float p = Math.min(1f, (System.nanoTime() - transitionStarted) / (float) MENU_TRANSITION_NS);
            float eased = p * p * (3f - 2f * p);
            if (transitionDirection > 0) {
                drawScreen(c, previous, 0, UiKit.VH * eased);
                drawScreen(c, current, 0, -UiKit.VH * (1f - eased));
            } else {
                drawScreen(c, previous, 0, -UiKit.VH * eased);
                drawScreen(c, current, 0, UiKit.VH * (1f - eased));
            }
            if (p >= 1f) outgoing = null;
        } else if (current != null) {
            current.draw(gfx, time);
        }
        c.restore();
    }

    private void drawScreen(Canvas c, Screen screen, float offsetX, float offsetY) {
        c.save();
        c.clipRect(0, 0, UiKit.VW, UiKit.VH);
        c.translate(offsetX, offsetY);
        gfx.canvas = c;
        screen.draw(gfx, time);
        c.restore();
    }
"""
if old_draw not in source:
    raise SystemExit("MenuView draw anchor not found")
source = source.replace(old_draw, new_draw, 1)

touch_anchor = """    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
"""
touch_new = """    @Override public boolean onTouchEvent(MotionEvent e) {
        if (outgoing != null) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
"""
if touch_anchor not in source:
    raise SystemExit("MenuView touch anchor not found")
source = source.replace(touch_anchor, touch_new, 1)

if "MENU_TRANSITION_NS" not in source or "drawScreen(c, current" not in source:
    raise SystemExit("Menu transition verification failed")
path.write_text(source)
print("Added eased vertical camera slides to menu push/pop navigation.")
