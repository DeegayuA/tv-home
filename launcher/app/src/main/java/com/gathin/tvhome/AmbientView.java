package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Choreographer;
import android.view.PixelCopy;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;
import java.util.function.Consumer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * The calm pictures of the screensaver LofiDream: a window in the rain, the sea by moonlight, paper lanterns over a
 * lake, a fireplace, and the weather outside. Small programs on the graphics chip draw them, as the TV's slow processor cannot bend the light in
 * each drop or move each wave thirty times a second. A scene has three of them: "still" runs once and keeps what never
 * changes, "far" draws the soft background into a tiny picture (whose even smaller copies are its blur), and "near" puts
 * both together on the screen.
 */
public class AmbientView extends GLSurfaceView implements GLSurfaceView.Renderer, Choreographer.FrameCallback {
    static final String[] SCENES = {"rain", "sea", "lanterns", "fire", "weather"};

    private static final float FADE_S = 0.75f;
    /** Seconds in a scene. Numbers lose their last digits as they grow, so after an hour it fades and starts again. */
    private static final float FIRST_S = 100, LAST_S = 3700;
    /** The lights take three seconds to fade; new colours before that would make them jump. */
    private static final long COLOURS_NS = 4_000_000_000L, LOOK_NS = 120_000_000L;
    /** Thirty pictures a second leave 33 ms for each; the rest belongs to the TV. */
    private static final long SLOW_NS = 22_000_000L, WARM_UP_NS = 600_000_000L;
    /** So long the scene waits for its window to get the buttons. Another window may have them, and keep them. */
    private static final long OPEN_NS = 1_000_000_000L;
    /** How many lines each scene is drawn with: fewer once it was too slow. The TV's display hardware scales it up. */
    private static final int[] LINES = {720, 720, 720, 720, 720};
    private static final int FAR_WIDTH = 256, FAR_HEIGHT = 128, NOISE = 256;

    private volatile int scene, drawn = -1;
    private volatile float time, fade;
    private long last, told, begun;
    private int lines;
    private Consumer<int[]> lights;
    /** See Weather.sky. */
    private volatile float[] weather = {0, 0, 0, 0, 0, 0};
    private final Bitmap seen = Bitmap.createBitmap(96, 54, Bitmap.Config.ARGB_8888);   // as LightColors
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean looking, running;
    private volatile boolean hidden;
    /** The window is on the screen. Android shows it only after the first pictures of this view, so those stay black: a
     *  slow chip needs seconds for a scene, and no button would do anything until then. */
    private volatile boolean open;
    private float brightness = 1;

    // For the drawing thread only.
    private final int[] textures = new int[3], canvas = new int[1];
    private int far, near, width, height;
    private boolean black;

    public AmbientView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(false);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    /** One of SCENES (anything else is the first). The old one fades to black, the new one gets ready there. */
    void setScene(String name) {
        scene = Math.max(0, Arrays.asList(SCENES).indexOf(name));
    }

    /** For the lights only: what darkens the picture lies above it (LofiDream). */
    void setBrightness(float brightness) {
        this.brightness = brightness;
    }

    void setWeather(float[] sky) {
        weather = sky;
    }

    /** On the main thread, about eight times a second: the colours at the edges of the picture (LightColors). On a TV that
     *  does not let an app copy its picture, only three every few seconds, those of the scene. */
    void setColours(Consumer<int[]> lights) {
        this.lights = lights;
    }

    void start() {
        running = true;
        open = false;
        begun = 0;
        fade = 0;
        time = FIRST_S + new Random().nextInt(1000);   // not the same picture each evening
        onResume();
        Choreographer.getInstance().postFrameCallback(this);
    }

    /** Gives back all graphics memory too: the drawing thread drops everything when it pauses. */
    void stop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        onPause();
    }

    /** The beat of the display: 20 ms later means every second one at 60 Hz. The drawing itself has its own thread. */
    @Override
    public void doFrame(long now) {
        Choreographer.getInstance().postFrameCallbackDelayed(this, 20);
        float passed = Math.max(0, Math.min((now - last) / 1e9f, 0.1f));   // no jump after a pause
        last = now;
        if (begun == 0) begun = now;
        open = open || hasWindowFocus() || now - begun > OPEN_NS;
        time += passed;
        boolean leaves = drawn != scene || time > LAST_S;
        fade = Math.max(0, Math.min(1, fade + (leaves ? -passed : passed) / FADE_S));
        if (fade == 0) {
            if (time > LAST_S) time = FIRST_S;
            if (lines != LINES[scene]) {
                lines = LINES[scene];
                getHolder().setFixedSize(lines * 16 / 9, lines);
            }
        }
        requestRender();
        if (lights == null || looking || now - told < (hidden ? COLOURS_NS
                : Lights.of(getContext()).lookEvery(LOOK_NS / 1_000_000) * 1_000_000)) return;
        told = now;
        try {
            looking = true;
            PixelCopy.request(this, seen, result -> AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
                LofiDream.dim(seen, brightness);
                hidden = result != PixelCopy.SUCCESS && result != PixelCopy.ERROR_SOURCE_NO_DATA;
                int[] colours = result == PixelCopy.SUCCESS ? LightColors.screen(seen) : colours(SCENES[scene], time);
                main.post(() -> {
                    looking = false;
                    if (running) lights.accept(colours);
                });
            }), main);
        } catch (IllegalArgumentException e) {   // there is no surface yet
            looking = false;
        }
    }

    // ---- the drawing thread -----------------------------------------------------------------------

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        far = near = 0;   // the programs of an earlier time went with it
        byte[] dots = new byte[NOISE * NOISE * 4];
        new Random(7).nextBytes(dots);   // always the same: the scenes are arranged for it
        GLES20.glGenTextures(3, textures, 0);
        texture(0, NOISE, NOISE, ByteBuffer.wrap(dots), GLES20.GL_REPEAT, GLES20.GL_LINEAR);
        texture(2, FAR_WIDTH, FAR_HEIGHT, null, GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_LINEAR_MIPMAP_LINEAR);
        GLES20.glGenFramebuffers(1, canvas, 0);
        int[] corners = new int[1];
        GLES20.glGenBuffers(1, corners, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, corners[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 8, ByteBuffer.wrap(new byte[]{-1, -1, 1, -1, -1, 1, 1, 1}),
                GLES20.GL_STATIC_DRAW);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_BYTE, false, 2, 0);
        GLES20.glEnableVertexAttribArray(0);
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int width, int height) {
        this.width = width;
        this.height = height;
        drawn = -1;
        black = false;
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        if (drawn >= 0 && (drawn == scene || fade > 0)) {
            black = false;
            paint(fade * fade * (3 - 2 * fade));
            return;
        }
        // First a black picture, as the last one stays on the screen while a scene gets ready. After a change of size
        // the main thread waits for the first picture too.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (black && open && height == LINES[scene]) prepare(scene);
        black = true;
    }

    private void prepare(int which) {
        GLES20.glDeleteProgram(far);
        GLES20.glDeleteProgram(near);
        int still = program(which, 1);
        texture(1, width, height, null, GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_LINEAR);
        draw(still, 1, width, height, 1);
        GLES20.glDeleteProgram(still);
        far = program(which, 2);
        near = program(which, 3);
        // Is it fast enough? The chip sleeps between two scenes and needs a moment to reach its full speed.
        ByteBuffer pixel = ByteBuffer.allocateDirect(4);
        long begin = System.nanoTime(), from, took;
        do {
            from = System.nanoTime();
            paint(0);
            GLES20.glReadPixels(0, 0, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixel);   // waits for the picture
            took = System.nanoTime() - from;
        } while (took > SLOW_NS && from - begin < WARM_UP_NS);
        if (took > SLOW_NS && LINES[which] > 360) LINES[which] = LINES[which] == 720 ? 540 : 360;   // see doFrame
        else drawn = which;
        Log.i("AmbientView", SCENES[which] + ": " + height + " lines, " + took / 1_000_000 + " ms");
    }

    private void paint(float light) {
        draw(far, 2, FAR_WIDTH, FAR_HEIGHT, light);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        draw(near, 0, width, height, light);
    }

    /** @param into one of the textures, or 0 for the screen (0 is the noise, which nobody draws). */
    private void draw(int program, int into, int wide, int high, float light) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, into == 0 ? 0 : canvas[0]);
        if (into != 0) {
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D,
                    textures[into], 0);
        }
        GLES20.glViewport(0, 0, wide, high);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);   // else the chip reads the old picture back first
        GLES20.glUseProgram(program);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "t"), time);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "fade"), light);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "px"), (float) (Math.log(wide / 256.) / Math.log(2)));
        float[] sky = weather;
        GLES20.glUniform4f(GLES20.glGetUniformLocation(program, "sky"), sky[0], sky[1], sky[2], sky[3]);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "air"), sky[4], sky[5]);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private void texture(int unit, int wide, int high, ByteBuffer data, int edge, int smaller) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[unit]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, wide, high, 0, GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE, data);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, edge);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, edge);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, smaller);
    }

    /** One of a scene's programs. When the chip does not take it, the screen stays black behind the clock. */
    private static int program(int which, int part) {
        int program = GLES20.glCreateProgram();
        attach(program, GLES20.GL_VERTEX_SHADER, CORNERS);
        attach(program, GLES20.GL_FRAGMENT_SHADER, COMMON + SHADERS[which][0] + SHADERS[which][part]);
        GLES20.glBindAttribLocation(program, 0, "corner");
        GLES20.glLinkProgram(program);
        int[] fine = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, fine, 0);
        if (fine[0] == 0) Log.e("AmbientView", SCENES[which] + " " + part + ": " + GLES20.glGetProgramInfoLog(program));
        GLES20.glUseProgram(program);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "noise"), 0);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "still"), 1);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "far"), 2);
        return program;
    }

    private static void attach(int program, int kind, String text) {
        int shader = GLES20.glCreateShader(kind);
        GLES20.glShaderSource(shader, text);
        GLES20.glCompileShader(shader);
        String complaint = GLES20.glGetShaderInfoLog(shader);
        if (complaint != null && !complaint.isEmpty()) Log.w("AmbientView", complaint);
        GLES20.glAttachShader(program, shader);
        GLES20.glDeleteShader(shader);   // it goes with its program
    }

    // ---- plain functions (AmbientViewTest) --------------------------------------------------------

    /**
     * The colours of each scene, and the seconds from one to the next. Fuller than in the picture, as lamps make them
     * pale, and in an order in which no two neighbours have grey between them.
     */
    private static final int[][] LAMPS = {
            {0xFF8A1E, 0xE8203A, 0x2A48FF, 0xC02A90, 24},
            {0x0A5BC4, 0x2FA8D8, 0x0B3FA0, 0x1480B8, 30},
            {0xFF8A2A, 0xC23A6A, 0x6A2FA8, 0xFF6A1E, 24},
            {0xFF5A0A, 0xFF7C18, 0xF04A08, 0xFF6A10, 5},
            {0x1E5AE0, 0x2FA8D8, 0x0B3FA0, 0x1480B8, 30}};

    /** Three colours (left, middle, right) as 0xRRGGBB. They wander along behind the TV, one slowly becoming the next. */
    static int[] colours(String scene, double seconds) {
        int[] lamps = LAMPS[Math.max(0, Arrays.asList(SCENES).indexOf(scene))], out = new int[3];
        double place = seconds / lamps[4], part = place - Math.floor(place);
        for (int i = 0; i < 3; i++) {
            int at = (int) Math.floor(place) + i;
            int from = lamps[Math.floorMod(at, 4)], to = lamps[Math.floorMod(at + 1, 4)];
            for (int shift = 16; shift >= 0; shift -= 8) {
                int a = from >> shift & 255, b = to >> shift & 255;
                out[i] |= (int) Math.round(a + (b - a) * part) << shift;
            }
        }
        return out;
    }

    // ---- the shaders ------------------------------------------------------------------------------

    /** Two triangles over the whole picture. */
    private static final String CORNERS = """
            attribute vec2 corner;
            varying vec2 v;
            void main() { v = corner * .5 + .5; gl_Position = vec4(corner, 0., 1.); }
            """;

    private static final String COMMON = """
            precision highp float;
            varying vec2 v;                                    // the place in the picture, 0..1
            uniform float t, fade, px;                         // seconds; 0 = black; how much finer than "far" it is
            uniform sampler2D noise, still, far;
            const float WIDE = 16. / 9.;

            vec2 place() { return vec2(v.x * WIDE, v.y); }     // everything is measured in heights of the picture

            // Softly from 0 at "from" to 1 at "to". GLSL has smoothstep, but only for a "from" that is below "to".
            float ramp(float from, float to, float x) {
                x = clamp((x - from) / (to - from), 0., 1.);
                return x * x * (3. - 2. * x);
            }

            // Four random numbers for each cell of a grid, and the same as soft waves from cell to cell.
            vec4 rnd(vec2 cell) { return texture2D(noise, (floor(cell) + .5) / 256.); }
            vec4 wave(vec2 p) {
                vec2 f = fract(p);
                return texture2D(noise, (floor(p) + f * f * (3. - 2. * f) + .5) / 256.);
            }

            // Pictures hold the square root of each colour, or eight bits would show steps in the dark parts. A grain too
            // small to see hides the steps that are left.
            float grain() { vec4 n = texture2D(noise, gl_FragCoord.xy / 256.); return (n.x + n.y - 1.) / 255.; }
            vec4 seen(vec2 p, float soft) {
                vec4 c = texture2D(far, vec2(p.x / WIDE, p.y), soft + px);
                return vec4(c.rgb * c.rgb, c.a);
            }
            """;

    /** For each scene: what its programs share, "still", "far" and "near". */
    static final String[][] SHADERS = {{"", """
            // The drops that sit on the glass, at their full size. xy = place in the drop, b = its number, a = how large.
            const vec4 NONE = vec4(.5, .5, 0., 0.);
            vec3 found;                                                         // the last drop: its middle and radius
            vec4 drop(vec2 p, float size, float seed, float kind) {
                p = p / size + seed;
                p += (wave(p * 1.1).xy - .5) * .4;                              // no drop is quite round
                vec4 r = rnd(p);
                float radius = mix(.13, .42, r.z * r.z);
                vec2 middle = floor(p) + .5 + (r.xy - .5) * (.9 - 2. * radius), d = (p - middle) / radius;
                float share = kind > .9 ? .38 : .25 + .5 * wave(middle * size * 2.3).x;
                if (length(d) > 1.24 || fract(r.x * 7.3 + r.y) > share) return NONE;
                found.xy = middle;
                for (int i = 0; i < 6; i++) found.xy = middle - (wave(found.xy * 1.1).xy - .5) * .4;
                found = vec3((found.xy - seed) * size, radius * size);
                return vec4(d * .4 + .5, r.w, kind);
            }
            vec4 large(vec2 p) { return drop(p, .135, 90., 1.); }
            vec4 medium(vec2 p) { return drop(p, .070, 40., .6); }
            // Does the drop found last touch a larger one? That would cut a piece out of it.
            bool touches(bool small) {
                vec3 f = found;
                for (float i = 0.; i < 6.2; i += .7) {
                    vec2 p = f.xy + f.z * 1.2 * vec2(cos(i), sin(i));
                    if (large(p).a > 0. || small && medium(p).a > 0.) return true;
                }
                return false;
            }
            void main() {
                vec2 p = place();
                vec4 c = large(p);
                if (c.a == 0.) {
                    c = medium(p);
                    if (c.a > 0. && touches(false)) c = NONE;
                }
                if (c.a == 0.) {
                    c = drop(p, .026, 3., .3);
                    if (c.a > 0. && touches(true)) c = NONE;
                }
                gl_FragColor = c;
            }
            """, """
            // The city behind the window: lights so far out of focus that each is a soft disc. a = the lamp in it.
            vec3 lamp(float k) {
                vec3 c = mix(vec3(1., .38, .07), vec3(1., .60, .25), step(.36, k));
                c = mix(c, vec3(1., .06, .035), step(.52, k));
                c = mix(c, vec3(.04, .66, .54), step(.70, k));
                c = mix(c, vec3(.10, .27, 1.), step(.81, k));
                return mix(c, vec3(.80, .12, .40), step(.95, k));
            }
            vec4 sum = vec4(0.);
            void light(vec2 d, vec2 low, float size, vec3 colour) {
                float e = dot(d, d) / (size * size);
                sum.rgb += colour * ramp(1. + .012 / size, 1. - .012 / size, e) * (.62 + .38 * e);
                sum.a += max(1. - e * 9., 0.) * (colour.r + colour.g + colour.b);
                low /= size * vec2(1.6, 4.4);                                   // and in the wet street
                e = max(1. - dot(low, low), 0.);
                sum.rgb += colour * .15 * e * e;
            }
            void cars(vec2 p, float y, float way, vec3 colour, float seed) {
                p.x += way * t * .022;
                float cell = floor(p.x / .50);
                vec4 r = rnd(vec2(cell, seed));
                vec2 d = p - vec2((cell + .5 + (r.x - .5) * .4) * .50, y + .02 * r.y);
                d.x = abs(d.x) - .040;                                          // always two together
                light(d, vec2(d.x, p.y - .20), .066, colour * step(r.z, .72) * (.14 + .30 * r.w));
            }
            void main() {
                vec2 p = place();
                sum.rgb = mix(vec3(.007, .006, .012), vec3(.002, .004, .015), ramp(.1, .95, v.y))
                        + vec3(.030, .010, .013) * exp(-abs(v.y - .37) * 9.)
                        + vec3(.005, .005, .024) * exp(-abs(v.y - .60) * 5.);
                float first = floor(p.x / .064);
                for (float i = -2.; i < 2.5; i++) {
                    vec4 r = rnd(vec2(first + i, 11.));
                    float high = r.y * r.y, k = fract(r.x * 13.);               // most lights stand near the street
                    vec2 at = vec2((first + i + r.x) * .064, .30 + .56 * high);
                    light(p - at, p - vec2(at.x, .40 - at.y * .75), mix(.080, .036, high) * (.72 + .5 * k),
                            lamp(r.z) * (.04 + .60 * r.w * r.w) * (.82 + .18 * sin(t * (.2 + k) + r.z * 40.)));
                }
                cars(p, .245, 1., vec3(1., .74, .46), 31.);
                cars(p, .275, -1., vec3(1., .05, .03), 47.);
                gl_FragColor = vec4(sqrt(sum.rgb) + grain(), sum.a);
            }
            """, """
            vec3 inside(vec2 d) { float e = length(d); return vec3(d / max(e, 1.), e); }
            vec3 over(vec3 below, vec3 above) { return mix(below, above, step(above.z, 1.)); }
            float wiped = 0.;                                                   // where running drops cleared the glass
            vec2 film = vec2(0.);                                               // how the water they left bends the light

            // Drops that run, one in each column. xy = place in the drop (-1..1), z = distance from its middle.
            vec3 running(vec2 p, float size, float seed) {
                float column = floor(p.x / size);
                vec4 r = rnd(vec2(column, seed));
                float time = t * mix(.035, .060, r.x) + r.y;
                vec4 q = rnd(vec2(column, seed + 1. + floor(time)));
                float f = fract(time), g = max(f - .3, 0.) / .7;                // it grows first
                g *= g * (2. - g);
                g += .022 * sin(g * 31.) * (1. - g);                            // it stops and goes
                float from = mix(.45, 1.1, q.x), y = from - (from + .9) * g;
                float radius = size * mix(.12, .19, q.z) * min(f * 4., 1.);
                float x = .5 + (q.y - .5) * .4 + .05 * sin(p.y * 11. + q.w * 6.3) + .03 * sin(p.y * 27. + q.x * 9.);
                vec2 d = vec2(p.x - (column + x) * size, p.y - y) / radius;
                if (d.y < -1.6 || abs(d.x) > 1.6) return vec3(0., 0., 9.);
                float gone = clamp((p.y - y) / .8, 0., 1.);                     // how long ago the drop passed here
                float track = step(0., d.y) * ramp(from + .02, from - .10, p.y) * (1. - gone);
                wiped = max(wiped, track * ramp(1.25, .6, abs(d.x)));
                film.x += d.x * ramp(.8, .3, abs(d.x)) * track * track * .08;
                float h = radius * 2.3;                                         // small drops stay behind
                vec4 b = rnd(vec2(floor(p.y / h), seed + column * 3. + 7.));
                vec2 e = vec2(d.x - (b.x - .5) * .6, (fract(p.y / h) - .5 - (b.y - .5) * .4) * 2.3);
                vec3 bead = inside(e / (mix(.14, .48, b.z) * (1. - gone * .8)));
                bead.z += 9. * (1. - step(1.7, d.y) * step(.03, track));
                d.y *= d.y > 0. ? .62 : .95;                                    // pointed at the top
                d.x *= 1. + .35 * max(d.y, 0.);
                return over(bead, inside(d));
            }

            void main() {
                vec2 p = place();
                vec3 r1 = running(p, .145, 20.), r2 = running(p + vec2(.31, 0.), .235, 120.);
                vec4 sit = texture2D(still, v);
                float life = fract(sit.b + t * mix(.010, .025, fract(sit.b * 37.)));    // they grow, then they are gone
                float grown = sqrt(clamp(min(life * 1.7, (1. - life) * 14.), .001, 1.));
                grown *= 1. - .97 * wiped * step(sit.a, .8);                    // a running drop takes small ones along
                vec3 m = inside((sit.xy - .5) * 2.5 / grown);
                m.z += 9. * step(sit.a, .1);
                m = over(over(m, r1), r2);
                vec3 steam = seen(p, 0.).rgb * .60 + seen(p, 2.1).rgb * .30;
                vec3 c = mix(steam, seen(p - film, -9.).rgb * 1.1, .35 + .65 * wiped);
                c *= 1. - .35 * ramp(1.24, .9, m.z);
                if (m.z < 1.) {
                    float rim = dot(m.xy, m.xy);
                    vec4 street = seen(p - m.xy * (.09 + .38 * rim), -9.);      // a drop shows all of it, upside down
                    vec2 s = m.xy - vec2(-.38, .46);
                    vec3 drop = street.rgb * (1.7 + 5. * street.a) * (1. - .5 * rim * rim) + vec3(.003, .004, .009)
                            + vec3(.15, .15, .18) * ramp(.05, .0, dot(s, s));
                    c = mix(c, drop, ramp(1., .80, m.z));
                }
                gl_FragColor = vec4(sqrt(1. - exp(-c * 2.1)) * fade + grain(), 1.);
            }
            """}, {"""
            const vec2 MOON = vec2(.72, .715), CROWN = vec2(1.92, 1.07);
            const float LINE = .40;                                             // the horizon
            const float MORE = 1.04;                                            // the wind brings in leaves from outside
            """, """
            // r = stars, g = their colour (or the face of the moon), b = the island, a = the palm leaves.
            vec2 star(vec2 p, float size, float seed) {
                p = mat2(.8, .6, -.6, .8) * p / size;
                vec4 r = rnd(p + seed);
                vec2 d = (fract(p) - .12 - .76 * r.xy) * size;
                float bright = (pow(r.z, 9.) * 1.1 + .06) * step(fract(r.w * 9.), .55);
                return vec2(bright * ramp(2.6e-6, 0., dot(d, d)), r.w);
            }
            // One palm leaf: a rib that hangs down and narrow leaves on both sides of it.
            float frond(vec2 p, vec2 from, float turn, float size, float droop, float k) {
                vec2 u = vec2(cos(turn), sin(turn)), d = p - from;
                float a = dot(d, u) / size, b = dot(d, vec2(-u.y, u.x)) / size + droop * a * a;
                float side = step(0., b), e = abs(b);
                vec4 bent = wave(vec2(a * 5. + k * 5., side * 3. + .5));        // they do not all point the same way
                float at = a - e * (mix(1.0, .75, side) + .8 * (bent.x - .5)) - e * e * (.9 + 1.6 * bent.y);
                float n = at * 38. + side * .5, r = rnd(vec2(n, k * 9. + side)).x;
                float f = e / (.205 * ramp(-.02, .25, at) * ramp(1.04, .55, at) * (.70 + .50 * r) + .006);
                float leaf = ramp(.60, .34, abs(fract(n) - .5) + .10 + .42 * f * f) * ramp(1., .9, f);
                float rib = ramp(.011, .004, e + .007 * a);
                return max(leaf * step(0., at) * step(at, 1.), rib * step(0., a) * step(a, 1.));
            }
            void main() {
                vec2 p = place(), s = (p - MOON) * 22.;
                vec2 a = star(p, .031, 0.), b = star(p, .019, 50.);
                a = a.x > b.x * .6 ? a : vec2(b.x * .6, b.y);
                if (length(p - MOON) < .05) {
                    float seas = wave(s * 1.5 + 4.).y * .7 + wave(s * 4. + 1.).z * .3;
                    a = vec2(0., .80 + .14 * wave(s * 3.1 + 9.).x - .30 * ramp(.42, .80, seas));
                }
                float hill = LINE + .058 * ramp(1.02, 1.55, p.x) * (.75 + .25 * sin(p.x * 9.))
                        + .006 * wave(vec2(p.x * 60., 1.)).x * ramp(1.02, 1.1, p.x);
                float land = ramp(hill + .002, hill - .001, p.y) * step(1.02, p.x);
                p *= MORE;
                float leaf = max(
                        max(frond(p, CROWN, 3.44, 1.10, .15, 1.), frond(p, CROWN + .01, 3.93, 1.06, .17, 2.)),
                        max(frond(p, CROWN, 4.40, .98, .10, 4.), frond(p, CROWN, 3.16, .90, .20, 6.)));
                gl_FragColor = vec4(sqrt(a.x), a.y, land, leaf);
            }
            """, """
            // The night sky with thin clouds in the light of the moon and the Milky Way. The sea mirrors it. a = clouds.
            void main() {
                vec2 p = place();
                float up = max(p.y - LINE, 0.) / (1. - LINE), m = length(p - MOON);
                vec3 c = mix(vec3(.0080, .034, .055), vec3(.0011, .0042, .0165), ramp(0., .70, up));
                c += vec3(.017, .029, .030) * exp(-up * 10.);
                vec2 q = p * vec2(1.6, 3.8) + vec2(t * .006, 0.);
                float n = wave(q).x * .5 + wave(q * 2.1 + 7.).y * .27 + wave(q * 4.3 + vec2(t * .01, 3.)).z * .15
                        + wave(q * 9.1).w * .08;
                float cloud = ramp(.47, .80, n) * ramp(-.02, .25, up) * (1. - .55 * up);
                float band = p.y - .66 - (p.x - .25) * .60;
                c += vec3(.0090, .0120, .0200) * exp(-band * band * 26.)
                        * (.25 + 2.4 * wave(p * 5. + 3.).x * wave(p * 11.).y);
                c = mix(c, vec3(.005, .012, .021) + vec3(.150, .176, .176) * exp(-m * 5.), cloud * .8);
                c += vec3(.130, .150, .150) * exp(-m * 13.) + vec3(.018, .030, .037) * exp(-m * 3.4);
                gl_FragColor = vec4(sqrt(c) + grain(), cloud);
            }
            """, """
            const float LENS = 1.15;                                            // how wide the view is

            vec3 water(vec2 p, float z) {
                vec3 eye = vec3((p.x - .889) / LENS, -z / LENS, 1.);
                vec2 at = eye.xz / (z / LENS + .003);                           // the place on the water
                float blur = 1. / (z * z * 540. / LENS + .02);                  // how much of it one pixel holds
                float w = clamp(1.6 - blur * .55, 0., 1.);                      // waves smaller than that would flicker
                vec2 one = vec2(.35, 1.), two = vec2(-.5, .9);
                vec2 slope = w * .045 * one * cos(dot(at, one) * 1.9 + t * .75 + 3. * wave(at * .25).x)
                        + w * .035 * two * cos(dot(at, two) * 3.1 + t * 1.0 + 3. * wave(at * .4 + 5.).y);
                w = clamp(1.5 - blur * 1.4, 0., 1.);
                vec4 big = wave(mat2(1.7, .5, -.9, 3.5) * at + vec2(t * .25, t * .55)) - .5;
                slope += w * .12 * big.xy;
                // The big waves bend the smaller ones; without that one sees the grid of the noise in them.
                w = clamp(1.5 - blur * 3.2, 0., 1.);
                vec4 small = wave(mat2(4.6, -1.6, 2.1, 9.) * at + vec2(-t * .45, t * .9) + 1.6 * big.zw) - .5;
                slope += w * .12 * small.zw;
                w = clamp(1.5 - blur * 7., 0., 1.);
                slope += w * .12 * (wave(mat2(9., 3., -5., 21.) * at + vec2(t * .8, t * 1.4) + 1.8 * small.xy).yz - .5);
                // Far away: the finest waves the eye can see.
                slope += .16 * ramp(.012, .05, z) * ramp(.36, .08, z)
                        * (wave(vec2(p.x * 62., log(z) * 24. + t * 1.1)).xw - .5);
                vec3 view = normalize(eye), up = normalize(vec3(-slope.x, 1., -slope.y)), r = reflect(view, up);
                float face = 1. - max(dot(-view, up), 0.);
                face *= face * face * face * face;
                vec3 mirrored = seen(vec2(.889, LINE) + vec2(r.x, abs(r.y)) / r.z * LENS, -1.4).rgb * .8;
                vec3 c = mix(vec3(.0006, .0050, .0085), mirrored, min(.04 + face, 1.));
                // The moon: how many of the waves too small to draw are tilted so that they show it.
                vec3 between = normalize(vec3((MOON - vec2(.889, LINE)) / LENS, 1.)) - view;
                vec2 miss = -between.xz / between.y - slope;
                c += vec3(1., .95, .80) * exp(-dot(miss, miss) / mix(.0085, .0016, ramp(.0, .24, z)))
                        * mix(.16, .50, ramp(.0, .3, z)) * (.2 + .8 * face + .3 * z);
                return mix(c, seen(vec2(p.x, LINE + .012), 0.).rgb, .7 * ramp(.022, .0, z));      // haze
            }

            void main() {
                vec2 p = place();
                vec4 kept = texture2D(still, v);
                vec3 c;
                if (p.y > LINE) {
                    vec4 sky = seen(p, -9.);
                    float m = length(p - MOON), star = kept.r * kept.r;
                    star *= .75 + .25 * sin(t * (.8 + 2. * kept.g) + kept.g * 90.);
                    star *= ramp(0., .25, p.y - LINE) * ramp(.06, .5, m) * (1. - sky.a);
                    c = sky.rgb + mix(vec3(.66, .80, 1.), vec3(1., .86, .70), kept.g) * star;
                    c = mix(c, vec3(1., .955, .83) * kept.g * kept.g * .95, ramp(.0372, .0350, m));
                    c = mix(c, vec3(.0014, .0046, .0080), kept.b);
                } else {
                    c = water(p, LINE - p.y);
                }
                if (p.x > .74 && p.y > .1) {
                    vec2 d = p - CROWN;                                         // the wind moves the tips most
                    float wind = .020 * sin(t * .55 + d.x * 3.) + .008 * sin(t * 1.37 + d.y * 7.);
                    p += vec2(-d.y, d.x) * dot(d, d) * wind;
                    c = mix(c, vec3(.0006, .0014, .0027), texture2D(still, vec2(p.x / WIDE, p.y) / MORE).a);
                }
                gl_FragColor = vec4(sqrt(1. - exp(-c * 3.4)) * fade + grain(), 1.);
            }
            """}, {"""
            const float LINE = .29;                                             // where the lake meets the hills

            // Paper lanterns of one distance, one in each cell of a grid that rises. rgb = light, a = cover.
            vec4 lanterns(vec2 p, float size, float speed, float seed, float share, float soft) {
                vec2 cell = vec2(5.6, 7.4) * size;
                float column = floor(p.x / cell.x);
                vec4 k = rnd(vec2(column, seed));
                float lift = t * speed * (.75 + .5 * k.x) + k.y * 40.;
                float row = floor((p.y - lift) / cell.y);
                vec4 r = rnd(vec2(column, row + seed * 3.));
                if (r.z > share) return vec4(0.);
                vec2 middle = vec2(column, row) + .5 + (r.xy - .5) * vec2(.42, .5);
                middle.x += .07 * sin(t * (.25 + .2 * r.y) + r.z * 40.);
                middle = middle * cell + vec2(0., lift);
                float grown = max(mix(.45, 1., ramp(LINE, LINE + .55, middle.y)), step(.04, size));    // nearer
                vec2 q = (p - middle) / (size * grown * (.8 + .4 * r.w));
                if (abs(q.x) > 1.3 || abs(q.y) > 1.3) return vec4(0.);
                q.x += q.y * .07 * sin(t * (.4 + .2 * r.x) + r.w * 6.3);
                float high = clamp((q.y + 1.25) / 2.5, 0., 1.), cap = max(q.y - .55, 0.) / .70;
                float wide = mix(.60, .92, ramp(0., .55, high)) * sqrt(max(1. - cap * cap, 0.));
                float x = min(abs(q.x) / max(wide, .05), 1.);
                float light = mix(1.25, .30, pow(high, .8)) * (1. - .34 * x * x);
                light *= .92 + .08 * sin(t * (5. + 3. * r.x) + r.y * 30.);
                vec3 c = mix(vec3(.95, .20, .030), vec3(1., .58, .19), min(light * .85, 1.)) * light;
                vec2 f = (q - vec2(0., -1.02)) * vec2(2.6, 2.1);
                c += vec3(1., .74, .38) * exp(-dot(f, f)) * .9;                 // the flame
                return vec4(c * (.75 + .5 * r.w), ramp(soft, -soft, abs(q.x) - wide)
                        * ramp(-1.25 - soft, -1.25 + soft, q.y) * step(q.y, 1.25));
            }

            // The far ones are only small warm drops of light.
            vec4 sparks(vec2 p, float size, float speed, float seed, float share) {
                vec2 cell = vec2(5.6, 7.4) * size;
                float column = floor(p.x / cell.x);
                vec4 k = rnd(vec2(column, seed));
                vec2 g = vec2(p.x / cell.x, (p.y - t * speed * (.75 + .5 * k.x)) / cell.y + k.y * 40.);
                vec4 r = rnd(vec2(column, floor(g.y) + seed * 3.));
                float grown = mix(.45, 1., ramp(LINE, LINE + .55, p.y)) * (.8 + .4 * r.w);
                vec2 d = (fract(g) - .25 - .5 * r.xy) * vec2(5.6, 7.4) / grown;
                return vec4(vec3(1., .40 - .15 * d.y, .10 - .06 * d.y) * (1. - .42 * d.y) * (.6 + .5 * r.w),
                        ramp(0., .06, share - r.z) * ramp(1. + .16 * d.y, .5, abs(d.x))
                                * ramp(-1.4, -.9, d.y) * ramp(1.4, .7, d.y));
            }

            // Everything above the lake.
            vec3 above(vec2 p, float soft) {
                vec4 land = texture2D(still, vec2(p.x / WIDE, p.y));
                vec3 c = land.rgb * land.rgb;
                float up = max(p.y - LINE, 0.) / (1. - LINE), sky = 1. - land.a;
                float many = ramp(.25, .75, wave(p * vec2(1.7, 1.2) - vec2(0., t * .006)).z);     // in swarms
                vec4 l = sparks(p, .0050, .0040, 10., .10 + .55 * many);
                c = mix(c, l.rgb * .75, l.a * ramp(.03, .22, up) * sky);
                l = sparks(p, .0100, .0075, 30., .10 + .36 * many);
                c = mix(c, l.rgb * .9, l.a * ramp(.02, .20, up) * sky);
                l = lanterns(p, .0200, .0125, 60., .34, soft);
                return mix(c, l.rgb, l.a * ramp(.04, .24, up));
            }
            """, """
            // The evening sky and the hills on the other shore. a = the hills.
            float ridge(float x, float seed) {
                return wave(vec2(x * 2.3 + seed, seed)).x * .62 + wave(vec2(x * 6.1 + seed, seed)).y * .26
                        + wave(vec2(x * 17. + seed, seed)).z * .09 + wave(vec2(x * 47., seed)).w * .03;
            }
            void main() {
                vec2 p = place();
                float up = max(p.y - LINE, 0.) / (1. - LINE);
                vec3 c = mix(vec3(.034, .016, .040), vec3(.0030, .0040, .0180), ramp(.0, .75, up))
                        + vec3(.085, .030, .018) * exp(-up * 6.5);
                float h = LINE + .012 + .165 * ridge(p.x, 3.), mist = ramp(.12, .0, p.y - LINE);
                float a = ramp(h + .002, h - .002, p.y);
                c = mix(c, vec3(.020, .0105, .021) + vec3(.030, .012, .010) * mist, a);
                h = LINE + .004 + .085 * ridge(p.x * 1.3, 41.) + .004 * wave(vec2(p.x * 120., 2.)).x;
                float b = ramp(h + .002, h - .002, p.y);
                c = mix(c, vec3(.0070, .0042, .0090) + vec3(.012, .005, .006) * mist * mist, b);
                // The lights of a village on the shore.
                float x = p.x / .021, many = .26 + .35 * ramp(.35, .7, wave(vec2(p.x * 2.4, 9.)).x);
                vec4 r = rnd(vec2(x, 0.) + 200.);
                vec2 d = vec2((fract(x) - .2 - .6 * r.x) * .021, p.y - LINE - .004 - .012 * r.y);
                c += vec3(1., .50, .16) * step(r.z, many) * (.2 + r.w) * exp(-dot(d, d) * 3.2e5);
                gl_FragColor = vec4(sqrt(c) + grain(), max(a, b));
            }
            """, """
            void main() { gl_FragColor = vec4(sqrt(above(place(), .16)) + grain(), 1.); }
            """, """
            void main() {
                vec2 p = place();
                vec3 c;
                if (p.y > LINE) {                                               // with their glow in the air
                    vec2 a = vec2(.017, .007), b = vec2(-.007, .017);
                    c = above(p, .09) + seen(p, 3.5).rgb * .30
                            + (seen(p + a, 2.).rgb + seen(p + b, 2.).rgb + seen(p - a, 2.).rgb + seen(p - b, 2.).rgb) * .15;
                } else {
                    float z = LINE - p.y, deep = log(z + .015);
                    vec2 rough = (wave(vec2(p.x * 5. + t * .05, deep * 15. + t * .28)).xy - .5) * .55
                            + (wave(vec2(p.x * 13. - t * .09, deep * 36. + t * .55)).zw - .5) * .45;
                    rough *= ramp(0., .05, z);
                    vec2 m = vec2(p.x + rough.x * .030 * (.2 + z), LINE + abs(z + rough.y * (.03 + .55 * z)));
                    c = seen(m, -1.9).rgb * .80 + seen(m + vec2(0., .012), .1).rgb * .35;
                    c = c * mix(.85, .45, ramp(0., .29, z)) + vec3(.0010, .0014, .0042);
                }
                vec4 l = lanterns(p, .0440, .0200, 90., .20, .16);
                gl_FragColor = vec4(sqrt(1. - exp(-mix(c, l.rgb, l.a) * 2.2)) * fade + grain(), 1.);
            }
            """}, {"", """
            // The fireplace in the light of a steady fire. a = 0 for the wall, from .5 for the wood and the coals in front
            // of the flames, up to 1 where they glow.
            vec3 c;
            float a = 0.;
            void put(vec3 colour, float glow, float cover) {
                c = mix(c, colour, cover);
                a = mix(a, .5 + .5 * clamp(glow, 0., 1.), cover);
            }
            void wood(vec2 p, vec2 from, vec2 to, float r, float seed) {
                vec2 d = normalize(to - from);
                float len = length(to - from), s = dot(p - from, d), h = dot(p - from, vec2(-d.y, d.x));
                if (abs(h) > r * 1.5) return;
                r *= 1. + .20 * (wave(vec2(s * 7., seed)).x - .5) + .12 * (wave(vec2(s * 21., seed)).y - .5)
                        + .05 * (wave(vec2(s * 60., seed)).z - .5);
                float past = max(abs(s - len * .5) - len * .5 + r * .35, 0.) * 2.2, e = length(vec2(past, h)) / r;
                float y = clamp(h / r, -1., 1.), bulge = sqrt(max(1. - e * e, 0.));
                vec2 k = vec2(s * 9., asin(y) * 3.4 + seed);
                k += (wave(vec2(s * 17., y * 3. + seed)).xy - .5) * .8;
                float n = wave(k).x, m = wave(k * vec2(3.1, 1.9) + 3.).y, f = wave(k * vec2(2., 14.)).z;
                float crack = ramp(.12, .0, abs(n - .5)) * .9 + .4 * ramp(.16, .0, abs(m - .5));
                float low = ramp(.45, -.85, y), high = ramp(.15, 1., y);
                vec3 bark = vec3(.020, .012, .009) * (.25 + 1.2 * n * m + .5 * f) * bulge;
                bark *= 1. - .7 * ramp(.3, .0, abs(n - .5));
                bark += vec3(1., .30, .055) * high * (.035 + .26 * ramp(.74, 1., y)) * (.35 + m * f * 1.8);
                float glow = (crack * .75 + .5 * ramp(-.35, -1., y)) * low * (.4 + .8 * f);
                put(bark, glow * ramp(.38, .72, wave(vec2(s * 5. + seed, 1.5)).z), ramp(1.03, .97, e));
            }

            // Lumps in rows, the nearer ones larger and in front. It glows between them and in their cracks.
            void coals(vec2 p) {
                float x = p.x, side = exp(-x * x * 1.6);
                float warm = wave(vec2(x * 4.5 + 9., p.y * 16.)).w * .6 + wave(vec2(x * 13., p.y * 40.)).x * .4;
                warm = ramp(.25, .65, warm) * side;
                float top = .118 + .022 * wave(vec2(x * 17. + 40., 5.)).x;
                put(vec3(.03, .009, .004), warm * .9, ramp(top + .004, top - .004, p.y));
                for (float row = 0.; row < 6.; row++) {
                    float size = .034 + .010 * row, first = floor(x / size + row * .37);
                    for (float i = -1.; i < 1.5; i++) {
                        vec4 r = rnd(vec2(first + i, 60. + row));
                        vec2 d = p - vec2((first + i + .5 + (r.x - .5) * .4 - row * .37) * size,
                                .124 - .027 * row + (r.y - .5) * .014);
                        d = d / (size * (.50 + .22 * r.z)) * vec2(1., 1.4);
                        d += (wave(d * 1.5 + r.xy * 200.).xy - .5) * .75;       // no lump is round
                        float e = length(d);
                        float rough = wave(d * 2.7 + r.zw * 200.).z * .6 + wave(d * 7. + r.xw * 200.).w * .4;
                        float crack = ramp(.13, .0, abs(wave(d * 1.9 + r.yz * 200.).x - .5)) * r.w;
                        vec3 ash = vec3(.060, .034, .025) * (.1 + 1.3 * rough * rough) * (.4 + .9 * r.z) * side;
                        ash *= ramp(-.9, .7, d.y);
                        ash += vec3(.42, .11, .020) * ramp(.55, 1., e) * ramp(.1, .9, d.y) * rough
                                * exp(-x * x * 5.) * ramp(6., 0., row);
                        float glow = .75 * ramp(.0, -1.1, d.y) * (.2 + rough)
                                + rough * (.5 * crack + .9 * ramp(.72, 1., r.w));
                        put(ash, warm * glow, ramp(1., .93, e));
                    }
                }
            }

            void main() {
                vec2 p = place() - vec2(.5 * WIDE, 0.);
                vec2 b = vec2(p.x + 3., p.y) / vec2(.23, .098);                 // the bricks of the wall
                b.x += .5 * mod(floor(b.y), 2.);
                b += (wave(p * 19.).xy - .5) * vec2(.04, .09);
                vec2 f = .5 - abs(fract(b) - .5);
                float joint = ramp(.0, .018, min(f.x * .23, f.y * .098) - .002);
                float grit = wave(p * 34.).x * .5 + wave(p * 83.).y * .3 + wave(p * 190.).z * .2;
                c = vec3(.30, .070, .020) * exp(-length(vec2(p.x * .95, (p.y - .24) * 1.15)) * 3.7);
                c *= (.38 + .62 * joint) * (.55 + .6 * rnd(b).x) * (.45 + 1.1 * grit);
                c += vec3(.0016, .0008, .0010);
                wood(p, vec2(-.33, .315), vec2(.36, .205), .042, 3.);
                wood(p, vec2(.40, .300), vec2(-.44, .185), .047, 7.);
                wood(p, vec2(-.56, .150), vec2(.52, .165), .054, 9.);
                if (p.y < .19) coals(p);
                gl_FragColor = vec4(sqrt(c) + grain(), a);
            }
            """, """
            // Low flames. The higher up, the stronger a tongue must be to reach there, so they end in points.
            float sheet(vec2 p, float seed, float high) {
                float y = (p.y - .16) / high;
                p.x += (wave(vec2(p.x * 2.1 + seed, p.y * 2.4 - t * .38)).x - .5) * .22 * y;
                p.x += (wave(vec2(p.x * 6.0, p.y * 5.5 - t * .85 + seed)).y - .5) * .075 * y;
                float n = wave(vec2(p.x * 5.6 + seed, p.y * 1.5 - t * .50)).z * .58
                        + wave(vec2(p.x * 12.5 + seed, p.y * 3.8 - t * 1.05)).w * .29
                        + wave(vec2(p.x * 27. + seed, p.y * 8.5 - t * 1.8)).x * .13;
                float k = max(n - .15 - .50 * y - 1.5 * p.x * p.x, 0.);
                float threads = .50 + wave(vec2(p.x * 21. + seed, p.y * 3.6 - t * 1.25)).y;
                return ramp(.0, .13, k) * (.22 + 2.3 * k) * threads * ramp(-.02, .30, y);
            }
            vec3 hot(float k) { return vec3(1., .19, .018) * k + vec3(.45, .34, .045) * k * k; }
            void main() {
                vec2 p = place() - vec2(.5 * WIDE, 0.);
                vec3 c = hot(sheet(p, 3., .47) * .72) + hot(sheet(p + vec2(.03, 0.), 17., .34) * .90);
                gl_FragColor = vec4(sqrt(c * .3), 1.);                          // a picture cannot hold more than 1
            }
            """, """
            vec3 flames(vec2 p, float soft) { return seen(p + vec2(.5 * WIDE, 0.), soft).rgb / .3; }

            // One in each cell of a grid that rises.
            float sparks(vec2 p, float cell, float speed, float size, float seed) {
                p.x += .05 * sin(p.y * 7. + t * .6 + seed) + .025 * sin(p.y * 17. - t * .9);
                float column = floor(p.x / cell);
                vec2 g = vec2(p.x, p.y - t * speed * (.7 + .6 * rnd(vec2(column, seed)).x)) / cell;
                vec4 r = rnd(vec2(column, floor(g.y) + seed));
                vec2 d = (fract(g) - .2 - .6 * r.xy) * cell / size;
                float glimmer = (.5 + .5 * sin(t * (6. + 8. * r.w) + r.x * 50.)) * (.4 + r.w);
                return step(r.z, .34) * ramp(1., .1, dot(d, d * vec2(1., .5))) * glimmer;
            }

            void main() {
                vec2 p = place() - vec2(.5 * WIDE, 0.);
                float light = .85 + .30 * (wave(vec2(t * 1.3, 1.5)).x - .5) + .16 * (wave(vec2(t * 3.1, 7.5)).y - .5);
                vec4 kept = texture2D(still, v);
                float solid = min(kept.a * 2., 1.), glow = max(kept.a * 2. - 1., 0.);
                vec3 c = kept.rgb * kept.rgb * light + (flames(p, 0.) + flames(p, 2.) * .28) * (1. - solid);
                if (solid > 0.) {
                    vec3 front = flames(p * vec2(1.7, 1.15) + vec2(.21, .03), 0.);      // a few stand in front of the wood
                    c += front * ramp(.35, 1.4, front.r) * .8 * solid * ramp(.15, .24, p.y);
                    float heat = wave(p * vec2(4.6, 9.) + vec2(t * .05, -t * .04)).x * .6
                            + wave(p * vec2(13., 26.) - t * .08).y * .4;
                    glow *= .35 + 1.1 * ramp(.3, .7, heat);
                    c += vec3(1., .125, .012) * glow + vec3(.5, .30, .03) * glow * glow * glow;
                }
                float k = sparks(p + 2., .085, .10, .0034, 5.) + sparks(p + 5.3, .15, .15, .0050, 25.);
                c += vec3(1., .40, .09) * k * 2.4 * ramp(1.02, .30, p.y) * ramp(.14, .3, p.y)
                        * ramp(.60, .05, abs(p.x) - .25 * p.y);
                gl_FragColor = vec4(sqrt(1. - exp(-c * 2.)) * fade + grain(), 1.);
            }
            """}, {"""
            uniform vec4 sky;                                                   // how much: clouds, rain, snow, thunder
            uniform vec2 air;                                                   // day (1) or night (0), fog
            const vec2 SUN = vec2(1.24, .74);

            // Lightning, now and then: x = how bright, y = where.
            vec2 flash() {
                float cell = floor(t / 9.);
                vec4 r = rnd(vec2(cell, 5.));
                float f = t - 9. * cell - r.x * 6.;
                return vec2(sky.w * step(0., f) * exp(-f * 5.) * (.65 + .35 * sin(f * 55.)), r.y * WIDE);
            }
            """, """
            // r = stars, g = how they twinkle, b = the far hills, a = the near ones with their trees.
            void main() {
                vec2 p = place();
                vec2 q = mat2(.8, .6, -.6, .8) * p / .024;
                vec4 r = rnd(q);
                vec2 d = (fract(q) - .12 - .76 * r.xy) * .024;
                float star = (pow(r.z, 9.) * 1.1 + .06) * step(fract(r.w * 9.), .5) * ramp(2.6e-6, 0., dot(d, d));
                float distant = .235 + .085 * wave(vec2(p.x * 1.9 + 3., 2.)).x + .020 * wave(vec2(p.x * 9., 7.)).y;
                float close = .085 + .085 * wave(vec2(p.x * 1.3 + 8., 21.)).x;
                for (float i = 0.; i < 2.; i++) {                               // two rows of firs along the ridge
                    float n = p.x * (30. - 9. * i) + i * .4;
                    vec4 tree = rnd(vec2(n, 33. + i));
                    float high = (.022 + .050 * tree.x) * step(.25, tree.y), e = abs(fract(n) - .5) * 2.;
                    close = max(close, .085 + .085 * wave(vec2(p.x * 1.3 + 8., 21.)).x - .006 * i
                            + high * (1. - e * (1.05 + .35 * sin(e * 26.))));
                }
                gl_FragColor = vec4(sqrt(star), r.w, ramp(distant + .0015, distant - .0015, p.y),
                        ramp(close + .0015, close - .0015, p.y));
            }
            """, """
            // The sky with its clouds. a = clouds.
            void main() {
                vec2 p = place();
                float up = clamp((p.y - .22) / .78, 0., 1.), m = length(p - SUN), day = air.x, grey = sky.x * sky.x;
                vec3 c = mix(mix(vec3(.010, .026, .050), vec3(.0014, .0046, .0170), up),
                        mix(vec3(.300, .420, .500), vec3(.035, .130, .360), up), day);
                c += mix(vec3(.080, .095, .100) * exp(-m * 8.), vec3(.60, .42, .20) * exp(-m * 5.), day) * (1. - .8 * grey);
                vec2 q = p * vec2(1.3, 2.7) + vec2(t * .012, 0.);
                float n = wave(q).x * .50 + wave(q * 2.1 + 7.).y * .27 + wave(q * 4.3 + vec2(t * .015, 3.)).z * .15
                        + wave(q * 9.1).w * .08;
                q += (SUN - p) * vec2(.10, .22);
                float other = wave(q).x * .50 + wave(q * 2.1 + 7.).y * .27 + wave(q * 4.3 + vec2(t * .015, 3.)).z * .15 + .04;
                float cloud = ramp(mix(.66, .12, sky.x), mix(.90, .50, sky.x), n) * step(.02, sky.x);
                float lit = ramp(-.10, .16, n - other) * (1. - .55 * max(sky.y, sky.w));
                vec3 body = mix(mix(vec3(.0060, .0090, .0170), vec3(.040, .048, .060), lit),
                        mix(vec3(.130, .150, .180), vec3(.640, .620, .590), lit), day);
                body += mix(vec3(.05, .06, .06), vec3(.30, .20, .09), day) * exp(-m * 5.) * (1. - grey);
                c = mix(c, body, cloud * .94);
                vec2 f = flash();
                c += vec3(.50, .56, .85) * f.x * exp(-length(p - vec2(f.y, .85)) * 2.2) * (.35 + n);
                gl_FragColor = vec4(sqrt(min(c, 1.)) + grain(), cloud);
            }
            """, """
            void main() {
                vec2 p = place();
                vec4 kept = texture2D(still, v), above = seen(p, -9.);
                float day = air.x, m = length(p - SUN), clear = 1. - above.a;
                vec3 c = above.rgb;
                float star = kept.r * kept.r * (.75 + .25 * sin(t * (.8 + 2. * kept.g) + kept.g * 90.));
                c += mix(vec3(.66, .80, 1.), vec3(1., .86, .70), kept.g) * star * (1. - day) * clear * ramp(.3, .5, p.y)
                        * ramp(.06, .4, m);
                float face = .86 + .22 * (wave((p - SUN) * 34. + 4.).y - .5);
                c = mix(c, mix(vec3(1., .955, .83) * .8 * face, vec3(1.9, 1.55, .95), day),
                        ramp(.0430, .0405, m) * clear * clear);
                // The land lies in the light of the sky, and under snow when it snows.
                vec3 haze = seen(vec2(p.x, .30), 2.5).rgb;
                vec3 distant = mix(mix(vec3(.10, .17, .19), vec3(.42, .46, .52), sky.z) * mix(.050, 1., day), haze, .45);
                vec3 close = mix(vec3(.022, .050, .036), vec3(.30, .34, .40), sky.z * .8) * mix(.060, 1., day);
                float dull = 1. - .45 * sky.x;
                float bolt = 1. + 5. * flash().x;
                c = mix(c, distant * dull * bolt, kept.b);
                c = mix(c, close * dull * bolt, kept.a);
                float mist = air.y * ramp(.95, .10, p.y) * (.55 + .45 * wave(p * vec2(1.4, 4.) + vec2(t * .03, 0.)).x);
                c = mix(c, mix(vec3(.020, .026, .034), vec3(.42, .46, .49), day), clamp(mist, 0., .92));
                // Rain in three depths, a little slanted.
                float wet = 0.;
                for (float i = 0.; i < 3.; i++) {
                    float fine = 46. + 34. * i, x = (p.x + p.y * .10) * fine;
                    vec4 r = rnd(vec2(x, 60. + i * 9.));
                    float y = p.y * (1.5 + .5 * i) + t * (1.9 + .5 * r.y - .25 * i) + r.x * 7.;
                    vec4 k = rnd(vec2(x, floor(y) + i * 31.));
                    float line = ramp(.10, .03, abs(fract(x) - .5) * (.55 + .2 * i));
                    y = fract(y);
                    wet += line * ramp(.0, .02, y) * ramp(.16, .03, y) * step(k.z, .75) * (1. - .22 * i);
                }
                c += mix(vec3(.050, .060, .080), vec3(.26, .30, .34), day) * wet * sky.y;
                // Snow in four depths.
                float white = 0.;
                for (float i = 0.; i < 4.; i++) {
                    float size = .150 - .031 * i;
                    vec2 q = p / size + vec2(.35 * sin(t * (.32 + .07 * i) + i * 2.) + i * 3.7, t * (.55 - .02 * i));
                    vec4 r = rnd(q + i * 40.);
                    vec2 d = (fract(q) - .5 - (r.xy - .5) * .62) * size;
                    float large = mix(.0030, .0085, r.w) * (1. - .16 * i);
                    white += ramp(large, large * .25, length(d)) * step(r.z, .62) * (.95 - .17 * i);
                }
                c = mix(c, mix(vec3(.30, .33, .40), vec3(1.), day), clamp(white * sky.z, 0., 1.));
                gl_FragColor = vec4(sqrt(1. - exp(-c * 2.)) * fade + grain(), 1.);
            }
            """}};
}
