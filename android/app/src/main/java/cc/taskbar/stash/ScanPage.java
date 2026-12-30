package cc.taskbar.stash;

import android.Manifest;
import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Looks for a QR code through the camera: a site's code, or the one the PC shows. Pictures are only looked at here and never kept. */
final class ScanPage extends Page implements TextureView.SurfaceTextureListener {
    private final Consumer<String> then;
    private final TextureView view;
    private HandlerThread thread;
    private Handler work;
    private CameraDevice camera;
    private ImageReader reader;
    private Size size;
    private boolean found;
    private String last;

    /** With `then` the text goes there. Without it, the code is added or the PC linked. */
    ScanPage(MainActivity app, Consumer<String> then) {
        super(app);
        this.then = then;
        setBackgroundColor(Color.BLACK);
        view = new TextureView(app);
        view.setSurfaceTextureListener(this);
        addView(view, new FrameLayout.LayoutParams(-1, -1));
        addView(new Frame(), new FrameLayout.LayoutParams(-1, -1));
        ImageView back = Look.button(app, Sign.BACK, 26, 0xFFFFFFFF, "Back", app::onBackPressed);
        back.setBackground(Look.round(0x80000000, 24));
        FrameLayout.LayoutParams at = Look.at(48, 48, Gravity.TOP | Gravity.START);
        Look.margins(at, 12, 10, 0, 0);
        addView(back, at);
        LinearLayout foot = Look.column(app);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView words = Look.text(app, "Point at the QR code", 16, true, Look.TEXT);
        words.setBackground(Look.round(0x99000000, 20));
        Look.pad(words, 18, 11, 18, 11);
        Look.add(foot, words, 0, 0);
        if (then == null) {
            TextView typed = Look.button(app, "Type a key instead", false, () -> {
                app.close(this);
                app.go(new EditPage(app));
            });
            Look.pad(typed, 24, 0, 24, 0);
            Look.margins(Look.add(foot, typed, 0, 50), 0, 18, 0, 0);
        }
        FrameLayout.LayoutParams low = Look.at(-1, 0, Gravity.BOTTOM);
        Look.margins(low, 0, 0, 0, 48);
        addView(foot, low);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        app.allow(Manifest.permission.CAMERA, yes -> {
            if (yes) open();
            else {
                app.say("Stash needs the camera for that. Allow it in Android's settings.");
                app.close(this);
            }
        });
    }

    @SuppressLint("MissingPermission")
    private void open() {
        if (!isAttachedToWindow() || !view.isAvailable()) return;
        CameraManager cameras = app.getSystemService(CameraManager.class);
        try {
            String which = null;
            for (String id : cameras.getCameraIdList()) {
                Integer facing = cameras.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) { which = id; break; }
                if (which == null) which = id;
            }
            if (which == null) { fail(); return; }
            size = null;
            for (Size one : cameras.getCameraCharacteristics(which).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.YUV_420_888)) {
                boolean fits = one.getWidth() <= 1300 && one.getHeight() <= 1000;
                if (fits && (size == null || one.getWidth() * one.getHeight() > size.getWidth() * size.getHeight())) size = one;
            }
            if (size == null) { fail(); return; }
            thread = new HandlerThread("scan");
            thread.start();
            work = new Handler(thread.getLooper());
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::look, work);
            cameras.openCamera(which, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) {
                    camera = device;
                    app.main.post(() -> { if (isAttachedToWindow()) begin(); else shut(); });
                }
                @Override public void onDisconnected(CameraDevice device) { device.close(); }
                @Override public void onError(CameraDevice device, int error) {
                    device.close();
                    app.main.post(() -> fail());
                }
            }, work);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) {
            fail();
        }
    }

    private void begin() {
        try {
            SurfaceTexture texture = view.getSurfaceTexture();
            if (texture == null || camera == null || reader == null) { shut(); return; }
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            straighten();
            Surface shown = new Surface(texture), read = reader.getSurface();
            CaptureRequest.Builder ask = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            ask.addTarget(shown);
            ask.addTarget(read);
            ask.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR, List.of(new OutputConfiguration(shown), new OutputConfiguration(read)), app.getMainExecutor(), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession session) {
                    try {
                        if (camera != null) session.setRepeatingRequest(ask.build(), null, work);
                    } catch (CameraAccessException | IllegalStateException e) {
                        fail();
                    }
                }
                @Override public void onConfigureFailed(CameraCaptureSession session) { fail(); }
            }));
        } catch (CameraAccessException | IllegalStateException e) {
            fail();
        }
    }

    /** The camera's picture lies on its side and has its own shape, so it's made to fill the page without being stretched. */
    private void straighten() {
        float wide = view.getWidth(), high = view.getHeight(), across = size.getHeight(), down = size.getWidth();
        float scale = Math.max(wide / across, high / down);
        Matrix matrix = new Matrix();
        matrix.setScale(across * scale / wide, down * scale / high, wide / 2, high / 2);
        view.setTransform(matrix);
    }

    private void look(ImageReader from) {
        try (Image image = from.acquireLatestImage()) {
            if (image == null || found) return;
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer bytes = plane.getBuffer();
            int wide = image.getWidth(), high = image.getHeight(), step = plane.getRowStride();
            byte[] grey = new byte[wide * high];
            for (int y = 0; y < high; y++) {
                bytes.position(y * step);
                bytes.get(grey, y * wide, wide);
            }
            String[] texts = Core.codesIn(grey, wide, high);
            if (texts.length > 0) app.main.post(() -> read(texts[0]));
        } catch (IllegalStateException e) {
            // This picture was no good. The next one is on its way.
        }
    }

    void read(String text) {
        if (found || text.equals(last) || !Core.open()) return;
        last = text;
        JSONObject what;
        try {
            what = Core.ask("read", "text", text);
        } catch (IllegalStateException e) {
            app.say(e.getMessage());
            return;
        }
        found = true;
        if (what.optString("kind").equals("link")) {
            app.close(this);
            if (app.pages.get(app.pages.size() - 1) instanceof PcPage page) page.scanned(text); else app.go(new PcPage(app, text));
        } else if (then != null) {
            then.accept(text);
            app.close(this);
        } else app.tried(() -> {
            int many = Core.ask("add codes", "text", text);
            JSONArray names = what.optJSONArray("names");
            app.close(this);
            app.changed();
            app.say(many == 0 ? "That's in here already." : many == 1 && names.length() > 0 ? names.optJSONObject(0).optString("name") + " added." : many + " codes added.");
        });
    }

    private void fail() {
        if (!isAttachedToWindow()) return;
        app.say("The camera can't be used right now.");
        app.close(this);
    }

    private void shut() {
        if (camera != null) camera.close();
        camera = null;
        if (reader != null) reader.close();
        reader = null;
        if (thread != null) thread.quitSafely();
        thread = null;
    }

    @Override protected void onDetachedFromWindow() {
        shut();
        super.onDetachedFromWindow();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) { if (size != null) straighten(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) { shut(); return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {}

    /** Four corners to aim with. */
    private final class Frame extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Frame() { super(ScanPage.this.app); }

        @Override protected void onDraw(Canvas canvas) {
            float half = Math.min(getWidth(), getHeight()) * .33f, x = getWidth() / 2f, y = getHeight() * .45f, long1 = half * .3f, round = Look.dp(22);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Look.dp(4));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFFFFFFF);
            for (int turn = 0; turn < 4; turn++) {
                canvas.save();
                canvas.rotate(90 * turn, x, y);
                canvas.drawArc(new RectF(x - half, y - half, x - half + 2 * round, y - half + 2 * round), 180, 90, false, paint);
                canvas.drawLine(x - half + round, y - half, x - half + round + long1, y - half, paint);
                canvas.drawLine(x - half, y - half + round, x - half, y - half + round + long1, paint);
                canvas.restore();
            }
        }
    }
}
